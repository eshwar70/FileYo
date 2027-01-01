// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import android.net.Uri
import android.content.Intent
import androidx.compose.animation.*
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.ui.zIndex
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.combinedClickable

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.offlineoffice.app.doc.DocumentKind
import dev.offlineoffice.app.doc.NewFile
import dev.offlineoffice.app.doc.NewFileType
import dev.offlineoffice.app.tabs.TabManager
import kotlinx.coroutines.launch

internal data class Format(
    val label: String, val type: NewFileType, val kind: DocumentKind, val ink: Color, val tint: Color,
    val title: String, val asset: String,
) {
    fun starter() = NewFile("$title.${type.extension}", type.mimeType, "templates/$asset.${type.extension}")
}

internal val formats = listOf(
    Format("Word", NewFileType.WORD_DOCX, DocumentKind.WORD, Color(0xff2D5394), Color(0xffe6efff), "Meeting notes", "meeting"),
    Format("Excel", NewFileType.SHEET_XLSX, DocumentKind.SPREADSHEET, Color(0xff116144), Color(0xffdff4e9), "Monthly budget", "budget"),
    Format("Slides", NewFileType.SLIDES_PPTX, DocumentKind.PRESENTATION, Color(0xff8F4219), Color(0xffffebdc), "Project update", "project"),
    Format("PDF", NewFileType.PDF_A4, DocumentKind.PDF, Color(0xff9F3046), Color(0xffffe6e9), "Daily planner", "planner"),
)

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    onTools: () -> Unit,
    tabs: TabManager, onOpen: () -> Unit, onCreate: (NewFile) -> Unit, onNew: (Rect) -> Unit, creating:Boolean,
    onDelete: (String, String, Long?) -> Unit, onConvert: () -> Unit, onSelectTab: (String) -> Unit, onMessage: (String) -> Unit,
    searchExpanded:Boolean, onSearchExpanded:(Boolean)->Unit,
) {
    val open by tabs.tabs.collectAsState()
    val recents by tabs.recents.collectAsState(emptyList())
    val closed by tabs.closedTabs.collectAsState(emptyList())
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val listState=rememberLazyListState()
    val options=remember{context.getSharedPreferences("homeView",0)}
    var grid by remember{mutableStateOf(options.getBoolean("grid",false))}
    var compactRows by remember{mutableStateOf(options.getBoolean("compactRows",false))}
    var shortcuts by remember{mutableStateOf(shortcuts(options.getString("shortcuts","").orEmpty()))}
    var editShortcuts by remember{mutableStateOf(false)}
    var forget by remember{mutableStateOf(emptyList<RecentEntity>())}
    val sessions by tabs.sessions.collectAsState()
    val reposition=remember{androidx.compose.animation.core.Animatable(1f)}
    val motion=feedbackMotionEnabled()
    val style=LocalStyle.current
    fun duration(ms:Int)=if(motion)style.ms(ms) else 0
    val switchDuration=duration(260)
    val collapse=duration(240)
    val enterRow=slideInHorizontally(tween(duration(280))){-it}+expandVertically(tween(collapse))+fadeIn(tween(duration(180)))
    val exitRow=shrinkVertically(tween(collapse))+fadeOut(tween(duration(150)))
    val modeMotion=Modifier.graphicsLayer{
        val t=reposition.value
        alpha=.4f+.6f*t
        scaleX=.95f+.05f*t
        scaleY=scaleX
        translationY=(1f-t)*10.dp.toPx()
    }
    var covers by remember{mutableStateOf(options.getBoolean("covers",true))}
    val privateMode by (context.applicationContext as dev.offlineoffice.app.OfficeApp).settings.privateMode.collectAsState()
    val previews=remember(privateMode,covers){if(privateMode || !covers)null else HomePreviews()}
    val restored by tabs.restored.collectAsState()
    val privateTabs=remember{context.getSharedPreferences("privateTabs",0)}
    val resume=open.filter{it.dirty && !privateTabs.getBoolean(it.id,false)}.maxByOrNull{it.lastActiveAt}
    var preview by remember{mutableStateOf<RecentEntity?>(null)}
    var selected by remember{mutableStateOf(emptySet<String>())}
    fun toggle(file:RecentEntity){
        if(file.uri in selected)selected-=file.uri
        else if(selected.size<100)selected+=file.uri
        else onMessage("Choose up to 100 files.")
    }

    var filters by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var quickNewOpen by remember { mutableStateOf(false) }
    var fabBounds by remember { mutableStateOf(Rect.Zero) }
    val expanded=searchExpanded
    var query by rememberSaveable { mutableStateOf("") }
    BackHandler(quickNewOpen){quickNewOpen=false}
    BackHandler(expanded){onSearchExpanded(false)}
    BackHandler(selected.isNotEmpty()){selected=emptySet()}

    LaunchedEffect(expanded){
        if(expanded)listState.scrollToItem(0) else query=""
    }
    var shelf by rememberSaveable { mutableIntStateOf(0) }
    fun shortcut(id:Int){
        when(id){
            0->onOpen()
            1->onConvert()
            2->onTools()
            3->onSearchExpanded(true)
            4,5,6->shelf=id-3
            else->onCreate(NewFile.of(formats[id-7].type))
        }
    }
    if(editShortcuts)HomeOptions(shortcuts,{editShortcuts=false}){next->
        shortcuts=next
        options.edit().putString("shortcuts",next.joinToString(",")).apply()
        editShortcuts=false
    }
    if(forget.isNotEmpty())AlertDialog(onDismissRequest={forget=emptyList()},
        title={Text("Remove ${forget.size} from Recent?")},
        text={Text("History, stars and tags for these entries will be cleared. The documents themselves stay where they are.")},
        confirmButton={TextButton({
            forget.forEach(tabs::forgetRecent)
            selected=emptySet();forget=emptyList()
        }){Text("Remove")}},
        dismissButton={TextButton({forget=emptyList()}){Text("Cancel")}})
    val terms = remember(query) { query.take(160).split(Regex("\\s+")).filter { it.isNotEmpty() } }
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
    val tagSnapshot=tags.toMap()
    val collections=remember(recents,tagSnapshot){recents.flatMap{tagSnapshot[it.uri].orEmpty().split(',')}.map{it.trim()}.filter{it.isNotEmpty()}.distinct().take(50)}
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
    val kinds=(open.map{it.kind}+recents.map{it.kind}+closed.map{it.kind}).distinct()
    LaunchedEffect(kinds){
        if(kinds.isNotEmpty() && kinds.none{it.name==kindFilter})kindFilter=""
    }
    val hiddenSnapshot=hidden.toSet()
    val dismissingSnapshot=dismissing.toSet()
    val eligible=remember(ranked,hiddenSnapshot,dismissingSnapshot,folder,selectedGroup,tagSnapshot,kindFilter,shelf){
        ranked.filter { it !in hiddenSnapshot && it !in dismissingSnapshot && grouped(it.uri) && included(it.kind) && (shelf != 1 || it.pinned) }
    }
    val now=remember(recents){System.currentTimeMillis()}
    val date=remember{java.text.SimpleDateFormat("yyyy-MM-dd MMMM",java.util.Locale.getDefault())}
    fun metadata(uri:String,name:String,kind:DocumentKind,time:Long)=
        "$name ${tags[uri].orEmpty()} ${kind.name} ${folderLabel(Uri.parse(uri))} ${recentDay(time,now)} ${date.format(java.util.Date(time))}"
    var scanSearch by remember(privateMode){mutableStateOf(false)}
    var reuseText by remember(privateMode){mutableStateOf(false)}
    val index=remember(privateMode,reuseText,expanded){ShelfSearch()}
    val searchHits=remember(query,shelf,eligible,privateMode,expanded,scanSearch,reuseText){mutableStateMapOf<String,String>()}
    var searchJob by remember{mutableStateOf<kotlinx.coroutines.Job?>(null)}
    DisposableEffect(searchHits){onDispose{searchJob?.cancel();searchJob=null}}
    val searchHitKeys=searchHits.keys.toSet()
    val history=remember(eligible,terms,searchHitKeys,tagSnapshot,now){
        eligible.filter{terms.isEmpty() || it.uri in searchHitKeys || matches(metadata(it.uri,it.displayName,it.kind,it.lastOpenedAt))}
    }
    val picked=remember(history,selected){history.filter{it.uri in selected}}
    LaunchedEffect(history,shelf){selected=if(shelf>1)emptySet() else picked.map{it.uri}.toSet()}
    val ranksByUri=remember(history){history.withIndex().associate{it.value.uri to it.index}}
    val display=remember(grid,shelf,query,kindFilter,folder,selectedGroup){mutableStateListOf<RecentEntity>().also{it.addAll(history)}}
    val drag=remember(display,shelf){RecentDrag()}
    LaunchedEffect(history,display,collapse){
        if(display.toList()==history)return@LaunchedEffect
        // Respect Android's animator scale, including slower scales. Never
        // postpone the actual document operation to wait for presentation.
        if(collapse>0 && display.any{it.uri !in ranksByUri})
            androidx.compose.animation.core.animate(0f,1f,animationSpec=tween(collapse)){_,_->}

        display.clear();display.addAll(history)
    }
    var sharing by remember{mutableStateOf(false)}
    fun shareMany(files:List<RecentEntity>){
        if(sharing || files.isEmpty())return
        sharing=true
        scope.launch{
            val dest=File(context.cacheDir,"share/row-"+java.util.UUID.randomUUID())
            try{
                val streams=arrayListOf<Uri>()
                for((i,file) in files.withIndex()){
                    val folder=if(files.size==1)dest else File(dest,i.toString())
                    withContext(Dispatchers.IO){check(folder.mkdirs())}
                    val copy=File(folder,DocumentKind.safeName(file.displayName))
                    val tab=open.firstOrNull{it.uri==file.uri}
                    if(tab!=null && (tab.dirty || tabs.sessions.value[tab.id] is dev.offlineoffice.app.tabs.SessionState.Ready)) tabs.exportCopy(tab.id,copy)
                    else tabs.shareSaved(file.uri,copy)
                    streams.add(androidx.core.content.FileProvider.getUriForFile(context,context.packageName+".files",copy))
                }
                val single=streams.size==1
                val intent=Intent(if(single)Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).apply{
                    type=files.map{it.mimeType}.distinct().singleOrNull() ?: if(single)"application/octet-stream" else "*/*"
                    if(single)putExtra(Intent.EXTRA_STREAM,streams.first()) else putParcelableArrayListExtra(Intent.EXTRA_STREAM,streams)
                    clipData=android.content.ClipData.newRawUri(files.first().displayName,streams.first()).apply{
                        for(uri in streams.drop(1))addItem(android.content.ClipData.Item(uri))
                    }
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(intent,null))
                selected=emptySet()
            }catch(e:Exception){
                withContext(Dispatchers.IO+kotlinx.coroutines.NonCancellable){dest.deleteRecursively()}
                if(e is kotlinx.coroutines.CancellationException)throw e
                onMessage("Could not share. Open the file and finish any pending changes.")
            }finally{sharing=false}
        }
    }
    fun share(file:RecentEntity)=shareMany(listOf(file))
    val closedMatches = closed.filter { grouped(it.uri) && included(it.kind) && (terms.isEmpty() || matches(metadata(it.uri,it.displayName,it.kind,it.lastActiveAt))) }
    val active = remember(open,folder,selectedGroup,tagSnapshot,kindFilter,terms,now){
        open.filter { grouped(it.uri) && included(it.kind) && (terms.isEmpty() || matches(metadata(it.uri,it.displayName,it.kind,it.lastActiveAt))) }
    }
    val colors = MaterialTheme.colorScheme
    fun status(file:RecentEntity):String{
        val tab=open.firstOrNull{it.uri==file.uri}
        val session=(tab?.let{sessions[it.id]} as? dev.offlineoffice.app.tabs.SessionState.Ready)?.session
        return when{
            tab!=null && tab.id in restored->"Recovered draft"
            tab?.dirty==true || session?.dirty?.value==true->"Unsaved changes"
            session is dev.offlineoffice.app.session.PdfSession && session.marks.value.isNotEmpty()->"Pending annotations"
            session is dev.offlineoffice.app.session.PdfSession && session.passwordProtected->"Protected PDF"
            session is dev.offlineoffice.app.session.PdfSession && session.signed.value->"Signed PDF"
            DocumentKind.isImportOnly(file.displayName)->"Read-only format"
            tab?.grant==dev.offlineoffice.app.data.GrantType.PRIVATE_COPY->"Local copy"
            (session as? dev.offlineoffice.app.session.SaveAdvice)?.prefersSaveAsNew==true->"Save a copy"
            !file.reopenable->if(tabs.hasRecentCopy(file.uri))"Local copy" else "Locate file"
            else->""
        }
    }

    val filtered=kindFilter.isNotEmpty() || folder!=null || selectedGroup.isNotEmpty()
    if(filters){
        AlertDialog(onDismissRequest={filters=false},title={Text("Filter files")},text={
            Column(Modifier.verticalScroll(rememberScrollState())){
                @Composable fun option(title:String,checked:Boolean,select:()->Unit){
                    Row(Modifier.fillMaxWidth().clickable(onClick=select).heightIn(min=48.dp),
                        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                        SelectionCircle(checked)
                        Text(title)
                    }
                }
                Heading("File type")
                option("All types",kindFilter.isBlank()){kindFilter=""}
                kinds.forEach { kind->
                    val title=when(kind){
                        DocumentKind.SPREADSHEET->"Excel"
                        DocumentKind.PRESENTATION->"Slides"
                        DocumentKind.PDF,DocumentKind.CSV->kind.name
                        else->kind.name.lowercase().replaceFirstChar{it.uppercase()}
                    }
                    option(title,kindFilter==kind.name){kindFilter=if(kindFilter==kind.name)"" else kind.name}
                }
                if(collections.isNotEmpty())Heading("Tags")
                collections.forEach{tag->option("#$tag",selectedGroup==tag){selectedGroup=if(selectedGroup==tag)"" else tag}}
                if(folders.isNotEmpty())Heading("Folders")
                folders.forEach{uri->
                    val key=folderKey(uri)
                    option(folderLabel(uri),folder==key){folder=if(folder==key)null else key}
                }
            }
        },confirmButton={TextButton({filters=false}){Text("Done")}},
            dismissButton={TextButton({kindFilter="";folder=null;selectedGroup=""}){Text("Clear all")}})
    }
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
        fun openFile(file:RecentEntity){
            if(selected.isNotEmpty())toggle(file)
            else reopen(file.displayName){tabs.openRecent(Uri.parse(file.uri),file.mimeType)}
        }
        preview?.let{file->
            AlertDialog(onDismissRequest={preview=null},title={Text(file.displayName,maxLines=2,overflow=TextOverflow.Ellipsis)},text={
                Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
                    if(!privateMode)key(file){SavedPreview(file,previews)} else Text("Previews are off in private mode.")
                    Text(listOf(status(file),folderLabel(Uri.parse(file.uri)),date.format(java.util.Date(file.lastOpenedAt)).take(10),
                        file.size?.let{Formatter.formatShortFileSize(context,it)}.orEmpty()).filter{it.isNotBlank()}.joinToString(" · "))
                    Text("Saved preview where available. Open to see the latest changes.",style=MaterialTheme.typography.bodySmall)
                }
            },confirmButton={TextButton({preview=null;openFile(file)}){Text("Open")}},dismissButton={TextButton({preview=null}){Text("Close")}})
        }

        LazyColumn(Modifier.widthIn(max = 800.dp).fillMaxSize(), state=listState, contentPadding = PaddingValues(top = 6.dp, bottom = 96.dp)) {
            item {
                if(!expanded && shelf==0 && resume!=null && !privateMode && !filtered){
                    FilledTonalButton({onSelectTab(resume.id)},Modifier.fillMaxWidth().padding(horizontal=16.dp, vertical=6.dp)){
                        Text("Resume · "+resume.displayName,maxLines=1,overflow=TextOverflow.Ellipsis)
                    }
                }

                androidx.compose.animation.AnimatedVisibility(expanded,enter=expandVertically(tween(duration(235)))+fadeIn(tween(duration(190))),exit=shrinkVertically(tween(duration(175)))+fadeOut(tween(duration(130)))){
                    val focus=remember{FocusRequester()}
                    LaunchedEffect(expanded){if(expanded)focus.requestFocus()}
                    OutlinedTextField(query,{query=it.take(160)},Modifier.fillMaxWidth().padding(horizontal=16.dp).focusRequester(focus),
                        placeholder={Text("Name, tags, folder or date")},leadingIcon={Icon(Icons.Outlined.Search,null)},
                        trailingIcon={IconButton(onClick={if(query.isEmpty())onSearchExpanded(false) else query=""}){
                            Icon(Icons.Outlined.Clear,if(query.isEmpty())"Close search" else "Clear search")
                        }},singleLine=true,shape=RoundedCornerShape(18.dp))
                }
                if(expanded && terms.isNotEmpty() && shelf<2 && eligible.isNotEmpty() && !privateMode){
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal=12.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        FilterChip(scanSearch,{scanSearch=!scanSearch},{Text("OCR · first 20 PDF pages")})
                        FilterChip(reuseText,{reuseText=!reuseText},{Text("Cache text until search closes")})
                    }
                    TextButton({
                        if(searchJob?.isActive==true){searchJob?.cancel();searchJob=null}
                        else{
                            val files=eligible.filter{it.reopenable}.take(100)
                            val words=terms
                            val hits=searchHits
                            hits.clear()
                            searchJob=scope.launch {
                                var read=0
                                for(file in files){
                                    val body=try{index.read(context,file,scanSearch,reuseText)}
                                        catch(e:kotlinx.coroutines.CancellationException){throw e}
                                        catch(_:Exception){continue}
                                    if(body.isBlank())continue
                                    read++
                                    val sample=withContext(Dispatchers.Default){
                                        if(words.all{body.contains(it,true)}){
                                            val pos=body.indexOf(words.first(),ignoreCase=true)
                                            body.drop((pos-20).coerceAtLeast(0)).take(120).replace('\n',' ')
                                        }else null
                                    }
                                    if(sample!=null)hits[file.uri]=sample
                                }
                                searchJob=null
                                onMessage("Searched text in $read of ${files.size} saved files · ${hits.size} matches")
                            }
                        }
                    },Modifier.padding(start=12.dp)){
                        Text(if(searchJob!=null)"Cancel content search" else "Search inside up to 100 saved files")
                    }
                }

                // Editorial One UI Library header + subtle subtitle
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            Row(
                                Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { menuOpen = true }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                AnimatedContent(shelf, label = "File view") {
                                    val label = when (it) { 0 -> "Library"; 1 -> "Starred"; 2 -> "Closed"; else -> "Open tabs" }
                                    Text(label, fontSize = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp)
                                }
                                Spacer(Modifier.width(8.dp))
                                val ink = colors.onSurfaceVariant
                                Canvas(Modifier.size(12.dp)) {
                                    drawLine(ink, Offset(2f, size.height * .35f), Offset(size.width / 2, size.height * .7f), 1.8.dp.toPx())
                                    drawLine(ink, Offset(size.width / 2, size.height * .7f), Offset(size.width - 2f, size.height * .35f), 1.8.dp.toPx())
                                }
                            }
                            DropdownMenu(menuOpen, { menuOpen = false }) {
                                listOf("Library (Recent)", "Starred", "Closed", "Open tabs").forEachIndexed { i, label ->
                                    DropdownMenuItem(text = { Text(label) }, leadingIcon = { SelectionCircle(shelf == i) }, onClick = { menuOpen = false; shelf = i })
                                }
                                if (order.isNotEmpty()) DropdownMenuItem(text = { Text("Reset order") }, onClick = { menuOpen = false; persistOrder(emptyList()) })
                                if (shelf < 2) {
                                    DropdownMenuItem(text = { Text(if (grid) "List view" else "Grid view") }, onClick = {
                                        grid = !grid; options.edit().putBoolean("grid", grid).apply(); menuOpen = false
                                        if (switchDuration > 0) scope.launch {
                                            reposition.snapTo(0f)
                                            reposition.animateTo(1f, tween(switchDuration))
                                        }
                                    })
                                    DropdownMenuItem(text = { Text(if (covers) "Hide thumbnails" else "Show thumbnails") }, onClick = {
                                        covers = !covers; options.edit().putBoolean("covers", covers).apply(); menuOpen = false
                                    })
                                    DropdownMenuItem(text = { Text(if (compactRows) "Comfortable spacing" else "Compact spacing") }, onClick = {
                                        compactRows = !compactRows; options.edit().putBoolean("compactRows", compactRows).apply(); menuOpen = false
                                    })
                                }
                                DropdownMenuItem(text = { Text("Home shortcuts") }, onClick = { editShortcuts = true; menuOpen = false })
                                for (id in 0..2) if (id !in shortcuts)
                                    DropdownMenuItem(text = { Text(homeActions[id]) }, onClick = { menuOpen = false; shortcut(id) })
                            }
                        }
                        IconButton(onClick = { filters = true }) {
                            BadgedBox(badge = { if (filtered) Badge() }) {
                                Icon(Icons.Outlined.Tune, if (filtered) "Filters applied" else "Filter files", tint = colors.onSurfaceVariant)
                            }
                        }
                    }
                    val count = when (shelf) { 3 -> active.size; 2 -> closedMatches.size; else -> history.size }
                    Text(
                        "$count ${if (count == 1) "file" else "files"} · Offline",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                // Approved horizontal pill filter chips (All / PDF / Sheets / Notes / Starred)
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    data class QuickChip(val label: String, val active: Boolean, val onClick: () -> Unit)
                    val quickChips = listOf(
                        QuickChip("All", shelf == 0 && kindFilter.isEmpty()) { shelf = 0; kindFilter = "" },
                        QuickChip("PDF", shelf == 0 && kindFilter == DocumentKind.PDF.name) { shelf = 0; kindFilter = if (kindFilter == DocumentKind.PDF.name) "" else DocumentKind.PDF.name },
                        QuickChip("Sheets", shelf == 0 && kindFilter == DocumentKind.SPREADSHEET.name) { shelf = 0; kindFilter = if (kindFilter == DocumentKind.SPREADSHEET.name) "" else DocumentKind.SPREADSHEET.name },
                        QuickChip("Notes", shelf == 0 && kindFilter == DocumentKind.TEXT.name) { shelf = 0; kindFilter = if (kindFilter == DocumentKind.TEXT.name) "" else DocumentKind.TEXT.name },
                        QuickChip("Word", shelf == 0 && kindFilter == DocumentKind.WORD.name) { shelf = 0; kindFilter = if (kindFilter == DocumentKind.WORD.name) "" else DocumentKind.WORD.name },
                        QuickChip("Starred", shelf == 1) { shelf = if (shelf == 1) 0 else 1 },
                    )
                    quickChips.forEach { chip ->
                        Surface(
                            onClick = chip.onClick,
                            shape = CircleShape,
                            color = if (chip.active) colors.primary else colors.surfaceContainerLowest,
                            border = BorderStroke(1.dp, if (chip.active) colors.primary else colors.outlineVariant),
                        ) {
                            Text(
                                chip.label,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (chip.active) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (chip.active) colors.onPrimary else colors.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            if(shelf==3){
                items(active,key={"tab-"+it.id}) { tab->
                    val badge=if(tab.dirty)"Unsaved changes" else null
                    val detail=listOf(if(tab.dirty)"" else "Open",tags[tab.uri].orEmpty()).filter{it.isNotBlank()}.joinToString(" · ")
                    FileRow(tab.kind,tab.displayName,detail,{onSelectTab(tab.id)},terms,badge=badge)
                }
            }else{
                if (shelf == 2) {
                    items(closedMatches, key = { "closed-" + it.id }) { tab ->
                        FileRow(tab.kind, tab.displayName, "Closed " + DateUtils.getRelativeTimeSpanString(tab.closedAt ?: 0).toString()+tags[tab.uri]?.let{" · $it"}.orEmpty(), {
                            reopen(tab.displayName) { tabs.reopen(tab) }
                        },terms)
                    }
                } else {
                    if(grid){
                        val groups=display
                            .groupBy{if(it.pinned)"Starred" else recentDay(it.lastOpenedAt,now)}
                        groups.forEach{(title,files)->
                            item("group-$title"){Text(title,Modifier.padding(horizontal=20.dp,vertical=8.dp),style=MaterialTheme.typography.labelLarge,color=colors.primary)}
                            itemsIndexed(files.chunked(2),key={_,pair->"grid-"+pair.first().uri}){rowIndex,pair->
                                Row(modeMotion.fillMaxWidth().padding(horizontal=16.dp,vertical=if(compactRows)2.dp else 5.dp),horizontalArrangement=Arrangement.spacedBy(10.dp)){
                                    pair.forEachIndexed{colIndex,file->key(file.uri){
                                        val fileIndex=rowIndex*2+colIndex
                                        val checked=file.uri in selected
                                        val origin=LocalOrigin.current
                                        val card=remember{Origin()}
                                        val visible=remember{androidx.compose.animation.core.MutableTransitionState(returned!=file.uri)}
                                        visible.targetState=file.uri in ranksByUri
                                        androidx.compose.animation.AnimatedVisibility(visible,modifier=Modifier.weight(1f),enter=enterRow,exit=exitRow){
                                        GridGestures(Modifier.fillMaxWidth(),fileIndex,files.size,selected.isEmpty() && display.toList()==history,
                                            {share(file)},{onDelete(file.uri,file.displayName,file.size)},{to->
                                                val all=ranked.map{it.uri}.toMutableList()
                                                val dest=all.indexOf(files[to].uri)
                                                if(dest>=0 && all.remove(file.uri)){all.add(dest,file.uri);persistOrder(all)}
                                            }){
                                        CompositionLocalProvider(LocalContentColor provides (if (checked) colors.onPrimaryContainer else colors.onSurface)) {
                                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                                            .background(if(checked)colors.primaryContainer else colors.surface)
                                            .border(1.dp,if(checked)colors.primary else colors.outlineVariant,RoundedCornerShape(18.dp))
                                            .onGloballyPositioned { card.row=it.boundsInRoot() }
                                            .combinedClickable(onLongClickLabel="Select file",onLongClick={toggle(file)},onClick={
                                                if(selected.isEmpty()){
                                                    origin?.row=card.row
                                                    origin?.tappedAt=android.os.SystemClock.elapsedRealtime()
                                                }
                                                openFile(file)
                                            }).padding(8.dp)){
                                            Cover(file,previews,Modifier.penPreview{if(!privateMode)preview=file}.fillMaxWidth().height(if(compactRows)84.dp else 124.dp))
                                            Text(file.displayName,Modifier.padding(top=6.dp),maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.titleSmall)
                                            Row(verticalAlignment=Alignment.CenterVertically){
                                                Text(status(file).ifBlank{file.displayName.substringAfterLast('.',file.kind.name).uppercase()},Modifier.weight(1f),
                                                    style=MaterialTheme.typography.labelSmall,maxLines=2,overflow=TextOverflow.Ellipsis)
                                                IconButton({toggle(file)},Modifier.semantics{
                                                    contentDescription="Select "+file.displayName
                                                    stateDescription=if(checked)"Selected" else "Not selected"
                                                }){SelectionCircle(checked)}
                                                if(selected.isEmpty())IconButton({preview=file}){Icon(Icons.Outlined.Search,"Preview "+file.displayName)}
                                            }
                                        }
                                        }
                                    }
                                    }
                                    }
                                    }
                                    if(pair.size==1)Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }else items(display, key = { "recent-" + it.uri }) { file ->
                        val index=ranksByUri[file.uri]?:-1
                        val visibility=remember{androidx.compose.animation.core.MutableTransitionState(returned!=file.uri)}
                        visibility.targetState=index>=0
                        androidx.compose.animation.AnimatedVisibility(visibility,modifier=Modifier.zIndex(if(index>=0 && drag.source==index)2f else 0f),enter=enterRow,exit=exitRow){
                        if(selected.isNotEmpty()){
                            val st=status(file)
                            FileRow(file.kind,file.displayName,"Tap to select",{toggle(file)},terms,badge=st.ifBlank{null}){SelectionCircle(file.uri in selected)}
                        }else {
                            fun moveRecent(to: Int) {
                                if(index>=0 && to in history.indices){
                                    val all=ranked.map{it.uri}.toMutableList()
                                    val target=all.indexOf(history[to].uri)
                                    all.remove(file.uri);all.add(target,file.uri)
                                    if(display.size==history.size && display.getOrNull(index)?.uri==file.uri)
                                        display.add(to,display.removeAt(index))
                                    persistOrder(all)
                                }
                            }
                            val moveActions = if (history.size > 1 && index >= 0) buildList {
                                if (index > 0) add(CustomAccessibilityAction("Move up") { moveRecent(index - 1); true })
                                if (index < history.lastIndex) add(CustomAccessibilityAction("Move down") { moveRecent(index + 1); true })
                            } else emptyList()
                            val rowModifier = if (moveActions.isNotEmpty()) {
                                modeMotion.semantics { customActions = moveActions }
                            } else modeMotion
                            RecentMotion(rowModifier,index.coerceAtLeast(0),history.size,{share(file)},{onDelete(file.uri,file.displayName,file.size)},::moveRecent,drag){

                        val size = file.size?.let { Formatter.formatShortFileSize(context, it) + " · " }.orEmpty()
                        val st=status(file)
                        val hit=searchHits[file.uri]
                        val detail=listOf(tags[file.uri].orEmpty(),size+recentDay(file.lastOpenedAt,now),folderLabel(Uri.parse(file.uri))).filter{it.isNotBlank()}.joinToString(" · ")
                        FileRow(file.kind, file.displayName, hit?:detail,{openFile(file)},terms,badge=if(hit==null)st.ifBlank{null} else null,cover={
                            Cover(file,previews,Modifier.penPreview{if(!privateMode)preview=file}.size(if(compactRows)36.dp else 58.dp)
                                .semantics{contentDescription="Preview "+file.displayName}.clickable{preview=file})
                        }) {
                            var menu by remember(file.uri) { mutableStateOf(false) }
                            Row(verticalAlignment=Alignment.CenterVertically) {
                                if(file.pinned)IconButton(onClick={tabs.pin(file.uri,false)}){
                                    Icon(Icons.Filled.Star,"Remove star",tint=colors.primary)
                                }
                                Box {
                                    IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "Actions for ${file.displayName}", tint = colors.onSurfaceVariant) }
                                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                        DropdownMenuItem(text={Text("Preview")},onClick={menu=false;preview=file})
                                        DropdownMenuItem(text={Text("Select files")},onClick={menu=false;toggle(file)})

                                        DropdownMenuItem(text={Text(if(file.pinned)"Remove star" else "Star file")},onClick={menu=false;tabs.pin(file.uri,!file.pinned)})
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
                            }
                        }
                    }
                    }
                }
                }}
            }
            if(when(shelf){3->active.isEmpty();2->closedMatches.isEmpty();else->history.isEmpty() && display.isEmpty()}){
                item{
                    if(!expanded && !filtered && shelf==0 && hidden.isEmpty() && recents.isEmpty()){
                        Column(horizontalAlignment=Alignment.CenterHorizontally,modifier=Modifier.fillMaxWidth()){
                            EmptyShelf()
                            Text("Your recent files will appear here.",Modifier.padding(top=12.dp),color=colors.onSurfaceVariant)
                            TextButton(onOpen){Text("Browse documents")}
                        }
                    }else Text(when{
                        terms.isNotEmpty() || filtered->"No matching files in this list."
                        shelf==1->"Choose Star file from a file’s menu to keep it here."
                        shelf==2->"No recently closed files."
                        shelf==3->"No open tabs."
                        else->"Your recent files will appear here."
                    },Modifier.padding(20.dp),color=colors.onSurfaceVariant)
                }
            }
        }
        if(picked.isNotEmpty() && shelf<2){
            Surface(Modifier.align(Alignment.BottomCenter).padding(12.dp),shape=RoundedCornerShape(22.dp),color=colors.primaryContainer,shadowElevation=5.dp){
                Row(Modifier.horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.CenterVertically){
                    IconButton({selected=emptySet()}){Icon(Icons.Outlined.Clear,"Clear selection")}
                    Text("${picked.size} selected")
                    TextButton({shareMany(picked)},enabled=!sharing){Text(if(sharing)"Preparing…" else "Share")}
                    var more by remember{mutableStateOf(false)}
                    Box{
                        IconButton({more=true}){Icon(Icons.Outlined.MoreVert,"Selection actions")}
                        DropdownMenu(more,{more=false}){
                            DropdownMenuItem(text={Text("Select first ${minOf(history.size,100)}")},onClick={
                                selected=history.take(100).map{it.uri}.toSet();more=false
                            })
                            DropdownMenuItem(text={Text("Remove from Recent")},onClick={forget=picked;more=false})
                        }
                    }
                    val star=picked.any{!it.pinned}
                    TextButton({picked.forEach{tabs.pin(it.uri,star)};selected=emptySet()}){Text(if(star)"Star" else "Unstar")}
                }
            }
        }
        val barVisible = selected.isEmpty() && !expanded && hidden.isEmpty()
        LaunchedEffect(barVisible) { if (!barVisible) quickNewOpen = false }
        androidx.compose.animation.AnimatedVisibility(
            visible = quickNewOpen && barVisible,
            modifier = Modifier.fillMaxSize(),
            enter = fadeIn(tween(duration(180))),
            exit = fadeOut(tween(duration(140))),
        ) {
            val scrimInteraction = remember { MutableInteractionSource() }
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = if (LocalDarkTheme.current) 0.50f else 0.28f))
                    .clickable(
                        interactionSource = scrimInteraction,
                        indication = null,
                        onClickLabel = "Close new file menu",
                    ) { quickNewOpen = false },
            )
        }
        androidx.compose.animation.AnimatedVisibility(
            visible = quickNewOpen && barVisible,
            modifier = Modifier.align(Alignment.BottomCenter).padding(start = 16.dp, end = 16.dp, bottom = 88.dp),
            enter = slideInVertically(
                animationSpec = if (motion) spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow) else tween(0),
            ) { it / 3 } + scaleIn(
                initialScale = 0.94f,
                animationSpec = if (motion) spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow) else tween(0),
            ) + fadeIn(tween(duration(180))),
            exit = slideOutVertically(tween(duration(140))) { it / 3 } + scaleOut(
                targetScale = 0.94f,
                animationSpec = tween(duration(140)),
            ) + fadeOut(tween(duration(130))),
        ) {
            QuickNewPopup(
                onCreate = { file ->
                    quickNewOpen = false
                    onCreate(file)
                },
                onMoreFormats = {
                    quickNewOpen = false
                    onNew(fabBounds)
                },
            )
        }
        androidx.compose.animation.AnimatedVisibility(
            barVisible,
            modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp, vertical = 14.dp),
            enter = slideInVertically(tween(duration(220))) { it / 2 } + fadeIn(tween(duration(180))),
            exit = slideOutVertically(tween(duration(160))) { it / 2 } + fadeOut(tween(duration(140))),
        ) {
            HomeBottomBar(
                creating = creating,
                quickNewOpen = quickNewOpen,
                onHome = {
                    quickNewOpen = false
                    if (shelf != 0) shelf = 0
                    scope.launch { listState.animateScrollToItem(0) }
                },
                onOpen = {
                    quickNewOpen = false
                    onOpen()
                },
                onConvert = {
                    quickNewOpen = false
                    onConvert()
                },
                onTools = {
                    quickNewOpen = false
                    onTools()
                },
                onToggleNew = { quickNewOpen = !quickNewOpen },
                onNewBounds = { fabBounds = it },
            )
        }
        SnackbarHost(undoHost,Modifier.align(Alignment.BottomCenter).imePadding().padding(12.dp))
    }
}

@Composable
private fun Heading(title: String, modifier: Modifier = Modifier) {
    Text(title, modifier, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, fontSize = 18.sp)
}

@Composable
private fun FileRow(
    kind: DocumentKind,
    name: String,
    detail: String,
    action: () -> Unit,
    terms: List<String>,
    badge: String? = null,
    cover: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val format = formats.find { it.kind == kind }
    val reveal=remember(terms){androidx.compose.animation.core.Animatable(if(terms.isEmpty())1f else 0f)}
    val revealDuration=if(feedbackMotionEnabled())LocalStyle.current.ms(200) else 0
    LaunchedEffect(reveal,revealDuration){if(reveal.value<1f)reveal.animateTo(1f,tween(revealDuration))}
    val palette=MaterialTheme.colorScheme
    val mark=SpanStyle(color=palette.onPrimaryContainer,background=palette.primaryContainer,fontWeight=FontWeight.Bold)
    fun highlight(value:String)=highlightTerms(value,terms,mark)
    ListItem(
        modifier = Modifier
            .padding(horizontal = 16.dp, vertical = 3.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(palette.surfaceContainerLowest)
            .border(1.dp, palette.outlineVariant, RoundedCornerShape(20.dp))
            .graphicsLayer { alpha = .35f + .65f * reveal.value; translationY = (1f - reveal.value) * 10.dp.toPx() }
            .documentOrigin(action),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = {
            if (cover != null) cover() else {
                val color = format?.ink ?: palette.primary
                val dark = LocalDarkTheme.current
                val tint = if (dark) format?.tint ?: color else color
                Box(Modifier.size(40.dp).background(tint.copy(if (dark) .18f else .12f), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                    Icon(kind.icon, null, tint = tint)
                }
            }
        },
        headlineContent = { Text(highlight(name), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold) },
        supportingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (!badge.isNullOrBlank()) {
                    val isAlert = badge in setOf(
                        "Unsaved changes",
                        "Recovered draft",
                        "Protected PDF",
                        "Locked",
                        "Locate file",
                    )
                    Surface(
                        shape = CircleShape,
                        color = if (isAlert) palette.errorContainer else palette.primaryContainer,
                    ) {
                        Text(
                            text = highlight(badge),
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            fontSize = 10.sp,
                            lineHeight = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (isAlert) palette.onErrorContainer else palette.onPrimaryContainer,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
                if (detail.isNotBlank()) {
                    Text(
                        highlight(detail),
                        modifier = Modifier.weight(1f, fill = false),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = palette.onSurfaceVariant,
                    )
                }
            }
        },
        trailingContent = trailing,
    )
}

@Composable
internal fun TemplateArt(f: Format) {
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
    val t by androidx.compose.animation.core.animateFloatAsState(if(checked)1f else 0f,tween(if(feedbackMotionEnabled())LocalStyle.current.ms(195) else 0),label="Selection")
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

@Composable
private fun QuickNewPopup(
    onCreate: (NewFile) -> Unit,
    onMoreFormats: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val amoled = LocalAmoled.current
    val dark = LocalDarkTheme.current
    val tiles = remember {
        listOf(
            formats[0] to "Word (.docx)",
            formats[1] to "Excel (.xlsx)",
            formats[2] to "Slides (.pptx)",
            formats[3] to "Blank PDF",
        )
    }
    Surface(
        modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = if (amoled) Color(0xff0E1319) else colors.surfaceContainerLowest,
        border = BorderStroke(1.dp, colors.outlineVariant),
        shadowElevation = if (amoled) 0.dp else 10.dp,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .width(36.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(colors.outlineVariant.copy(alpha = 0.85f)),
            )
            Spacer(Modifier.height(12.dp))
            Text(
                "Create new file",
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
            )
            Spacer(Modifier.height(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                tiles.chunked(2).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        row.forEach { (format, label) ->
                            val press = remember { MutableInteractionSource() }
                            val tint = if (dark) format.tint else format.ink
                            Surface(
                                onClick = { onCreate(NewFile.of(format.type)) },
                                interactionSource = press,
                                modifier = Modifier.weight(1f).pressSpring(press),
                                shape = RoundedCornerShape(16.dp),
                                color = if (amoled) Color(0xff161D26) else colors.surfaceContainerLow,
                                border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.7f)),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .background(tint.copy(alpha = if (dark) 0.18f else 0.12f), RoundedCornerShape(10.dp)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(format.kind.icon, null, Modifier.size(19.dp), tint = tint)
                                    }
                                    Text(
                                        label,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = onMoreFormats) {
                Text("More formats ›", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun HomeBottomBar(
    creating: Boolean,
    quickNewOpen: Boolean,
    onHome: () -> Unit,
    onOpen: () -> Unit,
    onConvert: () -> Unit,
    onTools: () -> Unit,
    onToggleNew: () -> Unit,
    onNewBounds: (Rect) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val amoled = LocalAmoled.current
    val motion = feedbackMotionEnabled()
    val pillColor = if (amoled) Color(0xff0E1319) else colors.surfaceContainerLowest
    val pillBorder = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = if (amoled) 0.9f else 0.75f))
    val barHeight = 62.dp
    val orbRotation by animateFloatAsState(
        targetValue = if (quickNewOpen) 45f else 0f,
        animationSpec = if (motion) {
            spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMediumLow)
        } else {
            tween(0)
        },
        label = "NewOrbRotation",
    )

    Row(
        modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            modifier = Modifier.weight(1f).height(barHeight),
            shape = CircleShape,
            color = pillColor,
            shadowElevation = if (amoled) 0.dp else 8.dp,
            border = pillBorder,
        ) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 5.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PillNavItem(
                    label = "Home",
                    active = true,
                    motion = motion,
                    onClick = onHome,
                    modifier = Modifier.weight(1f),
                ) { tint ->
                    Icon(Icons.Outlined.Home, null, Modifier.size(21.dp), tint = tint)
                }
                PillNavItem(
                    label = "Open",
                    active = false,
                    motion = motion,
                    onClick = onOpen,
                    modifier = Modifier.weight(1f),
                ) { tint ->
                    Icon(Icons.Outlined.FolderOpen, null, Modifier.size(20.dp), tint = tint)
                }
                PillNavItem(
                    label = "Convert",
                    active = false,
                    motion = motion,
                    onClick = onConvert,
                    modifier = Modifier.weight(1f),
                ) { tint ->
                    Canvas(Modifier.size(19.dp)) {
                        val u = size.width / 24f
                        fun line(x: Int, y: Int, a: Int, b: Int) =
                            drawLine(tint, Offset(x * u, y * u), Offset(a * u, b * u), 2 * u)
                        line(2, 8, 21, 8); line(21, 8, 16, 3); line(22, 16, 3, 16); line(3, 16, 8, 21)
                    }
                }
                PillNavItem(
                    label = "Tools",
                    active = false,
                    motion = motion,
                    onClick = onTools,
                    modifier = Modifier.weight(1f),
                ) { tint ->
                    Canvas(Modifier.size(18.dp)) {
                        val u = size.width / 24f
                        for (x in listOf(2f, 14f)) for (y in listOf(2f, 14f))
                            drawRect(tint, Offset(x * u, y * u), Size(8 * u, 8 * u), style = Stroke(2 * u))
                    }
                }
            }
        }

        val fabPress = remember { MutableInteractionSource() }
        Surface(
            onClick = onToggleNew,
            interactionSource = fabPress,
            modifier = Modifier
                .size(barHeight)
                .pressSpring(fabPress)
                .onGloballyPositioned { onNewBounds(it.boundsInRoot()) }
                .graphicsLayer { alpha = if (creating) 0f else 1f }
                .semantics {
                    contentDescription = if (quickNewOpen) "Close new file menu" else "New file"
                    stateDescription = if (quickNewOpen) "Expanded" else "Collapsed"
                },
            shape = CircleShape,
            color = colors.primary,
            contentColor = colors.onPrimary,
            shadowElevation = if (amoled) 0.dp else 8.dp,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Outlined.Add,
                    null,
                    Modifier.size(26.dp).graphicsLayer { rotationZ = orbRotation },
                )
            }
        }
    }
}

@Composable
private fun PillNavItem(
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
        label = "NavItemBg",
    )
    val contentColor by animateColorAsState(
        targetValue = if (active) colors.onPrimaryContainer else colors.onSurfaceVariant,
        animationSpec = tween(animMs),
        label = "NavItemInk",
    )
    val press = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .fillMaxHeight()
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
