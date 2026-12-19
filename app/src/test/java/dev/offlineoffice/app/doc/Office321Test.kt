// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc
import org.junit.Assert.*
import org.junit.Test
class Office321Test {
    @Test fun loops(){
        val graph=mapOf("B1" to listOf("C1"),"C1" to listOf("A1"),"A1" to listOf("B1"))
        assertEquals(listOf("B1 → C1 → A1 → B1"),dependencyLoops(graph))
        assertTrue(dependencyLoops(graph-"B1").isEmpty())
        assertTrue(dependencyLoops(mapOf("A1" to listOf("A1"))).isEmpty())
    }
    @Test fun errors(){
        assertNull(savedErrorHint("unknown"))
        assertTrue(savedErrorHint("#REF!")!!.contains("deleted"))
        assertTrue(savedErrorHint("#div/0!")!!.contains("zero"))
    }
}
