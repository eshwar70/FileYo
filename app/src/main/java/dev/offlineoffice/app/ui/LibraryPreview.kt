// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import android.graphics.BitmapFactory
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.saveable.rememberSaveable
import dev.offlineoffice.app.doc.*
import java.io.File
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.offlineoffice.app.doc.PreviewBook
import dev.offlineoffice.app.doc.previewContents
import kotlinx.coroutines.*

@Composable
fun LibraryPreview(uri: Uri, name: String, privateMode:Boolean=false, close: () -> Unit) {
    val context = LocalContext.current
    var book by remember(uri) { mutableStateOf<PreviewBook?>(null) }
    var error by remember(uri) { mutableStateOf<String?>(null) }
    var index by remember(uri) { mutableIntStateOf(0) }
    var menu by remember(uri) { mutableStateOf(false) }
    val shelf=remember{context.getSharedPreferences("readerShelf",android.content.Context.MODE_PRIVATE)}
    val mark=remember(uri){ java.security.MessageDigest.getInstance("SHA-256").digest(uri.toString().toByteArray()).joinToString(""){"%02x".format(it)} }
    val isBook=!privateMode && name.substringAfterLast('.').lowercase() in setOf("epub","cbz")
    var saved by remember(uri){mutableIntStateOf(shelf.getInt(mark,-1))}
    var pending by rememberSaveable(uri){mutableIntStateOf(-1)}
    var destination by remember(uri){mutableStateOf<Uri?>(null)}
    var message by remember(uri){mutableStateOf("")}
    val folder=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()){result->
        destination=result
        if(result==null)pending=-1
    }
    LaunchedEffect(uri,book,destination){
        val target=destination ?: return@LaunchedEffect
        val part=book?.parts?.getOrNull(pending) ?: return@LaunchedEffect
        message="Saving…"
        try{
            withContext(Dispatchers.IO + NonCancellable){saveMember(context,uri,target,part)}
            message="Saved ${part.label.substringAfterLast('/')} in the selected folder."
        }catch(e:Exception){message=attachmentError(e)}
        finally{pending=-1;destination=null}
    }
    LaunchedEffect(uri) {
        try {
            book = withContext(Dispatchers.IO) {
                checkNotNull(context.contentResolver.openInputStream(uri)).use { previewContents(name,it) }
            }
            if(isBook && saved in book!!.parts.indices) index=saved
        } catch(e: CancellationException) { throw e }
        catch(e: Exception) { error = attachmentError(e) }
    }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().padding(16.dp)) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(name,Modifier.weight(1f),style=MaterialTheme.typography.titleLarge,maxLines=2,overflow=TextOverflow.Ellipsis)
                    TextButton(onClick=close) { Text("Close") }
                }
                val contents = book
                if (contents == null) {
                    error?.let { Text(it) } ?: LinearProgressIndicator(Modifier.fillMaxWidth())
                } else {
                    Text(contents.note,style=MaterialTheme.typography.labelMedium)
                    val part = contents.parts[index]
                    if (contents.parts.size>1) {
                        Box {
                            TextButton(onClick={menu=true}) { Text("Browse · ${part.label}",maxLines=2,overflow=TextOverflow.Ellipsis) }
                            DropdownMenu(expanded=menu,onDismissRequest={menu=false},modifier=Modifier.heightIn(max=360.dp)) {
                                contents.parts.forEachIndexed { i,p ->
                                    DropdownMenuItem(text={ Text(p.label,maxLines=2,overflow=TextOverflow.Ellipsis) },onClick={index=i;menu=false})
                                }
                            }
                        }
                    }
                    if(isBook)TextButton(onClick={
                        if(saved==index){saved=-1;shelf.edit().remove(mark).apply()}
                        else{saved=index;shelf.edit().putInt(mark,index).apply()}
                    }){Text(if(saved==index)"Remove bookmark" else "Bookmark here")}
                    if(part.member!=null || part.attached!=null){
                        TextButton(onClick={pending=index;folder.launch(null)},enabled=pending<0){
                            Text(if(part.attached!=null)"Save attachment to folder" else "Extract file to folder")
                        }
                    }
                    if(message.isNotEmpty())Text(message,style=MaterialTheme.typography.bodySmall)
                    HorizontalDivider()
                    key(index) {
                        val image = part.picture
                        val raster=part.raster
                        if(raster!=null){
                            val bitmap=remember(raster){android.graphics.Bitmap.createBitmap(raster.pixels,raster.width,raster.height,android.graphics.Bitmap.Config.ARGB_8888)}
                            Image(bitmap.asImageBitmap(),part.label,Modifier.weight(1f).fillMaxWidth())
                        }else if(part.drawing.isNotEmpty()){
                            val lines=part.drawing
                            val color=MaterialTheme.colorScheme.onSurface
                            val minX=lines.minOf{minOf(it.x1,it.x2)}
                            val minY=lines.minOf{minOf(it.y1,it.y2)}
                            val width=lines.maxOf{maxOf(it.x1,it.x2)}-minX
                            val height=lines.maxOf{maxOf(it.y1,it.y2)}-minY
                            Canvas(Modifier.weight(1f).fillMaxWidth().padding(12.dp)){
                                val scale=minOf(size.width/width.coerceAtLeast(1e-10f),size.height/height.coerceAtLeast(1e-10f))
                                fun point(x:Float,y:Float)=Offset(center.x+(x-minX-width/2)*scale,center.y-(y-minY-height/2)*scale)
                                for(line in lines)drawLine(color,point(line.x1,line.y1),point(line.x2,line.y2),1.dp.toPx())
                            }
                        } else if (image == null) {
                            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical=12.dp)) {
                                SelectionContainer { Text(part.text,style=MaterialTheme.typography.bodyMedium) }
                            }
                        } else {
                            val picture by produceState<android.graphics.Bitmap?>(null,image) {
                                value = withContext(Dispatchers.IO) {
                                    val options = BitmapFactory.Options().apply { inJustDecodeBounds=true }
                                    BitmapFactory.decodeByteArray(image,0,image.size,options)
                                    if (options.outWidth !in 1..24000 || options.outHeight !in 1..24000) null
                                    else {
                                        while (maxOf(options.outWidth,options.outHeight)/options.inSampleSize>2000) options.inSampleSize*=2
                                        options.inJustDecodeBounds=false
                                        BitmapFactory.decodeByteArray(image,0,image.size,options)
                                    }
                                }
                            }
                            val bitmap = picture
                            if (bitmap!=null) Image(bitmap.asImageBitmap(),part.label,Modifier.weight(1f).fillMaxWidth())
                            else Text("No image preview yet",Modifier.weight(1f))
                        }
                    }
                    if (contents.parts.size>1) Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,
                        verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
                        TextButton(onClick={index--},enabled=index>0){Text("Previous")}
                        Text("${index+1} / ${contents.parts.size}")
                        TextButton(onClick={index++},enabled=index<contents.parts.lastIndex){Text("Next")}
                    }
                }
            }
        }
    }
}

private fun saveMember(context:android.content.Context,source:Uri,tree:Uri,part:PreviewPart){
    val resolver=context.contentResolver
    require(safeArchivePath(part.label))
    val filename=DocumentKind.safeName(part.label.substringAfterLast('/'))
    val tmp=File.createTempFile("member-", ".tmp",context.cacheDir)
    try{
        val bytes=part.attached ?: checkNotNull(resolver.openInputStream(source)).use{
            extractMember(it,requireNotNull(part.member),part.label)
        }
        tmp.writeBytes(bytes)
        val parent=DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree))
        val mime=android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(filename.substringAfterLast('.').lowercase())
            ?: "application/octet-stream"
        val created=checkNotNull(DocumentsContract.createDocument(resolver,parent,mime,filename))
        require(created!=source)
        verifiedWrite(tmp,{resolver.openOutputStream(created,"wt")},{resolver.openInputStream(created)})
    }finally{tmp.delete()}
}
