// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory

class ImportOptionsTest {
    @Test fun datesKeepLeadingZerosAndInvalidDates(){
        val table=TableImport(separator="|",dateOrder="DMY",dateColumns="2")
        assertEquals(listOf(listOf("001","2024-02-29"),listOf("=3+3","29/2/2023")),table.rows("001|29/2/2024\n=3+3|29/2/2023"))
        assertEquals("2025-12-03",TableImport(dateOrder="MDY",dateColumns="1").rows("12/3/2025").single().single())
    }
    @Test fun editableGrid(){
        val w=listOf(TableWord("A",5f,10f,10f,20f),TableWord("B",80f,10f,88f,20f))
        assertEquals(listOf("A","","B"),TableImport(boundaries="20,70").grid(w,100f).single())
        assertTrue(runCatching { TableImport(boundaries="50,20").edges() }.isFailure)
    }
    @Test fun csvFormulaGuard(){
        assertEquals("\"'  =1\"",csvCell("  =1"))
        assertEquals("\"a,b\"",csvCell("a,b"))
        assertEquals("\"x\"\"y\"",csvCell("x\"y"))
    }
    @Test fun letterRange() {
        val m=LetterMerge.parse("Name\nA\nB\nC")
        assertEquals(listOf("B","C","A"),m.select("2-3,1,2").letters("{{Name}}"))
        assertTrue(runCatching{m.select("0-3")}.isFailure)
    }
    @Test fun wordTableAndHeading(){
        val f=File.createTempFile("doc",".docx")
        try {
            writeTextDocument(f,listOf("# Hello\n- Note\n| x | y |\n| --- | --- |\n| 1 | 2 & 3 |"),markdown=true)
            ZipFile(f).use { z->
                val doc=DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(z.getInputStream(z.getEntry("word/document.xml")))
                assertEquals(4,doc.getElementsByTagName("w:tc").length)
                assertEquals(1,doc.getElementsByTagName("w:b").length)
                assertTrue(doc.documentElement.textContent.contains("2 & 3"))
            }
        } finally {f.delete()}
    }
}
