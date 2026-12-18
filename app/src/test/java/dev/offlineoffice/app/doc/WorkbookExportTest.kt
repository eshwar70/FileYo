// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory

class WorkbookExportTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun preservesGapsAndWordGroups() {
        fun cell(text: String, x: Int, y: Int) = TableWord(text,x.toFloat(),y.toFloat(),x+15f,y+10f)
        val table = inferTable(listOf(cell("Blue",0,20), cell("pen",18,21),cell("Item",0,0),
            cell("Qty",60,0),cell("Amount",120,1),cell("012",120,20)))
        assertEquals(listOf(listOf("Item","Qty","Amount"),listOf("Blue pen","","012")),table)
    }

    @Test fun keepsLiteralTextAndPageBoundaries() {
        val file = folder.newFile("book.xlsx")
        runBlocking {
            exportWorkbook(file,2) {
                if (it == 0) listOf(listOf("001","=1+2","A&B <c>")) else listOf(List(27) { "z" })
            }
        }
        ZipFile(file).use { zip ->
            fun xml(path: String) = zip.getInputStream(zip.getEntry(path)).use {
                DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it)
            }
            assertEquals(2,xml("xl/workbook.xml").getElementsByTagName("sheet").length)
            val first = xml("xl/worksheets/sheet1.xml")
            assertEquals(0,first.getElementsByTagName("f").length)
            assertEquals("001=1+2A&B <c>",first.documentElement.textContent)
            val second = xml("xl/worksheets/sheet2.xml")
            assertEquals("AA1",second.getElementsByTagName("c").item(26).attributes.getNamedItem("r").nodeValue)
        }
    }

    @Test fun rejectsBlankOrOverlongData() {
        for (value in listOf("", "x".repeat(32768))) {
            assertThrows(IllegalArgumentException::class.java) {
                runBlocking { exportWorkbook(folder.newFile(),1) { listOf(listOf(value)) } }
            }
        }
    }
}
