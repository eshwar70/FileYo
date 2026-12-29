// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import android.content.Context
import android.graphics.*
import android.net.Uri
import android.os.ParcelFileDescriptor
import dev.offlineoffice.app.ui.viewers.pdf.readPicture
import java.io.*
import java.util.zip.*
import kotlinx.coroutines.*
import org.json.*

internal fun xmlText(value:String)=value.filter { it >= ' ' && it < '\uFFFE' }
    .replace("&","&amp;").replace("<","&lt;").replace(">","&gt;")


internal fun wordOutline(input:InputStream):String {
    var remaining=32*1024*1024
    ZipInputStream(input.buffered()).use { zip->
        val buf=ByteArray(32768)
        repeat(10000){
            val entry=zip.nextEntry?:error("Choose a DOCX file.")
            val out=if(entry.name=="word/document.xml")ByteArrayOutputStream() else null
            while(true){
                val n=zip.read(buf)
                if(n<0)break
                remaining-=n
                require(remaining>=0 && (out?.size()?:0)<8_388_608){"Choose a smaller DOCX."}
                out?.write(buf,0,n)
            }
            if(out!=null){
                val xml=out.toString("UTF-8")
                require(!xml.contains("<!DOCTYPE",true) && '\u0000' !in xml)
                val body=StringBuilder()
                val handler=object:org.xml.sax.helpers.DefaultHandler(){
                    var text=false
                    override fun startElement(uri:String?,name:String?,q:String?,a:org.xml.sax.Attributes){
                        when(name){
                            "pStyle"->{
                                val level=(a.getValue("w:val")?:a.getValue(uri,"val")).orEmpty().lowercase().removePrefix("heading").toIntOrNull()
                                if(level in 1..6)body.append("#".repeat(level!!)).append(' ')
                            }
                            "t"->text=true
                            "br","tab"->body.append(' ')
                        }
                    }
                    override fun endElement(uri:String?,name:String?,q:String?){
                        if(name=="t")text=false
                        if(name=="p")body.appendLine()
                    }
                    override fun characters(chars:CharArray,start:Int,count:Int){ if(text)body.append(chars,start,count) }
                }
                javax.xml.parsers.SAXParserFactory.newInstance().apply{
                    isNamespaceAware=true
                    runCatching{setFeature("http://apache.org/xml/features/disallow-doctype-decl",true)}
                    runCatching{setFeature("http://xml.org/sax/features/external-general-entities",false)}
                    runCatching{setFeature("http://xml.org/sax/features/external-parameter-entities",false)}
                }.newSAXParser()
                    .parse(org.xml.sax.InputSource(StringReader(xml)),handler)
                return body.toString()
            }
        }
    }
    error("Too many DOCX parts.")
}

internal fun sheetRows(sheet:RowBook.Sheet):List<List<String>> {
    var left=100000
    return sheet.rows.toSortedMap().values.map { fields->
        val mapped=fields.associate { field->
            val col=field.key.substringAfterLast('#').takeWhile { it in 'A'..'Z' }.fold(0){n,c->n*26+(c-'A')+1}
            col to field.value
        }
        val width=mapped.keys.maxOrNull()?:0
        left-=width
        require(width in 1..512 && left>=0){"Use a smaller table."}
        List(width){mapped[it+1].orEmpty()}
    }
}

internal fun jsonRows(text:String):List<List<String>>{
    var quoted=false
    var slash=false
    var depth=0
    for(c in text){
        if(slash){slash=false;continue}
        if(quoted && c=='\\'){slash=true;continue}
        if(c=='"')quoted=!quoted
        if(!quoted)when(c){
            '[','{'->require(++depth<=16){"JSON nesting exceeds 16."}
            ']', '}'->require(--depth>=0)
        }
    }
    require(depth==0 && !quoted)
    val root=JSONArray(text)
    require(root.length() in 1..25000){"Choose 1–25,000 rows."}
    val keys=linkedSetOf<String>()
    val objects=root.get(0) is JSONObject
    if(objects)for(i in 0 until root.length()){
        val it=root.getJSONObject(i).keys()
        while(it.hasNext()){ keys.add(it.next());require(keys.size<=256){"Too many columns."} }
    }
    var left=100000
    val result=mutableListOf<List<String>>()
    if(objects)result.add(keys.toList())
    fun value(v:Any?)=if(v==null || v===JSONObject.NULL)"" else v.toString()
    for(i in 0 until root.length()){
        val row=if(objects)root.getJSONObject(i).let{obj->keys.map{value(obj.opt(it))}} else {
            val a=root.getJSONArray(i)
            require(a.length()<=256)
            List(a.length()){value(a.opt(it))}
        }
        left-=row.size
        require(left>=0){"Too many cells."}
        result.add(row)
    }
    return result
}

internal fun markdownOutlineText(raw:String)=raw.replace(Regex("""\\([\\\[\]])""")){it.groupValues[1]}
    .replace("&lt;","<").replace("&gt;",">").replace("&amp;","&")

internal suspend fun Conversion.convertStructured(context:Context,uri:Uri,target:File){
    val isMarkdown=this==Conversion.MARKDOWN_SLIDES
    val isJson=this==Conversion.JSON_EXCEL
    val file=File.createTempFile("read-", ".part",context.cacheDir)
    try {
        checkNotNull(context.contentResolver.openInputStream(uri)).use { source->
            file.outputStream().buffered().use{dest->
                var left=if(isJson||isMarkdown)2097152 else 67108864
                val buf=ByteArray(65536)
                while(true){
                    currentCoroutineContext().ensureActive()
                    val n=source.read(buf)
                    if(n<0)break
                    left-=n
                    require(left>=0){"Input exceeds the size limit."}
                    dest.write(buf,0,n)
                }
            }
        }
        when(this){
            Conversion.EPUB_PDF->if(context.copyPrefs().getBoolean("illustratedBook",false))illustratedBook(file,target) else writeTextPdf(target,epubText(file),false)
            Conversion.JSON_EXCEL->{
                val text=file.readBytes().decodeToString(throwOnInvalidSequence=true).removePrefix("\uFEFF")
                val rows=jsonRows(text)
                exportWorkbook(target,1){rows}
            }
            Conversion.PPT_WORD->writeTextDocument(target,presentationOutline(file))
            Conversion.XLSX_WORD->{
                val sheets=file.inputStream().use{RowBook(it,exportOnly=true).sheets}
                require(sheets.isNotEmpty()){"No supported visible sheets."}
                writeTextDocument(target,sheets.map{s->
                    s.title+"\n"+sheetRows(s).joinToString("\n"){row->
                        require(row.size<=63){"Word tables support up to 63 columns."}
                        row.joinToString("\t"){it.replace('\t',' ').replace('\n',' ')}
                    }
                },grid=true)
            }
            else->{
                val text=if(isMarkdown)file.readBytes().decodeToString(throwOnInvalidSequence=true).removePrefix("\uFEFF") else file.inputStream().use{wordOutline(it)}
                context.assets.open("templates/blank.pptx").use{outlineDeck(it,if(isMarkdown)markdownOutlineText(text) else text,target,markdown=isMarkdown)}
            }
        }
    }finally{file.delete()}
}
