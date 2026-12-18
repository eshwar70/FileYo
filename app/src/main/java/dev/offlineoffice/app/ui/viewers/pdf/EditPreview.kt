// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui.viewers.pdf

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.offlineoffice.app.session.PdfSession
import dev.offlineoffice.app.session.changeWord
import dev.offlineoffice.app.session.ScanFit
import dev.offlineoffice.pdf.PdfTextRun
import java.io.File
import java.util.UUID
import kotlinx.coroutines.*
import kotlin.math.ceil

/** Draw the document itself rather than guessing how Android text would look over a page. */
private suspend fun PdfSession.detail(run: PdfTextRun): Bitmap {
    val rect = run.rect
    val page = pageSizes[run.page]
    val scale = minOf(18f, 1100f/(rect.right-rect.left+12f), 360f/(rect.bottom-rect.top+8f),
        32000f/maxOf(page.width,page.height))
    val w = (page.width * scale).toInt().coerceAtLeast(1)
    val h = (page.height * scale).toInt().coerceAtLeast(1)
    val l = ((rect.left-6f)*scale).toInt().coerceIn(0,w-1)
    val t = ((rect.top-4f)*scale).toInt().coerceIn(0,h-1)
    val r = ceil((rect.right+6f)*scale).toInt().coerceIn(l+1,w)
    val b = ceil((rect.bottom+4f)*scale).toInt().coerceIn(t+1,h)
    return renderRegion(run.page,w,h,l,t,(r-l).coerceAtMost(1100),(b-t).coerceAtMost(360))
}

private suspend fun preview(cache: File, state: PdfViewerState, run: PdfTextRun, value: String, substitute: Boolean, fit:ScanFit): Bitmap {
    check(state.session.revision.value == state.textRevision)
    val folder = java.nio.file.Files.createTempDirectory(cache.toPath(), "preview-").toFile()
    val copy = PdfSession(UUID.randomUUID().toString())
    try {
        val file = File(folder,"page.pdf")
        state.session.writeTo(file)
        copy.load(file,null)
        check(!copy.locked.value)
        val revision = copy.revision.value
        val ok = when {
            run.id<0 -> copy.changeWord(run,value,revision,fit)
            substitute -> copy.alternateText(run,value,revision)
            else -> copy.replaceText(run,value,revision)
        }
        check(ok)
        return copy.detail(run)
    } finally {
        withContext(NonCancellable + Dispatchers.IO) {
            try { copy.close() } finally { folder.deleteRecursively() }
        }
    }
}

@Composable
internal fun EditPreview(state: PdfViewerState, run: PdfTextRun, text: String, substitute: Boolean, busy: Boolean, fit:ScanFit) {
    val context = LocalContext.current
    val original by produceState<Bitmap?>(null,run.id) {
        try { value = state.session.detail(run) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { /* Closed document */ }
    }
    original?.let {
        Text("Original · page ${run.page+1}",style=MaterialTheme.typography.labelSmall)
        Image(it.asImageBitmap(),"Original text area",Modifier.fillMaxWidth().heightIn(max=76.dp))
    }
    key(run,text,substitute,fit) {
        val scope = rememberCoroutineScope()
        var result by remember { mutableStateOf<Bitmap?>(null) }
        var preparing by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf(false) }
        val ratio = remember(run.text,text) {
            val paint = android.graphics.Paint().apply { textSize = 36f }
            paint.measureText(text)/paint.measureText(run.text).coerceAtLeast(1f)
        }
        if (ratio > 1.08f) Text("Longer text may look narrow. Preview the fit or shorten your wording.",
            color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
        if (result != null) {
            Text("Preview",style=MaterialTheme.typography.labelSmall)
            Image(checkNotNull(result).asImageBitmap(),"Edited text area",Modifier.fillMaxWidth().heightIn(max=76.dp))
        } else if ((text != run.text || substitute || fit!=ScanFit()) && (!substitute || text.isNotBlank())) {
            TextButton(enabled=!busy && !preparing,onClick={
                preparing = true
                failed = false
                scope.launch {
                    try { result = preview(context.cacheDir,state,run,text,substitute,fit) }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { failed = true }
                    finally { preparing = false }
                }
            }) { Text(if (preparing) "Preparing…" else "Preview change") }
            if (failed) Text("Preview unavailable. Try a different font or a shorter edit.",style=MaterialTheme.typography.bodySmall)
        }
    }
}
