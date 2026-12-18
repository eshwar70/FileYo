// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import kotlin.math.roundToInt

internal data class PhotoLayout(
    val widthPt:Float,val heightPt:Float,val width:Int,val height:Int,val offsetX:Float,val offsetY:Float
)

internal enum class PhotoPaper(val label: String) { A4("A4"), LETTER("Letter"), FIT("Fit photo") }

internal fun PhotoPaper.layout(imageWidth:Int,imageHeight:Int,margin:Int): PhotoLayout {
    require(imageWidth>0 && imageHeight>0 && margin in 0..72)
    val fit = 842f/maxOf(imageWidth,imageHeight)
    val wide = imageWidth>imageHeight
    val w = when(this) {
        PhotoPaper.A4 -> if (wide) 842f else 595f
        PhotoPaper.LETTER -> if (wide) 792f else 612f
        PhotoPaper.FIT -> imageWidth*fit + 2*margin
    }
    val h = when(this) {
        PhotoPaper.A4 -> if (wide) 595f else 842f
        PhotoPaper.LETTER -> if (wide) 612f else 792f
        PhotoPaper.FIT -> imageHeight*fit + 2*margin
    }
    val factor = 1800f/maxOf(w,h)
    val width = (w*factor).roundToInt().coerceAtLeast(1)
    val height = (h*factor).roundToInt().coerceAtLeast(1)
    val scale = minOf((width-2*margin*factor)/imageWidth,(height-2*margin*factor)/imageHeight).coerceAtLeast(.00001f)
    return PhotoLayout(w,h,width,height, ((width-imageWidth*scale)/2).coerceAtLeast(0f), ((height-imageHeight*scale)/2).coerceAtLeast(0f))
}
