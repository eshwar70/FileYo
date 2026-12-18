// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import org.junit.Test
import org.junit.Assert.*
import java.io.*
import java.util.zip.*

class AttachmentExtraTest {
    private fun zip(vararg parts:Pair<String,String>):ByteArray {
        val buffer=ByteArrayOutputStream()
        ZipOutputStream(buffer).use{z->
            for((name,body) in parts){
                z.putNextEntry(ZipEntry(name))
                z.write(body.toByteArray())
                z.closeEntry()
            }
        }
        return buffer.toByteArray()
    }

    @Test fun hashesRequireCompleteReads(){
        assertNull(attachmentHash("hey".byteInputStream(),2L))
        assertEquals(attachmentHash("hey".byteInputStream(),3L),attachmentHash("hey".byteInputStream(),5L))
        assertNotEquals(attachmentHash("hey".byteInputStream(),3L),attachmentHash("hi".byteInputStream(),3L))
    }
    @Test fun namedConflicts(){
        val f=File("src/main/assets/templates/planner.pdf")
        assertThrows(IOException::class.java){checkAttachment(f,"renamed.docx")}
        for(file in f.parentFile!!.listFiles()!!) if(file.isFile)checkAttachment(file,file.name)
    }
    @Test fun pathAndIntegrity(){
        for(p in listOf("C:/escape","../outside","/root","sub/../file","a/./b","\\path","a//b","dir/".repeat(9)+"file"))
            assertFalse(p,safeArchivePath(p))
        val bytes=zip("../outside" to "bad", "safe/path.txt" to "ok")
        val entries=previewContents("file.zip",bytes.inputStream()).parts
        assertNull(entries.first().member)
        assertEquals("ok",extractMember(bytes.inputStream(),entries[1].member!!,entries[1].label).decodeToString())
        assertThrows(IllegalArgumentException::class.java){extractMember(bytes.inputStream(),1,"other")}
    }
    @Test fun ebookSpine(){
        val metadata="""<item id="b" href="b.xhtml"/><item id="a" href="a.xhtml"/><spine><itemref idref="a"/><itemref idref="b"/></spine>"""
        val bytes=zip("text/b.xhtml" to "second","package.opf" to metadata,"text/a.xhtml" to "first")
        assertEquals(listOf("first","second"),previewContents("book.epub",bytes.inputStream()).parts.map{it.text})
    }
    @Test fun safeNestedMime(){
        val raw="Content-Type: multipart/mixed; boundary=B\n\n--B\nContent-Type: multipart/alternative; boundary=A\n\n--A\nContent-Type: text/plain\n\nhello\n--A--\n--B\nContent-Type: application/pdf\nContent-Disposition: attachment; filename=doc.pdf\nContent-Transfer-Encoding: base64\n\nJVBERi0=\n--B--"
        val parts=previewContents("message.eml",raw.byteInputStream()).parts
        assertTrue(parts[0].text.contains("hello"))
        assertEquals("%PDF-",parts[1].attached!!.decodeToString())
    }
    @Test fun specialistSamples(){
        val files=mapOf("odg" to ("content.xml" to "<text:p>Sample</text:p>"),"vsdx" to ("visio/pages/page1.xml" to "<Text><cp/>Sample</Text>"),"xps" to ("1.fpage" to """<Glyphs UnicodeString="Sample"/>"""))
        for((ext,entry)in files)assertEquals("Sample",previewContents("test.$ext",zip(entry).inputStream()).parts.single().text)
        val dxf="0\nSECTION\n2\nENTITIES\n0\nLINE\n10\n1.0\n20\n2\n11\n3\n21\n4\n0\nENDSEC\n"
        assertEquals(DxfLine(1f,2f,3f,4f),previewDxf(dxf,false).parts.single().drawing.single())
    }
    @Test fun multipageTiff(){
        val bytes=java.util.Base64.getDecoder().decode("SUkqAAgAAAAKAAABBAABAAAAAgAAAAEBBAABAAAAAgAAAAIBAwADAAAAhgAAAAMBAwABAAAAAQAAAAYBAwABAAAAAgAAABEBBAABAAAAjAAAABUBAwABAAAAAwAAABYBBAABAAAAAgAAABcBBAABAAAADAAAABwBAwABAAAAAQAAAKgAAAAIAAgACAAMFyIMFyIMFyIMFyIAAAAAAAAAAElJKgAIAAAACQAAAQQAAQAAAAMAAAABAQQAAQAAAAEAAAACAQMAAQAAAAgAAAADAQMAAQAAAAEAAAAGAQMAAQAAAAEAAAARAQQAAQAAABoBAAAWAQQAAQAAAAEAAAAXAQQAAQAAAAMAAAAcAQMAAQAAAAEAAAAAAAAAxsbGAAAA")
        val pages=previewContents("sample.tif",bytes.inputStream()).parts
        assertEquals(2,pages.size)
        assertEquals(0xff0c1722.toInt(),pages[0].raster!!.pixels.last())
        assertEquals(0xffc6c6c6.toInt(),pages[1].raster!!.pixels.first())
        assertThrows(IllegalArgumentException::class.java){previewTiff(bytes.copyOf(23))}
    }
}
