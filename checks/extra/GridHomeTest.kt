// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app

import android.view.View
import androidx.compose.ui.semantics.*
import dev.offlineoffice.app.data.AppDatabase
import dev.offlineoffice.app.data.RecentEntity
import dev.offlineoffice.app.doc.DocumentKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GridHomeTest: MotionFixture() {
    @Test fun switchViewsAndTogglePreviews() {
        val app=RuntimeEnvironment.getApplication() as OfficeApp
        val db=app.tabs.javaClass.getDeclaredField("db").apply{isAccessible=true}.get(app.tabs) as AppDatabase
        val prefs=app.getSharedPreferences("homeView",0)
        prefs.edit().clear().commit()
        val now=System.currentTimeMillis()
        runBlocking(Dispatchers.IO) {
            db.recents().upsert(RecentEntity("content://fixture/one","Project.pdf",DocumentKind.PDF,"application/pdf",12000L,now,false,true))
            db.recents().upsert(RecentEntity("content://fixture/two","Budget.xlsx",DocumentKind.SPREADSHEET,null,8000L,now,false))
            assertEquals(setOf("Project.pdf","Budget.xlsx"),app.tabs.recents.first().map{it.displayName}.toSet())
        }
        Robolectric.buildActivity(MainActivity::class.java).setup().use{ c->
            val decor=c.get().window.decorView
            val wm=Class.forName("android.view.WindowManagerGlobal")
            val manager=wm.getMethod("getInstance").invoke(null)
            fun settle(){repeat(5){idle(250)}}
            fun has(text:String):Boolean{
                val ownerView=compose(decor)?.first?:return false
                val m=ownerView.javaClass.methods.first{it.name=="getSemanticsOwner" && it.parameterCount==0}
                m.isAccessible=true
                val tree=(m.invoke(ownerView) as SemanticsOwner).unmergedRootSemanticsNode
                return find(tree){it.config.getOrNull(SemanticsProperties.Text).orEmpty().any{t->t.text==text}}!=null
            }
            fun choose(label:String){
                val home=checkNotNull(compose(decor))
                val button=checkNotNull(find(home.second){it.config.getOrNull(SemanticsProperties.Text).orEmpty().any{t->t.text=="Recent"}}){"Recent menu"}
                val center=button.boundsInRoot.center
                touch(home.first,center.x,center.y)
                settle()
                val views=wm.getDeclaredField("mViews").apply{isAccessible=true}.get(manager) as List<*>
                assertTrue(label,clickLabel(views.last() as View,label))
                settle()
            }
            settle()
            for(i in 1..100){if(has("Budget.xlsx"))break;idle(100);Thread.sleep(25)}
            image(decor,"home32-initial")
            assertTrue("Budget.xlsx in initial list",has("Budget.xlsx"))
            choose("Grid view")
            image(decor,"home32-grid")
            assertTrue(prefs.getBoolean("grid",false))
            for(label in listOf("Starred","Today","Project.pdf","Budget.xlsx"))assertTrue(label,has(label))
            choose("Hide thumbnails")
            assertFalse(prefs.getBoolean("covers",true))
            choose("List view")
            assertFalse(prefs.getBoolean("grid",true))
            image(decor,"home32-list")
            assertTrue(has("Project.pdf"))
            assertFalse(has("Today"))
        }
    }
}
