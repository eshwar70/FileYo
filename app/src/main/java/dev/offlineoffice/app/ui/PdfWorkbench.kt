// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.offlineoffice.app.doc.FileAccess
import dev.offlineoffice.app.ui.viewers.pdf.publishPdf
import dev.offlineoffice.app.ui.viewers.pdf.PageAuditDialog
import dev.offlineoffice.app.ui.viewers.pdf.findPageFlags
import dev.offlineoffice.pdf.PdfDocument
import dev.offlineoffice.pdf.PdfOpenException
import java.io.File
import kotlinx.coroutines.*
import android.graphics.pdf.PdfDocument as Sheets

private data class PdfInput(val uri: Uri,val name: String)
private data class PdfOutput(val folder: File,val files: List<File>,val sample: Bitmap,val groups:String)
private fun File.readPdf() = ParcelFileDescriptor.open(this,ParcelFileDescriptor.MODE_READ_ONLY).use { PdfDocument.open(it) }

internal fun sheetFooter(text:String,page:Int,total:Int,number:Boolean,style:Int):String {
    val n=when(style) {
        1 -> "Page $page"
        2 -> page.toString()
        3 -> "Page $page of $total"
        else -> "$page / $total"
    }
    return listOf(text.trim(), if(number)n else "").filter { it.isNotEmpty() }.joinToString("   ")
}

internal data class LabelStyle(val top:Int=1,val bottom:Int=1,val size:Int=10,val inset:Int=18,
    val ink:Int=0xff444444.toInt(),val skipCover:Boolean=false,val start:Int=1) {
    init { require(top in 0..2 && bottom in 0..2 && size in 7..18 && inset in 12..56 && start in 1..9999) }
    fun x(paper:Float,width:Float,align:Int):Float {
        val margin=minOf(inset.toFloat(),paper*.05f)
        return when(align) { 0->margin;2->paper-margin-width;else->(paper-width)/2f }.coerceAtLeast(0f)
    }
    fun number(index:Int)=start+index-(if(skipCover)1 else 0)
}

private fun PdfDocument.stamp(header: String, footer: String, watermark: String, numbers: Boolean, numberStyle:Int,style:LabelStyle) {
    for (index in 0 until pageCount) {
        val page = pageSize(index)
        fun label(text: String, y: Float, maxSize: Float, color: Int,alignment:Int=1) {
            val size = minOf(maxSize, page.width * .9f / text.length)
            val width = Paint().apply { textSize = size }.measureText(text)
            check(insertText(index,text,style.x(page.width,width,alignment),y,size,color)) { "Could not label page ${index+1}." }
        }
        if (watermark.isNotBlank()) label(watermark,page.height*.5f,52f,0x50777777)
        if (index==0 && style.skipCover) continue
        val baseline=minOf(maxOf(style.inset.toFloat(),style.size+2f),page.height*.25f)
        if (header.isNotBlank()) label(header,baseline,style.size.toFloat(),style.ink,style.top)
        val bottom=sheetFooter(footer,style.number(index),style.number(pageCount-1),numbers,numberStyle)
        if (bottom.isNotEmpty()) label(bottom,page.height-minOf(style.inset.toFloat(),page.height*.25f),style.size.toFloat(),style.ink,style.bottom)
    }
}

@Composable private fun LabelOptions(style:LabelStyle,change:(LabelStyle)->Unit){
    @Composable fun alignment(name:String,value:Int,set:(Int)->Unit){
        Text(name,style=MaterialTheme.typography.labelMedium)
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
            listOf("Left","Center","Right").forEachIndexed { i,s -> FilterChip(value==i,{set(i)},label={Text(s)}) }
        }
    }
    alignment("Header alignment",style.top){change(style.copy(top=it))}
    alignment("Footer alignment",style.bottom){change(style.copy(bottom=it))}
    Text("Size ${style.size} pt · Edge inset ${style.inset} pt")
    Slider(style.size.toFloat(),{change(style.copy(size=it.toInt()))},valueRange=7f..18f,steps=10)
    Slider(style.inset.toFloat(),{change(style.copy(inset=it.toInt()))},valueRange=12f..56f,steps=10)
    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
        for((name,ink) in listOf("Gray" to 0xff444444.toInt(),"Black" to Color.BLACK,"Navy" to 0xff15345a.toInt(),"Mint" to 0xff006756.toInt())){
            FilterChip(style.ink==ink,{change(style.copy(ink=ink))},label={Text(name)})
        }
    }
    Row(verticalAlignment=Alignment.CenterVertically) {
        Checkbox(style.skipCover,{change(style.copy(skipCover=it))})
        Text("Skip cover labels")
    }
    var start by remember { mutableStateOf(style.start.toString()) }
    OutlinedTextField(start,{s->
        start=s.filter{it in '0'..'9'}.take(4)
        change(style.copy(start=start.toIntOrNull()?.coerceAtLeast(1) ?: 1))
    },label={Text("First number · default 1")},singleLine=true)
}

private fun PdfDocument.thumbnail(index: Int, edge:Int): Bitmap {
    val size = pageSize(index)
    val scale = edge / maxOf(size.width,size.height)
    val image = Bitmap.createBitmap((size.width*scale).toInt().coerceAtLeast(1),(size.height*scale).toInt().coerceAtLeast(1),Bitmap.Config.ARGB_8888)
    render(index,image)
    return image
}

// Handouts use bounded image tiles instead of retaining the full-resolution source pages.
private suspend fun PdfDocument.handout(selection:List<Int>, perSheet:Int, out:File) {
    val sheets = Sheets()
    try {
        val columns = if(perSheet==2) 1 else 2
        val cellWidth = 559f/columns
        val cellHeight = 806f/(perSheet/columns)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        for ((i,pages) in selection.chunked(perSheet).withIndex()) {
            val page = sheets.startPage(Sheets.PageInfo.Builder(595,842,i+1).create())
            try {
                for((cell,index) in pages.withIndex()) {
                    currentCoroutineContext().ensureActive()
                    val bitmap = thumbnail(index,if(columns==1) 1100 else 700)
                    try {
                        val ratio = minOf((cellWidth-10)/bitmap.width,(cellHeight-10)/bitmap.height)
                        val w = bitmap.width * ratio
                        val h = bitmap.height * ratio
                        val x = 18+(cell%columns)*cellWidth+(cellWidth-w)/2
                        val y = 18+(cell/columns)*cellHeight+(cellHeight-h)/2
                        page.canvas.drawBitmap(bitmap,null,RectF(x,y,x+w,y+h),paint)
                    } finally { bitmap.recycle() }
                }
            } finally { sheets.finishPage(page) }
        }
        out.outputStream().use { sheets.writeTo(it) }
    } finally { sheets.close() }
}

private suspend fun composeCopies(
    context: Context, folder: File, sources:List<PdfInput>, ranges:String, perSheet:Int,
    header:String, footer:String, watermark:String, numbers:Boolean, numberStyle:Int, style:LabelStyle, progress:(String)->Unit
):PdfOutput {
    require((header+footer+watermark).all { it.code in 32..126 }) { "Labels support basic Latin characters only." }
    val inputs = sources.mapIndexed { i, source ->
        currentCoroutineContext().ensureActive()
        progress("Opening ${i+1} of ${sources.size}…")
        val local = File(folder,"input$i.pdf")
        checkNotNull(context.contentResolver.openInputStream(source.uri)).use { input ->
            local.outputStream().use { input.copyTo(it) }
        }
        local
    }
    var summary=""
    val files = inputs.first().readPdf().use { merged ->
        for (source in inputs.drop(1)) {
            currentCoroutineContext().ensureActive()
            ParcelFileDescriptor.open(source,ParcelFileDescriptor.MODE_READ_ONLY).use {
                check(merged.importPages(it,merged.pageCount)>0)
            }
        }
        val groups = if(ranges=="@bookmarks" && inputs.size==1) {
            bookmarkGroups(inputs.single(),merged.pageCount).also { parts ->
                summary=parts.joinToString(" · ") { "${it.first()+1}–${it.last()+1}" }
            }
        } else parsePageGroups(ranges,merged.pageCount)
        groups.mapIndexed { i, group ->
            currentCoroutineContext().ensureActive()
            progress("Preparing ${i+1} of ${groups.size}…")
            val unmarked = File(folder,"part.pdf")
            val result = File(folder,"FileYo-${i+1}.pdf")
            val marked = numbers || header.isNotBlank() || footer.isNotBlank() || watermark.isNotBlank()
            val target = if(marked) unmarked else result
            if(perSheet==1) merged.extractPages(group,target) else merged.handout(group,perSheet,target)
            if(marked) {
                target.readPdf().use { copy ->
                    copy.stamp(header,footer,watermark,numbers,numberStyle,style)
                    copy.saveTo(result,false)
                }
                target.delete()
            }
            result.readPdf().use { check(it.pageCount==(group.size+perSheet-1)/perSheet) { "Page verification failed." } }
            result
        }
    }
    inputs.forEach { it.delete() }
    return PdfOutput(folder,files,files.first().readPdf().use { it.thumbnail(0,1024) },summary)
}

@Composable
fun PdfWorkbench(close:()->Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var inputs by remember { mutableStateOf(emptyList<PdfInput>()) }
    var extract by remember(inputs) { mutableStateOf(false) }
    var review by remember(inputs) { mutableStateOf(false) }
    var splitBookmarks by remember { mutableStateOf(false) }
    var ranges by remember { mutableStateOf("") }
    var header by remember { mutableStateOf("") }
    var footer by remember { mutableStateOf("") }
    var labelStyle by remember { mutableStateOf(LabelStyle()) }
    var numberStyle by remember { mutableIntStateOf(0) }
    var watermark by remember { mutableStateOf("") }
    var numbers by remember { mutableStateOf(false) }
    var perSheet by remember { mutableIntStateOf(1) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var output by remember { mutableStateOf<PdfOutput?>(null) }
    var worker by remember { mutableStateOf<Job?>(null) }
    var saving by remember { mutableStateOf(false) }
    var saved by remember { mutableIntStateOf(0) }
    DisposableEffect(output) {
        val current = output
        onDispose { current?.folder?.deleteRecursively() }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            busy = "Adding PDFs…"
            worker = scope.launch {
                try {
                    val added = uris.distinct().filterNot { uri -> inputs.any { it.uri==uri } }
                    require(inputs.size+added.size <= 50) { "Choose up to 50 PDFs at a time." }
                    inputs = inputs + added.map { PdfInput(it,FileAccess(context).meta(it).displayName) }
                    status = null
                } catch(e: CancellationException) { throw e }
                catch(e: Exception) { status=e.message ?: "Cannot read the selection." }
                finally { busy=null }
            }
        }
    }
    fun prepareOrSave() {
        val staged = output
        saving = staged!=null
        status=null
        busy="Preparing…"
        worker=scope.launch {
            var folder: File? = null
            try {
                if(staged==null) {
                    output = withContext(Dispatchers.IO) {
                        val dir = java.nio.file.Files.createTempDirectory(context.cacheDir.toPath(),"pdf-tools-").toFile()
                        folder=dir
                        composeCopies(context,dir,inputs,if(splitBookmarks && inputs.size==1) "@bookmarks" else ranges,perSheet,header,footer,watermark,numbers,numberStyle,labelStyle) { busy=it }
                    }
                    saved=0
                    folder=null
                } else {
                    while(saved < staged.files.size) {
                        val file=staged.files[saved]
                        busy="Saving ${saved+1} of ${staged.files.size}…"
                        withContext(Dispatchers.IO) { publishPdf(context,file,file.name) }
                        saved++
                    }
                    if(saved>0)savedFile(context)
                    android.widget.Toast.makeText(context,"Saved $saved PDF(s) to Downloads/FileYo",android.widget.Toast.LENGTH_LONG).show()
                    close()
                }
            } catch(e: CancellationException) { throw e }
            catch(e: PdfOpenException) { status = "Choose a readable PDF without a password." }
            catch(e: Exception) { status = if(saving) "$saved saved. Retry to resume." else e.message ?: "Could not prepare copies." }
            finally { folder?.deleteRecursively(); busy=null; saving=false }
        }
    }
    AlertDialog(
        onDismissRequest={ if(busy==null) close() },
        title={Text("PDF tools")},
        text={
            Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                val result=output
                when {
                    busy!=null -> { Text(busy.orEmpty()); LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    result!=null -> {
                        Text("${result.files.size} PDF(s) · first sheet")
                        if(result.groups.isNotEmpty()) Text("Review page ranges before saving · ${result.groups}")
                        Image(result.sample.asImageBitmap(),"Preview",Modifier.fillMaxWidth().heightIn(max=280.dp))
                        Text("New copies will go to Downloads/FileYo. Check form values and labels before sharing.")
                        if(saved==0) TextButton(onClick={ output=null; status=null }) { Text("Adjust") }
                    }
                    else -> {
                        Text("Combine PDFs in order, split by range or create handouts. Copies may lose signatures, protection, links or form behavior.",style=MaterialTheme.typography.bodySmall)
                        OutlinedButton(onClick={ picker.launch(arrayOf("application/pdf")) }) { Text("Add PDFs") }
                        for ((i,file) in inputs.withIndex()) {
                            Row(verticalAlignment=Alignment.CenterVertically) {
                                Text("${i+1}. ${file.name}",Modifier.weight(1f))
                                if (i>0) TextButton(onClick={ inputs=inputs.toMutableList().apply { add(i-1,removeAt(i)) } }) { Text("Up") }
                                TextButton(onClick={ inputs=inputs-file }) { Text("Remove") }
                            }
                        }
                        if(inputs.isNotEmpty()) {
                            if(inputs.size==1) {
                                TextButton({ review=true }) { Text("Find blank and duplicate pages") }
                                TextButton({ extract=true }) { Text("Extract original JPEGs") }
                                if(extract) AlertDialog(
                                    onDismissRequest={ extract=false },
                                    title={ Text("Save original JPEGs as ZIP?") },
                                    text={ Text("Images may contain hidden or cropped content and location metadata. Review before sharing. Supports direct JPEGs in classic PDFs up to 16 MiB. Other formats are skipped. Saves to Downloads/FileYo.") },
                                    dismissButton={ TextButton({ extract=false }) { Text("Cancel") } },
                                    confirmButton={ TextButton({
                                        val uri=inputs.single().uri
                                        extract=false
                                        busy="Extracting JPEGs…"
                                        status=null
                                        saving=true
                                        worker=scope.launch {
                                            try {
                                                val count=withContext(Dispatchers.IO) {
                                                    val temp=File.createTempFile("images-", ".zip",context.cacheDir)
                                                    try {
                                                        checkNotNull(context.contentResolver.openFileDescriptor(uri,"r")).use {
                                                            PdfDocument.open(it).use { pdf -> require(pdf.pageCount>0) }
                                                        }
                                                        val n=checkNotNull(context.contentResolver.openInputStream(uri)).use {
                                                            extractJpegs(it,temp)
                                                        }
                                                        currentCoroutineContext().ensureActive()
                                                        dev.offlineoffice.app.ui.viewers.pdf.publishVerified(context,temp,"Images.zip","application/zip")
                                                        n
                                                    } finally { temp.delete() }
                                                }
                                                savedFile(context)
                                                android.widget.Toast.makeText(context,"$count JPEG(s) saved in Downloads/FileYo",android.widget.Toast.LENGTH_LONG).show()
                                                close()
                                            } catch(e:CancellationException) { throw e }
                                            catch(e:Exception) { status=e.message ?: "Unable to extract images." }
                                            finally { busy=null; saving=false }
                                        }
                                    }) { Text("Save ZIP") } }
                                )
                                if(review) {
                                    val uri=inputs.single().uri
                                    PageAuditDialog(close={review=false}) { progress ->
                                        checkNotNull(context.contentResolver.openFileDescriptor(uri,"r")).use { fd ->
                                            PdfDocument.open(fd).use { pdf ->
                                                findPageFlags(pdf.pageCount,{pdf.pageSize(it)},progress) { i,w,h ->
                                                    Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888).also { pdf.render(i,it) }
                                                }
                                            }
                                        }
                                    }
                                }
                                Row(verticalAlignment=Alignment.CenterVertically) {
                                    Checkbox(splitBookmarks,{splitBookmarks=it})
                                    Text("Split at top-level bookmarks")
                                }
                                if(splitBookmarks) Text("For explicit page bookmarks in classic PDFs up to 16 MiB. Review ranges before saving.",style=MaterialTheme.typography.bodySmall)
                            }
                            if(!splitBookmarks || inputs.size!=1) OutlinedTextField(ranges,{ranges=it.take(2048)},label={Text("Pages · blank for all")},singleLine=true,
                                supportingText={Text("Use 1-3,5 for one copy or 1-3;4-6 for two. Page numbers follow the combined order.")})
                            Text("Pages per sheet")
                            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                for(n in listOf(1,2,4,6)) FilterChip(selected=perSheet==n,onClick={perSheet=n},label={Text(n.toString())})
                            }
                            if(perSheet>1) Text("Image-only A4 handouts. Text cannot be selected.",style=MaterialTheme.typography.bodySmall)
                            Row(verticalAlignment=Alignment.CenterVertically) {
                                Checkbox(numbers,{numbers=it})
                                Text("Number sheets")
                            }
                            if(numbers) Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                                listOf("1 / 5","Page 1","1","Page 1 of 5").forEachIndexed { i,label ->
                                    FilterChip(selected=numberStyle==i,onClick={numberStyle=i},label={Text(label)})
                                }
                            }
                            OutlinedTextField(footer,{footer=it.take(90)},label={Text("Footer (optional)")},singleLine=true)
                            OutlinedTextField(header,{header=it.take(90)},label={Text("Header (optional)")},singleLine=true)
                            if(numbers || header.isNotBlank() || footer.isNotBlank()) LabelOptions(labelStyle){labelStyle=it}
                            OutlinedTextField(watermark,{watermark=it.take(42)},label={Text("Watermark (optional)")},singleLine=true)
                        }
                    }
                }
                status?.let { Text(it,color=MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton={TextButton(enabled=inputs.isNotEmpty() && busy==null,onClick={prepareOrSave()}) {
            Text(if(output==null) "Preview" else if(saved>0) "Resume" else "Save copies")
        }},
        dismissButton={TextButton(enabled=!saving,onClick={if(busy!=null)worker?.cancel() else close()}) { Text("Cancel") }}
    )
}
