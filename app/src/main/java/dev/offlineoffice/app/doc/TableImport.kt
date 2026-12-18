// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import dev.offlineoffice.app.text.CsvParser
import java.time.LocalDate

internal data class TableImport(
    val encoding:String="", val separator:String="", val dateOrder:String="",
    val dateColumns:String="", val boundaries:String=""
) : java.io.Serializable {
    fun edges():List<Float> {
        if(boundaries.isBlank()) return emptyList()
        val edges=boundaries.split(',').map { it.trim().toFloatOrNull() ?: error("Enter percentages separated by commas.") }
        require(edges.size<=50 && edges.all { it>0 && it<100 } && edges.zipWithNext().all { (a,b)->a<b }) {
            "Use increasing percentages between 0 and 100."
        }
        return edges
    }
    fun dates():Set<Int> {
        if(dateOrder.isEmpty())return emptySet()
        return dateColumns.split(',').map {
            val n=it.trim().toIntOrNull()
            require(n!=null && n in 1..16384) { "Enter date column numbers starting at 1." }
            n-1
        }.toSet()
    }
    fun rows(text:String):List<List<String>> {
        val columns=dates()
        val pattern=Regex("""(\d{1,2})[-./](\d{1,2})[-./](\d{4})""")
        val rows=CsvParser.parse(text,separator.firstOrNull()?:CsvParser.detectDelimiter(text))
        if(columns.isEmpty()) return rows
        return rows.map { row -> row.mapIndexed cell@{ i,s->
            if(i !in columns) return@cell s
            val (a,b,y)=pattern.matchEntire(s.trim())?.destructured ?:return@cell s
            val (day,month)=if(dateOrder=="DMY") a to b else b to a
            runCatching { LocalDate.of(y.toInt(),month.toInt(),day.toInt()).toString() }.getOrDefault(s)
        } }
    }
}

internal fun TableImport.grid(words:List<TableWord>,width:Float):List<List<String>> {
    val edges=edges()
    if(edges.isEmpty() || width<=0) return inferTable(words)
    val sorted=words.filter { it.text.isNotBlank() }.sortedBy { it.center }
    if(sorted.isEmpty())return emptyList()
    val tolerance=sorted.map{it.height}.sorted()[sorted.size/2]*.55f
    val lines=mutableListOf<MutableList<TableWord>>()
    for (word in sorted) {
        val last=lines.lastOrNull()
        if(last==null || word.center-last.first().center>tolerance) lines.add(mutableListOf(word)) else last.add(word)
    }
    require(lines.size*(edges.size+1L)<=500000){"Use fewer boundaries or a smaller page."}
    return lines.map { line ->
        val cells=line.sortedBy { it.left }.groupBy { w -> edges.count { w.left>=width*it/100 } }
        List(edges.size+1){ cells[it].orEmpty().joinToString(" "){w->w.text.trim()} }
    }
}


// Quote every cell and prevent formula-like OCR text from running when opened in a spreadsheet.
internal fun csvCell(raw:String):String {
    val guarded=if(raw.trimStart().firstOrNull()?.let{it in "=+-@"}==true) "'$raw" else raw
    return "\""+guarded.replace("\"","\"\"")+"\""
}
