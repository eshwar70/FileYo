// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app

import android.content.ClipData
import androidx.compose.runtime.mutableStateOf
import dev.offlineoffice.app.doc.Attachment
import dev.offlineoffice.app.doc.FileAccess
import dev.offlineoffice.app.ui.PicturePreview
import dev.offlineoffice.app.ui.LibraryPreview
import dev.offlineoffice.app.ui.AttachmentInbox
import dev.offlineoffice.app.ui.SharedTextDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import dev.offlineoffice.app.data.Settings
import dev.offlineoffice.app.doc.DocumentKind
import dev.offlineoffice.app.doc.NewFile
import dev.offlineoffice.app.doc.NewFileType
import dev.offlineoffice.app.doc.verifiedWrite
import dev.offlineoffice.app.tabs.OpenOrigin
import dev.offlineoffice.app.tabs.SaveResult
import dev.offlineoffice.app.ui.AppRoot
import dev.offlineoffice.app.ui.AppTheme
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The system's "save as" picker for one file: input is (MIME type, suggested name). */
internal class CreateTypedDocument : ActivityResultContract<Pair<String, String>, Uri?>() {
    override fun createIntent(context: Context, input: Pair<String, String>) =
        Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType(input.first)
            .putExtra(Intent.EXTRA_TITLE, input.second)

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? = intent?.takeIf { resultCode == android.app.Activity.RESULT_OK }?.data
}

/**
 * The type to give the "save as" picker for [name]. Android works out the file's extension from
 * this type: with "any type" it treated a clash as "file.odt (1)", which nothing could open.
 * The type Android itself maps the extension to keeps it intact ("file (1).odt"); for an
 * extension it does not know, octet-stream keeps the name as typed.
 */
internal fun mimeForSaving(name: String): String {
    val ext = name.substringAfterLast('.', "").lowercase()
    return ext.takeIf { it.isNotEmpty() }?.let { MimeTypeMap.getSingleton().getMimeTypeFromExtension(it) } ?: "application/octet-stream"
}

class MainActivity : ComponentActivity() {

    private val app get() = application as OfficeApp

    internal var runShortcut:((Int, Boolean)->Boolean)?=null
    override fun onKeyShortcut(keyCode:Int,event:android.view.KeyEvent):Boolean{
        if(event.isCtrlPressed && !event.isAltPressed && event.repeatCount==0 &&
            runShortcut?.invoke(keyCode, event.isShiftPressed)==true)return true
        return super.onKeyShortcut(keyCode,event)
    }

    internal fun savedCopy(){confirmedSave.value++}
    private val confirmedSave=mutableStateOf(0)
    private val openingProblem = mutableStateOf<String?>(null)
    private val inbox = mutableStateOf<List<Uri>>(emptyList())
    private val note = mutableStateOf<String?>(null)
    private val preview = mutableStateOf<Triple<Uri,String,Boolean>?>(null)
    private var incomingType: String? = null
    private val openDocuments = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.size > 1) {
            incomingType = null
            inbox.value = uris
        } else uris.forEach { open(it, OpenOrigin.PICKER, null) }
    }

    /** The tab being saved with "Save as", and the name suggested for it. */
    private var pendingSaveAs: Pair<String, String>? = null
    private val createDocument = registerForActivityResult(CreateTypedDocument()) { uri ->
        val (tabId, suggested) = pendingSaveAs ?: return@registerForActivityResult
        pendingSaveAs = null
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            val result = app.tabs.saveAs(tabId, uri)
            if(result==SaveResult.Saved)confirmedSave.value++
            val saved = app.tabs.tabs.value.firstOrNull { it.id == tabId }?.displayName
            if (result == SaveResult.Saved && saved != null && saved != suggested) {
                // The picker does not replace a file whose name is typed in: Android picks a free
                // name instead. Say so, and how to replace a file.
                Toast.makeText(
                    this@MainActivity,
                    "Saved as \"$saved\": \"$suggested\" is already there. To replace a file, tap it in the list when saving.",
                    Toast.LENGTH_LONG,
                ).show()
            } else {
                reportSave(result)
            }
        }
    }

    /** A new file waiting for the user to pick where it goes (see [createNewFile]). */
    private var pendingNewFile: NewFile? = null
    private val createNewFile = registerForActivityResult(CreateTypedDocument()) { uri ->
        val file = pendingNewFile ?: return@registerForActivityResult
        pendingNewFile = null
        if (uri != null) lifecycleScope.launch { writeAndOpen(uri, file) }
    }

    /** A copy exported to the cache, waiting for the user to pick where it goes. */
    private var pendingExport: File? = null
    private val createExport = registerForActivityResult(CreateTypedDocument()) { uri ->
        val file = pendingExport ?: return@registerForActivityResult
        pendingExport = null
        if (uri == null) {
            file.delete()
            return@registerForActivityResult
        }
        lifecycleScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    verifiedWrite(file, { contentResolver.openOutputStream(uri, "wt") }, { contentResolver.openInputStream(uri) })
                }
            }
            file.delete()
            if(result.isSuccess)confirmedSave.value++
            Toast.makeText(this@MainActivity, if (result.isSuccess) "Copy exported" else "Could not export the file", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // The activity may be recreated (e.g. a window resize) while the save picker is open.
        savedInstanceState?.getString("pendingExport")?.takeIf { it.isNotBlank() }?.let { raw ->
            val safeName = File(raw).name
            if (safeName.isNotBlank() && safeName != "." && safeName != "..") pendingExport = File(cacheDir, "export/$safeName")
        }
        pendingSaveAs = savedInstanceState?.getStringArray(KEY_PENDING_SAVE_AS)?.takeIf { it.size >= 2 }?.let { it[0] to it[1] }
        pendingNewFile = savedInstanceState?.getStringArray(KEY_PENDING_NEW_FILE)?.takeIf { it.size >= 3 }?.let { NewFile(it[0], it[1], it[2].ifEmpty { null }) }
        setContent { dev.offlineoffice.app.ui.Personalize {
            val privateMode by app.settings.privateMode.collectAsState()
            androidx.compose.runtime.LaunchedEffect(privateMode) {
                if (privateMode) {
                    clearShareCache()
                    File(cacheDir, "export").deleteRecursively()
                }
            }
            androidx.compose.runtime.SideEffect {
                val secure=android.view.WindowManager.LayoutParams.FLAG_SECURE
                if(privateMode) window.addFlags(secure) else window.clearFlags(secure)
            }
            val mode by app.settings.theme.collectAsState()
            val dark = when (mode) {
                Settings.ThemeMode.SYSTEM -> isSystemInDarkTheme()
                Settings.ThemeMode.LIGHT -> false
                Settings.ThemeMode.DARK, Settings.ThemeMode.AMOLED -> true
            }
            // System bar icons follow the app theme, which may differ from the system's.
            DisposableEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose {}
            }
            AppTheme(dark, mode==Settings.ThemeMode.AMOLED) {
                val batch by inbox
                val current by preview
                val text by note
                if (batch.isNotEmpty()) AttachmentInbox(batch, incomingType, { inbox.value=emptyList() }) { chosen ->
                    val type = incomingType
                    inbox.value=emptyList()
                    chosen.forEach { open(it, if(type==null) OpenOrigin.PICKER else OpenOrigin.INTENT, type) }
                }
                current?.let { (uri,title,image) -> androidx.compose.runtime.key(uri) {
                    if(image) PicturePreview(uri,title){preview.value=null}
                    else LibraryPreview(uri,title,privateMode){preview.value=null}
                } }
                text?.let { SharedTextDialog(it){note.value=null} }
                openingProblem.value?.let { reason ->
                    dev.offlineoffice.app.ui.AttachmentProblem(reason,{openingProblem.value=null}){
                        openingProblem.value=null
                        openDocuments.launch(DocumentKind.pickerMimeTypes + Attachment.types.keys + "image/*")
                    }
                }
                AppRoot(
                    tabs = app.tabs,
                    confirmedSave=confirmedSave.value,
                    settings = app.settings,
                    onOpen = { openDocuments.launch(DocumentKind.pickerMimeTypes + Attachment.types.keys + "image/*") },
                    onNewFile = ::launchNewFile,
                    onSaveAs = ::launchSaveAs,
                    onShare = ::share,
                    onExport = ::exportOffice,
                    onPrint = ::printTab,
                    onMessage = { Toast.makeText(this, it, Toast.LENGTH_LONG).show() },
                )
            }
        }
        }
        if (savedInstanceState == null) handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("pendingExport", pendingExport?.name)
        pendingSaveAs?.let { outState.putStringArray(KEY_PENDING_SAVE_AS, arrayOf(it.first, it.second)) }
        pendingNewFile?.let { outState.putStringArray(KEY_PENDING_NEW_FILE, arrayOf(it.name, it.mimeType, it.templateAsset.orEmpty())) }
    }

    override fun onStop() {
        super.onStop()
        app.tabs.persistAll()
    }

    private fun launchNewFile(file: NewFile) {
        pendingNewFile = file
        createNewFile.launch(file.mimeType to file.name)
    }

    private suspend fun clearShareCache() {
        withContext(Dispatchers.IO) {
            File(cacheDir, "share").deleteRecursively()
        }
    }

    /** Writes the blank content of [file] (nothing for an empty file) to [uri], then opens it. */
    private suspend fun writeAndOpen(uri: Uri, file: NewFile) {
        val written = runCatching {
            withContext(Dispatchers.IO) {
                val out = contentResolver.openOutputStream(uri, "wt")
                    ?: throw java.io.IOException("Destination cannot be opened for writing")
                out.use { stream ->
                    file.templateAsset?.let { asset -> assets.open(asset).use { it.copyTo(stream) } }
                }
            }
        }
        if (written.isFailure) {
            val reason = written.exceptionOrNull()?.message
            val msg = if (reason.isNullOrBlank()) "Could not create ${file.name}" else "Could not create ${file.name}: $reason"
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            return
        }
        confirmedSave.value++
        open(uri, OpenOrigin.PICKER, file.mimeType)
    }

    private fun launchSaveAs(tabId: String, suggestedName: String) {
        pendingSaveAs = tabId to suggestedName
        createDocument.launch(mimeForSaving(suggestedName) to suggestedName)
    }

    /**
     * Sends the document, with any unsaved edits (as a PDF with [asPdf]), to another app.
     * The copy lives in the cache until the next share; the original is not changed.
     */
    private fun share(tabId: String, displayName: String, asPdf: Boolean) {
        lifecycleScope.launch {
            val name = DocumentKind.safeName(if (asPdf) displayName.substringBeforeLast('.') + ".pdf" else displayName)
            val dir = File(cacheDir, "share").apply { deleteRecursively(); mkdirs() }
            val file = File(dir, name)
            runCatching { app.tabs.exportCopy(tabId, file, asPdf) }.onFailure {
                Toast.makeText(this@MainActivity, "Could not share: ${it.message}", Toast.LENGTH_LONG).show()
                return@launch
            }
            val uri = FileProvider.getUriForFile(this@MainActivity, "$packageName.files", file)
            val type = if (asPdf) "application/pdf" else MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "application/octet-stream"
            val send = Intent(Intent.ACTION_SEND).apply {
                setType(type)
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri(name, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(send, null))
        }
    }

    private var exporting = false

    private fun exportOffice(tabId: String, displayName: String, type: NewFileType) {
        if (exporting || pendingExport != null) return
        exporting = true
        lifecycleScope.launch {
            val dir = File(cacheDir, "export").apply { mkdirs() }
            val file = File(dir, "export.${type.extension}")
            try {
                app.tabs.convertOffice(tabId, file)
                pendingExport = file
                createExport.launch(type.mimeType to (displayName.substringBeforeLast('.') + "." + type.extension))
            } catch (e: Exception) {
                pendingExport = null
                file.delete()
                Toast.makeText(this@MainActivity, "Could not export: ${e.message}", Toast.LENGTH_LONG).show()
            } finally {
                exporting = false
            }
        }
    }

    private fun printTab(tabId: String, name: String, office: Boolean) {
        lifecycleScope.launch {
            val snapshot = File(cacheDir, "print-${java.util.UUID.randomUUID()}.pdf")
            runCatching {
                app.tabs.exportCopy(tabId, snapshot, asPdf = office)
                printSnapshot(snapshot, name.substringBeforeLast('.') + ".pdf")
            }.onFailure {
                snapshot.delete()
                Toast.makeText(this@MainActivity, "Cannot print this file. Check that it is open and unlocked.", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun handleIntent(intent: Intent?) {
        intent ?: return
        val uris = runCatching {
            when (intent.action) {
                Intent.ACTION_VIEW, Intent.ACTION_EDIT -> listOfNotNull(intent.data)
                Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE -> {
                    val streams = if (intent.action == Intent.ACTION_SEND) {
                        listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
                    } else {
                        // On API 31–33 IntentCompat does not check the class of each list item.
                        IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                            .orEmpty().filterIsInstance<Uri>()
                    }
                    // Some shares supply files only as ClipData. Prefer EXTRA_STREAM when
                    // available to avoid opening preview thumbnails as additional documents.
                    streams.ifEmpty {
                        val clip = intent.clipData
                        if (clip == null) listOfNotNull(intent.data)
                        else (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }
                    }
                }
                else -> return
            }.filter { it.scheme == "content" && !it.authority.isNullOrBlank() }
        }.getOrDefault(emptyList())
        if (uris.isEmpty()) {
            if (intent.action == Intent.ACTION_SEND) {
                val shared = runCatching { intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString() }.getOrNull()
                if (!shared.isNullOrBlank()) { note.value = shared; return }
            }
            Toast.makeText(this, "No readable attachment. Try Open file instead.", Toast.LENGTH_LONG).show()
            return
        }
        if (uris.size>1) {
            incomingType=intent.type
            inbox.value=uris
        } else open(uris.first(),OpenOrigin.INTENT,intent.type)
    }

    private fun open(uri: Uri, origin: OpenOrigin, mimeHint: String?) {
        lifecycleScope.launch {
            app.ready.await()
            runCatching {
                val meta=FileAccess(this@MainActivity).meta(uri,mimeHint)
                val ext=meta.displayName.substringAfterLast('.', "").lowercase()
                val image=ext in Attachment.images || (ext !in Attachment.previews && meta.mimeType?.startsWith("image/")==true && DocumentKind.detect(meta.displayName,null)==null)
                if (image || ext in Attachment.previews) preview.value=Triple(uri,meta.displayName,image && ext !in Attachment.previews)
                else app.tabs.open(uri, origin, mimeHint, meta)
            }
                .onFailure { openingProblem.value=dev.offlineoffice.app.doc.attachmentError(it) }
        }
    }

    private fun reportSave(result: SaveResult) {
        val text = when (result) {
            SaveResult.Saved -> "Saved"
            is SaveResult.Failed -> "Save failed: ${result.message}"
            SaveResult.NeedsSaveAs -> "Cannot write to this location. Choose Save as and try another folder."
            SaveResult.Conflict -> "The selected document changed. Choose another location."
        }
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    }

    private companion object {
        const val KEY_PENDING_SAVE_AS = "pendingSaveAs"
        const val KEY_PENDING_NEW_FILE = "pendingNewFile"
    }
}
