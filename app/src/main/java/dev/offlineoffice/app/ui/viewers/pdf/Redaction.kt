// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui.viewers.pdf

import java.io.OutputStream
import java.util.zip.DeflaterOutputStream
import kotlin.math.ceil
import kotlin.math.floor

internal data class Mask(val x:Float,val y:Float,val x2:Float,val y2:Float) {
    init { require(x in 0f..1f && y in 0f..1f && x2 in 0f..1f && y2 in 0f..1f && x<x2 && y<y2) }
    /** Expand black masks outward and round crop windows inward. */
    fun pixels(w:Int,h:Int,crop:Boolean=false) = if(crop)
        PixelBox(ceil(x*w).toInt(),ceil(y*h).toInt(),floor(x2*w).toInt(),floor(y2*h).toInt())
    else PixelBox(floor(x*w).toInt(),floor(y*h).toInt(),ceil(x2*w).toInt(),ceil(y2*h).toInt())
}

internal data class PixelBox(val left:Int,val top:Int,val right:Int,val bottom:Int) {
    val width get()=right-left
    val height get()=bottom-top
}

internal data class Cleanup(
    val masks:List<Mask> = emptyList(),
    val crop:Mask? = null,
    val remove:Boolean = false,
)

/** Only the selected RGB pixels enter the stream. No source objects or alpha data are copied. */
internal fun writeMaskedPixels(
    out:OutputStream, area:PixelBox, masks:List<PixelBox>, grayscale:Boolean,
    read:(Int,IntArray)->Unit
) {
    require(area.width>0 && area.height>0) { "Select a larger crop." }
    val pixels=IntArray(area.width)
    val row=ByteArray(area.width*3)
    DeflaterOutputStream(out.buffered()).use { zip ->
        for (y in area.top until area.bottom) {
            read(y,pixels)
            for (box in masks) {
                if (y !in box.top until box.bottom) continue
                val left=maxOf(box.left,area.left)
                val right=minOf(box.right,area.right)
                if (right>left) pixels.fill(0,left-area.left,right-area.left)
            }
            for (i in pixels.indices) {
                val value=pixels[i]
                val r=value ushr 16 and 255
                val g=value ushr 8 and 255
                val b=value and 255
                if (grayscale) {
                    val gray=((r*77+g*150+b*29) ushr 8).toByte()
                    row[i*3]=gray
                    row[i*3+1]=gray
                    row[i*3+2]=gray
                } else {
                    row[i*3]=r.toByte()
                    row[i*3+1]=g.toByte()
                    row[i*3+2]=b.toByte()
                }
            }
            zip.write(row)
        }
    }
}

/** Independently decode the finished PDF image stream before making it public. */
internal fun verifyMaskedPixels(stream:java.io.InputStream, area:PixelBox, masks:List<PixelBox>) {
    require(area.width>0 && area.height>0)
    val row = ByteArray(area.width*3)
    java.io.DataInputStream(java.util.zip.InflaterInputStream(stream.buffered())).use { data ->
        for (y in area.top until area.bottom) {
            data.readFully(row)
            for (box in masks) {
                if (y !in box.top until box.bottom) continue
                val l = maxOf(0, box.left-area.left)
                val r = minOf(area.width, box.right-area.left)
                for (i in l*3 until r*3) check(row[i].toInt()==0) {
                    "A covered area could not be verified. Copy blocked."
                }
            }
        }
        check(data.read()==-1) { "Unexpected image data. Copy blocked." }
    }
}
