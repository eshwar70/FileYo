// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app

import android.net.Uri
import dev.offlineoffice.app.doc.*
import java.io.File
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlinx.coroutines.runBlocking

/** Generate the input folder with checks/offline32.py before running. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class Library32Test {
    @Test fun officeDocuments() {
        val context=RuntimeEnvironment.getApplication() as OfficeApp
        val samples=File("../../samples32")
        val out=File(System.getProperty("folio.output"),"library32").apply{mkdirs()}
        for (n in 1..32) {
            val name="sample-"+n.toString().padStart(2,'0')
            for((ext,expected) in listOf("docx" to "Revision A","xlsx" to "B2","pptx" to "Report $n")){
                val file=File(samples,"$name.$ext")
                val uri=Uri.fromFile(file)
                check(file.isFile)
                val review=runBlocking{reviewFile(context,uri)}
                check(expected in review.body || expected in review.details){"Missing $expected in $file"}
                val op=when(ext){"docx"->Conversion.WORD_SLIDES;"pptx"->Conversion.PPT_WORD;else->continue}
                val dest=File(out,"$name.${op.extension}")
                runBlocking{op.convert(context,context.tabs,listOf(uri),dest)}
                check(dest.length()>0)
            }
        }
    }
}
