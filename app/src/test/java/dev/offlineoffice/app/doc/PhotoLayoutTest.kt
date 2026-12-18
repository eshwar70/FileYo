package dev.offlineoffice.app.doc

import org.junit.Assert.*
import org.junit.Test

class PhotoLayoutTest {
    @Test fun marginAndRatio() {
        for (paper in PhotoPaper.entries) for (margin in listOf(0,18,36)) {
            for ((w,h) in listOf(400 to 800, 800 to 400, 500 to 500)) {
                val layout = paper.layout(w,h,margin)
                assertEquals(1800,maxOf(layout.width,layout.height))
                val scale = 1800f/maxOf(layout.widthPt,layout.heightPt)
                assertTrue(layout.offsetX >= margin*scale-.01f)
                assertTrue(layout.offsetY >= margin*scale-.01f)
                val ratio = (layout.width-2*layout.offsetX)/(layout.height-2*layout.offsetY)
                assertEquals(w.toFloat()/h,ratio,.0001f)
            }
        }
    }

    @Test fun paper() {
        assertEquals(595f,PhotoPaper.A4.layout(200,400,18).widthPt,.01f)
        assertEquals(792f,PhotoPaper.LETTER.layout(400,200,18).widthPt,.01f)
        assertEquals(421f,PhotoPaper.FIT.layout(200,400,0).widthPt,.01f)
    }
}
