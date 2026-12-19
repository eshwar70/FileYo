// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import java.util.Calendar
import org.junit.Test
import org.junit.Assert.assertEquals

class HomeDateTest {
    @Test fun malformedShortcutsFallBackToDefaults(){
        assertEquals(listOf(3,6,2),shortcuts("3,6,2"))
        for(raw in listOf("", "1,2,2","1,2,-1","x","1,2,400"))
            assertEquals(listOf(0,1,2),shortcuts(raw))
    }
    @Test fun dateBucketsCrossYearBoundary() {
        val now=Calendar.getInstance().apply { clear();set(2026,Calendar.JANUARY,1,10,0) }
        val midnight=now.clone() as Calendar
        midnight.set(Calendar.HOUR_OF_DAY,0)
        assertEquals("Today",recentDay(midnight.timeInMillis,now.timeInMillis))
        assertEquals("Yesterday",recentDay(midnight.timeInMillis-1,now.timeInMillis))
        midnight.add(Calendar.DAY_OF_MONTH,-6)
        assertEquals("Last 7 days",recentDay(midnight.timeInMillis,now.timeInMillis))
        assertEquals("Earlier",recentDay(midnight.timeInMillis-1,now.timeInMillis))
    }
}
