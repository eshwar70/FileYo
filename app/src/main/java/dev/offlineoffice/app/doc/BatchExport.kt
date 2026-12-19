// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import dev.offlineoffice.app.tabs.TabManager
import java.io.File
import java.io.IOException
import kotlinx.coroutines.*

internal data class BatchFailure(val uri: Uri, val message: String)

/** Create new items only. Complete and verify a started write before observing cancellation. */
internal suspend fun Conversion.convertBatch(
    context: Context, tabs: TabManager, input: List<Uri>, folder: Uri,
    report: (String) -> Unit, failed: (BatchFailure) -> Unit, saved: () -> Unit, photos: PhotoOptions = PhotoOptions(), options: TableImport = TableImport(), protectedSources: List<Uri> = input
) {
    val logAllowed=context.canLogConversion()
    val access = FileAccess(context)
    val parent = DocumentsContract.buildDocumentUriUsingTree(folder, DocumentsContract.getTreeDocumentId(folder))
    for ((index, uri) in input.withIndex()) {
        currentCoroutineContext().ensureActive()
        var name = "File ${index+1}"
        var temp: File? = null
        val previous = tabs.tabs.value.map { it.id }.toSet()
        try {
            name = DocumentKind.safeName(access.meta(uri).displayName)
            report("${index+1} of ${input.size} · $name")
            val file = File.createTempFile("convert-",".$extension",context.cacheDir)
            temp = file
            check(file.delete())
            convert(context, tabs, listOf(uri), file, photos, options)
            currentCoroutineContext().ensureActive()
            check(file.length() > 0) { "Empty output" }
            val outputName = name.substringBeforeLast('.').take(80).ifBlank { "Copy" } + ".$extension"
            withContext(NonCancellable) {
                withContext(Dispatchers.IO) {
                    val resolver = context.contentResolver
                    val target = DocumentsContract.createDocument(resolver,parent,mime,outputName)
                        ?: throw IOException("Cannot create a new file in this folder")
                    check(target !in protectedSources && target !in input && tabs.tabs.value.none { it.uri == target.toString() })
                    try {
                        access.safeWrite(target,file)
                    } catch (e: Exception) {
                        runCatching { DocumentsContract.deleteDocument(resolver,target) }
                        throw e
                    }
                }
                if(logAllowed)context.logConversion(this@convertBatch)
                saved()
            }
        } catch (e: TimeoutCancellationException) {
            failed(BatchFailure(uri,"$name · Timed out"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed(BatchFailure(uri,"$name · ${e.message ?: "Could not convert"}"))
        } finally {
            temp?.delete()
            // Only close clean tabs opened by this run. Leave previously open edits untouched.
            tabs.tabs.value.firstOrNull { it.id !in previous && it.uri == uri.toString() }?.let {
                tabs.close(it.id,onlyIfClean=true)
            }
        }
    }
}
