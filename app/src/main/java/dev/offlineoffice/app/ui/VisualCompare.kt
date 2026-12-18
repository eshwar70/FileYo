// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.offlineoffice.app.doc.FileAccess
import dev.offlineoffice.pdf.PdfDocument
import dev.offlineoffice.pdf.PdfOpenException
import kotlinx.coroutines.*
import kotlin.math.roundToInt

private const val EDGE = 1280
private data class ComparisonPage(val name: String, val count: Int, val image: Bitmap)
private data class DiffLayer(val image: Bitmap, val count: Int)

private suspend fun comparisonPage(context: Context, uri: Uri, page: Int): ComparisonPage = withContext(Dispatchers.IO) {
    val meta = FileAccess(context).meta(uri)
    val name = meta.displayName
    if (name.endsWith(".pdf", true) || meta.mimeType == "application/pdf") {
        checkNotNull(context.contentResolver.openFileDescriptor(uri, "r")).use { fd ->
            PdfDocument.open(fd).use { doc ->
                require(page in 0 until doc.pageCount)
                val size = doc.pageSize(page)
                val (w, h) = previewSize(size.width, size.height, EDGE)
                val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                doc.render(page, bitmap)
                ComparisonPage(name, doc.pageCount, bitmap)
            }
        }
    } else {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        val picture = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val (w,h) = previewSize(info.size.width.toFloat(), info.size.height.toFloat(), EDGE)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetSize(w,h)
        }
        ComparisonPage(name, 1, picture)
    }
}

private suspend fun highlight(a: Bitmap, b: Bitmap): DiffLayer = withContext(Dispatchers.Default) {
    val width = maxOf(a.width, b.width)
    val height = maxOf(a.height, b.height)
    fun aligned(src: Bitmap): Bitmap {
        val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        canvas.drawColor(android.graphics.Color.WHITE)
        val x = (width-src.width)/2
        val y = (height-src.height)/2
        canvas.drawBitmap(src, null, Rect(x,y,x+src.width,y+src.height), Paint())
        return result
    }
    val left = aligned(a)
    val right = aligned(b)
    val lineA = IntArray(width)
    val lineB = IntArray(width)
    var count = 0
    try {
        for (row in 0 until height) {
            ensureActive()
            left.getPixels(lineA,0,width,0,row,width,1)
            right.getPixels(lineB,0,width,0,row,width,1)
            count += markChanges(lineA,lineB)
            left.setPixels(lineA,0,width,0,row,width,1)
        }
    } finally { right.recycle() }
    DiffLayer(left, count)
}

@Composable
internal fun VisualCompare(close: () -> Unit) {
    var first by rememberSaveable { mutableStateOf<Uri?>(null) }
    var second by rememberSaveable { mutableStateOf<Uri?>(null) }
    var pageA by rememberSaveable { mutableIntStateOf(0) }
    var pageB by rememberSaveable { mutableIntStateOf(0) }
    var show by rememberSaveable { mutableStateOf(true) }
    val context = LocalContext.current
    val pickA = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) { first = it; pageA = 0 } }
    val pickB = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) { second = it; pageB = 0 } }
    val kinds = arrayOf("application/pdf", "image/*")
    @Composable fun load(uri: Uri?, index: Int): Result<ComparisonPage>? = key(uri, index) {
        val result by produceState<Result<ComparisonPage>?>(null) {
            if (uri != null) value = try { Result.success(comparisonPage(context, uri, index)) }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { Result.failure(e) }
        }
        result
    }
    val a = load(first,pageA)
    val b = load(second,pageB)
    val left = a?.getOrNull()
    val right = b?.getOrNull()
    val diff = key(left,right) {
        val layer by produceState<DiffLayer?>(null) {
            if (left != null && right != null) value = highlight(left.image, right.image)
        }
        layer
    }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    ToolWindow("Visual comparison", close) {
        @Composable fun selector(label: String, uri: Uri?, result: Result<ComparisonPage>?, index: Int, update: (Int) -> Unit, pick: () -> Unit) {
            val data = result?.getOrNull()
            val text = when {
                uri == null -> "Choose PDF or image"
                result == null -> "Opening…"
                data != null -> data.name
                (result.exceptionOrNull() as? PdfOpenException)?.needsPassword == true -> "Choose an unlocked copy"
                else -> "Cannot read. Choose another file"
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(pick, Modifier.weight(1f)) {
                    Text("$label · $text",maxLines=1, overflow=TextOverflow.Ellipsis)
                }
                if (data != null && data.count > 1) {
                    TextButton({ update(index-1) },enabled=index>0) { Text("Prev") }
                    Text("${index+1}/${data.count}")
                    TextButton({ update(index+1) },enabled=index+1<data.count) { Text("Next") }
                }
            }
        }
        val compact = LocalConfiguration.current.screenHeightDp < 480
        @Composable fun pickFirst() = selector("A", first, a, pageA, { pageA=it }) { pickA.launch(kinds) }
        @Composable fun pickSecond() = selector("B", second, b, pageB, { pageB=it }) { pickB.launch(kinds) }
        if (LocalConfiguration.current.screenWidthDp >= 620) {
            Row {
                Box(Modifier.weight(1f)) { pickFirst() }
                Box(Modifier.weight(1f)) { pickSecond() }
            }
        } else {
            pickFirst()
            pickSecond()
        }
        Row(Modifier.horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.CenterVertically) {
            FilterChip(show, { show = !show }, { Text("Highlight changes") })
            TextButton({ zoom=(zoom/1.5f).coerceAtLeast(1f); pan=Offset.Zero }) { Text("−") }
            TextButton({ zoom=1f; pan=Offset.Zero }) { Text("${(zoom*100).roundToInt()}%") }
            TextButton({ zoom=(zoom*1.5f).coerceAtMost(6f) }) { Text("+") }
        }
        val status = when {
            left == null || right == null -> "Choose two files or compare different pages of one PDF."
            diff == null -> "Comparing…"
            diff.count == 0 -> "No visible changes above the preview threshold."
            else -> "Red marks changed pixels. Page alignment and image quality can affect results."
        }
        Text(status, style = MaterialTheme.typography.bodySmall)
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(left,right).forEachIndexed { i, data ->
                Box(Modifier.weight(1f).fillMaxHeight().clipToBounds().pointerInput(Unit) {
                    detectTransformGestures { _, movement, factor, _ ->
                        zoom = (zoom * factor).coerceIn(1f,6f)
                        val x = size.width * (zoom - 1) / 2
                        val y = size.height * (zoom - 1) / 2
                        pan = Offset((pan.x+movement.x).coerceIn(-x,x), (pan.y+movement.y).coerceIn(-y,y))
                    }
                }, contentAlignment = Alignment.Center) {
                    if (data != null) {
                        val frame = Modifier.fillMaxSize().graphicsLayer {
                            scaleX=zoom; scaleY=zoom; translationX=pan.x; translationY=pan.y
                        }
                        // Both previews use the same centered canvas and scale as the overlay.
                        val width = maxOf(data.image.width, left?.image?.width ?: 0, right?.image?.width ?: 0)
                        val height = maxOf(data.image.height, left?.image?.height ?: 0, right?.image?.height ?: 0)
                        Box(frame, contentAlignment=Alignment.Center) {
                            Box(Modifier.aspectRatio(width.toFloat()/height).background(androidx.compose.ui.graphics.Color.White),contentAlignment=Alignment.Center) {
                                Image(data.image.asImageBitmap(), if (i == 0) "A" else "B",
                                    Modifier.fillMaxWidth(data.image.width.toFloat()/width).fillMaxHeight(data.image.height.toFloat()/height))
                                if (show && diff != null) Image(diff.image.asImageBitmap(),null,Modifier.fillMaxSize())
                            }
                        }
                    }
                }
            }
        }
        if (!compact) Text("Pinch to zoom both pages. Drag to pan. Tap the percentage to reset.", style=MaterialTheme.typography.bodySmall, modifier=Modifier.padding(vertical=8.dp))
    }
}
