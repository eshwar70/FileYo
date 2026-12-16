// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Minimal WordprocessingML, one editable paragraph per input line. */
internal fun writeTextDocument(file: File, pages: List<String>) {
    require(pages.any { it.isNotBlank() }) { "No readable text found. Try a clearer image or a PDF with selectable text." }
    ZipOutputStream(file.outputStream().buffered()).use { zip ->
        fun part(path: String, content: String) {
            zip.putNextEntry(ZipEntry(path))
            zip.write(content.toByteArray())
            zip.closeEntry()
        }
        part("[Content_Types].xml", """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/></Types>""")
        part("_rels/.rels", """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/></Relationships>""")
        zip.putNextEntry(ZipEntry("word/document.xml"))
        val xml = zip.bufferedWriter()
        xml.write("""<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>""")
        pages.forEachIndexed { index, text ->
            text.trimEnd().lineSequence().forEachIndexed { lineIndex, line ->
                xml.write("<w:p>")
                if (index > 0 && lineIndex == 0) xml.write("<w:pPr><w:pageBreakBefore/></w:pPr>")
                xml.write("""<w:r><w:t xml:space="preserve">""")
                xml.write(line.filter { it >= ' ' && it < '\uFFFE' || it == '\t' }
                    .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                    .replace("\t", "</w:t><w:tab/><w:t xml:space=\"preserve\">"))
                xml.write("</w:t></w:r></w:p>")
            }
        }
        xml.write("</w:body></w:document>")
        xml.flush()
        zip.closeEntry()
    }
}
