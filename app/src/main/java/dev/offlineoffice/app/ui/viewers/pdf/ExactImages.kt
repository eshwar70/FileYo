// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui.viewers.pdf

import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest

// Only accept byte-for-byte reproducible FileYo image PDFs. The canonical round trip
// excludes edits, rotations, links and all other content our image writer would discard.
internal fun exactImages(source:File, folder:File, count:Int):List<ExportPage>? {
    if(count !in 1..500 || source.length() !in 1L..180_000_000L ||
        source.length()*3 + 16_000_000 > folder.usableSpace)return null
    val files=mutableListOf<File>()
    val verify=File(folder,"verify.pdf")
    try{
        val pages=mutableListOf<ExportPage>()
        RandomAccessFile(source,"r").use { input->
            val buf=ByteArray(65536)
            val pattern=Regex("""/Width (\d{1,5}) /Height (\d{1,5}) /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /(DCTDecode|FlateDecode) /Length (\d{1,9}) >>""")
            repeat(count){i->
                val n=input.read(buf)
                require(n>0)
                val prefix=String(buf,0,n,Charsets.ISO_8859_1)
                val size=Regex("""/MediaBox \[0 0 ([\d.]{1,12}) ([\d.]{1,12})]""").find(prefix)!!.groupValues
                val found=pattern.find(prefix)!!
                val parts=found.groupValues
                val width=parts[1].toInt()
                val height=parts[2].toInt()
                require(width in 1..8192 && height in 1..8192 && width*height<=20_000_000)
                val stream=File(folder,"preserve-$i.bin")
                files.add(stream)
                input.seek(input.filePointer-n+found.range.last+1+"\nstream\n".length)
                var left=parts[4].toInt()
                require(left>0 && left<=input.length()-input.filePointer)
                stream.outputStream().use { out->
                    while(left>0){
                        val chunk=minOf(left,buf.size)
                        input.readFully(buf,0,chunk)
                        out.write(buf,0,chunk)
                        left-=chunk
                    }
                }
                pages+=ExportPage(stream,width,height,emptyList(),size[1].toFloat(),size[2].toFloat(),searchableRaster=parts[3]=="FlateDecode")
            }
        }
        CompactPdf.write(pages,verify)
        fun hash(f:File):ByteArray {
            val md=MessageDigest.getInstance("SHA-256")
            val data=ByteArray(65536)
            f.inputStream().use { stream->
                while(true){
                    val length=stream.read(data)
                    if(length<0)break
                    md.update(data,0,length)
                }
            }
            return md.digest()
        }
        require(verify.length()==source.length() && hash(verify).contentEquals(hash(source)))
        return pages
    }catch(_:Exception){
        files.forEach{it.delete()}
        return null
    }finally{verify.delete()}
}

internal fun verifyMaskInteriors(area:PixelBox,masks:List<PixelBox>,readRow:(Int,IntArray)->Unit) {
    val pixels=IntArray(area.width)
    for(y in 0 until area.height){
        val sourceY=y+area.top
        if(masks.none{sourceY in it.top+1 until it.bottom-1})continue
        readRow(y,pixels)
        for(mask in masks){
            if(sourceY !in mask.top+1 until mask.bottom-1) continue
            val left=maxOf(0,mask.left+1-area.left)
            val right=minOf(area.width,mask.right-1-area.left)
            for(x in left until right)check(pixels[x]==0xff000000.toInt()){"Rendered mask did not match. Export blocked."}
        }
    }
}
