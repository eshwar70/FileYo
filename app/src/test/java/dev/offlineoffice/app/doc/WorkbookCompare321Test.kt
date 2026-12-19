// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Test

class WorkbookCompare321Test {
    private fun book(changed:Boolean,showHidden:Boolean):RowBook {
        val output=ByteArrayOutputStream()
        val ns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
        ZipOutputStream(output).use{z->
            fun put(name:String,xml:String){
                z.putNextEntry(ZipEntry(name))
                z.write(xml.toByteArray())
                z.closeEntry()
            }
            put("xl/workbook.xml","""<workbook xmlns="$ns" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="Budget" r:id="sheet"/></sheets></workbook>""")
            put("xl/_rels/workbook.xml.rels","""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="sheet" Target="worksheets/sheet1.xml"/></Relationships>""")
            put("xl/styles.xml","""<styleSheet xmlns="$ns"><fonts><font><name val="${if(changed)"Arial" else "Calibri"}"/></font></fonts><cellXfs><xf fontId="0"/></cellXfs></styleSheet>""")
            put("xl/worksheets/sheet1.xml","""<worksheet xmlns="$ns"><sheetData><row r="1"><c r="A1"><f>2+2</f><v>${if(changed)4 else 3}</v></c></row><row r="2" hidden="1"><c r="A2"><v>${if(changed)17 else 12}</v></c></row></sheetData><mergeCells><mergeCell ref="A1:${if(changed)"C1" else "B1"}"/></mergeCells></worksheet>""")
        }
        return RowBook(output.toByteArray().inputStream(),compareOnly=true,includeHidden=showHidden)
    }
    @Test fun stylesResultsAndMerges(){
        val report=compareCells(book(false,false).sheets,book(true,false).sheets)
        assertTrue(report.contains("changed font"))
        assertTrue(report.contains("saved result 3 → 4"))
        assertTrue(report.contains("added merge A1:C1"))
        assertFalse(report.contains("Budget!A2"))
    }
    @Test fun hiddenIsExplicit(){
        val report=compareCells(book(false,true).sheets,book(true,true).sheets)
        assertTrue(report.contains("Budget!A2"))
        assertTrue(report.contains("hidden in both"))
    }
}
