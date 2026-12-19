// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui.viewers.pdf

import dev.offlineoffice.app.session.ScanFit
import dev.offlineoffice.app.ui.sheetFooter
import dev.offlineoffice.pdf.PageRect
import dev.offlineoffice.pdf.PdfTextRun
import org.junit.Test
import org.junit.Assert.*

class ReplaceRunsTest {
    private val run=PdfTextRun(1,42,PageRect(4f,8f,44f,15f),400,false,"ABC 123 + ABC 123")
    @Test fun replacesEveryLiteralWithinOneRun() {
        assertEquals("XYZ 123 + XYZ 123",planChange(run,"ABC","XYZ")?.after)
        assertEquals("ABC 123 - ABC 123",planChange(run,"+","-")?.after)
        assertNull(planChange(run,"abc","xyz"))
        assertNull(planChange(run.copy(id=-1),"ABC","XYZ"))
    }
    @Test(expected=IllegalArgumentException::class) fun preventsHugeReplacements(){
        planChange(run.copy(text="a".repeat(2000)),"a","ab")
    }
    @Test fun alignNumbers() {
        assertTrue(amountLike("₹1,234.50"))
        assertTrue(amountLike("123.7%"))
        assertFalse(amountLike("ABC 123"))
        val right=floatArrayOf(10f,5f,110f,15f,0f)
        val left=right.copyOf()
        ScanFit(width=75,alignment=1).fit(right)
        ScanFit(width=75,alignment=-1).fit(left)
        assertEquals(35f,right[0],0f)
        assertEquals(110f,right[2],0f)
        assertEquals(10f,left[0],0f)
        assertEquals(85f,left[2],0f)
    }
    @Test fun sheetNumbers() {
        assertEquals("2 / 8",sheetFooter("",2,8,true,0))
        assertEquals("Final   Page 2 of 8",sheetFooter(" Final ",2,8,true,3))
        assertEquals("Draft",sheetFooter("Draft",2,8,false,2))
    }
}
