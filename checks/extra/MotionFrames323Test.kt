// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.offlineoffice.app.ui.*
import org.junit.Assert.*
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration

import dev.offlineoffice.app.data.TabEntity
import dev.offlineoffice.app.data.GrantType
import dev.offlineoffice.app.doc.DocumentKind
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.Alignment

class MotionFrames323Test : MotionFixture() {
    @Test fun circleThenTickAndReducedMotion() {
        val request = mutableIntStateOf(0)
        val motion = mutableIntStateOf(1)
        Robolectric.buildActivity(ComponentActivity::class.java).setup().use { c ->
            c.get().setContent {
                CompositionLocalProvider(LocalAnimationScale provides animationScale(), LocalStyle provides StyleOptions(motion=motion.intValue)) {
                    AppTheme(true,true) {
                        Box(Modifier.fillMaxSize().background(Color.Black)) {
                            if (request.intValue>0) key(request.intValue) { DrawCheck(Modifier.size(80.dp)) }
                        }
                    }
                }
            }
            idle()
            val view = checkNotNull(compose(c.get().window.decorView)).first
            val edge=(80*view.resources.displayMetrics.density).toInt()
            val bitmap=Bitmap.createBitmap(edge,edge,Bitmap.Config.ARGB_8888)
            val canvas=Canvas(bitmap)
            val pixels=IntArray(edge*edge)
            fun frame():Pair<Int,Int>{
                view.draw(canvas)
                bitmap.getPixels(pixels,0,edge,0,0,edge,edge)
                var ring=0
                var tick=0
                for(i in pixels.indices){
                    if((pixels[i] and 0xff00)<0x6000)continue
                    val x=i%edge-edge/2
                    val y=i/edge-edge/2
                    if(x*x+y*y < edge*edge*.09)tick++ else ring++
                }
                return ring to tick
            }
            assertEquals(0 to 0,frame())
            request.intValue++
            val frames=(0 until 27).map { i->
                if(i==5 || i==10)ShadowChoreographer.setFrameDelay(Duration.ofMillis(if(i==5)8 else 16))
                idle(32)
                frame()
            }
            val (ring,tick)=frames.last()
            assertTrue("No final check $frames",ring>100 && tick>60)
            assertTrue("Missing partial circle $frames",frames.any{it.first in 30..(ring*8/10) && it.second==0})
            assertTrue("Tick appeared before ring closed $frames",frames.first{it.second>0}.first>=ring*.95)
            assertTrue("Missing partial tick $frames",frames.any{it.second in 10..(tick*9/10)})
            motion.intValue=0
            request.intValue++
            idle(96)
            assertEquals("Reduced motion must jump to completed mark",ring to tick,frame())
            val resolver=c.get().contentResolver
            val setting=android.provider.Settings.Global.ANIMATOR_DURATION_SCALE
            val original=android.provider.Settings.Global.getString(resolver,setting)
            try {
                motion.intValue=1
                request.intValue++
                idle(128)
                assertEquals("Expected an incomplete tick before disabling animations",0,frame().second)
                android.provider.Settings.Global.putFloat(resolver,setting,0f)
                idle(96)
                assertEquals("Disabling system animations must finish an active mark",ring to tick,frame())
                android.provider.Settings.Global.putFloat(resolver,setting,1f)
                idle(96)
                request.intValue++
                idle(128)
                assertTrue("Expected the next animation to restart",frame().first in 1 until ring)
            } finally {
                android.provider.Settings.Global.putString(resolver,setting,original)
            }
            bitmap.recycle()
        }
    }

}

class EditorFrames323Test : MotionFixture() {
    @Test fun tabSwitchTravelsInBothDirectionsAndSettles() {
        val first=TabEntity("a","file:///a.txt","A.txt",DocumentKind.TEXT,"text/plain",GrantType.PRIVATE_COPY,null,0,1L,1L)
        val second=first.copy(id="b",position=1,displayName="B.txt")
        val current=mutableStateOf(first)
        val motion=mutableIntStateOf(1)
        Robolectric.buildActivity(ComponentActivity::class.java).setup().use { c ->
            c.get().setContent {
                CompositionLocalProvider(LocalStyle provides StyleOptions(motion=motion.intValue)) {
                    AppTheme(false) {
                        DocumentMotion(current.value,current.value.position) {
                            Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) {
                                Box(Modifier.size(16.dp).background(Color.Blue).semantics { contentDescription="Center" })
                            }
                        }
                    }
                }
            }
            idle(700)
            fun center():Float {
                val root=checkNotNull(compose(c.get().window.decorView)).second
                val marker=checkNotNull(find(root){"Center" in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()})
                return marker.boundsInRoot.center.x
            }
            val initial=center()
            for(tab in listOf(second,first)){
                current.value=tab
                val direction=if(tab==second)1f else -1f
                val positions=List(9){idle(16);(center()-initial)*direction}
                assertTrue("No horizontal movement $positions",positions.max()>6f)
                assertTrue("No intermediate travel $positions",positions.any{it>1f && it<positions.max()-2f})
                idle(450)
                assertEquals(initial,center(),1f)
            }
            motion.intValue=0
            current.value=second
            idle(64)
            assertEquals("Reduced motion",initial,center(),1f)
        }
    }
}
