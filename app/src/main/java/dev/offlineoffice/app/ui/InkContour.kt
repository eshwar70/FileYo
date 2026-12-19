// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import kotlin.math.*

/** Shared immutable unit vectors. The frame loop only varies two coefficients. */
internal object InkContour {
    const val count = 192
    private fun table(f:(Double)->Double) = FloatArray(count) { f(it * 2.0 * PI / count).toFloat() }
    @PublishedApi internal val x = table(::cos)
    @PublishedApi internal val y = table(::sin)
    @PublishedApi internal val a = table { .48*sin(4*it) + .44*cos(11*it) + .28*cos(22*it) }
    @PublishedApi internal val b = table { .36*cos(5*it) + .30*sin(16*it) + .18*sin(24*it) }

    inline fun trace(cx:Float,cy:Float,width:Float,height:Float,t:Float,limit:Float,
              emit:(Int,Float,Float)->Unit):Float {
        val radius=(hypot(max(cx,width-cx),max(cy,height-cy))*1.015f+2f)*t
        val wave=sin(PI*t).toFloat()*min(limit,radius*.16f)
        val w1=wave*cos(2.4f*t)
        val w2=wave*sin(2.4f*t)
        for(i in 0 until count){
            val distance=radius+w1*a[i]+w2*b[i]
            emit(i,cx+distance*x[i],cy+distance*y[i])
        }
        return wave
    }
}
