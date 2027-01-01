// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui.viewers

import android.view.SurfaceHolder
import android.view.SurfaceView
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Functions
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.isVisible
import dev.offlineoffice.app.OfficeApp
import dev.offlineoffice.app.doc.DocumentKind
import dev.offlineoffice.app.session.OfficeSession
import dev.offlineoffice.app.ui.LocalDarkTheme
import dev.offlineoffice.app.ui.LocalFullScreen
import dev.offlineoffice.app.ui.openExternalLink
import dev.offlineoffice.office.OfficeAction
import dev.offlineoffice.office.OfficeClient
import dev.offlineoffice.office.SheetFunction
import kotlinx.coroutines.delay

/** The engine's page for an Office document, drawn by the engine process into a surface of ours. */
@Composable
fun OfficeView(session: OfficeSession, onSave: () -> Unit, onReload: () -> Unit) {
    val document = session.document
    val state by document.state.collectAsState()
    val editing by document.editing.collectAsState()
    val wordCount by document.wordCount.collectAsState()
    val page by document.page.collectAsState()
    val currentOnSave by rememberUpdatedState(onSave)
    LaunchedEffect(document) { document.saveRequests.collect { currentOnSave() } }
    val context = LocalContext.current
    LaunchedEffect(document) { document.linkRequests.collect { openExternalLink(context, it) } }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let(document::insertPicture)
    }
    fun pickImage() {
        try {
            imagePicker.launch("image/*")
        } catch (_: android.content.ActivityNotFoundException) {
            Toast.makeText(context, "No picture picker available.", Toast.LENGTH_SHORT).show()
        }
    }
    LaunchedEffect(document) { document.pickPicture.collect { pickImage() } }
    LaunchedEffect(document) {
        document.actionErrors.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }
    val dark = LocalDarkTheme.current
    LaunchedEffect(document, dark) { document.setDarkTheme(dark) }
    var findOpen by rememberSaveable(session) { mutableStateOf(false) }
    // Tapping the page does nothing for the keyboard until the page's pencil button is tapped;
    // say so when someone taps a document still in reading mode (issue #14).
    var editHint by remember(document) { mutableStateOf(false) }
    LaunchedEffect(document) { document.viewTaps.collect { editHint = true } }
    LaunchedEffect(editHint) {
        if (editHint) {
            delay(EDIT_HINT_MS)
            editHint = false
        }
    }
    LaunchedEffect(session) { session.findRequests.collect { findOpen = true } }
    // The menu for selected text opens with a long-press on it, which isn't obvious; say so the
    // first few times a tap selects text.
    val appSettings = remember(context) { (context.applicationContext as OfficeApp).settings }
    var selectionHint by remember(document) { mutableStateOf(false) }
    LaunchedEffect(document) {
        document.tapSelections.collect {
            if (!selectionHint && appSettings.selectionTipCount.value < SELECTION_TIP_TIMES) {
                appSettings.countSelectionTip()
                selectionHint = true
            }
        }
    }
    LaunchedEffect(selectionHint) {
        if (selectionHint) {
            delay(SELECTION_HINT_MS)
            selectionHint = false
        }
    }

    Column(Modifier.fillMaxSize()) {
        if (session.readOnly) {
            Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
                Text(
                    "Opened read-only: this format can be viewed but not saved.",
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        val settings = appSettings
        val tipSeen by settings.officeTipSeen.collectAsState()
        if (!tipSeen && !editing && !session.readOnly && !findOpen && state == OfficeClient.State.Ready) {
            Surface(color = MaterialTheme.colorScheme.tertiaryContainer) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Tap the pencil to edit. Press and hold a tool to see its name.",
                        Modifier.weight(1f).padding(vertical = 8.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    TextButton(onClick = settings::dismissOfficeTip) { Text("Got it") }
                }
            }
        }
        if (tipSeen && editHint && !editing && !findOpen && state == OfficeClient.State.Ready) {
            Surface(color = MaterialTheme.colorScheme.primaryContainer) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Edit, contentDescription = null, Modifier.size(20.dp))
                    Text(
                        "Tap the pencil at the bottom right to start editing.",
                        Modifier.weight(1f).padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    TextButton(onClick = { editHint = false }) { Text("OK") }
                }
            }
        }
        if (selectionHint && editing && !findOpen && state == OfficeClient.State.Ready) {
            Surface(color = MaterialTheme.colorScheme.primaryContainer) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Press and hold selected text to copy, cut or paste.",
                        Modifier.weight(1f).padding(vertical = 8.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    TextButton(onClick = { selectionHint = false }) { Text("OK") }
                }
            }
        }
        if (findOpen && state == OfficeClient.State.Ready) {
            OfficeFindBar(
                document,
                canReplace = editing && !session.readOnly && session.kind == DocumentKind.WORD,
                onClose = { findOpen = false; document.clearFind() },
            )
        } else if (editing && !session.readOnly && state == OfficeClient.State.Ready && !LocalFullScreen.current) {
            val hidden by settings.hideUnused.collectAsState()
            OfficeTools(session.kind, document, hidden, ::pickImage)
        }
        if (session.kind == DocumentKind.PRESENTATION && !findOpen && state == OfficeClient.State.Ready && !LocalFullScreen.current) {
            RehearsalClock(session)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            AndroidView(
                factory = { context ->
                    SurfaceView(context).apply {
                        // Above our window, so touches (and with them focus and the keyboard) reach the page.
                        setZOrderOnTop(true)
                        holder.addCallback(object : SurfaceHolder.Callback {
                            override fun surfaceCreated(holder: SurfaceHolder) = document.attach(this@apply)
                            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) =
                                document.resize(this@apply, width, height)
                            override fun surfaceDestroyed(holder: SurfaceHolder) = document.detach(this@apply)
                        })
                    }
                },
                // The surface is drawn above everything of ours, so it stays transparent while the
                // page loads (letting the progress indicator show) and goes away if the engine fails.
                update = { view ->
                    view.alpha = if (state == OfficeClient.State.Ready) 1f else 0f
                    view.isVisible = state !is OfficeClient.State.Failed
                },
                modifier = Modifier.fillMaxSize(),
            )
            when (val s = state) {
                OfficeClient.State.Loading -> Column(
                    Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    dev.offlineoffice.app.ui.LoadingShimmer()
                    Text("Preparing the offline editor…", Modifier.padding(top = 14.dp))
                    dev.offlineoffice.app.ui.EngineProgress(context)
                }
                is OfficeClient.State.Failed -> Column(
                    Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(s.message, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                    Button(onClick = onReload, modifier = Modifier.padding(top = 16.dp)) { Text("Reload") }
                }
                OfficeClient.State.Ready -> Unit
            }
        }
        // Writer reports a live count (and the selection's) as the user types and selects; the
        // page is the one filling most of the screen. (Zoom buttons are in the page's own toolbar.)
        if (session.kind == DocumentKind.WORD && state == OfficeClient.State.Ready && !LocalFullScreen.current) {
            var outline by remember(session){mutableStateOf(false)}
            if(outline) WordOutline(session){outline=false}
            val reading=wordCount?.let(dev.offlineoffice.app.session.WriterWordCount::parse)?.let{"${(it.words+199)/200} min read"}
            val pageLine = page?.let { (current, count) -> "Page $current of $count" }
            listOfNotNull(pageLine,reading,wordCount,"Outline ▴").joinToString("  ·  ").let { line ->
                Surface(
                    onClick = { outline = true },
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        line,
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 10.dp),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Only shown while editing. The engine owns the formatting toolbar at the bottom. */
@Composable
private fun OfficeTools(kind: DocumentKind, document: OfficeClient, hideUnused: Boolean, pickImage: () -> Unit) {
    val type = when (kind) {
        DocumentKind.WORD -> "text"
        DocumentKind.SPREADSHEET -> "spreadsheet"
        DocumentKind.PRESENTATION -> "presentation"
        else -> return
    }
    val menus = remember(type) { OfficeAction.entries.filter { it.type == type }.groupBy { it.group } }
    val busy by document.pictureBusy.collectAsState()
    var more by rememberSaveable(type, hideUnused) { mutableStateOf(false) }
    val primary = when (kind) {
        DocumentKind.WORD -> listOf("Style", "Insert", "Review")
        DocumentKind.SPREADSHEET -> listOf("Number", "Data")
        else -> listOf("Slide", "Layout")
    }
    var number by remember { mutableStateOf(false) }
    if(number) NumberCell(document){number=false}
    var palette by remember { mutableStateOf(false) }
    var stats by remember { mutableStateOf(false) }
    if(palette) OfficePalette(menus.values.flatten(),document){palette=false}
    if(stats) QuickStats(document){stats=false}
    var quickChart by remember { mutableStateOf(false) }
    if(quickChart)QuickChart(document){quickChart=false}
    var quickFormula by rememberSaveable { mutableStateOf(false) }
    var formula by rememberSaveable { mutableStateOf(false) }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick={palette=true}){Icon(Icons.Outlined.Search,"Find a tool")}
            if (kind == DocumentKind.SPREADSHEET) {
                TextButton(
                    onClick = { quickFormula = !quickFormula },
                    modifier = Modifier.semantics { contentDescription = if (quickFormula) "Close formulas" else "Formulas" },
                ) { Text(if (quickFormula) "Close fx" else "fx") }
                TextButton(
                    onClick = { number = true },
                    modifier = Modifier.semantics { contentDescription = "Number format" },
                ) { Text("123") }
                TextButton(
                    onClick = { stats = true },
                    modifier = Modifier.semantics { contentDescription = "Statistics" },
                ) { Text("Σ Stats") }
                TextButton(onClick={quickChart=true},enabled=!busy){Text("Quick chart")}
                IconButton(onClick = { formula = true }) {
                    Icon(Icons.Outlined.Functions, "Insert formula", tint = MaterialTheme.colorScheme.primary)
                }
            }
            IconButton(onClick = pickImage, enabled = !busy) {
                if (busy) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Outlined.AddPhotoAlternate, "Insert picture", tint = MaterialTheme.colorScheme.primary)
                }
            }
            val visible = if (hideUnused && !more) menus.filterKeys { it in primary } else menus
            if (hideUnused) {
                TextButton(onClick = { more = !more }) { Text(if (more) "Less" else "More") }
            }
            visible.forEach { (group, actions) ->
                ToolMenu(group) { close ->
                    actions.forEach { action ->
                        DropdownMenuItem(
                            text = { Text(action.label) },
                            trailingIcon = { action.hotkey?.let { key -> Text("Ctrl+Shift+$key") } },
                            onClick = { close(); document.applyAction(action) },
                        )
                    }
                }
            }
        }
    }
    if(quickFormula && kind==DocumentKind.SPREADSHEET){
        FormulaStrip{function,range->
            document.insertFormula(function, range)
            quickFormula=false
        }
    }
    if (formula) {
        FormulaDialog(onClose = { formula = false }) { function, range ->
            formula = false
            document.insertFormula(function, range)
        }
    }
}

@Composable
private fun ToolMenu(label: String, items: @Composable (close: () -> Unit) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(
            onClick = { expanded = true },
            contentPadding = PaddingValues(start = 8.dp, end = 4.dp),
        ) {
            Text(label, maxLines = 1)
            Icon(Icons.Outlined.ArrowDropDown, contentDescription = null, Modifier.size(18.dp))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            items { expanded = false }
        }
    }
}

@Composable
private fun FormulaDialog(onClose: () -> Unit, onInsert: (SheetFunction, String) -> Unit) {
    var function by rememberSaveable { mutableStateOf(SheetFunction.SUM) }
    var range by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    val result = function.formula(range)
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Insert formula") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("This replaces the active cell. Choose a range that excludes that cell.")
                OutlinedTextField(query,{query=it.take(32)},singleLine=true,label={Text("Find a function")},placeholder={Text("Name or purpose")})
                if(query.isNotBlank()){
                    val choices=SheetFunction.entries.filter{("${it.name} ${it.description}").contains(query.trim(),true)}
                    if(choices.isEmpty()) Text("No matches")
                    choices.take(5).forEach{item->
                        TextButton(onClick={function=item;query=""}){Text("${item.name} · ${item.description}")}
                    }
                }
                ToolMenu("${function.name} · ${function.description}") { close ->
                    SheetFunction.entries.forEach { item ->
                        DropdownMenuItem(
                            text = { Text("${item.name} · ${item.description}") },
                            onClick = { function = item; close() },
                        )
                    }
                }
                OutlinedTextField(
                    value = range,
                    onValueChange = { if (it.length <= 32) range = it },
                    label = { Text("Cell or range") },
                    placeholder = { Text("B2:B12") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    isError = result == null && range.isNotEmpty(),
                    supportingText = { Text(result ?: "Use a reference like B2 or B2:B12") },
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            Button(enabled = result != null, onClick = { onInsert(function, range) }) { Text("Insert") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}

/** The previous and next buttons share space with the count only after a search. */
@Composable
private fun OfficeFindBar(document: OfficeClient, canReplace: Boolean, onClose: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var searched by remember { mutableStateOf<String?>(null) }
    var count by remember { mutableStateOf<Int?>(null) }
    var replacing by rememberSaveable { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(document) { document.found.collect { if (searched != null) count = it } }

    fun find(backward: Boolean = false) {
        if (query.isEmpty()) return
        if (query != searched) {
            searched = query
            count = null
            document.find(query, all = true)
        }
        document.find(query, backward = backward)
    }

    fun changeQuery(text: String) {
        if (searched != null) document.clearFind()
        searched = null
        count = null
        query = text.take(4096)
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f)),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Close find") }
                OutlinedTextField(
                    value = query,
                    onValueChange = ::changeQuery,
                    modifier = Modifier.weight(1f).focusRequester(focus),
                    placeholder = { Text("Find in document", maxLines = 1) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { find() }),
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { changeQuery("") }) { Icon(Icons.Outlined.Close, "Clear") }
                        }
                    },
                )
                IconButton(onClick = { find() }, enabled = query.isNotEmpty()) { Icon(Icons.Outlined.Search, "Find") }
            }
            if (searched != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(12.dp))
                    Text(
                        when (val c = count) {
                            null -> ""
                            0 -> "No matches"
                            1 -> "1 match"
                            else -> "$c matches"
                        },
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    if (canReplace && (count ?: 0) > 0) {
                        TextButton(onClick = { replacing = true }) { Text("Replace all") }
                    }
                    IconButton(onClick = { find(true) }, enabled = count != 0) {
                        Icon(Icons.Outlined.KeyboardArrowUp, "Previous match")
                    }
                    IconButton(onClick = { find() }, enabled = count != 0) {
                        Icon(Icons.Outlined.KeyboardArrowDown, "Next match")
                    }
                }
            }
        }
    }
    if (replacing && canReplace && searched != null) {
        var replacement by rememberSaveable { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { replacing = false },
            title = { Text("Replace all matches?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Replace every occurrence of “$query” in this document.")
                    OutlinedTextField(
                        value = replacement,
                        onValueChange = { replacement = it.take(4096) },
                        label = { Text("Replace with") },
                        singleLine = true,
                        supportingText = { Text("Leave empty to remove matches.") },
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    document.replaceAll(query, replacement)
                    replacing = false
                    onClose()
                }) { Text(if (replacement.isEmpty()) "Remove all" else "Replace all") }
            },
            dismissButton = { TextButton(onClick = { replacing = false }) { Text("Cancel") } },
        )
    }
}

private const val EDIT_HINT_MS = 6_000L
private const val SELECTION_HINT_MS = 8_000L
private const val SELECTION_TIP_TIMES = 2

/** A monotonic rehearsal clock survives recomposition and screen rotation. */
@Composable
private fun RehearsalClock(session: OfficeSession) {
    val tabId=session.tabId
    var show by remember(tabId){mutableStateOf(false)}
    if(show) SlideShow(session){show=false}
    var notes by remember(tabId){mutableStateOf(false)}
    var current by rememberSaveable(tabId){mutableStateOf(0)}
    if(notes){
        var cues by remember(tabId){mutableStateOf<List<dev.offlineoffice.app.doc.Cue>?>(null)}
        LaunchedEffect(tabId){ cues=runCatching{session.readCues()}.getOrDefault(emptyList()) }
        AlertDialog(onDismissRequest={notes=false},title={Text("Rehearsal notes")},text={
            val data=cues
            when{
                data==null->Text("Opening notes…")
                data.isEmpty()->Text("Use a saved PPTX with up to 500 slides and 16 MiB of slide XML.")
                else->{
                    val i=current.coerceIn(data.indices)
                    Column(Modifier.verticalScroll(rememberScrollState())){
                        Text("Saved slide ${i+1} of ${data.size} · manual navigation")
                        Text("Notes are visible on mirrored screens. Use a separate display for slide-only output.")
                        SlideDisplay(session,i,data.size){notes=false}
                        Row{
                            TextButton(onClick={current=i-1},enabled=i>0){Text("Previous")}
                            TextButton(onClick={current=i+1},enabled=i<data.lastIndex){Text("Next")}
                        }
                        Text(data[i].slide.take(240))
                        Text(data[i].notes.ifBlank{"No notes"})
                        data.getOrNull(i+1)?.let{ Text("Next slide · "+it.slide.take(300)) }
                    }
                }
            }
        },confirmButton={TextButton(onClick={notes=false}){Text("Close")}})
    }
    var accumulated by rememberSaveable(tabId) { mutableStateOf(0L) }
    var started by rememberSaveable(tabId) { mutableStateOf(0L) }
    var now by remember(tabId) { mutableStateOf(android.os.SystemClock.elapsedRealtime()) }
    LaunchedEffect(started) {
        while (started != 0L) {
            now = android.os.SystemClock.elapsedRealtime()
            delay(1000L)
        }
    }
    val elapsed = (accumulated + if (started == 0L) 0L else (now - started).coerceAtLeast(0L)) / 1000L
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick={show=true}){Text("Play")}
            TextButton(onClick={notes=true}){Text("Notes")}
            Text("%02d:%02d".format(elapsed / 60, elapsed % 60), Modifier.padding(horizontal=6.dp))
            TextButton(onClick = {
                now = android.os.SystemClock.elapsedRealtime()
                if (started == 0L) started = now
                else {
                    accumulated += (now - started).coerceAtLeast(0L)
                    started = 0L
                }
            }) { Text(if (started != 0L) "Pause" else if (accumulated > 0) "Resume" else "Start") }
            if (started != 0L || accumulated > 0) {
                TextButton(onClick = { accumulated = 0L; started = 0L }) { Text("Reset") }
            }
        }
    }
}


@Composable
private fun FormulaStrip(insert:(SheetFunction,String)->Unit){
    var value by rememberSaveable { mutableStateOf("=") }
    val raw=value.trim().removePrefix("=").uppercase()
    val name=raw.substringBefore('(')
    val options=SheetFunction.entries.filter{it.name.startsWith(name)}
    val fn=options.singleOrNull{it.name==name}
    val range=raw.substringAfter('(',"").removeSuffix(")")
    val ready=fn?.formula(range)
    Column(Modifier.fillMaxWidth().imePadding().padding(horizontal=8.dp)){
        Row(verticalAlignment=Alignment.CenterVertically){
            OutlinedTextField(value,{if(it.length<=48)value=it},modifier=Modifier.weight(1f),
                label={Text("Replace active cell")},singleLine=true,
                placeholder={Text("=SUM(B2:B8)")},
                keyboardOptions=KeyboardOptions(capitalization=KeyboardCapitalization.Characters))
            TextButton(enabled=ready!=null,onClick={if(fn!=null && ready!=null)insert(fn,range)}){Text("Apply")}
        }
        if('(' !in raw && options.isNotEmpty()){
            Row(Modifier.horizontalScroll(rememberScrollState())){
                for(candidate in options) TextButton({value="="+candidate.name+"("}){Text(candidate.name)}
            }
        }else{
            Text(ready ?: fn?.let{it.description+" · use B2 or B2:B8"} ?: "Choose a supported function, e.g. SUM",
                style=MaterialTheme.typography.bodySmall,modifier=Modifier.padding(vertical=6.dp))
        }
    }
}
