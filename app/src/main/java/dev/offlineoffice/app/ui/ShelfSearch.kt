// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.provider.DocumentsContract
import android.util.LruCache
import dev.offlineoffice.app.data.RecentEntity
import dev.offlineoffice.app.doc.*
import dev.offlineoffice.app.session.recognize
import kotlinx.coroutines.*

/** Session-only text index. Never persist extracted text or depend on a stale URI alone. */
internal class ShelfSearch {
    private data class Revision(val file:RecentEntity,val stamp:Long,val size:Long,val scans:Boolean)
    private val text=object:LruCache<Revision,String>(4*1024*1024) {
        override fun sizeOf(key:Revision,value:String)=value.length*2+128
    }
    suspend fun read(context:Context,file:RecentEntity,ocr:Boolean,reuse:Boolean):String=withContext(Dispatchers.IO) {
        val uri=Uri.parse(file.uri)
        val meta=FileAccess(context).meta(uri)
        val scans=ocr && file.kind==DocumentKind.PDF
        val key=Revision(file,meta.lastModified?:0,meta.size?:-1,scans)
        val cacheable=reuse && key.stamp>0 && key.size>=0
        if(cacheable)text.get(key)?.let{return@withContext it}
        val body=reviewFile(context,uri).body
        val result=if(!scans)body else buildString {
            appendLine(body)
            val fd=context.contentResolver.openFileDescriptor(uri,"r")?:return@buildString
            val pdf=try{PdfRenderer(fd)}catch(e:Exception){fd.close();throw e}
            pdf.use {
                for(i in 0 until minOf(pdf.pageCount,20)){
                    ensureActive()
                    val image=pdf.openPage(i).use { page ->
                        val scale=1600f/maxOf(page.width,page.height,1)
                        Bitmap.createBitmap(maxOf(1,(page.width*scale).toInt()),maxOf(1,(page.height*scale).toInt()),Bitmap.Config.ARGB_8888).apply{
                            eraseColor(android.graphics.Color.WHITE)
                            page.render(this,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        }
                    }
                    try{appendLine(recognize(image).text.take(20000))}finally{image.recycle()}
                }
            }
        }
        ensureActive()
        if(cacheable && result.length in 1..500000)text.put(key,result)
        result
    }
}

internal suspend fun availability(context:Context,file:RecentEntity):String=withContext(Dispatchers.IO){
    val uri=Uri.parse(file.uri)
    val resolver=context.contentResolver
    try {
        resolver.openFileDescriptor(uri,"r")?.close()?:return@withContext "File unavailable"
        if(!DocumentsContract.isDocumentUri(context,uri))return@withContext "Readable"
        val c=DocumentsContract.Document.COLUMN_FLAGS
        val flags=resolver.query(uri,arrayOf(c),null,null,null)?.use {
            if(it.moveToFirst() && it.getColumnIndex(c)>=0)it.getInt(it.getColumnIndex(c)) else null
        }?:return@withContext "Readable"
        val grant=context.checkCallingOrSelfUriPermission(uri,android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        if(flags and DocumentsContract.Document.FLAG_SUPPORTS_WRITE!=0 &&
            grant==android.content.pm.PackageManager.PERMISSION_GRANTED)"Provider allows editing" else "Readable · Save a copy recommended"
    }catch(_:Exception){"Check file access"}
}
