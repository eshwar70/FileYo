// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp

internal val homeActions=listOf("Open file","Convert","Tools","Search","Starred","Closed","Open tabs","Word","Excel","Slides","PDF")

internal fun shortcuts(raw:String):List<Int>{
    val ids=raw.split(",").mapNotNull{it.toIntOrNull()}.distinct()
    return if(ids.size==3 && ids.all{it in homeActions.indices})ids else listOf(0,1,2)
}

@Composable
internal fun HomeOptions(current:List<Int>,close:()->Unit,save:(List<Int>)->Unit){
    var draft by remember{mutableStateOf(current)}
    AlertDialog(onDismissRequest=close,title={Text("Home shortcuts")},text={
        Column(Modifier.verticalScroll(rememberScrollState())){
            Text("Choose three in the order you want. Other actions stay in the file list menu.")
            homeActions.forEachIndexed{i,label->
                val index=draft.indexOf(i)
                val allowed=index>=0 || draft.size<3
                Row(Modifier.fillMaxWidth().heightIn(min=48.dp).clickable(enabled=allowed){
                    draft=if(index>=0) draft-i else draft+i
                },verticalAlignment=Alignment.CenterVertically){
                    Checkbox(index>=0,null,enabled=allowed)
                    Text(label,Modifier.weight(1f).padding(horizontal=12.dp))
                    if(index>=0)Text((index+1).toString(),color=MaterialTheme.colorScheme.primary)
                }
            }
            TextButton({draft=listOf(0,1,2)}){Text("Reset shortcuts")}
        }
    },confirmButton={TextButton({save(draft)},enabled=draft.size==3){Text("Apply")}},
        dismissButton={TextButton(close){Text("Cancel")}})
}

@Composable internal fun EmptyShelf(){
    val colors=MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth().padding(top=34.dp),contentAlignment=Alignment.Center){
        Canvas(Modifier.size(100.dp,93.dp)){
            val u=size.width/100f
            val corner=CornerRadius(u*8)
            rotate(-13f){drawRoundRect(colors.primaryContainer,Offset(16*u,13*u),Size(56*u,70*u),corner)}
            rotate(9f){
                drawRoundRect(colors.secondaryContainer,Offset(32*u,9*u),Size(56*u,70*u),corner)
                for(index in 0..3)drawRoundRect(colors.onSecondaryContainer.copy(.50f),Offset(43*u,(23+index*11)*u),
                    Size(if(index%3==0)21*u else 34*u,3*u),CornerRadius(2*u))
            }
        }
    }
}
