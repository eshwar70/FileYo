// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import java.io.*
import java.util.zip.*

internal fun outlineDeck(template:InputStream,text:String,target:File,markdown:Boolean=false){
    val slides=mutableListOf<List<String>>()
    var lines=mutableListOf<String>()
    fun flush(){
        if(lines.isEmpty())return
        require(slides.size<250){"Use an outline with fewer than 250 slides."}
        slides.add(lines)
        lines=mutableListOf()
    }
    for(raw in text.lineSequence()){
        val line=if(markdown)raw.trim().replaceFirst(Regex("^[-+*] +"),"• ") else raw.trim()
        if(line.isEmpty())continue
        if(line.startsWith("#")||line=="---")flush()
        if(line=="---")continue
        val chars=line.trimStart('#',' ').codePoints().toArray()
        var i=0
        while(i<chars.size){
            val maxLen=if(lines.isEmpty())30 else 48
            val remaining=chars.size-i
            val n=if(remaining<=maxLen || Character.isWhitespace(chars[i+maxLen])){
                minOf(maxLen,remaining)
            }else{
                var split=-1
                for(k in maxLen downTo 1){
                    if(Character.isWhitespace(chars[i+k-1])){
                        split=k
                        break
                    }
                }
                if(split>0)split else maxLen
            }
            val chunk=String(chars,i,n).trimEnd()
            if(chunk.isNotEmpty()){
                lines.add(chunk)
                if(lines.size==8)flush()
            }
            i+=n
            while(i<chars.size && Character.isWhitespace(chars[i]))i++
        }
    }
    flush()
    require(slides.isNotEmpty()){"No text for slides."}
    val rel="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    ZipOutputStream(target.outputStream().buffered()).use{out->
        fun add(path:String,xml:String){
            out.putNextEntry(ZipEntry(path));out.write(xml.toByteArray());out.closeEntry()
        }
        val ids=StringBuilder()
        val links=StringBuilder()
        val types=StringBuilder()
        slides.forEachIndexed{index,rows->
            val id=index+1
            ids.append("""<p:sldId id="${255+id}" r:id="page$id"/>""")
            links.append("""<Relationship Id="page$id" Type="$rel/slide" Target="slides/slide$id.xml"/>""")
            types.append("""<Override PartName="/ppt/slides/slide$id.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slide+xml"/>""")
            add("ppt/slides/_rels/slide$id.xml.rels","""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="$rel/slideLayout" Target="../slideLayouts/slideLayout1.xml"/></Relationships>""")
            val paragraphs=rows.mapIndexed{i,row->
                val runs=if(markdown)slideRuns(row,i==0) else plainSlideRun(row,i==0)
                "<a:p>$runs</a:p>"
            }.joinToString("")
            add("ppt/slides/slide$id.xml","""<p:sld xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"><p:cSld><p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/><p:sp><p:nvSpPr><p:cNvPr id="2" name="Outline"/><p:cNvSpPr txBox="1"/><p:nvPr/></p:nvSpPr><p:spPr><a:xfrm><a:off x="600000" y="400000"/><a:ext cx="10992000" cy="6058000"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></p:spPr><p:txBody><a:bodyPr><a:normAutofit/></a:bodyPr><a:lstStyle/>$paragraphs</p:txBody></p:sp></p:spTree></p:cSld></p:sld>""")
        }
        ZipInputStream(template).use{z->
            while(true){
                val path=z.nextEntry?.name?:break
                if(path.startsWith("ppt/slides/"))continue
                val content=z.readBytes().decodeToString()
                add(path,when(path){
                    "ppt/presentation.xml"->content.substringBefore("<p:sldIdLst>")+"""<p:sldIdLst>$ids</p:sldIdLst><p:sldSz cx="12192000" cy="6858000"/><p:notesSz"""+content.substringAfter("<p:notesSz")
                    "ppt/_rels/presentation.xml.rels"->content.replace(Regex("""<Relationship Id="rId3"[^>]*/>"""),links.toString())
                    "[Content_Types].xml"->content.replace(Regex("""<Override PartName="/ppt/slides/slide1.xml"[^>]*/>"""),types.toString())
                    "docProps/app.xml"->content.replace("<Slides>1</Slides>","<Slides>${slides.size}</Slides>")
                    else->content
                })
            }
        }
    }
}

private fun plainSlideRun(text:String,title:Boolean,bold:Boolean=false,italic:Boolean=false,code:Boolean=false,strike:Boolean=false):String {
    val font=if(code)"""<a:latin typeface="Courier New"/>""" else ""
    val attrs=buildString{
        append(if(title)"""sz="2900"""" else """sz="1850"""")
        if(title || bold)append(""" b="1"""")
        if(italic)append(""" i="1"""")
        if(strike)append(""" strike="sngStrike"""")
    }
    return """<a:r><a:rPr $attrs>$font</a:rPr><a:t>${xmlText(text)}</a:t></a:r>"""
}

private val inlineMarks=Regex("""(\*\*|__|~~|`|\*|_)(.+?)\1""")
internal fun slideRuns(row:String,title:Boolean)=buildString{
    var offset=0
    for(match in inlineMarks.findAll(row)){
        if(match.range.first>offset)append(plainSlideRun(row.substring(offset,match.range.first),title))
        val mark=match.groupValues[1]
        append(plainSlideRun(match.groupValues[2],title,bold=mark=="**"||mark=="__",italic=mark=="*"||mark=="_",code=mark=="`",strike=mark=="~~"))
        offset=match.range.last+1
    }
    if(offset<row.length)append(plainSlideRun(row.substring(offset),title))
}
