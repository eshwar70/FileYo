// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.session

import org.junit.Assert.*
import org.junit.Test

class ScanPixelsTest {
    private val bg = 0xfff1f5fb.toInt()
    private val blue = 0xff153573.toInt()

    @Test fun blueBoldStemsAndTightBox() {
        val a = IntArray(60*48) { bg }
        for (y in 8 until 38) for (x in 12 until 17) a[60*y+x] = blue
        val result = ScanPixels.clean(a,60,48,6,5,31,42)
        assertArrayEquals(intArrayOf(blue,1,12,8,17,38),result)
        assertTrue(a.all { it == bg })
    }

    @Test fun italicStems() {
        val a = IntArray(60*48) { bg }
        for (y in 8 until 38) for (x in 22 until 25) a[60*y+x-y/5] = blue
        val result = ScanPixels.clean(a,60,48,6,5,31,42)
        assertEquals(2,result[1])
        assertTrue(a.all { it == bg })
    }

    @Test fun serifTerminals() {
        val a = IntArray(60*48) { bg }
        for (y in 8 until 38) for (x in 12 until 15) a[60*y+x] = blue
        for (y in 35 until 38) for (x in 9 until 18) a[60*y+x] = blue
        assertEquals(4,ScanPixels.clean(a,60,48,6,5,31,42)[1])
    }

    @Test fun blankAndInvertedBounds() {
        val a = IntArray(300) { bg }
        assertArrayEquals(IntArray(6),ScanPixels.clean(a,30,10,-100,-30,120,80))
        assertArrayEquals(IntArray(6),ScanPixels.clean(a,30,10,17,5,1,2))
        assertTrue(a.all { it==bg })
    }

    @Test fun lightTextOnDarkAndMargins() {
        val a = IntArray(30*30) { blue }
        for (y in 5 until 25) for (x in 10 until 13) a[y*30+x] = bg
        a[0] = bg
        val result = ScanPixels.clean(a,30,30,3,2,28,29)
        assertEquals(bg,result[0])
        assertEquals(bg,a[0])
        assertTrue(a.drop(1).all {it==blue})
    }
}
