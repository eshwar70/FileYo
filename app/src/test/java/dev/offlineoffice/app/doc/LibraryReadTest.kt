package dev.offlineoffice.app.doc

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class LibraryReadTest {
    @Test fun previewsWithoutExtraction() {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            zip.putNextEntry(ZipEntry("../outside.html"))
            zip.write("<p>Chapter &amp; verse</p>".toByteArray())
            zip.closeEntry()
        }
        val book = previewContents("file.epub",bytes.toByteArray().inputStream())
        assertEquals("Chapter & verse",book.parts.single().text)
    }

    @Test fun rejectsExcessiveEntries() {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            repeat(501) {
                zip.putNextEntry(ZipEntry("$it.txt"))
                zip.closeEntry()
            }
        }
        val book = previewContents("file.zip",bytes.toByteArray().inputStream())
        assertEquals(500,book.parts.size)
        assertTrue(book.note.contains("Partial"))
    }

    @Test fun basicMultipartEmail() {
        val input = "Subject: Bill\r\nContent-Type: multipart/mixed; boundary=q\r\n\r\n--q\r\nContent-Type: text/plain\r\nContent-Transfer-Encoding: base64\r\n\r\nSGVsbG8=\r\n--q--"
        val part = previewContents("sample.eml",input.byteInputStream()).parts.single()
        assertTrue(part.text.contains("Hello"))
        assertTrue(part.text.contains("Bill"))
    }

    @Test fun previewFieldsAndCloud() {
        val text = "FN:Pat\r\nPHOTO:abc\r\nSUMMARY:Event"
        for (ext in listOf("ics","vcf")) {
            val part = previewContents("sample.$ext",text.byteInputStream()).parts.single()
            assertTrue(part.text.contains("Pat"))
            assertFalse(part.text.contains("abc"))
        }
        val part = previewContents("sample.gsheet",text.byteInputStream()).parts.single()
        assertTrue(part.text.contains("Export"))
    }
}
