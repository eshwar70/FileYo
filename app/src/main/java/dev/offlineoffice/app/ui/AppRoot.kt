// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.ClearAll
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Numbers
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.SaveAs
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.Checkbox
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import dev.offlineoffice.app.R
import dev.offlineoffice.app.data.Settings
import dev.offlineoffice.app.data.TabEntity
import dev.offlineoffice.app.doc.DocumentKind
import dev.offlineoffice.app.doc.NewFile
import dev.offlineoffice.app.doc.NewFileType
import dev.offlineoffice.app.session.DocumentTools
import dev.offlineoffice.app.session.PdfSession
import dev.offlineoffice.app.ui.viewers.pdf.PageImagesDialog
import dev.offlineoffice.app.session.SaveAdvice
import dev.offlineoffice.app.tabs.SaveResult
import dev.offlineoffice.app.tabs.SessionState
import dev.offlineoffice.app.tabs.TabManager
import dev.offlineoffice.app.ui.viewers.DocumentHost
import dev.offlineoffice.app.ui.viewers.pdf.SaveAsNewDialog
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppRoot(
    confirmedSave:Int,
    tabs: TabManager,
    settings: Settings,
    onOpen: () -> Unit,
    onNewFile: (NewFile) -> Unit,
    onSaveAs: (tabId: String, suggestedName: String) -> Unit,
    onShare: (tabId: String, displayName: String, asPdf: Boolean) -> Unit,
    onPrint: (tabId: String, displayName: String, office: Boolean) -> Unit,
    onExport: (tabId: String, displayName: String, type: NewFileType) -> Unit,
    onMessage: (String) -> Unit,
) {
    val tabList by tabs.tabs.collectAsState()
    val activeId by tabs.activeId.collectAsState()
    val sessions by tabs.sessions.collectAsState()
    val restored by tabs.restored.collectAsState()
    val lightTabs by settings.lightTabs.collectAsState()
    val tabBar by settings.tabBar.collectAsState()
    val darkPages by settings.darkPages.collectAsState()
    val hideUnused by settings.hideUnused.collectAsState()
    val wide = LocalConfiguration.current.screenWidthDp >= 600
    val scope = rememberCoroutineScope()

    var showHome by remember { mutableStateOf(false) }
    var showSwitcher by remember { mutableStateOf(false) }
    var exportTab by remember { mutableStateOf<TabEntity?>(null) }
    var showTools by remember { mutableStateOf(false) }
    if (showTools) ToolHub({showTools=false}, hideUnused)
    var showConvert by remember { mutableStateOf(false) }
    var success by remember{mutableStateOf(0)}
    LaunchedEffect(confirmedSave){if(confirmedSave>0)success++}
    var showNewFile by remember { mutableStateOf(false) }
    var newOrigin by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    ConvertFiles(
        tabs = tabs,
        show = showConvert,
        dismiss = { showConvert = false },
        message = onMessage,
        savedCopy = { success++ },
        onHome = { showConvert = false; showHome = true },
        onOpen = { showConvert = false; onOpen() },
        onTools = { showConvert = false; showTools = true },
        onNew = { showConvert = false; showNewFile = true },
    )
    var pageImagesFor by remember { mutableStateOf<PdfSession?>(null) }
    var showLicenses by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<dev.offlineoffice.app.doc.DeleteTarget?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf<TabEntity?>(null) }
    var confirmCloseAll by remember { mutableStateOf(false) }
    var confirmClearHome by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf<TabEntity?>(null) }
    var confirmClose by remember { mutableStateOf<TabEntity?>(null) }
    var conflictTab by remember { mutableStateOf<TabEntity?>(null) }
    var reviewTab by remember {mutableStateOf<TabEntity?>(null)}
    var saveAsNewTab by remember { mutableStateOf<TabEntity?>(null) }
    var wordCount by remember { mutableStateOf<WordCountRequest?>(null) }

    // A document opened (or switched to) while Home is showing comes to the front.
    LaunchedEffect(activeId) { showHome = false }
    LaunchedEffect(tabs) { tabs.activations.collect { showHome = false } }
    val active = tabList.firstOrNull { it.id == activeId }?.takeUnless { showHome }
    LaunchedEffect(tabList) { settings.retainLightTabs(tabList.map { it.id }.toSet()) }


    // Full-screen reading: the bars go, and back (or the button in the corner) brings them back.
    var fullScreen by remember { mutableStateOf(false) }
    if (active == null) fullScreen = false
    BackHandler(enabled = fullScreen) { fullScreen = false }
    FullScreenEffect(fullScreen)

    fun select(id: String) {
        showHome = false
        tabs.activate(id)
    }

    var saving by remember { mutableStateOf<Set<String>>(emptySet()) }
    var savedId by remember { mutableStateOf<String?>(null) }
    var saveError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(saveError) {
        if (saveError != null) {
            kotlinx.coroutines.delay(5500)
            saveError = null
        }
    }
    var checked by remember{mutableStateOf(false)}
    val markDuration = if(feedbackMotionEnabled()) LocalStyle.current.ms(520) * LocalAnimationScale.current else 0f
    LaunchedEffect(success){
        if(success>0){
            checked=true
            kotlinx.coroutines.delay(maxOf(1050L,markDuration.toLong()+530L))
            checked=false
        }
    }
    fun handleSave(tab: TabEntity, result: SaveResult) = when (result) {
        SaveResult.Saved -> {
            saveError = null
            savedId = tab.id
            success++
            val location=android.net.Uri.parse(tab.uri).authority.orEmpty()
            onMessage("Saved ${tab.displayName} · $location")
        }
        SaveResult.NeedsSaveAs -> onSaveAs(tab.id, tab.displayName)
        SaveResult.Conflict -> conflictTab = tab
        is SaveResult.Failed -> { saveError = "Save failed: ${result.message}" }
    }

    fun saveAdvice(tab: TabEntity) = ((sessions[tab.id] as? SessionState.Ready)?.session as? SaveAdvice)
        ?.takeIf { it.prefersSaveAsNew }

    fun save(tab: TabEntity) {
        if(tab.id in saving) return
        savedId = null
        if (saveAdvice(tab) != null) saveAsNewTab = tab else scope.launch {
            saving = saving + tab.id
            try { handleSave(tab, tabs.save(tab.id)) } finally { saving = saving - tab.id }
        }
    }

    fun tools(tab: TabEntity) = (sessions[tab.id] as? SessionState.Ready)?.session as? DocumentTools

    fun requestDelete(uri: String, name: String, size: Long?) {
        if (deleting || deleteTarget != null) return
        if (tabList.any { it.uri == uri && it.dirty }) {
            onMessage("Save or discard your changes before deleting this file.")
            return
        }
        scope.launch {
            deleteTarget = tabs.prepareDelete(uri, name, size)
            if (deleteTarget == null) onMessage("Cannot delete this file here. Check your changes or use the Files app.")
        }
    }

    fun requestClose(tab: TabEntity) {
        if (closing != null) return
        val session = (sessions[tab.id] as? SessionState.Ready)?.session
        when {
            session is PdfSession && session.marks.value.isNotEmpty() ->
                onMessage("Tap Done or delete the pending annotation before closing.")
            !tab.dirty && session?.dirty?.value != true -> tabs.close(tab.id, onlyIfClean = true)
            !settings.autoSave.value -> confirmClose = tab
            else -> {
                closing = tab
                scope.launch {
                    try {
                        when (val result = tabs.autoSaveOnClose(tab.id)) {
                            SaveResult.Saved -> {
                                success++
                                tabs.close(tab.id, onlyIfClean = true)
                                onMessage("Saved ${tab.displayName}")
                            }
                            SaveResult.Conflict -> conflictTab = tab
                            else -> {
                                if (result is SaveResult.Failed) handleSave(tab, result)
                                confirmClose = tab
                            }
                        }
                    } finally {
                        closing = null
                    }
                }
            }
        }
    }

    BackHandler(enabled = active != null && !fullScreen) {
        active?.let { tab ->
            val session = (sessions[tab.id] as? SessionState.Ready)?.session
            if (tab.dirty || session?.dirty?.value == true ||
                (session is PdfSession && session.marks.value.isNotEmpty())) requestClose(tab)
            else showHome = true
        }
    }

    val activity=LocalView.current.context as? dev.offlineoffice.app.MainActivity
    val shortcuts by androidx.compose.runtime.rememberUpdatedState<(Int, Boolean)->Boolean>({code, shift ->
        if (shift) {
            when (code) {
                android.view.KeyEvent.KEYCODE_TAB -> {
                    if (tabList.isNotEmpty()) {
                        val currentIndex = tabList.indexOfFirst { it.id == active?.id }
                        val prevIndex = if (currentIndex <= 0) tabList.lastIndex else currentIndex - 1
                        select(tabList[prevIndex].id)
                        true
                    } else false
                }
                else -> false
            }
        } else when(code){
            android.view.KeyEvent.KEYCODE_COMMA->{showSettings=true;true}
            android.view.KeyEvent.KEYCODE_O->{onOpen();true}
            android.view.KeyEvent.KEYCODE_N->{showNewFile=true;true}
            android.view.KeyEvent.KEYCODE_S->{active?.takeIf{it.dirty}?.let(::save);active!=null}
            android.view.KeyEvent.KEYCODE_W->{active?.let(::requestClose);active!=null}
            android.view.KeyEvent.KEYCODE_TAB->{
                if (tabList.isNotEmpty()) {
                    val currentIndex = tabList.indexOfFirst { it.id == active?.id }
                    val nextIndex = if (currentIndex < 0) 0 else (currentIndex + 1) % tabList.size
                    select(tabList[nextIndex].id)
                    true
                } else false
            }
            else->false
        }
    })
    DisposableEffect(activity){
        activity?.runShortcut={code, shift -> shortcuts(code, shift)}
        onDispose { activity?.runShortcut=null }
    }
    var searchExpanded by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val templateDrawer = androidx.compose.material3.rememberDrawerState(androidx.compose.material3.DrawerValue.Closed)
    LaunchedEffect(active?.id) {
        if (active != null) {
            searchExpanded = false
            templateDrawer.snapTo(androidx.compose.material3.DrawerValue.Closed)
        }
    }
    Box(Modifier.fillMaxSize().then(if(showNewFile) Modifier.clearAndSetSemantics {} else Modifier)) {
    TemplatesDrawer(templateDrawer, onCreate = onNewFile, onBlank = { showNewFile = true }) {
    Scaffold(
        topBar = {
            if (!fullScreen) Column {
                TopAppBar(
                    title = {
                        if (active == null) {
                            HomeTitle()
                        } else {
                            Column {
                                Text(active.displayName, maxLines=1, overflow=TextOverflow.Ellipsis,
                                    style=MaterialTheme.typography.titleMedium)
                                val state=when {
                                    active.id in saving -> "Saving…"
                                    conflictTab?.id==active.id -> "File changed"
                                    active.dirty -> "●  Unsaved changes"
                                    active.grant==dev.offlineoffice.app.data.GrantType.PRIVATE_COPY -> "Private copy"
                                    (tools(active) as? dev.offlineoffice.app.session.OfficeSession)?.readOnly==true -> "Read only"
                                    savedId==active.id && checked -> "✓  Saved"
                                    else -> null
                                }
                                if(state!=null) Text(state,style=MaterialTheme.typography.labelSmall,
                                    color=if(conflictTab?.id==active.id) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                    maxLines=1,overflow=TextOverflow.Ellipsis)
                            }
                        }
                    },
                    navigationIcon = {
                        if (active != null) {
                            IconButton(onClick = { showHome = true }) { Icon(Icons.Outlined.Home, "Home") }
                        } else {
                            TemplatesButton {
                                searchExpanded = false
                                scope.launch { templateDrawer.open() }
                            }
                        }
                    },
                    actions = {
                        if (active == null) {
                            IconButton(onClick = { searchExpanded = !searchExpanded }) {
                                if (searchExpanded) Icon(Icons.Outlined.Close, "Hide search")
                                else Icon(Icons.Outlined.Search, "Search files")
                            }
                        } else {
                            IconButton(onClick = { tools(active)?.findRequests?.tryEmit(Unit) }, enabled = tools(active) != null) {
                                Icon(Icons.Outlined.Search, "Find in document")
                            }
                            IconButton(onClick = { save(active) }, enabled = active.dirty && active.id !in saving) { Icon(Icons.Outlined.Save, "Save") }
                        }
                        if (wide && tabList.isNotEmpty()) {
                            IconButton(onClick = { settings.setTabBar(!tabBar) }) {
                                Icon(
                                    if (tabBar) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                    if (tabBar) "Hide tab bar" else "Show tab bar",
                                )
                            }
                        }
                        if (tabList.isNotEmpty()) TabCountChip(count = tabList.size, onClick = { showSwitcher = true })
                        OverflowMenu(
                            onTools = {showTools=true}, hideUnused = hideUnused,
                            hasActive = active != null,
                            onOpen = onOpen,
                            onNew = { showNewFile = true },
                            onSaveAs = { active?.let { if(saveAdvice(it)!=null) saveAsNewTab=it else onSaveAs(it.id, it.displayName) } },
                            onClose = { active?.let(::requestClose) },
                            onReview = { reviewTab=active },
                            onDelete = { active?.let { requestDelete(it.uri, it.displayName, it.sourceSize) } },
                            onWordCount = { active?.let { tab -> tools(tab)?.let { wordCount = WordCountRequest(tab.displayName, it) } } },
                            onShare = { asPdf -> active?.let { onShare(it.id, it.displayName, asPdf) } },
                            onPrint = active?.takeIf { it.kind.engine != DocumentKind.Engine.TEXT }?.let { tab ->
                                {
                                    val pdf = (sessions[tab.id] as? SessionState.Ready)?.session as? PdfSession
                                    if (pdf != null && pdf.marks.value.isNotEmpty()) onMessage("Tap Done to apply your annotations before printing.")
                                    else onPrint(tab.id, tab.displayName, tab.kind.engine == DocumentKind.Engine.OFFICE)
                                }
                            },
                            onExportCopy = active?.takeIf { it.kind.engine == DocumentKind.Engine.OFFICE }
                                ?.let { tab -> { exportTab = tab } },
                            onPageImages = active?.let { tab -> (sessions[tab.id] as? SessionState.Ready)?.session as? PdfSession }
                                ?.let { pdf -> { pageImagesFor = pdf } },
                            onFullScreen = { fullScreen = true },
                            onDiscard = active?.takeIf { it.dirty }?.let { tab -> { confirmDiscard = tab } },
                            lightPages = active?.takeIf { darkPages }?.let { it.id in lightTabs },
                            onLightPages = { light -> active?.let { settings.setLightPages(it.id, light) } },
                            onCloseAll = if (tabList.isNotEmpty()) ({ confirmCloseAll = true }) else null,
                            onClearHome = if (active == null) ({ confirmClearHome = true }) else null,
                            onSettings = { showSettings = true },
                            onLicenses = { showLicenses = true },
                        )
                    },
                )
                BoxWithConstraints {
                    if (maxWidth >= 600.dp && tabList.isNotEmpty() && tabBar) {
                        val index = tabList.indexOfFirst { it.id == active?.id }
                        PrimaryScrollableTabRow(selectedTabIndex = index.coerceAtLeast(0), edgePadding = 8.dp) {
                            tabList.forEach { tab ->
                                Tab(
                                    selected = tab.id == active?.id,
                                    onClick = { select(tab.id) },
                                    modifier = Modifier.semantics {
                                        if (tab.dirty) stateDescription = "unsaved changes"
                                    },
                                    text = { Text(tab.displayName + if (tab.dirty) " •" else "", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    icon = { Icon(tab.kind.icon, null, Modifier.size(18.dp)) },
                                )
                            }
                        }
                    }
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
            DocumentMotion(active, tabList.indexOfFirst { it.id == active?.id }) {
                if (active == null) {
                    HomeScreen(searchExpanded = searchExpanded, onSearchExpanded = { searchExpanded = it }, onTools = {showTools=true}, tabs = tabs, onDelete = ::requestDelete, onConvert = { showConvert = true }, onCreate = onNewFile, onOpen = onOpen, creating = showNewFile, onNew = { newOrigin = it; showNewFile = true }, onSelectTab = ::select, onMessage = onMessage)
                } else {
                    Column(Modifier.fillMaxSize()) {
                        if (active.id in restored) {
                            RestoredBanner(
                                onKeep = { tabs.dismissRestored(active.id) },
                                onDiscard = { tabs.discardChanges(active.id) },
                            )
                        }
                        when (val state = sessions[active.id]) {
                            is SessionState.Ready -> {
                                val darkPaper=darkPages && active.id !in lightTabs
                                val keepChrome=LocalDarkTheme.current && active.kind.engine!=DocumentKind.Engine.TEXT
                                AppTheme(dark = darkPaper || keepChrome) {
                                    Surface(color = MaterialTheme.colorScheme.background) {
                                        CompositionLocalProvider(LocalFullScreen provides fullScreen, LocalDarkTheme provides darkPaper) {
                                            var showRemoveLock by remember(active.id) { mutableStateOf(false) }
                                            DocumentHost(
                                                state.session,
                                                onSave = { if (active.dirty) save(active) },
                                                onReload = { tabs.reload(active.id) },
                                                onRemoveLock = if (state.session is PdfSession) { { showRemoveLock = true } } else null,
                                            )
                                            if (showRemoveLock && state.session is PdfSession) {
                                                ActivePdfUnlockDialog(
                                                    displayName = active.displayName,
                                                    session = state.session,
                                                    onDismiss = { showRemoveLock = false },
                                                    onMessage = onMessage,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            is SessionState.Failed -> Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    ErrorNotice("Could not open ${active.displayName}\n${state.message}")
                                    Row(Modifier.padding(top = 12.dp)) {
                                        TextButton(onClick = { tabs.reload(active.id) }) { Text("Retry") }
                                        TextButton(onClick = { requestClose(active) }) { Text("Close tab") }
                                    }
                                }
                            }
                            else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingShimmer() }
                        }
                    }
                }
            }
        }
    }
    }

    }
    saveError?.let { message ->
        Popup(alignment = Alignment.TopCenter, onDismissRequest = { saveError = null },
            properties = androidx.compose.ui.window.PopupProperties(focusable = false)) {
            ErrorNotice(message, Modifier.padding(horizontal = 20.dp, vertical = 56.dp))
        }
    }
    if(checked) androidx.compose.runtime.key(success) {
        androidx.compose.ui.window.Popup(alignment=androidx.compose.ui.Alignment.TopCenter,
            properties=androidx.compose.ui.window.PopupProperties(focusable=false)) {
            Surface(modifier=Modifier.padding(top=52.dp), shape=MaterialTheme.shapes.extraLarge,shadowElevation=8.dp,
                color=MaterialTheme.colorScheme.primaryContainer){
                Row(Modifier.padding(horizontal=20.dp,vertical=12.dp),verticalAlignment=Alignment.CenterVertically){
                    DrawCheck()
                    Text("Saved",Modifier.padding(start=10.dp),color=MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
        }
    }
    if (fullScreen) {
        // A popup is its own window, so it stays above an Office page's surface.
        Popup(alignment = Alignment.TopEnd, offset = IntOffset(0, 0)) {
            Surface(
                Modifier.padding(12.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.6f),
                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            ) {
                IconButton(onClick = { fullScreen = false }) { Icon(Icons.Outlined.FullscreenExit, "Exit full screen") }
            }
        }
    }
    pageImagesFor?.let { pdf ->
        PageImagesDialog(pdf, pdf.documentName, selection = null, onDismiss = { pageImagesFor = null })
    }
    exportTab?.let { tab ->
        val formats = when (tab.kind) {
            DocumentKind.WORD -> listOf(NewFileType.WORD_DOCX, NewFileType.WORD_ODT)
            DocumentKind.SPREADSHEET -> listOf(NewFileType.SHEET_XLSX, NewFileType.SHEET_ODS)
            DocumentKind.PRESENTATION -> listOf(NewFileType.SLIDES_PPTX, NewFileType.SLIDES_ODP)
            else -> emptyList()
        }
        AlertDialog(
            onDismissRequest = { exportTab = null },
            title = { Text("Export a copy") },
            text = {
                Column {
                    Text("Choose a file type. Changing formats can affect layout or features.")
                    (listOf(NewFileType.PDF_A4) + formats).forEach { format ->
                        TextButton(onClick = { exportTab = null; onExport(tab.id, tab.displayName, format) }) {
                            Text(if (format == NewFileType.PDF_A4) "PDF" else "${format.label} (.${format.extension})")
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { exportTab = null }) { Text("Cancel") } },
        )
    }
    if (showNewFile) {
        NewFileSheet(origin = newOrigin, onCreate = {
            newOrigin = androidx.compose.ui.geometry.Rect.Zero
            showNewFile = false
            onNewFile(it)
        }, onDismiss = {
            newOrigin = androidx.compose.ui.geometry.Rect.Zero
            showNewFile = false
        })
    }
    if (showSwitcher) {
        TabSwitcherSheet(
            tabs = tabList,
            activeId = active?.id,
            onSelect = { select(it); showSwitcher = false },
            onClose = ::requestClose,
            onMove = tabs::move,
            onDismiss = { showSwitcher = false },
            onOpen = { showSwitcher = false; onOpen() },
        )
    }
    deleteTarget?.let { target ->
        var remaining by remember(target){mutableStateOf(0)}
        fun commitDelete(){
            if(deleting || deleteTarget!=target)return
            deleting=true
            scope.launch {
                try {
                    val success=tabs.deleteFile(target)
                    onMessage(if(success)"File deleted" else "Could not delete. Check for changes or use the Files app.")
                } finally {
                    deleting=false
                    deleteTarget=null
                }
            }
        }
        val waiting=remaining>0
        if(waiting) LaunchedEffect(target){
            while(remaining>0){
                kotlinx.coroutines.delay(1000)
                if(deleteTarget!=target)return@LaunchedEffect
                remaining--
            }
            commitDelete()
        }
        AlertDialog(
            onDismissRequest={if(!deleting)deleteTarget=null},
            title={Text(if(waiting)"Deletion scheduled" else "Delete file?")},
            text={Text(when{
                waiting->"“${target.name}” will be permanently deleted in $remaining s. Undo to keep it."
                deleting->"Deleting “${target.name}”…"
                else->"Delete “${target.name}” from its storage location? This closes the file and removes its history. FileYo cannot restore it after deletion."
            })},
            confirmButton={
                if(waiting) TextButton(onClick={deleteTarget=null}){Text("Undo")}
                else TextButton(enabled=!deleting,onClick={
                    // Only our own Downloads entries get a deferred commit.
                    // TabManager rechecks current metadata and unsaved edits at commit.
                    if(target.document)commitDelete() else remaining=5
                }){Text(if(deleting)"Deleting…" else "Delete file",color=MaterialTheme.colorScheme.error)}
            },
            dismissButton={if(!waiting)TextButton(enabled=!deleting,onClick={deleteTarget=null}){Text("Cancel")}},
        )
    }
    closing?.let { tab ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Saving ${tab.displayName}…") },
            text = { androidx.compose.material3.LinearProgressIndicator() },
            confirmButton = {},
        )
    }
    confirmClose?.let { tab ->
        AlertDialog(
            onDismissRequest = { confirmClose = null },
            title = { Text("Save changes to ${tab.displayName}?") },
            text = { Text("Your changes will be lost if you don't save them.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClose = null
                    if (saveAdvice(tab) != null) {
                        saveAsNewTab = tab
                    } else {
                        scope.launch {
                            val result = tabs.save(tab.id)
                            if (result == SaveResult.Saved) {success++;tabs.close(tab.id, onlyIfClean = true)} else handleSave(tab, result)
                        }
                    }
                }) { Text("Save") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { confirmClose = null; tabs.close(tab.id) }) { Text("Discard") }
                    TextButton(onClick = { confirmClose = null }) { Text("Cancel") }
                }
            },
        )
    }
    conflictTab?.let { tab ->
        AlertDialog(
            onDismissRequest = { conflictTab = null },
            title = { Text("File changed elsewhere") },
            text = { Text("${tab.displayName} was modified by another app since you opened it.") },
            confirmButton = {
                TextButton(onClick = {
                    conflictTab = null
                    scope.launch { handleSave(tab, tabs.overwrite(tab.id)) }
                }) { Text("Overwrite") }
            },
            dismissButton = {
                TextButton(onClick = { conflictTab = null; onSaveAs(tab.id, tab.displayName) }) { Text("Save as copy") }
            },
        )
    }
    reviewTab?.let { tab ->
        ReviewDraft(tab,tabs,{reviewTab=null}){
            reviewTab=null
            if(saveAdvice(tab)!=null)saveAsNewTab=tab else onSaveAs(tab.id,tab.displayName)
        }
    }
    saveAsNewTab?.let { tab ->
        val suggested = saveAdvice(tab)?.suggestedSaveName(tab.displayName) ?: tab.displayName
        SaveAsNewDialog(
            allowOverwrite = ((sessions[tab.id] as? SessionState.Ready)?.session as? PdfSession)?.passwordProtected != true,
            displayName = tab.displayName,
            suggestedName = suggested,
            onSaveAsNew = { saveAsNewTab = null; onSaveAs(tab.id, suggested) },
            onOverwrite = { saveAsNewTab = null; scope.launch { handleSave(tab, tabs.save(tab.id)) } },
            onDismiss = { saveAsNewTab = null },
        )
    }
    wordCount?.let { WordCountDialog(it, onDismiss = { wordCount = null }) }
    if (showLicenses) LicensesDialog(onDismiss = { showLicenses = false })
    if (showSettings) SettingsScreen(settings, onLicenses = { showLicenses = true }, onDismiss = { showSettings = false })
    confirmDiscard?.let { tab ->
        ConfirmDialog(
            title = "Discard changes to ${tab.displayName}?",
            text = "Your edits since the last save will be lost and the document reopens as it was saved.",
            confirm = "Discard",
            onConfirm = { confirmDiscard = null; tabs.discardChanges(tab.id) },
            onDismiss = { confirmDiscard = null },
        )
    }
    if (confirmCloseAll) {
        val protect = settings.autoSave.value
        val unsaved = tabList.count { tab ->
            val session = (sessions[tab.id] as? SessionState.Ready)?.session
            tab.dirty || session?.dirty?.value == true || (session is PdfSession && session.marks.value.isNotEmpty())
        }
        ConfirmDialog(
            title = "Close all tabs?",
            text = if (protect && unsaved > 0) {
                "Only saved tabs will close. Close each edited tab individually to auto-save it."
            } else if (unsaved > 0) {
                "$unsaved ${if (unsaved == 1) "tab has" else "tabs have"} unsaved changes, which will be lost."
            } else {
                "All ${tabList.size} open documents will be closed. You can reopen them from Closed."
            },
            confirm = if (protect && unsaved > 0) "Close saved tabs" else "Close all",
            onConfirm = { confirmCloseAll = false; showHome = false; tabs.closeAll(onlyIfClean = protect) },
            onDismiss = { confirmCloseAll = false },
        )
    }
    if (confirmClearHome) {
        ConfirmDialog(
            title = "Clear Home?",
            text = "This closes every open tab and removes all recent and recently closed files from Home. " +
                "Unsaved changes are lost. Your files themselves are not deleted.",
            confirm = "Clear",
            onConfirm = { confirmClearHome = false; tabs.clearHome() },
            onDismiss = { confirmClearHome = false },
        )
    }
}

@Composable
private fun TabCountChip(count: Int, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.padding(horizontal = 4.dp).semantics { contentDescription = "Switch tabs, $count open" }) {
        Text("$count", style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun OverflowMenu(
    onTools: () -> Unit, hideUnused: Boolean,
    hasActive: Boolean,
    onOpen: () -> Unit,
    onNew: () -> Unit,
    onSaveAs: () -> Unit,
    onClose: () -> Unit,
    onReview: () -> Unit,
    onDelete: () -> Unit,
    onWordCount: () -> Unit,
    onShare: (asPdf: Boolean) -> Unit,
    /** Shown for Office documents. */
    onExportCopy: (() -> Unit)?,
    onPrint: (() -> Unit)?,
    /** Shown for PDFs. */
    onPageImages: (() -> Unit)?,
    onFullScreen: () -> Unit,
    /** Shown when the document has unsaved changes. */
    onDiscard: (() -> Unit)?,
    /** null hides the item (dark pages disabled); otherwise whether this tab uses light pages. */
    lightPages: Boolean?,
    onLightPages: (Boolean) -> Unit,
    onCloseAll: (() -> Unit)?,
    onClearHome: (() -> Unit)?,
    onSettings: () -> Unit,
    onLicenses: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) { Icon(Icons.Outlined.MoreVert, "More") }
        var showAll by remember(expanded) { mutableStateOf(false) }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(text = { Text("Document tools") }, onClick = { expanded = false; onTools() })
            if(hideUnused && !showAll) DropdownMenuItem(text={Text("Show all actions")},onClick={showAll=true})
            DropdownMenuItem(
                text = { Text("Open…") },
                leadingIcon = { Icon(Icons.Outlined.FolderOpen, null) },
                onClick = { expanded = false; onOpen() },
            )
            DropdownMenuItem(
                text = { Text("New file…") },
                leadingIcon = { Icon(Icons.AutoMirrored.Outlined.NoteAdd, null) },
                onClick = { expanded = false; onNew() },
            )
            if (hasActive) {
                DropdownMenuItem(text={Text("Review before saving")},onClick={expanded=false;onReview()})
                DropdownMenuItem(
                    text = { Text("Save as…") },
                    leadingIcon = { Icon(Icons.Outlined.SaveAs, null) },
                    onClick = { expanded = false; onSaveAs() },
                )
                DropdownMenuItem(
                    text = { Text("Share") },
                    leadingIcon = { Icon(Icons.Outlined.Share, null) },
                    onClick = { expanded = false; onShare(false) },
                )
                if(!hideUnused || showAll) onPrint?.let { printDocument ->
                    DropdownMenuItem(
                        text = { Text("Print…") },
                        leadingIcon = { Icon(Icons.Outlined.Print, null) },
                        onClick = { expanded = false; printDocument() },
                    )
                }
                if(!hideUnused || showAll) onPageImages?.let { images ->
                    DropdownMenuItem(
                        text = { Text("Save pages as images") },
                        leadingIcon = { Icon(Icons.Outlined.Image, null) },
                        onClick = { expanded = false; images() },
                    )
                }
                onExportCopy?.let { export ->
                    DropdownMenuItem(
                        text = { Text("Share as PDF") },
                        leadingIcon = { Icon(Icons.Outlined.PictureAsPdf, null) },
                        onClick = { expanded = false; onShare(true) },
                    )
                    DropdownMenuItem(
                        text = { Text("Export a copy…") },
                        leadingIcon = { Icon(Icons.Outlined.SaveAlt, null) },
                        onClick = { expanded = false; export() },
                    )
                }
                DropdownMenuItem(
                    text = { Text("Full screen") },
                    leadingIcon = { Icon(Icons.Outlined.Fullscreen, null) },
                    onClick = { expanded = false; onFullScreen() },
                )
                if(!hideUnused || showAll) DropdownMenuItem(
                    text = { Text("Word count") },
                    leadingIcon = { Icon(Icons.Outlined.Numbers, null) },
                    onClick = { expanded = false; onWordCount() },
                )
                if (lightPages != null) {
                    DropdownMenuItem(
                        text = { Text("Light pages") },
                        leadingIcon = { Icon(Icons.Outlined.LightMode, null) },
                        trailingIcon = { Checkbox(checked = lightPages, onCheckedChange = null) },
                        onClick = { expanded = false; onLightPages(!lightPages) },
                    )
                }
                onDiscard?.let { discard ->
                    DropdownMenuItem(
                        text = { Text("Discard changes") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Outlined.Undo, null) },
                        onClick = { expanded = false; discard() },
                    )
                }
                DropdownMenuItem(
                    text = { Text("Delete file", color = MaterialTheme.colorScheme.error) },
                    leadingIcon = { Icon(Icons.Outlined.Delete, null) },
                    onClick = { expanded = false; onDelete() },
                )
                DropdownMenuItem(
                    text = { Text("Close tab") },
                    leadingIcon = { Icon(Icons.Outlined.Close, null) },
                    onClick = { expanded = false; onClose() },
                )
            }
            onCloseAll?.let { closeAll ->
                DropdownMenuItem(
                    text = { Text("Close all tabs") },
                    leadingIcon = { Icon(Icons.Outlined.ClearAll, null) },
                    onClick = { expanded = false; closeAll() },
                )
            }
            onClearHome?.let { clear ->
                DropdownMenuItem(
                    text = { Text("Clear Home") },
                    leadingIcon = { Icon(Icons.Outlined.CleaningServices, null) },
                    onClick = { expanded = false; clear() },
                )
            }
            DropdownMenuItem(
                text = { Text("Settings") },
                leadingIcon = { Icon(Icons.Outlined.Settings, null) },
                onClick = { expanded = false; onSettings() },
            )
        }
    }
}

/** True while a document is shown full screen; viewers hide their own toolbars then. */
val LocalFullScreen = staticCompositionLocalOf { false }

/** Hides the status and navigation bars while [fullScreen]; a swipe from an edge shows them briefly. */
@Composable
private fun FullScreenEffect(fullScreen: Boolean) {
    val view = LocalView.current
    DisposableEffect(fullScreen) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        if (fullScreen) {
            controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller?.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose { if (fullScreen) controller?.show(WindowInsetsCompat.Type.systemBars()) }
    }
}

/** The app's name and caption, with its logo, for the top bar on Home. */
@Composable
private fun HomeTitle() {
    Text(androidx.compose.ui.res.stringResource(R.string.app_name), maxLines = 1, overflow = TextOverflow.Ellipsis,
        fontWeight = FontWeight.Bold, fontSize = 26.sp, letterSpacing = (-1).sp)
}

@Composable
private fun ConfirmDialog(title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm, color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun RestoredBanner(onKeep: () -> Unit, onDiscard: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Unsaved changes were restored.", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onDiscard) { Text("Discard") }
            TextButton(onClick = onKeep) { Text("Keep") }
        }
    }
}

@Composable
fun CenteredMessage(text: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}
