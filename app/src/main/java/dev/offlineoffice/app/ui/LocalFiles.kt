// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.offlineoffice.app.doc.FileAccess
import java.io.File
import kotlinx.coroutines.*

internal fun folderLabel(uri:Uri):String {
    val id=runCatching{DocumentsContract.getDocumentId(uri)}.getOrNull()
    val parent=id?.substringBeforeLast('/',"")?.substringAfter(':').orEmpty()
    return parent.ifBlank{uri.authority.orEmpty().removePrefix("com.android.providers.").removeSuffix(".documents")}
}
internal fun folderKey(uri:Uri):String? {
    val id=runCatching{DocumentsContract.getDocumentId(uri)}.getOrNull()?:return null
    if('/' !in id)return null
    return uri.authority+"/"+id.substringBeforeLast('/')
}

@Composable internal fun SavedSelection(files:List<Uri>,enabled:Boolean,change:(ArrayList<Uri>)->Unit){
    val context=LocalContext.current
    val store=remember{context.getSharedPreferences("localSearch",Context.MODE_PRIVATE)}
    var saved by remember{mutableStateOf(store.getStringSet("files",emptySet()).orEmpty().toList())}
    val scope=rememberCoroutineScope()
    var note by remember{mutableStateOf("")}
    var saving by remember{mutableStateOf(false)}
    fun update(uris:List<Uri>){
        saved=uris.distinct().take(25).map{it.toString()}
        store.edit().putStringSet("files",saved.toSet()).apply()
    }
    if(context.getSharedPreferences("settings",0).getBoolean("privateMode",false))return
    Text("Saved search set · ${saved.size} files",style=MaterialTheme.typography.titleSmall)
    Text("Selected links are saved. Optional indexing uses private fingerprints without storing document text.",style=MaterialTheme.typography.bodySmall)
    Row{
        TextButton(enabled=enabled && files.isNotEmpty() && !saving,onClick={
            saving=true
            scope.launch {
                val allowed=withContext(Dispatchers.IO){
                    val access=FileAccess(context)
                    files.filter{runCatching{access.hasPersistedGrant(it)||access.tryPersist(it,false)}.getOrDefault(false)}
                }
                update(allowed)
                note="Saved ${allowed.size} of ${files.size} links"
                saving=false
            }
        }){Text("Save set")}
        if(saved.isNotEmpty()){
            TextButton(enabled=enabled && !saving,onClick={
                val granted=context.contentResolver.persistedUriPermissions.filter{it.isReadPermission}.map{it.uri}.toSet()
                val valid=saved.map{Uri.parse(it)}.filter{it in granted}
                if(valid.size!=saved.size)note="Removed links without read permission"
                update(valid);change(ArrayList(valid))
            }){Text("Load")}
            TextButton(enabled=enabled && !saving,onClick={update(emptyList());note="Saved links cleared";change(arrayListOf())}){Text("Clear")}
        }
    }
    if(note.isNotEmpty())Text(note)
    files.groupBy(::folderKey).filterKeys{it!=null}.forEach{(key,group)->
        TextButton(enabled=enabled && !saving,onClick={
            change(ArrayList(files-group.toSet()))
            update(saved.map{Uri.parse(it)}.filterNot{folderKey(it)==key})
        }){Text("Exclude ${folderLabel(group.first())} (${group.size})")}
    }
}

@Composable internal fun EngineProgress(context:Context){
    var status by remember{mutableStateOf("Checking the local Office engine…")}
    LaunchedEffect(Unit){
        while(isActive){
            status=withContext(Dispatchers.IO){
                val dir=File(context.codeCacheDir,"fileyo-office")
                val file=File(dir,"liblo-native-code.so")
                val partial=File(dir,"engine.partial")
                when{
                    file.length()==161887232L->"Office is cached on this device. Opening your document…"
                    partial.exists()->"Preparing Office · ${(partial.length()*100/161887232L).coerceIn(0,99)}% · first use only"
                    else->"Allow 200 MB free for the first offline launch. Later opens reuse the verified cache."
                }
            }
            delay(400)
        }
    }
    Text(status,style=MaterialTheme.typography.bodySmall)
}

@Composable internal fun ReviewDraft(
    tab:dev.offlineoffice.app.data.TabEntity,
    tabs:dev.offlineoffice.app.tabs.TabManager,
    close:()->Unit,saveCopy:()->Unit
){
    val context=LocalContext.current
    var result by remember(tab.id){mutableStateOf("Reading the original and your current draft…")}
    val uri=Uri.parse(tab.uri)
    val kind=when(tab.grant){
        dev.offlineoffice.app.data.GrantType.PRIVATE_COPY->"Private copy · choose a new destination"
        dev.offlineoffice.app.data.GrantType.TRANSIENT->"Temporary access · save a copy to keep changes"
        else->"Original file · Android storage provider"
    }
    LaunchedEffect(tab.id){
        result=try {
            val before=dev.offlineoffice.app.doc.reviewFile(context,uri)
            val folder=File(context.cacheDir,"draft-review-"+java.util.UUID.randomUUID())
            try {
                check(folder.mkdirs())
                val copy=File(folder,dev.offlineoffice.app.doc.DocumentKind.safeName(tab.displayName))
                if(tabs.sessions.value[tab.id] !is dev.offlineoffice.app.tabs.SessionState.Ready)error("Wait for the file to open.")
                tabs.exportCopy(tab.id,copy)
                val after=dev.offlineoffice.app.doc.reviewFile(context,Uri.fromFile(copy))
                withContext(Dispatchers.Default){
                    val summary=when{
                        before.hash==after.hash->"No changes to the file bytes."
                        before.body.isBlank() || after.body.isBlank()->"File bytes changed. No comparable text. Review the exported pages visually."
                        else->dev.offlineoffice.app.doc.compareLines(before.body,after.body).take(16000)
                    }
                    dev.offlineoffice.app.doc.changeWarnings(before.details,after.details)+"Original · ${before.details.take(3000)}\n\nDraft · ${after.details.take(3000)}\n\n− Original   + Draft\n$summary"
                }
            }finally{folder.deleteRecursively()}
        }catch(e:CancellationException){throw e}catch(e:Exception){"Cannot compare this original. Check access and finish any pending edit. ${e.message.orEmpty().take(160)}"}
    }
    ToolWindow("Review before saving",close){
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical=12.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
            Text(tab.displayName,style=MaterialTheme.typography.titleMedium)
            Text("$kind\n${folderLabel(uri)} · ${uri.authority.orEmpty()}")
            Text("Cloud sync status depends on your provider. Text and saved metadata may miss layout or image changes.",style=MaterialTheme.typography.bodySmall)
            Text(result)
        }
        Button(saveCopy,Modifier.fillMaxWidth()){Text("Save as a copy")}
    }
}
