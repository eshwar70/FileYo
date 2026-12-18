// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import java.io.File
import java.security.MessageDigest

// A negative filter only. Collisions cost one extraction; a match still requires reading the file.
// Index only single-line queries with at least three UTF-16 units, matching ignoreCase=true.
internal class SearchIndex(private val root:File){
    private fun file(key:String):File{
        val name=MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString(""){"%02x".format(it)}
        return File(root,name)
    }
    private inline fun triples(text:String,visit:(Int,Int)->Unit){
        var a=0;var b=0
        for(i in text.indices){
            val c=text[i].uppercaseChar().lowercaseChar().code
            if(i>=2){
                val h=((a*65599+b)*65599+c)*-1640531527
                visit((h ushr 3) and 65535,1 shl (h and 7))
            }
            a=b;b=c
        }
    }
    fun absent(key:String,digest:String,query:String):Boolean{
        if(query.length<3 || digest.length!=64)return false
        val hit=file(key)
        if(hit.length()!=65600L)return false
        val bytes=hit.readBytes()
        if(bytes.size!=65600 || String(bytes,0,64,Charsets.US_ASCII)!=digest)return false
        triples(query){slot,bit-> if((bytes[slot+64].toInt() and bit)==0)return true}
        return false
    }
    fun write(key:String,digest:String,body:String){
        if(digest.length!=64 || body.isBlank())return
        root.mkdirs()
        val data=ByteArray(65536)
        triples(body){slot,bit-> data[slot]=(data[slot].toInt() or bit).toByte()}
        val pending=File.createTempFile("idx",".tmp",root)
        try{
            pending.outputStream().use{it.write(digest.toByteArray(Charsets.US_ASCII));it.write(data)}
            check(pending.renameTo(file(key)))
        }finally{pending.delete()}
    }
    fun prune(keys:Set<String>){
        val keep=keys.map{file(it)}.toSet()
        root.listFiles()?.filter{it !in keep && it.isFile}?.forEach{it.delete()}
    }
}
