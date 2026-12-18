// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui.viewers.pdf

import dev.offlineoffice.pdf.*
import org.junit.Assert.*
import org.junit.Test

class FormReviewTest {
    private val field = FormField(0,0,FormField.Type.TEXT,0,"name","",false,PageRect(0f,1f,10f,20f),emptyList())
    @Test fun filtersReadOnlyAndAnsweredInputs() {
        val choice = field.copy(type=FormField.Type.LIST_BOX, options=listOf(FieldOption("value",true)))
        val required=field.copy(flags=2, name="amount")
        assertEquals(listOf(required,field),missingFields(listOf(field,field.copy(value="A"),
            field.copy(flags=1),field.copy(type=FormField.Type.SIGNATURE),choice,required)))
    }
    @Test fun radioGroupsCountOnce() {
        val radio=field.copy(type=FormField.Type.RADIO)
        assertEquals(listOf(radio),missingFields(listOf(radio,radio.copy(annotIndex=2))))
        assertTrue(missingFields(listOf(radio,radio.copy(annotIndex=2,checked=true))).isEmpty())
    }
}
