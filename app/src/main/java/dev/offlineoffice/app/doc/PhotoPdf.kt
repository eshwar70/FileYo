// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import android.content.Context
import android.graphics.*
import android.net.Uri
import android.os.ParcelFileDescriptor
import dev.offlineoffice.app.ui.viewers.pdf.*
import dev.offlineoffice.pdf.PdfDocument
import java.io.File
import kotlinx.coroutines.*

internal data class PhotoOptions(
    val paper:PhotoPaper = PhotoPaper.A4,
    val margin:Int = 0,
    val quality:Int = 92,
    val progress: (String) -> Unit = {}
)

/** Stage encoded pages on private disk. Only one bounded source and page bitmap are held. */
internal suspend fun imagesPdf(context: Context, sources: List<Uri>, target: File, options:PhotoOptions) {
    val pages = mutableListOf<ExportPage>()
    val directory = File(context.cacheDir,"images-${java.util.UUID.randomUUID()}")
    check(directory.mkdir()) { "Cannot prepare temporary image storage." }
    val job = currentCoroutineContext()
    var bytes = 0L
    try {
        sources.forEachIndexed { i, uri ->
            job.ensureActive()
            withContext(Dispatchers.Main) { options.progress("Page ${i+1} of ${sources.size}") }
            val picture = readPicture(context,uri)
            try {
                val layout = options.paper.layout(picture.width,picture.height,options.margin)
                val bitmap = Bitmap.createBitmap(layout.width,layout.height,Bitmap.Config.ARGB_8888)
                try {
                    val canvas = Canvas(bitmap)
                    canvas.drawColor(Color.WHITE)
                    val box = with(layout) { RectF(offsetX,offsetY,width-offsetX,height-offsetY) }
                    canvas.drawBitmap(picture,null,box,Paint(Paint.FILTER_BITMAP_FLAG))
                    val stream = File(directory,"$i.page")
                    val lossless = options.quality==100
                    if (lossless) {
                        writeMaskedPixels(stream.outputStream(),PixelBox(0,0,bitmap.width,bitmap.height),emptyList(),false) { y,row ->
                            if (y%128==0) job.ensureActive()
                            bitmap.getPixels(row,0,bitmap.width,0,y,bitmap.width,1)
                        }
                    } else stream.outputStream().buffered().use { output ->
                        check(bitmap.compress(Bitmap.CompressFormat.JPEG,options.quality,output)) { "Could not encode page ${i+1}." }
                    }
                    bytes += stream.length()
                    check(directory.usableSpace > bytes + 8_388_608) { "Free some space or choose compact quality." }
                    pages += ExportPage(stream,layout.width,layout.height,emptyList(),layout.widthPt,layout.heightPt,lossless)
                } finally { bitmap.recycle() }
            } finally { picture.recycle() }
        }
        job.ensureActive()
        withContext(Dispatchers.Main) { options.progress("Combining ${pages.size} pages…") }
        CompactPdf.write(pages,target)
        job.ensureActive()
        ParcelFileDescriptor.open(target,ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfDocument.open(fd).use { check(it.pageCount==pages.size) { "Page count changed. Please try again." } }
        }
    } finally { directory.deleteRecursively() }
}
