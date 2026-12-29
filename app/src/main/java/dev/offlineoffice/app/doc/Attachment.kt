// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import java.io.InputStream
import java.util.zip.ZipInputStream

internal object Attachment {
    val images = setOf("png","jpg","jpeg","webp","bmp","heic","heif","gif","avif")
    val technical=setOf("gan","sla","djvu","djv","dwg","one","mpp","pub")
    val previews = technical + setOf("tif","tiff","dxf","odg","vsdx","xps","oxps","xlsb","zip","epub","cbz","vcf","ics","eml","gdoc","gsheet","gslides")
    val types = mapOf("image/vnd.djvu" to "djvu","image/vnd.dwg" to "dwg",
        "application/onenote" to "one","application/vnd.ms-project" to "mpp",
        "application/x-mspublisher" to "pub","application/x-scribus" to "sla",
        "application/x-ganttproject" to "gan","image/tiff" to "tiff",
        "image/vnd.dxf" to "dxf","application/dxf" to "dxf",
        "application/vnd.oasis.opendocument.graphics" to "odg",
        "application/vnd.ms-visio.drawing" to "vsdx",
        "application/vnd.ms-xpsdocument" to "xps","application/oxps" to "oxps",
        "application/vnd.ms-excel.sheet.binary.macroenabled.12" to "xlsb",
        "application/zip" to "zip", "application/epub+zip" to "epub",
        "application/vnd.comicbook+zip" to "cbz","text/vcard" to "vcf","text/x-vcard" to "vcf",
        "text/calendar" to "ics","message/rfc822" to "eml")
    // Bounded probe for providers that expose only opaque identifiers. Never extract entries.
    fun probe(input: InputStream): String? {
        val bytes = ByteArray(512 * 1024)
        var n = 0
        while (n < bytes.size) {
            val read = input.read(bytes,n,bytes.size-n)
            if (read <= 0) break
            n += read
            if (n >= 1024 && bytes[0] != 80.toByte() && bytes[0] != 0xd0.toByte()) break
        }
        val header = String(bytes,0,minOf(n,1024),Charsets.ISO_8859_1)
        if ("%PDF-" in header.take(16)) return "pdf"
        if (header.startsWith("{\\rtf")) return "rtf"
        if (header.startsWith("\u0089PNG\r\n")) return "png"
        if (header.startsWith("ÿØÿ")) return "jpg"
        if (header.startsWith("GIF8")) return "gif"
        if (header.startsWith("RIFF") && header.drop(8).startsWith("WEBP")) return "webp"
        if (header.startsWith("ÐÏ\u0011à¡±\u001aá")) {
            val labels = String(bytes,0,n,Charsets.UTF_16LE)
            return when {
                "WordDocument" in labels -> "doc"
                "Workbook" in labels || "Book\u0000" in labels -> "xls"
                "PowerPoint Document" in labels -> "ppt"
                else -> null
            }
        }
        if (!header.startsWith("PK\u0003\u0004")) return null
        var detected: String? = null
        runCatching {
            ZipInputStream(bytes.inputStream(0,n)).use { zip ->
                val buf = ByteArray(8192)
                var remaining = 1024 * 1024
                repeat(256) {
                    val entry = zip.nextEntry ?: return@use
                    when(entry.name) {
                        "word/document.xml" -> return "docx"
                        "xl/workbook.bin" -> return "xlsb"
                        "visio/document.xml" -> return "vsdx"
                        "xl/workbook.xml" -> return "xlsx"
                        "ppt/presentation.xml" -> return "pptx"
                    }
                    val body = java.io.ByteArrayOutputStream()
                    while (remaining>0) {
                        val k=zip.read(buf)
                        if (k<0) break
                        remaining-=k
                        if (entry.name=="mimetype" || entry.name=="[Content_Types].xml") body.write(buf,0,k)
                    }
                    if (remaining<=0) return@use
                    if (body.size()>0) {
                        val t=body.toString("UTF-8")
                        if (entry.name=="mimetype") {
                            if(t=="application/vnd.oasis.opendocument.graphics") return "odg"
                            if(t=="application/epub+zip") return "epub"
                            DocumentKind.detect(null,t)?.let { return DocumentKind.resolve("item",t,null).first.substringAfterLast('.') }
                        } else {
                            detected = when {
                                "/word/document.xml" in t -> if ("macroEnabled" in t) "docm" else "docx"
                                "/xl/workbook.xml" in t -> if ("macroEnabled" in t) "xlsm" else "xlsx"
                                "/ppt/presentation.xml" in t -> if ("macroEnabled" in t) "pptm" else "pptx"
                                else -> null
                            }
                            detected?.let { return it }
                        }
                    }
                }
            }
        }
        return detected
    }
}
