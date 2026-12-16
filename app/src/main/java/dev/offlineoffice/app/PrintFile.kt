// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app

import android.app.Activity
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.*
import dev.offlineoffice.pdf.PdfDocument
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Hold one print snapshot so changing the live tab cannot affect an in-progress print job. */
internal suspend fun Activity.printSnapshot(file: File, title: String) {
    val pages = withContext(Dispatchers.IO) {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfDocument.open(fd).use { it.pageCount }
        }
    }
    require(pages > 0) { "Empty document" }
    val manager = checkNotNull(getSystemService(PrintManager::class.java))
    val adapter = SnapshotAdapter(file, title, pages)
    if (manager.print(title, adapter, null) == null) {
        adapter.onFinish()
        error("Printing is unavailable on this device")
    }
}

private class SnapshotAdapter(private val file: File, title: String, private val count: Int) : PrintDocumentAdapter() {
    private val worker = Executors.newSingleThreadExecutor()
    private val info = PrintDocumentInfo.Builder(title).setPageCount(count)
        .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).build()

    override fun onLayout(old: PrintAttributes?, new: PrintAttributes, signal: CancellationSignal,
                          callback: LayoutResultCallback, extras: Bundle?) {
        if (signal.isCanceled) callback.onLayoutCancelled() else callback.onLayoutFinished(info, old == null)
    }

    override fun onWrite(pages: Array<out PageRange>, destination: ParcelFileDescriptor,
                         signal: CancellationSignal, callback: WriteResultCallback) {
        worker.execute {
            val part = File(file.parentFile, file.name + ".part")
            val result = runCatching {
                ParcelFileDescriptor.AutoCloseOutputStream(destination).use { out ->
                    val indices = (0 until count).filter { i -> pages.any { i in it.start..it.end } }
                    require(indices.isNotEmpty())
                    signal.throwIfCanceled()
                    val source = if (indices.size == count) file else {
                        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                            PdfDocument.open(descriptor).use { it.extractPages(indices, part) }
                        }
                        part
                    }
                    source.inputStream().use { input ->
                        val buf = ByteArray(65536)
                        while (true) {
                            signal.throwIfCanceled()
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                        }
                    }
                }
            }
            part.delete()
            when {
                signal.isCanceled -> callback.onWriteCancelled()
                result.isFailure -> callback.onWriteFailed("Couldn’t prepare the selected pages.")
                else -> callback.onWriteFinished(pages)
            }
        }
    }

    override fun onFinish() {
        worker.execute { file.delete() }
        worker.shutdown()
    }
}
