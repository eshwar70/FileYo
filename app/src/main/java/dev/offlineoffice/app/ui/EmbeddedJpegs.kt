// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import java.io.File
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Exact direct DCT streams only. Never search arbitrary binary data for JPEG markers. */
internal fun extractJpegs(source:InputStream, target:File):Int {
    val limit=16*1024*1024
    val bytes=ByteArray(limit)
    var size=0
    while(size<limit) {
        val n=source.read(bytes,size,limit-size)
        if(n<0) break
        check(n>0)
        size+=n
    }
    require(source.read()==-1) { "Use a PDF up to 16 MiB." }
    val pdf=String(bytes,0,size,Charsets.ISO_8859_1)
    val unsupported="Choose an unencrypted, single-revision PDF with a classic cross-reference table."
    val tail=pdf.lastIndexOf("startxref")
    require(pdf.startsWith("%PDF-") && tail>0 && size-tail<1024) { unsupported }
    val start=pdf.substring(tail+9).substringBefore("%%EOF").trim().toIntOrNull() ?: error(unsupported)
    require(start in 1 until tail && pdf.startsWith("xref",start)) { unsupported }
    val trailer=pdf.indexOf("trailer",start)
    require(trailer in (start+4) until tail && tail-trailer<65536) { unsupported }
    val flags=pdf.substring(trailer,tail)
    require(listOf("/Encrypt","/Prev","/XRefStm","#").none { flags.contains(it) }) { unsupported }
    val offsets=java.util.TreeMap<Int,String>()
    val tokens=Regex("""\S+""").findAll(pdf.substring(start+4,trailer)).iterator()
    fun token()=if(tokens.hasNext()) tokens.next().value else error(unsupported)
    var total=0
    while(tokens.hasNext()) {
        val first=token().toIntOrNull() ?: error(unsupported)
        val count=token().toIntOrNull() ?: error(unsupported)
        require(first in 0..999999 && count in 1..50000-total) { unsupported }
        total+=count
        repeat(count) { i ->
            val offset=token().toIntOrNull() ?: error(unsupported)
            val gen=token().toIntOrNull() ?: error(unsupported)
            when(token()){
                "n" -> {
                    require(offset in 1 until start && offset !in offsets) { unsupported }
                    offsets[offset]="${first+i} $gen obj"
                }
                "f" -> Unit
                else -> error(unsupported)
            }
        }
    }
    val image=Regex("""/Subtype\s*/Image\b""")
    val filter=Regex("""/Filter\s*(?:/DCTDecode\b|\[\s*/DCTDecode\s*])""")
    val length=Regex("""/Length\s+(\d+)(?=\s*(?:/|>>))""")
    val stream=Regex(""">>\s*stream(?:\r\n|\n)""")
    var count=0
    ZipOutputStream(target.outputStream().buffered()).use { zip ->
        zip.setLevel(0)
        for((pos,key) in offsets) {
            val end=offsets.higherKey(pos) ?: start
            if(!pdf.startsWith(key,pos)) continue
            val header=pdf.substring(pos+key.length,minOf(end,pos+4096))
            val marker=stream.find(header) ?: continue
            val dict=header.substring(0,marker.range.first+2).trim()
            if(!dict.startsWith("<<") || dict.contains('(') || dict.contains('%') || dict.contains('#') ||
               dict.indexOf("<<",2)>=0 || dict.indexOf(">>")!=dict.length-2 ||
               !image.containsMatchIn(dict) || !filter.containsMatchIn(dict)) continue
            val n=length.find(dict)?.groupValues?.get(1)?.toIntOrNull() ?: continue
            val begin=pos+key.length+marker.range.last+1
            if(n !in 4..end-begin || end-begin-n>128) continue
            if(!pdf.startsWith("\u00ff\u00d8\u00ff",begin) || !pdf.startsWith("\u00ff\u00d9",begin+n-2)) continue
            if(!pdf.substring(begin+n,end).trim().matches(Regex("""endstream\s+endobj"""))) continue
            require(++count<=500) { "More than 500 images. Split the PDF first." }
            zip.putNextEntry(ZipEntry("image-$count.jpg"))
            zip.write(bytes,begin,n)
            zip.closeEntry()
        }
    }
    require(count>0) { "No supported JPEG streams with direct lengths found." }
    return count
}
