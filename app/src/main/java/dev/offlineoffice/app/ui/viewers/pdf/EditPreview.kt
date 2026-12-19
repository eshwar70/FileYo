// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui.viewers.pdf

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.offlineoffice.app.session.PdfSession
import dev.offlineoffice.app.session.changeWord
import dev.offlineoffice.app.session.ScanFit
import dev.offlineoffice.pdf.PdfTextRun
import dev.offlineoffice.pdf.PageRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.PathEffect
import kotlin.math.roundToInt
import java.io.File
import java.util.UUID
import kotlinx.coroutines.*
import kotlin.math.ceil

private data class EditDetail(val bitmap: Bitmap, val guide:PageRect?)

/** Guides sit on the edited side of the comparison only. Match Image's centered Fit transform. */
private fun DrawScope.placementGuide(detail: EditDetail, anchor:Int) {
    val box=detail.guide ?: return
    val bitmap=detail.bitmap
    val scale=minOf(size.width/bitmap.width, size.height/bitmap.height)
    val dx=((size.width-(bitmap.width*scale).roundToInt())/2f).roundToInt().toFloat()
    val dy=((size.height-(bitmap.height*scale).roundToInt())/2f).roundToInt().toFloat()
    val left=dx+box.left*scale
    val right=dx+box.right*scale
    val top=dy+box.top*scale
    val bottom=dy+box.bottom*scale
    val x=when(anchor) { -1 -> left; 1 -> right; else -> (left+right)/2 }
    val dash=PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(),3.dp.toPx()))
    fun line(start:Offset,end:Offset,style:PathEffect?=null) {
        drawLine(Color.White.copy(alpha=.85f),start,end,2.dp.toPx(),pathEffect=style)
        drawLine(Color(0xFF006E68),start,end,1.dp.toPx(),pathEffect=style)
    }
    clipRect(dx,dy,dx+bitmap.width*scale,dy+bitmap.height*scale) {
        for(y in listOf(top,bottom)) line(Offset(dx,y),Offset(dx+bitmap.width*scale,y),dash)
        for(edge in listOf(left,right)) line(Offset(edge,top),Offset(edge,bottom),dash)
        // Leave the ink unobscured, particularly on the center anchor.
        line(Offset(x,dy),Offset(x,top))
        line(Offset(x,bottom),Offset(x,dy+bitmap.height*scale))
    }
}

/** Draw the document itself rather than guessing how Android text would look over a page. */
private suspend fun PdfSession.detail(run: PdfTextRun, placement: PageRect? = null): EditDetail {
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
    val image=renderRegion(run.page,w,h,l,t,(r-l).coerceAtMost(1100),(b-t).coerceAtMost(360))
    val guide=placement?.let {
        val sx=w/page.width
        val sy=h/page.height
        PageRect(it.left*sx-l,it.top*sy-t,it.right*sx-l,it.bottom*sy-t)
    }
    return EditDetail(image,guide)
}

// Serializing temporary copies bounds concurrent work when typing and scrubbing controls.
private val previewLock = Mutex()
private suspend fun preview(cache: File, state: PdfViewerState, run: PdfTextRun, value: String, substitute: Boolean, fit:ScanFit): EditDetail {
    check(state.session.revision.value == state.textRevision)
    val folder = withContext(Dispatchers.IO) {
        check(cache.usableSpace > state.session.sourceBytes * 4 + 16_777_216L)
        java.nio.file.Files.createTempDirectory(cache.toPath(), "preview-").toFile()
    }
    val copy = PdfSession(UUID.randomUUID().toString())
    try {
        val file = File(folder,"page.pdf")
        val singlePage = !state.session.passwordProtected &&
            !autoPreviewAllowed(state.session.sourceBytes,false,state.session.pageSizes.size)
        if(singlePage) state.session.extractPages(listOf(run.page),file) else state.session.writeTo(file)
        copy.load(file,null)
        check(!copy.locked.value)
        val revision = copy.revision.value
        val target = if(singlePage) run.copy(page=0) else run
        check(state.session.revision.value == state.textRevision && copy.pageSizes[target.page]==state.session.pageSizes[run.page])
        if(singlePage && target.id>=0) {
            check(copy.editableText(0).any { it.id==target.id && it.text==target.text && it.rect==target.rect })
        }
        var placement:PageRect?=null
        val ok = when {
            run.id<0 -> copy.changeWord(target,value,revision,fit) { placement=it }
            substitute -> copy.alternateText(target,value,revision)
            else -> copy.replaceText(target,value,revision)
        }
        check(ok)
        return copy.detail(target,placement)
    } finally {
        withContext(NonCancellable + Dispatchers.IO) {
            try { copy.close() } finally { folder.deleteRecursively() }
        }
    }
}

@Composable
internal fun EditPreview(state: PdfViewerState, run: PdfTextRun, text: String, substitute: Boolean, busy: Boolean, fit:ScanFit) {
    val context = LocalContext.current
    val original by produceState<Bitmap?>(null,run.page,run.id,state.textRevision) {
        try { value = state.session.detail(run).bitmap }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { /* Closed document */ }
    }
    if (text.length > 2048) {
        Text("Shorten the edit to 2,048 characters or less.",color=MaterialTheme.colorScheme.error)
        return
    }
    var guides by remember(run.page,run.id) { mutableStateOf(true) }
    key(run,text,substitute,fit) {
        var result by remember { mutableStateOf<EditDetail?>(null) }
        var preparing by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf(false) }
        var request by remember { mutableIntStateOf(0) }
        val changed = (text != run.text || substitute || fit!=ScanFit()) && (!substitute || text.isNotBlank())
        val automatic = autoPreviewAllowed(state.session.sourceBytes, state.session.passwordProtected,
            state.session.pageSizes.size)
        val pagePreview = !automatic && !state.session.passwordProtected && state.session.sourceBytes in 1L..(128L*1024*1024)
        val ratio = remember(run,text) {
            val paint = android.graphics.Paint().apply {
                textSize = 36f
                isFakeBoldText = run.weight >= 600
                textSkewX = if(run.italic) -.2f else 0f
            }
            paint.measureText(text)/paint.measureText(run.text).coerceAtLeast(1f)
        }
        if (ratio > 1.08f) Text("About ${(100f/ratio).toInt()}% of normal width may be needed to fit. Check spacing or shorten the text.",
            color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
        LaunchedEffect(request,busy) {
            if (!changed || busy || result != null || (!automatic && !pagePreview && request == 0)) return@LaunchedEffect
            if (request == 0) delay(if(pagePreview) 900L else 460L)
            preparing = true
            failed = false
            try {
                result = previewLock.withLock { preview(context.cacheDir,state,run,text,substitute,fit) }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { failed = true }
            finally { preparing = false }
        }
        val old = original
        val edited = result
        if (old != null && edited != null) {
            var fraction by remember { mutableFloatStateOf(1f) }
            val divider = MaterialTheme.colorScheme.primary
            Text("Drag right to reveal the edit",style=MaterialTheme.typography.labelSmall)
            Box(Modifier.fillMaxWidth().heightIn(max=94.dp)) {
                Image(old.asImageBitmap(),"Original text area",Modifier.fillMaxWidth())
                Image(edited.bitmap.asImageBitmap(),"Edited text area",Modifier.matchParentSize().drawWithContent {
                    val edge = size.width * fraction
                    clipRect(right=edge) {
                        this@drawWithContent.drawContent()
                        if (guides && text.isNotBlank()) placementGuide(edited,fit.alignment)
                    }
                    if (fraction in 0.001f..0.999f) drawLine(divider,Offset(edge,0f),Offset(edge,size.height),2.dp.toPx())
                })
            }
            if(edited.guide!=null && text.isNotBlank()) {
                FilterChip(selected=guides,onClick={guides=!guides},label={Text("Alignment guides · preview only")})
            }
            Slider(fraction,{fraction=it},Modifier.semantics{contentDescription="Reveal edited text"})
        } else {
            (edited?.bitmap ?: old)?.let {
                Text(if(edited==null) "Original · page ${run.page+1}" else "Preview",style=MaterialTheme.typography.labelSmall)
                Image(it.asImageBitmap(),"Text area",Modifier.fillMaxWidth().heightIn(max=76.dp))
            }
            if (changed && edited==null) {
                if (preparing) LinearProgressIndicator(Modifier.fillMaxWidth())
                else if ((!automatic && !pagePreview) || failed) TextButton(enabled=!busy,onClick={request++}) { Text("Preview change") }
                if (failed) Text("Preview unavailable. Check free space, change the font or shorten the edit.",
                    style=MaterialTheme.typography.bodySmall)
            }
        }
    }
}
