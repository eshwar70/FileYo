// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import java.io.ByteArrayOutputStream
import java.io.FilterInputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

internal fun safeArchivePath(name:String):Boolean {
    val parts=name.split('/')
    return name.length in 1..200 && parts.size<=8 &&
        name.none{it<' ' || it=='\\' || it==':' || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069'} &&
        parts.all{it.isNotBlank() && it!=".." && it!="." && it==it.trim().trimEnd('.')}
}

internal fun boundedArchiveInput(input:InputStream)=object:FilterInputStream(input){
    private var left=48*1024*1024
    override fun read():Int=if(left--<=0)-1 else super.read()
    override fun read(b:ByteArray,off:Int,len:Int):Int{
        if(left<=0)return -1
        return super.read(b,off,minOf(left,len)).also{if(it>0)left-=it}
    }
}

// The archive never supplies an output path. A picker supplies the destination URI.
// Complete the bounded read and CRC verification before touching the destination.
internal fun extractMember(input: InputStream, index:Int, name:String):ByteArray{
    require(index in 0..499 && safeArchivePath(name)){"Unsafe archive member."}
    val output=ByteArrayOutputStream()
    val buf=ByteArray(32768)
    var left=48*1024*1024
    ZipInputStream(boundedArchiveInput(input).buffered()).use{zip->
        repeat(index+1){i->
            val entry=requireNotNull(zip.nextEntry){"Archive changed. Reopen the file."}
            if(i==index)require(entry.name==name && !entry.isDirectory){"Archive changed. Reopen the file."}
            while(true){
                val n=zip.read(buf)
                if(n<0)break
                left-=n
                require(left>=0){"Expanded archive exceeds 48 MiB."}
                if(i==index){
                    require(output.size()+n<=12*1024*1024){"Choose a file of 12 MiB or less."}
                    output.write(buf,0,n)
                }
            }
        }
    }
    return output.toByteArray()
}

// Resolve the EPUB spine without parsing XML entities or running scripts.
internal fun readingOrder(opf:String,parts:List<PreviewPart>):List<PreviewPart>{
    val manifest=mutableMapOf<String,String>()
    val order=mutableMapOf<String,Int>()
    val attrs=Regex("""(id|href|idref)\s*=\s*["']([^"']+)["']""")
    for(match in Regex("""<item(ref)?\b[^>]*>""").findAll(opf)){
        val fields=attrs.findAll(match.value).associate{it.groupValues[1] to it.groupValues[2]}
        val id=fields["id"]
        if(id!=null)fields["href"]?.let{manifest[id]=it}
        fields["idref"]?.let{manifest[it]}?.let{order[it]=order.size}
    }
    return parts.sortedBy{ p ->
        var key=p.label
        while(key !in order && '/' in key)key=key.substringAfter('/')
        order[key] ?: Int.MAX_VALUE
    }
}
