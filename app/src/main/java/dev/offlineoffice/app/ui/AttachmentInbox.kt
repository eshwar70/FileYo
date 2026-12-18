package dev.offlineoffice.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.offlineoffice.app.doc.*
import kotlinx.coroutines.*

@Composable
internal fun AttachmentInbox(uris:List<Uri>,type:String?,close:()->Unit,open:(List<Uri>)->Unit){
    val context=LocalContext.current
    val unique=remember(uris){uris.distinct()}
    val copies=remember(uris){uris.groupingBy{it}.eachCount()}
    val files=remember(uris){mutableStateMapOf<Uri,DocumentMeta?>()}
    val duplicate=remember(uris){mutableStateMapOf<Uri,String>()}
    var checked by remember(uris){ mutableStateOf(false) }
    var limited by remember(uris){ mutableStateOf(false) }
    LaunchedEffect(uris){
        val access=FileAccess(context)
        for(uri in unique) {
            ensureActive()
            files[uri]=runCatching{access.meta(uri,type)}.getOrNull()
        }
        val seen=mutableMapOf<String,String>()
        var budget=128L*1024*1024
        val groups=files.values.filterNotNull().groupingBy{it.size}.eachCount()
        for(uri in unique){
            ensureActive()
            val m=files[uri] ?: continue
            if(groups[m.size]==1 && null !in groups)continue
            val limit=minOf(32L*1024*1024,budget)
            if(limit<=0 || (m.size ?: 0)>limit){limited=true;continue}
            val hash=withContext(Dispatchers.IO){runCatching{
                context.contentResolver.openInputStream(uri)?.use{attachmentHash(it,limit)}
            }.getOrNull()}
            budget-=limit.coerceAtMost(m.size?.takeIf{it>0} ?: limit)
            if(hash==null){limited=true;continue}
            val previous=seen.putIfAbsent(hash,m.displayName)
            if(previous!=null)duplicate[uri]=previous
        }
        checked=true
    }
    ToolWindow("Shared files · ${uris.size}",close){
        fun editor(m:DocumentMeta?) = m!=null && m.displayName.substringAfterLast('.').lowercase() !in Attachment.previews+Attachment.images && DocumentKind.detect(m.displayName,m.mimeType)!=null
        val docs=unique.filter{editor(files[it]) && it !in duplicate}
        if(!checked) LinearProgressIndicator(Modifier.fillMaxWidth())
        else {
            val count=uris.size-unique.size+duplicate.size
            if(count>0)Text("$count duplicate(s) skipped in bulk opening",style=MaterialTheme.typography.bodySmall)
            if(limited)Text("Some files could not be compared within the preview limit.",style=MaterialTheme.typography.bodySmall)
            if(docs.isNotEmpty()) Button({open(docs)},Modifier.fillMaxWidth()){Text("Open ${docs.size} in tabs · ${uris.size-docs.size} skipped")}
        }
        LazyColumn {
            items(unique){ uri ->
                val m=files[uri]
                val suffix=m?.displayName?.substringAfterLast('.')?.lowercase()
                val supported=editor(m) || suffix in Attachment.previews || suffix in Attachment.images || m?.mimeType?.startsWith("image/")==true
                val kind=when {m==null->if(uri in files)"Request a new link" else "Checking…"; editor(m)->"Document"; supported->"Preview"; else->"Unsupported format"}
                ListItem(headlineContent={Text(m?.displayName ?: if(uri in files)"No access" else "Checking…")},
                    supportingContent={Text(buildString{
                        append(kind)
                        duplicate[uri]?.let{ append(" · Duplicate of $it") }
                        if(copies.getValue(uri)>1)append(" · Sent ${copies.getValue(uri)} times")
                    })},
                    trailingContent={if(supported)TextButton({open(listOf(uri))}){Text("Open")}})
            }
        }
    }
}

@Composable
internal fun NoteDialog(initial:String,close:()->Unit){
    var text by remember(initial){mutableStateOf(initial)}
    val owner=LocalContext.current
    val resolver=owner.contentResolver
    val scope=rememberCoroutineScope()
    var error by remember { mutableStateOf(false) }
    val save=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")){ uri->
        if(uri!=null)scope.launch {
            runCatching { withContext(Dispatchers.IO){checkNotNull(resolver.openOutputStream(uri,"wt")).bufferedWriter().use{it.write(text)}} }
                .onSuccess{savedFile(owner);close()}.onFailure{error=true}
        }
    }
    AlertDialog(onDismissRequest=close,title={Text("New note")},text={
        OutlinedTextField(text,{text=it},maxLines=12,isError=error,supportingText={if(error)Text("Save failed. Try another location.")})
    },confirmButton={Button({save.launch("Note.txt")}){Text("Save as…")}},dismissButton={TextButton(close){Text("Cancel")}})
}

@Composable
internal fun AttachmentProblem(reason:String,close:()->Unit,pick:()->Unit){
    AlertDialog(onDismissRequest=close,title={Text("Cannot open this file")},
        text={Text(reason)},confirmButton={TextButton(onClick=pick){Text("Choose another file")}},
        dismissButton={TextButton(onClick=close){Text("Close")}})
}
