// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui.viewers

import android.graphics.Bitmap
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.viewinterop.AndroidView
import dev.offlineoffice.app.ui.feedbackMotionEnabled
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.WindowManager
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import dev.offlineoffice.app.session.OfficeSession
import kotlinx.coroutines.*
import java.io.File

/** Render only the current page of a private, temporary export. No edits or speaker notes. */
@Composable
internal fun SlideShow(session: OfficeSession, close: () -> Unit) {
    val context = LocalContext.current
    var page by remember(session) { mutableIntStateOf(0) }
    var count by remember(session) { mutableIntStateOf(0) }
    var frame by remember(session) { mutableStateOf<Pair<Int, Bitmap>?>(null) }
    val source=remember(session){session.savedPresentation()}
    var media by remember(session){mutableStateOf<List<SlidePlayback>>(emptyList())}
    var clip by remember(page){mutableStateOf<String?>(null)}
    var previous by remember(session){mutableStateOf<Bitmap?>(null)}
    val motion=feedbackMotionEnabled()
    val animate by rememberUpdatedState(motion)
    val phase=remember(session){Animatable(1f)}
    val scope=rememberCoroutineScope()
    var animation by remember(session){mutableStateOf<Job?>(null)}
    var problem by remember(session) { mutableStateOf(false) }
    var controls by remember { mutableStateOf(true) }
    var laser by remember { mutableStateOf(false) }
    var dot by remember(page,laser) { mutableStateOf<Offset?>(null) }
    fun move(step:Int) {
        if(count > 0) page = (page + step).coerceIn(0,count-1)
    }
    DisposableEffect(session) {
        onDispose {
            animation?.cancel()
            val prev = previous
            val curr = frame?.second
            previous = null
            frame = null
            if (prev != null && !prev.isRecycled) prev.recycle()
            if (curr != null && curr !== prev && !curr.isRecycled) curr.recycle()
        }
    }
    LaunchedEffect(session) {
        val file = File(context.cacheDir,"slides-${java.util.UUID.randomUUID()}.pdf")
        var renderer: PdfRenderer? = null
        try {
            session.exportPdf(file)
            ensureActive()
            withContext(Dispatchers.IO) {
                val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                try { renderer = PdfRenderer(fd) }
                catch (e: Throwable) { fd.close(); throw e }
                // The renderer owns the open descriptor, so no file name needs to remain.
                file.delete()
            }
            val pdf = checkNotNull(renderer)
            count = pdf.pageCount
            check(count > 0)
            if(source!=null){
                media=withContext(Dispatchers.IO){
                    try{slidePlayback(source,pdf.pageCount)}catch(_:Exception){emptyList()}
                }
            }
            // Serial collection prevents rapid swipes from allocating concurrent page buffers.
            snapshotFlow { page }.collect { index ->
                val image = withContext(Dispatchers.IO) {
                    pdf.openPage(index).use { slide ->
                        val scale = 1920f / maxOf(slide.width, slide.height)
                        Bitmap.createBitmap((scale*slide.width).toInt().coerceAtLeast(1),
                            (scale*slide.height).toInt().coerceAtLeast(1),Bitmap.Config.ARGB_8888).apply {
                            eraseColor(android.graphics.Color.WHITE)
                            slide.render(this,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        }
                    }
                }
                if(page!=index){image.recycle();return@collect}
                animation?.cancelAndJoin()
                val cue=media.getOrNull(index)
                val oldPrevious=previous
                val old=frame?.second
                val transition=animate && old!=null && cue?.effect in setOf("fade","dissolve","push","wipe","cover")
                previous=if(transition)old else null
                phase.snapTo(if(transition)0f else 1f)
                frame=index to image
                val toRecycle=buildList {
                    if (oldPrevious != null && oldPrevious !== previous && oldPrevious !== image) add(oldPrevious)
                    if (!transition && old != null && old !== image && old !== oldPrevious) add(old)
                }
                if (toRecycle.isNotEmpty()) {
                    scope.launch {
                        withFrameNanos { }
                        toRecycle.forEach { if (!it.isRecycled) it.recycle() }
                    }
                }
                if(transition && cue!=null)animation=scope.launch {
                    phase.animateTo(1f,tween(cue.duration))
                    val done=previous
                    previous=null
                    if (done != null && done !== frame?.second) {
                        withFrameNanos { }
                        if (!done.isRecycled) done.recycle()
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            problem = true
        } catch (_: OutOfMemoryError) {
            problem = true
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                try { renderer?.close() } finally { file.delete() }
            }
        }
    }
    Dialog(onDismissRequest=close,properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)) {
        val view = LocalView.current
        val focus = remember { FocusRequester() }
        val start = remember(session,frame != null) { SystemClock.elapsedRealtime() }
        LaunchedEffect(view) {
            (view.parent as? DialogWindowProvider)?.window?.let { window ->
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                WindowCompat.getInsetsController(window,view).apply {
                    systemBarsBehavior=WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    hide(WindowInsetsCompat.Type.systemBars())
                }
            }
            focus.requestFocus()
        }
        Box(Modifier.fillMaxSize().background(Color.Black).onPreviewKeyEvent { key ->
            if (key.type != KeyEventType.KeyDown) false else when(key.key) {
                Key.DirectionRight, Key.PageDown, Key.Spacebar -> { move(1); true }
                Key.DirectionLeft, Key.PageUp -> { move(-1); true }
                Key.Escape -> { close(); true }
                else -> false
            }
        }.focusRequester(focus).focusable(),contentAlignment=Alignment.Center) {
            val image = frame?.second
            when {
                problem -> Text("Could not display this slide. Close the show and check the presentation and free space.",
                    color=Color.White,modifier=Modifier.padding(24.dp))
                image == null -> CircularProgressIndicator(color=Color.White)
                else -> {
                    Box(Modifier.fillMaxSize()
                        .pointerInput(laser) {
                            if (!laser) {
                                var drag = 0f
                                detectHorizontalDragGestures(onDragStart={drag=0f},onDragEnd={
                                    if(kotlin.math.abs(drag) > size.width*.1f) move(if(drag<0f)1 else -1)
                                }) { change, dx -> change.consume(); drag+=dx }
                            } else {
                                awaitEachGesture {
                                    val start = awaitFirstDown(requireUnconsumed=false)
                                    dot = start.position
                                    try {
                                        while(true) {
                                            val event = awaitPointerEvent()
                                            val point = event.changes.firstOrNull { it.id==start.id } ?: break
                                            if(!point.pressed) break
                                            point.consume()
                                            dot = point.position
                                        }
                                    } finally { dot=null }
                                }
                            }
                        }.pointerInput(laser) {
                            if(!laser) detectTapGestures { at ->
                                when {
                                    at.x < size.width*.26f -> move(-1)
                                    at.x > size.width*.74f -> move(1)
                                    else -> controls = !controls
                                }
                            }
                        }) {
                        val cue=media.getOrNull(frame?.first?:-1)
                        val dir=cue?.direction
                        previous?.let{
                            Image(it.asImageBitmap(),null,Modifier.fillMaxSize().graphicsLayer{
                                if(cue?.effect=="push"){
                                    translationX=when(dir){"u","d"->0f;"r"->size.width*phase.value;else->-size.width*phase.value}
                                    translationY=when(dir){"u"->-size.height*phase.value;"d"->size.height*phase.value;else->0f}
                                }
                            })
                        }
                        Image(image.asImageBitmap(),"Slide ${page+1} of $count",Modifier.fillMaxSize().graphicsLayer{
                            val t=1f-phase.value
                            when(cue?.effect){
                                "fade","dissolve"->alpha=phase.value
                                "push","cover"->{
                                    translationX=when(dir){"u","d"->0f;"r"->-size.width*t;else->size.width*t}
                                    translationY=when(dir){"u"->size.height*t;"d"->-size.height*t;else->0f}
                                }
                            }
                        }.drawWithContent{
                            if(cue?.effect=="wipe"){
                                val t=phase.value
                                clipRect(
                                    left=if(dir=="l"||dir.isNullOrBlank())size.width*(1-t) else 0f,
                                    top=if(dir=="u")size.height*(1-t) else 0f,
                                    right=if(dir=="r")size.width*t else size.width,
                                    bottom=if(dir=="d")size.height*t else size.height
                                ){this@drawWithContent.drawContent()}
                            }else drawContent()
                        })
                        Canvas(Modifier.fillMaxSize()) {
                            dot?.let {
                                drawCircle(Color.Red.copy(.34f),15.dp.toPx(),it)
                                drawCircle(Color.Red,7.dp.toPx(),it)
                                drawCircle(Color.White,3.dp.toPx(),it)
                            }
                        }
                    }
                }
            }
            if (controls || problem || image==null) {
                Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().background(Color.Black.copy(.78f))
                    .safeDrawingPadding().padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically) {
                    if (frame != null && !problem) {
                        var elapsed by remember(start) { mutableLongStateOf((SystemClock.elapsedRealtime()-start)/1000) }
                        LaunchedEffect(start) {
                            while(true) { elapsed=(SystemClock.elapsedRealtime()-start)/1000; delay(1000) }
                        }
                        Text("${page+1} / $count    ${elapsed/60}:${(elapsed%60).toString().padStart(2,'0')}",color=Color.White)
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick=close){ Text("End show",color=Color.White) }
                }
                if(!problem && image!=null) {
                    Row(Modifier.align(Alignment.BottomCenter).background(Color.Black.copy(.82f))
                        .safeDrawingPadding().horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.CenterVertically) {
                        TextButton({move(-1)},enabled=page>0){Text("Previous",color=if(page>0) Color.White else Color.Gray)}
                        if(source!=null && frame?.first==page){
                            media.getOrNull(page)?.videos?.forEachIndexed{i,path->
                                TextButton({clip=path}){Text("Play video ${i+1}",color=Color.White)}
                            }
                        }
                        TextButton({laser=!laser}){Text(if(laser)"Laser on" else "Laser",color=if(laser)Color(0xffff9999) else Color.White)}
                        TextButton({move(1)},enabled=page<count-1){Text("Next",color=if(page<count-1)Color.White else Color.Gray)}
                    }
                }
            }
        }
    }
    clip?.let{path->if(source!=null) EmbeddedClip(source,path){clip=null}}
}

@Composable private fun EmbeddedClip(file:File,path:String,close:()->Unit){
    val context=LocalContext.current
    var local by remember(path){mutableStateOf<File?>(null)}
    var failed by remember(path){mutableStateOf(false)}
    var player by remember(path){mutableStateOf<VideoView?>(null)}
    DisposableEffect(path){onDispose{player?.stopPlayback()}}
    LaunchedEffect(path){
        var temp:File?=null
        try{
            val ready=withContext(Dispatchers.IO){
                val out=File.createTempFile("convert-",".mp4",context.cacheDir)
                temp=out
                extractClip(file,path,out){ensureActive()}
                out
            }
            local=ready
            awaitCancellation()
        }catch(e:CancellationException){throw e}
        catch(_:Exception){failed=true}
        finally{withContext(NonCancellable+Dispatchers.IO){temp?.delete()}}
    }
    Dialog(onDismissRequest=close,properties=DialogProperties(usePlatformDefaultWidth=false)){
        Box(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding(),contentAlignment=Alignment.Center){
            val ready=local
            when{
                failed->Text("Could not play this embedded MP4 on this device.",color=Color.White)
                ready==null->CircularProgressIndicator(color=Color.White)
                else->AndroidView(factory={ctx->
                    VideoView(ctx).apply{
                        player=this
                        setMediaController(MediaController(ctx))
                        setOnErrorListener{_,_,_->failed=true;true}
                        setOnCompletionListener{close()}
                        setVideoPath(ready.absolutePath)
                        start()
                    }
                },modifier=Modifier.fillMaxSize())
            }
            TextButton(close,Modifier.align(Alignment.TopEnd)){Text("Close video",color=Color.White)}
        }
    }
}
