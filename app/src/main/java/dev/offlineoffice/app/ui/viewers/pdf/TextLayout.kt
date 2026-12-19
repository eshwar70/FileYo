// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui.viewers.pdf

import dev.offlineoffice.pdf.PdfTextRun
import kotlin.math.abs

private val PdfTextRun.height get()=(rect.bottom-rect.top).coerceAtLeast(1f)
private val PdfTextRun.cy get()=(rect.bottom+rect.top)/2
private fun PdfTextRun.sameRow(other:PdfTextRun)=abs(cy-other.cy)<.48f*minOf(height,other.height)
private fun PdfTextRun.disjoint(other:PdfTextRun)=rect.right<=other.rect.left || rect.left>=other.rect.right

/** Limit table inference to disjoint, repeated column positions. Never combine unrelated pieces. */
internal fun tableRegion(origin:PdfTextRun,runs:List<PdfTextRun>): List<List<PdfTextRun>> {
    val page=runs.filter { it.page==origin.page && it.id>=0 }
    val first=page.filter{origin.sameRow(it)}.sortedBy { it.rect.left }
    if(first.size !in 2..12 || !first.zipWithNext().all { (a,b)->a.disjoint(b) })return emptyList()
    val lines=page.filter{ abs(it.rect.left-first[0].rect.left)<=origin.height*.65f }
        .sortedBy { it.cy }.mapNotNull { seed ->
            val cells=page.filter{seed.sameRow(it)}.sortedBy { it.rect.left }
            if(cells.size!=first.size || !cells.zipWithNext().all { (a,b)->a.disjoint(b) }) return@mapNotNull null
            cells.takeIf { first.zip(cells).all{(a,b)->
                minOf(abs(a.rect.left-b.rect.left),abs(a.rect.right-b.rect.right))<=origin.height*.65f
            } }
        }.distinct().take(24)
    return lines.takeIf{it.size>=2 && it.flatten().contains(origin) && it.flatten().distinct().size==it.flatten().size
        && it.size*first.size<=100} ?: emptyList()
}

/** Reuse existing line boxes with similar alignment, style and leading. */
internal fun paragraphRegion(origin:PdfTextRun,runs:List<PdfTextRun>): List<PdfTextRun> {
    val group=mutableListOf(origin)
    if(origin.id<0)return emptyList()
    for(next in runs.filter { it.page==origin.page && it.id>=0 && it.cy>origin.cy }.sortedBy { it.cy }) {
        if(group.size>=12)break
        val gap=next.cy-group.last().cy
        if(gap<origin.height*.65f || gap>origin.height*2.35f ||
            abs(next.rect.left-origin.rect.left)>origin.height ||
            abs(next.height-origin.height)>origin.height*.35f ||
            next.weight!=origin.weight || next.italic!=origin.italic) break
        group.add(next)
    }
    return group.takeIf{it.size>=2 && it.all { row->runs.none{other->other!=row && row.sameRow(other)} }} ?: emptyList()
}

internal fun wrapIntoLines(text:String,boxes:List<PdfTextRun>,measure:(String)->Float): List<String>? {
    if(boxes.isEmpty() || text.length>4096 || text.isBlank())return null
    val words=text.trim().split(Regex("\\s+"))
    if(words.size<boxes.size)return null
    val result=mutableListOf<String>()
    var at=0
    for((i,box) in boxes.withIndex()){
        val limit=measure(box.text)*1.04f
        val stop=words.size-(boxes.lastIndex-i)
        var line=""
        while(at<stop){
            val trial=if(line.isEmpty()) words[at] else "$line ${words[at]}"
            if(trial.length>2048 || measure(trial)>limit)break
            line=trial
            at++
        }
        if(line.isEmpty())return null
        result.add(line)
    }
    return result.takeIf{at==words.size}
}

internal fun suggestedAnchor(origin:PdfTextRun,neighbors:List<PdfTextRun>):Int {
    if(amountLike(origin.text))return 1
    var left=0
    var right=0
    for(n in neighbors){
        if(n.page!=origin.page || n.sameRow(origin) || abs(n.cy-origin.cy)>origin.height*12)continue
        if(abs(n.rect.left-origin.rect.left)<origin.height*.35f)left++
        if(abs(n.rect.right-origin.rect.right)<origin.height*.35f)right++
    }
    return when{left>=2 && left>right -> -1; right>=2 && right>left ->1;else->0}
}
