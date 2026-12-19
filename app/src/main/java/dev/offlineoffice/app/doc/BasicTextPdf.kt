// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import java.io.File
import java.io.ByteArrayOutputStream

/** Small fallback for platforms whose PdfDocument cannot start a page. Refuse missing glyphs. */
internal fun basicTextPdf(file: File, text:String, markdown:Boolean){
    require(text.isNotBlank() && text.length<=350000)
    require(text.all{it in ' '..'~' || it in "\t\r\n"}){"PDF rendering unavailable for these characters. Try exporting through Word."}
    val pages=mutableListOf<String>()
    var y=796
    var body=StringBuilder()
    fun flush(){
        if(body.isEmpty())return
        require(pages.size<300){"Export up to 300 pages at a time."}
        pages+=body.toString()
        body=StringBuilder()
        y=796
    }
    var code=false
    for(raw in text.lineSequence()){
        if(markdown && raw.startsWith("```")){code=!code;continue}
        val line=raw.replace("\t","    ")
        val prefix=line.takeWhile{it=='#'}.length
        val heading=markdown && !code && prefix in 1..6 && line.getOrNull(prefix)==' '
        val size=if(heading)20-prefix else 11
        val shown=if(heading)line.drop(prefix+1) else line
        val width=5100/(size*6)
        for(row in shown.chunked(width).ifEmpty{listOf("")}){
            if(y-size<40)flush()
            val escaped=row.replace("\\","\\\\").replace("(","\\(").replace(")","\\)")
            body.append("BT /F${if(heading)2 else 1} $size Tf 42 $y Td ($escaped) Tj ET\n")
            y-=size+4
        }
    }
    flush()
    require(pages.isNotEmpty())
    val bytes=ByteArrayOutputStream()
    val offsets=mutableListOf<Int>()
    fun put(value:String){bytes.write(value.toByteArray(Charsets.US_ASCII))}
    fun obj(content:String){
        offsets+=bytes.size()
        put("${offsets.size} 0 obj\n$content\nendobj\n")
    }
    put("%PDF-1.4\n")
    obj("<< /Type /Catalog /Pages 2 0 R >>")
    val children=pages.indices.joinToString(" "){"${5+it*2} 0 R"}
    obj("<< /Type /Pages /Count ${pages.size} /Kids [$children] >>")
    for(face in listOf("Courier","Courier-Bold"))obj("<< /Type /Font /Subtype /Type1 /BaseFont /$face >>")
    pages.forEachIndexed{i,page->
        obj("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /Font << /F1 3 0 R /F2 4 0 R >> >> /Contents ${6+2*i} 0 R >>")
        obj("<< /Length ${page.length} >>\nstream\n${page}endstream")
    }
    val start=bytes.size()
    put("xref\n0 ${offsets.size+1}\n0000000000 65535 f \n")
    for(offset in offsets)put(offset.toString().padStart(10,'0')+" 00000 n \n")
    put("trailer\n<< /Size ${offsets.size+1} /Root 1 0 R >>\nstartxref\n$start\n%%EOF\n")
    file.outputStream().use{bytes.writeTo(it)}
}
