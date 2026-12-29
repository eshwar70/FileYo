// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import java.nio.ByteBuffer
import java.nio.ByteOrder

internal data class Raster(val width:Int,val height:Int,val pixels:IntArray)

// Only classic TIFF with chunky 8-bit grayscale/RGB strips.
internal fun previewTiff(bytes:ByteArray):PreviewBook{
    val b=ByteBuffer.wrap(bytes)
    fun need(ok:Boolean)=require(ok){"Incomplete or unsupported TIFF. Choose a file below 12 MiB."}
    need(bytes.size>=8)
    b.order(when(b.getShort(0).toInt()){
        0x4949 -> ByteOrder.LITTLE_ENDIAN
        0x4d4d -> ByteOrder.BIG_ENDIAN
        else -> throw IllegalArgumentException("Missing TIFF header.")
    })
    fun u16(i:Int)=b.getShort(i).toInt() and 65535
    need(u16(2)==42)
    var page=b.getInt(4)
    var left=4_000_000
    val seen=mutableSetOf<Int>()
    val parts=mutableListOf<PreviewPart>()
    while(page!=0 && parts.size<100){
        need(page in 8..bytes.size-2 && seen.add(page))
        val count=u16(page)
        need(count<=512 && page+6+12*count<=bytes.size)
        val fields=(0 until count).map{page+2+it*12}.associateBy{u16(it)}
        fun values(tag:Int):List<Int>{
            val p=fields[tag] ?: return emptyList()
            val size=when(u16(p+2)){3->2;4->4;else ->return emptyList()}
            val n=b.getInt(p+4)
            need(n in 1..4096)
            val at=if(size*n<=4)p+8 else b.getInt(p+8)
            need(at>=0 && at<=bytes.size-size*n)
            return List(n){if(size==2)u16(at+it*2) else b.getInt(at+it*4)}
        }
        fun value(tag:Int,initial:Int=0)=values(tag).firstOrNull() ?: initial
        val width=value(256)
        val height=value(257)
        val samples=value(277,1)
        val mode=value(262)
        val label="Page ${parts.size+1} · $width × $height"
        val offsets=values(273)
        val sizes=values(279)
        val compression=value(259,1)
        val rows=value(278,height).let{if(it==-1)height else it}
        val differenced=value(317,1)==2
        val supported=width in 1..12000 && height in 1..12000 && width*height<=left &&
            compression in setOf(1,8,32946,32773,5) && rows>0 && value(317,1) in 1..2 && value(284,1)==1 && value(274,1)==1 && offsets.isNotEmpty() &&
            offsets.size==sizes.size && ((samples==3 && mode==2)||(samples==1 && mode in 0..1)) &&
            values(258)==List(samples){8}
        if(supported){
            val pixels=IntArray(width*height)
            left-=pixels.size
            var index=0
            for(i in offsets.indices){
                val at=offsets[i]
                val size=sizes[i]
                need(size in 1..bytes.size && at>=0 && at<=bytes.size-size)
                val length=minOf(rows,height-index/width)*width*samples
                need(length>0)
                val data=unpackStrip(bytes,at,size,compression,length)
                if(differenced)for(j in samples until length) if(j%(width*samples)>=samples)data[j]=(data[j]+data[j-samples]).toByte()
                var pos=0
                repeat(length/samples){
                    val first=data[pos++].toInt() and 255
                    val red=if(mode==0)255-first else first
                    val green=if(samples==3)data[pos++].toInt() and 255 else red
                    val blue=if(samples==3)data[pos++].toInt() and 255 else red
                    pixels[index++]=0xff000000.toInt() or (red shl 16) or (green shl 8) or blue
                }
            }
            need(index==pixels.size)
            parts+=PreviewPart(label,raster=Raster(width,height,pixels))
        }else parts+=PreviewPart(label,"$label · Preview unavailable. Export this page to PNG first.")
        page=b.getInt(page+2+count*12)
    }
    need(parts.isNotEmpty())
    return PreviewBook(parts,"TIFF · RGB or grayscale · up to 100 pages and 4 MP total")
}

private fun unpackStrip(bytes:ByteArray,at:Int,size:Int,compression:Int,count:Int):ByteArray {
    val dst=ByteArray(count)
    var n=0
    var p=at
    val end=at+size
    fun next():Int {require(p<end);return bytes[p++].toInt() and 255}
    when(compression){
        1->{require(size==count);return bytes.copyOfRange(at,end)}
        8,32946->java.util.zip.InflaterInputStream(bytes.inputStream(at,size)).use{z->
            while(n<count){
                val k=z.read(dst,n,count-n)
                require(k>0)
                n+=k
            }
            require(z.read()==-1)
        }
        32773->while(n<count){
            val control=next()
            if(control<128){
                val run=control+1
                require(n+run<=count){"TIFF PackBits strip overflow."}
                repeat(run){dst[n++]=next().toByte()}
            }
            if(control>128){
                val run=257-control
                require(n+run<=count){"TIFF PackBits strip overflow."}
                val value=next().toByte()
                repeat(run){dst[n++]=value}
            }
        }
        5->{
            val prefix=IntArray(4096)
            val suffix=ByteArray(4096){it.toByte()}
            val stack=ByteArray(4097)
            var bits=0
            var flags=0
            var width=9
            var free=258
            var previous=-1
            var first=0.toByte()
            while(n<count){
                while(bits<width){flags=(flags shl 8) or next();bits+=8}
                bits-=width
                val code=(flags ushr bits) and ((1 shl width)-1)
                if(code==256){width=9;free=258;previous=-1;continue}
                require(code!=257 && code<=free)
                var depth=0
                var current=code
                if(code==free){require(previous>=0);stack[depth++]=first;current=previous}
                while(current>255){stack[depth++]=suffix[current];current=prefix[current]}
                first=suffix[current]
                require(n<count){"TIFF LZW strip overflow."}
                dst[n++]=first
                while(depth>0){
                    require(n<count){"TIFF LZW strip overflow."}
                    dst[n++]=stack[--depth]
                }
                if(previous>=0 && free<4096){
                    prefix[free]=previous;suffix[free++]=first
                    if(width<12 && free==(1 shl width)-1)width++
                }
                previous=code
            }
        }
    }
    require(n==count)
    return dst
}
