// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.*
import java.io.File

internal suspend fun LetterMerge.pdfCopies(
    context:Context, folder:Uri, template:String, progress:(Int)->Unit
) = withContext(Dispatchers.IO) {
    val parent=DocumentsContract.buildDocumentUriUsingTree(folder,DocumentsContract.getTreeDocumentId(folder))
    val resolver=context.contentResolver
    val access=FileAccess(context)
    val letters=letters(template)
    letters.forEachIndexed { index,value->
        ensureActive()
        val tmp=File.createTempFile("letter-",".pdf",context.cacheDir)
        try {
            writeTextPdf(tmp,value,false)
            ensureActive()
            withContext(NonCancellable) {
                val uri=DocumentsContract.createDocument(resolver,parent,"application/pdf","Letter-${index+1}.pdf")
                    ?:error("Could not create a PDF here.")
                try { access.safeWrite(uri,tmp) } catch(e:Exception) {
                    runCatching { DocumentsContract.deleteDocument(resolver,uri) }
                    throw e
                }
                withContext(Dispatchers.Main){progress(index+1)}
            }
        } finally { tmp.delete() }
    }
}
