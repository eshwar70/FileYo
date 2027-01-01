// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui.viewers.pdf

import android.widget.Toast
import dev.offlineoffice.app.session.ScanFit
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.BorderColor
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CropSquare
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.FormatStrikethrough
import androidx.compose.material.icons.outlined.FormatUnderlined
import androidx.compose.material.icons.outlined.Gesture
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.offlineoffice.app.session.PdfSession
import dev.offlineoffice.app.session.convertScan
import dev.offlineoffice.app.session.changeWord
import dev.offlineoffice.app.ui.LocalAmoled
import dev.offlineoffice.app.ui.LocalDarkTheme
import dev.offlineoffice.app.ui.LocalFullScreen
import dev.offlineoffice.app.ui.LocalStyle
import dev.offlineoffice.app.ui.feedbackMotionEnabled
import dev.offlineoffice.app.ui.openExternalLink
import dev.offlineoffice.app.ui.pressSpring
import dev.offlineoffice.app.text.WordCounter
import dev.offlineoffice.pdf.AnnotType
import dev.offlineoffice.pdf.FormType
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * The PDF viewer: continuous pages with pinch/button zoom and sharp re-rendering, thumbnails,
 * search, AcroForm filling, flat-form marks and signatures.
 */
@Composable
fun PdfViewer(session: PdfSession, onRemoveLock: (() -> Unit)? = null) {
    val locked by session.locked.collectAsState()
    if (locked) {
        PasswordPrompt(session)
        return
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState(session.initialPage, session.initialOffset)
    val hScroll = rememberScrollState()
    val onMessage: (String) -> Unit = { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    val state = remember(session) { PdfViewerState(session, listState, hScroll, scope, onMessage) }
    // True size: a point is 1/72 inch, and Android draws 160 dp per inch.
    state.actualScale = LocalDensity.current.density * 160f / 72f
    var showThumbnails by remember { mutableStateOf(false) }
    var showSignatures by remember { mutableStateOf(false) }

    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .collect { (page, offset) ->
                session.currentPage = page
                session.currentOffset = offset
            }
    }
    LaunchedEffect(session) { session.findRequests.collect { state.searchOpen = true } }
    // The pens are shared by every document and kept between sessions.
    LaunchedEffect(state) {
        PenStore.load(context)
        combine(PenStore.pens, PenStore.selected) { pens, slot -> pens[slot] }.collect { pen ->
            state.inkColor = pen.color
            state.inkWidth = pen.width
        }
    }
    // Tapping a signature field opens the picker for it.
    LaunchedEffect(state) {
        snapshotFlow { state.signatureTarget }.collect { if (it != null) showSignatures = true }
    }

    val marks by session.marks.collectAsState()
    val pending = marks.lastOrNull()
    val fullScreen = LocalFullScreen.current
    val motion = feedbackMotionEnabled()
    LaunchedEffect(pending?.id) { state.selectedMark = pending?.id }

    Column(Modifier.fillMaxSize()) {
        if (pending != null) {
            MarkActions(state, pending)
        } else if (state.editTextMode) {
            // Inspect only the settled page. Reading words never rebuilds the page.
            val page = listState.firstVisibleItemIndex
            val moving = listState.isScrollInProgress
            var detecting by remember(page) { mutableStateOf(false) }
            LaunchedEffect(page, moving) {
                if (moving || state.scannedPage == page) return@LaunchedEffect
                state.scanArea = null
                state.scannedPage = -1
                state.reviewWords = emptyList()
                kotlinx.coroutines.delay(360)
                detecting = true
                try {
                    if (!session.passwordProtected && page in session.pageSizes.indices &&
                        session.scanSource(page,false) && session.pageText(page).isBlank() &&
                        state.scannedPage == -1 && state.textTarget == null) {
                        state.reviewRevision = -1
                        state.scannedPage = page
                    }
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    // Manual OCR and editing remain available.
                } finally { detecting = false }
            }
            val canUndo by session.canUndo.collectAsState()
            val editBarColor = if (LocalAmoled.current) Color(0xFF0E1319) else MaterialTheme.colorScheme.surfaceContainer
            Surface(color = editBarColor) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = state::undo, enabled = canUndo) {
                        Icon(Icons.AutoMirrored.Outlined.Undo, "Undo")
                    }
                    Text(when { detecting -> "Checking page…" ; state.scannedPage == page && state.reviewRevision < 0 -> "Finding words…" ; state.scannedPage == page && state.reviewWords.isNotEmpty() -> "Tap a word" ; else -> "Tap text or a field" }, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    ReviewRecognized(state)
                    ScanButton(state)
                    TextButton(onClick = state::toggleTextMode) { Text("Done") }
                }
            }
        }
        if (session.passwordProtected && !fullScreen) {
            var acknowledged by remember(session) { mutableStateOf(false) }
            if (!acknowledged) Notice((session.restrictionHint?:"Protected PDF. Restrictions unknown.")+" Exports may lose encryption. Keep your original.", "OK") { acknowledged=true }
        }
        if (session.possibleSignature && !fullScreen) {
            var warned by remember(session) { mutableStateOf(false) }
            if (!warned) Notice("Possible certificate signature. FileYo cannot verify it. Editing may invalidate it. Save a copy.", "OK") { warned = true }
        }
        if (session.formType == FormType.XFA_FULL) {
            Notice("This form uses XFA, which is not supported. Only its static content is shown and it cannot be filled.")
        }
        if (state.searchOpen) SearchBar(state)

        val density = LocalDensity.current
        val canvasBackdrop = when {
            LocalAmoled.current -> Color(0xFF0A0E13)
            LocalDarkTheme.current -> Color(0xFF181F26)
            else -> Color(0xFF5F6368)
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().background(canvasBackdrop).clipToBounds()) {
            val viewport = IntSize(constraints.maxWidth, constraints.maxHeight)
            state.viewport = viewport
            state.paddingPx = with(density) { 8.dp.toPx() }
            val contentWidth = with(density) { state.contentWidthPx.toDp() }
            val bottomClearance = if (fullScreen) 8.dp else 92.dp
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(state) { detectPinch(state) }
                    .graphicsLayer {
                        val g = state.gestureScale
                        scaleX = g
                        scaleY = g
                        transformOrigin = TransformOrigin(
                            state.gestureFocal.x / viewport.width.coerceAtLeast(1),
                            state.gestureFocal.y / viewport.height.coerceAtLeast(1),
                        )
                    }
                    .horizontalScroll(hScroll, enabled = state.contentWidthPx > viewport.width),
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.width(contentWidth).fillMaxHeight(),
                    contentPadding = PaddingValues(start = 8.dp, top = 8.dp, end = 8.dp, bottom = bottomClearance),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    items(session.pageSizes.size) { index -> PdfPageItem(state, index) }
                }
            }
            // Contextual tool bars sit cleanly right above the floating bottom pill so they never overlap it.
            val contextualBottomPad = if (fullScreen) 12.dp else 90.dp
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 12.dp, end = 12.dp, bottom = contextualBottomPad),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                state.tool?.let { tool ->
                    Notice(tool.hint, action = "Cancel") { state.tool = null }
                }
                state.selection?.let { selection ->
                    SelectionBar(state, selection)
                }
                state.selectedHighlight?.let { annotation ->
                    val label = if (annotation.type == AnnotType.NOTE) "Note: ${state.selectedNoteText.orEmpty()}" else annotation.type.label
                    Notice(label, action = "Remove", onAction = state::removeSelectedHighlight)
                }
                state.drawTool?.let { tool ->
                    DrawBar(state, tool)
                }
            }
            PdfMiniPageScrubber(
                state = state,
                listState = listState,
                trackHeightPx = viewport.height,
                bottomInsetPx = with(density) { if (fullScreen) 12.dp.toPx() else 90.dp.toPx() },
                modifier = Modifier.align(Alignment.TopEnd),
            )
            // Sleek uninterrupted floating bottom pill: Edit · Mark · Draw · Sign · More
            androidx.compose.animation.AnimatedVisibility(
                visible = !fullScreen,
                enter = fadeIn(tween(if (motion) 180 else 0)),
                exit = fadeOut(tween(if (motion) 140 else 0)),
                modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                PdfBottomPill(
                    state = state,
                    onThumbnails = {
                        state.commitEdit()
                        state.finishDrawing()
                        state.clearSelection()
                        state.selectAnnotation(null)
                        state.closeSearch()
                        state.tool = null
                        showThumbnails = true
                    },
                    onSign = {
                        state.commitEdit()
                        state.finishDrawing()
                        state.clearSelection()
                        state.selectAnnotation(null)
                        state.tool = null
                        state.signatureTarget = null
                        showSignatures = true
                    },
                    onRemoveLock = if (session.passwordProtected && !locked) onRemoveLock else null,
                )
            }
        }
    }

    state.textTarget?.let { EditExistingText(state, it) }
    if (showThumbnails) {
        PagesSheet(
            session = session,
            current = listState.firstVisibleItemIndex,
            onPick = { page -> showThumbnails = false; state.jumpTo(page) },
            onDismiss = { showThumbnails = false },
            onMessage = onMessage,
        )
    }
    state.noteDraft?.let { NoteDialog(onAdd = state::addNote, onDismiss = { state.noteDraft = null }) }
    state.pendingLink?.let { LinkDialog(it, onDismiss = { state.pendingLink = null }) }
    if (showSignatures) {
        SignatureSheet(
            onDismiss = { showSignatures = false; state.signatureTarget = null },
            onPick = { bitmap, initials -> showSignatures = false; state.placeSignature(bitmap, initials) },
            onMessage = onMessage,
        )
    }
}

/**
 * Collapsible right-edge mini page scrubber pill: shows "page / total" while scrolling,
 * dragging, or briefly on multi-page PDFs, fades smoothly out when idle, and lets the user
 * drag vertically along the right edge to jump quickly to any page.
 */
@Composable
private fun PdfMiniPageScrubber(
    state: PdfViewerState,
    listState: LazyListState,
    trackHeightPx: Int,
    bottomInsetPx: Float = 0f,
    modifier: Modifier = Modifier,
) {
    val pages = state.session.pageSizes.size
    if (pages <= 0) return

    val motion = feedbackMotionEnabled()
    val scale = state.scale
    val spacing = state.paddingPx
    val tops = remember(scale, spacing, pages) {
        FloatArray(pages + 1).also { t ->
            t[0] = spacing
            for (i in 0 until pages) t[i + 1] = t[i] + state.pageHeightPx(i, scale) + spacing
        }
    }
    val scrollRange = (tops[pages] - trackHeightPx).coerceAtLeast(0f)

    val density = LocalDensity.current
    val pillHeightPx = with(density) { 40.dp.toPx() }
    val verticalPadPx = with(density) { 12.dp.toPx() }
    val effectiveBottomPx = maxOf(verticalPadPx, bottomInsetPx)
    val travel = (trackHeightPx - pillHeightPx - verticalPadPx - effectiveBottomPx).coerceAtLeast(1f)

    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    var expanded by remember(pages) { mutableStateOf(pages > 1) }

    val scrolled = (tops[listState.firstVisibleItemIndex.coerceIn(0, pages - 1)] - spacing +
        listState.firstVisibleItemScrollOffset).coerceAtLeast(0f)
    val fraction = dragFraction ?: when {
        scrollRange > 0f -> (scrolled / scrollRange).coerceIn(0f, 1f)
        pages > 1 -> (listState.firstVisibleItemIndex.toFloat() / (pages - 1)).coerceIn(0f, 1f)
        else -> 0f
    }
    val currentFraction by rememberUpdatedState(fraction)

    fun anchorFor(f: Float): Pair<Int, Int> {
        if (scrollRange <= 0f) {
            return (f * (pages - 1)).roundToInt().coerceIn(0, pages - 1) to 0
        }
        val y = f * scrollRange + spacing
        var lo = 0
        var hi = pages - 1
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (tops[mid] <= y) lo = mid else hi = mid - 1
        }
        return lo to (y - tops[lo]).roundToInt().coerceAtLeast(0)
    }

    LaunchedEffect(listState, pages) {
        snapshotFlow { listState.isScrollInProgress || dragging }.collectLatest { active ->
            if (active) {
                expanded = true
            } else {
                delay(1800)
                expanded = false
            }
        }
    }
    LaunchedEffect(listState, tops, scrollRange) {
        snapshotFlow { dragFraction }.filterNotNull().collectLatest { f ->
            val (index, offset) = anchorFor(f)
            listState.scrollToItem(index, offset)
        }
    }

    val displayedPage = if (dragging) anchorFor(fraction).first + 1 else (listState.firstVisibleItemIndex + 1).coerceIn(1, pages)
    val offsetY = (verticalPadPx + fraction * travel).roundToInt()

    Box(modifier.fillMaxHeight()) {
        Row(
            modifier = Modifier
                .offset { IntOffset(0, offsetY) }
                .padding(end = 6.dp)
                .pointerInput(travel, tops, pages, scrollRange) {
                    if (pages <= 1) return@pointerInput
                    var start = 0f
                    var moved = 0f
                    detectVerticalDragGestures(
                        onDragStart = { dragging = true; expanded = true; start = currentFraction; moved = 0f },
                        onDragEnd = { dragging = false; dragFraction = null },
                        onDragCancel = { dragging = false; dragFraction = null },
                    ) { change, dy ->
                        change.consume()
                        moved += dy
                        dragFraction = (start + moved / travel).coerceIn(0f, 1f)
                    }
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Floating mini page preview bubble beside the thumb while dragging.
            AnimatedVisibility(
                visible = dragging,
                enter = fadeIn(tween(if (motion) 120 else 0)),
                exit = fadeOut(tween(if (motion) 160 else 0)),
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.96f),
                    shadowElevation = 6.dp,
                ) {
                    Text(
                        text = "Page $displayedPage of $pages",
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        color = MaterialTheme.colorScheme.inverseOnSurface,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
            AnimatedVisibility(
                visible = expanded && !dragging,
                enter = fadeIn(tween(if (motion) 140 else 0)),
                exit = fadeOut(tween(if (motion) 180 else 0)),
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.84f),
                    shadowElevation = 2.dp,
                ) {
                    Text(
                        text = "$displayedPage / $pages",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        color = MaterialTheme.colorScheme.inverseOnSurface,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
            if (pages > 1) {
                Surface(
                    modifier = Modifier
                        .size(width = if (dragging) 8.dp else 5.dp, height = 40.dp)
                        .clickable { expanded = !expanded },
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.primary.copy(
                        alpha = when {
                            dragging -> 1f
                            expanded -> 0.82f
                            else -> 0.36f
                        },
                    ),
                ) {}
            }
        }
    }
}

/** Two-finger pinch: scales the viewport visually, then commits the zoom on release. */
private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.detectPinch(state: PdfViewerState) {
    awaitEachGesture {
        var pinching = false
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (state.stylusOnly && state.drawTool == DrawTool.INK &&
                event.changes.any { it.type == androidx.compose.ui.input.pointer.PointerType.Stylus }) continue
            if (event.changes.count { it.pressed } >= 2) {
                if (!pinching) {
                    pinching = true
                    state.commitEdit()
                    state.gestureFocal = event.calculateCentroid(useCurrent = true)
                }
                val min = state.minZoom / state.zoom
                val max = state.maxZoom / state.zoom
                state.gestureScale = (state.gestureScale * event.calculateZoom()).coerceIn(min, max)
                event.changes.forEach { it.consume() }
            }
        } while (event.changes.any { it.pressed })
        if (pinching) state.endPinch()
    }
}

@Composable
private fun PdfBottomPill(
    state: PdfViewerState,
    onThumbnails: () -> Unit,
    onSign: () -> Unit,
    onRemoveLock: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val amoled = LocalAmoled.current
    val motion = feedbackMotionEnabled()
    val pillColor = if (amoled) Color(0xFF0E1319) else colors.surfaceContainerLowest
    val pillBorder = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = if (amoled) 0.9f else 0.75f))

    var loadingPicture by remember { mutableStateOf(false) }
    val picturePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            loadingPicture = true
            try {
                val image = readPicture(context, uri)
                state.placePicture(image)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                state.showMessage("Could not open that picture")
            } finally {
                loadingPicture = false
            }
        }
    }
    var redact by remember { mutableStateOf(false) }
    if (redact) RedactDialog(state) { redact = false }
    var compress by remember { mutableStateOf(false) }
    var forms by remember { mutableStateOf(false) }
    var designer by remember { mutableStateOf(false) }
    if (designer) FormDesigner(state) { designer = false }
    var flatten by remember { mutableStateOf(false) }
    if (forms) FormReview(state, { forms = false }, { forms = false; flatten = true; compress = true })
    if (compress) CompactDialog(state, flatten) { compress = false; flatten = false }
    var ocrPage by remember { mutableStateOf<Int?>(null) }
    ocrPage?.let { page -> ScanOcrDialog(state, page) { ocrPage = null } }

    var editMenu by remember { mutableStateOf(false) }
    var markMenu by remember { mutableStateOf(false) }
    var drawMenu by remember { mutableStateOf(false) }
    var moreMenu by remember { mutableStateOf(false) }
    val canUndo by state.session.canUndo.collectAsState()

    val editActive = state.editTextMode || state.tool == PlaceTool.TEXT ||
        state.tool == PlaceTool.CHECK || state.tool == PlaceTool.CROSS || editMenu
    val markActive = state.tool == PlaceTool.NOTE || state.selection != null || markMenu
    val drawActive = state.drawTool != null || drawMenu
    val moreActive = moreMenu

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (loadingPicture) {
            Notice("Opening picture…")
        }
        Surface(
            modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth().height(62.dp),
            shape = CircleShape,
            color = pillColor,
            shadowElevation = if (amoled) 0.dp else 8.dp,
            border = pillBorder,
        ) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 5.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) {
                    PdfPillItem(
                        label = "Edit",
                        active = editActive,
                        motion = motion,
                        onClick = { editMenu = true },
                    ) { tint ->
                        Icon(Icons.Outlined.EditNote, null, Modifier.size(21.dp), tint = tint)
                    }
                    DropdownMenu(expanded = editMenu, onDismissRequest = { editMenu = false }) {
                        DropdownMenuItem(
                            text = { Text(if (state.editTextMode) "Done editing text" else "Edit text") },
                            leadingIcon = { Icon(Icons.Outlined.EditNote, null) },
                            onClick = { editMenu = false; state.toggleTextMode() },
                        )
                        DropdownMenuItem(
                            text = { Text("Add text") },
                            onClick = { editMenu = false; state.commitEdit(); state.finishDrawing(); state.tool = PlaceTool.TEXT },
                        )
                        DropdownMenuItem(
                            text = { Text("Add check mark  ✓") },
                            onClick = { editMenu = false; state.commitEdit(); state.finishDrawing(); state.tool = PlaceTool.CHECK },
                        )
                        DropdownMenuItem(
                            text = { Text("Add cross mark  ✗") },
                            onClick = { editMenu = false; state.commitEdit(); state.finishDrawing(); state.tool = PlaceTool.CROSS },
                        )
                        if (canUndo) {
                            DropdownMenuItem(
                                text = { Text("Undo") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Outlined.Undo, null) },
                                onClick = { editMenu = false; state.undo() },
                            )
                        }
                    }
                }
                Box(Modifier.weight(1f)) {
                    PdfPillItem(
                        label = "Mark",
                        active = markActive,
                        motion = motion,
                        onClick = { state.commitEdit(); markMenu = true },
                    ) { tint ->
                        Icon(Icons.Outlined.BorderColor, null, Modifier.size(20.dp), tint = tint)
                    }
                    DropdownMenu(expanded = markMenu, onDismissRequest = { markMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("Highlight or underline") },
                            leadingIcon = { Icon(Icons.Outlined.BorderColor, null) },
                            onClick = {
                                markMenu = false
                                state.showMessage("Long-press a word and drag to select text, then choose a highlight colour, underline or strike-out.")
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Add note") },
                            leadingIcon = { Icon(Icons.Outlined.StickyNote2, null) },
                            onClick = { markMenu = false; state.finishDrawing(); state.tool = PlaceTool.NOTE },
                        )
                    }
                }
                Box(Modifier.weight(1f)) {
                    PdfPillItem(
                        label = "Draw",
                        active = drawActive,
                        motion = motion,
                        onClick = { state.commitEdit(); drawMenu = true },
                    ) { tint ->
                        Icon(Icons.Outlined.Gesture, null, Modifier.size(20.dp), tint = tint)
                    }
                    DropdownMenu(expanded = drawMenu, onDismissRequest = { drawMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("Freehand ink") },
                            leadingIcon = { Icon(Icons.Outlined.Gesture, null) },
                            onClick = { drawMenu = false; state.startDrawing(DrawTool.INK) },
                        )
                        DropdownMenuItem(
                            text = { Text("Rectangle") },
                            leadingIcon = { Icon(Icons.Outlined.CropSquare, null) },
                            onClick = { drawMenu = false; state.startDrawing(DrawTool.RECT) },
                        )
                        DropdownMenuItem(
                            text = { Text("Ellipse") },
                            leadingIcon = { Icon(Icons.Outlined.Circle, null) },
                            onClick = { drawMenu = false; state.startDrawing(DrawTool.ELLIPSE) },
                        )
                    }
                }
                Box(Modifier.weight(1f)) {
                    PdfPillItem(
                        label = "Sign",
                        active = false,
                        motion = motion,
                        onClick = onSign,
                    ) { tint ->
                        Icon(Icons.Outlined.Draw, null, Modifier.size(20.dp), tint = tint)
                    }
                }
                Box(Modifier.weight(1f)) {
                    PdfPillItem(
                        label = "More",
                        active = moreActive,
                        motion = motion,
                        onClick = { moreMenu = true },
                    ) { tint ->
                        Icon(Icons.Outlined.MoreVert, null, Modifier.size(20.dp), tint = tint)
                    }
                    DropdownMenu(expanded = moreMenu, onDismissRequest = { moreMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("OCR / Find words") },
                            leadingIcon = { Icon(Icons.Outlined.EditNote, null) },
                            onClick = {
                                moreMenu = false
                                state.commitEdit()
                                state.clearSelection()
                                val current = state.session.currentPage
                                scope.launch {
                                    if (state.session.scanSource(current, true)) ocrPage = current
                                    else state.showMessage("Original layout kept. Tap a blue text outline. OCR is for image-only pages.")
                                }
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Redact & clean") },
                            leadingIcon = { Icon(Icons.Outlined.Brush, null) },
                            onClick = {
                                moreMenu = false
                                if (state.session.pageSizes.isNotEmpty()) {
                                    state.commitEdit()
                                    state.finishDrawing()
                                    redact = true
                                }
                            },
                        )
                        if (state.session.formType == FormType.ACRO_FORM || state.session.formType == FormType.XFA_FOREGROUND) {
                            DropdownMenuItem(
                                text = { Text("Form fields") },
                                leadingIcon = { Icon(Icons.Outlined.Checklist, null) },
                                onClick = {
                                    moreMenu = false
                                    state.commitEdit()
                                    state.finishDrawing()
                                    forms = true
                                },
                            )
                        }
                        if (!state.session.prefersSaveAsNew && state.session.marks.value.isEmpty()) {
                            DropdownMenuItem(
                                text = { Text("Create form") },
                                leadingIcon = { Icon(Icons.Outlined.Checklist, null) },
                                onClick = { moreMenu = false; designer = true },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Pages / Thumbnails") },
                            leadingIcon = { Icon(Icons.Outlined.GridView, null) },
                            onClick = { moreMenu = false; onThumbnails() },
                        )
                        DropdownMenuItem(
                            text = { Text("Pictures") },
                            leadingIcon = { Icon(Icons.Outlined.Image, null) },
                            onClick = {
                                moreMenu = false
                                state.finishDrawing()
                                state.clearSelection()
                                state.selectAnnotation(null)
                                state.tool = null
                                picturePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Search") },
                            leadingIcon = { Icon(Icons.Outlined.Search, null) },
                            onClick = {
                                moreMenu = false
                                state.searchOpen = !state.searchOpen
                                if (!state.searchOpen) state.closeSearch()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Compress") },
                            onClick = {
                                moreMenu = false
                                if (state.session.pageSizes.isNotEmpty()) {
                                    state.commitEdit()
                                    state.finishDrawing()
                                    compress = true
                                }
                            },
                        )
                        if (canUndo) {
                            DropdownMenuItem(
                                text = { Text("Undo") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Outlined.Undo, null) },
                                onClick = { moreMenu = false; state.undo() },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Zoom in (${state.percent}%)") },
                            leadingIcon = { Icon(Icons.Outlined.ZoomIn, null) },
                            enabled = state.zoom < state.maxZoom * 0.999f,
                            onClick = { moreMenu = false; state.zoomBy(1.25f) },
                        )
                        DropdownMenuItem(
                            text = { Text("Zoom out") },
                            leadingIcon = { Icon(Icons.Outlined.ZoomOut, null) },
                            enabled = state.zoom > state.minZoom * 1.001f,
                            onClick = { moreMenu = false; state.zoomBy(1 / 1.25f) },
                        )
                        DropdownMenuItem(
                            text = { Text("Fit width") },
                            onClick = { moreMenu = false; state.zoomTo(1f) },
                        )
                        DropdownMenuItem(
                            text = { Text("Fit page") },
                            onClick = { moreMenu = false; state.zoomTo(state.fitPageZoom) },
                        )
                        if (onRemoveLock != null) {
                            DropdownMenuItem(
                                text = { Text("Remove file lock") },
                                leadingIcon = { Icon(Icons.Outlined.Lock, null) },
                                onClick = {
                                    moreMenu = false
                                    onRemoveLock()
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfPillItem(
    label: String,
    active: Boolean,
    motion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: @Composable (Color) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val style = LocalStyle.current
    val animMs = if (motion) style.ms(180) else 0
    val bg by animateColorAsState(
        targetValue = if (active) colors.primaryContainer else Color.Transparent,
        animationSpec = tween(animMs),
        label = "PdfPillBg",
    )
    val contentColor by animateColorAsState(
        targetValue = if (active) colors.onPrimaryContainer else colors.onSurfaceVariant,
        animationSpec = tween(animMs),
        label = "PdfPillInk",
    )
    val press = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .fillMaxSize()
            .pressSpring(press)
            .clip(CircleShape)
            .background(bg)
            .clickable(
                interactionSource = press,
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            )
            .semantics {
                if (active) stateDescription = "Selected"
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        icon(contentColor)
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            color = contentColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SearchBar(state: PdfViewerState) {
    var replace by remember { mutableStateOf(false) }
    if(replace) ReplaceRunsDialog(state) { replace=false }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val searchBarColor = if (LocalAmoled.current) Color(0xFF0E1319) else MaterialTheme.colorScheme.surfaceContainerHigh
    Surface(color = searchBarColor) {
        Column {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = state::closeSearch) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Close search") }
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = { state.searchQuery = it },
                    modifier = Modifier.weight(1f).focusRequester(focus),
                    placeholder = { Text("Find in document") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { state.runSearch() }),
                    trailingIcon = {
                        if (state.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { state.searchQuery = "" }) { Icon(Icons.Outlined.Close, "Clear") }
                        }
                    },
                )
                TextButton(onClick=state::runSearch){Text("Find")}
            }
            Row(Modifier.fillMaxWidth().padding(horizontal=8.dp),verticalAlignment=Alignment.CenterVertically) {
                val total = state.searchMatches.size
                Text(
                    when {
                        total == 0 && state.searching -> "Searching…"
                        total == 0 -> ""
                        else -> "${state.searchIndex + 1} of $total" + if (state.searching) "+" else ""
                    },
                    Modifier.weight(1f).padding(horizontal = 8.dp),
                    style = MaterialTheme.typography.labelLarge,
                )
                IconButton(onClick = { state.stepMatch(-1) }, enabled = total > 0) { Icon(Icons.Outlined.KeyboardArrowUp, "Previous match") }
                IconButton(onClick = { state.stepMatch(1) }, enabled = total > 0) { Icon(Icons.Outlined.KeyboardArrowDown, "Next match") }
                TextButton(onClick = { replace=true }) { Text("Replace") }
            }
        }
    }
}

/** Actions for selected text: its word count, Copy, and highlight colours. */
@Suppress("DEPRECATION") // LocalClipboardManager: the replacement LocalClipboard needs ClipData plumbing for a plain string
@Composable
private fun SelectionBar(state: PdfViewerState, selection: PdfTextSelection) {
    val clipboard = LocalClipboardManager.current
    val words = remember(selection.text) { WordCounter.count(selection.text) }
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.secondaryContainer, shadowElevation = 4.dp) {
        // Scrolls sideways when the colours and actions do not fit a phone in portrait.
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (words == 1) "1 word" else "$words words", Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.labelLarge)
            TextButton(onClick = { clipboard.setText(AnnotatedString(selection.text.trim())); state.clearSelection() }) { Text("Copy") }
            PdfViewerState.HIGHLIGHT_COLORS.forEachIndexed { i, argb ->
                Box(
                    Modifier
                        .minimumInteractiveComponentSize()
                        .size(28.dp)
                        .background(Color(argb), CircleShape)
                        .clickable(onClickLabel = "Highlight in ${HIGHLIGHT_NAMES[i]}", role = Role.Button) { state.highlightSelection(argb) },
                )
            }
            IconButton(onClick = { state.highlightSelection(UNDERLINE_COLOR, AnnotType.UNDERLINE) }) {
                Icon(Icons.Outlined.FormatUnderlined, "Underline")
            }
            IconButton(onClick = { state.highlightSelection(STRIKE_COLOR, AnnotType.STRIKEOUT) }) {
                Icon(Icons.Outlined.FormatStrikethrough, "Strike out")
            }
            IconButton(onClick = state::clearSelection) { Icon(Icons.Outlined.Close, "Clear selection") }
        }
    }
}

private const val UNDERLINE_COLOR = 0xFF1E88E5.toInt()
private const val STRIKE_COLOR = 0xFFE53935.toInt()

/** While a drawing tool is on: its hint, the pens and Done. */
@Composable
private fun DrawBar(state: PdfViewerState, tool: DrawTool) {
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.secondaryContainer, shadowElevation = 4.dp) {
        PenBar(if (tool == DrawTool.INK && state.stylusOnly) "Draw with a stylus. Pressure adjusts stroke width." else tool.hint, state::finishDrawing,state)
    }
}

/** Asks for a new note's text. */
@Composable
private fun NoteDialog(onAdd: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add a note") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.focusRequester(focus),
                placeholder = { Text("Note") },
                minLines = 3,
            )
        },
        confirmButton = { TextButton(onClick = { onAdd(text) }, enabled = text.isNotBlank()) { Text("Add") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/**
 * Confirms a tapped web or e-mail link before handing it to another app, so a stray tap never
 * leaves the document and the address can be checked first. Libreon itself never goes online.
 */
@Suppress("DEPRECATION") // LocalClipboardManager, as in the selection bar
@Composable
private fun LinkDialog(uri: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val mail = uri.startsWith("mailto:", ignoreCase = true)
    val shown = if (mail) uri.substring(7).substringBefore('?') else uri
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (mail) "Write an e-mail?" else "Open link?") },
        text = { Text(shown, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                openExternalLink(context, uri)
            }) { Text(if (mail) "Write" else "Open") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = {
                    clipboard.setText(AnnotatedString(shown))
                    onDismiss()
                }) { Text("Copy") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

private val HIGHLIGHT_NAMES = listOf("yellow", "green", "blue", "pink")

@Composable
private fun Notice(text: String, action: String? = null, onAction: () -> Unit = {}) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f).padding(vertical = 8.dp), style = MaterialTheme.typography.bodyMedium)
            if (action != null) TextButton(onClick = onAction) { Text(action) }
        }
    }
}

@Composable
private fun EditExistingText(state: PdfViewerState, run: dev.offlineoffice.pdf.PdfTextRun) {
    var layout by remember(run){ mutableStateOf(false) }
    if(layout){LayoutEditor(state,run){layout=false}; return}
    var text by remember(run) { mutableStateOf(run.text) }
    var method by remember(run) { androidx.compose.runtime.mutableIntStateOf(0) }
    var bold by remember(run) { mutableStateOf(run.weight >= 600) }
    var italic by remember(run) { mutableStateOf(run.italic) }
    var scanFace by remember(run) { mutableStateOf<Int?>(null) }
    var scanHeight by remember(run) { mutableStateOf(100) }
    var scanWidth by remember(run) { mutableStateOf(100) }
    var align by remember(run) { mutableStateOf(suggestedAnchor(run,state.reviewWords.map{it.first})) }
    val fit=ScanFit(scanFace?.let{it+(if(bold) 1 else 0)+(if(italic) 2 else 0)},scanHeight,scanWidth,if(scanWidth==100) 0 else align)
    val styled = if (method == 0 && scanFace==null) run else run.copy(weight=if(bold) 700 else 400,italic=italic)
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = { if (!busy) state.textTarget = null },
        title = { Text(if (run.id < 0) "Edit scanned word" else if (method == 0) "Edit text" else "Use another font") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it; error = null },
                enabled = !busy,
                singleLine = true,
                isError = error != null || text.length > 2048,
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = if (styled.weight >= 600) androidx.compose.ui.text.font.FontWeight.Bold else null,
                    fontStyle = if (styled.italic) androidx.compose.ui.text.font.FontStyle.Italic else null,
                ),
                supportingText = {
                    Text(error ?: if (method == 1) "Use Helvetica in the original color. Longer text may be compressed."
                        else if (text.isEmpty()) "This removes the selected text."
                        else if (run.id < 0) "The replacement fits this word’s area. Review its size and color before saving."
                        else "Preserves the original placement. Keep the replacement close in length.")
                },
            )
            EditPreview(state,styled,text,method==1,busy,fit)
            if (run.id>=0 && !state.session.prefersSaveAsNew && state.session.marks.value.isEmpty()) TextButton(enabled=!busy,onClick={layout=true}) { Text("Edit table or reflow lines") }
            if (run.id >= 0) {
                Row {
                    TextButton(enabled=!busy,onClick={ method=1-method; error=null }) {
                        Text(if (method==0) "Use Helvetica" else "Original font")
                    }
                    if (method==1) {
                        androidx.compose.material3.FilterChip(selected=bold,onClick={ bold=!bold },label={ Text("B") },enabled=!busy)
                        androidx.compose.material3.FilterChip(selected=italic,onClick={ italic=!italic },label={ Text("I") },enabled=!busy)
                    }
                }
            }
            if(run.id<0 && text.isNotBlank()) {
                Text("Replacement font",style=MaterialTheme.typography.labelMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    for ((face,label) in listOf(null to "Auto",0 to "Helvetica",4 to "Times",8 to "Courier")) {
                        androidx.compose.material3.FilterChip(selected=scanFace==face,onClick={scanFace=face},label={Text(label)},enabled=!busy)
                    }
                }
                if(scanFace!=null) Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    androidx.compose.material3.FilterChip(selected=bold,onClick={ bold=!bold },label={ Text("Bold") },enabled=!busy)
                    androidx.compose.material3.FilterChip(selected=italic,onClick={ italic=!italic },label={ Text("Italic") },enabled=!busy)
                }
                Text("Height $scanHeight% · Width $scanWidth% of original ink",style=MaterialTheme.typography.labelSmall)
                androidx.compose.material3.Slider(scanHeight.toFloat(),{scanHeight=it.toInt()},valueRange=55f..100f,steps=8,enabled=!busy)
                androidx.compose.material3.Slider(scanWidth.toFloat(),{scanWidth=it.toInt()},valueRange=55f..100f,steps=8,enabled=!busy)
                if (scanWidth<100) {
                    Text("Anchor in original cell",style=MaterialTheme.typography.labelSmall)
                    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                        for ((anchor,label) in listOf(-1 to "Left",0 to "Center",1 to "Right")) {
                            androidx.compose.material3.FilterChip(selected=align==anchor,onClick={align=anchor},label={Text(label)},enabled=!busy)
                        }
                    }
                }
                Text("Review the preview before applying. Non-Latin glyphs may use a fallback font.",style=MaterialTheme.typography.bodySmall)
            }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && text.length <= 2048 && (text != run.text || method == 1 || fit!=ScanFit()) && (method == 0 || text.isNotBlank()),
                onClick = {
                    busy = true
                    scope.launch {
                        try {
                            val ok = if (run.id < 0) state.session.changeWord(run,text,state.textRevision,fit)
                                else if (method == 0) state.session.replaceText(run, text, state.textRevision)
                                else state.session.alternateText(styled, text, state.textRevision)
                            when {
                                ok -> state.textTarget = null
                                state.session.revision.value != state.textRevision ->
                                    error = "The page changed. Close this dialog and select the text again."
                                text.isBlank() -> error = "Could not delete this text. Select it again."
                                run.id < 0 -> error = "Could not safely replace this word. Check the scan quality and characters."
                                method == 0 -> {
                                    method = 1
                                    error = "The original font could not apply this edit. Try Helvetica with the original color and similar styling."
                                }
                                else -> error = "These characters are unavailable in both fonts. Try different text."
                            }
                        } catch (e: Exception) {
                            if (e is kotlinx.coroutines.CancellationException) throw e
                            error = "Could not edit this text."
                        } finally {
                            busy = false
                        }
                    }
                },
            ) { Text(when (method) { 1 -> "Apply"; else -> if (text.isEmpty()) "Delete" else "Apply" }) }
        },
        dismissButton = { TextButton(onClick = { state.textTarget = null }, enabled = !busy) { Text("Cancel") } },
    )
}

@Composable
private fun ScanButton(state: PdfViewerState) {
    val session = state.session
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf<Int?>(null) }
    TextButton(onClick = {
        state.commitEdit()
        state.clearSelection()
        val current = session.currentPage
        scope.launch {
            if (session.scanSource(current, true)) page = current
            else state.showMessage("Original layout kept. Tap a blue text outline. OCR is for image-only pages.")
        }
    }) { Text("OCR") }
    val selected = page ?: return
    ScanOcrDialog(state, selected) { page = null }
}

@Composable
private fun ScanOcrDialog(state: PdfViewerState, selected: Int, onDismiss: () -> Unit) {
    val session = state.session
    val scope = rememberCoroutineScope()
    var progress by remember { mutableStateOf<String?>(null) }
    var summary by remember { mutableStateOf<String?>(null) }
    var stop by remember { mutableStateOf(false) }
    var rebuild by remember(selected) { mutableStateOf<Boolean?>(null) }
    var canRebuild by remember(selected) { mutableStateOf(false) }
    LaunchedEffect(selected) { canRebuild = session.scanSource(selected, false) }
    fun close() { summary = null; onDismiss() }
    var chooseArea by remember(selected) { mutableStateOf(false) }
    fun start(area:dev.offlineoffice.pdf.PageRect?) {
        state.reviewWords = emptyList()
        state.reviewRevision = -1
        state.scanArea = area
        state.scannedPage = selected
        state.scanRequest++
        close()
    }
    if (chooseArea) {
        ScanAreaDialog(state, selected, {chooseArea=false}, ::start)
        return
    }
    fun convert(all: Boolean) {
        state.scannedPage = -1
        stop = false
        progress = "Preparing pages…"
        scope.launch {
            var lines = 0
            var changed = 0
            var skipped = 0
            val failed = mutableListOf<Int>()
            try {
                val indices = if (all) session.pageSizes.indices else selected..selected
                for (index in indices) {
                    if (stop) break
                    progress = "Recognizing page ${index+1} of ${session.pageSizes.size}…"
                    try {
                        val count = session.convertScan(index, all)
                        if (count > 0) { lines += count; changed++ } else if (count == -1) skipped++
                        else failed.add(index+1)
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                        failed.add(index+1)
                    }
                }
                summary = buildString {
                    append("Converted $lines lines on $changed pages.")
                    if (skipped > 0) append(" Skipped $skipped pages with existing text.")
                    if (failed.isNotEmpty()) append(" No usable text or conversion failed on pages " +
                        failed.take(12).joinToString() + if (failed.size > 12) " and others." else ".")
                    if (changed > 0) append(" Tap a blue outline to edit. Check spelling and layout, then use Save as to keep your original.")
                }
            } finally { progress = null }
        }
    }
    if (rebuild != null) {
        val all = rebuild == true
        AlertDialog(
            onDismissRequest = { rebuild = null },
            title = { Text(if(all) "Rebuild image-only pages?" else "Rebuild page ${selected+1}?") },
            text = { Text("This redraws entire lines and can move text or damage table borders. For bills and forms, use Find words to edit a small area instead. Save a copy after rebuilding.") },
            confirmButton = { TextButton({ rebuild = null; convert(all) }) { Text("Rebuild") } },
            dismissButton = { TextButton({ rebuild = null }) { Text("Go back") } }
        )
        return
    }
    AlertDialog(
        onDismissRequest = { if (progress == null) close() },
        title = { Text(if (summary != null) "OCR results" else "Recognize text on page ${selected+1}") },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(progress ?: summary ?: "Find text without changing the page. Tap an amber word to edit only that area. Blue text is already editable.")
            if (progress == null && summary == null) {
                androidx.compose.material3.Button(onClick = { start(null) },
                    modifier = Modifier.padding(top = 12.dp)) { Text("Find words") }
                TextButton({ chooseArea=true }) { Text("Choose an area") }
                if (canRebuild || session.pageSizes.size > 1) {
                    Text("Optional full conversion recreates entire lines. Fonts and spacing can change. Avoid this for tables and receipts.",
                        modifier = Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodySmall)
                    if (canRebuild) TextButton(onClick = { rebuild = false }) { Text("Rebuild this page") }
                    if (session.pageSizes.size > 1) TextButton(onClick = { rebuild = true }) { Text("Rebuild image-only pages") }
                }
            }
        } },
        confirmButton = {
            TextButton(enabled = !stop || progress == null, onClick = { if (progress != null) stop = true else close() }) {
                Text(when { progress != null -> "Stop after page"; summary != null -> "OK"; else -> "Cancel" })
            }
        }
    )
}

@Composable
private fun ReviewRecognized(state:PdfViewerState){
    var open by remember{mutableStateOf(false)}
    val revision by state.session.revision.collectAsState()
    val words=state.reviewWords
    if(words.isEmpty() || state.reviewRevision!=revision || words.first().first.page!=state.scannedPage)return
    TextButton({open=true}){Text("Review")}
    if(open)AlertDialog(
        onDismissRequest={open=false},
        title={Text("Review page ${state.scannedPage+1}")},
        text={
            Column {
                Text("Pink outlines mark uncertain words. Lower confidence first. Select a word to compare with the original and correct it.",style=MaterialTheme.typography.bodySmall)
                LazyColumn(Modifier.fillMaxWidth().weight(1f,fill=false)){
                    items(words.size){index->
                        val (run,score)=words[index]
                        Row(Modifier.fillMaxWidth().clickable {
                            if(state.session.revision.value==revision){
                                state.textRevision=revision
                                state.textTarget=run
                            }
                            open=false
                        }.padding(vertical=14.dp),verticalAlignment=Alignment.CenterVertically){
                            Text(run.text,Modifier.weight(1f))
                            Text(if(score in 0.001f..1f)"${(100*score).toInt()}%" else "Unknown",
                                color=if(score<0.8f)MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        },
        confirmButton={TextButton({open=false}){Text("Close")}}
    )
}
