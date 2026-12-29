// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import java.io.*
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory
import org.xml.sax.InputSource

/** Conservative, text-only EPUB export. Refuse a partial preview even if the missing material looks optional. */
internal fun epubSpine(file:File):List<String> {
    val problem="Choose a complete, unencrypted EPUB with simple UTF-8 text chapters."
    require(file.length() in 1..32L*1024*1024){problem}
    val spine=ZipFile(file).use { z->
        require(z.size() in 1..499){problem}
        val entries=z.entries().asSequence().toList()
        require(entries.map{it.name}.distinct().size==entries.size && entries.none{it.name.equals("META-INF/encryption.xml",true)}){problem}
        val opf=entries.singleOrNull{it.name.endsWith(".opf",true)}?:throw IllegalArgumentException(problem)
        fun readBounded(entry:java.util.zip.ZipEntry,maxBytes:Int):ByteArray{
            z.getInputStream(entry).use{input->
                val out=ByteArrayOutputStream()
                val buf=ByteArray(8192)
                var total=0
                while(true){
                    val n=input.read(buf)
                    if(n<0)break
                    total+=n
                    require(total<=maxBytes){problem}
                    out.write(buf,0,n)
                }
                return out.toByteArray()
            }
        }
        val b=readBounded(opf,60000)
        require(b.isNotEmpty()){problem}
        val xml=b.decodeToString(throwOnInvalidSequence=true)
        require(!xml.contains("<!DOCTYPE",true) && '\u0000' !in xml){problem}
        val builder=DocumentBuilderFactory.newInstance().apply{isNamespaceAware=true;isExpandEntityReferences=false}.newDocumentBuilder()
        builder.setEntityResolver{_,_->error(problem)}
        val doc=builder.parse(InputSource(StringReader(xml)))
        fun nodes(tag:String)=doc.getElementsByTagNameNS("*",tag).let{list->List(list.length){list.item(it) as org.w3c.dom.Element}}
        val prefix=opf.name.substringBeforeLast('/',"").let{if(it.isEmpty())it else "$it/"}
        val items=nodes("item")
        val paths=items.associate{it.getAttribute("id") to prefix+it.getAttribute("href").removePrefix("./")}
        require(paths.size==items.size){problem}
        nodes("itemref").map{ref->
            val name=paths[ref.getAttribute("idref")]?:throw IllegalArgumentException(problem)
            require(safeArchivePath(name) && name.substringAfterLast('.').lowercase() in listOf("htm","html","xhtml")){problem}
            val entry=z.getEntry(name)?:throw IllegalArgumentException(problem)
            val data=readBounded(entry,60000)
            require(data.isNotEmpty()){problem}
            name
        }.also{require(it.size in 1..499){problem}}
    }
    return spine
}

internal fun epubText(file:File):String {
    val problem="Choose a complete, unencrypted EPUB with simple UTF-8 text chapters."
    val spine=epubSpine(file)
    val book=file.inputStream().use{previewContents("book.epub",it)}
    require(book.note.startsWith("Text only · fixed")){problem}
    val chapters=book.parts.associateBy{it.label}
    var left=350000
    return spine.joinToString("\n\n"){name->
        val text=chapters[name]?.text?:error(problem)
        left-=text.length+2
        require(left>=0 && text.isNotBlank() && '\u0000' !in text && '\uFFFD' !in text && !text.endsWith("… Preview shortened")){problem}
        text
    }
}
