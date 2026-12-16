// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.office

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfficeActionTest {
    @Test fun formulaPreservesAnchorsAndNormalizesCase() {
        assertEquals("=SUM(A2:B16)", SheetFunction.SUM.formula(" a2 : b16 "))
        assertEquals("=COUNTA(\$XFD\$1048576)", SheetFunction.COUNTA.formula("\$xfd\$1048576"))
        assertEquals("=MAX(AA1:AA20)", SheetFunction.MAX.formula("aa1:aa20"))
    }

    @Test fun rejectsInvalidReferencesAndExpressions() {
        for (range in listOf("", "A", "AZ:", "A0", "0001", "XFE1", "B1048577", "A1:B1:C1", "A1) + SUM(B1", "A\n2", "A1'")) {
            assertNull(range, SheetFunction.SUM.formula(range))
        }
    }

    @Test fun allFunctionsEnterTheValidatedFormulaInCalcOnly() {
        for (fn in SheetFunction.entries) {
            val script = fn.script("a1:b4")
            assertTrue("map.getDocType() !== 'spreadsheet'" in script)
            assertTrue(".uno:EnterString" in script)
            assertTrue("=${fn.name}(A1:B4)" in script)
        }
    }

    @Test fun actionsCheckEditModeAndDocumentType() {
        for (action in OfficeAction.entries) {
            val script = action.script()
            assertTrue("map.isEditMode()" in script)
            assertTrue("map.getDocType() !== '${action.type}'" in script)
        }
        assertTrue("map.applyLayout('0')" in OfficeAction.TITLE_SLIDE.script())
        assertTrue("map.duplicatePage()" in OfficeAction.DUPLICATE.script())
        assertTrue("map.applyStyle('Heading 2', 'ParagraphStyles')" in OfficeAction.HEADING2.script())
    }

    @Test fun replaceQuotesUserInputAndAllowsRemoval() {
        val script = replaceAllScript("x\";go()\n", "")
        assertTrue("map.getDocType() !== 'text'" in script)
        assertTrue("""app.searchService.search("x\";go()\n", false, "", 3)""" in script)
    }
}
