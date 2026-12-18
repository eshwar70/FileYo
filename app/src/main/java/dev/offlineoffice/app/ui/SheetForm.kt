// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun SheetForm(busy:Boolean,notice:String?,close:()->Unit,save:(List<List<String>>)->Unit) {
    var headers by remember { mutableStateOf("Name,Date,Amount,Notes") }
    val labels=remember(headers){headers.split(',').map{it.trim()}}
    val valid=labels.size in 1..32 && labels.all{it.isNotBlank()} && labels.distinct().size==labels.size
    val records=remember { mutableStateListOf<List<String>>() }
    var index by remember { mutableIntStateOf(0) }
    var stage by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    fun back(){ if(!busy){ if(records.isEmpty())close() else discard=true } }
    if(discard) AlertDialog(onDismissRequest={discard=false},title={Text("Discard rows?")},
        confirmButton={TextButton(onClick=close){Text("Discard")}},
        dismissButton={TextButton(onClick={discard=false}){Text("Keep editing")}})
    AlertDialog(onDismissRequest={back()},title={Text("Excel row entry")},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)){
            notice?.let { Text(it) }
            if(!stage) {
                Text("Create a new workbook. Give each column a unique name. The first field is required. Cells preserve text and leading zeros.")
                OutlinedTextField(headers,{headers=it.take(500)},label={Text("Column names, separated by commas")})
                if(!valid)Text("Use 1–32 distinct, nonempty names.")
                Button(enabled=valid,onClick={records.add(List(labels.size){""});stage=true}){Text("Start entering rows")}
            } else {
                Row {
                    TextButton(enabled=index>0 && !busy,onClick={index--}){Text("Previous")}
                    TextButton(enabled=!busy && records[index][0].isNotBlank() && (index<records.lastIndex || records.size<500),onClick={
                        if(index==records.lastIndex)records.add(List(labels.size){""})
                        index++
                    }){Text(if(index<records.lastIndex)"Next" else "Add row")}
                }
                Text("Row ${index+1} of ${records.size}")
                labels.forEachIndexed { i,label->
                    OutlinedTextField(records[index][i],{s->
                        records[index]=records[index].toMutableList().apply { this[i]=s.take(2000) }
                    },enabled=!busy,label={Text(label+if(i==0)" *" else "")},isError=i==0 && records[index][0].isBlank())
                }
                if(index==records.lastIndex && index>0 && records[index].all { it.isBlank() })
                    TextButton(enabled=!busy,onClick={records.removeAt(index);index--}){Text("Remove empty row")}
            }
        }
    },confirmButton={
        if(stage)TextButton(enabled=!busy && records.all{it[0].isNotBlank()},onClick={save(listOf(labels)+records.toList())}){Text("Save Excel")}
    },dismissButton={TextButton(enabled=!busy,onClick={back()}){Text("Close")}})
}
