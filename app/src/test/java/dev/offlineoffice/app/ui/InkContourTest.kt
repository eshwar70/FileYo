// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class InkContourTest {
    @Test fun revealFromAllEdgesAndCenter() {
        for((width,height) in listOf(1440f to 3120f,3120f to 1440f,256f to 400f)){
            for(x in listOf(0f,width/2,width))for(y in listOf(0f,height/2,height)){
                val far=hypot(max(x,width-x),max(y,height-y))
                val prev=FloatArray(InkContour.count)
                for(frame in 0..120){
                    val t=frame/120f
                    InkContour.trace(x,y,width,height,t,96f){i,px,py->
                        val r=hypot(px-x,py-y)
                        assertTrue(r.isFinite())
                        if(frame==0)assertEquals(0f,r,0f)
                        if(frame==120)assertTrue(r>far)
                        assertTrue(r+.01f>=prev[i])
                        prev[i]=r
                    }
                }
            }
        }
    }
}
