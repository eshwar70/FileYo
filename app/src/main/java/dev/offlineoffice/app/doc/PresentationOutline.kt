// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import java.io.*
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.xml.sax.InputSource

/** Follow presentation order and preserve runs in each paragraph without the short presenter-view cap. */
internal fun presentationOutline(file:File):List<String> = ZipFile(file).use{zip->
    var remaining=16*1024*1024
    var chars=2_000_000
    val builder=DocumentBuilderFactory.newInstance().apply{isNamespaceAware=true;isExpandEntityReferences=false}.newDocumentBuilder()
    builder.setEntityResolver{_,_->error("External references are unsupported.")}
    fun xml(path:String):Document{
        val e=zip.getEntry(path)?:error("Missing slide or presentation layout.")
        val limit=minOf(4_194_304,remaining)
        val out=ByteArrayOutputStream()
        zip.getInputStream(e).use{input->
            val chunk=ByteArray(16384)
            var total=0
            while(true){
                val n=input.read(chunk)
                if(n<0)break
                total+=n
                require(total<=limit){"Choose a smaller presentation."}
                out.write(chunk,0,n)
            }
        }
        val buf=out.toByteArray()
        require(buf.isNotEmpty()){"Choose a smaller presentation."}
        remaining-=buf.size
        val text=buf.decodeToString(throwOnInvalidSequence=true)
        require(!text.contains("<!DOCTYPE",true) && '\u0000' !in text)
        return builder.parse(InputSource(StringReader(text)))
    }
    fun nodes(doc:Document,tag:String)=doc.getElementsByTagNameNS("*",tag).let{list->
        require(list.length<=50000)
        List(list.length){list.item(it) as Element}
    }
    val order=nodes(xml("ppt/presentation.xml"),"sldId")
    require(order.size in 1..500){"Choose a PPTX with 1 to 500 slides."}
    val links=nodes(xml("ppt/_rels/presentation.xml.rels"),"Relationship")
        .filter{it.getAttribute("Type").endsWith("/slide") && it.getAttribute("TargetMode")!="External"}
        .associate{it.getAttribute("Id") to it.getAttribute("Target").removePrefix("/ppt/")}
    var readable=false
    val result=order.mapIndexed{i,slide->
        val id=slide.getAttributeNS("http://schemas.openxmlformats.org/officeDocument/2006/relationships","id")
        val path=links[id]?:error("Slide link missing.")
        require(path.matches(Regex("""slides/slide\d+\.xml""")))
        val content=buildString{
            for(paragraph in nodes(xml("ppt/$path"),"p")){
                val runs=paragraph.getElementsByTagNameNS("*","t")
                for(j in 0 until runs.length){
                    val value=runs.item(j).textContent.orEmpty()
                    chars-=value.length
                    require(chars>=0){"Too much text to export."}
                    append(value)
                }
                if(runs.length>0)appendLine()
            }
        }.trim()
        if(content.isNotEmpty())readable=true
        "Slide ${i+1}\n"+content.ifEmpty{"[No slide text]"}
    }
    require(readable){"No text in these slides. Enable Keep printed appearance in Conversion options to include pictures."}
    result
}
