// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui.viewers.pdf

import android.graphics.Bitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.FileCopy
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.RotateRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.offlineoffice.app.session.PdfSession
import dev.offlineoffice.pdf.PdfOpenException
import dev.offlineoffice.pdf.PageSize
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Page thumbnails. Tapping one jumps to it; a long press starts selecting pages to rotate,
 * move, extract to a new PDF or delete. Pages of another PDF can be inserted too.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PagesSheet(session: PdfSession, current: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit, onMessage: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val revision by session.revision.collectAsState()
    var dragged by remember(revision) { mutableStateOf<Int?>(null) }
    var hovered by remember(revision) { mutableStateOf<Int?>(null) }
    var shift by remember(revision) { mutableStateOf(Offset.Zero) }
    val selected = remember { mutableStateListOf<Int>() }
    var selecting by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var savingImages by remember { mutableStateOf<List<Int>?>(null) }
    var showInsert by remember { mutableStateOf(false) }
    var review by remember(revision) { mutableStateOf(false) }
    val pageCount = session.pageSizes.size
    val grid = rememberLazyGridState(current.coerceIn(0, (pageCount - 1).coerceAtLeast(0)))
    val after = (selected.maxOrNull() ?: current).coerceIn(0, (pageCount - 1).coerceAtLeast(0))
    val insertAt = (after + 1).coerceAtMost(pageCount)
    val paper = session.pageSizes.getOrNull(after) ?: PageSize(595f, 842f)

    fun endSelection() {
        selecting = false
        selected.clear()
    }

    fun run(done: String, reveal: Int? = null, action: suspend () -> Boolean) {
        if (busy) return
        busy = true
        scope.launch {
            val ok = runCatching { action() }.getOrElse { false }
            busy = false
            onMessage(if (ok) done else "That didn't work")
            if (ok) {
                endSelection()
                if (reveal != null) grid.scrollToItem(reveal)
            }
        }
    }

    // Extract: the chosen pages become a new PDF, written where the user picks.
    var extracting by remember { mutableStateOf<List<Int>>(emptyList()) }
    val extract = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri: Uri? ->
        val pages = extracting
        if (uri == null || pages.isEmpty()) return@rememberLauncherForActivityResult
        run(if (pages.size == 1) "Page saved as a new PDF" else "${pages.size} pages saved as a new PDF") {
            val temp = File(context.cacheDir, "extract.pdf")
            try {
                session.extractPages(pages, temp)
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri, "wt")!!.use { out -> temp.inputStream().use { it.copyTo(out) } }
                }
                true
            } finally {
                temp.delete()
            }
        }
    }
    val picturePage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) run("Picture inserted on page ${insertAt + 1}", insertAt) {
            val picture = readPicture(context, uri)
            try {
                session.insertGenerated(context.cacheDir, insertAt) { writePage(it, paper, picture) }
            } finally {
                picture.recycle()
            }
        }
    }
    // Insert after the selected pages, or after the page we were reading.
    val insert = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val at = insertAt
        busy = true
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) { context.contentResolver.openFileDescriptor(uri, "r") }!!.use { session.insertPdf(it, at) }
            }
            busy = false
            onMessage(
                when {
                    result.exceptionOrNull().let { it is PdfOpenException && it.needsPassword } -> "That PDF is password protected"
                    result.getOrNull() == true -> "Pages inserted"
                    else -> "Could not insert that file"
                },
            )
            if (result.getOrNull() == true) {
                endSelection()
                grid.scrollToItem(at)
            }
        }
    }

    savingImages?.let { pages ->
        PageImagesDialog(
            session, session.documentName, selection = pages.takeIf { it.size < pageCount },
            onDismiss = { savingImages = null; endSelection() },
        )
    }

    Dialog(onDismissRequest = { if (!busy) onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize().padding(16.dp), shape = MaterialTheme.shapes.large) {
            Column {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (selecting) "${selected.size} selected" else "Pages ($pageCount)",
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    if (selecting) {
                        IconButton(onClick = ::endSelection, enabled = !busy) { Icon(Icons.Outlined.Close, "Cancel selection") }
                    } else {
                        IconButton(onClick = { selecting = true }, enabled = !busy) { Icon(Icons.Outlined.Checklist, "Select pages") }
                        IconButton(onClick = { savingImages = session.pageSizes.indices.toList() }, enabled = !busy) {
                            Icon(Icons.Outlined.Image, "Save all pages as images")
                        }
                    }
                    Box {
                        IconButton(onClick = { showInsert = true }, enabled = !busy) {
                            Icon(Icons.Outlined.NoteAdd, "Insert after page $insertAt")
                        }
                        DropdownMenu(expanded = showInsert, onDismissRequest = { showInsert = false }) {
                            Text(
                                "After page $insertAt",
                                Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            DropdownMenuItem(text = { Text("Blank page") }, onClick = {
                                showInsert = false
                                run("Blank page inserted", insertAt) {
                                    session.insertGenerated(context.cacheDir, insertAt) { writePage(it, paper) }
                                }
                            })
                            DropdownMenuItem(text = { Text("Page from picture") }, onClick = {
                                showInsert = false
                                picturePage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            })
                            DropdownMenuItem(text = { Text("Pages from PDF") }, onClick = {
                                showInsert = false
                                insert.launch(arrayOf("application/pdf"))
                            })
                        }
                    }
                    if (!selecting) {
                        IconButton(onClick = onDismiss, enabled = !busy) { Icon(Icons.Outlined.Close, "Close") }
                    }
                }
                if (!selecting && !busy) TextButton(onClick={review=true},modifier=Modifier.padding(start=8.dp)) {
                    Text("Find blank and duplicate pages")
                }
                if (review) {
                    val sizes=session.pageSizes
                    PageAuditDialog(close={review=false},reveal={ review=false; onPick(it) }) { progress ->
                        findPageFlags(sizes.size,{sizes[it]},progress) { i,w,h ->
                            check(session.revision.value==revision)
                            session.renderRegion(i,w,h,0,0,w,h)
                        }
                    }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (selecting) {
                    val sorted = selected.sorted()
                    val any = sorted.isNotEmpty() && !busy
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
                        TextButton(onClick = { run("Rotated") { session.rotatePages(sorted, 1) } }, enabled = any) {
                            Icon(Icons.Outlined.RotateRight, null)
                            Text(" Rotate")
                        }
                        TextButton(onClick = { moving = true }, enabled = any) {
                            Icon(Icons.AutoMirrored.Outlined.DriveFileMove, null)
                            Text(" Move")
                        }
                        TextButton(onClick = {
                            run(if (sorted.size == 1) "Page duplicated" else "Pages duplicated", insertAt) {
                                session.insertGenerated(context.cacheDir, insertAt) { session.extractPages(sorted, it) }
                            }
                        }, enabled = any) {
                            Icon(Icons.Outlined.FileCopy, null)
                            Text(" Duplicate")
                        }
                        TextButton(onClick = { extracting = sorted; extract.launch("Pages.pdf") }, enabled = any) {
                            Icon(Icons.Outlined.FileCopy, null)
                            Text(" Extract")
                        }
                        TextButton(onClick = { savingImages = sorted }, enabled = any) {
                            Icon(Icons.Outlined.Image, null)
                            Text(" Save as images")
                        }
                        TextButton(onClick = { confirmDelete = true }, enabled = any && sorted.size < pageCount) {
                            Icon(Icons.Outlined.Delete, null)
                            Text(" Delete")
                        }
                    }
                    Text(
                        if (hovered!=null) "Drop at position ${(hovered ?: 0)+1}" else "Tap to select. Hold and drag a page to move it.",
                        Modifier.padding(horizontal = 16.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(140.dp),
                    state = grid,
                    contentPadding = PaddingValues(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(pageCount) { index ->
                        val lifted=dragged==index
                        val mark=if(hovered==index && !lifted) Modifier.border(2.dp,MaterialTheme.colorScheme.primary)
                            else Modifier
                        Box(mark.zIndex(if(lifted) 1f else 0f).pointerInput(index,selecting,busy,revision) {
                            if(!selecting || busy) return@pointerInput
                            var origin=Offset.Zero
                            fun reset() { dragged=null; hovered=null; shift=Offset.Zero }
                            detectDragGesturesAfterLongPress(
                                onDragStart={ point ->
                                    val item=grid.layoutInfo.visibleItemsInfo.firstOrNull{it.index==index}
                                    if(item!=null) {
                                        origin=point+Offset(item.offset.x.toFloat(),item.offset.y.toFloat())
                                        dragged=index
                                    }
                                },
                                onDragCancel={reset()},
                                onDragEnd={
                                    val dest=hovered
                                    val active=dragged==index
                                    reset()
                                    if(active && dest!=null && dest!=index && revision==session.revision.value)
                                        run("Page moved",dest){session.movePages(listOf(index),dest)}
                                }
                            ){change,delta->
                                change.consume()
                                shift+=delta
                                val at=origin+shift
                                hovered=grid.layoutInfo.visibleItemsInfo.firstOrNull{
                                    at.x>=it.offset.x && at.x<it.offset.x+it.size.width &&
                                    at.y>=it.offset.y && at.y<it.offset.y+it.size.height
                                }?.index
                            }
                        }.graphicsLayer {
                            if(lifted){
                                translationX=shift.x;translationY=shift.y
                                scaleX=1.04f;scaleY=1.04f;shadowElevation=10.dp.toPx()
                            }
                        }) {
                        Thumbnail(
                            session, index, revision,
                            current = index == current,
                            checked = selecting && index in selected,
                            onClick = {
                                when {
                                    busy -> Unit
                                    !selecting -> onPick(index)
                                    index in selected -> selected.remove(index)
                                    else -> selected.add(index)
                                }
                            },
                            onLongClick = if(selecting) null else ({
                                if (!busy && !selecting) {
                                    selecting = true
                                    if (index !in selected) selected.add(index)
                                }
                            }),
                        )
                        }
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        val n = selected.size
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(if (n == 1) "Delete page ${selected.first() + 1}?" else "Delete $n pages?") },
            text = {
                val what = if (n == 1) "It is" else "They are"
                Text("$what removed from this document when you save it. Until then, Discard changes brings it all back.")
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    val pages = selected.sorted()
                    run(if (pages.size == 1) "Page deleted" else "${pages.size} pages deleted") { session.deletePages(pages) }
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
    if (moving) {
        var target by remember { mutableStateOf("") }
        val position = target.toIntOrNull()?.takeIf { it in 1..pageCount }
        AlertDialog(
            onDismissRequest = { moving = false },
            title = { Text("Move to position") },
            text = {
                OutlinedTextField(
                    value = target,
                    onValueChange = { target = it.filter(Char::isDigit).take(6) },
                    label = { Text("Position (1 to $pageCount)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            },
            confirmButton = {
                TextButton(enabled = position != null, onClick = {
                    moving = false
                    val pages = selected.sorted()
                    // The position counts in the document after the move.
                    val dest = (position!! - 1).coerceAtMost(pageCount - pages.size)
                    run("Moved") { session.movePages(pages, dest) }
                }) { Text("Move") }
            },
            dismissButton = { TextButton(onClick = { moving = false }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Thumbnail(
    session: PdfSession,
    index: Int,
    revision: Int,
    current: Boolean,
    checked: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
) {
    val size = session.pageSizes[index]
    val bitmap by produceState<Bitmap?>(null, index, revision) {
        value = runCatching { session.renderPage(index, THUMB_WIDTH_PX) }.getOrNull()
    }
    val highlighted = checked || current
    val night = dev.offlineoffice.app.ui.LocalDarkTheme.current
    Column(
        Modifier.combinedClickable(role = Role.Button, onClickLabel = "Page ${index + 1}", onLongClickLabel = "Select", onClick = onClick, onLongClick = onLongClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(size.width / size.height)
                .background(if (night) Color.Black else Color.White)
                .border(if (highlighted) 3.dp else 1.dp, if (highlighted) MaterialTheme.colorScheme.primary else if (night) Color(0xFF232B34) else Color.LightGray),
        ) {
            bitmap?.let { Image(it.asImageBitmap(), "Page ${index + 1}", Modifier.fillMaxSize(), colorFilter = if (night) nightFilter else null) }
            if (checked) {
                Icon(
                    Icons.Outlined.CheckCircle, "Selected",
                    Modifier.align(Alignment.TopEnd).padding(4.dp).background(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.shapes.extraLarge),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text("${index + 1}", style = MaterialTheme.typography.labelMedium)
    }
}

private const val THUMB_WIDTH_PX = 240
