// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import android.content.Context
import android.graphics.*
import android.net.Uri
import java.io.File
import kotlin.math.roundToInt

internal fun rasterImage(context:Context,uri:Uri,quality:Int,alpha:Boolean=false):Bitmap{
    val decoded=ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver,uri)){decoder,info,_->
        decoder.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
        decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
        val ratio=minOf(1.0,rasterEdge(quality).toDouble()/maxOf(info.size.width,info.size.height))
        decoder.setTargetSize((ratio*info.size.width).roundToInt().coerceAtLeast(1),(ratio*info.size.height).roundToInt().coerceAtLeast(1))
    }
    if(alpha || !decoded.hasAlpha())return decoded
    // Composite transparency on white before converting to JPEG.
    return try{
        Bitmap.createBitmap(decoded.width,decoded.height,Bitmap.Config.ARGB_8888).also{
            Canvas(it).apply{drawColor(Color.WHITE);drawBitmap(decoded,0f,0f,null)}
        }
    }finally{decoded.recycle()}
}
