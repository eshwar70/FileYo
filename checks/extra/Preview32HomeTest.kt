// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app

import android.content.Intent
import android.net.Uri
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import dev.offlineoffice.app.doc.writeTextDocument
import dev.offlineoffice.app.ui.ConvertFiles
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Preview32HomeTest : SaveFixture(){
    @Test fun previewCancelAndSavePicker(){
        val app=RuntimeEnvironment.getApplication() as OfficeApp
        app.getSharedPreferences("imagePdf",0).edit().putBoolean("previewCopy",true).commit()
        val input=File(app.cacheDir,"table.docx").apply{writeTextDocument(this,listOf("Label\tCount\nTest\t1"),grid=true)}
        val show=mutableStateOf(true)
        val messages=mutableListOf<String>()
        Robolectric.buildActivity(ComponentActivity::class.java).setup().use{c->
            val a=c.get()
            a.setContent{ConvertFiles(app.tabs,show.value,{show.value=false},{messages.add(it)},savedCopy={fail("Unexpected success")})}
            val wm=Class.forName("android.view.WindowManagerGlobal")
            val views=wm.getDeclaredField("mViews").apply{isAccessible=true}.get(wm.getMethod("getInstance").invoke(null)) as List<*>
            fun tap(name:String){
                repeat(8){drive()}
                for(i in 0..120){
                    if(clickLabel(views.last() as View,name))return
                    drive()
                }
                error("Missing $name. $messages")
            }
            fun stage(){
                show.value=true
                tap("Next")
                repeat(14){drive()}
                tap("Word to Excel")
                repeat(4){drive()}
                val picker=checkNotNull(shadowOf(a).nextStartedActivityForResult)
                assertEquals(Intent.ACTION_OPEN_DOCUMENT,picker.intent.action)
                assertTrue(a.activityResultRegistry.dispatchResult(picker.requestCode,listOf(Uri.fromFile(input))))
                repeat(15){drive()}
                assertNull(shadowOf(a).nextStartedActivityForResult)
            }
            stage()
            tap("Cancel")
            repeat(6){drive()}
            assertTrue(app.cacheDir.listFiles().orEmpty().none{it.name.startsWith("convert-")})
            assertNull(shadowOf(a).nextStartedActivityForResult)
            stage()
            tap("Save as")
            repeat(6){drive()}
            val save=checkNotNull(shadowOf(a).nextStartedActivityForResult)
            assertEquals(Intent.ACTION_CREATE_DOCUMENT,save.intent.action)
            assertTrue(a.activityResultRegistry.dispatchResult<Uri?>(save.requestCode,null))
            repeat(6){drive()}
            assertTrue(app.cacheDir.listFiles().orEmpty().none{it.name.startsWith("convert-")})
        }
    }
}
