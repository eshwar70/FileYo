// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

internal fun markdownCells(row:String):List<String>{
    val line=row.trim()
    if(line.length<2 || !line.startsWith('|') || !line.endsWith('|'))return emptyList()
    val cells=mutableListOf<String>()
    val current=StringBuilder()
    var i=1
    while(i<line.length){
        val c=line[i++]
        if(c=='|'){
            cells+=current.toString().trim()
            current.clear()
        }else if(c=='\\' && i<line.lastIndex && line[i] in "|\\")current.append(line[i++])
        else current.append(c)
    }
    return cells
}
