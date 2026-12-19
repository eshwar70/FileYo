// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import java.io.File
import java.util.zip.*
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ConversionExtrasTest {
    @get:Rule val temp=TemporaryFolder()

    @Test fun docxOutlinePreservesText(){
        val original=temp.newFile()
        writeTextDocument(original,listOf("A & B\n<script>alert(1)</script>"))
        val lines=original.inputStream().use{wordOutline(it)}
        assertTrue(lines.contains("A & B"))
        assertTrue(lines.contains("<script>alert(1)</script>"))
    }

    @Test fun slideRelationshipsAndEditableText(){
        val result=temp.newFile()
        File("src/main/assets/templates/blank.pptx").inputStream().use {
            outlineDeck(it,"# Title\nBody & details\n## Next\n<review>",result)
        }
        val outline=presentationOutline(result)
        assertTrue(outline.first().contains("Body & details"))
        assertTrue(outline.last().contains("<review>"))
        ZipFile(result).use{z->
            val parser=DocumentBuilderFactory.newInstance().apply{isNamespaceAware=true}.newDocumentBuilder()
            fun xml(path:String)=z.getInputStream(z.getEntry(path)).use{parser.parse(it)}
            assertEquals(2,xml("ppt/presentation.xml").getElementsByTagNameNS("*","sldId").length)
            assertTrue(xml("ppt/slides/slide1.xml").documentElement.textContent.contains("Body & details"))
            assertTrue(xml("ppt/slides/slide2.xml").documentElement.textContent.contains("<review>"))
            val refs=xml("ppt/_rels/presentation.xml.rels").getElementsByTagNameNS("*","Relationship")
            assertTrue((0 until refs.length).any{refs.item(it).attributes.getNamedItem("Target").nodeValue=="slides/slide2.xml"})
        }
    }

    @Test fun sparseColumnsRemainAligned(){
        val sheet=RowBook.Sheet("Demo",mapOf(1 to listOf(RowBook.Field("sheet#C1","007",false,true))))
        assertEquals(listOf(listOf("","","007")),sheetRows(sheet))
    }

    @Test fun unsafeXmlRefused(){
        val source=temp.newFile()
        ZipOutputStream(source.outputStream()).use{
            it.putNextEntry(ZipEntry("word/document.xml"))
            it.write("<!DOCTYPE a><a/>".toByteArray())
        }
        assertThrows(IllegalArgumentException::class.java){source.inputStream().use{wordOutline(it)}}
    }

    private fun ebook(encrypted:Boolean=false,skip:Boolean=false,oversize:Boolean=false):File{
        val file=temp.newFile()
        ZipOutputStream(file.outputStream()).use { z->
            fun part(name:String,text:String){
                z.putNextEntry(ZipEntry(name))
                z.write(text.toByteArray())
                z.closeEntry()
            }
            part("book/content.opf","""<package xmlns="http://www.idpf.org/2007/opf"><manifest><item id="A" href="a.xhtml"/><item id="B" href="b.xhtml"/></manifest><spine><itemref idref="B"/><itemref idref="A"/></spine></package>""")
            part("book/a.xhtml","<p>First</p>")
            if(!skip)part("book/b.xhtml",if(oversize)"X".repeat(60001) else "<p>Second</p>")
            if(encrypted)part("META-INF/encryption.xml","<encryption/>")
        }
        return file
    }

    @Test fun epubSpineOrdering(){
        assertEquals("Second\n\nFirst",epubText(ebook()))
    }

    @Test fun incompleteBooksAreNotExported(){
        listOf(ebook(encrypted=true),ebook(skip=true),ebook(oversize=true)).forEach{
            assertThrows(IllegalArgumentException::class.java){epubText(it)}
        }
    }
}
