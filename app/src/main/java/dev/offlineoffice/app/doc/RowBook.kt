// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import java.io.*
import java.util.zip.*
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult
import org.w3c.dom.*

private const val ns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
private fun NodeList.elements()=List(length){item(it) as Element}
private fun Element.parts(tag:String)=getElementsByTagNameNS(ns,tag).elements()

/** Only changes existing simple cells in an explicit copy. Signed, protected and complex sheets stay in the editor. */
internal class RowBook(source:InputStream,private val exportOnly:Boolean=false,private val displayValues:Boolean=false,
    private val compareOnly:Boolean=false,private val includeHidden:Boolean=false){
    data class Field(val key:String,val value:String,val numeric:Boolean,val editable:Boolean,
        val style:Map<String,String> = emptyMap(),val cached:String?=null,val hidden:Boolean=false)
    data class Sheet(val title:String,val rows:Map<Int,List<Field>>,val merges:Set<String> = emptySet(),val hidden:Boolean=false)
    private val parts=linkedMapOf<String,ByteArray>()
    private val targets=linkedMapOf<String,Pair<String,Field>>()
    val sheets:List<Sheet>
    private fun read(path:String):Document{
        val bytes=checkNotNull(parts[path]){"Missing spreadsheet part"}
        require(bytes.size<=4*1024*1024 && bytes.none{it==0.toByte()} && !String(bytes,Charsets.UTF_8).contains("<!DOCTYPE",true)){"Unsupported spreadsheet XML"}
        val reader=DocumentBuilderFactory.newInstance().apply{isNamespaceAware=true;isExpandEntityReferences=false}.newDocumentBuilder()
        reader.setEntityResolver{_,_->error("External references unavailable")}
        return reader.parse(org.xml.sax.InputSource(bytes.inputStream()).apply{encoding="UTF-8"})
    }
    init{
        var remaining=16*1024*1024
        ZipInputStream(source.buffered()).use{z->
            val buf=ByteArray(32768)
            while(true){
                val e=z.nextEntry?:break
                require(parts.size<1500 && e.name !in parts && !e.name.startsWith("/") && ".." !in e.name.split('/') && '\\' !in e.name){"Unsupported archive structure"}
                require(!e.name.contains("vbaProject",true)&&!e.name.contains("_xmlsignatures",true)){"Use the editor for signed files or macros"}
                val result=ByteArrayOutputStream()
                while(true){
                    val n=z.read(buf)
                    if(n<0)break
                    remaining-=n
                    require(remaining>=0){"Use the editor above 16 MiB expanded"}
                    result.write(buf,0,n)
                }
                parts[e.name]=result.toByteArray()
            }
        }
        val book=read("xl/workbook.xml").documentElement
        require(book.parts("workbookProtection").none{it.attributes.length>0}){"Protected workbook"}
        val rel=read("xl/_rels/workbook.xml.rels").getElementsByTagNameNS("*","Relationship").elements().associate{
            it.getAttribute("Id") to it.getAttribute("Target").removePrefix("/").removePrefix("xl/")
        }
        val shared=if("xl/sharedStrings.xml" in parts)read("xl/sharedStrings.xml").documentElement.parts("si") else emptyList()
        val formats=if(displayValues && "xl/styles.xml" in parts)
            read("xl/styles.xml").documentElement.parts("cellXfs").firstOrNull()?.parts("xf")?.map{it.getAttribute("numFmtId").toIntOrNull()}.orEmpty()
            else emptyList()
        require(!includeHidden || compareOnly)
        val styles=if(compareOnly && "xl/styles.xml" in parts) worksheetStyles(read("xl/styles.xml").documentElement) else emptyList()
        val address=Regex("([A-Z]{1,3})([1-9][0-9]{0,6})")
        var count=0
        sheets=book.parts("sheet").mapNotNull{sheet->
            val hiddenSheet=sheet.getAttribute("state") !in listOf("","visible")
            if(hiddenSheet && !includeHidden)return@mapNotNull null
            val id=sheet.getAttributeNS("http://schemas.openxmlformats.org/officeDocument/2006/relationships","id")
            val path="xl/"+(rel[id]?:return@mapNotNull null)
            if(!Regex("""xl/worksheets/sheet\d+\.xml""").matches(path))return@mapNotNull null
            val doc=read(path).documentElement
            if(doc.getElementsByTagNameNS("*","sheetProtection").length>0){
                require(!exportOnly && !compareOnly){"A visible sheet is protected. Use Office export for this workbook."}
                return@mapNotNull null
            }
            if(!exportOnly && !compareOnly && listOf("mergeCell","dataValidation").any{doc.getElementsByTagNameNS("*",it).length>0})return@mapNotNull null
            val hidden=java.util.BitSet()
            if(exportOnly || compareOnly)for(column in doc.parts("col")){
                if(column.getAttribute("hidden") !in listOf("1","true"))continue
                val from=column.getAttribute("min").toInt()
                val to=column.getAttribute("max").toInt()
                require(from in 1..16384 && to in from..16384)
                hidden.set(from,to+1)
            }
            val rows=linkedMapOf<Int,MutableList<Field>>()
            for(cell in doc.parts("c")){
                require(++count<=25000){"Use the editor above 25,000 cells"}
                val hiddenRow=(cell.parentNode as? Element)?.getAttribute("hidden") in listOf("1","true")
                if(hiddenRow && !includeHidden)continue
                val addr=cell.getAttribute("r")
                val row=address.matchEntire(addr)?.groupValues?.get(2)?.toInt()?:continue
                val hiddenCell=hiddenRow || hiddenSheet || hidden[addr.takeWhile{it in 'A'..'Z'}.fold(0){n,c->n*26+(c-'A')+1}]
                if(hiddenCell && !includeHidden)continue
                val type=cell.getAttribute("t")
                val raw=cell.parts("v").firstOrNull()?.textContent.orEmpty()
                val item=when(type){
                    "s"->shared.getOrNull(raw.toIntOrNull()?:-1)?:error("Invalid text reference")
                    "inlineStr"->cell.parts("is").firstOrNull()
                    else->null
                }
                val formula=cell.parts("f").firstOrNull()
                val value=when{
                    displayValues && raw.isNotEmpty() && type in listOf("","n")->formattedCell(raw,formats.getOrNull(cell.getAttribute("s").toIntOrNull()?:0))
                    displayValues && formula!=null && raw.isNotEmpty() && item==null->raw
                    formula!=null->"="+formula.textContent.take(if(compareOnly)8192 else 300)
                    item!=null->item.parts("t").joinToString(""){it.textContent}
                    else->raw
                }
                require(value.length<32768)
                val numeric=type in listOf("","n") && raw.isNotEmpty()
                val editable=formula==null && type in listOf("","n","s","inlineStr") && item?.parts("r").isNullOrEmpty() && value.length<=4096
                val key="$path#$addr"
                val field=if(compareOnly){
                    val index=cell.getAttribute("s").ifEmpty{"0"}.toInt()
                    val style=styles.getOrNull(index)?:mapOf("style index" to index.toString())
                    Field(key,value,numeric,false,style,if(formula!=null)raw.take(32767) else null,hiddenCell)
                }else Field(key,value,numeric,editable)
                require(targets.put(key,path to field)==null)
                rows.getOrPut(row){mutableListOf()}.add(field)
            }
            val merges=if(compareOnly)doc.parts("mergeCell").map{it.getAttribute("ref").take(32)}.toSet() else emptySet()
            if(rows.isEmpty() && !compareOnly)null else Sheet(sheet.getAttribute("name"),rows,merges,hiddenSheet)
        }
        require(sheets.isNotEmpty()){"No simple visible rows. Use the editor for merged, validated or protected sheets."}
    }
    fun write(file:File,changes:Map<String,String>){
        check(!exportOnly && !displayValues && !compareOnly)
        require(changes.isNotEmpty() && changes.size<=25000)
        val updates=changes.keys.groupBy { targets.getValue(it).first }
        ZipOutputStream(file.outputStream().buffered()).use{z->
            for((path,data) in parts){
                z.putNextEntry(ZipEntry(path))
                if(path !in updates && path!="xl/workbook.xml")z.write(data)
                else{
                    val doc=read(path)
                    if(path=="xl/workbook.xml"){
                        val calcPr = doc.documentElement.parts("calcPr").firstOrNull()
                            ?: doc.createElementNS(ns, "calcPr").also { doc.documentElement.appendChild(it) }
                        calcPr.setAttribute("fullCalcOnLoad","1")
                        calcPr.setAttribute("forceFullCalc","1")
                    }else for(cell in doc.documentElement.parts("c")){
                        val key="$path#"+cell.getAttribute("r")
                        val value=changes[key]?:continue
                        val field=targets.getValue(key).second
                        require(valid(field,value)){"Invalid value in ${cell.getAttribute("r")}"}
                        while(cell.hasChildNodes())cell.removeChild(cell.firstChild)
                        if(field.numeric){
                            cell.setAttribute("t","n")
                            cell.appendChild(doc.createElementNS(ns,"v")).textContent=value.trim()
                        }else{
                            cell.setAttribute("t","inlineStr")
                            val t=doc.createElementNS(ns,"t")
                            t.setAttributeNS("http://www.w3.org/XML/1998/namespace","xml:space","preserve")
                            t.textContent=value
                            cell.appendChild(doc.createElementNS(ns,"is")).appendChild(t)
                        }
                    }
                    val bytes=ByteArrayOutputStream()
                    TransformerFactory.newInstance().newTransformer().transform(DOMSource(doc),StreamResult(bytes))
                    z.write(bytes.toByteArray())
                }
                z.closeEntry()
            }
        }
        val saved=file.inputStream().use{RowBook(it)}
        require(changes.all{(key,value)->saved.targets[key]?.second?.value==if(targets.getValue(key).second.numeric)value.trim() else value}){"Spreadsheet verification failed"}
    }
    companion object{
        fun valid(field:Field,value:String)=field.editable && value.length<=4096 && value.none{it<' ' && it !in "\r\n\t"} &&
            (!field.numeric || (value.trim().toBigDecimalOrNull()!=null && value.toDoubleOrNull()?.isFinite()==true))
    }
}
