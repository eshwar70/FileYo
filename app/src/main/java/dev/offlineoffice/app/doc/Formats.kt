// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import java.nio.ByteBuffer
import java.nio.ByteOrder

internal fun xlsb(bytes:ByteArray,strings:MutableList<String>,dictionary:Boolean):String{
    val b=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    fun variable(limit:Int):Int{
        var value=0
        repeat(limit){
            val next=b.get().toInt() and 255
            value=value or ((next and 127) shl (7*it))
            if(next<128)return value
        }
        error("Invalid binary record")
    }
    val result=StringBuilder()
    var row=0
    while(b.remaining()>=2 && result.length<58000){
        val id=variable(2)
        val length=variable(4)
        if(length>b.remaining())break
        val end=b.position()+length
        fun text():String{
            val count=b.int
            require(count in 0..(end-b.position())/2)
            return String(bytes,b.position(),count*2,Charsets.UTF_16LE).take(1000)
        }
        if(dictionary){
            if(id==19 && strings.size<20000 && length>=5){b.get();strings.add(text())}
        }else if(id==0 && length>=4)row=b.int
        else if(id in 2..11 && length>=9){
            val c=b.int
            require(c in 0 until 16384 && row in 0 until 1048576)
            b.int
            var n=c+1
            var address=""
            while(n>0){n--;address=('A'+(n%26))+address;n/=26}
            val value=when(id){
                2->{
                    val rk=b.int
                    val x=if((rk and 2)!=0)(rk shr 2).toDouble() else Double.fromBits((rk and -4).toLong() shl 32)
                    (if((rk and 1)!=0)x/100 else x).toString()
                }
                3,11->"#ERROR"
                4,10->if(b.get().toInt()==0)"FALSE" else "TRUE"
                5,9->b.double.toString()
                6,8->text()
                else->strings.getOrNull(b.int)?:"[shared text unavailable]"
            }
            require(b.position()<=end)
            result.appendLine("$address${row+1}  $value")
        }
        b.position(end)
    }
    return result.toString()
}

internal fun specialFile(ext:String,data:ByteArray,truncated:Boolean):PreviewBook {
    val note="Partial preview · ${if(truncated)"first 12 MiB" else "supported elements only"}"
    val parts=mutableListOf<PreviewPart>()
    if(ext=="gan" || ext=="sla"){
        val raw=data.decodeToString()
        require(!raw.contains("<!DOCTYPE",true))
        val pattern=if(ext=="gan")"""<task\b[^>]{1,4096}>""" else """<ITEXT\b[^>]{1,4096}>"""
        val rows=Regex(pattern).findAll(raw).take(2500).mapNotNull {
            val fields=Regex("""(\w+)="([^"]*)"""").findAll(it.value).associate{f->f.groupValues[1] to f.groupValues[2]}
            if(ext=="gan")fields["name"]?.let{name->listOfNotNull(name,fields["start"],fields["duration"]?.plus(" days"),fields["complete"]?.plus("%")).joinToString(" · ")}
            else fields["CH"]
        }.joinToString("\n").take(60000)
        require(rows.isNotBlank()){"No supported text in this project."}
        return PreviewBook(listOf(PreviewPart(if(ext=="gan")"Tasks" else "Page text",rows.replace("&amp;","&"))),note)
    }
    fun marker(i:Int,vararg pattern:Int)=i>=0 && i<=data.size-pattern.size && pattern.indices.all{data[i+it]==pattern[it].toByte()}
    if(ext=="djvu" || ext=="djv"){
        require(marker(0,65,84,38,84,70,79,82,77)){"Invalid DjVu header"}
        val b=ByteBuffer.wrap(data)
        var i=16
        var page=1
        var retained=0
        while(i<=data.size-8 && parts.size<100 && retained<60000){
            val length=b.getInt(i+4)
            if(length<0 || length>data.size-i-8)break
            val pos=i+8
            when(String(data,i,4,Charsets.US_ASCII)){
                "FORM"->{if(length>=4){i=pos+4;continue}}
                "INFO"->if(length>=4){
                    val width=b.getShort(pos).toInt() and 65535
                    val height=b.getShort(pos+2).toInt() and 65535
                    parts+=PreviewPart("Page ${page++}","$width × $height · DjVu image compression is unsupported. Export a PDF to see the page.")
                }
                "TXTa"->if(length>=3){
                    val n=b.getInt(pos-1) and 0xffffff
                    if(n<=length-3){
                        val text=String(data,pos+3,minOf(n,60000),Charsets.UTF_8)
                        retained+=text.length
                        parts+=PreviewPart("Page ${maxOf(page-1,1)} · embedded text",text)
                    }
                }
            }
            i=pos+length+(length and 1)
        }
    }else if(ext=="dwg" || ext=="one"){
        require(if(ext=="dwg")marker(0,65,67,49,48) else marker(0,0xe4,0x52,0x5c,0x7b)){"File signature mismatch"}
        var start=-1
        var png=false
        for(i in data.indices){
            val byte=data[i].toInt() and 255
            if(start<0){
                if(byte==137 && marker(i,137,80,78,71,13,10,26,10)){start=i;png=true}
                if(byte==255 && marker(i,255,216,255)){start=i;png=false}
            }else{
                val end=when{
                    png && byte==73 && marker(i,73,69,78,68,174,66,96,130)->i+8
                    !png && byte==255 && marker(i,255,217)->i+2
                    else->continue
                }
                if(end-start in 40..5_242_880)parts+=PreviewPart("Embedded picture ${parts.size+1}",picture=data.copyOfRange(start,end))
                start=-1
                if(parts.size>=48)break
            }
        }
    }else{
        require(marker(0,208,207,17,224,161,177,26,225)){"Unrecognized project or publication file"}
        val b=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val names=mutableListOf<String>()
        for(i in data.indices step 128){
            if(i>data.size-128 || names.size>=300)break
            val length=b.getShort(i+64).toInt()
            if(length !in 4..64 || length%2!=0 || data[i+66].toInt()!=2 || b.getShort(i+length-2).toInt()!=0)continue
            val name=String(data,i,length-2,Charsets.UTF_16LE)
            names+=name.filterNot(Char::isISOControl)
        }
        if(names.isNotEmpty())parts+=PreviewPart("Storage inventory",names.joinToString("\n"))
    }
    require(parts.isNotEmpty()){"No readable preview. Export to PDF in the original application."}
    return PreviewBook(parts,note)
}
