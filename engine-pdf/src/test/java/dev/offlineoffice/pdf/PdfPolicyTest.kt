// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfPolicyTest {

    @Test
    fun pdfOpenException_needsPassword_onlyForPasswordError() {
        assertTrue(PdfOpenException(PdfOpenException.ERR_PASSWORD).needsPassword)
        assertFalse(PdfOpenException(PdfOpenException.ERR_UNKNOWN).needsPassword)
        assertFalse(PdfOpenException(PdfOpenException.ERR_FILE).needsPassword)
        assertFalse(PdfOpenException(PdfOpenException.ERR_FORMAT).needsPassword)
        assertFalse(PdfOpenException(PdfOpenException.ERR_SECURITY).needsPassword)
        assertFalse(PdfOpenException(99).needsPassword)
    }

    @Test
    fun pdfOpenException_preservesErrorCodeAndMessage() {
        val codes = listOf(
            PdfOpenException.ERR_UNKNOWN,
            PdfOpenException.ERR_FILE,
            PdfOpenException.ERR_FORMAT,
            PdfOpenException.ERR_PASSWORD,
            PdfOpenException.ERR_SECURITY,
        )
        for (code in codes) {
            val ex = PdfOpenException(code)
            assertEquals(code, ex.errorCode)
            assertEquals("PDFium error $code", ex.message)
        }
    }

    @Test
    fun pageSize_geometryAndDataClassBehavior() {
        val a4 = PageSize(595.28f, 841.89f)
        assertEquals(595.28f, a4.width, 0.001f)
        assertEquals(841.89f, a4.height, 0.001f)

        val landscape = a4.copy(width = a4.height, height = a4.width)
        assertEquals(841.89f, landscape.width, 0.001f)
        assertEquals(595.28f, landscape.height, 0.001f)
        assertEquals(a4, PageSize(595.28f, 841.89f))
    }

    @Test
    fun pageRect_dimensionsAndContains() {
        val rect = PageRect(left = 10f, top = 20f, right = 110f, bottom = 70f)
        assertEquals(100f, rect.width, 0.001f)
        assertEquals(50f, rect.height, 0.001f)

        assertTrue(rect.contains(50f, 45f))
        assertTrue(rect.contains(10f, 20f))
        assertTrue(rect.contains(110f, 70f))
        assertFalse(rect.contains(9.9f, 45f))
        assertFalse(rect.contains(110.1f, 45f))
        assertFalse(rect.contains(50f, 19.9f))
        assertFalse(rect.contains(50f, 70.1f))
    }

    @Test
    fun annotType_of_mapsKnownCodesAndRejectsUnknown() {
        for (type in AnnotType.entries) {
            assertEquals(type, AnnotType.of(type.code))
        }
        assertNull(AnnotType.of(-1))
        assertNull(AnnotType.of(999))
    }

    @Test
    fun formField_flagsDecodeCorrectly() {
        val base = FormField(
            page = 0,
            annotIndex = 0,
            type = FormField.Type.TEXT,
            flags = 0,
            name = "field",
            value = "",
            checked = false,
            rect = PageRect(0f, 0f, 100f, 20f),
            options = emptyList(),
        )
        assertFalse(base.readOnly)
        assertFalse(base.multiline)
        assertFalse(base.password)
        assertFalse(base.editableChoice)
        assertFalse(base.multiSelect)

        val flagged = base.copy(
            flags = FormField.FLAG_READONLY or
                FormField.FLAG_TEXT_MULTILINE or
                FormField.FLAG_TEXT_PASSWORD or
                FormField.FLAG_CHOICE_EDIT or
                FormField.FLAG_CHOICE_MULTI_SELECT,
        )
        assertTrue(flagged.readOnly)
        assertTrue(flagged.multiline)
        assertTrue(flagged.password)
        assertTrue(flagged.editableChoice)
        assertTrue(flagged.multiSelect)
    }
}
