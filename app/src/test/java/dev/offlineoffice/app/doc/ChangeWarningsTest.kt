// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc
import org.junit.Assert.*
import org.junit.Test
class ChangeWarningsTest {
    @Test fun repeatedSectionsAndLostParts() {
        val g="Section geometry · word/document.xml · pgSz w=100"
        val before="$g\n$g\nCharts · 1 parts\n2 formulas · saved results only\nMacros · 1 parts"
        val warning=changeWarnings(before,g)
        for(s in listOf("2 × Section","Charts","2 formulas","Macros")) assertTrue(s,warning.contains(s))
        assertEquals("",changeWarnings(before,before))
    }
    @Test fun orderAndFilenameAreIgnored() {
        assertEquals("",changeWarnings("A.xlsx\nSheets · 2\nFilter · A1","B.xlsx\nFilter · A1\nSheets · 2"))
    }
}
