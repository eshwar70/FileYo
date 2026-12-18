package dev.offlineoffice.app.ui
import dev.offlineoffice.app.doc.Conversion
import org.junit.Assert.*
import org.junit.Test
class GroupTest{
    @Test fun outputsPartitionTheEntireMenu(){
        val choices=Destination.entries.flatMap{it.choices}
        assertEquals(19,choices.size)
        assertEquals(Conversion.entries.toSet(),choices.toSet())
        assertEquals(Destination.PDF,Destination.entries.first())
        assertEquals(Destination.EXCEL,Destination.entries[1])
        assertTrue(Conversion.WORD_EXCEL in Destination.EXCEL.choices)
        assertEquals(listOf(4,4,6,2,1,1,1),Destination.entries.map{it.choices.size})
    }
    @Test fun jsonUsesActualSuffix(){
        assertEquals(listOf(Conversion.CSV_JSON),Destination.JSON.choices)
        assertEquals(listOf(Conversion.PDF_CSV),Destination.CSV.choices)
    }
}
