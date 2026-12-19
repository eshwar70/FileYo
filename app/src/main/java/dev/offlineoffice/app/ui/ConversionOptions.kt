// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.offlineoffice.app.OfficeApp
import dev.offlineoffice.app.doc.*
import java.text.DateFormat
import java.util.Date

@Composable internal fun ConversionOptions(close:()->Unit){
    val context=LocalContext.current
    val prefs=context.copyPrefs()
    val privateMode by (context.applicationContext as OfficeApp).settings.privateMode.collectAsState()
    var tracking by remember{mutableStateOf(prefs.getBoolean("rememberConversions",false))}
    var history by remember{mutableStateOf(prefs.getString("conversionLog","").orEmpty())}
    var quality by remember{mutableIntStateOf(context.rasterQuality())}
    fun clear(){
        prefs.edit().remove("conversionLog").apply()
        history=""
    }
    AlertDialog(onDismissRequest=close,title={Text("Conversion options")},text={
        Column(Modifier.verticalScroll(rememberScrollState())){
            Text("Image quality",style=MaterialTheme.typography.titleMedium)
            Text("For image copies, searchable photos, picture slides and page images. Standard photo PDFs have separate controls.",style=MaterialTheme.typography.bodySmall)
            for((value,title) in listOf(72 to "Compact",92 to "Balanced",100 to "High detail")){
                TextButton(onClick={quality=value;prefs.edit().putInt("rasterQuality",value).apply()},modifier=Modifier.fillMaxWidth()){
                    RadioButton(quality==value,null)
                    Text("$title · ${rasterEdge(value)} px max",Modifier.weight(1f).padding(start=10.dp))
                }
            }
            HorizontalDivider()
            for((key,title,detail) in listOf(
                Triple("printCopies","Keep printed appearance","Word to slides and slides to Word use pictures instead of editable text."),
                Triple("ocrSlides","Editable photo slides","Replace photo slides with an editable outline of recognized Latin text. Original pictures are omitted."),
                Triple("illustratedBook","Illustrated EPUB","Keep chapter headings and local photos in simple XHTML. External images and custom CSS are excluded."),
            )){
                var active by remember(key){mutableStateOf(prefs.getBoolean(key,false))}
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    Text(title,Modifier.weight(1f))
                    Switch(active,{active=it;prefs.edit().putBoolean(key,it).apply()})
                }
                Text(detail,style=MaterialTheme.typography.bodySmall)
            }
            HorizontalDivider()
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                Text("Conversion history",Modifier.weight(1f))
                Switch(tracking && !privateMode,{enabled->
                    tracking=enabled
                    prefs.edit().putBoolean("rememberConversions",enabled).apply()
                    if(!enabled)clear()
                },enabled=!privateMode)
            }
            if(privateMode)Text("History is paused and hidden in private sessions.")
            else {
                Text("Remember the last 20 verified conversion types and times on this device. No file names or contents. Turning this off clears history.",style=MaterialTheme.typography.bodySmall)
                if(tracking && history.isNotBlank()){
                    TextButton(onClick={clear()}){Text("Clear history")}
                    val format=DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT)
                    for(line in history.lines()){
                        val stamp=line.substringBefore(' ').toLongOrNull()?:continue
                        val kind=Conversion.entries.firstOrNull{it.name==line.substringAfter(' ')}?:continue
                        Text(kind.label,style=MaterialTheme.typography.titleSmall)
                        Text(format.format(Date(stamp)),style=MaterialTheme.typography.bodySmall,modifier=Modifier.padding(bottom=8.dp))
                    }
                }
            }
        }
    },confirmButton={TextButton(onClick=close){Text("Done")}})
}
