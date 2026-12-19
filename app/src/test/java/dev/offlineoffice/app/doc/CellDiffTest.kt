// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class CellDiffTest {
    private fun sheet(name:String, path:Int, vararg cells:Pair<String,String>) =
        RowBook.Sheet(name, mapOf(1 to cells.map { (address,value) ->
            RowBook.Field("sheet$path.xml#$address",value,value.toIntOrNull()!=null,true)
        }))

    @Test fun alignsBySheetAndAddress() {
        val before=listOf(sheet("A",1,"A1" to "10","B1" to "old","C1" to "=A1"),sheet("B",2,"A1" to "10"))
        val after=listOf(sheet("B",1,"A1" to "10"),sheet("A",2,"A1" to "11","C1" to "=A1+1","D1" to "new"))
        val report=compareCells(before,after)
        assertTrue(report.startsWith("Cell differences · 4"))
        assertTrue(report.contains("A!A1   10 → 11"))
        assertTrue(report.contains("A!B1   “old” → ∅"))
        assertTrue(report.contains("A!C1   “=A1” → “=A1+1”"))
        assertTrue(report.contains("A!D1   ∅ → “new”"))
        assertFalse(report.contains("B!A1"))
    }

    @Test fun countsBeyondDisplayLimit() {
        val rows=(1..151).associateWith { listOf(RowBook.Field("sheet1.xml#A$it","test",false,true)) }
        val report=compareCells(emptyList(),listOf(RowBook.Sheet("Sheet",rows)))
        assertTrue(report.contains("151 (first 150 shown)"))
        assertFalse(report.contains("Sheet!A151"))
    }
}
