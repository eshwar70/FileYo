package dev.offlineoffice.app.doc

import org.junit.Assert.*
import org.junit.Test
import java.io.*
import java.util.zip.*

class AttachmentTest {
    @Test fun anonymousFiles(){
        for(name in listOf("meeting.docx","budget.xlsx","project.pptx","planner.pdf","blank.odt","blank.ods","blank.odp","blank.rtf")){
            val file=File("src/main/assets/templates/$name")
            assertEquals(name,file.extension,file.inputStream().use{Attachment.probe(it)})
        }
    }
    @Test fun unrelatedBinaryStaysUnsupported(){
        for(bytes in listOf(byteArrayOf(),ByteArray(1024),"PK\u0003\u0004broken".toByteArray()))
            assertNull(Attachment.probe(bytes.inputStream()))
    }
    @Test fun entryLimit(){
        val data=ByteArrayOutputStream()
        ZipOutputStream(data).use{zip->
            zip.putNextEntry(ZipEntry("large"))
            zip.write(ByteArray(2*1024*1024))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("word/document.xml"))
            zip.closeEntry()
        }
        assertNull(Attachment.probe(data.toByteArray().inputStream()))
    }
    @Test fun diffTracksAddedRemovedAndChanged(){
        val diff=compareLines("a\nb\nx\nd","a\ny\nb\nc\nd")
        assertTrue(diff.contains("+ 2   y"))
        assertTrue(diff.contains("− 3   x"))
        assertTrue(diff.contains("+ 4   c"))
        assertFalse(diff.contains("   d"))
        assertTrue(compareLines("same","same").contains("No extracted"))
        assertTrue(compareLines("a\nb","a").contains("− 2"))
    }
    @Test fun labels(){
        val found=insights("Hello\nInvoice 123\n22/12/2026\nTotal 17\nEnd")
        assertTrue(found.contains("2 · Invoice 123"))
        assertTrue(found.contains("3 · 22/12"))
        assertFalse(found.contains("Hello"))
    }
}
