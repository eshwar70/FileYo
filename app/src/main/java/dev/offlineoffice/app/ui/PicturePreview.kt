// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.offlineoffice.app.ui.viewers.pdf.readPicture

@Composable
internal fun ToolWindow(title:String,close:()->Unit, body:@Composable ColumnScope.()->Unit) {
    Dialog(close,properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().padding(horizontal=18.dp)) {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Text(title,Modifier.weight(1f),style=MaterialTheme.typography.titleLarge,maxLines=2)
                    TextButton(onClick=close){Text("Done")}
                }
                HorizontalDivider()
                body()
            }
        }
    }
}

@Composable
internal fun PicturePreview(uri:Uri,name:String,close:()->Unit) {
    val context=LocalContext.current
    var image by remember(uri){mutableStateOf<Bitmap?>(null)}
    var failed by remember(uri){mutableStateOf(false)}
    LaunchedEffect(uri){
        try { image=readPicture(context,uri) }
        catch(e:kotlinx.coroutines.CancellationException){throw e}
        catch(_:Exception){failed=true}
    }
    ToolWindow(name,close){
        Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){
            val picture=image
            when {
                picture!=null -> Image(picture.asImageBitmap(),name,Modifier.fillMaxSize())
                failed -> Text("Could not open this picture.")
                else -> CircularProgressIndicator()
            }
        }
    }
}
