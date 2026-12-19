// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui.viewers.pdf

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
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
import dev.offlineoffice.app.session.PdfSession
import dev.offlineoffice.app.session.recognize
import kotlinx.coroutines.*
import java.io.File
import android.os.ParcelFileDescriptor
import dev.offlineoffice.pdf.PdfDocument
import java.util.Locale
import kotlin.math.roundToInt

private data class CompactResult(val file: File, val preview: Bitmap, val revision: Int, val words: Int, val exact:Boolean, val lowest:Long)
private fun mb(bytes: Long) = String.format(Locale.US, "%.2f MB", bytes / 1e6)

/** Repack incremental revisions using the PDF engine without rasterizing or running OCR. */
private suspend fun compactObjects(session:PdfSession,dir:File,page:Int,progress:(String)->Unit):CompactResult {
    val revision=session.revision.value
    fun current()=check(revision==session.revision.value && !session.prefersSaveAsNew && session.marks.value.isEmpty()){
        "Use an unsigned, unprotected document with no pending edits."
    }
    current()
    check(dir.usableSpace>session.sourceBytes*3+16_777_216L){"Not enough storage to verify a copy."}
    val source=File(dir,"input.pdf")
    val target=File(dir,"compact.pdf")
    fun open(file:File)=ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY).use { PdfDocument.open(it) }
    progress("Repacking PDF objects…")
    session.writeTo(source)
    val preview=open(source).use { original ->
        check(original.pageCount==session.pageSizes.size){"Cannot safely repack this PDF."}
        original.saveTo(target,false)
        open(target).use { copy ->
            check(copy.pageCount==original.pageCount && copy.formType==original.formType){"Form structure changed. Copy blocked."}
            for(index in 0 until original.pageCount){
                currentCoroutineContext().ensureActive()
                current()
                progress("Verifying page ${index+1} of ${copy.pageCount}…")
                check(copy.pageSize(index)==original.pageSize(index) &&
                    copy.pageText(index)==original.pageText(index) &&
                    copy.formFields(index)==original.formFields(index) &&
                    copy.highlights(index)==original.highlights(index)){"Page ${index+1} changed. Copy blocked."}
            }
            val size=copy.pageSize(page)
            val ratio=1600f/maxOf(size.width,size.height)
            Bitmap.createBitmap((size.width*ratio).roundToInt().coerceAtLeast(1),
                (size.height*ratio).roundToInt().coerceAtLeast(1),Bitmap.Config.ARGB_8888).also { copy.render(page,it) }
        }
    }
    source.delete()
    current()
    return CompactResult(target,preview,revision,0,false,target.length())
}

private suspend fun prepareCopy(
    session: PdfSession, dir: File, limit: Long, searchable: Boolean, lossless: Boolean, page: Int,
    progress: (String) -> Unit,
): CompactResult {
    val revision = session.revision.value
    check(session.marks.value.isEmpty()) { "Finish pending marks before exporting." }
    val sizes = session.pageSizes
    val target = File(dir, "copy.pdf")
    val photos = mutableListOf<ExportPage>()
    val bytesPerPage = limit / sizes.size
    val preserved=if(searchable && lossless && revision==0 && !session.passwordProtected)
        session.originalImages?.let{exactImages(it,dir,sizes.size)} else null
    var lowest=Long.MAX_VALUE
    var scale = 1.0
    var counted = 0
    for (attempt in 0..(if(lossless) 0 else 3)) {
        photos.clear()
        counted = 0
        for ((i, size) in sizes.withIndex()) {
            currentCoroutineContext().ensureActive()
            check(session.revision.value == revision) { "Document changed. Start again." }
            progress("Page ${i+1} of ${sizes.size} · pass ${attempt+1}")
            val longSide = if(lossless) 2400 else ((kotlin.math.sqrt(bytesPerPage.toDouble() * 18) * scale).roundToInt()).coerceIn(720, 2400)
            val w = (longSide * size.width / maxOf(size.width, size.height)).toInt()
            require(w > 0 && size.height > 0) { "Invalid page dimensions" }
            val bitmap = session.renderForExport(i,w)
            try {
                val jpeg = File(dir, "$i.jpg")
                if(preserved!=null) Unit else if (lossless) {
                    val area=PixelBox(0,0,bitmap.width,bitmap.height)
                    writeMaskedPixels(jpeg.outputStream(),area,emptyList(),false) { y,row ->
                        bitmap.getPixels(row,0,bitmap.width,0,y,bitmap.width,1)
                    }
                } else jpeg.outputStream().buffered().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG,88-12*attempt,it)) }
                val words = if (!searchable) emptyList() else recognize(bitmap).textBlocks.flatMap { it.lines }
                    .flatMap { it.elements }.mapNotNull { word ->
                        word.boundingBox?.let { b -> ExportWord(word.text,b.left,b.top,b.right,b.bottom) }
                    }
                counted += words.size
                val exact=preserved?.get(i)
                if(exact!=null) {
                    fun x(v:Int)=(v*exact.width.toDouble()/bitmap.width).roundToInt()
                    fun y(v:Int)=(v*exact.height.toDouble()/bitmap.height).roundToInt()
                    photos+=exact.copy(words=words.map{ExportWord(it.text,x(it.left),y(it.top),x(it.right),y(it.bottom))})
                }else photos += ExportPage(jpeg,bitmap.width,bitmap.height,words,size.width,size.height,searchableRaster=lossless)
            } finally { bitmap.recycle() }
        }
        currentCoroutineContext().ensureActive()
        CompactPdf.write(photos,target)
        lowest=minOf(lowest,target.length())
        if (target.length() <= limit) break
        scale *= kotlin.math.sqrt(limit.toDouble()/target.length()) * .95
    }
    check(session.revision.value==revision) { "Document changed. Prepare a new copy." }
    val preview = android.os.ParcelFileDescriptor.open(target,android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
        dev.offlineoffice.pdf.PdfDocument.open(fd).use { pdf ->
            check(pdf.pageCount==sizes.size) { "Page count mismatch. Copy blocked." }
            val sample = photos[page]
            val factor=minOf(1f,1800f/maxOf(sample.width,sample.height))
            Bitmap.createBitmap((sample.width*factor).roundToInt().coerceAtLeast(1),(sample.height*factor).roundToInt().coerceAtLeast(1),Bitmap.Config.ARGB_8888).also { pdf.render(page,it) }
        }
    }
    photos.forEach { it.image.delete() }
    return CompactResult(target,preview,revision,counted,preserved!=null,lowest)
}

// A new pending entry guarantees that no existing document can be replaced by the flattened copy.
private fun publish(context: Context, session: PdfSession, prepared: CompactResult) {
    check(prepared.revision == session.revision.value) { "Document changed. Prepare a new copy." }
    publishPdf(context,prepared.file,session.documentName.substringBeforeLast('.').take(65)+"-compact.pdf")
}

internal fun publishPdf(context: Context, file: File, name: String) =
    publishVerified(context,file,name,"application/pdf")

internal fun publishVerified(context: Context, file: File, name: String, mime:String) {
    val resolver = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, name)
        put(MediaStore.MediaColumns.MIME_TYPE, mime)
        put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS+"/FileYo")
        put(MediaStore.MediaColumns.IS_PENDING,1)
    }
    val uri = checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,values))
    try {
        dev.offlineoffice.app.doc.verifiedWrite(file,
            { resolver.openOutputStream(uri,"wt") }, { resolver.openInputStream(uri) })
        check(resolver.update(uri,ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING,0) },null,null)==1)
    } catch (e: Exception) {
        runCatching { resolver.delete(uri,null,null) }
        throw e
    }
}

@Composable
internal fun CompactDialog(state: PdfViewerState, flatten:Boolean, dismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val session = state.session
    var goal by remember { mutableIntStateOf(2) }
    var searchable by remember { mutableStateOf(false) }
    var interactive by remember { mutableStateOf(!flatten && !session.prefersSaveAsNew) }
    var lossless by remember { mutableStateOf(flatten) }
    var result by remember { mutableStateOf<CompactResult?>(null) }
    var progress by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var worker by remember { mutableStateOf<Job?>(null) }
    var consent by remember{mutableStateOf(false)}
    var saving by remember { mutableStateOf(false) }
    val page = remember { session.currentPage.coerceIn(session.pageSizes.indices) }
    DisposableEffect(result) {
        val previous = result
        onDispose { previous?.file?.parentFile?.deleteRecursively() }
    }
    fun run() {
        val prior = result
        saving = prior != null
        progress = if (saving) "Saving copy…" else "Preparing preview…"
        error = null
        worker = scope.launch {
            var folder: File? = null
            try {
                if (prior == null) {
                    result = withContext(Dispatchers.IO) {
                        val dir = java.nio.file.Files.createTempDirectory(context.cacheDir.toPath(),"compact-").toFile()
                        folder = dir
                        if(interactive) compactObjects(session,dir,page){ progress=it }
                        else prepareCopy(session,dir,goal*1000000L,searchable,lossless,page) { progress = it }
                    }
                    folder = null
                } else {
                    withContext(Dispatchers.IO) { publish(context,session,prior) }
                    dev.offlineoffice.app.ui.savedFile(context)
                    state.showMessage("Saved a copy in Downloads/FileYo")
                    dismiss()
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.message ?: "Could not create this copy." }
            finally { folder?.deleteRecursively(); progress = null; saving = false }
        }
    }
    AlertDialog(
        onDismissRequest = { if (progress==null) dismiss() },
        title = { Text("Compress or flatten") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                if(!session.prefersSaveAsNew && result==null && progress==null) Row(verticalAlignment=Alignment.CenterVertically){
                    Checkbox(interactive,{interactive=it})
                    Text("Keep interactive objects")
                }
                if(interactive) Text("Repack without flattening. Checks text, fields, highlights and page sizes. Savings depend on prior revisions. Review links and complex features before sharing.",style=MaterialTheme.typography.bodySmall)
                else Text("Creates an unprotected image PDF in Downloads/FileYo. Forms, links, original text and signatures lose their functionality. Check fine print before sharing.",style=MaterialTheme.typography.bodySmall)
                val prepared = result
                when {
                    progress != null -> { Text(progress.orEmpty()); LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    prepared == null && interactive -> Unit
                    prepared == null -> {
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            Checkbox(lossless,{lossless=it})
                            Text("Lossless page images")
                        }
                        if (lossless) Text("Flatten each page at 2,400 pixels without JPEG artifacts. This can increase file size.",style=MaterialTheme.typography.bodySmall)
                        else Text("Target size")
                        if (!lossless) Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                            for (v in listOf(1,2,5)) FilterChip(selected=goal==v,onClick={goal=v},label={Text("$v MB")})
                        }
                        Row(Modifier.clickable { searchable = !searchable },verticalAlignment=Alignment.CenterVertically) {
                            Checkbox(searchable,null)
                            Text("Add searchable Latin OCR")
                        }
                        if(!lossless) Text("Larger targets preserve more detail. The exact size depends on page content.",style=MaterialTheme.typography.bodySmall)
                    }
                    else -> {
                        Text("Original ${mb(session.sourceBytes)} · Copy ${mb(prepared.file.length())}")
                        if(!interactive && searchable && lossless) Text(if(prepared.exact)"Original photo streams retained byte for byte." else "Original streams could not be reused. Preview rendered pages at 2,400 pixels.",style=MaterialTheme.typography.bodySmall)
                        if(session.passwordProtected) Row(verticalAlignment=Alignment.CenterVertically){
                            Checkbox(consent,{consent=it})
                            Text("I agree to create an unencrypted copy.")
                        }
                        if (!interactive && !lossless && prepared.file.length()>goal*1000000L) Text("Above target. Smallest measured size is ${mb(prepared.lowest)}.",color=MaterialTheme.colorScheme.error)
                        if (prepared.file.length()>=session.sourceBytes) Text("The original is smaller. Consider keeping it.",color=MaterialTheme.colorScheme.error)
                        if (!interactive && searchable) Text(if (prepared.words==0) "No words detected" else "${prepared.words} words detected. Search may miss unsupported characters.")
                        Text("Preview · page ${page+1}")
                        var zoom by remember(prepared){mutableStateOf(false)}
                        TextButton({zoom=!zoom}){Text(if(zoom)"Fit page" else "Inspect details")}
                        if(zoom){
                            Box(Modifier.fillMaxWidth().height(260.dp).horizontalScroll(rememberScrollState()).verticalScroll(rememberScrollState())){
                                val density=androidx.compose.ui.platform.LocalDensity.current.density
                                val factor=2f/density
                                Image(prepared.preview.asImageBitmap(),"Enlarged page",Modifier.size(
                                    (prepared.preview.width*factor).dp,(prepared.preview.height*factor).dp))
                            }
                        }else Image(prepared.preview.asImageBitmap(),"Compressed page",Modifier.fillMaxWidth().heightIn(max=220.dp))
                        TextButton(onClick={result=null; error=null}) { Text("Adjust settings") }
                    }
                }
                error?.let { Text(it,color=MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton={ TextButton(onClick={run()},enabled=progress==null && (result==null || !session.passwordProtected || consent)) { Text(if(result==null) "Preview" else "Save copy") } },
        dismissButton={ TextButton(onClick={if(progress!=null) worker?.cancel() else dismiss()},enabled=!saving) { Text("Cancel") } }
    )
}
