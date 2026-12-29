// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import android.net.Uri
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import dev.offlineoffice.app.doc.FileAccess
import dev.offlineoffice.app.doc.UnlockResult
import dev.offlineoffice.app.doc.inspectOfficeLocks
import dev.offlineoffice.app.doc.removeOfficeLocks
import dev.offlineoffice.app.session.PdfSession
import dev.offlineoffice.pdf.PdfDocument
import dev.offlineoffice.pdf.PdfOpenException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Confirmation dialog to save an unlocked copy of the currently open PDF session.
 * Leaves the original file untouched.
 */
@Composable
internal fun ActivePdfUnlockDialog(
    displayName: String,
    session: PdfSession,
    onDismiss: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val baseName = displayName.removeSuffix(".pdf").removeSuffix(".PDF").trimEnd()
    val suggested = "$baseName (unlocked).pdf"

    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf"),
    ) { targetUri ->
        if (targetUri == null) return@rememberLauncherForActivityResult
        working = true
        error = null
        scope.launch {
            val temp = File(context.cacheDir, "unlock-${System.nanoTime()}.pdf")
            try {
                session.saveUnlockedCopy(temp)
                withContext(Dispatchers.IO) {
                    val out = context.contentResolver.openOutputStream(targetUri, "wt")
                        ?: throw IllegalStateException("Could not open destination file for writing.")
                    out.use { stream -> temp.inputStream().use { it.copyTo(stream) } }
                }
                onMessage("Saved unlocked copy: $suggested")
                onDismiss()
            } catch (e: Exception) {
                error = e.message ?: "Could not remove PDF security."
            } finally {
                temp.delete()
                working = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!working) onDismiss() },
        title = { Text("Remove file lock") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Save a new copy of \"$displayName\" without its password or permission restrictions. " +
                        "The original file will not be changed.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "Only unlock files you own or have permission to modify.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (working) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { saveLauncher.launch(suggested) },
                enabled = !working,
            ) { Text("Save unlocked copy") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !working) { Text("Cancel") }
        },
    )
}

/**
 * Tools Hub screen for removing file locks / editing restrictions from PDF, Word,
 * Excel, or PowerPoint files. Always writes a separate unlocked copy.
 */
@Composable
internal fun RemoveLockPane(close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var sourceUri by remember { mutableStateOf<Uri?>(null) }
    var sourceName by remember { mutableStateOf("") }
    var sourceMime by remember { mutableStateOf("application/octet-stream") }
    var localSource by remember { mutableStateOf<File?>(null) }
    var detectedLocks by remember { mutableStateOf<List<String>>(emptyList()) }
    var isPdf by remember { mutableStateOf(false) }
    var needsPassword by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose { localSource?.delete() }
    }

    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        status = null
        error = null
        detectedLocks = emptyList()
        needsPassword = false
        password = ""
        sourceUri = uri
        scope.launch {
            val prev = localSource
            localSource = null
            withContext(Dispatchers.IO) { prev?.delete() }
            try {
                val meta = FileAccess(context).meta(uri)
                sourceName = meta.displayName
                sourceMime = meta.mimeType ?: "application/octet-stream"
                val ext = meta.displayName.substringAfterLast('.', "").lowercase()
                val temp = File(context.cacheDir, "lock-src-${System.nanoTime()}.$ext")
                withContext(Dispatchers.IO) {
                    val input = context.contentResolver.openInputStream(uri)
                        ?: throw IllegalStateException("Could not read selected file.")
                    input.use { src -> temp.outputStream().use { src.copyTo(it) } }
                }
                localSource = temp
                isPdf = ext == "pdf" || sourceMime == "application/pdf"
                if (isPdf) {
                    val locked = withContext(Dispatchers.IO) {
                        try {
                            ParcelFileDescriptor.open(temp, ParcelFileDescriptor.MODE_READ_ONLY).use {
                                PdfDocument.open(it, null).close()
                            }
                            false
                        } catch (e: PdfOpenException) {
                            if (e.needsPassword) true else throw e
                        }
                    }
                    needsPassword = locked
                    detectedLocks = if (locked) {
                        listOf("PDF password protection (enter password below to unlock)")
                    } else {
                        listOf("PDF security/restrictions check (saves a clean unlocked copy)")
                    }
                } else {
                    val locks = withContext(Dispatchers.IO) { inspectOfficeLocks(temp) }
                    detectedLocks = locks
                    if (locks.isEmpty()) {
                        status = "No editing/protection locks found in this file."
                    }
                }
            } catch (e: Exception) {
                error = e.message ?: "Could not inspect the selected file."
            } finally {
                busy = false
            }
        }
    }

    val saveUnlocked = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(if (isPdf) "application/pdf" else sourceMime),
    ) { targetUri ->
        val src = localSource ?: return@rememberLauncherForActivityResult
        if (targetUri == null) return@rememberLauncherForActivityResult
        busy = true
        error = null
        status = null
        scope.launch {
            val outTemp = File(context.cacheDir, "lock-out-${System.nanoTime()}.${src.extension}")
            try {
                if (isPdf) {
                    withContext(Dispatchers.IO) {
                        val pw = password.takeIf { needsPassword }
                        ParcelFileDescriptor.open(src, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                            PdfDocument.open(pfd, pw).use { doc ->
                                doc.saveUnlockedTo(outTemp)
                            }
                        }
                    }
                    withContext(Dispatchers.IO) {
                        val out = context.contentResolver.openOutputStream(targetUri, "wt")
                            ?: throw IllegalStateException("Could not open destination for writing.")
                        out.use { dst -> outTemp.inputStream().use { it.copyTo(dst) } }
                    }
                    status = "Unlocked PDF copy saved successfully."
                    Toast.makeText(context, "Unlocked PDF saved", Toast.LENGTH_SHORT).show()
                } else {
                    when (val result = withContext(Dispatchers.IO) { removeOfficeLocks(src, outTemp) }) {
                        is UnlockResult.Unlocked -> {
                            withContext(Dispatchers.IO) {
                                val out = context.contentResolver.openOutputStream(targetUri, "wt")
                                    ?: throw IllegalStateException("Could not open destination for writing.")
                                out.use { dst -> outTemp.inputStream().use { it.copyTo(dst) } }
                            }
                            status = "Removed: ${result.removedLocks.joinToString(", ")}. Unlocked copy saved."
                            Toast.makeText(context, "File lock removed", Toast.LENGTH_SHORT).show()
                        }
                        is UnlockResult.NoLocksFound -> {
                            status = "No editing/protection locks were found to remove."
                        }
                        is UnlockResult.Error -> {
                            error = result.message
                        }
                    }
                }
            } catch (e: PdfOpenException) {
                error = if (e.needsPassword) "Incorrect password. Please try again." else (e.message ?: "Could not open PDF.")
            } catch (e: Exception) {
                error = e.message ?: "Could not remove file lock."
            } finally {
                outTemp.delete()
                busy = false
            }
        }
    }

    val suggestedName = remember(sourceName) {
        if (sourceName.isBlank()) "unlocked"
        else {
            val dot = sourceName.lastIndexOf('.')
            if (dot > 0) "${sourceName.substring(0, dot)} (unlocked)${sourceName.substring(dot)}"
            else "$sourceName (unlocked)"
        }
    }

    ToolWindow("Remove file lock", close) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Remove password security from PDFs (with the password or owner-only restrictions) " +
                    "or strip editing/sheet/read-only locks from Word (.docx), Excel (.xlsx), and PowerPoint (.pptx) files. " +
                    "FileYo always saves a new unlocked copy and leaves the original file unchanged.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            OutlinedButton(
                onClick = {
                    pickFile.launch(
                        arrayOf(
                            "application/pdf",
                            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                            "application/vnd.openxmlformats-officedocument.wordprocessingml.template",
                            "application/vnd.ms-word.document.macroenabled.12",
                            "application/vnd.ms-word.template.macroenabled.12",
                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                            "application/vnd.openxmlformats-officedocument.spreadsheetml.template",
                            "application/vnd.ms-excel.sheet.macroenabled.12",
                            "application/vnd.ms-excel.template.macroenabled.12",
                            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                            "application/vnd.openxmlformats-officedocument.presentationml.template",
                            "application/vnd.ms-powerpoint.presentation.macroenabled.12",
                            "application/vnd.ms-powerpoint.template.macroenabled.12",
                        ),
                    )
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (sourceUri == null) "Select locked file" else "Change file ($sourceName)")
            }

            if (busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }

            if (detectedLocks.isNotEmpty()) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Detected security", style = MaterialTheme.typography.titleSmall)
                        detectedLocks.forEach {
                            Text("• $it", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            if (isPdf && needsPassword) {
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("PDF password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            val canUnlock = localSource != null && !busy &&
                (isPdf && (!needsPassword || password.isNotEmpty()) || (!isPdf && detectedLocks.isNotEmpty()))

            Button(
                onClick = { saveUnlocked.launch(suggestedName) },
                enabled = canUnlock,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Remove lock & save unlocked copy")
            }

            status?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
            error?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}
