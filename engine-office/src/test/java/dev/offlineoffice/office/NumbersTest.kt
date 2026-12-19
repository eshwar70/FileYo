package dev.offlineoffice.office
import org.junit.Assert.*
import org.junit.Test
class NumbersTest {
    @Test fun numericCellOnly() {
        for (x in listOf("-125.75","0","1000")) assertTrue(numberScript(x)!!.contains("EnterString"))
        for (x in listOf("=2+3","12;3","1,000","1234567890123456","2e4","-","")) assertNull(numberScript(x))
    }
}
