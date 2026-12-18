// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import android.net.Uri
import android.content.Intent
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import dev.offlineoffice.app.data.RecentEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.ui.zIndex
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.offlineoffice.app.doc.DocumentKind
import dev.offlineoffice.app.doc.NewFile
import dev.offlineoffice.app.doc.NewFileType
import dev.offlineoffice.app.tabs.TabManager
import kotlinx.coroutines.launch

private data class Format(
    val label: String, val type: NewFileType, val kind: DocumentKind, val ink: Color, val tint: Color,
    val title: String, val asset: String,
) {
    fun starter() = NewFile("$title.${type.extension}", type.mimeType, "templates/$asset.${type.extension}")
}

private val formats = listOf(
    Format("Word", NewFileType.WORD_DOCX, DocumentKind.WORD, Color(0xff2D5394), Color(0xffe6efff), "Meeting notes", "meeting"),
    Format("Excel", NewFileType.SHEET_XLSX, DocumentKind.SPREADSHEET, Color(0xff116144), Color(0xffdff4e9), "Monthly budget", "budget"),
    Format("Slides", NewFileType.SLIDES_PPTX, DocumentKind.PRESENTATION, Color(0xff8F4219), Color(0xffffebdc), "Project update", "project"),
    Format("PDF", NewFileType.PDF_A4, DocumentKind.PDF, Color(0xff9F3046), Color(0xffffe6e9), "Daily planner", "planner"),
)

@Composable
fun HomeScreen(
    onTools: () -> Unit,
    tabs: TabManager, onOpen: () -> Unit, onCreate: (NewFile) -> Unit, onNew: () -> Unit,
    onDelete: (String, String, Long?) -> Unit, onConvert: () -> Unit, onSelectTab: (String) -> Unit, onMessage: (String) -> Unit,
) {
    val open by tabs.tabs.collectAsState()
    val recents by tabs.recents.collectAsState(emptyList())
    val closed by tabs.closedTabs.collectAsState(emptyList())
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var expanded by rememberSaveable{mutableStateOf(false)}
    var query by rememberSaveable { mutableStateOf("") }
    var shelf by rememberSaveable { mutableIntStateOf(0) }
    val terms = remember(query) { query.split(Regex("\\s+")).filter { it.isNotEmpty() } }
    fun matches(name: String) = terms.all { name.contains(it, ignoreCase = true) }
    val labels = remember { context.getSharedPreferences("fileLabels", android.content.Context.MODE_PRIVATE) }
    val tags = remember { mutableStateMapOf<String,String>().apply { labels.all.forEach { (k,v)-> if(v is String) put(k,v) } } }
    DisposableEffect(labels){
        val listener=android.content.SharedPreferences.OnSharedPreferenceChangeListener{prefs,key->
            if(key==null)tags.clear()
            else prefs.getString(key,null)?.let{tags[key]=it}?:tags.remove(key)
        }
        labels.registerOnSharedPreferenceChangeListener(listener)
        onDispose{labels.unregisterOnSharedPreferenceChangeListener(listener)}
    }
    // Keep the original database record, labels and rank until Undo expires.
    val hidden=remember{mutableStateListOf<RecentEntity>()}
    val dismissing=remember{mutableStateListOf<RecentEntity>()}
    LaunchedEffect(recents){dismissing.removeAll{it !in recents}}
    val undoHost=remember{SnackbarHostState()}
    var returned by remember{mutableStateOf<String?>(null)}
    DisposableEffect(tabs){
        onDispose{hidden.toList().forEach(tabs::forgetRecent)}
    }
    LaunchedEffect(hidden.firstOrNull()){
        val file=hidden.firstOrNull()?:return@LaunchedEffect
        val result=undoHost.showSnackbar("Removed ${file.displayName} from Recent","Undo",duration=SnackbarDuration.Long)
        if(result==SnackbarResult.ActionPerformed)returned=file.uri
        else {
            dismissing.add(file)
            tabs.forgetRecent(file)
        }
        hidden.remove(file)
    }
    LaunchedEffect(returned){if(returned!=null){kotlinx.coroutines.delay(700);returned=null}}
    var tagFile by remember { mutableStateOf<String?>(null) }
    var kindFilter by rememberSaveable { mutableStateOf("") }
    fun included(kind:DocumentKind)=kindFilter.isBlank() || kindFilter==kind.name
    tagFile?.let { key ->
        var label by remember(key){mutableStateOf(tags[key].orEmpty())}
        AlertDialog(onDismissRequest={tagFile=null},title={Text("Edit tags")},text={
            OutlinedTextField(label,{label=it.take(120)},label={Text("Tags, separated by commas")},supportingText={Text("Each tag creates a collection on Home. Leave empty to remove.")})
        },confirmButton={TextButton({
            val value=label.trim()
            if(value.isBlank()){ tags.remove(key);labels.edit().remove(key).apply() }
            else {tags[key]=value;labels.edit().putString(key,value).apply()}
            tagFile=null
        }){Text("Save")}},dismissButton={TextButton({tagFile=null}){Text("Cancel")}})
    }
    val ordering=remember{context.getSharedPreferences("shelfOrder",0)}
    var order by remember{mutableStateOf(ordering.getString("order","").orEmpty().lines().filter{it.isNotEmpty()})}
    DisposableEffect(ordering){
        val changed=android.content.SharedPreferences.OnSharedPreferenceChangeListener{prefs,key->
            if(key=="order" || key==null)order=prefs.getString("order","").orEmpty().lines().filter{it.isNotEmpty()}
        }
        ordering.registerOnSharedPreferenceChangeListener(changed)
        onDispose{ordering.unregisterOnSharedPreferenceChangeListener(changed)}
    }
    val ranked=remember(recents,order){
        val ranks=order.withIndex().associate{it.value to it.index}
        recents.sortedBy{ranks[it.uri]?:-1}
    }
    fun persistOrder(value:List<String>){
        order=value
        ordering.edit().putString("order",order.joinToString("\n")).apply()
    }
    val folders=remember(recents){recents.map{Uri.parse(it.uri)}.filter{folderKey(it)!=null}.distinctBy(::folderKey).take(10)}
    val collections=recents.flatMap{tags[it.uri].orEmpty().split(',')}.map{it.trim()}.filter{it.isNotEmpty()}.distinct().take(50)
    var selectedGroup by rememberSaveable{mutableStateOf("")}
    var folder by rememberSaveable{mutableStateOf<String?>(null)}
    LaunchedEffect(folders,collections,recents){
        if(recents.isNotEmpty()){
            if(selectedGroup !in collections)selectedGroup=""
            if(folders.none{folderKey(it)==folder})folder=null
        }
    }
    fun grouped(key:String)=(folder==null || folderKey(Uri.parse(key))==folder) &&
        (selectedGroup.isBlank() || tags[key].orEmpty().split(',').any{it.trim()==selectedGroup})
    val history = ranked.filter { it !in hidden && it !in dismissing && grouped(it.uri) && included(it.kind) && matches(it.displayName+" "+tags[it.uri].orEmpty()) && (shelf != 1 || it.pinned) }
    val display=remember(shelf,query,kindFilter,folder,selectedGroup){mutableStateListOf<RecentEntity>().also{it.addAll(history)}}
    val drag=remember(display,shelf){RecentDrag()}
    LaunchedEffect(history,shelf,query,kindFilter){
        if(display.any{old->history.none{it.uri==old.uri}}) kotlinx.coroutines.delay(260)
        display.clear();display.addAll(history)
    }
    var sharing by remember{mutableStateOf(false)}
    fun share(file:RecentEntity){
        if(sharing)return
        sharing=true
        scope.launch{
            try{
                val dest=withContext(Dispatchers.IO){File(context.cacheDir,"share/row-"+java.util.UUID.randomUUID()).apply{check(mkdirs())}}
                val copy=File(dest,DocumentKind.safeName(file.displayName))
                val tab=open.firstOrNull{it.uri==file.uri}
                try{
                    if(tab!=null && (tab.dirty || tabs.sessions.value[tab.id] is dev.offlineoffice.app.tabs.SessionState.Ready)) tabs.exportCopy(tab.id,copy)
                    else tabs.shareSaved(file.uri,copy)
                    val uri=androidx.core.content.FileProvider.getUriForFile(context,context.packageName+".files",copy)
                    val intent=Intent(Intent.ACTION_SEND).apply{
                        type=file.mimeType?:"application/octet-stream"
                        putExtra(Intent.EXTRA_STREAM,uri)
                        clipData=android.content.ClipData.newRawUri(copy.name,uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(intent,null))
                }catch(e:Exception){dest.deleteRecursively();throw e}
            }catch(e:Exception){onMessage("Could not share. Open the file and finish any pending changes.")}
            finally{sharing=false}
        }
    }
    val closedMatches = closed.filter { grouped(it.uri) && included(it.kind) && matches(it.displayName+" "+tags[it.uri].orEmpty()) }
    val active = open.filter { grouped(it.uri) && included(it.kind) && matches(it.displayName+" "+tags[it.uri].orEmpty()) }
    val hasHistory = display.isNotEmpty() || open.isNotEmpty() || recents.isNotEmpty() || closed.isNotEmpty()
    val colors = MaterialTheme.colorScheme
    val dark = LocalDarkTheme.current
    val oled=LocalAmoled.current
    val largeType=androidx.compose.ui.platform.LocalDensity.current.fontScale>1.3f
    val openInk=if(dark)Color(0xffC3F4E3) else Color(0xff114E40)
    fun reopen(name: String, action: suspend () -> TabManager.Reopened) {
        scope.launch {
            runCatching { action() }.onSuccess {
                when (it) {
                    TabManager.Reopened.ORIGINAL -> Unit
                    TabManager.Reopened.COPY -> onMessage("Opened a local copy. Choose where to save your changes.")
                    TabManager.Reopened.UNAVAILABLE -> onMessage("Use Open file to locate $name again.")
                }
            }.onFailure { onMessage("Couldn’t open $name. Check its location and permissions.") }
        }
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(Modifier.widthIn(max = 800.dp).fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
            item {
                Surface(onClick = onOpen, modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
                    shape = RoundedCornerShape(20.dp), color = Color(if(oled)0xff10382e else if(dark)0xff1C493F else 0xffC5F2E2), contentColor = openInk) {
                    Box {
                        Canvas(Modifier.matchParentSize()) {
                            for (r in 0..5) drawCircle(openInk.copy(alpha = .11f), size.height * (.53f + r * .19f),
                                Offset(size.width - size.height * .86f, size.height * 1.34f), style = Stroke(1.3.dp.toPx()))
                        }
                        Row(Modifier.padding(horizontal = 20.dp, vertical = 21.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.FolderOpen, null, Modifier.size(31.dp))
                            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                                Text("Open file", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                                Text("Browse your device", style = MaterialTheme.typography.bodyMedium, color = openInk)
                            }
                            Icon(Icons.AutoMirrored.Outlined.ArrowForward, null)
                        }
                    }
                }
            }
            item {
                ConvertShortcut(onConvert)
                Row(Modifier.fillMaxWidth().padding(horizontal=18.dp),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick=onTools,modifier=Modifier.weight(1f),shape=MaterialTheme.shapes.large) {
                        Text("Document tools")
                    }
                }
                Row(Modifier.padding(start = 20.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Heading("Create new")
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onNew) { Text("All formats") }
                }
                formats.chunked(if(largeType)2 else 4).forEach { chunk ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    chunk.forEach { f ->
                        Surface(onClick = { onCreate(NewFile.of(f.type)) }, modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(16.dp), color = if (dark) f.tint.copy(if(oled).15f else .12f) else f.tint) {
                            Column(Modifier.padding(vertical = 15.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(f.kind.icon, null, Modifier.size(30.dp), tint = if (dark) f.tint else f.ink)
                                Spacer(Modifier.height(8.dp))
                                Text(f.label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (dark) f.tint else f.ink)
                            }
                        }
                    }
                }
                }
            }
            if (hasHistory) {
                item {
                    Box(Modifier.fillMaxWidth().padding(horizontal=18.dp,vertical=10.dp),contentAlignment=Alignment.CenterStart){
                        if(!expanded) TextButton(onClick={expanded=true}){
                            Icon(Icons.Outlined.Search,null)
                            Spacer(Modifier.width(10.dp))
                            Text("Search files or tags")
                        }
                        androidx.compose.animation.AnimatedVisibility(expanded,enter=expandHorizontally(tween(245),expandFrom=Alignment.Start)+fadeIn(),exit=shrinkHorizontally(tween(185),shrinkTowards=Alignment.Start)+fadeOut()){
                            val focus=remember{FocusRequester()}
                            LaunchedEffect(expanded){if(expanded)focus.requestFocus()}
                            OutlinedTextField(query,{query=it},Modifier.fillMaxWidth().focusRequester(focus),
                                placeholder={Text("Search files or tags")},leadingIcon={Icon(Icons.Outlined.Search,null)},
                                trailingIcon={IconButton(onClick={if(query.isEmpty())expanded=false else query=""}){
                                    Icon(Icons.Outlined.Clear,if(query.isEmpty())"Close search" else "Clear search")
                                }},singleLine=true,shape=RoundedCornerShape(18.dp),
                                colors=OutlinedTextFieldDefaults.colors(unfocusedBorderColor=colors.outlineVariant))
                        }
                    }
                }
                item {
                    LazyRow(contentPadding=PaddingValues(horizontal=18.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                        items(listOf("")+(open.map{it.kind.name}+recents.map{it.kind.name}+closed.map{it.kind.name}).distinct()) { kind ->
                            FilterChip(selected=kindFilter==kind,onClick={kindFilter=kind},leadingIcon={SelectionCircle(kindFilter==kind)},label={Text(when(kind) {
                                ""->"All types"; "SPREADSHEET"->"Sheets"; "PRESENTATION"->"Slides"; "PDF","CSV"->kind
                                else->kind.lowercase().replaceFirstChar{it.uppercase()}
                            })})
                        }
                    }
                }
                if(folders.isNotEmpty() || collections.isNotEmpty())item{
                    LazyRow(contentPadding=PaddingValues(horizontal=18.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                        items(collections){group->FilterChip(selectedGroup==group,{selectedGroup=if(selectedGroup==group)"" else group},label={Text("#$group")})}
                        items(folders){uri->
                            val key=folderKey(uri)
                            FilterChip(folder==key,{folder=if(folder==key)null else key},label={Text(folderLabel(uri),maxLines=1)},leadingIcon={Icon(Icons.Outlined.FolderOpen,null,Modifier.size(18.dp))})
                        }
                    }
                }
                if (active.isNotEmpty()) {
                    item { Heading("Open tabs", Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) }
                    items(active, key = { "tab-" + it.id }) { tab ->
                        FileRow(tab.kind, tab.displayName, (if (tab.dirty) "Unsaved changes" else "Open")+tags[tab.uri]?.let{" · $it"}.orEmpty(), { onSelectTab(tab.id) },terms)
                    }
                }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(3) { index ->
                            FilterChip(shelf == index, { shelf = index }, { Text(listOf("Recent", "Starred", "Closed")[index]) },
                                shape = RoundedCornerShape(50),leadingIcon={SelectionCircle(shelf==index)})
                        }
                    }
                }
                if (shelf == 2) {
                    items(closedMatches, key = { "closed-" + it.id }) { tab ->
                        FileRow(tab.kind, tab.displayName, "Closed " + DateUtils.getRelativeTimeSpanString(tab.closedAt ?: 0).toString()+tags[tab.uri]?.let{" · $it"}.orEmpty(), {
                            reopen(tab.displayName) { tabs.reopen(tab) }
                        },terms)
                    }
                } else {
                    if(display.isNotEmpty())item{
                        Row(Modifier.fillMaxWidth().padding(horizontal=20.dp),verticalAlignment=Alignment.CenterVertically){
                            Text("Hold to move  ·  Swipe right to share or left to delete",Modifier.weight(1f),style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
                            if(order.isNotEmpty()) TextButton({persistOrder(emptyList())}){Text("Reset order")}
                        }
                    }
                    items(display, key = { "recent-" + it.uri }) { file ->
                        val index=history.indexOfFirst{it.uri==file.uri}
                        val visibility=remember{androidx.compose.animation.core.MutableTransitionState(returned!=file.uri)}
                        visibility.targetState=index>=0
                        androidx.compose.animation.AnimatedVisibility(visibility,modifier=Modifier.zIndex(if(index>=0 && drag.source==index)2f else 0f),enter=slideInHorizontally(tween(280)){-it}+expandVertically(tween(240))+fadeIn(tween(180)),exit=shrinkVertically(tween(240))+fadeOut(tween(150))){
                        RecentMotion(Modifier,index.coerceAtLeast(0),history.size,{share(file)},{onDelete(file.uri,file.displayName,file.size)},{to->
                            if(index>=0 && to in history.indices){
                                val all=ranked.map{it.uri}.toMutableList()
                                val target=all.indexOf(history[to].uri)
                                all.remove(file.uri);all.add(target,file.uri)
                                if(display.size==history.size && display.getOrNull(index)?.uri==file.uri)
                                    display.add(to,display.removeAt(index))
                                persistOrder(all)
                            }
                        },drag){

                        val size = file.size?.let { Formatter.formatShortFileSize(context, it) + " · " }.orEmpty()
                        val status = if (file.reopenable) "" else if (tabs.hasRecentCopy(file.uri)) " · Local copy" else " · Locate file"
                        FileRow(file.kind, file.displayName, (tags[file.uri]?.let{"$it · "}.orEmpty()) + size + DateUtils.getRelativeTimeSpanString(file.lastOpenedAt) + status + " · "+folderLabel(Uri.parse(file.uri)),
                            { reopen(file.displayName) { tabs.openRecent(Uri.parse(file.uri), file.mimeType) } },terms) {
                            var menu by remember(file.uri) { mutableStateOf(false) }
                            Row(verticalAlignment=Alignment.CenterVertically) {
                                IconButton(onClick = { tabs.pin(file.uri, !file.pinned) }) {
                                    if (file.pinned) {
                                        var star by rememberSaveable {mutableStateOf(false)}
                                        LaunchedEffect(Unit){kotlinx.coroutines.delay(670);star=true}
                                        if(star) Icon(Icons.Filled.Star, "Remove star", tint = colors.primary) else DrawCheck()
                                    }
                                    else Icon(Icons.Outlined.StarOutline, "Star file", tint = colors.outline)
                                }
                                Box {
                                    IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "Actions for ${file.displayName}") }
                                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                        DropdownMenuItem(text={Text("Share")},onClick={menu=false;share(file)})
                                        DropdownMenuItem(text={Text("Edit tags")},onClick={menu=false;tagFile=file.uri})
                                        DropdownMenuItem(text = { Text("Remove from recent files") }, onClick = {
                                            menu = false
                                            if(file !in hidden)hidden.add(file)
                                        })
                                        DropdownMenuItem(
                                            text = { Text("Delete file", color = colors.error) },
                                            leadingIcon = { Icon(Icons.Outlined.Delete, null) },
                                            onClick = {
                                                menu = false
                                                onDelete(file.uri, file.displayName, file.size)
                                            },
                                        )
                                    }
                                }
                                if(history.size>1){
                                    val ink=colors.onSurfaceVariant.copy(alpha=.68f)
                                    Canvas(Modifier.size(16.dp,28.dp)){
                                        for(x in 0..1)for(y in -1..1)
                                            drawCircle(ink,1.45.dp.toPx(),center+Offset((x*6-3).dp.toPx(),(y*6).dp.toPx()))
                                    }
                                }
                            }
                        }
                    }
                }
                }}
                if (if (shelf == 2) closedMatches.isEmpty() else history.isEmpty()) {
                    item {
                        Text(when {
                            terms.isNotEmpty() -> "No matching files in this list."
                            shelf == 1 -> "Tap the star next to a recent file to keep it here."
                            shelf == 2 -> "No recently closed files."
                            else -> "Your recent files will appear here."
                        }, Modifier.padding(20.dp), color = colors.onSurfaceVariant)
                    }
                }
            }
            if (query.isBlank()) {
                item {
                    Heading("Templates", Modifier.padding(start = 20.dp, top = 24.dp, bottom = 14.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(horizontal = 18.dp)) {
                        items(formats) { f ->
                            Column(Modifier.width(148.dp).clickable(role = Role.Button) { onCreate(f.starter()) }) {
                                TemplateArt(f)
                                Text(f.title, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleSmall)
                                Text(f.type.extension.uppercase(), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
                if (!hasHistory) item {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 28.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Lock, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
                        Text("Works offline  ·  No account required", Modifier.padding(start = 9.dp),
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                }
            }
        }
        SnackbarHost(undoHost,Modifier.align(Alignment.BottomCenter).imePadding().padding(12.dp))
    }
}

@Composable
private fun Heading(title: String, modifier: Modifier = Modifier) {
    Text(title, modifier, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, fontSize = 18.sp)
}

@Composable
private fun FileRow(kind: DocumentKind, name: String, detail: String, action: () -> Unit, terms:List<String>, trailing: (@Composable () -> Unit)? = null) {
    val format = formats.find { it.kind == kind }
    val reveal=remember(terms){androidx.compose.animation.core.Animatable(if(terms.isEmpty())1f else 0f)}
    LaunchedEffect(reveal){if(reveal.value<1f)reveal.animateTo(1f,tween(200))}
    val palette=MaterialTheme.colorScheme
    val mark=SpanStyle(color=palette.onPrimaryContainer,background=palette.primaryContainer,fontWeight=FontWeight.Bold)
    fun highlight(value:String)=highlightTerms(value,terms,mark)
    ListItem(
        modifier = (if(trailing==null)Modifier else Modifier
            .clip(RoundedCornerShape(16.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha=.64f), RoundedCornerShape(16.dp)))
            .graphicsLayer{alpha=.35f+.65f*reveal.value;translationY=(1f-reveal.value)*10.dp.toPx()}
            .documentOrigin(action),
        leadingContent = {
            val color = format?.ink ?: MaterialTheme.colorScheme.primary
            val dark=LocalDarkTheme.current
            val tint=if(dark) format?.tint ?: color else color
            Box(Modifier.size(38.dp).background(tint.copy(if(dark).18f else .12f), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                Icon(kind.icon, null, tint = tint)
            }
        },
        headlineContent = { Text(highlight(name), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium) },
        supportingContent = { Text(highlight(detail), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailingContent = trailing,
    )
}

@Composable
private fun TemplateArt(f: Format) {
    val night=LocalDarkTheme.current
    Canvas(Modifier.fillMaxWidth().height(112.dp)) {
        drawRoundRect(if(night)f.tint.copy(.17f) else f.tint, cornerRadius = CornerRadius(15.dp.toPx()))
        scale(size.width / 148f, size.height / 112f, Offset.Zero) {
            fun block(x: Float, y: Float, w: Float, h: Float, c: Color) =
                drawRect(c, Offset(x, y), Size(w, h))
            val ink = f.ink
            val paper = if(night)f.tint.copy(.88f) else Color.White
            if (f.kind == DocumentKind.PRESENTATION) {
                block(14f, 22f, 120f, 68f, ink)
                drawCircle(Color(0xffffb975), 22f, Offset(103f, 55f))
                drawCircle(Color(0xffffdfac), 13f, Offset(105f, 46f))
                block(25f, 45f, 46f, 6f, paper)
                block(25f, 55f, 32f, 6f, paper)
                block(25f, 70f, 19f, 2f, f.tint)
            } else {
                block(33f, 13f, 84f, 99f, paper)
                block(42f, 24f, 46f, 5f, ink)
                block(42f, 34f, 64f, 2f, f.tint)
                when (f.kind) {
                    DocumentKind.SPREADSHEET -> {
                        block(42f, 43f, 66f, 9f, ink)
                        for (i in 0..4) for (j in 0..2) block(42f + 23*j, 55f + i*10, 20f, 8f, f.tint)
                    }
                    DocumentKind.PDF -> for (i in 0..5) {
                        block(42f, 44f + i*11, 5f, 5f, ink)
                        block(52f, 47f + i*11, 52f, 2f, f.tint)
                    }
                    else -> for (i in 0..2) {
                        block(42f, 44f + i*23, 23f, 3f, ink)
                        block(42f, 51f + i*23, 64f, 2f, Color(0xffccd4e4))
                        block(42f, 57f + i*23, 50f, 2f, Color(0xffccd4e4))
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectionCircle(checked:Boolean){
    val t by androidx.compose.animation.core.animateFloatAsState(if(checked)1f else 0f,tween(195),label="Selection")
    val colors=MaterialTheme.colorScheme
    Canvas(Modifier.size(18.dp)){
        val radius=size.minDimension*.42f
        drawCircle(colors.outline,radius,style=Stroke(1.5.dp.toPx()))
        if(t>0f){
            drawCircle(colors.primary,radius*t)
            val line=Path().apply{
                moveTo(size.width*.27f,size.height*.51f)
                lineTo(size.width*.45f,size.height*.68f)
                lineTo(size.width*.73f,size.height*.34f)
            }
            drawPath(line,colors.onPrimary.copy(alpha=t*t),style=Stroke(1.8.dp.toPx()))
        }
    }
}

internal fun highlightTerms(value:String,terms:List<String>,mark:SpanStyle)=buildAnnotatedString{
        append(value)
        for(term in terms){
            var start=0
            while(start<value.length && term.isNotEmpty()){
                val pos=value.indexOf(term,start,ignoreCase=true)
                if(pos<0)break
                addStyle(mark,pos,pos+term.length)
                start=pos+term.length
            }
        }
    }
