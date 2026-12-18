// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import org.junit.Assert.*
import org.junit.Test

class VisualDiffTest {
    @Test fun previewsBoundBothAxes() {
        assertEquals(640 to 1280, previewSize(6400f,12800f,1280))
        assertEquals(1280 to 640, previewSize(8f,4f,1280))
        assertEquals(1 to 1280, previewSize(1f,Float.MAX_VALUE,1280))
    }
    @Test fun rejectMalformedDimensions() {
        for (size in listOf(Float.NaN, Float.POSITIVE_INFINITY, -4f, 0f)) {
            assertThrows(IllegalArgumentException::class.java) { previewSize(size,24f,1280) }
        }
    }
    @Test fun marksAnyRgbChannelOverThresholdAndClearsUnchangedPixels() {
        val row = intArrayOf(0x1c1c1c,0x1d0000,0x1d00,0x1d,0,-1)
        val other = intArrayOf(0,0,0,0,-1,-1)
        val red = 0xb0ff2020.toInt()
        assertEquals(4,markChanges(row,other))
        assertArrayEquals(intArrayOf(0,red,red,red,red,0),row)
        assertArrayEquals(intArrayOf(0,0,0,0,-1,-1),other)
    }
    @Test(expected=IllegalArgumentException::class)
    fun differentRowWidthsRejected() { markChanges(IntArray(1),IntArray(2)) }
}
