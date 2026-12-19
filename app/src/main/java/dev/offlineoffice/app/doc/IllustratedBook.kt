// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.text.StaticLayout
import android.text.TextPaint
import java.io.*
import java.util.zip.ZipFile
import javax.xml.parsers.SAXParserFactory
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler

/** Narrow XHTML subset. No web renderer, external requests or archive extraction. */
internal suspend fun illustratedBook(file:File,target:File){
    val paths=epubSpine(file)
    val pdf=PdfDocument()
    var page:PdfDocument.Page?=null
    var count=0
    var y=40
    var remaining=1_000_000L
    var pixels=0L
    fun room(height:Int):Canvas{
        if(y+height>802){page?.let(pdf::finishPage);page=null}
        if(page==null){
            require(++count<=300){"Choose a shorter book."}
            page=pdf.startPage(PdfDocument.PageInfo.Builder(595,842,count).create())
            y=40
        }
        return checkNotNull(page).canvas
    }
    try{
        ZipFile(file).use{zip->
            val whitespace=Regex("\\s+")
            val parser=SAXParserFactory.newInstance().apply{isNamespaceAware=true}.newSAXParser()
            for(path in paths){
                currentCoroutineContext().ensureActive()
                val chapter=checkNotNull(zip.getEntry(path))
                remaining-=chapter.size
                require(remaining>=0){"Choose a smaller illustrated book."}
                val bytes=ByteArray(chapter.size.toInt())
                DataInputStream(zip.getInputStream(chapter)).use{it.readFully(bytes)}
                val xml=bytes.decodeToString(throwOnInvalidSequence=true)
                require(!xml.contains("<!DOCTYPE",true) && '\u0000' !in xml){"Use simple XHTML without an external document type."}
                val handler=object:DefaultHandler(){
                    var skip=0
                    var heading=false
                    val buffer=StringBuilder()
                    val headings=setOf("h1","h2","h3","h4","h5","h6")
                    val blocks=headings+setOf("p","li","div","br","tr","section","blockquote")
                    fun flush(){
                        val line=buffer.toString().trim().replace(whitespace," ")
                        buffer.clear()
                        if(line.isEmpty())return
                        val paint=TextPaint(Paint.ANTI_ALIAS_FLAG).apply{
                            textSize=if(heading)19f else 12f
                            typeface=if(heading)Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                        }
                        val layout=StaticLayout.Builder.obtain(line,0,line.length,paint,515).setIncludePad(false).build()
                        var first=0
                        while(first<layout.lineCount){
                            val top=layout.getLineTop(first)
                            val canvas=room(layout.getLineBottom(first)-top)
                            var last=first
                            while(last+1<layout.lineCount && y+layout.getLineBottom(last+1)-top<=802)last++
                            val bottom=layout.getLineBottom(last)
                            canvas.save()
                            canvas.translate(40f,(y-top).toFloat())
                            canvas.clipRect(0,top,515,bottom)
                            layout.draw(canvas)
                            canvas.restore()
                            y+=bottom-top+6
                            first=last+1
                        }
                    }
                    fun image(href:String){
                        val name=java.net.URI(path).resolve(href).normalize()
                        require(!name.isAbsolute && name.authority==null && safeArchivePath(name.path)){"Use local images only."}
                        val photo=checkNotNull(zip.getEntry(name.path)){"Missing chapter image."}
                        require(photo.size in 1..4_194_304L){"Large chapter image. Turn off Illustrated EPUB."}
                        val data=ByteArray(photo.size.toInt())
                        DataInputStream(zip.getInputStream(photo)).use{it.readFully(data)}
                        val options=BitmapFactory.Options().apply{inJustDecodeBounds=true;inSampleSize=1}
                        BitmapFactory.decodeByteArray(data,0,data.size,options)
                        require(options.outWidth in 1..16384 && options.outHeight in 1..16384){"Unsupported chapter image."}
                        while(maxOf(options.outWidth,options.outHeight)/options.inSampleSize>1024)options.inSampleSize*=2
                        pixels+=options.outWidth.toLong()*options.outHeight/options.inSampleSize/options.inSampleSize
                        require(pixels<=12_000_000){"Too many illustrations. Use text mode."}
                        options.inJustDecodeBounds=false
                        val b=checkNotNull(BitmapFactory.decodeByteArray(data,0,data.size,options))
                        try{
                            val scale=minOf(515f/b.width,720f/b.height,1f)
                            val x=(595-b.width*scale)/2
                            val h=kotlin.math.ceil(b.height*scale).toInt()
                            val canvas=room(h)
                            canvas.drawBitmap(b,null,RectF(x,y.toFloat(),595-x,y+h.toFloat()),Paint(Paint.FILTER_BITMAP_FLAG))
                            y+=h+8
                        }finally{b.recycle()}
                    }
                    override fun startElement(uri:String?,local:String?,q:String?,a:Attributes){
                        if(skip>0 || local in listOf("head","script","style")){skip++;return}
                        if(local in blocks || local=="img")flush()
                        if(local in headings)heading=true
                        if(local=="li")buffer.append("• ")
                        if(local=="img")image(checkNotNull(a.getValue("src")))
                    }
                    override fun endElement(uri:String?,local:String?,q:String?){
                        if(skip>0){skip--;return}
                        if(local in blocks)flush()
                        if(local in headings)heading=false
                        if(local=="td")buffer.append(' ')
                    }
                    override fun characters(chars:CharArray,start:Int,length:Int){if(skip==0)buffer.append(chars,start,length)}
                }
                parser.parse(InputSource(StringReader(xml)),handler)
                handler.flush()
            }
        }
        require(page!=null){"No readable book content."}
        page?.let(pdf::finishPage)
        page=null
        target.outputStream().use(pdf::writeTo)
    }finally{
        page?.let(pdf::finishPage)
        pdf.close()
    }
}
