// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app

import android.net.Uri
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import dev.offlineoffice.app.doc.*
import dev.offlineoffice.app.ui.*
import java.io.File
import java.util.zip.ZipFile
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w320dp-h720dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Conversion32HomeTest : MotionFixture(){
    @Test fun structuredConversions(){
        val app=RuntimeEnvironment.getApplication() as OfficeApp
        val out=File(System.getProperty("folio.output")).apply{mkdirs()}
        val word=File(out,"outline32.docx")
        writeTextDocument(word,listOf("# Intro\nRevenue & tax\n# Results\nMarch"))
        fun run(kind:Conversion,input:File,name:String):File {
            val dest=File(out,name+"."+kind.extension)
            runBlocking{kind.convert(app,app.tabs,listOf(Uri.fromFile(input)),dest)}
            check(dest.length()>0)
            return dest
        }
        val slides=run(Conversion.WORD_SLIDES,word,"outline32")
        assertEquals(2,speakerNotes(slides).size)
        val md=File(app.cacheDir,"input.md").apply{writeText("# Intro\nMarch\n# Results\nRevenue & tax")}
        val second=run(Conversion.MARKDOWN_SLIDES,md,"markdown32")
        assertEquals(2,speakerNotes(second).size)
        val outline=run(Conversion.PPT_WORD,slides,"back32")
        assertTrue(outline.inputStream().use{wordOutline(it)}.contains("March"))
        val input=File(app.cacheDir,"rows32.json").apply{writeText("""[{"Account":"0012","Amount":42},{"Account":"0001","Amount":15}]""")}
        val excel=run(Conversion.JSON_EXCEL,input,"records32")
        ZipFile(excel).use{assertNotNull(it.getEntry("xl/worksheets/sheet1.xml"))}
        val table=run(Conversion.XLSX_WORD,excel,"records32")
        assertTrue(table.inputStream().use{wordOutline(it)}.contains("0001"))
    }
    @Test fun narrowSearch(){
        val chosen=mutableListOf<Conversion>()
        Robolectric.buildActivity(ComponentActivity::class.java).setup().use{c->
            c.get().setContent{AppTheme(true,true){ConversionPages({}){chosen.add(it)}}}
            repeat(6){idle()}
            val wm=Class.forName("android.view.WindowManagerGlobal")
            val views=wm.getDeclaredField("mViews").apply{isAccessible=true}.get(wm.getMethod("getInstance").invoke(null)) as List<*>
            val root=views.last() as View
            image(root,"narrow32")
            val nextEdge=checkNotNull(find(checkNotNull(compose(root)).second) {
                it.config.getOrNull(SemanticsActions.OnClick)?.label=="Excel"
            })
            assertTrue(nextEdge.config[SemanticsActions.OnClick].action?.invoke()==true)
            repeat(4){idle()}
            assertTrue(clickLabel(root,"Find"))
            repeat(4){idle()}
            val tree=checkNotNull(compose(root)).second
            val field=checkNotNull(find(tree){it.config.contains(SemanticsActions.SetText)})
            assertTrue(field.config[SemanticsActions.SetText].action!!.invoke(AnnotatedString("JSON to Excel")))
            repeat(4){idle()}
            image(root,"unpin32")
            val pin=checkNotNull(find(checkNotNull(compose(root)).second) {
                "Pin JSON to Excel" in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
            })
            val center=pin.boundsInRoot.center
            touch(checkNotNull(compose(root)).first,center.x,center.y)
            repeat(3){idle()}
            assertTrue(chosen.isEmpty())
            assertTrue(c.get().getSharedPreferences("imagePdf",0).getStringSet("pinned",emptySet()).orEmpty().contains("JSON_EXCEL"))
            image(root,"search32")
            assertTrue(clickLabel(root,"JSON to Excel"))
            assertEquals(listOf(Conversion.JSON_EXCEL),chosen)
        }
    }
}
