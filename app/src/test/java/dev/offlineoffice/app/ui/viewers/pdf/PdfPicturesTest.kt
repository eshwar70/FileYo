// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui.viewers.pdf

import dev.offlineoffice.pdf.PageSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfPicturesTest {
    @Test fun oversizedPicturesAreReducedBeforeDecoding() {
        assertEquals(1800 to 1200, PdfLayoutMath.decodeSize(6000, 4000))
        assertEquals(1200 to 1800, PdfLayoutMath.decodeSize(4000, 6000))
        assertEquals(1 to 1800, PdfLayoutMath.decodeSize(1, Int.MAX_VALUE))
    }

    @Test fun iconsAreNotEnlarged() {
        assertEquals(64 to 48, PdfLayoutMath.decodeSize(64, 48))
    }

    @Test(expected = IllegalArgumentException::class)
    fun emptyPictureIsRejected() {
        PdfLayoutMath.decodeSize(0, 80)
    }

    @Test fun placementKeepsOriginalProportionsAtAllPageCorners() {
        val page = PageSize(612f, 792f)
        for (cx in listOf(0f, page.width)) {
            for (cy in listOf(0f, page.height)) {
                for (aspect in listOf(0.1f, 0.5f, 1f, 2f, 10f)) {
                    val box = PdfLayoutMath.pictureBox(page, cx, cy, 800f, 1000f, aspect)
                    assertTrue(box.left >= 0 && box.top >= 0 && box.right <= page.width && box.bottom <= page.height)
                    assertEquals(aspect, box.width / box.height, 0.0001f)
                }
            }
        }
    }

    @Test fun zoomedPlacementFitsInTheVisibleArea() {
        val box = PdfLayoutMath.pictureBox(PageSize(612f, 792f), 225f, 400f, 100f, 50f, 1f)
        assertEquals(27.5f, box.width, 0.0001f)
        assertEquals(27.5f, box.height, 0.0001f)
        assertEquals(225f, (box.left + box.right) / 2, 0.0001f)
        assertEquals(400f, (box.top + box.bottom) / 2, 0.0001f)
    }
}
