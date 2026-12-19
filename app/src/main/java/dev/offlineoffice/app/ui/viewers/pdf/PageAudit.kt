// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui.viewers.pdf

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.offlineoffice.pdf.PageSize
import java.nio.ByteBuffer
import java.security.MessageDigest
import kotlinx.coroutines.*

internal data class PageFlag(val page:Int, val matches:Int?) {
    val label get() = if (matches==null) "Possibly blank" else "Looks like page ${matches+1}"
}

/** Compare exact rendered pixels, including image-only pages. Equal thumbnails are advisory. */
internal class PagePrints {
    private val seen = mutableMapOf<String,Int>()
    fun accept(index:Int,width:Int,height:Int,pixels:IntArray): PageFlag? {
        require(width in 1..384 && height in 1..384 && pixels.size==width*height)
        val bytes=ByteBuffer.allocate(8+pixels.size*4).putInt(width).putInt(height)
        var white=true
        for(pixel in pixels) {
            bytes.putInt(pixel)
            if((pixel ushr 16 and 255)<248 || (pixel ushr 8 and 255)<248 || (pixel and 255)<248) white=false
        }
        if(white) return PageFlag(index,null)
        val key=String(MessageDigest.getInstance("SHA-256").digest(bytes.array()),Charsets.ISO_8859_1)
        val first=seen.putIfAbsent(key,index) ?: return null
        return PageFlag(index,first)
    }
}

private class PageLimit : Exception()

internal suspend fun findPageFlags(
    count:Int, size:(Int)->PageSize, progress:(String)->Unit,
    render:suspend (Int,Int,Int)->Bitmap
):List<PageFlag> {
    if (count !in 1..500) throw PageLimit()
    val prints=PagePrints()
    val flags=mutableListOf<PageFlag>()
    for(i in 0 until count) {
        currentCoroutineContext().ensureActive()
        progress("Checking page ${i+1} of $count…")
        val dimensions=size(i)
        val scale=384f/maxOf(dimensions.width,dimensions.height)
        val w=(dimensions.width*scale).toInt().coerceIn(1,384)
        val h=(dimensions.height*scale).toInt().coerceIn(1,384)
        val bitmap=render(i,w,h)
        try {
            val pixels=IntArray(w*h)
            bitmap.getPixels(pixels,0,w,0,0,w,h)
            prints.accept(i,w,h,pixels)?.let { flags.add(it) }
        } finally { bitmap.recycle() }
    }
    return flags
}

@Composable
internal fun PageAuditDialog(
    close:()->Unit,
    reveal:((Int)->Unit)?=null,
    scan:suspend ((String)->Unit)->List<PageFlag>
) {
    var status by remember { mutableStateOf("Checking pages…") }
    var results by remember { mutableStateOf<List<PageFlag>?>(null) }
    LaunchedEffect(Unit) {
        try {
            results=withContext(Dispatchers.IO) { scan { status=it } }
        } catch (e:CancellationException) { throw e }
        catch (e:Exception) {
            status=if(e is PageLimit) "Check a PDF with 1–500 pages."
                else "Can't review this file. Use an unlocked PDF stored on this device."
            results=emptyList()
            return@LaunchedEffect
        }
        status=if(results.isNullOrEmpty()) "No apparent blanks or repeated pages." else "Check the originals. Small marks, hidden text and form data can differ."
    }
    AlertDialog(
        onDismissRequest=close,
        title={Text("Blank and duplicate pages")},
        text={
            Column {
                Text(status)
                if(results==null) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top=12.dp))
                val rows=results.orEmpty()
                if(rows.isNotEmpty()) {
                    Text("Visual suggestions only. No pages changed.",style=MaterialTheme.typography.bodySmall)
                    LazyColumn(Modifier.weight(1f,fill=false)) {
                        items(rows.size) { i ->
                            val flag=rows[i]
                            Row(verticalAlignment=Alignment.CenterVertically,modifier=Modifier.fillMaxWidth()) {
                                Text("${flag.page+1} · ${flag.label}",Modifier.weight(1f).padding(vertical=10.dp))
                                if(reveal!=null) TextButton(onClick={reveal(flag.page)}){Text("View")}
                            }
                        }
                    }
                }
            }
        },
        confirmButton={TextButton(onClick=close){Text(if(results==null)"Stop" else "Close")}}
    )
}
