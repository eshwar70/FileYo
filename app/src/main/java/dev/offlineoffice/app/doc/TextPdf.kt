// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.StaticLayout
import android.text.TextPaint
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File

/** Paginate local text, drawing a bounded block at a time. No resource loading or HTML. */
internal suspend fun writeTextPdf(target: File, text: String, markdown: Boolean) {
    require(text.isNotBlank()) { "No readable text found." }
    require(text.length<=350000) { "Choose a shorter text file for PDF export." }
    try {
        drawTextPdf(target,text,markdown)
    } catch (e:IllegalStateException) {
        if(e.stackTrace.none { it.className=="android.graphics.pdf.PdfDocument" && it.methodName=="startPage" }) throw e
        currentCoroutineContext().ensureActive()
        basicTextPdf(target,text,markdown)
    }
}

private suspend fun drawTextPdf(target:File,text:String,markdown:Boolean){
    val heading = Regex("^(#{1,6}) +(.+)$")
    val list = Regex("^([ \t]*)[-*+] +")
    val pdf = PdfDocument()
    var number = 0
    var y = 42
    fun start(): PdfDocument.Page {
        require(++number<=300) { "Export up to 300 pages at a time." }
        y = 42
        return pdf.startPage(PdfDocument.PageInfo.Builder(595,842,number).create())
    }
    var page: PdfDocument.Page? = null
    try {
        val pen = TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        var code = false
        val border=android.graphics.Paint().apply{style=android.graphics.Paint.Style.STROKE;strokeWidth=.5f;color=0xff889c9b.toInt()}
        val lines=text.lines()
        val divider=Regex(":?-{3,}:?")
        for ((index,raw) in lines.withIndex()) {
            currentCoroutineContext().ensureActive()
            if (markdown && raw.startsWith("```")) {
                code = !code
                continue
            }
            val cells=if(markdown && !code)markdownCells(raw) else emptyList()
            if(cells.isNotEmpty()){
                if(cells.all{it.matches(divider)})continue
                require(cells.size<=16){"Use Word export for tables wider than 16 columns."}
                val header=lines.getOrNull(index+1)?.let{markdownCells(it)}?.let{it.size==cells.size && it.all{v->v.matches(divider)}}==true
                val w=511f/cells.size
                pen.textSize=if(cells.size>8)8f else 10f
                pen.typeface=if(header)Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                val blocks=cells.map { c->StaticLayout.Builder.obtain(c,0,c.length,pen,w.toInt()-8).setIncludePad(false).build() }
                val h=blocks.maxOf{it.height}+10
                require(h<=758){"A table cell spans several pages. Use Word export."}
                if(y+h>800){page?.let(pdf::finishPage);page=null}
                val canvas=(page ?: start().also{page=it}).canvas
                blocks.forEachIndexed{i,b->
                    val x=42f+w*i
                    canvas.drawRect(x,y.toFloat(),x+w,y+h.toFloat(),border)
                    canvas.save()
                    canvas.translate(x+4,y+5f)
                    b.draw(canvas)
                    canvas.restore()
                }
                y+=h
                continue
            }
            val match = if (markdown && !code) heading.matchEntire(raw) else null
            val line = match?.groupValues?.get(2) ?: if (markdown && !code) raw.replaceFirst(list, "$1• ") else raw
            pen.textSize = if (match == null) 11.5f else (23 - match.groupValues[1].length * 2).coerceAtLeast(13).toFloat()
            pen.typeface = when {
                match != null -> Typeface.DEFAULT_BOLD
                code -> Typeface.MONOSPACE
                else -> Typeface.DEFAULT
            }
            if (match != null) y+=6
            val layout = StaticLayout.Builder.obtain(line,0,line.length,pen,511)
                .setIncludePad(false).setLineSpacing(2f,1f).build()
            var first = 0
            while (first < layout.lineCount) {
                val top = layout.getLineTop(first)
                if (y+layout.getLineBottom(first)-top > 800) {
                    page?.let(pdf::finishPage)
                    page = null
                }
                val current = page ?: start().also { page=it }
                var last = first
                while (last+1 < layout.lineCount && y+layout.getLineBottom(last+1)-top <= 800) last++
                val height = layout.getLineBottom(last)-top
                val canvas = current.canvas
                canvas.save()
                canvas.translate(42f,(y-top).toFloat())
                canvas.clipRect(0,top,511,top+height)
                layout.draw(canvas)
                canvas.restore()
                y+=height
                first=last+1
            }
        }
        require(page != null) { "No text to export." }
        page?.let(pdf::finishPage)
        page=null
        target.outputStream().use(pdf::writeTo)
    } finally {
        page?.let(pdf::finishPage)
        pdf.close()
    }
}
