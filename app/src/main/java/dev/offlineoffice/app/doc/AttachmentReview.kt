// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import java.io.File
import java.io.IOException
import java.io.FileNotFoundException
import java.io.InputStream
import java.security.MessageDigest

internal fun attachmentError(e:Throwable):String = when {
    e.message?.contains("ENOSPC")==true -> "Storage full. Free some space and try again."
    e is SecurityException -> "Access expired. Open the file again from its original folder."
    e is FileNotFoundException -> "File unavailable. Download it fully or choose its new location."
    e is java.util.zip.ZipException -> "Archive unreadable. Check its password or obtain a fresh copy."
    e is java.io.EOFException -> "Incomplete file. Download it again before opening."
    e is IOException || e is IllegalArgumentException -> e.message ?: "File unreadable. Choose a local copy."
    else -> "Could not read the file. Save a local copy and reopen it."
}

// Hash only complete files. Matching prefixes are never treated as duplicates.
internal fun attachmentHash(input: InputStream,limit:Long):String? {
    val digest=MessageDigest.getInstance("SHA-256")
    val buffer=ByteArray(32768)
    var left=limit
    while(left>=0){
        val n=input.read(buffer,0,minOf(buffer.size.toLong(),left+1).toInt())
        if(n<0)return digest.digest().joinToString(""){ "%02x".format(it) }
        if(n==0)break
        digest.update(buffer,0,n)
        left-=n
    }
    return null
}

internal fun checkAttachment(file:File,displayName:String) {
    val type=DocumentKind.detect(displayName,null) ?: return
    if(type.engine==DocumentKind.Engine.TEXT) return
    if(file.length()==0L)throw java.io.EOFException()
    val actual=file.inputStream().use{Attachment.probe(it)}
    if(actual!=null && DocumentKind.detect("item.$actual",null)!=type)
        throw IOException("Name and contents disagree. Open a copy with the .$actual extension or ask for the original.")
    if(actual==null) {
        val head=file.inputStream().use { it.readBytesUpTo(1024) }.toString(Charsets.ISO_8859_1)
        if(type==DocumentKind.PDF && "%PDF-" !in head)throw IOException("Missing PDF header. Check the file type or download it again.")
        val modern=displayName.substringAfterLast('.').lowercase() in setOf("docx","xlsx","pptx","docm","xlsm","pptm")
        if(modern && !head.startsWith("PK") && !head.startsWith("ÐÏ") && !head.trimStart('\uFEFF',' ','\n','\r','\t').startsWith("<"))
            throw IOException("Missing Office file header. Check the extension or request a fresh copy.")
    }
}

private fun InputStream.readBytesUpTo(cap:Int):ByteArray {
    val data=ByteArray(cap)
    var count=0
    while(count<cap){
        val n=read(data,count,cap-count)
        if(n<=0) break
        count+=n
    }
    return data.copyOf(count)
}
