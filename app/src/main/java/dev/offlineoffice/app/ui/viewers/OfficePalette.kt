// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui.viewers

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.offlineoffice.office.OfficeAction
import dev.offlineoffice.office.OfficeClient
import kotlinx.coroutines.*

@Composable internal fun OfficePalette(actions:List<OfficeAction>,client:OfficeClient,close:()->Unit){
    var query by remember { mutableStateOf("") }
    val matches=actions.filter{ ("${it.group} ${it.label}").contains(query.trim(),true) }
    AlertDialog(onDismissRequest=close,title={Text("Find a tool")},text={
        Column {
            OutlinedTextField(query,{query=it.take(64)},singleLine=true,placeholder={Text("Search commands")})
            if(matches.isEmpty())Text("No matching commands",Modifier.padding(12.dp))
            key(query){
                LazyColumn(Modifier.heightIn(max=390.dp)){
                    items(matches,key={it.name}){ action->
                        DropdownMenuItem(text={Text(action.label)},trailingIcon={Text(action.group,style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.primary)},
                            onClick={close();client.applyAction(action)})
                    }
                }
            }
        }
    },confirmButton={TextButton(onClick=close){Text("Close")}})
}

@Composable internal fun QuickStats(client:OfficeClient,close:()->Unit){
    val context=LocalContext.current
    var stats by remember {mutableStateOf<SelectionMath?>(null)}
    var loading by remember { mutableStateOf(true) }
    var copied by remember { mutableStateOf("") }
    LaunchedEffect(client){
        try {
            val raw=client.selectedText()
            stats=withContext(Dispatchers.Default){calculateSelection(raw)}
        }catch(e:CancellationException){throw e}catch(_:Exception){}finally{loading=false}
    }
    AlertDialog(onDismissRequest=close,title={Text("Selected cells")},text={
        Column {
            val s=stats
            if(loading)LinearProgressIndicator()
            else if(s==null)Text("Select a smaller range of plain numbers, then try again.")
            else {
                Text("Tap a value to copy it. Uses displayed decimal numbers with a period.")
                for((label,value) in listOf("Sum" to s.sum.toPlainString(),"Average" to s.average.toPlainString(),"Count" to s.count.toString())){
                    TextButton(onClick={
                        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(label,value))
                        copied=label
                    }){Text(label,Modifier.weight(1f));Text(value,Modifier.weight(1.4f))}
                }
                if(s.skipped>0)Text("Skipped ${s.skipped} non-numeric or formatted cells.",color=MaterialTheme.colorScheme.error)
                if(copied.isNotEmpty())Text("$copied copied")
            }
        }
    },confirmButton={TextButton(onClick=close){Text("Close")}})
}

@Composable internal fun NumberCell(client:OfficeClient,close:()->Unit){
    var raw by remember { mutableStateOf("") }
    val valid=Regex("""-?[0-9]{1,15}(?:\.[0-9]{1,14})?""").matches(raw) && raw.count{it.isDigit()}<=15
    AlertDialog(onDismissRequest=close,title={Text("Enter number")},text={
        Column {
            Text("Replaces the active cell. Use up to 15 digits.")
            OutlinedTextField(raw,{input->if(input.length<=17)raw=input.replace(',','.')},
                keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(keyboardType=androidx.compose.ui.text.input.KeyboardType.Decimal),
                singleLine=true,label={Text("Value")})
            TextButton({raw=if(raw.startsWith("-"))raw.drop(1) else "-$raw"}){Text("Change sign")}
        }
    },confirmButton={TextButton({client.enterNumber(raw);close()},enabled=valid){Text("Replace cell")}},
        dismissButton={TextButton(close){Text("Cancel")}})
}

@Composable internal fun WordOutline(session:dev.offlineoffice.app.session.OfficeSession,close:()->Unit){
    var titles by remember { mutableStateOf<List<String>?>(null) }
    LaunchedEffect(session){
        titles=runCatching{session.headings()}.getOrDefault(emptyList())
    }
    AlertDialog(onDismissRequest=close,title={Text("Document outline")},text={
        Column{
            Text("Current document headings. Tap to find heading text in the open document.",style=MaterialTheme.typography.bodySmall)
            if(titles==null)LinearProgressIndicator()
            else if(titles.isNullOrEmpty())Text("No supported headings found.")
            else LazyColumn(Modifier.heightIn(max=360.dp)){
                items(titles.orEmpty()){heading->
                    val title=heading.trimStart('#',' ')
                    TextButton({close();session.document.find(title)},modifier=Modifier.padding(start=(heading.takeWhile{it=='#'}.length*4).dp)){
                        Text(title,Modifier.fillMaxWidth())
                    }
                }
            }
        }
    },confirmButton={TextButton(close){Text("Close")}})
}
