// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
class FallbackTest {
    @get:Rule val dir=TemporaryFolder()
    @Test fun pdfOffsetsAndEscaping(){
        val file=dir.newFile()
        basicTextPdf(file,"# A (title)\n"+"Some \\ text\n".repeat(140),true)
        val raw=file.readText()
        assertTrue("/Count 3" in raw)
        assertTrue("A \\(title\\)" in raw)
        assertTrue("Some \\\\ text" in raw)
        val offset=raw.substringAfterLast("startxref\n").substringBefore('\n').toInt()
        assertTrue(raw.startsWith("xref",offset))
        raw.substring(offset).lines().drop(3).takeWhile{it.endsWith(" n ")}.forEachIndexed{i,row->
            assertTrue(raw.startsWith("${i+1} 0 obj",row.take(10).toInt()))
        }
        assertThrows(IllegalArgumentException::class.java){basicTextPdf(file,"文",false)}
        assertEquals(raw,file.readText())
    }
    @Test fun cleanupIsNarrow(){
        val expired=dir.newFile("convert-1234.pdf")
        val fresh=dir.newFile("convert-456.pdf")
        val draft=dir.newFile("draft.pdf")
        val other=dir.newFile("convert-me.pdf")
        for(f in listOf(expired,draft,other))assertTrue(f.setLastModified(10000))
        assertEquals(1,pruneTempExports(dir.root))
        assertFalse(expired.exists())
        assertTrue(fresh.exists() && draft.exists() && other.exists())
    }
}
