// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import java.io.ByteArrayOutputStream
import java.io.FilterInputStream
import java.io.InputStream
import java.util.Base64
import java.util.zip.ZipInputStream

internal data class PreviewPart(val label: String, val text: String = "", val picture: ByteArray? = null,
    val member:Int?=null, val attached:ByteArray?=null, val drawing:List<DxfLine> = emptyList(),val raster:Raster?=null)
internal data class PreviewBook(val parts: List<PreviewPart>, val note: String)

private fun plainHtml(html: String): String {
    // No WebView, scripting, external entities or links.
    val stripped = html.replace(Regex("""(?is)<(script|style)\b[^>]*>.*?</\1\s*>"""), " ")
    val clean = StringBuilder()
    var tag = false
    for (c in stripped) when {
        c == '<' -> tag = true
        c == '>' && tag -> { tag = false; clean.append(' ') }
        !tag -> clean.append(c)
    }
    return clean.toString().replace("&nbsp;"," ").replace("&amp;","&")
        .replace("&lt;","<").replace("&gt;",">").replace("&quot;","\"")
        .replace(Regex("[ \\t]+")," ").trim()
}

private fun email(raw: String, files:MutableList<PreviewPart>, complete:Boolean, depth:Int=0): String {
    val parts = raw.split("\n\n",limit=2)
    val headers = parts.first().replace(Regex("\n[ \\t]+")," ")
    fun fields(text: String) = text.lineSequence().associate {
        it.substringBefore(':').lowercase() to it.substringAfter(':',"").trim()
    }
    val meta = fields(headers.take(32768))
    val summary = listOf("subject","from","to","date","cc").mapNotNull {
        key -> meta[key]?.let { "${key.replaceFirstChar { c -> c.uppercase() }}   $it" }
    }.joinToString("\n")
    val boundary = meta["content-type"]?.let {
        Regex("""(?i)boundary\s*=\s*"?([^";\n]+)""").find(it)?.groupValues?.get(1)?.trim()
    }
    val body = parts.getOrNull(1).orEmpty()
    val chunks = if (boundary.isNullOrBlank()) listOf(headers+"\n\n"+body)
        else body.split("--$boundary",limit=64).drop(1)
    val results = mutableListOf<String>()
    val attachments = mutableListOf<String>()
    for (chunk in chunks) {
        val split = chunk.trimStart().split("\n\n",limit=2)
        if (split.size < 2) continue
        val props = fields(split.first().take(32768))
        val type = props["content-type"]?.substringBefore(';')?.lowercase() ?: "text/plain"
        val disposition = props["content-disposition"].orEmpty()
        if(type.startsWith("multipart/") && depth<3){
            results.add(email(chunk.trimStart(),files,complete,depth+1))
            continue
        }
        if (disposition.startsWith("attachment",true) || type !in listOf("text/plain","text/html")) {
            val filename=Regex("""(?i)(?:file)?name\s*=\s*"?([^";]+)""").find(disposition+";"+props["content-type"])
                ?.groupValues?.get(1)?.trim()?.take(128)
            attachments.add(filename ?: type)
            if(complete && filename!=null && safeArchivePath(filename) && files.size<48 &&
                props["content-transfer-encoding"].equals("base64",true)){
                val data=runCatching{Base64.getDecoder().decode(split.last().filterNot{it.isWhitespace()})}.getOrNull()
                if(data!=null){
                    val image=if(type.startsWith("image/"))data else null
                    val detail=if(type.startsWith("text/"))data.decodeToString().take(60000) else "${data.size} bytes · Save a copy to open this attachment."
                    files.add(PreviewPart(filename,detail,image,attached=data))
                }
            }
            continue
        }
        val content = split.last()
        val charset = Regex("""(?i)charset\s*=\s*"?([^";\s]+)""").find(props["content-type"].orEmpty())
            ?.groupValues?.get(1)?.trim()
            ?.let { runCatching { java.nio.charset.Charset.forName(it) }.getOrNull() }
            ?: Charsets.UTF_8
        val decoded = when (props["content-transfer-encoding"]?.lowercase()) {
            "base64" -> runCatching { String(Base64.getMimeDecoder().decode(content), charset) }.getOrNull() ?: continue
            "quoted-printable" -> {
                val rawBytes = content.replace("=\n","").toByteArray(Charsets.ISO_8859_1)
                val out = ByteArrayOutputStream()
                var i = 0
                while (i < rawBytes.size) {
                    val hex = if (rawBytes[i].toInt()==61 && i+2 < rawBytes.size)
                        String(rawBytes,i+1,2).toIntOrNull(16) else null
                    if (hex == null) out.write(rawBytes[i++].toInt())
                    else { out.write(hex); i+=3 }
                }
                String(out.toByteArray(), charset)
            }
            else -> content
        }
        if (type=="text/plain") results.add(0,decoded) else results.add(plainHtml(decoded))
    }
    return listOf(summary, results.firstOrNull() ?: "Message body not available in this preview.",
        attachments.takeIf { it.isNotEmpty() }?.joinToString("\n",prefix="Attachments and embedded items\n").orEmpty()
    ).filter { it.isNotBlank() }.joinToString("\n\n")
}

internal fun previewContents(name: String, input: InputStream): PreviewBook {
    val ext = name.substringAfterLast('.').lowercase()
    val limit = 1024*1024
    val buf = ByteArray(32768)
    val specialist=ext in setOf("xps","oxps","odg","vsdx","xlsb")
    if (ext !in setOf("zip","epub","cbz") && !specialist) {
        val files=mutableListOf<PreviewPart>()
        val cap=if(ext in Attachment.technical || ext=="tif" || ext=="tiff")12*limit else if(ext=="eml" || ext=="dxf") 6*limit else limit
        val bytes = ByteArrayOutputStream()
        while (bytes.size() <= cap) {
            val n = input.read(buf)
            if (n < 0) break
            bytes.write(buf,0,n)
        }
        if(ext in Attachment.technical)return specialFile(ext,bytes.toByteArray(),bytes.size()>cap)
        if(ext=="tif" || ext=="tiff") return previewTiff(bytes.toByteArray())
        val raw = bytes.toByteArray().decodeToString().replace("\r\n","\n").removePrefix("\uFEFF")
        if(ext=="dxf") return previewDxf(raw,bytes.size()>cap)
        val preview = when(ext) {
            "gdoc","gsheet","gslides" -> "This shortcut may point to a cloud file. Export a local DOCX, XLSX, PPTX or PDF copy to edit offline."
            "eml" -> email(raw,files,bytes.size()<=cap)
            "vcf","ics" -> raw.replace("\n ","").replace("\n\t","").lineSequence().mapNotNull {
                val key = it.substringBefore(':').substringBefore(';').uppercase()
                if (key in setOf("FN","N","ORG","ADR","TEL","EMAIL","URL","NOTE","TITLE","SUMMARY","DTSTART","DTEND",
                    "LOCATION","DESCRIPTION","RRULE","ORGANIZER","ATTENDEE","STATUS","UID"))
                    "${it.substringBefore(':').take(75)}   ${it.substringAfter(':').replace(';',' ').replace("\\n","\n")}"
                else if (it.startsWith("END:")) "" else null
            }.joinToString("\n").trim()
            else -> raw
        }
        return PreviewBook(listOf(PreviewPart(name,preview.take(60000).ifBlank { "No readable fields." })) + files,
            if (bytes.size() > cap || preview.length>60000) "Partial preview · size limit" else "Read-only preview · local content")
    }
    val binary=mutableListOf<Pair<String,ByteArray>>()
    val shared=mutableListOf<String>()
    val items = mutableListOf<PreviewPart>()
    var budget = 48*limit
    var retained = 12*limit
    var partial = false
    // Limit the raw stream too, even when invalid compressed data produces no output.
    val bounded=boundedArchiveInput(input)
    var opf=""
    var encrypted=false
    ZipInputStream(bounded.buffered()).use { zip ->
        var entries = 0
        while (true) {
            if (++entries > 500 || retained <= 0) { partial=true; break }
            val entry = zip.nextEntry ?: break
            val label = entry.name.take(200)
            val suffix = entry.name.substringAfterLast('.').lowercase()
            val picture = suffix in listOf("png","webp","jpeg","jpg","gif")
            val readable = suffix in listOf("fpage","opf","txt","md","json","csv","html","xhtml","htm","xml","log")
            val keep = minOf(retained, if(ext=="xlsb" && suffix=="bin") 2*limit else if (picture) 5*limit else if (readable) 60000 else 0)
            val bytes = ByteArrayOutputStream()
            var size = 0
            while (budget > 0) {
                val n = zip.read(buf,0,minOf(buf.size,budget))
                if (n < 0) break
                budget -= n
                size += n
                if (bytes.size() < keep) bytes.write(buf,0,minOf(n,keep-bytes.size()))
            }
            if (budget<=0) { partial=true; break }
            if (entry.isDirectory) continue
            if(ext=="epub" && suffix=="opf")opf=bytes.toByteArray().decodeToString()
            if(ext=="epub" && entry.name.equals("META-INF/encryption.xml",true))encrypted=true
            if(specialist){
                if(ext=="xlsb"){
                    if(entry.name=="xl/sharedStrings.bin"){
                        runCatching{xlsb(bytes.toByteArray(),shared,true)}
                        retained-=bytes.size()
                    }else if(entry.name.startsWith("xl/worksheets/sheet") && suffix=="bin"){
                        binary+=label to bytes.toByteArray()
                        retained-=bytes.size()
                    }
                    continue
                }
                val part=technicalPart(ext,label,bytes.toByteArray(),picture) ?: continue
                retained-=bytes.size()
                items+=part
                continue
            }
            val include = when(ext) { "cbz" -> picture; "epub" -> suffix in listOf("html","htm","xhtml"); else -> true }
            if (!include) continue
            retained -= bytes.size()
            val part = when {
                picture && size <= keep -> PreviewPart(label,picture=bytes.toByteArray())
                readable -> {
                    val raw = bytes.toByteArray().decodeToString()
                    val text = if (suffix in listOf("html","htm","xhtml")) plainHtml(raw) else raw
                    PreviewPart(label,text + if (size>keep) "\n… Preview shortened" else "")
                }
                else -> PreviewPart(label,"$size bytes · Preview unavailable")
            }
            items+=if(ext=="zip" && safeArchivePath(entry.name) && size<=12*limit)part.copy(member=entries-1) else part
        }
    }
    if(specialist){
        if(ext=="xlsb"){
            for((name,bytes) in binary){
                val cells=runCatching{xlsb(bytes,shared,false)}.getOrNull().orEmpty().ifBlank{"No supported cells."}
                items+=PreviewPart(name,cells)
            }
            require(items.isNotEmpty()){"No binary worksheets found."}
            return PreviewBook(items,"Partial XLSB · raw cells and cached results · no styles or recalculation")
        }
        require(items.isNotEmpty()){"No readable pages. Export this document to PDF in the original app."}
        return PreviewBook(items, "Partial preview · text or thumbnails only · layout unavailable")
    }
    if(encrypted && items.isEmpty())throw IllegalArgumentException("Encrypted EPUB. Use your authorized reader.")
    if(ext=="epub" && items.isNotEmpty())return PreviewBook(readingOrder(opf,items),
        when{encrypted->"Encrypted resources may be unavailable. DRM is unsupported."
            partial->"Partial book · preview limit reached"
            opf.isBlank()->"Text only · archive order"
            else->"Text only · fixed layouts and DRM unsupported"})
    require(items.isNotEmpty()) { "No previewable entries in this archive." }
    return PreviewBook(items, if (partial) "Partial archive · preview limit reached" else "Read-only · archive order")
}
