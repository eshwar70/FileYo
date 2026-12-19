// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app

import dev.offlineoffice.app.ui.*
import dev.offlineoffice.app.data.TabEntity
import dev.offlineoffice.app.data.GrantType
import dev.offlineoffice.app.doc.DocumentKind
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.material3.Text
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import dev.offlineoffice.app.data.Settings
import dev.offlineoffice.app.ui.DrawCheck
import dev.offlineoffice.app.ui.RecentMotion
import java.io.File
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FilesFirstHomeTest : MotionFixture() {
    @Test fun drawerAndBlankFile(){
        Robolectric.buildActivity(MainActivity::class.java).setup().use{c->
            val root=c.get().window.decorView
            fun settle(){repeat(5){idle(250)}}
            fun has(v:View,text:String):Boolean {
                val tree=compose(v)?.second?:return false
                return find(tree){it.config.getOrNull(SemanticsProperties.Text).orEmpty().any{t->t.text==text}}!=null
            }
            fun icon(name:String){
                val tree=checkNotNull(compose(root)).second
                val item=checkNotNull(find(tree){name in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()}){name}
                assertTrue(item.config[SemanticsActions.OnClick].action!!.invoke())
                settle()
            }
            settle()
            image(root,"files-first")
            assertFalse(has(root,"Meeting notes"))
            icon("Templates")
            for (frame in 1..32) { if (has(root,"Meeting notes")) break; Thread.sleep(20); idle(80) }
            image(root,"templates-open")
            for(t in listOf("Meeting notes","Monthly budget","Project update","Daily planner","Blank document"))assertTrue(t,has(root,t))
            icon("Close templates")
            assertFalse(has(root,"Meeting notes"))
            image(root,"after-drawer")
            val home=checkNotNull(compose(root)).first
            touch(home,home.width*.83f,home.height*.94f)
            settle()
            fun select(label:String){
                val tree=checkNotNull(compose(root)).second
                val button=checkNotNull(find(tree){it.config.contains(SemanticsActions.OnClick) &&
                    it.config.getOrNull(SemanticsProperties.Text).orEmpty().any{t->t.text==label}}){label}
                assertTrue(button.config[SemanticsActions.OnClick].action!!.invoke())
            }
            image(root,"new-menu")
            assertTrue(has(root,"New document"))
            select("More formats")
            settle()
            assertTrue(has(root,"Empty file…"))
            icon("Close new document")
            assertFalse(has(root,"More formats"))
            assertFalse(has(root,"Empty file…"))
            assertFalse(has(root,"New document"))
            assertNull(shadowOf(c.get()).nextStartedActivity)
            touch(home,home.width*.83f,home.height*.94f)
            select("Word")
            idle(180)
            image(root,"new-fill")
            settle()
            val request=checkNotNull(shadowOf(c.get()).nextStartedActivity){"No create picker"}
            assertEquals(android.content.Intent.ACTION_CREATE_DOCUMENT,request.action)
            assertEquals("application/vnd.openxmlformats-officedocument.wordprocessingml.document",request.type)
            assertNull(shadowOf(c.get()).nextStartedActivity)
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OutputPaletteHomeTest : MotionFixture() {
    @Test fun amoledOutput(){
        Robolectric.buildActivity(androidx.activity.ComponentActivity::class.java).setup().use{c->
            c.get().setContent{ AppTheme(true,true){ ConversionPages({}){} } }
            repeat(5){idle()}
            val wm=Class.forName("android.view.WindowManagerGlobal")
            val views=wm.getDeclaredField("mViews").apply{isAccessible=true}.get(wm.getMethod("getInstance").invoke(null)) as List<*>
            val dialog=views.last() as View
            val shot=image(dialog,"convert-amoled")
            assertEquals(android.graphics.Color.BLACK,shot.getPixel(4,shot.height/10))
            assertNotEquals(android.graphics.Color.BLACK,shot.getPixel(shot.width/2,shot.height/4))
        }
    }
}
