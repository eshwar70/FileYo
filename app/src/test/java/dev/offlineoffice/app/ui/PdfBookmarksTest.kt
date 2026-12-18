package dev.offlineoffice.app.ui

import org.junit.Assert.*
import org.junit.Test
import dev.offlineoffice.app.session.ScanFit
import dev.offlineoffice.app.session.preserveRules

class PdfBookmarksTest {
    private val doc="""
1 0 obj <</Type/Catalog/Pages 2 0 R/Outlines 6 0 R>> endobj
2 0 obj <</Type/Pages/Kids [4 0 R 3 0 R 5 0 R]>> endobj
3 0 obj <</Type/Page>> endobj
4 0 obj <</Type/Page>> endobj
5 0 obj <</Type/Page>> endobj
6 0 obj <</First 7 0 R>> endobj
7 0 obj <</Dest [4 0 R /XYZ] /Next 8 0 R>> endobj
8 0 obj <</A <</D [5 0 R /XYZ]>>>> endobj
"""
    @Test fun splitsAndRejectsCycles() {
        assertEquals(listOf(listOf(0,1),listOf(2)), outlineGroups(doc,3))
        assertThrows(IllegalArgumentException::class.java) { outlineGroups(doc.replace("/Next 8","/Next 7"),3) }
        assertThrows(IllegalArgumentException::class.java) { outlineGroups(doc.replace("4 0 R 3","2 0 R 3"),3) }
    }
    @Test fun scanFitStaysInsideInk() {
        val box=floatArrayOf(0f,0f,100f,200f,0f)
        ScanFit(3,80,90).fit(box)
        assertArrayEquals(floatArrayOf(5f,20f,95f,180f,3f),box,0.01f)
    }
    @Test fun keepsGridLines() {
        val src=IntArray(300){0xffffff}
        for (i in 0 until 20) src[40+i]=0
        for (i in 0 until 15) src[20*i+7]=0
        val copy=IntArray(300){0xffffff}
        preserveRules(src,copy,20,15)
        assertArrayEquals(src,copy)
    }
}
