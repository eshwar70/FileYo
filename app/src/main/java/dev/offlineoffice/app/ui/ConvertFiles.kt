// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.offlineoffice.app.CreateTypedDocument
import dev.offlineoffice.app.doc.*
import dev.offlineoffice.app.tabs.OpenOrigin
import dev.offlineoffice.app.tabs.TabManager
import java.io.File
import kotlinx.coroutines.*

@Composable
internal fun ConvertShortcut(onClick: () -> Unit, onScan: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        FilledTonalButton(
            onClick = onScan, modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            contentPadding = PaddingValues(horizontal = 8.dp), shape = MaterialTheme.shapes.large,
        ) {
            val ink = LocalContentColor.current
            Canvas(Modifier.size(21.dp)) {
                val u = size.width / 24
                val pen = androidx.compose.ui.graphics.drawscope.Stroke(2*u)
                drawRoundRect(ink, Offset(2*u, 6*u), androidx.compose.ui.geometry.Size(20*u, 15*u),
                    androidx.compose.ui.geometry.CornerRadius(3*u), style = pen)
                drawLine(ink, Offset(9*u,3*u), Offset(15*u,3*u),2*u,StrokeCap.Round)
                drawCircle(ink,4*u,Offset(12*u,13.5f*u),style = pen)
            }
            Spacer(Modifier.width(8.dp))
            Text("Create PDF")
        }
        FilledTonalButton(
            onClick = onClick,
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            contentPadding = PaddingValues(horizontal = 8.dp),
            shape = MaterialTheme.shapes.large,
        ) {
            val ink = LocalContentColor.current
            Canvas(Modifier.size(21.dp)) {
                val u = size.width/24f
                fun stroke(x: Int,y: Int,a: Int,b: Int) =
                    drawLine(ink, Offset(x*u,y*u), Offset(a*u,b*u),2*u,StrokeCap.Round)
                stroke(3,7,21,7); stroke(17,3,21,7); stroke(17,11,21,7)
                stroke(21,17,3,17); stroke(7,13,3,17); stroke(7,21,3,17)
            }
            Spacer(Modifier.width(10.dp))
            Text("Convert files")
        }
    }
}

/** Hosted above the tab content so opening Office doesn't cancel the conversion. */
@Composable
internal fun ConvertFiles(tabs: TabManager, show: Boolean, dismiss: () -> Unit, message: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var kind by rememberSaveable { mutableStateOf(Conversion.IMAGE_PDF) }
    var staged by rememberSaveable { mutableStateOf<String?>(null) }
    var sources by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    val save = rememberLauncherForActivityResult(CreateTypedDocument()) { uri ->
        val file = staged?.let { File(context.cacheDir, File(it).name) } ?: return@rememberLauncherForActivityResult
        staged = null
        when {
            uri == null -> file.delete()
            uri.toString() in sources || tabs.tabs.value.any { it.uri == uri.toString() } -> {
                file.delete()
                message("Choose a new destination. The source and open files cannot be replaced.")
            }
            else -> scope.launch {
                busy = true
                try {
                    FileAccess(context).safeWrite(uri, file)
                    message("Converted copy saved")
                    runCatching { tabs.open(uri, OpenOrigin.PICKER, kind.output.mimeType) }
                        .onFailure { message("Saved. Use Open file to view the copy.") }
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { message("Could not verify the saved copy. Try another location.") }
                finally { file.delete(); busy = false }
            }
        }
    }
    fun convert(uris: List<Uri>) {
        if (uris.isEmpty() || busy || staged != null) return
        if (kind == Conversion.IMAGE_PDF && uris.size > 12) {
            message("Choose up to 12 photos per PDF to limit memory use.")
            return
        }
        busy = true
        job = scope.launch {
            var temp: File? = null
            try {
                val type = kind.output
                val file = File.createTempFile("convert-", "." + type.extension, context.cacheDir)
                temp = file
                // The Office engine expects to create its output itself.
                file.delete()
                val name = if (uris.size == 1) DocumentKind.safeName(FileAccess(context).meta(uris.first()).displayName)
                    .substringBeforeLast('.').take(90) else "Images"
                kind.convert(context,tabs,uris,file)
                ensureActive()
                check(file.length() > 0) { "No output was produced." }
                sources = ArrayList(uris.map { it.toString() })
                staged = file.name
                save.launch(type.mimeType to "$name.${type.extension}")
                temp = null
            } catch (e: TimeoutCancellationException) {
                message("This file took too long to open. Open it first and try Export a copy.")
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { message(e.message ?: "Could not convert the file.") }
            finally {
                if (temp != null) { staged = null; temp.delete() }
                busy = false
                job = null
            }
        }
    }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { convert(it) }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) convert(listOf(uri))
    }
    if (show) AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Convert files") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Choose a conversion, then select your files. A new copy is saved on your device.", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                Conversion.entries.forEach { option ->
                    Row(Modifier.fillMaxWidth().clickable {
                        kind = option
                        dismiss()
                        when (option) {
                            Conversion.OFFICE_PDF -> filePicker.launch(DocumentKind.entries
                                .filter { it.engine == DocumentKind.Engine.OFFICE }.flatMap { it.mimeTypes }.distinct().toTypedArray())
                            Conversion.PDF_WORD -> filePicker.launch(arrayOf("application/pdf"))
                            else -> imagePicker.launch(arrayOf("image/*"))
                        }
                    }.padding(vertical = 13.dp),verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(option.label,style = MaterialTheme.typography.titleSmall)
                            Text(option.hint,style = MaterialTheme.typography.bodySmall,color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(Icons.AutoMirrored.Outlined.ArrowForward,null,Modifier.size(20.dp),tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text("Cancel") } }
    )
    if (busy) AlertDialog(
        onDismissRequest = {},
        title = { Text(if (job == null) "Saving copy…" else "Converting…") },
        text = { LinearProgressIndicator(Modifier.fillMaxWidth()) },
        confirmButton = { job?.let { TextButton(onClick = { it.cancel() }) { Text("Cancel") } } }
    )
}
