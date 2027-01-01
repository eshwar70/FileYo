// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import android.content.ContentResolver
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract as DC
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.offlineoffice.app.doc.DocumentKind
import dev.offlineoffice.app.doc.FileAccess
import dev.offlineoffice.app.doc.UnlockResult
import dev.offlineoffice.app.doc.inspectOfficeLocks
import dev.offlineoffice.app.doc.removeOfficeLocks
import dev.offlineoffice.app.session.PdfSession
import dev.offlineoffice.pdf.PdfDocument
import dev.offlineoffice.pdf.PdfOpenException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

internal val OOXML_MIME_TYPES = arrayOf(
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
)

internal val OOXML_EXTENSIONS = setOf(
    "docx", "docm", "dotx", "dotm",
    "xlsx", "xlsm", "xltx", "xltm",
    "pptx", "pptm", "potx", "potm",
)

internal data class BatchSecuritySummary(
    val succeeded: Int,
    val skipped: Int,
    val failed: Int,
    val lines: List<String>,
)

@Composable
internal fun SecuritySectionLabel(text: String) {
    Text(
        text = text.uppercase(),
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
internal fun SecurityCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = if (LocalAmoled.current) Color(0xFF0A0E13) else MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
    }
}

@Composable
internal fun SecurityModeToggle(
    batchMode: Boolean,
    enabled: Boolean,
    onSelect: (Boolean) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val amoled = LocalAmoled.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = CircleShape,
        color = if (amoled) Color(0xFF0E1319) else colors.surfaceContainerLowest,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            listOf(false to "Single file", true to "Batch (OOXML)").forEach { (isBatch, label) ->
                val selected = batchMode == isBatch
                Surface(
                    shape = CircleShape,
                    color = if (selected) colors.primaryContainer else Color.Transparent,
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .clickable(enabled = enabled) { onSelect(isBatch) },
                ) {
                    Box(
                        modifier = Modifier.padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun SecurityBatchSummaryCard(
    title: String,
    summary: BatchSecuritySummary,
) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SecuritySectionLabel(title)
        SecurityCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BatchStatPill("Succeeded", summary.succeeded, colors.primaryContainer, colors.onPrimaryContainer, Modifier.weight(1f))
                BatchStatPill(
                    "Skipped",
                    summary.skipped,
                    if (LocalAmoled.current) Color(0xFF151C24) else colors.surfaceContainerHigh,
                    colors.onSurfaceVariant,
                    Modifier.weight(1f),
                )
                BatchStatPill("Failed", summary.failed, colors.errorContainer, colors.onErrorContainer, Modifier.weight(1f))
            }
            if (summary.lines.isNotEmpty()) {
                HorizontalDivider(color = colors.outlineVariant)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    summary.lines.forEach { line ->
                        Text(
                            text = line,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BatchStatPill(
    label: String,
    count: Int,
    containerColor: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = contentColor,
            )
            Text(
                text = label,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                color = contentColor,
                maxLines = 1,
            )
        }
    }
}

internal fun securityCopyName(displayName: String, tag: String): String {
    if (displayName.isBlank()) return tag
    val dot = displayName.lastIndexOf('.')
    val raw = if (dot > 0) {
        "${displayName.substring(0, dot)} ($tag)${displayName.substring(dot)}"
    } else {
        "$displayName ($tag)"
    }
    return DocumentKind.safeName(raw)
}

internal fun securityFolderLabel(resolver: ContentResolver, tree: Uri): String {
    return runCatching {
        val docUri = DC.buildDocumentUriUsingTree(tree, DC.getTreeDocumentId(tree))
        resolver.query(docUri, arrayOf(DC.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: DC.getTreeDocumentId(tree)
}

internal fun createUniqueDocInTree(
    resolver: ContentResolver,
    tree: Uri,
    mimeType: String,
    desiredName: String,
): Uri {
    val rootId = DC.getTreeDocumentId(tree)
    val children = DC.buildChildDocumentsUriUsingTree(tree, rootId)
    val existing = mutableSetOf<String>()
    resolver.query(children, arrayOf(DC.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
        while (c.moveToNext()) {
            c.getString(0)?.let(existing::add)
        }
    }
    val candidate = if (desiredName !in existing) {
        desiredName
    } else {
        val dot = desiredName.lastIndexOf('.')
        val stem = if (dot > 0) desiredName.substring(0, dot) else desiredName
        val ext = if (dot > 0) desiredName.substring(dot) else ""
        var n = 2
        var next = "$stem ($n)$ext"
        while (next in existing) {
            n++
            next = "$stem ($n)$ext"
        }
        next
    }
    return checkNotNull(
        DC.createDocument(
            resolver,
            DC.buildDocumentUriUsingTree(tree, rootId),
            mimeType,
            candidate,
        ),
    ) { "Could not create destination file." }
}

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
        shape = RoundedCornerShape(22.dp),
        containerColor = if (LocalAmoled.current) Color(0xFF0E1319) else MaterialTheme.colorScheme.surfaceContainerLowest,
        title = { Text("Remove file lock", fontWeight = FontWeight.SemiBold) },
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
 * Excel, or PowerPoint files. Supports single-file (including PDF passwords) and
 * batch OOXML unlock into a chosen folder. Always writes separate unlocked copies.
 */
@Composable
internal fun RemoveLockPane(close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var batchMode by remember { mutableStateOf(false) }

    // Single-file state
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

    val suggestedName = remember(sourceName) { securityCopyName(sourceName, "unlocked") }

    ToolWindow("Remove file lock", close) {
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
                            "Remove password security from PDFs (with the password or owner-only restrictions) " +
                                "or strip editing/sheet/read-only locks from Word (.docx), Excel (.xlsx), and PowerPoint (.pptx) files. " +
                                "FileYo always saves a new unlocked copy and leaves the original file unchanged.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SecuritySectionLabel("Source file")
                    SecurityCard {
                        OutlinedButton(
                            onClick = { pickFile.launch(arrayOf("application/pdf") + OOXML_MIME_TYPES) },
                            enabled = !busy,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                if (sourceUri == null) "Select locked file" else "Change file ($sourceName)",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (busy) {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                        }
                    }
                }

                if (detectedLocks.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SecuritySectionLabel("Detected security")
                        SecurityCard {
                            detectedLocks.forEach {
                                Text("• $it", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }

                if (isPdf && needsPassword) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SecuritySectionLabel("Password")
                        SecurityCard {
                            OutlinedTextField(
                                value = password,
                                onValueChange = { password = it },
                                label = { Text("PDF password") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                visualTransformation = PasswordVisualTransformation(),
                                enabled = !busy,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                val canUnlock = localSource != null && !busy &&
                    (isPdf && (!needsPassword || password.isNotEmpty()) || (!isPdf && detectedLocks.isNotEmpty()))

                Button(
                    onClick = { saveUnlocked.launch(suggestedName) },
                    enabled = canUnlock,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Remove lock & save unlocked copy")
                }

                status?.let {
                    SecurityCard {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SecuritySectionLabel("Batch unlock")
                    SecurityCard {
                        Text(
                            "Select multiple Word (.docx), Excel (.xlsx), or PowerPoint (.pptx) files and a destination folder. " +
                                "Originals stay untouched. Use single-file mode for password-protected PDFs.",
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

                Button(
                    onClick = {
                        val destTree = batchTree ?: return@Button
                        val files = batchFiles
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
                                    batchProgress = "Unlocking ${index + 1} of ${files.size}…"
                                    val srcTemp = File(context.cacheDir, "batch-unlock-src-${System.nanoTime()}.tmp")
                                    val outTemp = File(context.cacheDir, "batch-unlock-out-${System.nanoTime()}.tmp")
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
                                            when (val result = removeOfficeLocks(srcTemp, outTemp)) {
                                                is UnlockResult.Unlocked -> {
                                                    val mime = meta.mimeType ?: "application/octet-stream"
                                                    val targetName = securityCopyName(meta.displayName, "unlocked")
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
                                                    "Unlocked · ${meta.displayName}"
                                                }
                                                is UnlockResult.NoLocksFound -> {
                                                    skipped++
                                                    "Skipped · ${meta.displayName} (no locks)"
                                                }
                                                is UnlockResult.Error -> {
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
                                    "Batch unlock done: $succeeded unlocked, $skipped skipped, $failed failed",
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
                    Text("Unlock all & save copies")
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
