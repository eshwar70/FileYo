// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

private val cellAddress=Regex("""(?i)(?<![A-Z0-9_.])(?:'(?:[^']|'')+'!|[\w.]+!)?\$?[A-Z]{1,3}\$?[1-9][0-9]{0,6}(?::\$?[A-Z]{1,3}\$?[1-9][0-9]{0,6})?(?![A-Z0-9_(])""")
internal fun formulaInputs(value:String):List<String>{
    val formula=value.take(4096).replace(Regex(""""(?:""|[^"])*""""),"")
    return cellAddress.findAll(formula).map{it.value.replace("$","")}.distinct().take(24).toList()
}
internal fun changeWarnings(left:String,right:String):String {
    val labels=listOf("Saved page count","Referenced fonts","Sheets","Slides","Section geometry",
        "Header or footer","Footnotes","Slide geometry","Media","Macros","Signature data","External links",
        "Pivots","Charts","Comments","Embedded objects","Named range","Filter","Missing slide media",
        "Possible text overflow","Dense slide","Possible Android fallback")
    val counts=Regex("""^\d+ (?:formulas|tracked revisions)\b""")
    fun entries(body:String)=body.lineSequence().filter{line->
        labels.any{line.startsWith("$it ·")} || counts.containsMatchIn(line)
    }.groupingBy{it}.eachCount().map{(line,count)->if(count==1)line else "$count × $line"}.toSet()
    val a=entries(left);val b=entries(right)
    return if(a==b)"" else buildString{
        appendLine("Check layout changes before saving")
        for(line in (a-b).take(12))appendLine("− "+line.take(250))
        for(line in (b-a).take(12))appendLine("+ "+line.take(250))
        appendLine()
    }
}
internal fun evidence(value:String):String{
    val label=Regex("""(?i)\b(invoice|subtotal|gstin|tax|balance|total|paid|amount|due|date|receipt|iban|account|reference|order)\b""")
    val amount=Regex("""(?:₹|USD|INR|[$€£])\s*[0-9][0-9,.]*|\b[0-9][0-9,]*\.\d{2}\b""")
    val date=Regex("""\b\d{1,4}[-/.]\d{1,2}[-/.]\d{1,4}\b|[\w.+-]{1,64}@[\w.-]+""")
    var page=""
    val result=value.lineSequence().mapIndexedNotNull{index,raw->
        val line=raw.trim().take(1000)
        if(line.matches(Regex("Page [0-9]{1,5}"))){page="$line · ";return@mapIndexedNotNull null}
        val tag=label.find(line)?.value
        val number=amount.find(line)?.value
        val confidence=when{
            tag!=null && number!=null->"Strong match · $tag $number"
            date.containsMatchIn(line)->"Date or contact pattern"
            tag!=null || number!=null->"Possible match"
            else->return@mapIndexedNotNull null
        }
        "${page}$confidence\nLine ${index+1} · ${line.take(280)}"
    }.take(80).toList()
    return if(result.isEmpty())"No matching dates, amounts or contact labels." else "Rule-based matches. Check original values.\n"+result.joinToString("\n\n")
}

/** Same-sheet review graph. Never execute workbook formulas. */
internal fun dependencyLoops(graph:Map<String,List<String>>):List<String>{
    val complete=hashSetOf<String>()
    val active=linkedSetOf<String>()
    val loops=mutableListOf<String>()
    fun visit(key:String){
        if(key in complete || key !in graph || loops.size>=12)return
        if(key in active){
            val cycle=active.dropWhile{it!=key}
            if(cycle.size>1)loops.add((cycle+key).joinToString(" → "))
            return
        }
        if(active.size>=64)return
        active.add(key)
        for(ref in graph.getValue(key))visit(ref)
        active.remove(key)
        complete.add(key)
    }
    graph.keys.forEach(::visit)
    return loops
}

internal fun savedErrorHint(value:String):String?=when(value.uppercase()){
    "#DIV/0!" -> "Check for an empty divisor or zero."
    "#VALUE!" -> "Check the input type, including numbers stored as text."
    "#N/A" -> "Check the lookup value and search range."
    "#REF!" -> "Restore the deleted row, column or referenced sheet."
    "#NAME?" -> "Check function spelling and defined names."
    "#NUM!" -> "Check the numerical limits of the function."
    "#NULL!" -> "Check whether the selected ranges intersect."
    "#SPILL!" -> "Clear cells blocking the result range."
    "#CALC!" -> "Check for an empty or nested array."
    else -> null
}
