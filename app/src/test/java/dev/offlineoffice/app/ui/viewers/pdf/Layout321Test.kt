// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui.viewers.pdf
import org.junit.Test
import org.junit.Assert.*
import dev.offlineoffice.pdf.*
class Layout321Test {
    @Test fun labels(){
        val style=dev.offlineoffice.app.ui.LabelStyle(skipCover=true,start=4)
        assertEquals(4,style.number(1))
        assertEquals(6,style.number(3))
        assertEquals(18f,style.x(600f,120f,0),0f)
        assertEquals(240f,style.x(600f,120f,1),0f)
        assertEquals(462f,style.x(600f,120f,2),0f)
    }
    private fun box(x:Int,y:Int)=PdfTextRun(0,10*y+x,PageRect(x*130f,y*14f,x*130f+110,y*14f+10),400,false,"12345 6789")
    @Test fun tableCells(){
        val cells=(1..3).flatMap{y->(1..3).map{x->box(x,y)}}
        assertEquals(cells,tableRegion(cells[3],cells.reversed()).flatten())
        assertTrue(paragraphRegion(cells[0],cells).isEmpty())
        assertTrue(tableRegion(cells[0],cells.take(3)).isEmpty())
    }
    @Test fun reflow(){
        val lines=(1..3).map {box(1,it)}
        assertEquals(lines,paragraphRegion(lines[0],lines))
        assertEquals(listOf("One two","three four","five six"), wrapIntoLines("One two three four five six",lines){it.length.toFloat()})
        assertNull(wrapIntoLines("unbreakablylong second third",lines){it.length.toFloat()})
    }
    @Test fun fields(){
        val f=FormField(0,0,FormField.Type.TEXT,0,"field","abc",false,box(1,1).rect,emptyList())
        assertEquals("xyz",fieldChange(f,"abc","xyz")?.after)
        for(flag in listOf(1,4096,8192))assertNull(fieldChange(f.copy(flags=flag),"abc","xyz"))
    }
}
