// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.scan

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun ScanReview(
    pages: List<ScanPage>, start: Int, busy: Boolean, onApply: (Int, FloatArray) -> Unit,
    onRemove: (Int) -> Unit, onAdd: () -> Unit, onSave: () -> Unit, onClose: () -> Unit,
) {
    if (pages.isEmpty()) return
    var selected by rememberSaveable { mutableIntStateOf(start) }
    val index = selected.coerceIn(pages.indices)
    val page = pages[index]
    var deleting by remember { mutableStateOf(false) }
    var draft by rememberSaveable(page.image.name, page.corners.contentHashCode()) { mutableStateOf<FloatArray?>(null) }
    val edges = draft
    fun back() {
        if (!busy) {
            if (edges != null) draft = null else onClose()
        }
    }
    BackHandler { back() }
    val full = remember { floatArrayOf(0f,0f, 1f,0f, 1f,1f, 0f,1f) }
    val uncertain = page.detected == null && page.corners.contentEquals(full)
    val colors = MaterialTheme.colorScheme
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(enabled = !busy, onClick = ::back) { Text(if (edges == null) "Close" else "Cancel") }
                Text(if (edges == null) "Review scan" else "Adjust edges", Modifier.weight(1f),
                    textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
                if (edges == null) {
                    TextButton(enabled = !busy, onClick = { deleting = true }) { Text("Delete", color = colors.error) }
                } else {
                    TextButton(enabled = !busy, onClick = { draft = page.corners.copyOf() }) { Text("Reset") }
                }
            }
            Box(Modifier.fillMaxWidth().weight(1f).background(Color(0xff090f0e)), contentAlignment = Alignment.Center) {
                val input = if (edges == null) page.image else page.original
                key(input, page.corners.contentHashCode()) {
                    Photo(input, edges) { draft = it }
                }
                if (busy) {
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .55f)),
                        contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                }
            }
            if (edges == null) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { selected = index - 1 }, enabled = !busy && index > 0) { Text("Previous") }
                    Text("Page ${index + 1} of ${pages.size}",
                        Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                        textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge)
                    TextButton(onClick = { selected = index + 1 }, enabled = !busy && index < pages.lastIndex) { Text("Next") }
                }
                if (uncertain) Text("Edges unclear. Adjust the corners if needed.",
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            } else {
                Text("Drag the four corners to match the paper.",
                    Modifier.fillMaxWidth().padding(10.dp), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium)
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                val inset = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                if (edges == null) {
                    TextButton(onClick = onAdd, enabled = !busy) { Text("Add page") }
                    FilledTonalButton(onClick = { draft = page.corners.copyOf() }, enabled = !busy,
                        contentPadding = inset) { Text("Edit edges") }
                    Button(onClick = onSave, enabled = !busy, contentPadding = inset) { Text("Save PDF") }
                } else {
                    TextButton(onClick = { draft = page.detected?.copyOf() }, enabled = !busy && page.detected != null) {
                        Text("Auto")
                    }
                    FilledTonalButton(onClick = { draft = full.copyOf() }, enabled = !busy,
                        contentPadding = inset) { Text("Full frame") }
                    Button(onClick = {
                        if (page.corners.contentEquals(edges)) draft = null else onApply(index, edges.copyOf())
                    }, enabled = !busy, contentPadding = inset) { Text("Apply") }
                }
            }
        }
    }
    if (deleting) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text("Delete page ${index + 1}?") },
        text = { Text(if (pages.size == 1) "This removes the only page and returns to the camera."
            else "This photo will be removed from your scan.") },
        confirmButton = { TextButton(onClick = {
            deleting = false
            selected = index.coerceAtMost((pages.size - 2).coerceAtLeast(0))
            onRemove(index)
        }) { Text("Delete", color = colors.error) } },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancel") } },
    )
}

@Composable
private fun Photo(file: File, edges: FloatArray?, change: (FloatArray) -> Unit) {
    var error by remember { mutableStateOf(false) }
    val preview by produceState<ImageBitmap?>(null, file) {
        value = withContext(Dispatchers.IO) { runCatching { decodeShot(file, 1400).asImageBitmap() }.getOrNull() }
        error = value == null
    }
    val image = preview
    if (error) Text("Photo unavailable. Retake this page.", color = Color.White)
    else if (image == null) CircularProgressIndicator()
    else Box(Modifier.padding(if (edges == null) 8.dp else 22.dp)
        .aspectRatio(image.width.toFloat() / image.height)) {
        Image(image, if (edges == null) "Cropped page" else "Original photo", Modifier.fillMaxSize())
        if (edges != null) CornerEditor(edges, change)
    }
}

private fun validShape(q: FloatArray): Boolean {
    for (a in 0..6 step 2) {
        val b = (a+2)%8
        val c = (a+4)%8
        if ((q[b]-q[a])*(q[c+1]-q[b+1]) - (q[b+1]-q[a+1])*(q[c]-q[b]) < .004f) return false
    }
    return true
}

@Composable
private fun CornerEditor(corners: FloatArray, change: (FloatArray) -> Unit) {
    val current by rememberUpdatedState(corners)
    val ink = MaterialTheme.colorScheme.primary
    var active by remember { mutableIntStateOf(-1) }
    fun move(i: Int, x: Float, y: Float): Boolean {
        val next = current.copyOf()
        next[i] = x.coerceIn(0f, 1f)
        next[i+1] = y.coerceIn(0f, 1f)
        if (!validShape(next)) return false
        change(next)
        return true
    }
    Canvas(Modifier.fillMaxSize().semantics {
        contentDescription = "Crop corners"
        customActions = listOf("Top left","Top right","Bottom right","Bottom left").flatMapIndexed { n, name ->
            val i = n*2
            listOf("left" to Offset(-.01f,0f), "right" to Offset(.01f,0f),
                "up" to Offset(0f,-.01f), "down" to Offset(0f,.01f)).map { (direction, step) ->
                CustomAccessibilityAction("$name corner $direction") { move(i,current[i]+step.x,current[i+1]+step.y) }
            }
        }
    }.pointerInput(Unit) {
        var position = Offset.Zero
        detectDragGestures(
            onDragStart = { down ->
                fun point(i: Int) = Offset(current[i]*size.width, current[i+1]*size.height)
                val i = (0..6 step 2).minBy { (point(it)-down).getDistanceSquared() }
                if ((point(i)-down).getDistance() <= 56.dp.toPx()) {
                    active = i
                    position = point(i)
                }
            },
            onDragEnd = { active = -1 }, onDragCancel = { active = -1 },
        ) { touch, delta ->
            if (active >= 0) {
                touch.consume()
                position += delta
                move(active, position.x/size.width, position.y/size.height)
            }
        }
    }) {
        fun point(i: Int) = Offset(corners[i]*size.width, corners[i+1]*size.height)
        val polygon = Path().apply {
            moveTo(point(0).x, point(0).y)
            for (i in 2..6 step 2) lineTo(point(i).x, point(i).y)
            close()
        }
        drawPath(Path().apply {
            fillType = PathFillType.EvenOdd
            addRect(Rect(Offset.Zero, size))
            addPath(polygon)
        }, Color.Black.copy(alpha = .52f))
        drawPath(polygon, Color.Black.copy(alpha = .55f), style = Stroke(4.dp.toPx()))
        drawPath(polygon, ink, style = Stroke(2.dp.toPx()))
        for (i in 0..6 step 2) {
            val radius = if (active == i) 14.dp.toPx() else 10.dp.toPx()
            drawCircle(Color.Black.copy(alpha = .7f), radius + 1.dp.toPx(), point(i))
            drawCircle(Color.White, radius, point(i))
            drawCircle(Color(0xff006854), radius - 3.dp.toPx(), point(i))
        }
    }
}
