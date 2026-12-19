// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui.viewers.pdf
import org.junit.Test
import org.junit.Assert.*

class PagePrintsTest {
    @Test fun blankAndSmallDifferences() {
        val scan=PagePrints()
        val p=IntArray(256){-1}
        assertEquals(PageFlag(0,null),scan.accept(0,16,16,p))
        p[10]=0xff555555.toInt()
        assertNull(scan.accept(1,16,16,p))
        assertNull(scan.accept(2,8,32,p))
        assertEquals(PageFlag(3,1),scan.accept(3,16,16,p))
        p[10]++
        assertNull(scan.accept(4,16,16,p))
    }
    @Test(expected=IllegalArgumentException::class)
    fun overBudget() { PagePrints().accept(0,385,1,IntArray(385)) }
}
