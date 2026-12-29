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
class NativePdfTest {
    @Test fun actualTextPdf()=kotlinx.coroutines.runBlocking{
        val app=RuntimeEnvironment.getApplication() as OfficeApp
        val file=File(app.cacheDir,"standalone.pdf")
        val input=Uri.fromFile(File(app.cacheDir,"plain.txt").apply{writeText("Text conversion")})
        Conversion.TEXT_PDF.convert(app,app.tabs,listOf(input),file)
        assertTrue(file.readBytes().take(5).toByteArray().decodeToString()=="%PDF-")
        val out = File(
            System.getProperty("folio.output")
                ?: File(System.getProperty("java.io.tmpdir"), "folio-pdf-test").path,
        ).apply { mkdirs() }
        file.copyTo(File(out,"text32.pdf"),true)
        dev.offlineoffice.app.doc.writeTextPdf(File(out,"md32.pdf"),"# Header (test)\n"+"Budget line\n".repeat(120),true)
    }
}
