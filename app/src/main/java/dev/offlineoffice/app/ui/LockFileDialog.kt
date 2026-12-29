// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import android.net.Uri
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
import dev.offlineoffice.app.doc.LockResult
import dev.offlineoffice.app.doc.applyOfficeLocks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Tools Hub screen for adding editing/read-only protection locks to Word, Excel, or PowerPoint
 * OOXML files. Always saves a new protected copy, leaving the original file untouched.
 */
@Composable
internal fun LockFilePane(close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var sourceUri by remember { mutableStateOf<Uri?>(null) }
    var sourceName by remember { mutableStateOf("") }
    var sourceMime by remember { mutableStateOf("application/octet-stream") }
    var localSource by remember { mutableStateOf<File?>(null) }
    var lockSummary by remember { mutableStateOf<String?>(null) }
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
        lockSummary = null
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
                val temp = File(context.cacheDir, "protect-src-${System.nanoTime()}.$ext")
                withContext(Dispatchers.IO) {
                    val input = context.contentResolver.openInputStream(uri)
                        ?: throw IllegalStateException("Could not read selected file.")
                    input.use { src -> temp.outputStream().use { src.copyTo(it) } }
                }
                localSource = temp
                lockSummary = when (ext) {
                    "docx", "docm", "dotx", "dotm" ->
                        "Adds read-only document editing protection (word/settings.xml)."
                    "xlsx", "xlsm", "xltx", "xltm" ->
                        "Adds workbook structure protection and protects all worksheets."
                    "pptx", "pptm", "potx", "potm" ->
                        "Adds read-only modify protection verifier (ppt/presentation.xml)."
                    else -> null
                }
                if (lockSummary == null) {
                    error = "Unsupported format. Select a Word, Excel, or PowerPoint OOXML file."
                }
            } catch (e: Exception) {
                error = e.message ?: "Could not read the selected file."
            } finally {
                busy = false
            }
        }
    }

    val saveLocked = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(sourceMime),
    ) { targetUri ->
        val src = localSource ?: return@rememberLauncherForActivityResult
        if (targetUri == null) return@rememberLauncherForActivityResult
        busy = true
        error = null
        status = null
        scope.launch {
            val outTemp = File(context.cacheDir, "protect-out-${System.nanoTime()}.${src.extension}")
            try {
                val pw = password.takeIf { it.isNotEmpty() }
                when (val result = withContext(Dispatchers.IO) { applyOfficeLocks(src, outTemp, pw) }) {
                    is LockResult.Locked -> {
                        withContext(Dispatchers.IO) {
                            val out = context.contentResolver.openOutputStream(targetUri, "wt")
                                ?: throw IllegalStateException("Could not open destination for writing.")
                            out.use { dst -> outTemp.inputStream().use { it.copyTo(dst) } }
                        }
                        status = "Applied: ${result.appliedLocks.joinToString(", ")}. Locked copy saved."
                        Toast.makeText(context, "Locked copy saved", Toast.LENGTH_SHORT).show()
                    }
                    is LockResult.Error -> {
                        error = result.message
                    }
                }
            } catch (e: Exception) {
                error = e.message ?: "Could not lock file."
            } finally {
                outTemp.delete()
                busy = false
            }
        }
    }

    val suggestedName = remember(sourceName) {
        if (sourceName.isBlank()) "locked"
        else {
            val dot = sourceName.lastIndexOf('.')
            if (dot > 0) "${sourceName.substring(0, dot)} (locked)${sourceName.substring(dot)}"
            else "$sourceName (locked)"
        }
    }

    ToolWindow("Lock file (protect)", close) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Add read-only editing protection to unencrypted Word (.docx), Excel (.xlsx), " +
                    "and PowerPoint (.pptx) files. FileYo always saves a new protected copy and " +
                    "leaves the original file unchanged.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            OutlinedButton(
                onClick = {
                    pickFile.launch(
                        arrayOf(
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
                Text(if (sourceUri == null) "Select file to protect" else "Change file ($sourceName)")
            }

            if (busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }

            lockSummary?.let { summary ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Protection to apply", style = MaterialTheme.typography.titleSmall)
                        Text(summary, style = MaterialTheme.typography.bodySmall)
                    }
                }

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Optional password (SHA-512)") },
                    supportingText = { Text("Leave blank for a read-only lock without a password.") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            val canLock = localSource != null && !busy && lockSummary != null

            Button(
                onClick = { saveLocked.launch(suggestedName) },
                enabled = canLock,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Lock & save protected copy")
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
