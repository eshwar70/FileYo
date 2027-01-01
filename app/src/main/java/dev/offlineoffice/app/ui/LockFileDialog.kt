// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.offlineoffice.app.doc.FileAccess
import dev.offlineoffice.app.doc.LockResult
import dev.offlineoffice.app.doc.applyOfficeLocks
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Tools Hub screen for adding editing/read-only protection locks to Word, Excel, or PowerPoint
 * OOXML files. Supports single-file and batch OOXML locking into a chosen folder. Always saves
 * new protected copies, leaving original files untouched.
 */
@Composable
internal fun LockFilePane(close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var batchMode by remember { mutableStateOf(false) }

    // Single-file state
    var sourceUri by remember { mutableStateOf<Uri?>(null) }
    var sourceName by remember { mutableStateOf("") }
    var sourceMime by remember { mutableStateOf("application/octet-stream") }
    var localSource by remember { mutableStateOf<File?>(null) }
    var lockSummary by remember { mutableStateOf<String?>(null) }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    // Batch state
    var batchFiles by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var batchTree by remember { mutableStateOf<Uri?>(null) }
    var batchFolderName by remember { mutableStateOf("") }
    var batchProgress by remember { mutableStateOf<String?>(null) }
    var batchSummary by remember { mutableStateOf<BatchSecuritySummary?>(null) }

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

    val pickBatchFiles = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) {
            batchFiles = uris.distinct()
            batchSummary = null
            error = null
        }
    }

    val pickBatchFolder = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            batchTree = uri
            batchSummary = null
            error = null
            scope.launch {
                batchFolderName = withContext(Dispatchers.IO) {
                    securityFolderLabel(context.contentResolver, uri)
                }
            }
        }
    }

    val suggestedName = remember(sourceName) { securityCopyName(sourceName, "locked") }

    ToolWindow("Lock file (protect)", close) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SecurityModeToggle(
                batchMode = batchMode,
                enabled = !busy,
                onSelect = { next ->
                    batchMode = next
                    error = null
                    status = null
                },
            )

            if (!batchMode) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SecuritySectionLabel("Overview")
                    SecurityCard {
                        Text(
                            "Add read-only editing protection to unencrypted Word (.docx), Excel (.xlsx), " +
                                "and PowerPoint (.pptx) files. FileYo always saves a new protected copy and " +
                                "leaves the original file unchanged.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SecuritySectionLabel("Source file")
                    SecurityCard {
                        OutlinedButton(
                            onClick = { pickFile.launch(OOXML_MIME_TYPES) },
                            enabled = !busy,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                if (sourceUri == null) "Select file to protect" else "Change file ($sourceName)",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (busy) {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                        }
                    }
                }

                lockSummary?.let { summary ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SecuritySectionLabel("Protection to apply")
                        SecurityCard {
                            Text(summary, style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SecuritySectionLabel("Password (optional)")
                        SecurityCard {
                            OutlinedTextField(
                                value = password,
                                onValueChange = { password = it },
                                label = { Text("Optional password (SHA-512)") },
                                supportingText = { Text("Leave blank for a read-only lock without a password.") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                visualTransformation = PasswordVisualTransformation(),
                                enabled = !busy,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                val canLock = localSource != null && !busy && lockSummary != null

                Button(
                    onClick = { saveLocked.launch(suggestedName) },
                    enabled = canLock,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Lock & save protected copy")
                }

                status?.let {
                    SecurityCard {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SecuritySectionLabel("Batch protect")
                    SecurityCard {
                        Text(
                            "Select multiple Word (.docx), Excel (.xlsx), or PowerPoint (.pptx) files and a destination folder. " +
                                "FileYo creates protected copies and leaves the originals unchanged.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SecuritySectionLabel("Files & destination")
                    SecurityCard {
                        OutlinedButton(
                            onClick = { pickBatchFiles.launch(OOXML_MIME_TYPES) },
                            enabled = !busy,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                if (batchFiles.isEmpty()) "Select OOXML files"
                                else "Selected ${batchFiles.size} ${if (batchFiles.size == 1) "file" else "files"}",
                            )
                        }
                        OutlinedButton(
                            onClick = { pickBatchFolder.launch(null) },
                            enabled = !busy,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                if (batchTree == null) "Choose destination folder"
                                else "Folder: ${batchFolderName.ifBlank { "Selected" }}",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (busy) {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            batchProgress?.let {
                                Text(
                                    it,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SecuritySectionLabel("Shared password (optional)")
                    SecurityCard {
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("Optional password (SHA-512)") },
                            supportingText = { Text("Applied to all selected files. Leave blank for read-only locks.") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            visualTransformation = PasswordVisualTransformation(),
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                Button(
                    onClick = {
                        val destTree = batchTree ?: return@Button
                        val files = batchFiles
                        val pw = password.takeIf { it.isNotEmpty() }
                        busy = true
                        error = null
                        batchSummary = null
                        batchProgress = "Preparing ${files.size} files…"
                        scope.launch {
                            var succeeded = 0
                            var skipped = 0
                            var failed = 0
                            val lines = mutableListOf<String>()
                            val access = FileAccess(context)
                            try {
                                for ((index, uri) in files.withIndex()) {
                                    batchProgress = "Locking ${index + 1} of ${files.size}…"
                                    val srcTemp = File(context.cacheDir, "batch-lock-src-${System.nanoTime()}.tmp")
                                    val outTemp = File(context.cacheDir, "batch-lock-out-${System.nanoTime()}.tmp")
                                    try {
                                        val line = withContext(Dispatchers.IO) {
                                            val meta = access.meta(uri)
                                            val ext = meta.displayName.substringAfterLast('.', "").lowercase()
                                            if (ext !in OOXML_EXTENSIONS) {
                                                skipped++
                                                return@withContext "Skipped · ${meta.displayName} (not OOXML)"
                                            }
                                            val input = context.contentResolver.openInputStream(uri)
                                                ?: throw IllegalStateException("Could not read file.")
                                            input.use { src -> srcTemp.outputStream().use { src.copyTo(it) } }
                                            when (val result = applyOfficeLocks(srcTemp, outTemp, pw)) {
                                                is LockResult.Locked -> {
                                                    val mime = meta.mimeType ?: "application/octet-stream"
                                                    val targetName = securityCopyName(meta.displayName, "locked")
                                                    val destUri = createUniqueDocInTree(
                                                        context.contentResolver,
                                                        destTree,
                                                        mime,
                                                        targetName,
                                                    )
                                                    val out = context.contentResolver.openOutputStream(destUri, "wt")
                                                        ?: throw IllegalStateException("Could not write destination.")
                                                    out.use { dst -> outTemp.inputStream().use { it.copyTo(dst) } }
                                                    succeeded++
                                                    "Locked · ${meta.displayName}"
                                                }
                                                is LockResult.Error -> {
                                                    failed++
                                                    "Failed · ${meta.displayName}: ${result.message}"
                                                }
                                            }
                                        }
                                        lines.add(line)
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        failed++
                                        lines.add("Failed · file ${index + 1}: ${e.message ?: "error"}")
                                    } finally {
                                        srcTemp.delete()
                                        outTemp.delete()
                                    }
                                }
                                batchSummary = BatchSecuritySummary(succeeded, skipped, failed, lines)
                                Toast.makeText(
                                    context,
                                    "Batch lock done: $succeeded locked, $skipped skipped, $failed failed",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            } finally {
                                batchProgress = null
                                busy = false
                            }
                        }
                    },
                    enabled = batchFiles.isNotEmpty() && batchTree != null && !busy,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Lock all & save copies")
                }

                batchSummary?.let {
                    SecurityBatchSummaryCard("Batch summary", it)
                }
            }

            error?.let {
                SecurityCard {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}
