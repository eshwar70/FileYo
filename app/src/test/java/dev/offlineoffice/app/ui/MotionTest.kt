package dev.offlineoffice.app.ui
import org.junit.Test
import org.junit.Assert.*
class MotionTest {
    @Test fun copiesKeepSuffixAndDifferentNames(){
        assertEquals("bill (copy 0123456789ab).pdf",conflictName("bill.pdf","0123456789abcdef"))
        assertNotEquals(conflictName("bill.pdf","abc"),conflictName("bill.pdf","def"))
    }
    @Test fun swipeNeedsIntentionalDistance(){
        for(d in -27..27)assertEquals(0,swipeAction(d.toFloat(),100))
        assertEquals(1,swipeAction(28f,100))
        assertEquals(-1,swipeAction(-28f,100))
        assertEquals(0,swipeAction(32f,0))
    }
    @Test fun gapTracksOnlyCrossedRowsAndClearsOnCancel(){
        val drag=RecentDrag().apply{stride=86;source=2;destination=4}
        fun offsets()=(0..5).map(drag::offset)
        assertEquals(listOf(0f,0f,0f,-86f,-86f,0f),offsets())
        drag.destination=0
        assertEquals(listOf(86f,86f,0f,0f,0f,0f),offsets())
        drag.source=-1
        assertEquals(List(6){0f},offsets())
    }
    @Test fun literalHighlightsPreserveTheOriginalName(){
        val value="Report.2025 · Report.pdf"
        val mark=androidx.compose.ui.text.SpanStyle()
        val result=highlightTerms(value,listOf("report.", "PDF", ""),mark)
        assertEquals(value,result.text)
        assertEquals(listOf("Report.","Report.","pdf"),result.spanStyles.map{value.substring(it.start,it.end)})
        assertTrue(highlightTerms(value,listOf("R.*"),mark).spanStyles.isEmpty())
    }
    @Test fun dragBounds(){
        assertEquals(2,movedIndex(2,35f,80,5))
        assertEquals(1,movedIndex(2,-42f,80,5))
        assertEquals(4,movedIndex(2,1200f,80,5))
        assertEquals(0,movedIndex(1,-950f,80,5))
        assertEquals(0,movedIndex(0,70f,0,0))
    }
}
