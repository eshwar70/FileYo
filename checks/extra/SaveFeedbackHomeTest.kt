package dev.offlineoffice.app

import android.app.Activity
import dev.offlineoffice.app.doc.convert
import dev.offlineoffice.app.doc.Conversion
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import dev.offlineoffice.app.ui.ConvertFiles
import java.io.File
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35],qualifiers="w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class SaveFixture {
    protected fun drive(){
        Snapshot.sendApplyNotifications()
        shadowOf(Looper.getMainLooper()).idleFor(160,TimeUnit.MILLISECONDS)
        Thread.sleep(20)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RoutesHomeTest : SaveFixture(){
    @Test fun officePickerRoutes(){
        val app=RuntimeEnvironment.getApplication() as OfficeApp
        val show=mutableStateOf(true)
        Robolectric.buildActivity(ComponentActivity::class.java).setup().use{ c->
            val a=c.get()
            val resolver=shadowOf(a.contentResolver)
            a.setContent{ConvertFiles(app.tabs,show.value,{show.value=false},{fail(it)},savedCopy={fail("Canceled")})}
            val wm=Class.forName("android.view.WindowManagerGlobal")
            val manager=wm.getMethod("getInstance").invoke(null)
            fun tap(label:String){
                repeat(6){drive()}
                val views=wm.getDeclaredField("mViews").apply{isAccessible=true}.get(manager) as List<*>
                assertTrue(label,clickLabel(views.last() as View,label))
            }
            for((label,mime) in listOf("Word to PDF" to "wordprocessingml.document","Excel to PDF" to "spreadsheetml.sheet",
                "PowerPoint to PDF" to "presentationml.presentation","Word to Excel" to "wordprocessingml.document")){
                show.value=true
                if(label=="Word to Excel"){
                    tap("Next")
                    repeat(5){drive()}
                    assertNull(shadowOf(a).nextStartedActivity)
                }
                tap(label)
                repeat(4){drive()}
                val picker=checkNotNull(shadowOf(a).nextStartedActivity){label}
                assertEquals(Intent.ACTION_OPEN_DOCUMENT,picker.action)
                assertTrue(picker.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE,false))
                assertTrue(label,picker.getStringArrayExtra(Intent.EXTRA_MIME_TYPES).orEmpty().any{it.endsWith(mime)})
                shadowOf(a).receiveResult(picker,Activity.RESULT_CANCELED,null)
                repeat(4){drive()}
            }
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SaveFeedbackHomeTest : SaveFixture(){
    @Test fun verifiedOnly(){
        val app=RuntimeEnvironment.getApplication() as OfficeApp
        val input=Uri.fromFile(File(app.cacheDir,"sample.docx").apply{
            java.util.zip.ZipOutputStream(outputStream()).use{zip->
                zip.putNextEntry(java.util.zip.ZipEntry("word/document.xml"))
                zip.write("""<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body><w:tbl><w:tr><w:tc><w:p><w:r><w:t>Feedback</w:t></w:r></w:p></w:tc></w:tr></w:tbl></w:body></w:document>""".toByteArray())
                zip.closeEntry()
            }
        })
        val output=Uri.parse("content://test.local/result.xlsx")
        val result=File(app.cacheDir,"written.xlsx")
        val show=mutableStateOf(true)
        var checks=0
        val messages=mutableListOf<String>()
        Robolectric.buildActivity(ComponentActivity::class.java).setup().use{ c->
            val a=c.get()
            val resolver=shadowOf(a.contentResolver)
            a.setContent{
                ConvertFiles(app.tabs,show.value,{show.value=false},{messages.add(it)},savedCopy={checks++})
            }
            var code=0
            fun next():Intent{
                repeat(540){
                    drive()
                    shadowOf(a).nextStartedActivityForResult?.let{code=it.requestCode;return it.intent}
                }
                error("No picker. $messages. Cache: ${app.cacheDir.list()?.toList()}")
            }
            fun convert():Intent {
                show.value=true
                repeat(6){drive()}
                val wm=Class.forName("android.view.WindowManagerGlobal")
                val views=wm.getDeclaredField("mViews").apply{isAccessible=true}.get(wm.getMethod("getInstance").invoke(null)) as List<*>
                repeat(1){
                    assertTrue(clickLabel(views.last() as View,"Next"))
                    repeat(14){drive()}
                }
                assertTrue(clickLabel(views.last() as View,"Word to Excel"))
                val picker=next()
                assertEquals(Intent.ACTION_OPEN_DOCUMENT,picker.action)
                assertTrue(a.activityResultRegistry.dispatchResult(code,listOf(input)))
                return next().also{assertEquals(Intent.ACTION_CREATE_DOCUMENT,it.action)}
            }
            val first=convert()
            assertTrue(a.activityResultRegistry.dispatchResult<Uri?>(code,null))
            repeat(5){drive()}
            assertEquals(0,checks)
            resolver.registerOutputStreamSupplier(output){result.outputStream()}
            resolver.registerInputStreamSupplier(output){"stale".byteInputStream()}
            val second=convert()
            assertTrue(a.activityResultRegistry.dispatchResult(code,output))
            repeat(50){if(messages.none{it.contains("Could not verify")})drive()}
            assertTrue(messages.toString(),messages.any{it.contains("Could not verify")})
            assertEquals(0,checks)
            resolver.registerInputStreamSupplier(output){result.inputStream()}
            val third=convert()
            assertTrue(a.activityResultRegistry.dispatchResult(code,output))
            repeat(100){if(checks==0)drive()}
            assertEquals(messages.toString(),1,checks)
            assertTrue(result.length()>0)
        }
    }
}
