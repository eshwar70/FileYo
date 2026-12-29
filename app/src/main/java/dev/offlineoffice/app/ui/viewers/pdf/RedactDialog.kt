// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui.viewers.pdf

import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.offlineoffice.app.session.PdfSession
import dev.offlineoffice.pdf.PdfDocument
import java.io.File
import kotlinx.coroutines.*

private suspend fun redactCopy(
    session:PdfSession, folder:File, revision:Int, edits:Map<Int,Cleanup>, gray:Boolean, progress:(String)->Unit
):File {
    val sizes=session.pageSizes
    val frames=mutableListOf<ExportPage>()
    val checks = mutableListOf<Pair<PixelBox,List<PixelBox>>>()
    for ((i,size) in sizes.withIndex()) {
        currentCoroutineContext().ensureActive()
        check(session.revision.value==revision) { "Page changed. Select the areas again." }
        val edit=edits[i] ?: Cleanup()
        if(edit.remove) continue
        progress("Preparing page ${i+1} of ${sizes.size}…")
        val width=(2400f*size.width/maxOf(size.width,size.height)).toInt()
        require(width>0 && size.height>0) { "Invalid page dimensions." }
        val frame=session.renderForExport(i,width)
        try {
            val w=frame.width
            val h=frame.height
            val area=edit.crop?.pixels(w,h,true) ?: PixelBox(0,0,w,h)
            val masks=edit.masks.map { it.pixels(w,h) }
            val stream=File(folder,"$i.raw")
            require(area.width>0 && area.height>0) { "Choose a larger crop on page ${i+1}." }
            writeMaskedPixels(stream.outputStream(),area,masks,gray) { row, colors ->
                frame.getPixels(colors,0,area.width,area.left,row,area.width,1)
            }
            checks.add(area to masks)
            frames += ExportPage(stream,area.width,area.height,emptyList(),
                size.width*area.width/w,size.height*area.height/h,true)
        } finally { frame.recycle() }
    }
    check(frames.isNotEmpty()) { "Keep at least one page." }
    val output=File(folder,"clean.pdf")
    val imageStarts = CompactPdf.write(frames,output)
    progress("Checking output…")
    ParcelFileDescriptor.open(output,ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
        PdfDocument.open(fd).use { checkDoc ->
            check(checkDoc.pageCount==frames.size)
            for (index in frames.indices) {
                currentCoroutineContext().ensureActive()
                progress("Verifying page ${index+1} of ${frames.size}…")
                val (area,masks) = checks[index]
                output.inputStream().use { source ->
                    source.channel.position(imageStarts[index])
                    verifyMaskedPixels(source,area,masks)
                }
                if(masks.isNotEmpty()){
                    val decoded=Bitmap.createBitmap(area.width,area.height,Bitmap.Config.ARGB_8888)
                    try{
                        checkDoc.render(index,decoded)
                        verifyMaskInteriors(area,masks){y,row->
                            decoded.getPixels(row,0,area.width,0,y,area.width,1)
                        }
                    }finally{decoded.recycle()}
                }
                check(checkDoc.pageText(index).isBlank() && checkDoc.formFields(index).isEmpty() && checkDoc.highlights(index).isEmpty()) {
                    "Found unexpected text. Copy blocked."
                }
            }
        }
    }
    check(session.revision.value==revision) { "Document changed. Review the pages again." }
    return output
}

@Composable
internal fun RedactDialog(state:PdfViewerState, dismiss:()->Unit) {
    val session=state.session
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val revision=remember { session.revision.value }
    val count=remember { session.pageSizes.size }
    var page by remember { mutableIntStateOf(session.currentPage.coerceIn(0,count-1)) }
    val edits=remember { mutableStateMapOf<Int,Cleanup>() }
    val edit=edits[page] ?: Cleanup()
    var crop by remember { mutableStateOf(false) }
    var gray by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var consent by remember {mutableStateOf(false)}
    var confirm by remember { mutableStateOf(false) }
    val active=page
    val source by produceState<Pair<Int,Bitmap>?>(null,active) {
        value=null
        try {
            val size=session.pageSizes[active]
            val maxDim=maxOf(size.width,size.height)
            val width=if(maxDim>0f) (1200f*size.width/maxDim).toInt() else 0
            if(width>0 && size.height>0f) value=active to session.renderForExport(active,width)
            else error="Invalid page dimensions."
        } catch(e:CancellationException) { throw e }
        catch (_:Exception) { error="Cannot load this preview." }
    }
    DisposableEffect(source) {
        val current = source?.second
        onDispose { current?.recycle() }
    }
    fun save() {
        val changes=edits.toMap()
        status="Preparing…"
        error=null
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val dir=java.nio.file.Files.createTempDirectory(context.cacheDir.toPath(),"clean-").toFile()
                    try {
                        val copy=redactCopy(session,dir,revision,changes,gray) { status=it }
                        currentCoroutineContext().ensureActive()
                        publishPdf(context,copy,"Clean-copy.pdf")
                    } finally { dir.deleteRecursively() }
                }
                dev.offlineoffice.app.ui.savedFile(context)
                state.showMessage("New copy saved in Downloads/FileYo")
                dismiss()
            } catch(e:CancellationException) { throw e }
            catch(e:Exception) { error=e.message ?: "Could not save the copy." }
            finally { status=null }
        }
    }
    AlertDialog(
        onDismissRequest={ if(status==null) dismiss() },
        title={Text("Redact & clean")},
        text={
            Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                when {
                    status!=null -> { Text(status.orEmpty()); LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    confirm -> {
                        Text("Check that the entire sensitive area is covered. Only pixels inside a crop are kept.")
                        edits.toSortedMap().forEach { (n, selection) ->
                            val detail = when {
                                selection.remove -> "removed"
                                selection.crop != null -> "cropped · ${selection.masks.size} boxes"
                                selection.masks.isNotEmpty() -> "${selection.masks.size} boxes"
                                else -> null
                            }
                            if(detail!=null) TextButton(onClick={page=n;confirm=false}) { Text("Check page ${n+1} · $detail") }
                        }
                        Text("${edits.values.filterNot { it.remove }.sumOf { it.masks.size }} black boxes · ${edits.values.count { it.remove }} removed pages")
                        if(session.passwordProtected)Row(verticalAlignment=Alignment.CenterVertically){
                            Checkbox(consent,{consent=it})
                            Text("I agree to create an unencrypted copy.")
                        }
                        Text("Saves a new image-only PDF in Downloads/FileYo. The copy has no password, selectable text, interactive forms or certificate signatures. The original stays unchanged.")
                    }
                    else -> {
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            TextButton(onClick={page--},enabled=page>0) { Text("Previous") }
                            Text("${page+1} / $count",Modifier.weight(1f))
                            TextButton(onClick={page++},enabled=page<count-1) { Text("Next") }
                        }
                        if(!edit.remove) {
                            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                FilterChip(!crop,{crop=false},{Text("Black out")})
                                FilterChip(crop,{crop=true},{Text("Crop")})
                            }
                            Text(if(crop) "Drag to keep the area inside the green outline." else "Drag to cover all sensitive pixels, including the edges.",style=MaterialTheme.typography.bodySmall)
                            source?.takeIf { it.first==active }?.second?.let { bitmap ->
                                MaskCanvas(bitmap,edit,crop) { box ->
                                    edits[active] = if(crop) edit.copy(crop=box) else edit.copy(masks=edit.masks+box)
                                }
                            } ?: LinearProgressIndicator(Modifier.fillMaxWidth())
                            Row {
                                TextButton(enabled=edit.masks.isNotEmpty(),onClick={ edits[active]=edit.copy(masks=edit.masks.dropLast(1)) }) { Text("Undo box") }
                                TextButton(enabled=edit.crop!=null,onClick={ edits[active]=edit.copy(crop=null) }) { Text("Reset crop") }
                            }
                        }
                        if(count>1) Row(verticalAlignment=Alignment.CenterVertically) {
                            Checkbox(edit.remove,{ edits[active]=edit.copy(remove=it) })
                            Text("Remove this page")
                        }
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            Checkbox(gray,{gray=it})
                            Text("Grayscale all pages")
                        }
                    }
                }
                error?.let { Text(it,color=MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton={TextButton(onClick={if(confirm) save() else confirm=true},enabled=status==null && (!confirm || !session.passwordProtected || consent) && edits.values.count { it.remove }<count) {
            Text(if(confirm) "Save copy" else "Review")
        }},
        dismissButton={TextButton(onClick={if(confirm) confirm=false else dismiss()},enabled=status==null) { Text(if(confirm) "Back" else "Cancel") }}
    )
}

@Composable
internal fun MaskCanvas(bitmap: Bitmap, edit:Cleanup, crop:Boolean, form:Boolean=false, apply:(Mask)->Unit) {
    val image=remember(bitmap) { bitmap.asImageBitmap() }
    val commit by rememberUpdatedState(apply)
    var draft by remember(bitmap,crop) { mutableStateOf<Mask?>(null) }
    Canvas(Modifier.heightIn(max=310.dp).aspectRatio(bitmap.width.toFloat()/bitmap.height)
        .pointerInput(bitmap,crop) {
            awaitEachGesture {
                val down=awaitFirstDown()
                down.consume()
                val start=down.position
                draft=null
                while(true) {
                    val change=awaitPointerEvent().changes.firstOrNull { it.id==down.id } ?: break
                    if(change.isConsumed) break
                    val end=change.position
                    change.consume()
                    val l=(minOf(start.x,end.x)/size.width).coerceIn(0f,1f)
                    val t=(minOf(start.y,end.y)/size.height).coerceIn(0f,1f)
                    val r=(maxOf(start.x,end.x)/size.width).coerceIn(0f,1f)
                    val b=(maxOf(start.y,end.y)/size.height).coerceIn(0f,1f)
                    draft=if(r-l>.004f && b-t>.004f) Mask(l,t,r,b) else null
                    if(!change.pressed) { draft?.let(commit); break }
                }
                draft=null
            }
        }) {
        drawImage(image,dstSize=IntSize(size.width.toInt(),size.height.toInt()))
        fun origin(m:Mask)=Offset(m.x*size.width,m.y*size.height)
        fun extent(m:Mask)=Size((m.x2-m.x)*size.width,(m.y2-m.y)*size.height)
        for(box in edit.masks) drawRect(if(form) Color(0x88008866) else Color.Black,origin(box),extent(box))
        edit.crop?.let { drawRect(Color(0xff008866),origin(it),extent(it),style=Stroke(5f)) }
        draft?.let { drawRect(if(crop) Color(0x66008866) else Color.Black,origin(it),extent(it)) }
    }
}
