// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.offlineoffice.app.doc.RowBook

@Composable internal fun ExistingRows(book:RowBook,busy:Boolean,note:String?,exit:()->Unit,save:(Map<String,String>)->Unit){
    var sheet by remember { mutableIntStateOf(0) }
    val edits=remember { mutableStateMapOf<String,String>() }
    val page=book.sheets[sheet]
    val rows=remember(page){page.rows.keys.toList()}
    var row by remember(page){mutableIntStateOf(0)}
    var number by remember(page,row){mutableStateOf(rows[row].toString())}
    var confirm by remember{ mutableStateOf(false) }
    val fields=page.rows.getValue(rows[row])
    val valid=fields.all{edits[it.key]?.let{v->RowBook.valid(it,v)}?:true}
    fun back(){if(!busy){if(edits.isEmpty())exit() else confirm=true}}
    ToolWindow("Edit Excel rows",::back){
        Text("Edits go to a new copy. Formulas are read-only. Dates may use serial numbers. Recalculate in Excel before using totals.",style=MaterialTheme.typography.bodySmall)
        LazyRow {itemsIndexed(book.sheets){i,item->
            FilterChip(selected=i==sheet,onClick={sheet=i},enabled=valid && !busy,label={Text(item.title)})
        }}
        Row {
            OutlinedTextField(number,{number=it.filter(Char::isDigit).take(7)},singleLine=true,label={Text("Row number")},modifier=Modifier.weight(1f))
            TextButton({row=rows.indexOf(number.toIntOrNull()?:0)},enabled=valid && !busy && number.toIntOrNull() in rows){Text("Go")}
        }
        key(sheet,row){
            LazyColumn(Modifier.weight(1f)){
                items(fields,key={it.key}){field->
                    val key=field.key
                    val value=edits[key]?:field.value
                    val address=key.substringAfter('#')
                    val title=if(row==0)"" else page.rows.getValue(rows.first()).firstOrNull{it.key.substringAfter('#').takeWhile(Char::isLetter)==address.takeWhile(Char::isLetter)}?.value?.take(48).orEmpty()
                    OutlinedTextField(value,{if(it==field.value)edits.remove(key) else edits[key]=it.take(4096)},modifier=Modifier.fillMaxWidth().padding(vertical=4.dp),
                        label={Text("$address $title")},readOnly=!field.editable || busy,maxLines=3,
                        isError=field.editable && !RowBook.valid(field,value),
                        supportingText={Text(if(!field.editable)"Read only" else if(field.numeric)"Number required" else "Text")})
                }
            }
        }
        note?.let{Text(it,maxLines=3)}
        Row{
            TextButton({row--},enabled=row>0 && valid && !busy){Text("Previous")}
            TextButton({row++},enabled=row<rows.lastIndex && valid && !busy){Text("Next")}
            Button({save(edits.toMap())},enabled=edits.isNotEmpty() && valid && !busy){Text("Save copy")}
        }
    }
    if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text("Discard row edits?")},confirmButton={TextButton(exit){Text("Discard")}},dismissButton={TextButton({confirm=false}){Text("Keep editing")}})
}
