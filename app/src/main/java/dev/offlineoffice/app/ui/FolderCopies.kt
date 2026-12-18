// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract as DC
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.offlineoffice.app.doc.*
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import kotlinx.coroutines.*

private fun digest(input:InputStream):String {
    val bytes=ByteArray(65536)
    val digest=MessageDigest.getInstance("SHA-256")
    while(true){
        val n=input.read(bytes)
        if(n<0)break
        digest.update(bytes,0,n)
    }
    return digest.digest().joinToString(""){"%02x".format(it)}
}
internal fun conflictName(name:String,hash:String):String{
    val suffix=name.substringAfterLast('.',"").takeIf{it.length in 1..12}?.let{".$it"}.orEmpty()
    return DocumentKind.safeName(name.removeSuffix(suffix).take(45)+" (copy "+hash.take(12)+")"+suffix)
}
private suspend fun copyOne(ctx:Context,source:Uri,tree:Uri):String=withContext(Dispatchers.IO){
    val access=FileAccess(ctx)
    val meta=access.meta(source)
    val name=DocumentKind.safeName(meta.displayName)
    val resolver=ctx.contentResolver
    val rootId=DC.getTreeDocumentId(tree)
    val children=DC.buildChildDocumentsUriUsingTree(tree,rootId)
    val temp=File.createTempFile("mirror-",".tmp",ctx.cacheDir)
    try{
        checkNotNull(resolver.openInputStream(source)).use { input->
            temp.outputStream().use{out->
                val buf=ByteArray(65536)
                var total=0L
                while(true){
                    ensureActive()
                    val n=input.read(buf)
                    if(n<0)break
                    total+=n
                    require(total<=256L*1024*1024){"Choose files up to 256 MiB"}
                    out.write(buf,0,n)
                }
            }
        }
        require(temp.length()>0){"Empty file"}
        val hash=temp.inputStream().use(::digest)
        val conflict=conflictName(name,hash)
        var occupied=false
        val seen=mutableSetOf<Uri>()
        checkNotNull(resolver.query(children,arrayOf(DC.Document.COLUMN_DOCUMENT_ID,DC.Document.COLUMN_DISPLAY_NAME),null,null,null)).use{rows->
            while(rows.moveToNext()){
                ensureActive()
                val label=rows.getString(1)
                if(label!=name && label!=conflict)continue
                if(label==name)occupied=true
                val found=DC.buildDocumentUriUsingTree(tree,rows.getString(0))
                seen.add(found)
                if(checkNotNull(resolver.openInputStream(found)).use(::digest)==hash)return@withContext "Already current · $name"
            }
        }
        ensureActive()
        withContext(NonCancellable){
            val uri=checkNotNull(DC.createDocument(resolver,DC.buildDocumentUriUsingTree(tree,rootId),
                meta.mimeType?:"application/octet-stream",if(occupied)conflict else name))
            check(uri!=source && uri !in seen)
            access.safeWrite(uri,temp)
        }
        if(occupied)"Kept both · $conflict" else "Copied · $name"
    }finally{temp.delete()}
}

@Composable internal fun FolderCopies(close:()->Unit){
    val ctx=LocalContext.current
    val scope=rememberCoroutineScope()
    var files by remember{mutableStateOf(listOf<Uri>())}
    var tree by remember{mutableStateOf<Uri?>(null)}
    val prefs=remember{ctx.getSharedPreferences("syncSelection",0)}
    val privateMode=remember{ctx.getSharedPreferences("settings",0).getBoolean("privateMode",false)}
    var saved by remember{mutableStateOf(!privateMode && prefs.contains("tree"))}
    var status by remember{mutableStateOf("")}
    var checking by remember{mutableStateOf(false)}
    fun probe(){
        val destination=tree?:return
        checking=true
        scope.launch{
            status=withContext(Dispatchers.IO){
                runCatching{
                    val parent=DC.buildDocumentUriUsingTree(destination,DC.getTreeDocumentId(destination))
                    checkNotNull(ctx.contentResolver.query(parent,arrayOf(DC.Document.COLUMN_DISPLAY_NAME,DC.Document.COLUMN_FLAGS),null,null,null)).use{c->
                        check(c.moveToFirst())
                        val write=c.getInt(1) and DC.Document.FLAG_DIR_SUPPORTS_CREATE!=0
                        c.getString(0)+" · "+if(write)"Available for copies" else "Read only"
                    }
                }.getOrElse{"Unavailable · check permission or choose another folder"}
            }
            checking=false
        }
    }
    LaunchedEffect(tree){status="";probe()}
    var report by remember{mutableStateOf("")}
    var job by remember{mutableStateOf<Job?>(null)}
    val pick=rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()){files=it.distinct();report=""}
    val folder=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()){tree=it;report=""}
    ToolWindow("Sync copies",{job?.cancel();close()}){
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)){
            Text("One-way, on demand. Choose local storage to stay offline. FileYo checks saved bytes and keeps both copies if they differ. No background updates. Providers handle their own connections.")
            OutlinedButton({pick.launch(arrayOf("*/*"))},enabled=job==null){Text("Choose files · ${files.size}")}
            OutlinedButton({folder.launch(null)},enabled=job==null){Text(tree?.let{DC.getTreeDocumentId(it)}?:"Choose destination")}
            if(tree!=null){
                Text(status+" · "+tree?.authority.orEmpty())
                TextButton({probe()},enabled=!checking && job==null){Text(if(checking)"Checking…" else "Check folder access")}
            }
            if(!privateMode){
                if(saved)Row {
                    TextButton(enabled=job==null,onClick={
                        tree=prefs.getString("tree",null)?.let(Uri::parse)
                        files=prefs.getStringSet("files",emptySet()).orEmpty().map(Uri::parse)
                        report="Review the selections before syncing."
                    }){Text("Recall selection")}
                    TextButton(enabled=job==null,onClick={prefs.edit().clear().apply();saved=false;report="Saved links removed."}){Text("Forget")}
                }
                if(tree!=null && files.isNotEmpty())TextButton(enabled=job==null,onClick={
                    val folderUri=tree?:return@TextButton
                    val access=FileAccess(ctx)
                    if(runCatching{access.tryPersist(folderUri,true) && files.all{access.hasPersistedGrant(it)||access.tryPersist(it,false)}}.getOrDefault(false)){
                        prefs.edit().putString("tree",folderUri.toString()).putStringSet("files",files.map{it.toString()}.toSet()).apply()
                        saved=true
                        report="Remembered locally. Run sync to copy changes."
                    }else report="The provider did not grant lasting access. You can still try a one-time sync."
                }){Text("Remember selection")}
            }
            val destination=tree
            if(job==null)Button({
                report=""
                job=scope.launch{
                    try{
                        for((i,u) in files.withIndex()){
                            ensureActive()
                            val line=try{copyOne(ctx,u,checkNotNull(destination))}catch(e:CancellationException){throw e}catch(e:Exception){"Unavailable or not verified · ${e.message.orEmpty().take(110)}"}
                            report+="${i+1} · $line\n"
                        }
                    }finally{job=null}
                }
            },enabled=files.isNotEmpty() && destination!=null){Text("Sync saved files")}
            else TextButton({job?.cancel()}){Text("Stop after current write")}
            if(job==null && report.contains(" · Copied · ") && !report.contains("Unavailable"))DrawCheck()
            Text(report)
        }
    }
}
