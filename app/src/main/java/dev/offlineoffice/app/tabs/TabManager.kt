// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.tabs

import android.content.Context
import android.net.Uri
import android.util.Log
import dev.offlineoffice.app.data.AppDatabase
import dev.offlineoffice.app.data.GrantType
import dev.offlineoffice.app.data.RecentEntity
import dev.offlineoffice.app.data.TabEntity
import dev.offlineoffice.app.doc.DocumentKind
import dev.offlineoffice.app.doc.ExternalChangeException
import dev.offlineoffice.app.doc.FileAccess
import dev.offlineoffice.app.doc.DeleteTarget
import dev.offlineoffice.app.doc.replaceCopy
import dev.offlineoffice.app.session.DocumentSession
import dev.offlineoffice.app.session.OfficeSession
import dev.offlineoffice.app.session.PdfExport
import dev.offlineoffice.app.session.PdfSession
import dev.offlineoffice.app.session.SessionBudget
import dev.offlineoffice.app.session.TextSession
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Where a document came from, which decides how long we can use its URI. */
enum class OpenOrigin { PICKER, INTENT }

sealed interface SessionState {
    data object Loading : SessionState
    data class Ready(val session: DocumentSession) : SessionState
    data class Failed(val message: String) : SessionState
}

sealed interface SaveResult {
    data object Saved : SaveResult
    /** The original URI is no longer writable (grant lost or read-only): ask for a location. */
    data object NeedsSaveAs : SaveResult
    /** The file changed on disk since it was opened. */
    data object Conflict : SaveResult
    data class Failed(val message: String) : SaveResult
}

/**
 * Owns the tab list and the engine sessions behind it.
 *
 * Tabs are persisted in Room on every change, so the tab bar survives process death. Only a
 * budgeted number of sessions per engine stay "hot"; the least recently used are parked
 * (view state captured, recovery copy written if dirty, engine closed) and reloaded on demand.
 * All public methods must be called from the main thread.
 */
class TabManager(
    private val context: Context,
    private val db: AppDatabase,
    private val files: FileAccess,
    private val recoveryRoot: File,
    private val budget: SessionBudget,
    private val scope: CoroutineScope,
) {
    private val mutex = Mutex()
    private val savePrefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val fileLabels = context.getSharedPreferences("fileLabels", Context.MODE_PRIVATE)
    private val privateTabs=context.getSharedPreferences("privateTabs",Context.MODE_PRIVATE)
    private fun privateTab(id:String)=privateTabs.getBoolean(id,false)
    private fun markPrivate(id:String){
        if(savePrefs.getBoolean("privateMode",false)) privateTabs.edit().putBoolean(id,true).apply()
    }
    private val versions = dev.offlineoffice.app.data.VersionHistory(File(context.noBackupFilesDir, "versions"))


    /** Reads the document page preference independently of the app theme. */
    var darkPagesFor: (tabId: String) -> Boolean = { false }
    private val _tabs = MutableStateFlow<List<TabEntity>>(emptyList())
    val tabs: StateFlow<List<TabEntity>> = _tabs.asStateFlow()

    private val _activeId = MutableStateFlow<String?>(null)
    val activeId: StateFlow<String?> = _activeId.asStateFlow()

    /** Emits each time a tab is brought forward, even the one already active (e.g. reopened from another app). */
    private val _activations = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val activations: SharedFlow<String> = _activations.asSharedFlow()

    private val _sessions = MutableStateFlow<Map<String, SessionState>>(emptyMap())
    val sessions: StateFlow<Map<String, SessionState>> = _sessions.asStateFlow()

    /** Tabs restored with unsaved changes from a recovery copy, for the "restored" banner. */
    private val _restored = MutableStateFlow<Set<String>>(emptySet())
    val restored: StateFlow<Set<String>> = _restored.asStateFlow()

    val closedTabs: Flow<List<TabEntity>> = db.tabs().closedTabs()
    val recents: Flow<List<RecentEntity>> = db.recents().all()

    fun pin(uri: String, pinned: Boolean) {
        scope.launch { mutex.withLock { db.recents().setPinned(uri, pinned) } }
    }

    private val freshCopies = mutableSetOf<String>()
    private val dirtyWatchers = mutableMapOf<String, Job>()
    private val recoveryJobs = mutableMapOf<String, Job>()

    /** Reloads the tab bar after a cold start. Transient grants never survive process death. */
    suspend fun restore() {
        pruneRecentCopies()
        val active = mutex.withLock {
            val stored = db.tabs().openTabs().map { tab ->
                if (tab.grant == GrantType.TRANSIENT) tab.copy(grant = GrantType.PRIVATE_COPY) else tab
            }
            db.tabs().upsertAll(stored)
            _tabs.value = stored
            _restored.value = stored.filter { it.dirty && it.recoveryPath != null }.map { it.id }.toSet()
            stored.maxByOrNull { it.lastActiveAt }?.id
        }
        // Only the visible tab is loaded; the rest stay parked until selected.
        active?.let(::activate)
    }

    // Restore navigation only. A newly opened file must detect its own encoding and signatures.
    private suspend fun recentPosition(uri: String, kind: DocumentKind): String? {
        if (savePrefs.getBoolean("privateMode",false) || !savePrefs.getBoolean("resumePosition",true)) return null
        val raw=db.tabs().closedTabs().first().firstOrNull { it.uri==uri && it.kind==kind }?.viewState ?:return null
        return runCatching {
            val prev=org.json.JSONObject(raw)
            val out=org.json.JSONObject()
            val keys=if(kind==DocumentKind.PDF) listOf("page","offset","zoom")
                     else if(kind.engine==DocumentKind.Engine.OFFICE) listOf("part","officeZoom","officeCell")
                     else listOf("selStart","selEnd","scroll","line","wrap","mono","numbers")
            keys.forEach { if(prev.has(it)) out.put(it,prev.get(it)) }
            out.toString()
        }.getOrNull()
    }

    suspend fun open(uri: Uri, origin: OpenOrigin, mimeHint: String? = null, knownMeta: dev.offlineoffice.app.doc.DocumentMeta? = null): String? {
        val tabId = mutex.withLock {
            _tabs.value.firstOrNull { it.uri == uri.toString() }?.let { return@withLock it.id }

            val meta = knownMeta ?: files.meta(uri, mimeHint)
            val kind = DocumentKind.detect(meta.displayName, meta.mimeType ?: mimeHint)
                ?: throw IllegalArgumentException("Unsupported file: ${meta.displayName}")
            val id = UUID.randomUUID().toString()
            val persisted = files.tryPersist(uri, writable = true) || files.hasPersistedGrant(uri)
            val grant = when {
                persisted -> GrantType.PERSISTED
                else -> GrantType.TRANSIENT
            }
            val working = files.copyToPrivate(uri, id, meta.displayName)
            val now = System.currentTimeMillis()
            val tab = TabEntity(
                id = id, uri = uri.toString(), displayName = meta.displayName, kind = kind,
                mimeType = meta.mimeType ?: mimeHint, grant = grant, workingCopyPath = working.path,
                position = (_tabs.value.maxOfOrNull { it.position } ?: -1) + 1,
                openedAt = now, lastActiveAt = now, viewState = recentPosition(uri.toString(),kind),
                sourceSize = meta.size, sourceModified = meta.lastModified,
            )
            markPrivate(tab.id)
            db.tabs().upsert(tab)
            _tabs.update { it + tab }
            if(!privateTab(tab.id)) db.recents().upsert(
                RecentEntity(
                    pinned = db.recents().isPinned(tab.uri) == true,
                    uri = tab.uri, displayName = tab.displayName, kind = kind, mimeType = tab.mimeType,
                    size = meta.size, lastOpenedAt = now, reopenable = grant == GrantType.PERSISTED,
                ),
            )
            freshCopies.add(id)
            if (!privateTab(id) && grant != GrantType.PERSISTED) keepRecentCopy(tab.uri, working)
            id
        }
        activate(tabId)
        return tabId
    }

    /** How [openRecent] opened a file. */
    enum class Reopened { ORIGINAL, COPY, UNAVAILABLE }

    /**
     * Opens a file from Recent or Recently closed. The file itself when Libreon can still read it
     * (a lasting grant, or a temporary one still valid). Otherwise, for a file that came from
     * another app with only temporary access, Libreon's own copy of it: the tab then saves
     * with Save as, since the original can no longer be written.
     */
    suspend fun openRecent(uri: Uri, mimeType: String?): Reopened {
        _tabs.value.firstOrNull { it.uri == uri.toString() }?.let { activate(it.id); return Reopened.ORIGINAL }
        if (files.hasPersistedGrant(uri)) {
            open(uri, OpenOrigin.PICKER, mimeType)
            return Reopened.ORIGINAL
        }
        if (canRead(uri)) {
            open(uri, OpenOrigin.INTENT, mimeType)
            return Reopened.ORIGINAL
        }
        val copy = recentCopy(uri.toString()) ?: return Reopened.UNAVAILABLE
        val tabId = mutex.withLock {
            val kind = DocumentKind.detect(copy.name, mimeType) ?: return@withLock null
            val id = UUID.randomUUID().toString()
            val working = withContext(Dispatchers.IO) { copy.copyTo(File(files.workingDir(id), copy.name), overwrite = true) }
            val now = System.currentTimeMillis()
            val tab = TabEntity(
                id = id, uri = uri.toString(), displayName = copy.name, kind = kind, mimeType = mimeType,
                grant = GrantType.PRIVATE_COPY, workingCopyPath = working.path,
                position = (_tabs.value.maxOfOrNull { it.position } ?: -1) + 1,
                openedAt = now, lastActiveAt = now, viewState = recentPosition(uri.toString(),kind),
            )
            markPrivate(tab.id)
            db.tabs().upsert(tab)
            _tabs.update { it + tab }
            if(!privateTab(tab.id)) db.recents().upsert(
                RecentEntity(
                    pinned = db.recents().isPinned(tab.uri) == true,
                    uri = tab.uri, displayName = tab.displayName, kind = kind, mimeType = mimeType,
                    size = working.length(), lastOpenedAt = now, reopenable = false,
                ),
            )
            id
        } ?: return Reopened.UNAVAILABLE
        activate(tabId)
        return Reopened.COPY
    }

    /** Whether Libreon keeps its own copy of [uri] (a file opened from another app). */
    internal suspend fun shareSaved(uri:String,target:File)=mutex.withLock {
        withContext(Dispatchers.IO) {
            val source=runCatching{context.contentResolver.openInputStream(Uri.parse(uri))}.getOrNull() ?: recentCopy(uri)?.inputStream() ?: throw IOException("Missing file")
            source.use{input->target.outputStream().use{output->input.copyTo(output)}}
            Unit
        }
    }

    fun hasRecentCopy(uri: String): Boolean = recentCopy(uri) != null

    private fun canRead(uri: Uri): Boolean =
        runCatching { context.contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false }.getOrDefault(false)

    // --- copies of files opened with temporary access (issue #17) ---

    private val recentCopiesRoot get() = File(context.filesDir, "recent-copies")

    private fun recentCopyDir(uri: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(uri.toByteArray())
        return File(recentCopiesRoot, digest.joinToString("") { "%02x".format(it) }.take(32))
    }

    private fun recentCopy(uri: String): File? = recentCopyDir(uri).listFiles()?.firstOrNull { it.isFile && it.length() > 0 }

    /** Keeps (or refreshes) Libreon's copy of a file opened with temporary access, as last saved. */
    private suspend fun keepRecentCopy(uri: String, source: File) = withContext(Dispatchers.IO) {
        runCatching {
            val dir = recentCopyDir(uri)
            val copy = File(dir, source.name)
            replaceCopy(source, copy)
            dir.listFiles()?.filter { it != copy }?.forEach { it.delete() }
        }.onFailure { Log.w(TAG, "could not keep a copy of $uri", it) }
    }

    /**
     * Drops copies no longer listed in Recent, Recently closed or the open tabs, and keeps the
     * rest to the newest [MAX_RECENT_COPIES] within [RECENT_COPIES_BUDGET] bytes.
     */
    private suspend fun pruneRecentCopies() = withContext(Dispatchers.IO) {
        runCatching {
            val byRecency = (db.recents().all().first().map { it.uri to it.lastOpenedAt } +
                db.tabs().closedTabs().first().map { it.uri to (it.closedAt ?: 0L) } +
                db.tabs().openTabs().map { it.uri to Long.MAX_VALUE })
                .groupBy({ it.first }, { it.second }).mapValues { (_, times) -> times.max() }
                .entries.sortedByDescending { it.value }.map { recentCopyDir(it.key) }
            var kept = 0
            var bytes = 0L
            val keep = HashSet<File>()
            for (dir in byRecency) {
                val size = dir.listFiles()?.sumOf { it.length() } ?: continue
                if (kept >= MAX_RECENT_COPIES || bytes + size > RECENT_COPIES_BUDGET) continue
                keep += dir
                kept++
                bytes += size
            }
            recentCopiesRoot.listFiles()?.filterNot { it in keep }?.forEach { it.deleteRecursively() }
        }.onFailure { Log.w(TAG, "pruning copies", it) }
    }

    fun activate(id: String) {
        scope.launch {
            mutex.withLock {
                val tab = _tabs.value.firstOrNull { it.id == id } ?: return@withLock
                _activeId.value = id
                _activations.tryEmit(id)
                updateTab(tab.copy(lastActiveAt = System.currentTimeMillis()))
                if (_sessions.value[id] !is SessionState.Ready) {
                    if (makeRoomFor(tab)) load(tab)
                }
                enforceBudget(keep = id)
            }
        }
    }

    private fun forgetOrder(uri:String){
        val prefs=context.getSharedPreferences("shelfOrder",0)
        val old=prefs.getString("order",null)?:return
        prefs.edit().putString("order",old.lines().filterNot{it==uri}.joinToString("\n")).apply()
    }

    fun forgetRecent(file: RecentEntity) {
        scope.launch { mutex.withLock {
            // A reopened or changed entry supersedes a deferred dismissal.
            if (db.recents().all().first().none { it == file }) return@withLock
            db.recents().delete(file.uri)
            forgetOrder(file.uri)
            fileLabels.edit().remove(file.uri).apply()
        } }
    }

    private fun hasUnsavedChanges(tab: TabEntity): Boolean {
        val session = (_sessions.value[tab.id] as? SessionState.Ready)?.session
        return tab.dirty || session?.dirty?.value == true ||
            (session is PdfSession && session.marks.value.isNotEmpty())
    }

    internal suspend fun prepareDelete(uri: String, name: String, size: Long?): DeleteTarget? = mutex.withLock {
        val tab = _tabs.value.firstOrNull { it.uri == uri }
        if (tab != null && hasUnsavedChanges(tab)) return@withLock null
        val target = runCatching { files.deletionTarget(Uri.parse(uri)) }.getOrNull() ?: return@withLock null
        if (target.name != name || (size != null && size != target.size) ||
            (tab?.sourceModified != null && tab.sourceModified != target.modified)) return@withLock null
        target
    }

    internal suspend fun deleteFile(target: DeleteTarget): Boolean = mutex.withLock {
        val uri = target.uri.toString()
        val matches = _tabs.value.filter { it.uri == uri }
        if (matches.any(::hasUnsavedChanges)) return@withLock false
        withContext(kotlinx.coroutines.NonCancellable) {
            if (!runCatching { files.deleteConfirmed(target) }.getOrDefault(false)) return@withContext false
            for (tab in matches) {
                // Never discard a late editor update while a remote provider was deleting.
                if (hasUnsavedChanges(tab)) {
                    updateTab(tab.copy(grant = GrantType.PRIVATE_COPY))
                    continue
                }
                unload(tab.id)
                freshCopies.remove(tab.id)
                withContext(Dispatchers.IO) {
                    files.deleteWorkingDir(tab.id)
                    File(recoveryRoot, tab.id).deleteRecursively()
                }
                db.tabs().delete(tab.id)
                removeFromOpenTabs(tab.id)
            }
            db.tabs().deleteClosedFor(uri)
            forgetOrder(uri)
            fileLabels.edit().remove(uri).apply()
            db.recents().delete(uri)
            withContext(Dispatchers.IO) { recentCopyDir(uri).deleteRecursively() }
            files.release(target.uri)
            true
        }
    }

    private suspend fun removeFromOpenTabs(id: String) {
        _tabs.update { list -> list.filterNot { it.id == id } }
        _restored.update { it - id }
        if (_activeId.value == id) {
            val next = _tabs.value.maxByOrNull { it.lastActiveAt }
            _activeId.value = next?.id
            if (next != null && _sessions.value[next.id] == null && makeRoomFor(next)) load(next)
        }
    }

    /** Closes a tab. The UI must confirm first if the tab is dirty. */
    fun close(id: String, onlyIfClean: Boolean = false) {
        scope.launch {
            mutex.withLock {
                val tab = _tabs.value.firstOrNull { it.id == id } ?: return@withLock
                // Save-and-close must not discard edits typed while a provider was writing.
                if (onlyIfClean && hasUnsavedChanges(tab)) {
                    return@withLock
                }
                val position=runCatching {
                    (_sessions.value[id] as? SessionState.Ready)?.session?.captureViewState()
                }.getOrNull() ?: tab.viewState
                unload(id)
                if (!privateTab(id) && tab.grant != GrantType.PERSISTED) tab.workingCopyPath?.let { keepRecentCopy(tab.uri, File(it)) }
                freshCopies.remove(id)
                withContext(Dispatchers.IO) {
                    files.deleteWorkingDir(id)
                    File(recoveryRoot, id).deleteRecursively()
                }
                val closed = tab.copy(
                    closedAt = System.currentTimeMillis(), dirty = false, recoveryPath = null,
                    workingCopyPath = null, viewState = if(savePrefs.getBoolean("resumePosition",true)) position else null,
                )
                if(privateTab(id)){
                    db.tabs().delete(id)
                    privateTabs.edit().remove(id).apply()
                }else db.tabs().upsert(closed)
                db.tabs().trimClosed()
                removeFromOpenTabs(id)
            }
        }
    }

    /** Closes every tab. The UI must confirm first if any is dirty. */
    fun closeAll(onlyIfClean: Boolean = false) = _tabs.value.map { it.id }.forEach { close(it, onlyIfClean) }

    /** Closes every tab without keeping it, and forgets recent and recently closed files. */
    fun clearHome() {
        scope.launch {
            mutex.withLock {
                for (tab in _tabs.value) {
                    unload(tab.id)
                    withContext(Dispatchers.IO) {
                        files.deleteWorkingDir(tab.id)
                        File(recoveryRoot, tab.id).deleteRecursively()
                    }
                    db.tabs().delete(tab.id)
                }
                freshCopies.clear()
                db.tabs().deleteClosed()
                db.recents().clear()
                fileLabels.edit().clear().apply()
                privateTabs.edit().clear().apply()
                context.getSharedPreferences("shelfOrder",0).edit().clear().apply()
                withContext(Dispatchers.IO) { recentCopiesRoot.deleteRecursively() }
                _tabs.value = emptyList()
                _restored.value = emptySet()
                _activeId.value = null
            }
        }
    }

    /**
     * Reopens a closed tab. Without a lasting grant (a file opened from another app) it opens
     * from Libreon's copy, if there is one.
     */
    suspend fun reopen(closed: TabEntity): Reopened {
        val uri = Uri.parse(closed.uri)
        if (!files.hasPersistedGrant(uri)) {
            val result = openRecent(uri, closed.mimeType)
            if (result != Reopened.UNAVAILABLE) db.tabs().delete(closed.id)
            return result
        }
        open(uri, OpenOrigin.PICKER, closed.mimeType)?.let {
            db.tabs().delete(closed.id)
        }
        return Reopened.ORIGINAL
    }

    fun move(id: String, toIndex: Int) {
        scope.launch {
            mutex.withLock {
                val list = _tabs.value.toMutableList()
                val from = list.indexOfFirst { it.id == id }
                if (from < 0) return@withLock
                list.add(toIndex.coerceIn(0, list.lastIndex), list.removeAt(from))
                val reordered = list.mapIndexed { i, t -> t.copy(position = i) }
                db.tabs().upsertAll(reordered)
                _tabs.value = reordered
            }
        }
    }

    suspend fun save(id: String): SaveResult = mutex.withLock {
        val tab = _tabs.value.firstOrNull { it.id == id } ?: return@withLock SaveResult.Failed("No such tab")
        if (tab.grant == GrantType.PRIVATE_COPY) return@withLock SaveResult.NeedsSaveAs
        writeBack(tab, Uri.parse(tab.uri), checkExternal = true)
    }

    /** Null keeps the ordinary save/discard prompt, including for signed or restored files. */
    suspend fun autoSaveOnClose(id: String): SaveResult? = mutex.withLock {
        val tab = _tabs.value.firstOrNull { it.id == id } ?: return@withLock null
        val session = (_sessions.value[id] as? SessionState.Ready)?.session ?: return@withLock null
        if (tab.grant != GrantType.PERSISTED || id in _restored.value ||
            DocumentKind.isImportOnly(tab.displayName) ||
            (session as? dev.offlineoffice.app.session.SaveAdvice)?.prefersSaveAsNew == true ||
            (session is PdfSession && session.marks.value.isNotEmpty())) return@withLock null
        if (!hasUnsavedChanges(tab)) return@withLock SaveResult.Saved
        val uri = Uri.parse(tab.uri)
        val writable = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.persistedUriPermissions.any { it.uri == uri && it.isWritePermission }
            }.getOrDefault(false)
        }
        if (!writable) return@withLock null
        writeBack(tab, uri, checkExternal = true, automatic = true)
    }

    // Providers may omit timestamps or report a stale size. Only replace the exact
    // bytes originally opened (or verified at the last successful save).
    private suspend fun matchesSource(tab: TabEntity, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val original = tab.workingCopyPath?.let(::File) ?: return@withContext false
        val buffer = ByteArray(64 * 1024)
        fun digest(input: java.io.InputStream): ByteArray {
            val hash = MessageDigest.getInstance("SHA-256")
            while (true) {
                val count = input.read(buffer)
                if (count < 0) return hash.digest()
                hash.update(buffer, 0, count)
            }
        }
        val expected = original.inputStream().use(::digest)
        val current = context.contentResolver.openInputStream(uri)?.use(::digest)
        current != null && expected.contentEquals(current)
    }

    /** Saves to a new location chosen with ACTION_CREATE_DOCUMENT; the tab then points there. */
    suspend fun saveAs(id: String, target: Uri): SaveResult = mutex.withLock {
        val tab = _tabs.value.firstOrNull { it.id == id } ?: return@withLock SaveResult.Failed("No such tab")
        if (_tabs.value.any { it.id != id && it.uri == target.toString() }) {
            return@withLock SaveResult.Failed("This file is open in another tab. Choose another name.")
        }
        val result = writeBack(tab, target, checkExternal = tab.uri == target.toString(), saveAs = true)
        if (result == SaveResult.Saved) {
            val persisted = files.tryPersist(target, writable = true)
            var current = currentTab(id)
            if (persisted && current.grant != GrantType.PERSISTED) {
                current = current.copy(grant = GrantType.PERSISTED)
                updateTab(current)
            }
            if(!privateTab(current.id)) db.recents().upsert(RecentEntity(
                current.uri, current.displayName, current.kind, current.mimeType,
                current.sourceSize, System.currentTimeMillis(), current.grant == GrantType.PERSISTED,
                pinned = db.recents().isPinned(current.uri) == true,
            ))
        }
        result
    }

    /**
     * Writes the open document, with any unsaved edits, to [target] (as a PDF with [asPdf])
     * without saving it: for sharing and exporting.
     */
    suspend fun exportCopy(id: String, target: File, asPdf: Boolean = false) = mutex.withLock {
        val session = (_sessions.value[id] as? SessionState.Ready)?.session ?: throw IOException("The document is not open")
        if (session is PdfSession && session.marks.value.isNotEmpty()) {
            throw IOException("Tap Done to apply the pending annotation first.")
        }
        if (asPdf) {
            (session as? PdfExport ?: throw IOException("This document cannot be exported as PDF")).exportPdf(target)
        } else {
            session.writeTo(target)
        }
    }

    suspend fun convertOffice(id: String, target: File) = mutex.withLock {
        val session = (_sessions.value[id] as? SessionState.Ready)?.session as? OfficeSession
            ?: throw IOException("Open an Office document first")
        session.document.exportFile(target)
    }

    /** Saves over the original even though it changed on disk (after the user confirmed). */
    suspend fun overwrite(id: String): SaveResult = mutex.withLock {
        val tab = _tabs.value.firstOrNull { it.id == id } ?: return@withLock SaveResult.Failed("No such tab")
        writeBack(tab, Uri.parse(tab.uri), checkExternal = false)
    }

    /** Throws away unsaved changes and reloads the document from its last saved state. */
    fun discardChanges(id: String) {
        scope.launch {
            mutex.withLock {
                val tab = _tabs.value.firstOrNull { it.id == id } ?: return@withLock
                unload(id)
                withContext(Dispatchers.IO) { File(recoveryRoot, id).deleteRecursively() }
                val clean = tab.copy(dirty = false, recoveryPath = null, recoveryUpdatedAt = null)
                updateTab(clean)
                _restored.update { it - id }
                if (_activeId.value == id) load(clean)
            }
        }
    }

    fun dismissRestored(id: String) = _restored.update { it - id }

    /**
     * Reopens a tab whose engine stopped, from its recovery copy if it has unsaved changes.
     * Edits made after the last recovery copy are lost with the engine.
     */
    fun reload(id: String) {
        scope.launch {
            mutex.withLock {
                if (_tabs.value.none { it.id == id }) return@withLock
                unload(id)
                load(currentTab(id))
            }
        }
    }

    /** Called from onStop: capture view state and recovery copies for every hot session. */
    fun persistAll() {
        scope.launch {
            mutex.withLock {
                for ((id, state) in _sessions.value) {
                    val session = (state as? SessionState.Ready)?.session ?: continue
                    checkpoint(currentTab(id), session)
                }
            }
        }
    }

    /** Called on memory pressure: park everything except the visible tab. */
    fun trimMemory() {
        scope.launch {
            mutex.withLock {
                _sessions.value.keys.filter { it != _activeId.value }.forEach { park(it) }
            }
        }
    }

    // --- internals (call with mutex held) ---

    private fun currentTab(id: String): TabEntity = _tabs.value.first { it.id == id }

    private suspend fun updateTab(tab: TabEntity) {
        _tabs.update { list -> list.map { if (it.id == tab.id) tab else it } }
        db.tabs().upsert(tab)
    }

    private suspend fun load(tab: TabEntity) {
        _sessions.update { it + (tab.id to SessionState.Loading) }
        val session = createSession(tab)
        try {
            val file = sourceFileFor(tab)
            session.load(file, tab.viewState)
            _sessions.update { it + (tab.id to SessionState.Ready(session)) }
            watchDirty(tab.id, session)
        } catch (e: Exception) {
            Log.e(TAG, "load ${tab.displayName}", e)
            runCatching { session.close() }
            _sessions.update { it + (tab.id to SessionState.Failed(e.message ?: e.javaClass.simpleName)) }
        }
    }

    /** Recovery copy if there are unsaved edits, otherwise a fresh copy of the source if reachable. */
    private suspend fun sourceFileFor(tab: TabEntity): File {
        if (freshCopies.remove(tab.id)) tab.workingCopyPath?.let { return File(it) }
        tab.recoveryPath?.let { File(it) }?.takeIf { tab.dirty && it.exists() }?.let { return it }
        if (tab.grant != GrantType.PRIVATE_COPY) {
            runCatching {
                val fresh = files.copyToPrivate(Uri.parse(tab.uri), tab.id, tab.displayName)
                val meta = files.meta(Uri.parse(tab.uri))
                updateTab(currentTab(tab.id).copy(workingCopyPath = fresh.path, sourceSize = meta.size, sourceModified = meta.lastModified))
                return fresh
            }.onFailure { Log.w(TAG, "source unreachable, using private copy: ${tab.displayName}", it) }
        }
        return File(checkNotNull(tab.workingCopyPath) { "No copy of ${tab.displayName} is available" })
    }

    private fun createSession(tab: TabEntity): DocumentSession = when (tab.kind.engine) {
        DocumentKind.Engine.PDF -> PdfSession(tab.id).apply { documentName = tab.displayName }
        DocumentKind.Engine.TEXT -> TextSession(tab.id, tab.kind)
        DocumentKind.Engine.OFFICE -> OfficeSession(tab.id, tab.kind, context, File(context.noBackupFilesDir, "office/${tab.id}")) { darkPagesFor(tab.id) }
    }

    private fun watchDirty(id: String, session: DocumentSession) {
        dirtyWatchers.remove(id)?.cancel()
        dirtyWatchers[id] = scope.launch {
            session.dirty.collect { dirty ->
                if (!dirty) return@collect
                mutex.withLock {
                    val tab = _tabs.value.firstOrNull { it.id == id } ?: return@withLock
                    if (session.dirty.value && !tab.dirty) updateTab(tab.copy(dirty = true))
                }
                scheduleRecovery(id, session)
            }
        }
    }

    /** Debounced recovery copy while the user edits. */
    private fun scheduleRecovery(id: String, session: DocumentSession) {
        recoveryJobs.remove(id)?.cancel()
        recoveryJobs[id] = scope.launch {
            delay(RECOVERY_DEBOUNCE_MS)
            var initial = true
            var paused = false
            while (true) {
                if (!initial && !paused && session is TextSession && _activeId.value == id &&
                    savePrefs.getBoolean("timedText", false) && session.dirty.value) {
                    // TextSession compares edits made during the write with the staged snapshot.
                    // For other engines only refresh a private recovery copy until explicit close.
                    val result = autoSaveOnClose(id)
                    if (result == SaveResult.Saved) return@launch
                    paused = true
                    if (result != null) {
                        android.widget.Toast.makeText(context, "Auto-save paused. Review changes before saving.", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
                mutex.withLock {
                    val tab = _tabs.value.firstOrNull { it.id == id } ?: return@launch
                    if ((_sessions.value[id] as? SessionState.Ready)?.session !== session ||
                        (!tab.dirty && !session.dirty.value)) return@launch
                    checkpoint(tab, session)
                }
                initial = false
                delay(savePrefs.getInt("recoverySeconds", 60).coerceIn(30, 300) * 1000L)
            }
        }
    }

    private suspend fun checkpoint(tab: TabEntity, session: DocumentSession): Boolean {
        var updated = tab.copy(viewState = session.captureViewState() ?: tab.viewState)
        if (tab.dirty || session.dirty.value) {
            runCatching {
                val dir = File(recoveryRoot, tab.id).apply { mkdirs() }
                val target = File(dir, "recovery-" + (tab.workingCopyPath?.let { File(it).name } ?: "document"))
                val temp = File(dir, target.name + ".tmp")
                session.writeTo(temp)
                if (!temp.renameTo(target)) {
                    temp.delete()
                    throw IOException("Cannot replace recovery copy")
                }
                updated = updated.copy(dirty = true, recoveryPath = target.path, recoveryUpdatedAt = System.currentTimeMillis())
            }.onFailure {
                Log.e(TAG, "recovery copy failed for ${tab.displayName}", it)
                return false
            }
        }
        updateTab(updated)
        return true
    }

    private suspend fun park(id: String): Boolean {
        val session = (_sessions.value[id] as? SessionState.Ready)?.session
        // Pending marks only exist in the live session. A failed snapshot can also
        // leave the previous snapshot behind, so its existence is not enough.
        if (session is PdfSession && session.marks.value.isNotEmpty()) return false
        if (session != null && !checkpoint(currentTab(id), session)) return false
        unload(id)
        return true
    }

    private suspend fun unload(id: String) {
        dirtyWatchers.remove(id)?.cancel()
        recoveryJobs.remove(id)?.cancel()
        (_sessions.value[id] as? SessionState.Ready)?.session?.let { runCatching { it.close() } }
        _sessions.update { it - id }
    }

    /**
     * Parks sessions of [tab]'s engine so that loading it stays within budget. This must happen
     * before the load: the Office engine drops its previous document as soon as it opens the
     * next, so that document has to be checkpointed and closed first.
     */
    private suspend fun makeRoomFor(tab: TabEntity): Boolean {
        _sessions.value.keys
            .mapNotNull { id -> _tabs.value.firstOrNull { it.id == id } }
            .filter { it.id != tab.id && it.kind.engine == tab.kind.engine }
            .sortedByDescending { it.lastActiveAt }
            .drop(budget.limitFor(tab.kind.engine) - 1)
            .forEach { other ->
                if (!park(other.id)) {
                    val message = "Finish editing and save ${other.displayName} first, then select this tab again."
                    _sessions.update { it + (tab.id to SessionState.Failed(message)) }
                    return false
                }
            }
        return true
    }

    private suspend fun enforceBudget(keep: String) {
        for (engine in DocumentKind.Engine.entries) {
            val hot = _sessions.value.keys
                .mapNotNull { id -> _tabs.value.firstOrNull { it.id == id } }
                .filter { it.kind.engine == engine }
                .sortedByDescending { if (it.id == keep) Long.MAX_VALUE else it.lastActiveAt }
            hot.drop(budget.limitFor(engine)).forEach { park(it.id) }
        }
    }

    private suspend fun writeBack(tab: TabEntity, target: Uri, checkExternal: Boolean, saveAs: Boolean = false, automatic: Boolean = false): SaveResult {
        val session = (_sessions.value[tab.id] as? SessionState.Ready)?.session
            ?: return SaveResult.Failed("Document is not loaded")
        if (session is PdfSession && session.marks.value.isNotEmpty()) {
            return SaveResult.Failed("Tap Done to apply the pending annotation first.")
        }
        val dir = File(recoveryRoot, tab.id).apply { mkdirs() }
        val temp = File(dir, "save.tmp")
        return try {
            session.writeTo(temp)
            if (automatic && !matchesSource(tab, target)) return SaveResult.Conflict
            if (!privateTab(tab.id) && tab.uri == target.toString() && savePrefs.getBoolean("versionHistory", false)) {
                // Capture the provider's contents before an in-place save, including explicit overwrite.
                // If protection fails, leave the original intact and allow Save As.
                withContext(Dispatchers.IO) {
                    try {
                        val input = context.contentResolver.openInputStream(target)
                            ?: throw IOException("Source unavailable")
                        input.use { versions.record(tab.uri, DocumentKind.safeName(tab.displayName), it,savePrefs.getInt("keepVersions",5)) }
                    } catch (error: Exception) {
                        throw IOException("Could not keep a previous version. Use Save as or turn off version history.", error)
                    }
                }
            }
            val written = files.safeWrite(
                target, temp,
                expectedSize = tab.sourceSize.takeIf { checkExternal },
                expectedModified = tab.sourceModified.takeIf { checkExternal },
            )
            // The provider's size column may still be stale; remember what we actually wrote.
            val meta = files.meta(target, tab.mimeType)
            val name = if (saveAs) meta.displayName else tab.displayName
            val grant = when {
                !saveAs -> tab.grant
                files.hasPersistedGrant(target) -> GrantType.PERSISTED
                else -> GrantType.TRANSIENT
            }
            val working = File(files.workingDir(tab.id), DocumentKind.safeName(name))
            withContext(Dispatchers.IO) { replaceCopy(temp, working) }
            // Save As changes only the new attachment's cached bytes and name.
            if (!privateTab(tab.id) && grant == GrantType.TRANSIENT) keepRecentCopy(target.toString(), working)
            session.markSaved()
            updateTab(currentTab(tab.id).copy(
                uri = target.toString(), displayName = name, grant = grant, workingCopyPath = working.path,
                mimeType = if (saveAs) meta.mimeType ?: tab.mimeType else tab.mimeType,
                dirty = session.dirty.value, recoveryPath = null, recoveryUpdatedAt = null, sourceSize = written, sourceModified = meta.lastModified,
            ))
            tab.recoveryPath?.let { File(it).delete() }
            _restored.update { it - tab.id }
            if (session.dirty.value) scheduleRecovery(tab.id, session)
            SaveResult.Saved
        } catch (e: ExternalChangeException) {
            SaveResult.Conflict
        } catch (e: SecurityException) {
            SaveResult.NeedsSaveAs
        } catch (e: Exception) {
            Log.e(TAG, "save ${tab.displayName}", e)
            SaveResult.Failed(e.message ?: e.javaClass.simpleName)
        } finally {
            temp.delete()
        }
    }

    private companion object {
        const val TAG = "TabManager"
        const val RECOVERY_DEBOUNCE_MS = 2_000L
        const val MAX_RECENT_COPIES = 20
        const val RECENT_COPIES_BUDGET = 400L * 1024 * 1024
    }
}
