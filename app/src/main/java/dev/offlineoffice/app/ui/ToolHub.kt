package dev.offlineoffice.app.ui

import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.offlineoffice.app.doc.*
import kotlinx.coroutines.*
import java.io.File

@Composable
internal fun ToolHub(close:()->Unit, hideUnused:Boolean) {
    var page by rememberSaveable{mutableStateOf("")}
    var expand by rememberSaveable{mutableStateOf(false)}
    val back={page=""}
    when(page){
        "rows"->WorkbookRows(back)
        "sync"->FolderCopies(back)
        "pdf"->PdfWorkbench(back)
        "unlock"->RemoveLockPane(back)
        "lock"->LockFilePane(back)
        "visual"->VisualCompare(back)
        "compare","search"->ReviewPane(page,back)
        "storage"->StoragePane(back)
        else->ToolWindow("Document tools",close){
            Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical=12.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
                @Composable fun tile(title:String,note:String,action:()->Unit){
                    Surface(onClick=action,shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.surfaceContainerLow,modifier=Modifier.fillMaxWidth()){
                        Column(Modifier.padding(16.dp)){
                            Text(title,style=MaterialTheme.typography.titleMedium,color=MaterialTheme.colorScheme.primary)
                            Text(note,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                tile("Compare documents","Check two saved files for text changes or exact duplicates"){page="compare"}
                tile("Compare pages","Compare two PDFs or images side by side"){page="visual"}
                tile("PDF organizer","Merge, split, stamp and create handouts"){page="pdf"}
                tile("Remove file lock","Remove PDF password/restrictions or Word, Excel & PowerPoint editing locks"){page="unlock"}
                tile("Lock file (protect)","Add read-only editing protection to Word, Excel & PowerPoint files"){page="lock"}
                if(hideUnused && !expand) TextButton({expand=true}){Text("Show more tools")}
                else {
                    tile("Search documents","Search text and find duplicates in selected local files"){page="search"}
                    tile("Excel rows","Enter data or edit rows in a workbook copy"){page="rows"}
                    tile("Sync copies","Keep a second folder up to date without overwriting changes"){page="sync"}
                    tile("Device storage","Check local copies and temporary data"){page="storage"}
                }
            }
        }
    }
}

@Composable
private fun ReviewPane(mode:String,close:()->Unit){
    val context=LocalContext.current
    var inputs by rememberSaveable{mutableStateOf(arrayListOf<Uri>())}
    var target by rememberSaveable {mutableIntStateOf(0)}
    var query by rememberSaveable{mutableStateOf("")}
    val search=mode=="search"
    val prefs=remember{context.getSharedPreferences("localSearch",0)}
    val index=remember{SearchIndex(File(context.noBackupFilesDir,"local-index"))}
    val privateMode=context.getSharedPreferences("settings",0).getBoolean("privateMode",false)
    var useIndex by remember{mutableStateOf(!privateMode && prefs.getBoolean("index",false))}
    fun allowed():Set<String>{
        val grants=context.contentResolver.persistedUriPermissions.filter{it.isReadPermission}.map{it.uri.toString()}.toSet()
        return prefs.getStringSet("files",emptySet()).orEmpty().intersect(grants)
    }
    if(search && !privateMode) DisposableEffect(prefs){
        val listener=android.content.SharedPreferences.OnSharedPreferenceChangeListener{_,key->
            if(key=="files")index.prune(allowed())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        index.prune(allowed())
        onDispose{prefs.unregisterOnSharedPreferenceChangeListener(listener)}
    }
    val compare=mode=="compare"
    var compareHidden by remember(inputs){mutableStateOf(false)}
    val single=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null)inputs=ArrayList(inputs).apply{if(target>=size)add(uri) else set(target,uri)}
    }
    val multi=rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()){ if(it.isNotEmpty())inputs=ArrayList(it.distinct().take(25)) }
    var report by remember{mutableStateOf("")}
    var running by remember{mutableStateOf(false)}
    val names=remember{mutableStateMapOf<Int,String>()}
    LaunchedEffect(inputs){
        names.clear(); report=""
        inputs.forEachIndexed{i,u->names[i]=runCatching{FileAccess(context).meta(u).displayName}.getOrDefault("File ${i+1}")}
    }
    val scope=rememberCoroutineScope()
    var job by remember{mutableStateOf<Job?>(null)}
    val save=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")){uri->
        if(uri!=null && uri !in inputs)scope.launch {
            val copy=report
            runCatching {withContext(Dispatchers.IO){checkNotNull(context.contentResolver.openOutputStream(uri,"wt")).bufferedWriter().use{it.write(copy)}}}
                .onFailure{android.widget.Toast.makeText(context,"Could not save the report",android.widget.Toast.LENGTH_LONG).show()}
        }
    }
    ToolWindow(if(compare)"Compare documents" else "Search documents",close){
        Column(Modifier.padding(vertical=10.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text("Use saved files. Text comparison covers modern Office files, PDFs with selectable text and UTF-8 text. Visual layout and unsaved changes are excluded.",style=MaterialTheme.typography.bodySmall)
            if(search){
                OutlinedButton({multi.launch(arrayOf("*/*"))},enabled=!running){Text("Select up to 25 files · ${inputs.size} selected")}
                SavedSelection(inputs,!running){inputs=it;report=""}
                if(!privateMode) {
                    Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
                        Text("Index saved files when searching",Modifier.weight(1f))
                        Switch(checked=useIndex,enabled=!running,onCheckedChange={value->
                            useIndex=value
                            prefs.edit().putBoolean("index",value).apply()
                            if(!value)index.prune(emptySet())
                        })
                    }
                    if(useIndex)Text("Rechecks file bytes every time. Turn off to clear the index.",style=MaterialTheme.typography.bodySmall)
                }
                OutlinedTextField(query,{query=it},label={Text("Search text or leave blank for duplicates")},enabled=!running)
            } else for(i in 0..1){
                OutlinedButton({target=i;single.launch(arrayOf("*/*"))},Modifier.fillMaxWidth(),enabled=!running && inputs.size>=i){
                    Text(names[i]?:if(i==0)"Choose original" else "Choose revision")
                }
            }
            if(compare && inputs.size==2 && (0..1).all{names[it]?.endsWith(".xlsx",true)==true}){
                Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
                    Checkbox(compareHidden,{compareHidden=it;report=""},enabled=!running)
                    Text("Include hidden sheets, rows and columns in the cell report")
                }
            }
            if(running) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                TextButton({job?.cancel()}){Text("Cancel")}
            } else Button({
                running=true
                job=scope.launch{
                    report=try{
                        if(search){
                            val results=StringBuilder()
                            val seen=mutableMapOf<String,String>()
                            inputs.forEachIndexed{i,u->
                                report="Checking ${i+1} of ${inputs.size}"
                                ensureActive()
                                try{
                                    val key=u.toString()
                                    val eligible=useIndex && key in allowed()
                                    if(eligible && query.length>=3){
                                        val negative=withContext(Dispatchers.IO){
                                            val digest=context.contentResolver.openInputStream(u)?.use{attachmentHash(it,160L*1024*1024)}
                                            digest?.takeIf{runCatching{index.absent(key,it,query)}.getOrDefault(false)}
                                        }
                                        if(negative!=null){
                                            seen.putIfAbsent(negative,names[i].orEmpty())?.let{results.appendLine("Identical files · $it / ${names[i]}")}
                                            return@forEachIndexed
                                        }
                                    }
                                    val entry=reviewFile(context,u)
                                    if(eligible && key in allowed())withContext(Dispatchers.IO){runCatching{index.write(key,entry.hash,entry.body)}}
                                    val duplicate=seen.putIfAbsent(entry.hash,entry.name)
                                    if(duplicate!=null)results.appendLine("Identical files · $duplicate / ${entry.name}")
                                    if(query.isNotBlank()){
                                        val hits=withContext(Dispatchers.Default){entry.body.lineSequence().filter{it.contains(query,true)}.take(8).toList()}
                                        if(hits.isNotEmpty())results.appendLine(entry.name).appendLine(hits.joinToString("\n"){it.take(200)})
                                        if(entry.body.isBlank())results.appendLine("${entry.name} · no text available")
                                    }
                                }catch(e:CancellationException){throw e}catch(e:Exception){results.appendLine("${names[i]} · could not inspect")}
                            }
                            results.toString().ifBlank{"No matches found."}
                        }else{
                            val a=reviewFile(context,inputs[0])
                            run {
                                val b=reviewFile(context,inputs[1])
                                val cells=if(a.hash!=b.hash && a.name.endsWith(".xlsx",true) && b.name.endsWith(".xlsx",true)){
                                    withContext(Dispatchers.IO){
                                        fun read(uri:Uri)=checkNotNull(context.contentResolver.openInputStream(uri)).use{RowBook(it,compareOnly=true,includeHidden=compareHidden).sheets}
                                        try{
                                            val original=read(inputs[0])
                                            ensureActive()
                                            compareCells(original,read(inputs[1]))+"\n"
                                        }catch(e:CancellationException){throw e}
                                        catch(e:Exception){"Cell comparison unavailable for this workbook pair. Showing text review.\n\n"}
                                    }
                                }else ""
                                val diff=cells+when{
                                    a.hash==b.hash->"Files are byte-for-byte identical."
                                    a.body.isBlank()||b.body.isBlank()->"Files differ. No comparable text in at least one file. For image pages, try OCR first."
                                    else->"− Original   + Revision\n"+withContext(Dispatchers.Default){compareLines(a.body,b.body)}
                                }
                                "${a.name} · ${a.details}\n${b.name} · ${b.details}\n\n$diff"
                            }
                        }
                    }catch(e:CancellationException){"Cancelled"}catch(e:Exception){e.message?:"Could not read this file."}finally{running=false}
                }
            }, enabled=inputs.size>=if(compare)2 else 1){Text(if(compare)"Compare" else "Search")}
            if(report.isNotBlank()){
                if(!running)TextButton({save.launch("FileYo report.txt")}){Text("Save report")}
                SelectionContainer{Text(report,style=MaterialTheme.typography.bodyMedium)}
            }
        }
    }
}

@Composable
private fun StoragePane(close:()->Unit){
    val context=LocalContext.current
    var message by remember{mutableStateOf("Checking…")}
    var refresh by remember{mutableIntStateOf(0)}
    var cleared by remember{mutableStateOf("")}
    val scope=rememberCoroutineScope()
    LaunchedEffect(refresh){
        message=withContext(Dispatchers.IO){
            fun size(f:File)=Formatter.formatFileSize(context,f.walkTopDown().filter{it.isFile}.sumOf{it.length()})
            "Office engine files on disk · ${size(File(context.codeCacheDir,"fileyo-office"))}\n\nWorking copies · ${size(File(context.filesDir,"working"))}\n\nRecovery · ${size(File(context.filesDir,"recovery"))}\n\nRecent copies · ${size(File(context.filesDir,"recent-copies"))}\n\nSaved versions · ${size(File(context.noBackupFilesDir,"versions"))}\n\nShared previews · ${size(File(context.cacheDir,"share"))}\n\nTemporary files (including previews) · ${size(context.cacheDir)}\n\nAvailable · ${Formatter.formatFileSize(context,context.filesDir.usableSpace)}"
        }
    }
    ToolWindow("Device storage",close){
        Column(Modifier.verticalScroll(rememberScrollState())){
        Text(message,Modifier.padding(vertical=16.dp))
        OutlinedButton({
            scope.launch{
                val removed=withContext(Dispatchers.IO){
                    val cutoff=System.currentTimeMillis()-86400000L
                    File(context.cacheDir,"share").listFiles().orEmpty().count{it.lastModified()<cutoff && it.deleteRecursively()}
                }
                cleared="Removed $removed old shared copies"
                refresh++
            }
        }){Text("Clear shares older than 24 hours")}
        if(cleared.isNotEmpty())Text(cleared)
        Text("Office releases its expanded library when the editor process exits. Temporary exports and shared rows older than 24 hours are cleared on startup. Recovery and saved versions are kept.")
        Text("These are selected private folders. Saved documents stay in the location you chose. Manage previous versions in Settings → Saving.")
        }
    }
}
