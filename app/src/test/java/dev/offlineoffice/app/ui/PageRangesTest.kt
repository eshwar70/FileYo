// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import org.junit.Assert.*
import org.junit.Test

class PageRangesTest {
    @Test fun blankUsesAllPagesInOrder() = assertEquals(listOf(listOf(0,1,2)), parsePageGroups(" ",3))
    @Test fun splitConcatAndReverse() = assertEquals(listOf(listOf(0,1,2,4),listOf(3,2,1)), parsePageGroups("1-3, 5;4 - 2",5))
    @Test fun rejectsOutOfRangeAndEmptySelections() {
        for (text in listOf("0","-2","3-","1;","1,","x","10000000000000000","2-5")) {
            assertThrows(Exception::class.java) { parsePageGroups(text,4) }
        }
    }
    @Test fun rejectsTooManyOutputsAndExcessExpansion() {
        assertThrows(IllegalArgumentException::class.java) { parsePageGroups("1;".repeat(100)+"1",1) }
        assertThrows(IllegalArgumentException::class.java) { parsePageGroups("1-12000,12000-1",12000) }
    }
}
