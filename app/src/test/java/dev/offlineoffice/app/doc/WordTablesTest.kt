// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipFile
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder

class WordTablesTest {
    @get:Rule val temp = TemporaryFolder()
    private fun body(value: String) = """<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>$value</w:body></w:document>"""
    private fun table(value: String) = "<w:tbl><w:tr><w:tc>$value</w:tc></w:tr></w:tbl>"
    private fun text(value: String) = "<w:p><w:r><w:t>$value</w:t></w:r></w:p>"

    @Test fun sheetsAndMergedCellAlignment() {
        val first = table("""<w:tcPr><w:gridSpan w:val="2"/></w:tcPr>""" + text("A &amp; B") +
            text("Next") + "</w:tc><w:tc>" + text("003"))
        assertEquals(listOf(listOf(listOf("A & B\nNext", "", "003")), listOf(listOf("Sun"))),
            readWordTables(body(text("outside") + first + table(text("Sun")))))
    }

    @Test fun noTablesOrUnsafeMarkupFail() {
        for (xml in listOf(body(text("outside")), body(table(table(text("nested")))),
            "<!DOCTYPE doc>" + body(table(text("text"))),
            body(table("""<w:tcPr><w:gridSpan w:val="999999999"/></w:tcPr>""" + text("x"))))) {
            assertTrue(runCatching { readWordTables(xml) }.isFailure)
        }
    }

    @Test fun reopenSpreadsheetWithLiteralText() = runBlocking {
        val data = ByteArrayOutputStream()
        ZipOutputStream(data).use {
            it.putNextEntry(ZipEntry("word/document.xml"))
            it.write(body(table(text("=2+2")) + table(text("001"))).toByteArray())
            it.closeEntry()
        }
        val out = File(temp.root,"check.xlsx")
        wordTablesToExcel(data.toByteArray().inputStream(),temp.root,out)
        ZipFile(out).use { zip ->
            fun sheet(i: Int) = zip.getInputStream(zip.getEntry("xl/worksheets/sheet$i.xml")).bufferedReader().use { it.readText() }
            assertTrue(sheet(1).contains("=2+2"))
            assertFalse(sheet(1).contains("<f>"))
            assertTrue(sheet(2).contains("001"))
        }
        assertEquals(listOf(out),temp.root.listFiles()!!.toList())
    }
}
