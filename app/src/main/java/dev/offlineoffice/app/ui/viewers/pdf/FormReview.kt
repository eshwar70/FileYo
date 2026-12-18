// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui.viewers.pdf

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.offlineoffice.pdf.FormField
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive

internal fun FormField.blankInput() = !readOnly && when(type) {
    FormField.Type.CHECKBOX,FormField.Type.RADIO -> !checked
    FormField.Type.TEXT -> value.isBlank()
    FormField.Type.COMBO_BOX,FormField.Type.LIST_BOX -> value.isBlank() && options.none { it.selected }
    else -> false
}

internal fun missingFields(fields: List<FormField>): List<FormField> {
    val selected = fields.filter { it.type==FormField.Type.RADIO && it.checked && it.name.isNotEmpty() }.map { it.name }.toSet()
    val groups = mutableSetOf<String>()
    return fields.filter {
        it.blankInput() && (it.type!=FormField.Type.RADIO || it.name.isEmpty() ||
                (it.name !in selected && groups.add(it.name)))
    }.sortedByDescending { it.flags and 2 != 0 }
}

@Composable
internal fun FormReview(state:PdfViewerState, dismiss:()->Unit, flatten:()->Unit) {
    val session=state.session
    val revision by session.revision.collectAsState()
    var missing by remember { mutableStateOf<List<FormField>?>(null) }
    var message by remember { mutableStateOf("") }
    LaunchedEffect(revision) {
        missing=null
        val fields=mutableListOf<FormField>()
        try {
            for (page in session.pageSizes.indices) {
                ensureActive()
                message="Checking page ${page+1} of ${session.pageSizes.size}…"
                fields.addAll(session.fields(page))
                check(fields.size<=20000) { "Too many fields to review." }
            }
            missing=missingFields(fields)
            message=if (fields.isEmpty()) "No interactive inputs found." else "Review empty fields. Unchecked options may be intentional."
        } catch(e:CancellationException) { throw e }
        catch(e:Exception) { message=e.message ?: "Unable to review fields." }
    }
    fun visit(field: FormField) {
        dismiss()
        if(!state.editTextMode) state.toggleTextMode()
        state.jumpTo(field.page,field.rect.top,field.rect.left)
        when(field.type) {
            FormField.Type.TEXT -> state.editing=FieldEdit(field)
            FormField.Type.COMBO_BOX,FormField.Type.LIST_BOX -> state.choosing=field
            else -> state.showMessage("Tap the option on page ${field.page+1} to select it.")
        }
    }
    AlertDialog(
        onDismissRequest=dismiss,title={Text("Check form")},
        text={ Column {
            Text(message)
            missing?.let { list ->
                Text("${list.size} empty · ${list.count{it.flags and 2 != 0}} required",style=MaterialTheme.typography.labelLarge)
                LazyColumn(Modifier.heightIn(max=280.dp)) {
                    items(list) { field ->
                        TextButton(onClick={visit(field)},modifier=Modifier.fillMaxWidth()) {
                            val required=field.flags and 2 != 0
                            Text("Page ${field.page+1} · ${field.name.ifBlank { "Field ${field.annotIndex+1}" }}${if(required) " · Required" else ""}",
                                color=if(required) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                TextButton(onClick=flatten) { Text("Flatten a copy") }
            }
        }},
        confirmButton={ missing?.firstOrNull()?.let { first ->
            TextButton(onClick={visit(first)}) { Text(if(first.flags and 2 != 0) "Next required" else "Next empty") }
        } },
        dismissButton={TextButton(onClick=dismiss) { Text("Close") }}
    )
}
