// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui.viewers.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.ParcelFileDescriptor
import dev.offlineoffice.app.session.PdfSession
import dev.offlineoffice.pdf.PageRect
import dev.offlineoffice.pdf.PageSize
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Decode with EXIF orientation, retaining alpha and bounding memory before allocating pixels. */
internal suspend fun readPicture(context: Context, uri: Uri): Bitmap = withContext(Dispatchers.IO) {
    val source = ImageDecoder.createSource(context.contentResolver, uri)
    val picture = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
        val (w, h) = PdfLayoutMath.decodeSize(info.size.width, info.size.height)
        decoder.setTargetSize(w, h)
    }
    if (picture.config == Bitmap.Config.ARGB_8888) picture
    else checkNotNull(picture.copy(Bitmap.Config.ARGB_8888, false)).also { picture.recycle() }
}

/** Use a private temporary PDF as a bridge to the same undoable page import as a file pick. */
internal suspend fun PdfSession.insertGenerated(
    cache: File,
    at: Int,
    write: suspend (File) -> Unit,
): Boolean {
    val temp = File.createTempFile("pages-", ".pdf", cache)
    try {
        write(temp)
        return ParcelFileDescriptor.open(temp, ParcelFileDescriptor.MODE_READ_ONLY).use { insertPdf(it, at) }
    } finally {
        temp.delete()
    }
}

/** A blank page, optionally containing a centred photograph. Match the neighbouring paper size. */
internal suspend fun writePage(file: File, size: PageSize, picture: Bitmap? = null) = withContext(Dispatchers.IO) {
    val w = size.width.roundToInt().coerceIn(1, 14400)
    val h = size.height.roundToInt().coerceIn(1, 14400)
    val pdf = PdfDocument()
    try {
        val page = pdf.startPage(PdfDocument.PageInfo.Builder(w, h, 1).create())
        try {
            if (picture != null) {
                val rect = PdfLayoutMath.fitInside(PageRect(0f, 0f, w.toFloat(), h.toFloat()), picture.width.toFloat() / picture.height)
                page.canvas.drawBitmap(picture, null, RectF(rect.left, rect.top, rect.right, rect.bottom), Paint(Paint.FILTER_BITMAP_FLAG))
            }
        } finally {
            pdf.finishPage(page)
        }
        file.outputStream().use { pdf.writeTo(it) }
    } finally {
        pdf.close()
    }
}
