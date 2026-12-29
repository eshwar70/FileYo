// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private fun sanitizeXml(value: String, allowTab: Boolean): String {
    val sb = StringBuilder(value.length)
    var i = 0
    while (i < value.length) {
        val c = value[i]
        when {
            c.isHighSurrogate() -> {
                if (i + 1 < value.length && value[i + 1].isLowSurrogate()) {
                    sb.append(c).append(value[i + 1])
                    i += 2
                    continue
                }
            }
            c.isLowSurrogate() -> Unit
            c == '&' -> sb.append("&amp;")
            c == '<' -> sb.append("&lt;")
            c == '>' -> sb.append("&gt;")
            (c >= ' ' && c < '\uFFFE') || (allowTab && c == '\t') -> sb.append(c)
        }
        i++
    }
    return sb.toString()
}

/** Minimal WordprocessingML, one editable paragraph per input line. */
internal fun writeTextDocument(file: File, pages: List<String>, markdown:Boolean=false, grid:Boolean=false) {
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
            var tabular=false
            fun finishTable(){
                if(tabular)xml.write("</w:tbl>")
                tabular=false
            }
            if((markdown || grid) && index>0) xml.write("""<w:p><w:r><w:br w:type="page"/></w:r></w:p>""")
            text.trimEnd().lineSequence().forEachIndexed { lineIndex, raw ->
                val trimmed=raw.trim()
                val columns=when {
                    grid && '\t' in raw -> raw.split('\t')
                    markdown && trimmed.startsWith('|') && trimmed.endsWith('|') && trimmed.length>1 ->
                        markdownCells(trimmed)
                    else -> emptyList()
                }
                if(columns.size in 1..63){
                    if(markdown && columns.all{ it.matches(Regex(":?-{3,}:?")) }) return@forEachIndexed
                    if(!tabular){
                        xml.write("""<w:tbl><w:tblPr><w:tblW w:type="pct" w:w="5000"/><w:tblBorders>""")
                        for(border in listOf("top","left","bottom","right","insideH","insideV"))
                            xml.write("""<w:$border w:val="single" w:sz="4" w:color="CCCCCC"/>""")
                        xml.write("</w:tblBorders></w:tblPr><w:tblGrid>")
                        repeat(columns.size){xml.write("""<w:gridCol w:w="${9000/columns.size}"/>""")}
                        xml.write("</w:tblGrid>")
                        tabular=true
                    }
                    xml.write("<w:tr>")
                    for(value in columns){
                        val safe=sanitizeXml(value, allowTab = false)
                        xml.write("""<w:tc><w:p><w:r><w:t xml:space="preserve">$safe</w:t></w:r></w:p></w:tc>""")
                    }
                    xml.write("</w:tr>")
                    return@forEachIndexed
                }
                finishTable()
                val heading=if(markdown) raw.takeWhile{it=='#'}.length.takeIf{it in 1..6 && raw.getOrNull(it)==' '} else null
                val line=when {
                    heading!=null ->raw.drop(heading+1)
                    markdown->raw.replaceFirst(Regex("^([ \t]*)[-*+] +"),"$1• ")
                    else->raw
                }
                xml.write("<w:p>")
                if (index > 0 && lineIndex == 0 && !grid && !markdown) xml.write("<w:pPr><w:pageBreakBefore/></w:pPr>")
                xml.write("<w:r>")
                if(heading!=null)xml.write("""<w:rPr><w:b/><w:sz w:val="${42-heading*3}"/></w:rPr>""")
                xml.write("""<w:t xml:space="preserve">""")
                xml.write(sanitizeXml(line, allowTab = true)
                    .replace("\t", "</w:t><w:tab/><w:t xml:space=\"preserve\">"))
                xml.write("</w:t></w:r></w:p>")
            }
            finishTable()
        }
        xml.write("</w:body></w:document>")
        xml.flush()
        zip.closeEntry()
    }
}
