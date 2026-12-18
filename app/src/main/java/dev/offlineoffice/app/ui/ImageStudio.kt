// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.offlineoffice.app.CreateTypedDocument
import dev.offlineoffice.app.ui.viewers.pdf.readPicture
import dev.offlineoffice.app.ui.viewers.pdf.writePage
import dev.offlineoffice.pdf.PageSize
import kotlinx.coroutines.*
import java.io.File

internal data class PhotoEdit(
    val angle:Int = 0, val mirror:Boolean=false, val gray:Boolean=false,
    val light:Float=0f, val contrast:Float=1f,
    val x:ClosedFloatingPointRange<Float> = 0f..1f,
    val y:ClosedFloatingPointRange<Float> = 0f..1f
) {
    fun render(src:Bitmap): Bitmap {
        val left=(src.width*x.start).toInt().coerceAtMost(src.width-1)
        val top=(src.height*y.start).toInt().coerceAtMost(src.height-1)
        val w=((src.width*x.endInclusive).toInt()-left).coerceAtLeast(1)
        val h=((src.height*y.endInclusive).toInt()-top).coerceAtLeast(1)
        val out=Bitmap.createBitmap(if(angle%180==0)w else h,if(angle%180==0)h else w,Bitmap.Config.ARGB_8888)
        val t=light+128*(1-contrast)
        val color=ColorMatrix().apply {
            if(gray)setSaturation(0f)
            postConcat(ColorMatrix(floatArrayOf(contrast,0f,0f,0f,t, 0f,contrast,0f,0f,t, 0f,0f,contrast,0f,t, 0f,0f,0f,1f,0f)))
        }
        val m=Matrix().apply {
            setTranslate(-left-w/2f,-top-h/2f)
            if(mirror)postScale(-1f,1f)
            postRotate(angle.toFloat())
            postTranslate(out.width/2f,out.height/2f)
        }
        Canvas(out).drawBitmap(src,m,Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter=ColorMatrixColorFilter(color) })
        return out
    }
}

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
internal fun ImageStudio(uri:Uri,name:String,close:()->Unit) {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var error by remember(uri){ mutableStateOf("") }
    var busy by remember{mutableStateOf(false)}
    var original by remember(uri){mutableStateOf<Bitmap?>(null)}
    var edit by remember(uri){mutableStateOf(PhotoEdit())}
    var format by rememberSaveable { mutableStateOf("png") }
    var saving by remember {mutableStateOf<Bitmap?>(null)}
    LaunchedEffect(uri){
        runCatching { readPicture(context,uri) }.onSuccess { original=it }.onFailure { error="Could not decode this picture. Try a local JPEG or PNG." }
    }
    val save=rememberLauncherForActivityResult(CreateTypedDocument()){ destination ->
        val picture=saving
        saving=null
        if(destination!=null && picture!=null && destination!=uri) scope.launch {
            busy=true
            error=try {
                withContext(Dispatchers.IO) {
                    val tmp=File.createTempFile("picture-","."+format,context.cacheDir)
                    try {
                        if(format=="pdf")writePage(tmp,PageSize(picture.width.toFloat(),picture.height.toFloat()),picture)
                        else tmp.outputStream().use {
                            check(picture.compress(if(format=="png")Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG,94,it))
                        }
                        dev.offlineoffice.app.doc.FileAccess(context).safeWrite(destination,tmp)
                    }finally{tmp.delete()}
                }
                "Copy saved"
            }catch(e:Exception){"Could not save. Choose a writable destination."}finally{busy=false}
        } else if(destination!=null) error="Choose a new destination and retry."
    }
    ToolWindow(name,{if(!busy)close()}) {
        if(error.isNotBlank()) Row(verticalAlignment=Alignment.CenterVertically){if(error=="Copy saved")DrawCheck(); Text(error,Modifier.padding(8.dp))}
        val src=original
        if(src==null) {
            if(error.isEmpty()) CircularProgressIndicator(Modifier.padding(16.dp))
            return@ToolWindow
        }
        val preview by produceState<Bitmap?>(null,src,edit){
            value=null
            delay(70)
            value=withContext(Dispatchers.Default){edit.render(src)}
        }
        val pic=preview
        Box(Modifier.fillMaxWidth().weight(1f),contentAlignment=Alignment.Center) {
            if(pic!=null) Image(pic.asImageBitmap(),name,Modifier.fillMaxSize())
        }
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
            Text("Edited copy · ${pic?.width ?: src.width} × ${pic?.height ?: src.height} px · max 1800 px",style=MaterialTheme.typography.bodySmall)
            Row {
                TextButton({edit=edit.copy(angle=(edit.angle+90)%360)}){Text("Rotate")}
                TextButton({edit=edit.copy(mirror=!edit.mirror)}){Text("Flip")}
                TextButton({edit=edit.copy(gray=!edit.gray)}){Text(if(edit.gray)"Color" else "B&W")}
                TextButton({edit=PhotoEdit()}){Text("Reset")}
            }
            Text("Brightness")
            Slider(edit.light,{edit=edit.copy(light=it)},valueRange=-100f..100f)
            Text("Contrast")
            Slider(edit.contrast,{edit=edit.copy(contrast=it)},valueRange=0.4f..2f)
            Text("Crop original · left and right")
            RangeSlider(edit.x,{if(it.endInclusive-it.start>.04f)edit=edit.copy(x=it)})
            Text("Crop original · top and bottom")
            RangeSlider(edit.y,{if(it.endInclusive-it.start>.04f)edit=edit.copy(y=it)})
        }
        Row(Modifier.fillMaxWidth().padding(vertical=8.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)){
            for(ext in listOf("png","jpg","pdf")) FilledTonalButton({
                format=ext
                saving=pic
                save.launch((when(ext){"pdf"->"application/pdf";"jpg"->"image/jpeg";else->"image/png"}) to (name.substringBeforeLast('.')+"-edited."+ext))
            },Modifier.weight(1f),enabled=pic!=null && !busy,contentPadding=PaddingValues(4.dp)){Text("Save "+ext.uppercase())}
        }
    }
}
