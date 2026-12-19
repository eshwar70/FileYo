// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import java.io.StringReader
import javax.xml.parsers.SAXParserFactory
import org.junit.Assert.*
import org.junit.Test
import org.xml.sax.InputSource

class Conversion321Test {
    @Test fun sizesAreBounded(){
        assertNull(planningSize(-1,"html"))
        assertNull(planningSize(Long.MAX_VALUE,"zip"))
        assertTrue(1024L in planningSize(1024,"txt")!!)
    }
    @Test fun numericDisplay(){
        assertEquals("12.50%",formattedCell("0.125",10))
        assertEquals("2,345.02",formattedCell("2345.015",4))
        assertEquals("00077",formattedCell("00077",null))
    }
    @Test fun slideFormatting(){
        val value=slideRuns("A **bold** _italic_ `<tag>`",false)
        assertTrue(value.contains("b=\"1\""))
        assertTrue(value.contains("i=\"1\""))
        assertTrue(value.contains("Courier New"))
        assertTrue(value.contains("&lt;tag&gt;"))
    }
}
