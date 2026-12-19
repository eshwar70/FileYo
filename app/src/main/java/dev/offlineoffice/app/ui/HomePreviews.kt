// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import androidx.compose.ui.input.pointer.*
import kotlinx.coroutines.launch
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.offlineoffice.app.data.RecentEntity
import dev.offlineoffice.app.doc.DocumentKind
import java.util.Calendar
import java.util.zip.ZipFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

internal fun recentDay(time:Long,now:Long):String {
    val c=Calendar.getInstance().apply {
        timeInMillis=now
        set(Calendar.HOUR_OF_DAY,0)
        set(Calendar.MINUTE,0)
        set(Calendar.SECOND,0)
        set(Calendar.MILLISECOND,0)
    }
    if(time>=c.timeInMillis)return "Today"
    c.add(Calendar.DAY_OF_MONTH,-1)
    if(time>=c.timeInMillis)return "Yesterday"
    c.add(Calendar.DAY_OF_MONTH,-5)
    return if(time>=c.timeInMillis)"Last 7 days" else "Earlier"
}

// Only on-device providers are queried automatically. Never persist previews to disk.
internal class HomePreviews {
    private val slots=Semaphore(2)
    private val cache=object:LruCache<RecentEntity,Bitmap>(8*1024*1024){
        override fun sizeOf(key:RecentEntity,value:Bitmap)=value.allocationByteCount
    }
    suspend fun load(context:Context,file:RecentEntity):Bitmap?=withContext(Dispatchers.IO){
        if(!file.reopenable)return@withContext null
        val uri=Uri.parse(file.uri)
        if(uri.scheme!="content" || uri.authority !in listOf("com.android.externalstorage.documents",
                "com.android.providers.downloads.documents","com.android.providers.media.documents","media",
                "com.sec.android.app.myfiles.FileProvider",context.packageName+".files")) return@withContext null
        slots.withPermit {
            cache.get(file)?.let{return@withPermit it}
            val bmp=try{
                context.contentResolver.openFileDescriptor(uri,"r")?.use { fd->
                    if(file.kind==DocumentKind.PDF) {
                        val descriptor=android.os.ParcelFileDescriptor.dup(fd.fileDescriptor)
                        val renderer=try { PdfRenderer(descriptor) }
                            catch(e:Exception){descriptor.close();throw e}
                        renderer.use {pdf->
                            pdf.openPage(0).use { page->
                                val scale=384f/maxOf(page.width,page.height).coerceAtLeast(1)
                                Bitmap.createBitmap((page.width*scale).toInt().coerceAtLeast(1),
                                    (page.height*scale).toInt().coerceAtLeast(1),Bitmap.Config.ARGB_8888).apply {
                                    eraseColor(android.graphics.Color.WHITE)
                                    page.render(this,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                }
                            }
                        }
                    } else if(file.kind.engine==DocumentKind.Engine.OFFICE && fd.statSize in 1..64L*1024*1024) {
                        ZipFile("/proc/self/fd/${fd.fd}").use archive@{ zip->
                            val entry=listOf("docProps/thumbnail.jpeg","docProps/thumbnail.png","Thumbnails/thumbnail.png")
                                .firstNotNullOfOrNull(zip::getEntry) ?: return@archive outlineCover(zip)
                            if(entry.size !in 1L..2_000_000L)return@archive null
                            val opts=BitmapFactory.Options().apply{inJustDecodeBounds=true}
                            zip.getInputStream(entry).use{BitmapFactory.decodeStream(it,null,opts)}
                            if(opts.outWidth !in 1..8192 || opts.outHeight !in 1..8192)return@archive null
                            opts.inJustDecodeBounds=false;opts.inSampleSize=1
                            while(maxOf(opts.outWidth,opts.outHeight)/opts.inSampleSize>384)opts.inSampleSize*=2
                            zip.getInputStream(entry).use{BitmapFactory.decodeStream(it,null,opts)}
                        }
                    }else null
                }
            }catch(_:Exception){null}
            if(bmp!=null)cache.put(file,bmp)
            bmp
        }
    }
}

@Composable
internal fun Cover(file:RecentEntity,previews:HomePreviews?,modifier:Modifier){
    val context=LocalContext.current
    val bmp by key(file,previews){produceState<Bitmap?>(null){value=previews?.load(context,file)}}
    val f=formats.firstOrNull{it.kind==file.kind}
    val tint=if(LocalDarkTheme.current)f?.tint else f?.ink
    val color=tint?:MaterialTheme.colorScheme.primary
    Box(modifier.clip(RoundedCornerShape(10.dp)).background(color.copy(.09f)),contentAlignment=Alignment.Center){
        val image=bmp
        if(image!=null) Image(image.asImageBitmap(),null,Modifier.fillMaxSize().padding(2.dp))
        else Icon(file.kind.icon,null,tint=color)
    }
}

// Only small XML parts from the already-open local archive. Never render remote relationships.
internal fun outlineCover(zip:ZipFile):Bitmap? {
    val values=mutableListOf<String>()
    val shared=mutableListOf<String>()
    val path=listOf("word/document.xml","xl/worksheets/sheet1.xml","ppt/slides/slide1.xml","content.xml")
        .firstOrNull{zip.getEntry(it)!=null}?:return null
    fun extract(name:String,strings:Boolean=false){
        val part=zip.getEntry(name)?:return
        if(part.size !in 1..2_000_000L)return
        zip.getInputStream(part).use { stream->
            val bytes=ByteArray(part.size.toInt()); java.io.DataInputStream(stream).readFully(bytes)
            if(stream.read()!=-1)return
            val xml=android.util.Xml.newPullParser()
            xml.setInput(bytes.inputStream(),null)
            var indexed=false
            var line=StringBuilder()
            while(xml.nextToken()!=org.xmlpull.v1.XmlPullParser.END_DOCUMENT){
                if(xml.eventType==org.xmlpull.v1.XmlPullParser.DOCDECL)return
                if(xml.eventType==org.xmlpull.v1.XmlPullParser.START_TAG && xml.name=="c")
                    indexed=xml.getAttributeValue(null,"t")=="s"
                if(xml.eventType==org.xmlpull.v1.XmlPullParser.TEXT && !xml.isWhitespace && line.length<200){
                    val text=xml.text.take(200)
                    line.append(if(indexed)shared.getOrNull(text.toIntOrNull()?:-1).orEmpty() else text)
                }
                if(xml.eventType==org.xmlpull.v1.XmlPullParser.END_TAG){
                    if(xml.name=="c"){line.append("   ");indexed=false}
                    if(xml.name in listOf("p","row","si")){
                        if(strings)shared.add(line.toString())
                        else if(line.isNotBlank())values.add(line.toString())
                        line=StringBuilder()
                        if(shared.size>=4000 || values.size>=14)break
                    }
                }
            }
        }
    }
    if(path.startsWith("xl/"))extract("xl/sharedStrings.xml",true)
    extract(path)
    if(values.isEmpty())return null
    return Bitmap.createBitmap(320,384,Bitmap.Config.ARGB_8888).apply {
        eraseColor(android.graphics.Color.WHITE)
        val canvas=android.graphics.Canvas(this)
        val paint=android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        canvas.clipRect(16,12,304,370)
        values.forEachIndexed{i,s->
            paint.textSize=if(i==0)21f else 15f
            paint.isFakeBoldText=i==0
            paint.color=if(i==0)0xff115c52.toInt() else 0xff354542.toInt()
            canvas.drawText(android.text.TextUtils.ellipsize(s,paint,286f,android.text.TextUtils.TruncateAt.END).toString(),16f,40f+i*25,paint)
        }
    }
}

@Composable
internal fun SavedPreview(file:RecentEntity,previews:HomePreviews?) {
    val context=LocalContext.current
    var page by remember(file){mutableIntStateOf(0)}
    var total by remember(file){mutableIntStateOf(0)}
    val state by produceState<Pair<Bitmap,Int>?>(null,file,page){
        value=null
        if(file.kind==DocumentKind.PDF) {
            value=withContext(Dispatchers.IO){
                try{
                    val fd=context.contentResolver.openFileDescriptor(Uri.parse(file.uri),"r")?:return@withContext null
                    val pdf=try { PdfRenderer(fd) } catch(e:Exception){fd.close();throw e}
                    pdf.use { renderer ->
                        renderer.openPage(page).use{ p->
                            val ratio=1050f/maxOf(1,p.width,p.height)
                            Bitmap.createBitmap(maxOf(1,(p.width*ratio).toInt()),maxOf(1,(p.height*ratio).toInt()),Bitmap.Config.ARGB_8888).apply{
                                eraseColor(android.graphics.Color.WHITE)
                                p.render(this,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            } to renderer.pageCount
                        }
                    }
                }catch(_:Exception){null}
            }
            total=value?.second?:0
        }
    }
    val access by produceState("",file){value=availability(context,file)}
    val space=Modifier.fillMaxWidth().height(245.dp)
    val current=state
    when{
        current!=null->Image(current.first.asImageBitmap(),"Page "+(page+1),space)
        page>0->Box(space,contentAlignment=Alignment.Center){Text("Preview unavailable")}
        else->Cover(file,previews,space)
    }
    if(total>1 || page>0)Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
        TextButton({page--},enabled=page>0){Text("Previous")}
        Text(if(total>0)"${page+1} / $total" else "…")
        TextButton({page++},enabled=current!=null && page+1<total){Text("Next")}
    }
    if(access.isNotEmpty())Text(access,style=MaterialTheme.typography.bodySmall)
    if(file.kind.engine==DocumentKind.Engine.OFFICE || file.kind.engine==DocumentKind.Engine.TEXT) {
        val body by produceState("",file){
            try{value=dev.offlineoffice.app.doc.reviewFile(context,Uri.parse(file.uri)).body.take(60000)}
            catch(e:kotlinx.coroutines.CancellationException){throw e}
            catch(_:Exception){}
        }
        if(body.isNotBlank()){
            var expanded by remember(file){mutableStateOf(false)}
            TextButton({expanded=!expanded}){Text(if(expanded)"Hide extracted text" else "Read extracted text")}
            if(expanded)Text(body,style=MaterialTheme.typography.bodyMedium)
        }
    }
}

internal fun Modifier.penPreview(open:()->Unit):Modifier=pointerInput(Unit){
    kotlinx.coroutines.coroutineScope {
        val scope=this
        var pending:kotlinx.coroutines.Job?=null
        try {
            awaitPointerEventScope {
                while(true) {
                    val event=awaitPointerEvent()
                    when(event.type){
                        PointerEventType.Enter, PointerEventType.Move->if(pending==null &&
                            event.changes.any{it.type==PointerType.Stylus && !it.pressed}){
                            pending=scope.launch { kotlinx.coroutines.delay(600);open() }
                        }
                        PointerEventType.Exit,PointerEventType.Press->{pending?.cancel();pending=null}
                    }
                }
            }
        }finally{pending?.cancel()}
    }
}
