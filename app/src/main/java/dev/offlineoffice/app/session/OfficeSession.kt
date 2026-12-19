// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.session

import android.content.Context
import dev.offlineoffice.app.doc.DocumentKind
import dev.offlineoffice.app.text.WordCounter
import dev.offlineoffice.office.OfficeClient
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Word/Excel/PowerPoint session backed by the Office engine. The engine edits a copy of its
 * own in [workDir] in place; saving and recovery copies are taken from that copy after the
 * engine has saved it.
 */
class OfficeSession(
    override val tabId: String,
    override val kind: DocumentKind,
    private val context: Context,
    private val workDir: File,
    /** Whether the page should open in the dark theme. */
    private val darkTheme: () -> Boolean,
) : DocumentSession, DocumentTools, PdfExport, SaveAdvice {
    override var prefersSaveAsNew = false
        private set
    override fun suggestedSaveName(displayName: String) =
        displayName.substringBeforeLast('.') + "-copy." + displayName.substringAfterLast('.',working.extension)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Edited since the last save to the original. The engine's own flag also resets on recovery copies. */
    private val _dirty = MutableStateFlow(false)
    override val dirty: StateFlow<Boolean> = _dirty.asStateFlow()

    /** The engine edits this copy in place. */
    private lateinit var working: File
    internal suspend fun headings() = withContext(Dispatchers.IO) {
        // Export current edits to a disposable snapshot. Never change the original or its dirty flag.
        val snapshot=if(document.modified.value) File(workDir,"outline-"+java.util.UUID.randomUUID()+".docx") else null
        try {
            snapshot?.let { document.exportFile(it) }
            (snapshot?:working).inputStream().use { dev.offlineoffice.app.doc.wordOutline(it) }
                .lineSequence().filter { it.startsWith("#") && it.trimStart('#',' ').isNotEmpty() }
                .take(300).map { it.take(180) }.toList()
        } finally { snapshot?.delete() }
    }
    internal fun savedPresentation():File? = working.takeIf {
        it.extension.equals("pptx",true) && !document.modified.value
    }
    internal suspend fun readCues() = withContext(Dispatchers.IO) { dev.offlineoffice.app.doc.speakerNotes(working) }

    lateinit var document: OfficeClient
        private set

    /** Formats the engine can import but not write back (Apple iWork, WordPerfect…) open read-only. */
    val readOnly: Boolean get() = DocumentKind.isImportOnly(working.name)

    override val findRequests = findRequestFlow()

    /** Writer's last document totals: its line shows only the selection while text is selected. */
    private var lastTotals: Count? = null

    override suspend fun load(file: File, viewState: String?) {
        val ext = file.extension.ifEmpty { kind.extensions.first() }
        working = File(workDir, "document.$ext")
        withContext(Dispatchers.IO) {
            workDir.deleteRecursively()
            workDir.mkdirs()
            file.copyTo(working)
            prefersSaveAsNew = ext.lowercase() in setOf("docm","xlsm","pptm","dot","dotm","dotx","xlt","xltm","xltx","pot","potm","potx","ppsm","ott","ots","otp") ||
                runCatching { java.util.zip.ZipFile(working).use { archive ->
                    archive.entries().asSequence().any {
                        it.name.startsWith("_xmlsignatures/") || it.name.endsWith("vbaProject.bin", true) ||
                            it.name.contains("/externalLinks/") || it.name.contains("/pivotTables/")
                    }
                } }.getOrDefault(false)
        }
        document = OfficeClient(context)
        scope.launch { document.modified.collect { if (it) _dirty.value = true } }
        scope.launch { document.wordCount.collect { line -> line?.let(WriterWordCount::parse)?.let { lastTotals = it } } }
        val view=viewState?.let { runCatching { org.json.JSONObject(it) }.getOrNull() }
        document.open(working, darkTheme = darkTheme(), readOnly = readOnly,
            part=view?.optInt("part") ?: 0,zoom=view?.optInt("officeZoom") ?: 0,cell=view?.optString("officeCell").orEmpty())
    }

    override fun captureViewState(): String? {
        if(!::document.isInitialized)return null
        val page=document.page.value ?:return null
        return org.json.JSONObject().put("part",page.first).put("officeZoom",document.zoomLevel).put("officeCell",document.activeCell).toString()
    }

    override suspend fun wordCount(): WordCount {
        if (document.state.value != OfficeClient.State.Ready) return WordCount(null, null, "The document is still opening.")
        val selected = runCatching { document.selectedText() }.getOrNull()
        val selection = selected?.takeIf { it.isNotBlank() }?.let { withContext(Dispatchers.Default) { Count(WordCounter.count(it), WordCounter.countChars(it)) } }
        val total = if (kind == DocumentKind.WORD) lastTotals else null
        val note = when {
            selected == null -> "The selection could not be read."
            total == null && kind == DocumentKind.WORD -> "Document totals appear once the document has finished laying out."
            total == null -> "Totals are counted for text documents. Select cells or text to count them."
            else -> null
        }
        return WordCount(total, selection, note)
    }

    override suspend fun writeTo(target: File) {
        // The engine refuses to save an unmodified document; its file is then already current
        // (as loaded, or as of the engine's last save).
        if (document.modified.value) document.save()
        withContext(Dispatchers.IO) { working.copyTo(target, overwrite = true) }
    }

    override suspend fun exportPdf(target: File) {
        document.exportFile(target)
    }

    override fun markSaved() {
        _dirty.value = false
    }

    override suspend fun close() {
        scope.cancel()
        try {
            if (::document.isInitialized) document.close()
        } finally {
            withContext(Dispatchers.IO) { workDir.deleteRecursively() }
        }
    }
}
