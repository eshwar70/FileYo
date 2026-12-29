// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import android.content.Context
import android.graphics.Bitmap
import dev.offlineoffice.app.ui.viewers.pdf.ExportWord
import dev.offlineoffice.app.ui.viewers.pdf.ExportPage
import dev.offlineoffice.app.ui.viewers.pdf.CompactPdf
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognizer
import dev.offlineoffice.app.text.CsvParser
import dev.offlineoffice.app.text.TextCodec
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import dev.offlineoffice.app.session.OfficeSession
import dev.offlineoffice.app.session.PdfSession
import dev.offlineoffice.app.tabs.OpenOrigin
import dev.offlineoffice.app.tabs.SessionState
import dev.offlineoffice.app.tabs.TabManager
import dev.offlineoffice.app.ui.viewers.pdf.readPicture
import dev.offlineoffice.office.OfficeClient
import java.io.File
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

internal enum class Conversion(val label: String, val hint: String, val output: NewFileType) {
    OFFICE_PDF("Office to PDF", "Word, Excel or PowerPoint", NewFileType.PDF_A4),
    IMAGE_PDF("Images to PDF", "One page per photo", NewFileType.PDF_A4),
    IMAGE_WORD("Images to Word", "Editable text from photos · Latin OCR", NewFileType.WORD_DOCX),
    PDF_WORD("PDF to Word", "Editable text · Latin OCR for image pages", NewFileType.WORD_DOCX),
    PDF_EXCEL("PDF to Excel", "Estimate table columns · one sheet per page", NewFileType.SHEET_XLSX),
    IMAGE_EXCEL("Images to Excel", "Latin OCR · check estimated rows and columns", NewFileType.SHEET_XLSX),
    CSV_EXCEL("CSV or TSV to Excel", "Preserve text and leading zeros", NewFileType.SHEET_XLSX),
    WORD_EXCEL("Word to Excel", "DOCX · one sheet per table · text only", NewFileType.SHEET_XLSX),
    PDF_TEXT("PDF to text", "UTF-8 text with page breaks", NewFileType.TEXT_TXT),
    IMAGE_TEXT("Images to text", "Latin OCR · plain text", NewFileType.TEXT_TXT),
    TEXT_WORD("Text to Word", "One paragraph per line", NewFileType.WORD_DOCX),
    PDF_SLIDES("PDF to PowerPoint", "One picture per slide · up to 250 pages", NewFileType.SLIDES_PPTX),
    PDF_VISUAL_WORD("PDF to Word · page images", "Keep page appearance as pictures · up to 250 pages", NewFileType.WORD_DOCX),
    TEXT_PDF("Text to PDF", "Paginated plain text", NewFileType.PDF_A4),
    MARKDOWN_PDF("Markdown to PDF", "Basic headings, bullets and code blocks", NewFileType.PDF_A4),
    MARKDOWN_WORD("Markdown to Word", "Headings, lists and tables", NewFileType.WORD_DOCX),
    PDF_CSV("PDF to CSV", "One table stream with page numbers · formula-like cells prefixed", NewFileType.TEXT_CSV),
    PDF_GRID("PDF to Word · tables", "Approximate editable rows and columns", NewFileType.WORD_DOCX),
    EPUB_PDF("EPUB to PDF","Text only · small UTF-8 chapters",NewFileType.PDF_A4),
    WORD_SLIDES("Word to PowerPoint","DOCX outline · editable slides",NewFileType.SLIDES_PPTX),
    MARKDOWN_SLIDES("Markdown to PowerPoint","Editable outline",NewFileType.SLIDES_PPTX),
    IMAGE_SLIDES("Images to PowerPoint","One photo per slide",NewFileType.SLIDES_PPTX),
    PPT_WORD("PowerPoint to Word","PPTX · text outline",NewFileType.WORD_DOCX),
    XLSX_WORD("Excel to Word","Simple visible XLSX tables · text only",NewFileType.WORD_DOCX),
    JSON_EXCEL("JSON to Excel","Array of records or rows",NewFileType.SHEET_XLSX),
    IMAGE_SEARCH("Images to PDF · searchable","Latin OCR on original photo layout",NewFileType.PDF_A4),
    IMAGE_JPG("Images to JPG","Includes supported HEIC and WebP",NewFileType.TEXT_TXT),
    IMAGE_PNG("Images to PNG","Includes supported HEIC and WebP",NewFileType.TEXT_TXT),
    OFFICE_DOCX("DOC or ODT to Word","Modern DOCX copy",NewFileType.WORD_DOCX),
    OFFICE_XLSX("XLS or ODS to Excel","Modern XLSX copy",NewFileType.SHEET_XLSX),
    OFFICE_PPTX("PPT or ODP to PowerPoint","Modern PPTX copy",NewFileType.SLIDES_PPTX),
    ;

    val extension get() = when(this){
        IMAGE_JPG->"jpg"
        IMAGE_PNG->"png"
        else->output.extension
    }
    val mime get() = when(extension){
        "jpg"->"image/jpeg"
        "png"->"image/png"
        else->output.mimeType
    }
    val images get() = name.startsWith("IMAGE_")
}

internal suspend fun Conversion.convert(context: Context, tabs: TabManager, sources: List<Uri>, target: File, photos: PhotoOptions = PhotoOptions(), options: TableImport = TableImport()) {
    require(sources.isNotEmpty())
    val quality=context.rasterQuality()
    val edge=rasterEdge(quality)
    val prefs=context.copyPrefs()
    val print=prefs.getBoolean("printCopies",false)
    val officePicture=print && this in setOf(Conversion.WORD_SLIDES,Conversion.PPT_WORD)
    if(!officePicture && this in setOf(Conversion.EPUB_PDF,Conversion.WORD_SLIDES,Conversion.MARKDOWN_SLIDES,Conversion.PPT_WORD,Conversion.XLSX_WORD,Conversion.JSON_EXCEL)){
        withContext(Dispatchers.IO){convertStructured(context,sources.single(),target)}
        return
    }
    if (this == Conversion.WORD_EXCEL) {
        withContext(Dispatchers.IO) {
            checkNotNull(context.contentResolver.openInputStream(sources.single())).use {
                wordTablesToExcel(it, context.cacheDir, target)
            }
        }
        return
    }
    if (this == Conversion.MARKDOWN_WORD || images || this == Conversion.CSV_EXCEL || this == Conversion.TEXT_WORD || this == Conversion.TEXT_PDF || this == Conversion.MARKDOWN_PDF) {
        withContext(Dispatchers.IO) {
            when (this@convert) {
                Conversion.IMAGE_JPG,Conversion.IMAGE_PNG->{
                    val b=rasterImage(context,sources.single(),quality,this@convert==Conversion.IMAGE_PNG)
                    try{target.outputStream().buffered().use{check(b.compress(if(this@convert==Conversion.IMAGE_JPG)Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG,quality,it))}}
                    finally{b.recycle()}
                }
                Conversion.IMAGE_SLIDES->{
                    require(sources.size<=250)
                    if(prefs.getBoolean("ocrSlides",false)){
                        withScanner{scanner->
                            var remaining=2_000_000
                            val pages=sources.mapIndexed{i,uri->
                                ensureActive()
                                val content=scanner.read(rasterImage(context,uri,quality)).text
                                require(content.isNotBlank()){"No text found on image ${i+1}. Turn off Editable photo slides for pictures."}
                                remaining-=content.length
                                require(remaining>=0){"Choose fewer images."}
                                content
                            }
                            context.assets.open("templates/blank.pptx").use{outlineDeck(it,pages.joinToString("\n---\n"),target)}
                        }
                        return@withContext
                    }
                    val ratios=sources.map{uri->val b=rasterImage(context,uri,quality);(b.width.toDouble()/b.height).also{b.recycle()}}
                    context.assets.open("templates/blank.pptx").use{template->
                        visualOffice(template,target,true,ratios){i,out->
                            val b=rasterImage(context,sources[i],quality)
                            try{check(b.compress(Bitmap.CompressFormat.JPEG,quality,out))}finally{b.recycle()}
                        }
                    }
                }
                Conversion.IMAGE_SEARCH->withScanner {scanner->
                    val dir=File(context.cacheDir,"search-"+java.util.UUID.randomUUID())
                    check(dir.mkdir())
                    try{
                        require(sources.size<=250)
                        val pages=sources.mapIndexed{i,uri->
                            withContext(Dispatchers.Main){photos.progress("Recognizing page ${i+1} of ${sources.size}")}
                            val b=rasterImage(context,uri,quality)
                            val file=File(dir,"$i.jpg")
                            val w=b.width
                            val h=b.height
                            val result=try{
                                file.outputStream().buffered().use{check(b.compress(Bitmap.CompressFormat.JPEG,quality,it))}
                                scanner.read(b)
                            }finally{if(!b.isRecycled)b.recycle()}
                            val words=result.textBlocks.flatMap{it.lines}.flatMap{it.elements}.mapNotNull{e->
                                e.boundingBox?.let{ExportWord(e.text,it.left,it.top,it.right,it.bottom)}
                            }
                            val scale=842f/maxOf(w,h)
                            ExportPage(file,w,h,words,w*scale,h*scale)
                        }
                        require(pages.any{it.words.isNotEmpty()}){"No words detected. Use Images to PDF."}
                        CompactPdf.write(pages,target)
                    }finally{dir.deleteRecursively()}
                }
                Conversion.IMAGE_PDF -> imagesPdf(context, sources, target, photos)
                Conversion.MARKDOWN_WORD, Conversion.CSV_EXCEL, Conversion.TEXT_WORD, Conversion.TEXT_PDF, Conversion.MARKDOWN_PDF -> {
                    val bytes = checkNotNull(context.contentResolver.openInputStream(sources.single())).use { input ->
                        val out = java.io.ByteArrayOutputStream()
                        val chunk = ByteArray(65536)
                        while (true) {
                            val n = input.read(chunk)
                            if (n < 0) break
                            require(out.size()+n <= 2_097_152) { "Choose a text file up to 2 MiB." }
                            out.write(chunk,0,n)
                        }
                        out.toByteArray()
                    }
                    val decoded = TextCodec.decode(
                        bytes,
                        options.encoding.takeIf { it.isNotEmpty() }?.let {
                            dev.offlineoffice.app.text.TextFormat.DEFAULT.copy(charset = it)
                        },
                        dev.offlineoffice.app.text.CharsetGuesser::candidates,
                    )
                    require(!decoded.lossy && '\u0000' !in decoded.text) { "Choose a readable text file." }
                    if (this@convert == Conversion.MARKDOWN_WORD) writeTextDocument(target, listOf(decoded.text), markdown=true)
                    else if (this@convert == Conversion.TEXT_WORD) writeTextDocument(target, listOf(decoded.text))
                    else if (this@convert == Conversion.TEXT_PDF || this@convert == Conversion.MARKDOWN_PDF)
                        writeTextPdf(target,decoded.text,this@convert == Conversion.MARKDOWN_PDF)
                    else {
                        val rows = options.rows(decoded.text)
                        exportWorkbook(target, 1) { rows }
                    }
                }
                else -> withScanner { scanner ->
                    if (this@convert == Conversion.IMAGE_EXCEL) {
                        exportWorkbook(target, sources.size) { i ->
                            ensureActive()
                            val picture=readPicture(context,sources[i])
                            val width=picture.width.toFloat()
                            scanner.read(picture).table(options,width)
                        }
                    } else {
                        val pages = sources.map {
                            ensureActive()
                            scanner.read(readPicture(context,it)).text
                        }
                        textOutput(target, pages)
                    }
                }
            }
        }
        return
    }
    val id = tabs.open(sources.single(), OpenOrigin.PICKER) ?: error("Cannot open this document.")
    withTimeout(600_000L) {
        val state = tabs.sessions.first { it[id] is SessionState.Ready || it[id] is SessionState.Failed }[id]
        if (state is SessionState.Failed) throw IOException(state.message)
        val session = (state as SessionState.Ready).session
        if (name.startsWith("OFFICE_") || officePicture) {
            require(session is OfficeSession) { "Select a Word, Excel or presentation file." }
            val ready = session.document.state.first { it is OfficeClient.State.Ready || it is OfficeClient.State.Failed }
            if (ready is OfficeClient.State.Failed) throw IOException(ready.message)
            val expected=when(this@convert){
                Conversion.OFFICE_XLSX->DocumentKind.SPREADSHEET
                Conversion.WORD_SLIDES,Conversion.OFFICE_DOCX->DocumentKind.WORD
                Conversion.PPT_WORD,Conversion.OFFICE_PPTX->DocumentKind.PRESENTATION
                else->null
            }
            require(expected==null || expected==session.kind){"Choose a matching Office file."}
            if(officePicture){
                val pdf=File.createTempFile("pages-",".pdf",context.cacheDir)
                try{
                    tabs.convertOffice(id,pdf)
                    withContext(Dispatchers.IO){
                        printedOffice(context,pdf,target,this@convert==Conversion.WORD_SLIDES,quality)
                    }
                }finally{pdf.delete()}
            }else tabs.convertOffice(id, target)
        } else {
            require(session is PdfSession) { "Select a PDF." }
            require(!session.locked.value) { "Unlock the PDF first, then try again." }
            withContext(Dispatchers.IO) {
                if (this@convert == Conversion.PDF_SLIDES || this@convert == Conversion.PDF_VISUAL_WORD) {
                    val ratios = session.pageSizes.map { it.width.toDouble()/it.height }
                    context.assets.open("templates/blank.$extension").use { template ->
                        visualOffice(template,target,this@convert == Conversion.PDF_SLIDES,ratios) { i, output ->
                            ensureActive()
                            val bitmap = session.renderForExport(i,minOf(edge,(edge*ratios[i]).toInt()).coerceAtLeast(1))
                            try {
                                check(bitmap.compress(Bitmap.CompressFormat.JPEG,quality,output)) { "Could not render page ${i+1}." }
                            } finally { bitmap.recycle() }
                        }
                    }
                    return@withContext
                }
                withScanner { scanner ->
                    var ocrWidth=0f
                    suspend fun ocr(index: Int): Text {
                        val size = session.pageSizes[index]
                        val width = minOf(1700, (2350f * size.width / size.height).toInt()).coerceAtLeast(1)
                        val rendered=session.renderScan(index,width)
                        ocrWidth=rendered.width.toFloat()
                        return scanner.read(rendered)
                    }
                    suspend fun extract(i:Int): List<List<String>> {
                            ensureActive()
                            val words = session.editableText(i).map { run ->
                                with(run.rect) { TableWord(run.text,left,top,right,bottom) }
                            }
                            val rows = options.grid(words,session.pageSizes[i].width.toFloat())
                            return if (rows.any { it.size > 1 }) rows
                            else {
                                val plain = session.pageText(i)
                                if (plain.isBlank()) ocr(i).table(options,ocrWidth)
                                else plain.lineSequence().map { it.split(Regex("\\t| {2,}")) }.toList()
                            }
                    }
                    if (this@convert == Conversion.PDF_EXCEL) {
                        exportWorkbook(target,session.pageSizes.size){ extract(it) }
                    } else if(this@convert == Conversion.PDF_CSV) {
                        var count=0
                        target.bufferedWriter(Charsets.UTF_8).use { writer->
                            for(i in session.pageSizes.indices){
                                for(row in extract(i)){
                                    if(row.all { it.isBlank() })continue
                                    if(count==0){
                                        writer.write("\uFEFFpage")
                                        if(row.isNotEmpty()){
                                            writer.write(",")
                                            writer.write(row.indices.joinToString(","){ "col${it+1}" })
                                        }
                                        writer.write("\r\n")
                                    }
                                    writer.write((i+1).toString()+","+row.joinToString(","){csvCell(it)}+"\r\n")
                                    count++
                                }
                            }
                        }
                        require(count>0){"No table text detected."}
                    } else if(this@convert == Conversion.PDF_GRID) {
                        var remaining=2000000
                        val pages=session.pageSizes.indices.map { i ->
                            val rows=extract(i)
                            val content=rows.joinToString("\n"){ row -> row.joinToString("\t") }
                            remaining-=content.length
                            require(remaining>=0){"Convert a smaller PDF."}
                            content
                        }
                        writeTextDocument(target,pages,grid=true)
                    } else {
                        val pages = session.pageSizes.indices.map { i ->
                            ensureActive()
                            session.pageText(i).ifBlank { ocr(i).text }
                        }
                        textOutput(target, pages)
                    }
                }
            }
        }
    }
}

private fun Conversion.textOutput(target: File, pages: List<String>) {
    require(pages.any { it.isNotBlank() }) { "No readable text found." }
    if (output == NewFileType.TEXT_TXT) target.writeText(pages.joinToString("\n\u000c\n"))
    else writeTextDocument(target, pages)
}

private suspend fun withScanner(action: suspend (TextRecognizer) -> Unit) {
    val scanner = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    try { action(scanner) } finally { scanner.close() }
}

private suspend fun TextRecognizer.read(picture: Bitmap): Text {
    // Wait for ML Kit to finish using the bitmap even if the enclosing job is cancelled.
    try {
        return suspendCoroutine { result ->
            process(InputImage.fromBitmap(picture,0)).addOnCompleteListener { task ->
                if (task.isSuccessful) result.resume(task.result)
                else result.resumeWithException(task.exception ?: IOException("Cannot read this image."))
            }
        }
    } finally { picture.recycle() }
}

private fun Text.table(options:TableImport,width:Float): List<List<String>> {
    val words = textBlocks.flatMap { block -> block.lines.flatMap { line ->
        line.elements.mapNotNull { e -> e.boundingBox?.let {
            TableWord(e.text,it.left.toFloat(),it.top.toFloat(),it.right.toFloat(),it.bottom.toFloat())
        } }
    } }
    return options.grid(words,width).ifEmpty { text.lines().map { listOf(it) } }
}
