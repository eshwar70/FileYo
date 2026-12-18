// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import java.io.File

/** A deliberately limited reader for direct, uncompressed PDF outlines.
 * Suggestions only. The final page ranges are shown before exporting and PDFium writes every page.
 */
internal fun bookmarkGroups(file: File, pageCount: Int):List<List<Int>> {
    require(file.length() in 1..(16L*1024*1024) && pageCount in 2..20000) {
        "Use page ranges for single-page or large files over 16 MiB."
    }
    return outlineGroups(file.readText(Charsets.ISO_8859_1),pageCount)
}

internal fun outlineGroups(raw:String, count:Int):List<List<Int>> {
    val unavailable="No supported bookmarks found. Enter the page ranges manually."
    val objects=mutableMapOf<Int,String>()
    val header=Regex("""(?m)^[ \t]{0,10}(\d{1,9})\s+0\s+obj\b""")
    val starts=header.findAll(raw).take(30001).toList()
    require(starts.size in 1..30000) { unavailable }
    for((i,match) in starts.withIndex()) {
        val begin=match.range.last+1
        val end=minOf(starts.getOrNull(i+1)?.range?.first ?: raw.length,begin+32768)
        val value=raw.substring(begin,end)
        val id=match.groupValues[1].toInt()
        require(id !in objects) { unavailable }
        if("stream" !in value && "endobj" in value) objects[id]=value.substringBefore("endobj")
    }
    fun String.ref(key:String) = Regex("""/$key\s+(\d{1,9})\s+0\s+R\b""").find(this)?.groupValues?.get(1)?.toInt()
    val catalogType=Regex("""/Type\s*/Catalog\b""")
    val catalog=objects.values.singleOrNull { catalogType.containsMatchIn(it) } ?: error(unavailable)
    val pages=mutableMapOf<Int,Int>()
    val seen=mutableSetOf<Int>()
    val children=Regex("""/Kids\s*\[([^\]]+)]""")
    val refs=Regex("""(\d{1,9})\s+0\s+R\b""")
    val pageType=Regex("""/Type\s*/Page\b""")
    fun visit(id:Int,depth:Int) {
        require(depth<32 && seen.add(id)) { unavailable }
        val obj=objects[id] ?: error(unavailable)
        if(pageType.containsMatchIn(obj)) pages[id]=pages.size
        else {
            val kids=children.find(obj)?.groupValues?.get(1) ?: error(unavailable)
            refs.findAll(kids).forEach { visit(it.groupValues[1].toInt(),depth+1) }
        }
    }
    visit(catalog.ref("Pages") ?: error(unavailable),0)
    require(pages.size==count) { unavailable }
    val outline=objects[catalog.ref("Outlines")] ?: error(unavailable)
    val destinations=sortedSetOf(0)
    val target=Regex("""/(?:Dest|D)\s*\[\s*(\d{1,9})\s+0\s+R\b""")
    var next=outline.ref("First")
    while(next!=null) {
        require(seen.add(next) && destinations.size<=100) { unavailable }
        val obj=objects[next] ?: error(unavailable)
        val action=objects[obj.ref("A")] ?: obj
        val ref=target.find(action)?.groupValues?.get(1)?.toInt() ?: error(unavailable)
        destinations.add(pages[ref] ?: error(unavailable))
        next=obj.ref("Next")
    }
    require(destinations.size in 2..100) { unavailable }
    return (destinations.toList()+count).zipWithNext { a,b -> (a until b).toList() }
}
