package dev.offlineoffice.app
import dev.offlineoffice.app.ui.viewers.calculateSelection
import org.junit.Assert.*
import org.junit.Test
class StatsTest{
 @Test fun decimals(){
    val s=checkNotNull(calculateSelection("Price\t0.1\r\n0.2\t-.06\n1,200"))
    assertEquals(3,s.count)
    assertEquals(2,s.skipped)
    assertEquals("0.24",s.sum.toPlainString())
    assertEquals("0.08",s.average.toPlainString())
 }
 @Test fun rejectsUnclear(){
    assertNull(calculateSelection("\t\n"))
    assertNull(calculateSelection("2e90\t-\t12/31/2022"))
    assertNull(calculateSelection("9".repeat(250001)))
 }
}
