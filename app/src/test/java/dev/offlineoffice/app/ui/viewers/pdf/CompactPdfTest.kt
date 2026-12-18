// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui.viewers.pdf

import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CompactPdfTest {
    @get:Rule val temp = TemporaryFolder()

    // The stream writer accepts opaque binary data.
    private fun photo(name: String) = temp.newFile(name).apply {
        writeBytes(byteArrayOf(-1, -40, -1, 0, 1, 10, 13, -1, -39))
    }

    @Test fun orderedPagesHaveAccurateByteOffsets() {
        val portrait = ExportPage(photo("a.jpg"),72,96,listOf(ExportWord("Café",4,4,60,14)),612f,792f)
        val landscape = ExportPage(photo("b.jpg"),96,72,emptyList(),842f,595f)
        val output = temp.newFile("out.pdf")
        CompactPdf.write(listOf(portrait,landscape),output)
        val pdf = output.readText(Charsets.ISO_8859_1)
        assertTrue(pdf.startsWith("%PDF-"))
        assertTrue(pdf.indexOf("/MediaBox [0 0 612 792]") in 0 until pdf.indexOf("/MediaBox [0 0 842 595]"))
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
        val words = listOf(ExportWord("A(B)\\C",3,4,55,23), ExportWord("bad1",-1,1,5,5),
            ExportWord("bad2",5,5,3,8), ExportWord("bad3",2,3,18,128),
            ExportWord("bad4\rBT",1,1,9,8), ExportWord("bad5☃",1,1,9,8))
        val output = temp.newFile("out.pdf")
        CompactPdf.write(listOf(ExportPage(photo("p.jpg"),72,96,words,600f,800f)),output)
        val pdf = output.readText(Charsets.ISO_8859_1)
        assertTrue(pdf.contains("3 Tr "))
        assertTrue(pdf.contains("(A\\(B\\)\\\\C) Tj"))
        assertFalse(pdf.contains("bad"))
    }

    @Test fun losslessRedactionBlocksAccidentalOcr() {
        val raw=ExportPage(photo("raw"),72,96,listOf(ExportWord("Private",4,4,60,14)),612f,792f,true)
        assertThrows(IllegalArgumentException::class.java) { CompactPdf.write(listOf(raw),temp.newFile("out.pdf")) }
    }

    @Test fun rejectsMissingPhotosAndEmptyCopies() {
        val output = temp.newFile("out.pdf")
        assertThrows(IllegalArgumentException::class.java) { CompactPdf.write(emptyList(),output) }
        val empty = ExportPage(temp.newFile("empty.jpg"),20,30,emptyList(),200f,300f)
        for (invalid in listOf(empty, empty.copy(image=photo("real.jpg"),height=0))) {
            assertThrows(IllegalArgumentException::class.java) { CompactPdf.write(listOf(invalid),output) }
        }
    }

    @Test fun verifiesActualEmbeddedMaskAndRejectsUncoveredPixels() {
        val area=PixelBox(5,9,11,16)
        val masks=listOf(PixelBox(4,10,9,13))
        val raw=temp.newFile("clean")
        writeMaskedPixels(raw.outputStream(),area,masks,false) { _,row -> row.fill(0x123456) }
        val page=ExportPage(raw,6,7,emptyList(),60f,70f,true)
        val output=temp.newFile("final.pdf")
        val starts=CompactPdf.write(listOf(page,page),output)
        for(start in starts) {
            fun checkMask(boxes:List<PixelBox>) = output.inputStream().use {
                it.channel.position(start)
                verifyMaskedPixels(it,area,boxes)
            }
            checkMask(masks)
            assertThrows(IllegalStateException::class.java) { checkMask(listOf(area)) }
        }
    }

    @Test fun searchableRasterKeepsWords() {
        val raw=temp.newFile("scan")
        writeMaskedPixels(raw.outputStream(),PixelBox(0,0,100,100),emptyList(),false) { _,row -> row.fill(0xffffff) }
        val output=temp.newFile("scan.pdf")
        CompactPdf.write(listOf(ExportPage(raw,100,100,listOf(ExportWord("Test",6,6,60,40)),60f,70f,searchableRaster=true)),output)
        val data=output.readText(Charsets.ISO_8859_1)
        assertTrue("/FlateDecode" in data && "(Test) Tj" in data)
    }
}
