// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc
import kotlin.math.*

internal data class DxfLine(val x1:Float,val y1:Float,val x2:Float,val y2:Float)

internal fun previewDxf(raw:String,shortened:Boolean):PreviewBook{
    require(!raw.startsWith("AutoCAD Binary DXF")){"Export the drawing as ASCII DXF first."}
    val lines=mutableListOf<DxfLine>()
    var entity=""
    var ignored=0
    var inside=false
    val coords=mutableMapOf<Int,Float>()
    val points=mutableListOf<Pair<Float,Float>>()
    fun flush(){
        if(!inside)return
        if(entity=="LWPOLYLINE"){
            if((coords[70]?.toInt()?:0) and 1==1 && points.isNotEmpty())points.add(points.first())
            for(i in 1 until points.size){
                if(lines.size>=20000)break
                val (x,y)=points[i-1]
                lines.add(DxfLine(x,y,points[i].first,points[i].second))
            }
            return
        }
        val x1=coords[10] ?: return
        val y1=coords[20] ?: return
        if(entity=="ARC" || entity=="CIRCLE"){
            val r=coords[40]?:return
            val start=if(entity=="ARC")coords[50]?.toDouble()?:return else 0.0
            val end=if(entity=="ARC")coords[51]?.toDouble()?:return else 360.0
            val span=if(end<start)end+360-start else end-start
            if(span !in 0.0..360.0 || r<=0)return
            fun angle(i:Int)=Math.toRadians(start+span*i/64.0)
            for(i in 1..64){
                if(lines.size>=20000)break
                val a=angle(i-1);val b=angle(i)
                lines+=DxfLine(x1+r*cos(a).toFloat(),y1+r*sin(a).toFloat(),x1+r*cos(b).toFloat(),y1+r*sin(b).toFloat())
            }
            return
        }
        if(entity!="LINE")return
        val x2=coords[11] ?: return
        val y2=coords[21] ?: return
        lines+=DxfLine(x1,y1,x2,y2)
    }
    val iter=raw.lineSequence().iterator()
    var pairs=0
    while(iter.hasNext() && lines.size<20000 && pairs++<250000){
        val field=iter.next().trim().toIntOrNull() ?: break
        if(!iter.hasNext()) break
        val value=iter.next().trim()
        when(field){
            0->{
                flush()
                entity=value
                coords.clear();points.clear()
                if(value=="ENDSEC")inside=false
                if(inside && value !in listOf("LINE","LWPOLYLINE","CIRCLE","ARC")) ignored++
            }
            2->if(entity=="SECTION") inside=value=="ENTITIES"
            10,20,11,21,40,50,51,70->value.toFloatOrNull()?.takeIf{it in -1e12f..1e12f}?.let{
                coords[field]=it
                if(field==20 && entity=="LWPOLYLINE" && points.size<20000)coords[10]?.let{x->points+=x to it}
            }
        }
    }
    flush()
    require(lines.isNotEmpty()){"No supported geometry. Export the drawing as a PDF for a full view."}
    val note="2D outline preview · ${lines.size} lines · $ignored other entities omitted"+
        if(shortened || pairs>=250000 || lines.size>=20000)" · size limit reached" else ""
    return PreviewBook(listOf(PreviewPart("DXF drawing",drawing=lines)),note)
}

internal fun technicalPart(ext:String,label:String,bytes:ByteArray,picture:Boolean):PreviewPart?{
    if(picture)return if(label.contains("thumbnail",true))PreviewPart(label,picture=bytes) else null
    val raw=bytes.decodeToString()
    val text=when(ext){
        "odg"->if(label=="content.xml")Regex("""<text:p\b[^>]*>([^<]*)""").findAll(raw).map{it.groupValues[1]} else return null
        "vsdx"->if(label.startsWith("visio/pages/page") && label.endsWith(".xml"))
            Regex("""<Text\b[^>]*>(.*?)</Text>""",RegexOption.DOT_MATCHES_ALL).findAll(raw).map{it.groupValues[1].replace(Regex("<[^>]*>"),"")}
            else return null
        "xps","oxps"->if(label.endsWith(".fpage",true))Regex("""UnicodeString=["']([^"']*)""").findAll(raw).map{it.groupValues[1]} else return null
        "xlsb"->if(label.startsWith("xl/worksheets/sheet") && label.endsWith(".bin"))
            return PreviewPart(label,"Binary worksheet present. Export as XLSX for cell values or formulas.") else return null
        else->return null
    }
    val detail=text.filter{it.isNotBlank()}.joinToString("\n").replace("&amp;","&").replace("&lt;","<").replace("&gt;",">")
    return if(detail.isBlank())null else PreviewPart(label,detail)
}
