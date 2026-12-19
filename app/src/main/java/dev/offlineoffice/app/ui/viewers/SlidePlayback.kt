// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui.viewers

import java.io.*
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.xml.sax.InputSource

internal data class SlidePlayback(
    val effect:String,val direction:String,val duration:Int,val videos:List<String>
)
private const val linksNs="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
private const val pptNs="http://schemas.openxmlformats.org/presentationml/2006/main"
private const val drawNs="http://schemas.openxmlformats.org/drawingml/2006/main"
private const val maxVideo=48L*1024*1024
private val videoPath=Regex("""ppt/media/[a-zA-Z0-9_ -]{1,120}\.mp4""",RegexOption.IGNORE_CASE)

private fun Element.matches(ns:String,name:String):List<Element>{
    val all=getElementsByTagNameNS(ns,name)
    require(all.length<=4000)
    return List(all.length){all.item(it) as Element}
}

/** Enrich only unambiguous saved slide-to-page matches. No fetching external media. */
internal fun slidePlayback(file:File,count:Int):List<SlidePlayback> = ZipFile(file).use{zip->
    require(count in 1..250 && zip.size()<=5000)
    val names=zip.entries().asSequence().map{it.name}.toSet()
    require(names.size==zip.size())
    val xml=DocumentBuilderFactory.newInstance().apply{
        isNamespaceAware=true
        isExpandEntityReferences=false
    }.newDocumentBuilder()
    xml.setEntityResolver{_,_->error("External reference")}
    var budget=12L*1024*1024
    fun read(name:String):Element{
        val entry=requireNotNull(zip.getEntry(name))
        require(entry.size in 1..minOf(1_048_576L,budget))
        budget-=entry.size
        val bytes=ByteArray(entry.size.toInt())
        DataInputStream(zip.getInputStream(entry)).use{it.readFully(bytes)}
        val raw=bytes.decodeToString(throwOnInvalidSequence=true).removePrefix("\uFEFF")
        require(!raw.contains("<!DOCTYPE",true) && '\u0000' !in raw)
        return xml.parse(InputSource(StringReader(raw))).documentElement
    }
    fun links(name:String,type:String)=read(name).matches("*","Relationship").filter{
        it.getAttribute("TargetMode").orEmpty().ifEmpty{"Internal"}=="Internal" && it.getAttribute("Type")=="$linksNs/$type"
    }.associate{it.getAttribute("Id") to it.getAttribute("Target")}
    val paths=links("ppt/_rels/presentation.xml.rels","slide")
    val ids=read("ppt/presentation.xml").matches(pptNs,"sldId")
    require(ids.size in count..250)
    val slides=ids.mapNotNull{node->
        val path=paths.getValue(node.getAttributeNS(linksNs,"id")).removePrefix("/ppt/")
        require(path.matches(Regex("""slides/slide[0-9]+\.xml""")))
        val slide=read("ppt/$path")
        if(slide.getAttribute("show") in setOf("false","0","off"))return@mapNotNull null
        val tr=slide.matches(pptNs,"transition").firstOrNull()
        val kind=tr?.matches(pptNs,"*")?.firstOrNull()
        val time=when(tr?.getAttribute("spd")){"slow"->650;"med"->425;else->260}
        val references=slide.matches(drawNs,"videoFile").map{it.getAttributeNS(linksNs,"link")}
        val rels="ppt/slides/_rels/${path.substringAfterLast('/')}.rels"
        val videos=if(references.isEmpty() || rels !in names)emptyList() else {
            val media=links(rels,"video")
            references.mapNotNull{ref->
                val target=media[ref] ?:return@mapNotNull null
                val name="ppt/"+target.removePrefix("../").removePrefix("/ppt/")
                name.takeIf{videoPath.matches(it) && (zip.getEntry(it)?.size?:0L) in 12L..maxVideo}
            }.distinct().take(4)
        }
        SlidePlayback(kind?.localName.orEmpty(),kind?.getAttribute("dir").orEmpty(),time,videos)
    }
    require(slides.size==count)
    slides
}

/** Never derive output paths from an archive. Only one explicitly requested clip is staged. */
internal fun extractClip(file:File,path:String,target:File,checkActive:()->Unit){
    require(videoPath.matches(path) && file.canonicalFile!=target.canonicalFile && target.length()==0L)
    ZipFile(file).use{zip->
        val entry=requireNotNull(zip.getEntry(path))
        require(entry.size in 12L..maxVideo)
        DataInputStream(zip.getInputStream(entry)).use{stream->
            val header=ByteArray(12)
            stream.readFully(header)
            require(String(header,4,4,Charsets.US_ASCII)=="ftyp")
            target.outputStream().buffered().use{out->
                out.write(header)
                val buffer=ByteArray(65536)
                var left=entry.size-12
                while(left>0){
                    checkActive()
                    val read=stream.read(buffer,0,minOf(buffer.size.toLong(),left).toInt())
                    require(read>0)
                    out.write(buffer,0,read)
                    left-=read
                }
                require(stream.read()==-1)
            }
        }
    }
}
