// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.scan

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class PaperCropTest {
    private val w = 240
    private val h = 320
    private val paper = intArrayOf(35,42, 204,19, 223,300, 23,275)
    private fun gray(value: Int) = 0xff000000.toInt() or (0x10101 * value)
    private fun scene(quad: IntArray, table: Int = 60, page: Int = 240): IntArray {
        val random = Random(45)
        return IntArray(w*h) { i ->
            val x = i%w
            val y = i/w
            val inside = (0..6 step 2).all { a ->
                val b = (a+2)%8
                (quad[b]-quad[a])*(y-quad[a+1]) >= (quad[b+1]-quad[a+1])*(x-quad[a])
            }
            val value = when {
                !inside -> table
                x in 65..169 && y in 98..145 -> 36 // inset photo
                x in 60..179 && y in 65..260 && y%9 < 2 -> 25 // text
                else -> page
            }
            gray(value+random.nextInt(-6,7))
        }
    }

    private fun checkCorners(quad: IntArray, pixels: IntArray) {
        val result = checkNotNull(paperCorners(pixels,w,h))
        quad.indices.forEach { i ->
            assertEquals("coordinate $i",quad[i].toFloat(),result[i],5f)
            assertTrue(result[i] >= 0f && result[i] <= if (i%2 == 0) w.toFloat() else h.toFloat())
        }
    }

    @Test fun projectsSkewedPageWithoutTrimmingCorners() {
        checkCorners(paper,scene(paper))
        val box = paperCorners(scene(paper),w,h)!!
        assertTrue(box[0]<paper[0] && box[1]<paper[1] && box[4]>paper[4] && box[5]>paper[5])
    }

    @Test fun toleratesLowContrastAndDimLight() {
        checkCorners(paper,scene(paper,196,231))
        checkCorners(paper,scene(paper,40,138))
    }

    @Test fun supportsRotatedPaperAndDistractingObjects() {
        val rotated = intArrayOf(74,17, 226,59, 168,294, 8,250)
        val pixels = scene(rotated)
        for (y in 85..110) for (x in 10..44) pixels[y*w+x] = gray(223)
        checkCorners(rotated,pixels)
    }

    @Test fun landscapeKeepsCornerOrderAcrossPerspectiveAndLightingChanges() {
        val random = Random(244)
        repeat(32) {
            val quad = intArrayOf(
                random.nextInt(12,54), random.nextInt(10,57),
                w-random.nextInt(11,54), random.nextInt(12,54),
                w-random.nextInt(12,54), h-random.nextInt(15,55),
                random.nextInt(11,54), h-random.nextInt(10,54)
            )
            val pixels = scene(quad,random.nextInt(30,120),random.nextInt(168,245))
            val landscape = IntArray(w*h) { pixels[(h-1-it%h)*w + it/h] }
            val corners = checkNotNull(paperCorners(landscape,h,w))
            for (i in 0..6 step 2) {
                val j = (6+i)%8
                assertEquals((h-quad[j+1]).toFloat(),corners[i],5f)
                assertEquals(quad[j].toFloat(),corners[i+1],5f)
            }
        }
    }

    @Test fun whiteFrameKeepsAllInkAndFaintColoredImagesWithMargin() {
        val pixels = IntArray(w*h){ gray(247) }
        for (y in 72..225 step 7) for (x in 58..171) pixels[y*w+x] = gray(60)
        for (y in 234..250) for (x in 165..194) pixels[y*w+x] = 0xffffff66.toInt()
        val result = checkNotNull(paperCorners(pixels,w,h))
        assertArrayEquals(floatArrayOf(43f,57f,210f,57f,210f,266f,43f,266f), result, 0f)
    }

    @Test fun refusesCroppedOffAndExtremePerspectives() {
        assertNull(paperCorners(scene(intArrayOf(-19,32,190,23,222,289,-28,255)),w,h))
        assertNull(paperCorners(scene(intArrayOf(99,55,139,55,218,260,24,260)),w,h))
    }

    @Test fun noCropForLowConfidenceOrBlankFrames() {
        assertNull(paperCorners(IntArray(w*h){gray(252)},w,h))
        assertNull(paperCorners(IntArray(w*h){gray(22)},w,h))
        val random = Random(27)
        assertNull(paperCorners(IntArray(w*h){random.nextInt()},w,h))
        assertNull(paperCorners(IntArray(w*h){gray((it%w)*255/w)},w,h))
        assertNull(paperCorners(IntArray(16),w,h))
    }

    @Test fun neverTrimContentAtBorderOfAWhitePage() {
        val pixels = IntArray(w*h){gray(240)}
        for (y in 0 until h step 10) for (x in 0..154) pixels[y*w+x]=gray(30)
        val result = paperCorners(pixels,w,h)
        if (result != null) assertTrue(result[0]==0f && result[1]==0f && result[4]>=155f && result[5]>=311f)
    }

    @Test fun detectsSmallPaperOnDimDesk() {
        val small = intArrayOf(42,55, 114,59, 118,175, 36,181)
        val pixels = scene(small,85,174)
        // Keep the page border clear on this small-form fixture.
        for (i in pixels.indices) if ((pixels[i] and 255)<43) pixels[i]=gray(174)
        checkCorners(small, pixels)
    }

    @Test fun paleDeskUnderUnevenLighting() {
        val pixels=scene(paper,213,231)
        for (i in pixels.indices) {
            val shade = (i/w)*90/h + (i%w)*42/w
            pixels[i]=gray(((pixels[i] and 255)-shade).coerceAtLeast(0))
        }
        checkCorners(paper,pixels)
    }

    @Test fun shadowCrossesEdgesAndBorderDistractorsDoNotHidePage() {
        val pixels=scene(paper,116,233)
        for (i in pixels.indices) {
            val x=i%w
            val y=i/w
            if ((x+y*2) in 255..450) pixels[i]=gray((pixels[i] and 255)/2)
            if (x in 4..12 && y in 50..214 || y in 3..8 && x in 51..189) pixels[i]=gray(245)
        }
        checkCorners(paper,pixels)
    }

    @Test fun brightColoredDeskDistinguishesPageEvenAtEqualBrightness() {
        val pixels=scene(paper,152,213)
        for (i in pixels.indices) if ((pixels[i] and 255) in 144..160) pixels[i]=0xffffd3af.toInt()
        checkCorners(paper,pixels)
    }

    @Test fun onlyEnlargeWhenNeeded() {
        assertEquals(1.5f, pageScale(500), 0f)
        assertEquals(1600f, pageScale(1200)*1200, .01f)
        assertEquals(1f, pageScale(1950), 0f)
    }
}
