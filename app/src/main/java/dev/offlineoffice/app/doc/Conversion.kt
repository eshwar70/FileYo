// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import android.content.Context
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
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
    PDF_WORD("PDF to Word", "Extract selectable text without layout", NewFileType.WORD_DOCX),
}

internal suspend fun Conversion.convert(context: Context, tabs: TabManager, sources: List<Uri>, target: File) {
    if (this == Conversion.IMAGE_PDF || this == Conversion.IMAGE_WORD) {
        withContext(Dispatchers.IO) {
            if (this@convert == Conversion.IMAGE_PDF) imagesPdf(context, sources, target)
            else imagesWord(context, sources, target)
        }
        return
    }
    val id = tabs.open(sources.single(), OpenOrigin.PICKER) ?: error("Cannot open this document.")
    withTimeout(150_000) {
        val state = tabs.sessions.first { it[id] is SessionState.Ready || it[id] is SessionState.Failed }[id]
        if (state is SessionState.Failed) throw IOException(state.message)
        val session = (state as SessionState.Ready).session
        if (this@convert == Conversion.OFFICE_PDF) {
            require(session is OfficeSession) { "Select a Word, Excel or presentation file." }
            val ready = session.document.state.first { it is OfficeClient.State.Ready || it is OfficeClient.State.Failed }
            if (ready is OfficeClient.State.Failed) throw IOException(ready.message)
            tabs.convertOffice(id, target)
        } else {
            require(session is PdfSession) { "Select a PDF." }
            require(!session.locked.value) { "Unlock the PDF first, then try again." }
            val pages = session.pageSizes.indices.map { session.pageText(it) }
            withContext(Dispatchers.IO) { writeTextDocument(target, pages) }
        }
    }
}

private suspend fun imagesPdf(context: Context, sources: List<Uri>, target: File) {
    val pdf = PdfDocument()
    try {
        sources.forEachIndexed { index, uri ->
            currentCoroutineContext().ensureActive()
            val picture = readPicture(context, uri)
            try {
                val wide = picture.width > picture.height
                val w = if (wide) 842 else 595
                val h = if (wide) 595 else 842
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(w,h,index+1).create())
                try {
                    val scale = minOf(w.toFloat()/picture.width, h.toFloat()/picture.height)
                    val x = (w - picture.width*scale)/2
                    val y = (h - picture.height*scale)/2
                    page.canvas.drawBitmap(picture, null, RectF(x,y,w-x,h-y), Paint(Paint.FILTER_BITMAP_FLAG))
                } finally { pdf.finishPage(page) }
            } finally { picture.recycle() }
        }
        target.outputStream().use { pdf.writeTo(it) }
    } finally { pdf.close() }
}

private suspend fun imagesWord(context: Context, sources: List<Uri>, target: File) {
    val scanner = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    try {
        val pages = sources.map { uri ->
            val picture = readPicture(context, uri)
            try {
                suspendCoroutine<String> { result ->
                    scanner.process(InputImage.fromBitmap(picture, 0)).addOnCompleteListener { task ->
                        if (task.isSuccessful) result.resume(task.result.text)
                        else result.resumeWithException(task.exception ?: IOException("Cannot read this image."))
                    }
                }
            } finally { picture.recycle() }
        }
        writeTextDocument(target, pages)
    } finally { scanner.close() }
}
