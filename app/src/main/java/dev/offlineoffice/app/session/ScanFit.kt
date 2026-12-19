// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.session

/** Scale the replacement within its original ink box, leaving other page objects in place. */
data class ScanFit(val face:Int?=null, val height:Int=100, val width:Int=100, val alignment:Int=0) {
    init {
        require(face==null || face in 0..11)
        require(height in 55..100 && width in 55..100 && alignment in -1..1)
    }
    fun fit(box:FloatArray) {
        val dx=(box[2]-box[0])*(100-width)/200f
        val dy=(box[3]-box[1])*(100-height)/200f
        box[0]+=dx*(1+alignment)
        box[1]+=dy
        box[2]-=dx*(1-alignment)
        box[3]-=dy
        if(face!=null) box[4]=face.toFloat()
    }
}

// Keep long straight table rules that cross both boundaries of the selected OCR word.
internal fun preserveRules(original:IntArray, result:IntArray, w:Int, h:Int) {
    require(original.size==result.size && result.size==w*h && w>0 && h>0)
    fun dark(rgb:Int) = ((rgb shr 16 and 255)*3 + (rgb shr 8 and 255)*6 + (rgb and 255)) < 1680
    fun line(start:Int, step:Int, length:Int) {
        if(length<12) return
        if(!dark(original[start]) || !dark(original[start+(length-1)*step])) return
        for (i in 0 until length) if(!dark(original[start+i*step])) return
        for (i in 0 until length) result[start+i*step]=original[start+i*step]
    }
    for(y in 0 until h) line(y*w,1,w)
    for(x in 0 until w) line(x,w,h)
}
