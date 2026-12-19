// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Xml
import dev.offlineoffice.pdf.PdfDocument
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile
import org.xmlpull.v1.XmlPullParser as X
import kotlinx.coroutines.*

internal data class Review(val name:String,val hash:String,val body:String,val details:String)

internal fun compareLines(left:String,right:String):String = buildString {
    val a=left.lines()
    val b=right.lines()
    var i=0; var j=0; var changes=0
    while(i<a.size || j<b.size){
        if(i<a.size && j<b.size && a[i]==b[j]){i++;j++;continue}
        if(++changes>400 || length>160000){appendLine("More changes omitted. Compare smaller sections.");break}
        fun next(lines:List<String>,from:Int,value:String?):Int {
            if(value!=null) for(k in from+1 until minOf(from+32,lines.size)) if(lines[k]==value) return k-from
            return Int.MAX_VALUE
        }
        val deletion=next(a,i,b.getOrNull(j))
        val insertion=next(b,j,a.getOrNull(i))
        if(i<a.size && deletion<=insertion){appendLine("− ${i+1}   ${a[i].take(2000)}");i++}
        if(j<b.size && insertion<=deletion){appendLine("+ ${j+1}   ${b[j].take(2000)}");j++}
    }
    if(changes==0)append("No extracted line differences. Layout, media and hidden content can still differ.")
}

internal fun insights(value:String):String = evidence(value)

internal suspend fun reviewFile(context:Context,uri:Uri):Review=withContext(Dispatchers.IO){
    val meta=FileAccess(context).meta(uri)
    val file=File.createTempFile("review-", ".tmp",context.cacheDir)
    try{
        val digest=MessageDigest.getInstance("SHA-256")
        checkNotNull(context.contentResolver.openInputStream(uri)).use { input ->
            file.outputStream().use{output->
                val buffer=ByteArray(65536)
                var total=0L
                while(true){
                    ensureActive()
                    val n=input.read(buffer);if(n<0)break
                    total+=n
                    require(total<=160L*1024*1024){"Choose a file below 160 MiB to compare."}
                    digest.update(buffer,0,n);output.write(buffer,0,n)
                }
            }
        }
        val hash=digest.digest().joinToString(""){"%02x".format(it)}
        val details=StringBuilder("${file.length()} bytes")
        val body=StringBuilder()
        when(DocumentKind.detect(meta.displayName,meta.mimeType)?.engine){
            DocumentKind.Engine.PDF-> ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY).use { fd->
                PdfDocument.open(fd).use { doc->
                    details.append(" · ${doc.pageCount} pages")
                    val seen=mutableMapOf<String,Int>()
                    val headers=linkedMapOf<String,Int>()
                    val duplicates=mutableListOf<String>()
                    for(i in 0 until minOf(doc.pageCount,300)){
                        ensureActive()
                        val text=doc.pageText(i)
                        if(text.isNotBlank()){
                            val normalized=text.trim().replace(Regex("\\s+")," ")
                            val earlier=seen.putIfAbsent(normalized,i+1)
                            if(earlier!=null)duplicates.add("${i+1} = $earlier")
                            val header=text.trimStart().lineSequence().first().trim().take(180)
                            if(header.length>=4)headers[header]=(headers[header]?:0)+1
                            body.appendLine("Page ${i+1}").appendLine(text)
                        }
                        require(body.length<=2_000_000){"Too much text to compare. Extract a smaller range."}
                    }
                    if(duplicates.isNotEmpty())details.append("\nMatching page text only · "+duplicates.take(20).joinToString())
                    headers.filterValues{it>1}.entries.take(8).forEach { (text,count)->details.append("\nRepeated header ($count) · $text") }
                    if(doc.pageCount>300) details.append(" · first 300 pages only")
                }
            }
            DocumentKind.Engine.TEXT->{
                require(file.length()<=2*1024*1024){"Compare text files up to 2 MiB."}
                body.append(file.readText().replace("\r\n","\n"))
            }
            DocumentKind.Engine.OFFICE->{
                if(file.inputStream().use{it.read()}==80) readOffice(file,body,details)
                else details.append(" · Binary file. Export a PDF or modern Office copy to compare text.")
            }
            null ->details.append(" · Exact file comparison only")
        }
        Review(meta.displayName,hash,body.toString(),details.toString())
    }finally{file.delete()}
}

private fun readOffice(file:File,body:StringBuilder,details:StringBuilder) = ZipFile(file).use { zip ->
    require(zip.size()<=15000){"Too many archive parts to review."}
    val names=zip.entries().asSequence().map{it.name}.toList()
    val flags=mapOf("vbaProject.bin" to "Macros","_xmlsignatures/" to "Signature data","externalLinks/" to "External links","pivotTables/" to "Pivots","/charts/" to "Charts","comments" to "Comments","/embeddings/" to "Embedded objects","/media/" to "Media")
    for((pattern,label) in flags) names.count { it.contains(pattern,true) }.takeIf{it>0}?.let{details.append("\n$label · $it parts")}
    val shared=mutableListOf<String>()
    val fonts=linkedSetOf<String>()
    val tags=Regex("""docProps/app\.xml|ppt/slides/_rels/slide\d+\.xml\.rels|xl/tables/table\d+\.xml|word/(document|header\d+|footer\d+|comments|footnotes)\.xml|content\.xml|ppt/(slides/slide|notesSlides/notesSlide)\d+\.xml|xl/(sharedStrings|workbook|worksheets/sheet\d+)\.xml""")
    val selected=names.filter(tags::matches).sortedWith(compareBy({it!="xl/sharedStrings.xml"},{it.length},{it}))
    var budget=24L*1024*1024
    var formulas=0; var revisions=0
    var cell=""
    var printedFormulas=0
    var reporting=false
    var lastBoxWidth=0L;var lastBoxHeight=0L
    var runSize=1800
    var shapeText=0
    var inShape=false
    var riskySlides=0
    val slides=names.count{it.matches(Regex("""ppt/slides/slide\d+\.xml"""))}
    val sheets=names.count{it.matches(Regex("""xl/worksheets/sheet\d+\.xml"""))}
    if(sheets>0)details.append("\nSheets · $sheets")
    if(slides>0)details.append("\nSlides · $slides")
    fun geometry(tag:String,part:String,xml:X){
        if(details.length>=12500)return
        val props=(0 until minOf(12,xml.attributeCount)).joinToString(" "){xml.getAttributeName(it)+"="+xml.getAttributeValue(it).take(40)}
        details.append("\nSection geometry · $part · $tag $props")
    }
    val refs=Regex("""(?i)\b[A-Z]{1,3}[0-9]{1,7}(:[A-Z]{1,3}[0-9]{1,7})?\b""")
    val broken=mutableSetOf<String>()
    for(part in selected){
        val entry=zip.getEntry(part) ?: continue
        require(entry.size in 0..budget){"Office file too complex for text comparison."}
        budget-=entry.size
        val bytes=ByteArray(entry.size.toInt())
        java.io.DataInputStream(zip.getInputStream(entry)).use { stream ->
            stream.readFully(bytes)
            require(stream.read()==-1){"Invalid Office entry size."}
        }
        require(!String(bytes,Charsets.UTF_8).contains("<!DOCTYPE",true)){"Unsupported XML declaration."}
        if(part.startsWith("word/header")||part.startsWith("word/footer")||part=="word/footnotes.xml"){
            if(details.length<12000)details.append("\n"+(if(part=="word/footnotes.xml")"Footnotes" else "Header or footer")+" · $part · "+MessageDigest.getInstance("SHA-256").digest(bytes).take(6).joinToString(""){"%02x".format(it)})
        }
        val parser=Xml.newPullParser()
        parser.setInput(bytes.inputStream(),"UTF-8")
        var sheetType:String?=null
        var field=""
        val value=StringBuilder()
        val dict=part=="xl/sharedStrings.xml"
        val odf=part=="content.xml"
        var inPara=false
        val infoOnly=part=="docProps/app.xml" || part.endsWith(".rels")
        val textStart=body.length
        val graph=linkedMapOf<String,List<String>>()
        if(!dict && !odf && !infoOnly && part!="word/document.xml") body.appendLine(part)
        while(parser.eventType!=X.END_DOCUMENT){
            val tag=parser.name
            when(parser.eventType){
                X.START_TAG->when(tag){
                    "pgSz","pgMar","cols","sectPr"->if(part.startsWith("word/"))geometry(tag,part,parser)
                    "sp"->{inShape=true;shapeText=0;lastBoxWidth=0;lastBoxHeight=0;runSize=1800}
                    "ext"->if(inShape && parser.getAttributeValue(null,"cx")!=null){
                        lastBoxWidth=parser.getAttributeValue(null,"cx")?.toLongOrNull()?:0
                        lastBoxHeight=parser.getAttributeValue(null,"cy")?.toLongOrNull()?:0
                    }
                    "rPr"->if(inShape)runSize=parser.getAttributeValue(null,"sz")?.toIntOrNull()?.coerceIn(100,40000)?:runSize
                    "Pages"->if(infoOnly)field=tag
                    "Relationship"->{
                        val target=parser.getAttributeValue(null,"Target").orEmpty()
                        if(target.startsWith("../media/") && "ppt/"+target.removePrefix("../") !in names && broken.size<20)
                            broken.add(target.take(140))
                    }
                    "definedName"->{
                        field=tag
                        if(details.length<12000)details.append("\nNamed range · "+parser.getAttributeValue(null,"name")?.take(80))
                    }
                    "autoFilter"->if(details.length<12000)details.append("\nFilter · "+part+" "+parser.getAttributeValue(null,"ref")?.take(80))
                    "si"->value.clear()
                    "p","h"->inPara=true
                    "ins","del"->revisions++
                    "rFonts","latin"->for(k in 0 until parser.attributeCount) if(parser.getAttributeName(k) in listOf("ascii","typeface")) fonts.add(parser.getAttributeValue(k))
                    "sheet"->body.appendLine("Sheet · "+parser.getAttributeValue(null,"name")+" · "+(parser.getAttributeValue(null,"state")?:"visible"))
                    "c"->{reporting=false;cell=parser.getAttributeValue(null,"r").orEmpty().take(20);sheetType=parser.getAttributeValue(null,"t");body.append(parser.getAttributeValue(null,"r")).append("  ")}
                    "br"->body.appendLine()
                    "tab"->body.append('\t')
                    "t","f","v","delText"->{field=tag;if(tag=="f"){formulas++;body.append("=")}}
                }
                X.TEXT->when{
                    field=="Pages"->if(details.length<12000)details.append("\nSaved page count · "+parser.text.take(8))
                    field=="definedName"->if(details.length<12000)details.append(" → "+parser.text.take(120))
                    field=="f"->{
                        val formula=parser.text
                        body.append(formula)
                        if(printedFormulas++<500 && details.length<36000){
                            reporting=true
                            val inputs=formulaInputs(formula)
                            val addresses=inputs.joinToString()
                            details.append("\n"+part.substringAfterLast('/').substringBefore('.')+"!$cell · "+formula.take(130))
                            if(cell.isNotBlank() && "!" !in formula && "[" !in formula){
                                graph[cell]=inputs
                            }
                            if(cell in inputs && "!" !in formula)details.append(" · direct self-reference")
                            if(addresses.isNotBlank())details.append(" · references $addresses")
                            if("_xlfn." in formula || "#REF!" in formula || "[" in formula)
                                details.append(" · verify compatibility and external references")
                        }
                    }
                    field=="v" && sheetType=="e"->{
                        body.append(parser.text)
                        if(details.length<36000){
                            details.append("\n$part!$cell · saved error "+parser.text.take(40))
                            savedErrorHint(parser.text)?.let{details.append(" · $it")}
                        }
                    }
                    field=="v" && reporting->{body.append(parser.text);details.append(" · saved "+parser.text.take(60))}
                    inShape && field=="t"->{body.append(parser.text);shapeText+=parser.text.length}
                    dict && field=="t"->value.append(parser.text)
                    field=="v" && sheetType=="s"->body.append(shared.getOrNull(parser.text.toIntOrNull()?:-1)?:"?")
                    field.isNotEmpty() || (odf && inPara)->body.append(parser.text)
                }
                X.END_TAG->when(tag){
                    "sp"->{
                        val font=runSize/100.0
                        if(lastBoxWidth>0 && lastBoxHeight>0 && shapeText>0){
                            val capacity=(lastBoxWidth/12700.0/(font*.53)).toInt().coerceAtLeast(1)*(lastBoxHeight/12700.0/(font*1.16)).toInt().coerceAtLeast(1).toDouble()
                            if(shapeText>capacity && riskySlides++<18)details.append("\nPossible text overflow · $part · $shapeText characters at approximately $font pt")
                        }
                        inShape=false
                    }
                    "si"->shared.add(value.toString())
                    "p","h","c"->{body.appendLine();inPara=false}
                    "Pages","definedName"->field=""
                    "f","t","v","delText"->{if(field=="f")body.append(" → ");field=""}
                }
            }
            require(body.length<2_000_000 && shared.size<200000){"Text review capacity exceeded."}
            parser.next()
        }
        if(graph.isNotEmpty())for(cycle in dependencyLoops(graph)){
            if(details.length<40000)details.append("\nPossible circular reference · $part · $cycle")
        }
        if(part.startsWith("ppt/slides/slide") && body.length-textStart>1600 && details.length<13000)
            details.append("\nDense slide · $part · check text fit")
    }
    if(broken.isNotEmpty())details.append("\nMissing slide media · "+broken.joinToString())
    if(formulas>0)details.append("\n$formulas formulas · saved results only, may be stale · check unsupported and linked formulas")
    if(revisions>0)details.append("\n$revisions tracked revisions")
    if(fonts.isNotEmpty()){
        details.append("\nReferenced fonts · "+fonts.take(20).joinToString())
        val sentinel=android.graphics.Typeface.create("fileyo_missing_family_xyz",0)
        val uncertain=fonts.take(80).filter{!it.startsWith("+") && android.graphics.Typeface.create(it,0)==sentinel}
        if(uncertain.isNotEmpty())details.append("\nPossible Android fallback · "+uncertain.take(20).joinToString()+" · Office fonts may differ")
    }
}
