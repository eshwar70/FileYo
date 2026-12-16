// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.scan

import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ScanPdfTest {
    @get:Rule val temp = TemporaryFolder()

    // The stream writer accepts opaque binary data. Real JPEGs are checked by checks/scan_pdf.py.
    private fun photo(name: String) = temp.newFile(name).apply {
        writeBytes(byteArrayOf(-1, -40, -1, 0, 1, 10, 13, -1, -39))
    }

    @Test fun orderedPagesHaveAccurateByteOffsets() {
        val portrait = ScanPage(photo("a.jpg"),72,96,listOf(ScanWord("Café",4,4,60,14)))
        val landscape = ScanPage(photo("b.jpg"),96,72,emptyList())
        val output = temp.newFile("out.pdf")
        ScanPdf.write(listOf(portrait,landscape),output)
        val pdf = output.readText(Charsets.ISO_8859_1)
        assertTrue(pdf.startsWith("%PDF-"))
        assertTrue(pdf.indexOf("/MediaBox [0 0 631.5 842]") in 0 until pdf.indexOf("/MediaBox [0 0 842 631.5]"))
        val xref = pdf.substringAfterLast("startxref\n").substringBefore('\n').toInt()
        assertTrue(pdf.startsWith("xref\n",xref))
        val lines = pdf.substring(xref).lines()
        val count = lines[1].substringAfter(' ').toInt()
        assertEquals(10,count)
        for (id in 1 until count) {
            val offset = lines[id+2].take(10).toInt()
            assertTrue("xref entry $id",pdf.startsWith("$id 0 obj\n",offset))
        }
        assertTrue(pdf.endsWith("%%EOF\n"))
    }

    @Test fun invisibleTextEscapesDelimitersAndRejectsInvalidBoxes() {
        val words = listOf(ScanWord("A(B)\\C",3,4,55,23), ScanWord("bad1",-1,1,5,5),
            ScanWord("bad2",5,5,3,8), ScanWord("bad3",2,3,18,128),
            ScanWord("bad4\rBT",1,1,9,8), ScanWord("bad5☃",1,1,9,8))
        val output = temp.newFile("out.pdf")
        ScanPdf.write(listOf(ScanPage(photo("p.jpg"),72,96,words)),output)
        val pdf = output.readText(Charsets.ISO_8859_1)
        assertTrue(pdf.contains("3 Tr "))
        assertTrue(pdf.contains("(A\\(B\\)\\\\C) Tj"))
        assertFalse(pdf.contains("bad"))
    }

    @Test fun rejectsMissingPhotosAndEmptyScans() {
        val output = temp.newFile("out.pdf")
        assertThrows(IllegalArgumentException::class.java) { ScanPdf.write(emptyList(),output) }
        val empty = ScanPage(temp.newFile("empty.jpg"),20,30,emptyList())
        for (invalid in listOf(empty, empty.copy(image=photo("real.jpg"),height=0))) {
            assertThrows(IllegalArgumentException::class.java) { ScanPdf.write(listOf(invalid),output) }
        }
    }
}
