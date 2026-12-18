// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import android.graphics.ImageDecoder
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.offlineoffice.app.doc.*
import kotlinx.coroutines.*

private val thumbs = Dispatchers.IO.limitedParallelism(2)

@Composable
private fun PhotoItem(uri: Uri, index: Int, size:Int, change:(Int)->Unit) {
    val context = LocalContext.current
    var label by remember(uri) { mutableStateOf(uri.lastPathSegment.orEmpty()) }
    var image by remember(uri) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(uri) {
        runCatching {
            label = FileAccess(context).meta(uri).displayName
            image = withContext(thumbs) {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver,uri)) { decoder,info,_ ->
                    val scale = minOf(1f,144f/maxOf(info.size.width,info.size.height))
                    decoder.setTargetSize((scale*info.size.width).toInt().coerceAtLeast(1),(scale*info.size.height).toInt().coerceAtLeast(1))
                }
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(vertical=5.dp), verticalAlignment=Alignment.CenterVertically) {
        Box(Modifier.size(52.dp)) { image?.let { Image(it.asImageBitmap(),null,Modifier.fillMaxSize()) } }
        Text("${index+1} · $label",Modifier.weight(1f).padding(horizontal=6.dp),maxLines=2,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodySmall)
        if (size>1) {
            IconButton(enabled=index>0,onClick={change(index-1)},modifier=Modifier.semantics { contentDescription="Move up" }) { Text("↑") }
            IconButton(enabled=index<size-1,onClick={change(index+1)},modifier=Modifier.semantics { contentDescription="Move down" }) { Text("↓") }
            IconButton(onClick={change(-1)},modifier=Modifier.semantics { contentDescription="Remove from queue" }) { Text("×") }
        }
    }
}

@Composable
internal fun PhotoOrder(
    input: List<String>, pdf: Boolean, initialSeparate: Boolean, initial:PhotoOptions,
    dismiss: ()->Unit, confirm:(List<Uri>, Boolean, PhotoOptions)->Unit
) {
    val order = remember(input) { input.toMutableStateList() }
    var paper by remember { mutableStateOf(initial.paper) }
    var margin by remember { mutableIntStateOf(initial.margin) }
    var quality by remember { mutableIntStateOf(initial.quality) }
    var separate by remember { mutableStateOf(initialSeparate) }
    Dialog(dismiss,properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().padding(16.dp)) {
                Text("Review photos · ${order.size}",style=MaterialTheme.typography.titleLarge)
                LazyColumn(Modifier.weight(1f)) {
                    if (pdf) item {
                        Text("Page size",style=MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                            PhotoPaper.entries.forEach { option ->
                                FilterChip(paper==option,{paper=option},{Text(option.label)})
                            }
                        }
                        Text("Margins",style=MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                            listOf(0,18,36).forEach { n ->
                                FilterChip(margin==n,{margin=n},{Text(if(n==0) "None" else "$n pt")})
                            }
                        }
                        Text("Image quality",style=MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                            listOf(72 to "Compact",92 to "High",100 to "Lossless").forEach { (q,label) ->
                                FilterChip(quality==q,{quality=q},{Text(label)})
                            }
                        }
                        Text("Up to 1,800 pixels per page. These PDF settings are remembered.",style=MaterialTheme.typography.bodySmall)
                    }
                    if (order.size>1) item {
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            Checkbox(separate,{separate=it})
                            Text("Save each photo separately")
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick={order.reverse()}) { Text("Reverse") }
                        }
                    }
                    itemsIndexed(order,key={_,value->value}) { i,value ->
                        PhotoItem(Uri.parse(value),i,order.size) { destination ->
                            val index = order.indexOf(value)
                            if (index>=0 && order.size>1) {
                                order.removeAt(index)
                                if (destination>=0) order.add(destination.coerceAtMost(order.size),value)
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                    TextButton(onClick=dismiss) { Text("Cancel") }
                    Button(onClick={confirm(order.map(Uri::parse),separate,PhotoOptions(paper,margin,quality))}) {
                        Text(if(separate && order.size>1) "Choose folder" else "Convert")
                    }
                }
            }
        }
    }
}
