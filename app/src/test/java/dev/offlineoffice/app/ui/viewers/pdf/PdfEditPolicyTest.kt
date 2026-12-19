// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui.viewers.pdf
import org.junit.Assert.*
import org.junit.Test

class PdfEditPolicyTest {
    @Test fun autoPreviewLimits() {
        assertTrue(autoPreviewAllowed(6291456,false,60))
        assertFalse(autoPreviewAllowed(6291457,false,60))
        assertFalse(autoPreviewAllowed(1,true,1))
        assertFalse(autoPreviewAllowed(1,false,61))
        assertFalse(autoPreviewAllowed(0,false,1))
    }
    @Test fun pressureAndFallback() {
        assertEquals(1f,pressureBand(Float.NaN),0f)
        assertEquals(1f,pressureBand(0f),0f)
        assertEquals(.65f,pressureBand(.2f),0f)
        assertEquals(1.35f,pressureBand(.85f),0f)
        val p=StrokePoints()
        p.add(1f,1f,.2f)
        p.add(2f,2f,.8f)
        assertEquals(1f,p.width,0f)
    }
    @Test fun longStrokePreservesAllPoints() {
        val p=StrokePoints()
        p.add(Float.NaN,3f)
        repeat(12000){p.add(it.toFloat(),-it.toFloat())}
        assertEquals(24000,p.size)
        repeat(12000){assertEquals(it.toFloat(),p.data[2*it],0f)}
        assertEquals(1f,p.width,0f)
    }
}
