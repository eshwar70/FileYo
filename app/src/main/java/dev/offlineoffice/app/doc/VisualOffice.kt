// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.math.roundToInt

private const val DRAW = "http://schemas.openxmlformats.org/drawingml/2006"
private const val REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
private const val PPT = "http://schemas.openxmlformats.org/presentationml/2006/main"

/** Only accepts the bundled blank template. Each render writes one JPEG and releases its bitmap. */
internal suspend fun visualOffice(
    template: InputStream, file: File, slides: Boolean, ratios: List<Double>,
    render: suspend (Int, OutputStream) -> Unit
) {
    require(ratios.size in 1..250) { "Select 1 to 250 pages for a picture document." }
    require(ratios.all { it in .04..25.0 }) { "A page has unusual proportions. Export it separately." }
    val ids = 1..ratios.size
    val width = if (ratios.first() < 1) 7560000 else 10692000
    val height = (width / ratios.first()).roundToInt().coerceIn(914400, 27432000)
    val tw = width/635
    val th = height/635
    val root = if (slides) "ppt" else "word"
    val word = StringBuilder()
    val refs = StringBuilder()
    val pages = StringBuilder()
    val types = StringBuilder()
    ZipOutputStream(file.outputStream().buffered()).use { zip ->
        fun part(name: String, contents: String) {
            zip.putNextEntry(ZipEntry(name))
            zip.write(contents.toByteArray())
            zip.closeEntry()
        }
        zip.setLevel(1)
        for (id in ids) {
            val ratio = ratios[id-1]
            val image = "media/page$id.jpeg"
            val jpegOut = ByteArrayOutputStream()
            render(id-1, jpegOut)
            val jpegBytes = jpegOut.toByteArray()
            val crc = CRC32().apply { update(jpegBytes) }.value
            val entry = ZipEntry("$root/$image").apply {
                method = ZipEntry.STORED
                size = jpegBytes.size.toLong()
                compressedSize = jpegBytes.size.toLong()
                this.crc = crc
            }
            zip.putNextEntry(entry)
            zip.write(jpegBytes)
            zip.closeEntry()
            val fitWidth = if (slides) width else width-457200
            val fitHeight = if (slides) height else height-685800
            val w = minOf(fitWidth,(fitHeight*ratio).roundToInt())
            val h = minOf(fitHeight,(fitWidth/ratio).roundToInt())
            val x = if (slides) (width-w)/2 else 0
            val y = if (slides) (height-h)/2 else 0
            val pic = if (slides) "p" else "pic"
            val shape = """<$pic:pic><$pic:nvPicPr><$pic:cNvPr id="${id+1}" name="Page $id"/><$pic:cNvPicPr/>""" +
                (if (slides) "<p:nvPr/>" else "") +
                """</$pic:nvPicPr><$pic:blipFill><a:blip r:embed="image$id"/><a:stretch><a:fillRect/></a:stretch></$pic:blipFill><$pic:spPr><a:xfrm><a:off x="$x" y="$y"/><a:ext cx="$w" cy="$h"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></$pic:spPr></$pic:pic>"""
            if (slides) {
                pages.append("""<p:sldId id="${255+id}" r:id="page$id"/>""")
                refs.append("""<Relationship Id="page$id" Type="$REL/slide" Target="slides/slide$id.xml"/>""")
                types.append("""<Override PartName="/ppt/slides/slide$id.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slide+xml"/>""")
                part("ppt/slides/_rels/slide$id.xml.rels","""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="$REL/slideLayout" Target="../slideLayouts/slideLayout1.xml"/><Relationship Id="image$id" Type="$REL/image" Target="../$image"/></Relationships>""")
                part("ppt/slides/slide$id.xml","""<p:sld xmlns:p="$PPT" xmlns:a="$DRAW/main" xmlns:r="$REL"><p:cSld><p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/>""" + shape + "</p:spTree></p:cSld></p:sld>")
            } else {
                refs.append("""<Relationship Id="image$id" Type="$REL/image" Target="$image"/>""")
                val before = if (id > 1) "<w:pageBreakBefore/>" else ""
                word.append("""<w:p><w:pPr>$before<w:spacing w:before="0" w:after="0"/><w:jc w:val="center"/></w:pPr><w:r><w:drawing><wp:inline><wp:extent cx="$w" cy="$h"/><wp:docPr id="$id" name="Page $id"/><a:graphic xmlns:a="$DRAW/main"><a:graphicData uri="$DRAW/picture">$shape</a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>""")
            }
        }
        var found = false
        ZipInputStream(template.buffered()).use { input ->
            while (true) {
                val path = input.nextEntry?.name ?: break
                if (path.startsWith("ppt/slides/")) continue
                val content = input.readBytes().decodeToString()
                val updated = when(path) {
                    "ppt/presentation.xml" -> {
                        found = true
                        content.substringBefore("<p:sldIdLst>") + """<p:sldIdLst>$pages</p:sldIdLst><p:sldSz cx="$width" cy="$height"/><p:notesSz""" +
                            content.substringAfter("<p:notesSz")
                    }
                    "ppt/_rels/presentation.xml.rels" -> content.replace(Regex("""<Relationship Id="rId3"[^>]*/>"""),refs.toString())
                    "[Content_Types].xml" -> content.replace(Regex("""<Override PartName="/ppt/slides/slide1.xml"[^>]*/>"""),types.toString())
                    "word/_rels/document.xml.rels" -> content.replace("</Relationships>","$refs</Relationships>")
                    "word/document.xml" -> {
                        found = true
                        content.substringBefore("<w:body>") + """<w:body>$word<w:sectPr><w:pgSz w:w="$tw" w:h="$th"/><w:pgMar w:top="360" w:right="360" w:bottom="360" w:left="360" w:header="0" w:footer="0" w:gutter="0"/></w:sectPr></w:body></w:document>"""
                    }
                    "docProps/app.xml" -> content.replace("<Slides>1</Slides>","<Slides>${ratios.size}</Slides>")
                        .replace("<Pages>1</Pages>","<Pages>${ratios.size}</Pages>")
                    else -> content
                }
                part(path, updated)
            }
        }
        check(found)
    }
}
