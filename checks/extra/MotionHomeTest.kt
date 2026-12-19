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
abstract class MotionFixture {
    @org.junit.Before fun frameClock(){
        org.robolectric.shadows.ShadowChoreographer.setPaused(true)
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16))
    }
    protected fun idle(ms:Long=500) {
        var remaining=ms
        while(remaining>0){
            val step=remaining.coerceAtMost(32)
            Snapshot.sendApplyNotifications()
            shadowOf(Looper.getMainLooper()).idleFor(step,TimeUnit.MILLISECONDS)
            remaining-=step
            Thread.sleep(3)
        }
    }

    protected fun compose(view:View):Pair<View,SemanticsNode>? {
        val method=view.javaClass.methods.firstOrNull { it.name=="getSemanticsOwner" && it.parameterCount==0 }
        if(method!=null) {
            method.isAccessible=true
            return view to (method.invoke(view) as SemanticsOwner).rootSemanticsNode
        }
        if(view is ViewGroup) for(i in 0 until view.childCount) compose(view.getChildAt(i))?.let {return it}
        return null
    }

    protected fun find(node:SemanticsNode,match:(SemanticsNode)->Boolean):SemanticsNode? {
        if(match(node)) return node
        for(child in node.children) find(child,match)?.let {return it}
        return null
    }

    protected fun image(root:View,name:String):Bitmap {
        val bitmap=Bitmap.createBitmap(root.width,root.height,Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        val folder=File(System.getProperty("folio.output")).apply { mkdirs() }
        File(folder,"$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
        return bitmap
    }

    protected fun touch(view:View,x:Float,y:Float,dx:Float=0f,dy:Float=0f,hold:Long=0L) {
        val start=SystemClock.uptimeMillis()
        fun event(action:Int,frac:Float) {
            val motion=MotionEvent.obtain(start,SystemClock.uptimeMillis(),action,x+dx*frac,y+dy*frac,0)
            motion.source=android.view.InputDevice.SOURCE_TOUCHSCREEN
            view.dispatchTouchEvent(motion)
            motion.recycle()
        }
        event(MotionEvent.ACTION_DOWN,0f)
        idle(24)
        if(hold>0){
            val duration=android.view.ViewConfiguration.getLongPressTimeout().toLong()+hold
            repeat((duration/40).toInt()){ Thread.sleep(40); idle(40) }
            image(view,"holding31")
        }
        if(dx!=0f || dy!=0f) for(i in 1..6) {
            event(MotionEvent.ACTION_MOVE,i/6f)
            idle(24)
            if(hold>0 && i==5)image(view,"drag31")
        }
        event(MotionEvent.ACTION_UP,1f)
        repeat(3){idle()}
    }

}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CarouselHomeTest : MotionFixture(){
    @Test fun conversionSwipeAndButtonSelection(){
        val chosen=mutableListOf<String>()
        Robolectric.buildActivity(androidx.activity.ComponentActivity::class.java).setup().use{c->
            c.get().setContent{
                dev.offlineoffice.app.ui.AppTheme(false){
                    dev.offlineoffice.app.ui.ConversionPages({}){chosen.add(it.name)}
                }
            }
            repeat(5){idle()}
            val wm=Class.forName("android.view.WindowManagerGlobal")
            val manager=wm.getMethod("getInstance").invoke(null)
            val views=wm.getDeclaredField("mViews").apply{isAccessible=true}.get(manager) as List<*>
            val dialog=views.last() as View
            fun label(text:String):SemanticsNode{
                val node=checkNotNull(compose(dialog)).second
                return checkNotNull(find(node){it.config.getOrNull(SemanticsProperties.Text).orEmpty().any{it.text==text}}){"Missing $text"}
            }
            fun tap(text:String){
                val p=label(text).boundsInRoot.center
                touch(checkNotNull(compose(dialog)).first,p.x,p.y)
                repeat(3){idle()}
            }
            image(dialog,"output-pdf")
            label("Create PDF")
            tap("Back")
            label("Create PNG")
            tap("Next")
            label("Create PDF")
            val wrapView=checkNotNull(compose(dialog)).first
            touch(wrapView,wrapView.width*.22f,wrapView.height*.68f,dx=wrapView.width*.62f)
            repeat(4){idle()}
            label("Create PNG")
            touch(wrapView,wrapView.width*.76f,wrapView.height*.68f,dx=-wrapView.width*.62f)
            repeat(4){idle()}
            label("Create PDF")
            assertTrue(chosen.isEmpty())
            val view=checkNotNull(compose(dialog)).first
            touch(view,view.width*.76f,view.height*.68f,dx=-view.width*.63f)
            repeat(6){idle()}
            image(dialog,"after-swipe")
            label("Create Excel")
            label("Word to Excel")
            assertTrue(chosen.isEmpty())
            image(dialog,"output-excel")
            tap("Next")
            label("Create Word")
            image(dialog,"output-word")
            tap("Back")
            label("Create Excel")
            val cardView=checkNotNull(compose(dialog)).first
            touch(cardView,cardView.width*.95f,cardView.height*.44f)
            label("Create Word")
            touch(cardView,cardView.width*.05f,cardView.height*.44f)
            label("Create Excel")
            touch(cardView,cardView.width*.5f,cardView.height*.6f,dy=-cardView.height*.26f)
            assertTrue(chosen.isEmpty())
            tap("PDF to Excel")
            assertEquals(listOf("PDF_EXCEL"),chosen)
        }
    }

}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EditorFrameHomeTest : MotionFixture(){
    @Test fun editorMotionTracksFrameChanges(){
        val active=androidx.compose.runtime.mutableStateOf<TabEntity?>(null)
        val one=TabEntity("a","file:///a.txt","A.txt",DocumentKind.TEXT,"text/plain",GrantType.PRIVATE_COPY,null,0,1L,1L)
        val two=one.copy(id="b",position=1,displayName="B.txt")
        Robolectric.buildActivity(androidx.activity.ComponentActivity::class.java).setup().use{ c->
            c.get().setContent{
                AppTheme(false){
                    DocumentMotion(active.value,active.value?.position ?: -1){
                        Column{
                            if(active.value==null)Text("Open fixture",Modifier.documentOrigin{active.value=one}.padding(22.dp))
                            else {
                                Text(active.value!!.displayName)
                                LoadingShimmer()
                                ErrorNotice("Test warning")
                                DrawCheck()
                            }
                        }
                    }
                }
            }
            val root=c.get().window.decorView
            repeat(4){idle()}
            assertTrue(clickLabel(root,"Open fixture"))
            for(delay in listOf(16L,11L,8L,16L)){
                org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(delay))
                idle(75)
            }
            idle()
            assertEquals(one,active.value)
            for(tab in listOf(two,one,null)){
                active.value=tab
                repeat(4){idle(100)}
                val text=tab?.displayName?:"Open fixture"
                assertNotNull(find(checkNotNull(compose(root)).second){it.config.getOrNull(SemanticsProperties.Text).orEmpty().any{it.text==text}})
            }
        }
    }

}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppearanceHomeTest : MotionFixture(){
    @Test fun appearanceChoices(){
        val app=RuntimeEnvironment.getApplication() as OfficeApp
        app.settings.setTheme(Settings.ThemeMode.LIGHT)
        Robolectric.buildActivity(MainActivity::class.java).setup().use{c->
            repeat(3){idle()}
            val root=c.get().window.decorView
            val (home,tree)=checkNotNull(compose(root))
            assertNull(find(tree){it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any{label->label in listOf("Settings","Light mode","Dark mode")}})
            val settings=checkNotNull(find(tree){"More" in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()})
            val point=settings.boundsInRoot.center
            assertTrue(settings.config[SemanticsActions.OnClick].action!!.invoke())
            repeat(5){idle(150)}
            val wm=Class.forName("android.view.WindowManagerGlobal")
            val manager=wm.getMethod("getInstance").invoke(null)
            val views=wm.getDeclaredField("mViews").apply{isAccessible=true}.get(manager) as List<*>
            assertTrue("Overflow opened",views.size>1)
            assertTrue("Settings menu action",clickLabel(views.last() as View,"Settings"))
            repeat(6){idle();Thread.sleep(30)}
            assertTrue("Settings open",views.size>1)
            val dialog=views.last() as View
            var before=image(dialog,"settings-LIGHT")
            for(mode in listOf(Settings.ThemeMode.DARK,Settings.ThemeMode.LIGHT,Settings.ThemeMode.AMOLED,Settings.ThemeMode.SYSTEM)){
                val (view,node)=checkNotNull(compose(dialog))
                val choice=checkNotNull(find(node){it.config.getOrNull(SemanticsProperties.Text).orEmpty().any{it.text==mode.label}}){"No ${mode.label}"}
                val pos=choice.boundsInRoot.center
                val t=SystemClock.uptimeMillis()
                for(action in listOf(MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP)){
                    val event=MotionEvent.obtain(t,t+action*30L,action,pos.x,pos.y,0)
                    view.dispatchTouchEvent(event)
                    event.recycle()
                }
                repeat(9){idle(28)}
                val mid=image(dialog,"wipe-${mode.name}")
                repeat(4){idle()}
                assertEquals(mode,Settings(app).theme.value)
                val after=image(dialog,"settings-${mode.name}")
                // Require both palettes on the same frame, new near the tap and old far below it.
                var near=0
                var far=0
                for(y in 0 until mid.height step 6)for(x in 0 until mid.width step 6){
                    val start=before.getPixel(x,y)
                    val end=after.getPixel(x,y)
                    if(start==end)continue
                    val dist=kotlin.math.hypot(pos.x-x,pos.y-y)
                    if(dist<mid.width*.22f && mid.getPixel(x,y)==end)near++
                    if(y>mid.height*.80f && mid.getPixel(x,y)==start)far++
                }
                assertTrue("No spreading fill for $mode ($near new, $far old)",near>80 && far>500)
                before=after
            }
            assertFalse(app.settings.darkPages.value)
        }
    }

}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MotionHomeTest : MotionFixture(){
    @Test fun swipeAndLongPressDispatchOnlyTheRequestedAction() {
        val actions=mutableListOf<String>()
        Robolectric.buildActivity(androidx.activity.ComponentActivity::class.java).setup().use { c ->
            c.get().setContent {
                Column(Modifier.fillMaxSize().padding(24.dp)) {
                    RecentMotion(Modifier.fillMaxWidth().height(72.dp),1,3,
                        {actions.add("share")},{actions.add("delete")},{actions.add("move $it")}) {
                        Row(Modifier.fillMaxSize().clickable{actions.add("open")}) { DrawCheck(); Text("Fixture.pdf") }
                    }
                }
            }
            val root=c.get().window.decorView
            repeat(3){idle()}
            image(root,"motion-row")
            val (view,node)=checkNotNull(compose(root))
            val row=checkNotNull(find(node){it.config.getOrNull(SemanticsActions.CustomActions)?.size==4})
            val box=row.boundsInRoot
            val x=box.center.x
            val y=box.center.y
            touch(view,x,y,dy=box.height*.9f)
            touch(view,x,y,dx=box.width*.14f)
            assertTrue(actions.isEmpty())
            touch(view,x,y,dx=box.width*.42f)
            touch(view,x,y,dx=-box.width*.42f)
            assertEquals(listOf("share","delete"),actions)
            touch(view,x,y,dy=box.height*.9f,hold=850)
            assertEquals(listOf("share","delete","move 2"),actions)
        }
    }
}
