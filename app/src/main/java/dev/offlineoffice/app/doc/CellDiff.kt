// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

/** Align by human-visible location. Internal ZIP part names can change after Save As. */
internal fun compareCells(original: List<RowBook.Sheet>, revision: List<RowBook.Sheet>): String {
    fun index(sheets: List<RowBook.Sheet>) = buildMap<Pair<String,String>, RowBook.Field> {
        for (sheet in sheets) for (row in sheet.rows.values) for (field in row) {
            require(put(sheet.title to field.key.substringAfterLast('#'), field) == null)
        }
    }
    fun preview(s: String) = s.take(96).replace("\n", "↵").replace("\r", "↵") + if (s.length > 96) "…" else ""
    fun label(f: RowBook.Field?) = when {
        f == null -> "∅"
        f.numeric -> preview(f.value)
        else -> "“${preview(f.value)}”"
    }
    val before = index(original)
    val after = index(revision)
    var changed = 0
    val rows = StringBuilder()
    for (key in before.keys + after.keys) {
        val a = before[key]
        val b = after[key]
        if (a?.value == b?.value && a?.numeric == b?.numeric && a?.style==b?.style &&
            a?.cached==b?.cached && a?.hidden==b?.hidden) continue
        if (++changed <= 150) {
            rows.append("${preview(key.first)}!${key.second}   ${label(a)} → ${label(b)}")
            if(a!=null && b!=null && a.style!=b.style){
                val fields=(a.style.keys+b.style.keys).filter{a.style[it]!=b.style[it]}
                rows.append(" · changed "+fields.joinToString())
            }
            if(a?.cached!=b?.cached){
                rows.append(" · saved result ${preview(a?.cached.orEmpty()).ifEmpty{"∅"}} → ${preview(b?.cached.orEmpty()).ifEmpty{"∅"}}")
            }
            if(a?.hidden==true || b?.hidden==true)rows.append(" · hidden in "+when{
                a?.hidden==true && b?.hidden==true->"both"
                a?.hidden==true->"original"
                else->"revision"
            })
            rows.appendLine()
        }
    }
    return buildString {
        appendLine("Cell differences · $changed" + if (changed > 150) " (first 150 shown)" else "")
        appendLine("Direct cell styles, merged ranges and saved results. No formula recalculation. Formula text limited to 8,192 characters. ∅ means absent in the compared data.")
        val originalSheets=original.associateBy{it.title}
        val revisedSheets=revision.associateBy{it.title}
        var structural=0
        for(name in originalSheets.keys+revisedSheets.keys){
            val left=originalSheets[name]
            val right=revisedSheets[name]
            fun entry(note:String){
                if(++structural<=50)appendLine("${preview(name)} · $note")
            }
            if(left==null)entry("added sheet")
            else if(right==null)entry("removed sheet")
            else if(left.hidden!=right.hidden)entry(if(right.hidden)"sheet hidden" else "sheet revealed")
            val mergedBefore=left?.merges.orEmpty()
            val mergedAfter=right?.merges.orEmpty()
            (mergedBefore-mergedAfter).forEach{entry("removed merge $it")}
            (mergedAfter-mergedBefore).forEach{entry("added merge $it")}
        }
        if(structural>50)appendLine("Showing first 50 of $structural structural changes.")
        append(rows)
    }
}

/** Resolve direct style references so same-ID style changes and reordered format tables are visible. */
internal fun worksheetStyles(root:org.w3c.dom.Element):List<Map<String,String>> {
    fun children(parent:org.w3c.dom.Element)=buildList<org.w3c.dom.Element> {
        var node=parent.firstChild
        while(node!=null){
            if(node is org.w3c.dom.Element)add(node)
            node=node.nextSibling
        }
    }
    fun signature(node:org.w3c.dom.Element,depth:Int=0,exclude:Set<String> = emptySet()):String{
        require(depth<=12){"Unsupported style nesting"}
        val attributes=node.attributes
        val attrs=(0 until attributes.length).map{attributes.item(it)}.filter{it.nodeName !in exclude}
            .map{"${it.nodeName}=${it.nodeValue.length}:${it.nodeValue}"}.sorted()
        return node.localName+attrs.toString()+children(node).joinToString(prefix="{",postfix="}"){signature(it,depth+1)}
    }
    val tables=children(root).associateBy{it.localName}
    fun table(name:String)=tables[name]?.let{children(it)}.orEmpty()
    val fonts=table("fonts").map{signature(it)}
    val borders=table("borders").map{signature(it)}
    val fills=table("fills").map{signature(it)}
    val formats=table("numFmts").associate{it.getAttribute("numFmtId") to it.getAttribute("formatCode")}
    fun ref(xf:org.w3c.dom.Element,key:String,items:List<String>):String{
        val id=xf.getAttribute(key).ifEmpty{"0"}.toInt()
        return items.getOrNull(id)?:"id$id"
    }
    val ignore=setOf("fontId","borderId","fillId","numFmtId","xfId")
    return table("cellXfs").map{xf->
        val number=xf.getAttribute("numFmtId").ifEmpty{"0"}
        mapOf("font" to ref(xf,"fontId",fonts),"fill" to ref(xf,"fillId",fills),
            "border" to ref(xf,"borderId",borders),"number format" to (formats[number]?:number),
            "alignment or style flags" to signature(xf,exclude=ignore))
    }
}
