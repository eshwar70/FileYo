// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import android.util.Xml
import java.io.File
import java.util.zip.ZipFile
import org.xmlpull.v1.XmlPullParser as X

internal data class Cue(val slide:String,val notes:String)
internal fun speakerNotes(file:File):List<Cue> = ZipFile(file).use { zip ->
    var budget=16L*1024*1024
    fun parse(name:String,read:(X)->Unit) {
        val entry=zip.getEntry(name)?:return
        val out=java.io.ByteArrayOutputStream()
        zip.getInputStream(entry).use { input ->
            val buf=ByteArray(16384)
            var total=0L
            while(true){
                val n=input.read(buf)
                if(n<0)break
                total+=n
                require(total<=budget)
                out.write(buf,0,n)
            }
        }
        val bytes=out.toByteArray()
        budget-=bytes.size
        require(!String(bytes,Charsets.UTF_8).contains("<!DOCTYPE",true))
        val p=Xml.newPullParser()
        p.setInput(bytes.inputStream(),"UTF-8")
        while(p.eventType!=X.END_DOCUMENT){
            if(p.eventType==X.START_TAG)read(p)
            p.next()
        }
    }
    fun text(name:String)=buildString {
        parse(name){p->
            if(p.name=="t" && length<3000) appendLine(p.nextText().take(3000))
        }
    }
    val ids=mutableListOf<String>()
    parse("ppt/presentation.xml"){ p->
        if(p.name=="sldId")p.getAttributeValue("http://schemas.openxmlformats.org/officeDocument/2006/relationships","id")?.let{ids.add(it)}
    }
    require(ids.size in 1..500)
    val links=mutableMapOf<String,String>()
    parse("ppt/_rels/presentation.xml.rels"){p->
        if(p.name=="Relationship")links[p.getAttributeValue(null,"Id").orEmpty()]=p.getAttributeValue(null,"Target").orEmpty()
    }
    ids.map {id->
        val part=links.getValue(id).removePrefix("/ppt/")
        require(part.matches(Regex("slides/slide[0-9]+\\.xml")))
        var notes=""
        parse("ppt/slides/_rels/${part.substringAfterLast('/')}.rels"){p->
            if(p.name=="Relationship" && p.getAttributeValue(null,"Type").orEmpty().endsWith("/notesSlide")){
                val target=p.getAttributeValue(null,"Target").orEmpty().substringAfterLast('/')
                if(target.matches(Regex("notesSlide[0-9]+\\.xml")))notes=text("ppt/notesSlides/$target")
            }
        }
        Cue(text("ppt/$part"),notes)
    }
}
