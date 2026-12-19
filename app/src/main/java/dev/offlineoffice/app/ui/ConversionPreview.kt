// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.offlineoffice.app.doc.reviewFile
import kotlinx.coroutines.*
import java.io.File
import java.io.InputStream
import java.text.NumberFormat
import java.util.zip.ZipFile

private data class Sample(val note:String,val image:Bitmap?=null,val count:Int=1)
private fun sampleImage(open:()->InputStream):Bitmap? {
    val options=BitmapFactory.Options().apply{inJustDecodeBounds=true;inSampleSize=1}
    open().use{ BitmapFactory.decodeStream(it,null,options) }
    if(options.outWidth<=0 || options.outHeight<=0)return null
    while(maxOf(options.outWidth,options.outHeight)/options.inSampleSize>1024)options.inSampleSize*=2
    options.inJustDecodeBounds=false
    return open().use{BitmapFactory.decodeStream(it,null,options)}
}

private suspend fun sample(context:Context,file:File,index:Int):Sample=when(file.extension){
    "pdf"->ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY).use{fd->
        PdfRenderer(fd).use{doc->
            doc.openPage(index).use{page->
                val scale=1000f/maxOf(page.height,page.width,1)
                val image=Bitmap.createBitmap((page.width*scale).toInt().coerceAtLeast(1),(page.height*scale).toInt().coerceAtLeast(1),Bitmap.Config.ARGB_8888)
                image.eraseColor(android.graphics.Color.WHITE)
                page.render(image,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                Sample("Page ${index+1} of ${doc.pageCount}",image,doc.pageCount)
            }
        }
    }
    "jpg","png"->Sample("Image preview",checkNotNull(sampleImage{file.inputStream()}))
    "docx","pptx","xlsx"->{
        val picture=ZipFile(file).use{zip->
            val prefix=if(file.extension=="pptx")"ppt/media/page" else "word/media/page"
            val entry=zip.getEntry("$prefix${index+1}.jpeg")
            entry?.let{
                var count=1
                while(count<250 && zip.getEntry("$prefix${count+1}.jpeg")!=null)count++
                Sample("Page image ${index+1} of $count",sampleImage{zip.getInputStream(entry)},count)
            }
        }
        if(picture!=null)picture
        else if(file.length()<=16_777_216) {
            val body=reviewFile(context,Uri.fromFile(file)).body.trim().take(900)
            Sample(if(body.isBlank())"No text excerpt available." else "Text excerpt\n\n$body")
        }else Sample("Large document · preview unavailable")
    }
    else->{
        if(file.length()<=1_048_576){
            val text=file.readText()
            val count=((text.length+1999)/2000).coerceAtLeast(1)
            Sample("Text ${index+1} of $count\n\n"+text.drop(index*2000).take(2000),count=count)
        }else{
        val excerpt=file.bufferedReader().use{input->
            val buffer=CharArray(900)
            String(buffer,0,input.read(buffer).coerceAtLeast(0))
        }
        Sample("Text excerpt\n\n$excerpt")
        }
    }
}

@Composable internal fun ConversionPreview(file:File,name:String,cancel:()->Unit,save:()->Unit){
    val context=LocalContext.current
    var index by remember(file){mutableIntStateOf(0)}
    val result by produceState<Sample?>(null,file,index) {
        value=null
        val position=index
        value=try{withContext(Dispatchers.IO){sample(context,file,position)}}
        catch(e:CancellationException){throw e}
        catch(_:Exception){Sample("Preview unavailable. You can still save the copy.")}
    }
    AlertDialog(onDismissRequest=cancel,title={Text("Preview copy")},text={
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text(name,style=MaterialTheme.typography.titleSmall)
            Text(NumberFormat.getIntegerInstance().format(file.length())+" bytes",color=MaterialTheme.colorScheme.primary)
            val preview=result
            if(preview==null)Text("Preparing preview…") else{
                if(preview.count>1)Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                    TextButton({if(index>0)index--},enabled=index>0){Text("Previous")}
                    TextButton({if(index+1<preview.count)index++},enabled=index+1<preview.count){Text("Next")}
                }
                Text(preview.note,style=MaterialTheme.typography.bodyMedium)
                preview.image?.let{Image(it.asImageBitmap(),"Output preview",Modifier.fillMaxWidth().heightIn(max=330.dp))}
            }
        }
    },confirmButton={TextButton(onClick=save,enabled=file.length()>0){Text("Save as")}},
        dismissButton={TextButton(onClick=cancel){Text("Cancel")}})
}
