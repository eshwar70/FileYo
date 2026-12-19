package dev.offlineoffice.app.ui.viewers
import org.junit.Assert.*
import org.junit.Test

class ChartTest {
    @Test fun signedRows(){
        assertEquals(listOf("May" to -3.0,"June" to 2.25),chartValues("Month\tTotal\r\nMay\t-3\r\nJune\t2.25\r\n"))
        assertEquals(listOf("1" to 0.0,"2" to 8.0),chartValues("0\n8"))
    }
    @Test fun invalidSelection(){
        for(text in listOf("0","8\nNaN","a\tb\tc\n1\t2\t3","1\nInfinity","7\n".repeat(25))){
            assertThrows(IllegalArgumentException::class.java){chartValues(text)}
        }
    }
}
