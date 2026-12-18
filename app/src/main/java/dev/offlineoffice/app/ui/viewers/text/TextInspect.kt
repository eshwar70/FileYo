// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui.viewers.text

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

private data class Branch(val label:String,val data:Any?)
private fun branches(data:Any?):List<Branch> = when(data) {
    is JSONObject->data.keys().asSequence().map{Branch(it,data.opt(it))}.toList()
    is JSONArray->List(data.length()){Branch("[$it]",data.opt(it))}
    else->listOf(Branch("Value",data))
}

@Composable
internal fun TextInspect(source:String,json:Boolean,close:()->Unit){
    val stack=remember{mutableStateListOf<Branch>()}
    var status by remember { mutableStateOf("Reading…") }
    var lines by remember { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(source){
        if(json){
            val parsed=withContext(Dispatchers.Default){
                runCatching {
                    require(source.length<=512000){"JSON tree supports up to 512,000 characters."}
                    var level=0
                    var quoted=false
                    var escape=false
                    for(ch in source) when{
                        escape->escape=false
                        quoted && ch=='\\'->escape=true
                        ch=='"'->quoted=!quoted
                        !quoted && (ch=='{' || ch=='[')->require(++level<=60){"JSON exceeds 60 levels."}
                        !quoted && (ch=='}' || ch==']')->level--
                    }
                    val reader=JSONTokener(source)
                    val root=reader.nextValue()
                    require(reader.nextClean()=='\u0000')
                    root
                }
            }
            parsed.onSuccess{stack.add(Branch("Root",it))}.onFailure{status=it.message?.take(150)?:"Invalid JSON"}
        } else {
            lines=withContext(Dispatchers.Default){source.lineSequence().take(5000).map {it.take(2000).replace(" ","·").replace("\t","→") + if(it.length>2000)"…" else "↵"}.toList()}
        }
    }
    val current=stack.lastOrNull()
    val rows=remember(current){ if(current==null)emptyList() else branches(current.data) }
    AlertDialog(onDismissRequest=close,title={Text(if(json)"JSON tree" else "Whitespace")},text={
        Column{
            if(json){
                if(current==null) Text(status)
                else {
                    Text(current.label.take(100)+" · ${rows.size} entries")
                    if(stack.size>1)TextButton(onClick={stack.removeAt(stack.lastIndex)}){Text("Up one level")}
                }
            } else Text("· space    → tab    ↵ line end\nUp to 5,000 lines and 2,000 characters per line.")
            key(current){
                LazyColumn(Modifier.heightIn(max=410.dp)){
                    if(json)itemsIndexed(rows){_,item->
                        val node=item.data is JSONObject || item.data is JSONArray
                        Text(item.label.take(200)+(if(node)"  ›" else "  ·  "+item.data.toString().take(2000)),
                            Modifier.fillMaxWidth().clickable(enabled=node){stack.add(item)}.padding(vertical=12.dp))
                    } else itemsIndexed(lines){i,s->Text("${i+1}  $s",fontFamily=FontFamily.Monospace)}
                }
            }
        }
    },confirmButton={TextButton(onClick=close){Text("Close")}})
}
