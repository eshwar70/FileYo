// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app

import android.graphics.*
import android.net.Uri
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.*
import dev.offlineoffice.app.data.Settings
import dev.offlineoffice.app.doc.Conversion
import dev.offlineoffice.app.doc.convert
import dev.offlineoffice.app.doc.compareLines
import dev.offlineoffice.app.doc.reviewFile
import dev.offlineoffice.app.ui.PhotoEdit
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ToolsHomeTest {
    @Test fun toolsPersistIndependentlyFromAutoSave() {
        val app = RuntimeEnvironment.getApplication()
        val initial = Settings(app)
        assertFalse(initial.versionHistory.value)
        assertFalse(initial.hideUnused.value)
        initial.setVersionHistory(true)
        initial.setHideUnused(true)
        val fresh = Settings(app)
        assertTrue(fresh.versionHistory.value)
        assertTrue(fresh.hideUnused.value)
        assertFalse(fresh.autoSave.value)
        fresh.setHideUnused(false)
        fresh.setAutoSave(true)
        assertTrue(Settings(app).versionHistory.value)
        assertFalse(Settings(app).hideUnused.value)
        fresh.setVersionHistory(false)
        assertTrue(Settings(app).autoSave.value)
        assertFalse(Settings(app).versionHistory.value)
    }

    @Test fun compareAndInspectOfficeStreams() = runBlocking {
        val app = RuntimeEnvironment.getApplication()
        suspend fun inspect(name: String, source: String = name) = Uri.parse("content://test.office/$name").let { uri ->
            shadowOf(app.contentResolver).registerInputStreamSupplier(uri) { app.assets.open("templates/$source") }
            reviewFile(app, uri)
        }
        val word = inspect("meeting.docx")
        val duplicate = inspect("copy.docx", "meeting.docx")
        val sheet = inspect("budget.xlsx")
        val slides = inspect("project.pptx")
        assertTrue(word.body, "Meeting notes" in word.body)
        assertTrue(sheet.body, "Groceries" in sheet.body && "=B5-C5" in sheet.body)
        assertTrue(sheet.details, "formulas" in sheet.details)
        assertTrue(slides.body, "Project update" in slides.body)
        assertEquals(word.hash, duplicate.hash)
        assertNotEquals(word.hash, slides.hash)
        assertTrue(compareLines(word.body, duplicate.body).startsWith("No extracted line differences"))
        val diff = compareLines(word.body, slides.body)
        assertTrue(diff, diff.lines().any { it.startsWith("− ") && "Meeting notes" in it })
        assertTrue(diff, diff.lines().any { it.startsWith("+ ") && "Project update" in it })
    }

    @Test fun rotateCropMirrorAndExportLosslessly() {
        val colors = intArrayOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW, Color.CYAN, Color.MAGENTA)
        val src = Bitmap.createBitmap(colors, 3, 2, Bitmap.Config.ARGB_8888)
        val rotated = PhotoEdit(angle=90).render(src)
        val stream = ByteArrayOutputStream()
        assertTrue(rotated.compress(Bitmap.CompressFormat.PNG, 100, stream))
        val result = BitmapFactory.decodeByteArray(stream.toByteArray(), 0, stream.size())
        assertEquals(2, result.width)
        assertEquals(3, result.height)
        for (i in colors.indices) assertEquals(colors[i], result.getPixel(1-i/3, i%3))
        val crop = PhotoEdit(x=0.34f..1f, mirror=true).render(src)
        assertEquals(2, crop.width)
        assertEquals(Color.BLUE, crop.getPixel(0,0))
        assertEquals(Color.CYAN, crop.getPixel(1,1))
        assertEquals(Color.RED, src.getPixel(0,0))
    }

    @Test fun convertLocalTextAndReopenExports() = runBlocking {
        val app = RuntimeEnvironment.getApplication() as OfficeApp
        val source = Uri.parse("content://test.local/amounts.csv")
        val csv = "ID,Value\n003,\"a,b\"\n004,=1+3"
        shadowOf(app.contentResolver).registerInputStreamSupplier(source) { csv.byteInputStream() }
        for (mode in listOf(Conversion.CSV_EXCEL,Conversion.CSV_JSON,Conversion.TEXT_WORD)) {
            val file = File(app.cacheDir,"test.${mode.extension}")
            try {
                mode.convert(app,app.tabs,listOf(source),file)
                if (mode == Conversion.CSV_JSON) {
                    val rows=org.json.JSONArray(file.readText())
                    assertEquals("003",rows.getJSONArray(1).getString(0))
                    assertEquals("a,b",rows.getJSONArray(1).getString(1))
                } else {
                    val result = Uri.parse("content://test.local/${file.name}")
                    shadowOf(app.contentResolver).registerInputStreamSupplier(result) { file.inputStream() }
                    val doc=reviewFile(app,result)
                    assertTrue(doc.body, "003" in doc.body && "=1+3" in doc.body)
                }
            } finally { file.delete() }
        }
    }

    @Test fun markdownAndDelimitedTextRoundTrip()=runBlocking {
        val app=RuntimeEnvironment.getApplication() as OfficeApp
        val uri=Uri.parse("content://test.local/records.txt")
        val dir=File(System.getProperty("folio.output")).apply {mkdirs()}
        for(kind in listOf(Conversion.MARKDOWN_WORD,Conversion.CSV_EXCEL)){
            val text=if(kind==Conversion.MARKDOWN_WORD)"# Records\n\n|ID|Date|\n|---|---|\n|0007|2026-02-18|" else "ID;Date\n0007;18/02/2026"
            shadowOf(app.contentResolver).registerInputStreamSupplier(uri){text.byteInputStream()}
            val out=File(dir,"round31.${kind.extension}")
            out.delete()
            kind.convert(app,app.tabs,listOf(uri),out,options=dev.offlineoffice.app.doc.TableImport(separator=";",dateOrder="DMY",dateColumns="2"))
            val destination=Uri.parse("content://test.local/${out.name}")
            shadowOf(app.contentResolver).registerInputStreamSupplier(destination){out.inputStream()}
            val body=reviewFile(app,destination).body
            assertTrue(body,body.contains("0007") && body.contains("2026-02-18"))
        }
    }

    @Test fun detectRealAttachmentsWithoutNameOrType() = runBlocking {
        val app = RuntimeEnvironment.getApplication()
        for (name in listOf("meeting.docx","budget.xlsx","project.pptx","planner.pdf")) {
            val uri=Uri.parse("content://test.local/${name.hashCode()}")
            shadowOf(app.contentResolver).registerInputStreamSupplier(uri) { app.assets.open("templates/$name") }
            val meta=dev.offlineoffice.app.doc.FileAccess(app).meta(uri)
            assertEquals(name.substringAfterLast('.'),meta.displayName.substringAfterLast('.'))
        }
    }

    private fun settle() {
        Snapshot.sendApplyNotifications()
        shadowOf(Looper.getMainLooper()).idleFor(500, TimeUnit.MILLISECONDS)
    }

    private fun labels(v: View): List<String> {
        val getter = v.javaClass.methods.firstOrNull { it.name == "getSemanticsOwner" && it.parameterCount == 0 }
        if (getter != null) {
            getter.isAccessible = true
            val owner = getter.invoke(v) as SemanticsOwner
            fun texts(node: SemanticsNode): List<String> =
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + node.children.flatMap(::texts)
            return texts(owner.rootSemanticsNode)
        }
        return if (v is ViewGroup) (0 until v.childCount).flatMap { labels(v.getChildAt(it)) } else emptyList()
    }

    @Test fun homeOpensDocumentTools() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val root = controller.get().window.decorView
            repeat(2) { settle() }
            root.draw(Canvas(Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)))
            val dp = root.resources.displayMetrics.density
            val time = SystemClock.uptimeMillis()
            for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                val event = MotionEvent.obtain(time, time+action*30L, action, 180*dp, 245*dp, 0)
                root.dispatchTouchEvent(event)
                event.recycle()
            }
            repeat(12) { settle(); Thread.sleep(50) }
            val wm = Class.forName("android.view.WindowManagerGlobal")
            val manager = wm.getMethod("getInstance").invoke(null)
            val views = wm.getDeclaredField("mViews").apply { isAccessible=true }.get(manager) as List<*>
            assertTrue("Tools opens a new window", views.size > 1)
            val dialog = views.last() as View
            val image = Bitmap.createBitmap(dialog.width,dialog.height,Bitmap.Config.ARGB_8888)
            dialog.draw(Canvas(image))
            val folder = File(System.getProperty("folio.output")).apply { mkdirs() }
            File(folder,"tools.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG,100,it) }
            val actual = labels(dialog)
            assertTrue(actual.toString(), actual.containsAll(listOf("Compare documents", "PDF organizer", "Edit a picture")))
        }
    }
}

// Find the visible row by its accessibility label, independent of font scale or wrapping.
fun clickLabel(v: View, label: String): Boolean {
    val getter = v.javaClass.methods.firstOrNull { it.name == "getSemanticsOwner" && it.parameterCount == 0 }
    if (getter != null) {
        getter.isAccessible = true
        fun search(node: SemanticsNode): Boolean {
            if (node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label }) {
                if (node.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke() == true) return true
            }
            return node.children.any(::search)
        }
        return search((getter.invoke(v) as SemanticsOwner).rootSemanticsNode)
    }
    return v is ViewGroup && (0 until v.childCount).any { clickLabel(v.getChildAt(it), label) }
}
