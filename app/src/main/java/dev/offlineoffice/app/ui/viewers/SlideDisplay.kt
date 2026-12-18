// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui.viewers

import android.app.Presentation
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.hardware.display.DisplayManager
import android.os.ParcelFileDescriptor
import android.widget.ImageView
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.*
import dev.offlineoffice.app.session.OfficeSession
import kotlinx.coroutines.*
import java.io.File

/** Dedicated presentation surfaces only. Never route the speaker notes to the second window. */
@Composable
internal fun SlideDisplay(session:OfficeSession,current:Int,count:Int,onDisconnect:()->Unit){
    val context=LocalContext.current
    val manager=remember(context){context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager}
    var screen by remember{mutableStateOf<Presentation?>(null)}
    var target by remember{mutableStateOf<ImageView?>(null)}
    var file by remember{mutableStateOf<File?>(null)}
    var note by remember{mutableStateOf("")}
    var requested by remember{mutableStateOf(false)}
    val disconnect by rememberUpdatedState(onDisconnect)
    fun stop(){
        screen?.setOnDismissListener(null)
        screen?.dismiss()
        screen=null
        target=null
        file?.delete()
        file=null
        requested=false
    }
    DisposableEffect(Unit){onDispose{stop()}}
    LaunchedEffect(requested){
        if(!requested)return@LaunchedEffect
        var stage:File?=null
        try{
            val display=manager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).firstOrNull{it.isValid}
                ?:error("Connect a separate display. Screen mirroring also shows your notes.")
            val popup=Presentation(context,display)
            val image=ImageView(popup.context).apply{setBackgroundColor(Color.BLACK);scaleType=ImageView.ScaleType.FIT_CENTER}
            popup.setContentView(image)
            popup.setOnDismissListener{if(screen===popup){stop();disconnect()}}
            popup.show()
            screen=popup
            target=image
            note="Preparing a slide-only copy…"
            val copy=File.createTempFile("show-",".pdf",context.cacheDir)
            stage=copy
            check(copy.delete())
            session.exportPdf(copy)
            ensureActive()
            file=copy
            stage=null
        }catch(e:CancellationException){throw e}
        catch(e:Exception){note=e.message?:"Could not start presentation";stop()}
        finally{stage?.delete()}
    }
    LaunchedEffect(current,file){
        val copy=file?:return@LaunchedEffect
        try{
            val image=withContext(Dispatchers.IO){
                PdfRenderer(ParcelFileDescriptor.open(copy,ParcelFileDescriptor.MODE_READ_ONLY)).use{pdf->
                    require(pdf.pageCount==count){"Page count differs. Check hidden slides before presenting."}
                    pdf.openPage(current).use{p->
                        val scale=1920f/maxOf(p.width,p.height)
                        Bitmap.createBitmap((p.width*scale).toInt().coerceAtLeast(1),(p.height*scale).toInt().coerceAtLeast(1),Bitmap.Config.ARGB_8888).apply{
                            eraseColor(Color.WHITE)
                            p.render(this,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        }
                    }
                }
            }
            target?.setImageBitmap(image)
            note="Presenting static slide ${current+1} on the second display"
        }catch(e:CancellationException){throw e}
        catch(e:Exception){note=e.message?:"Could not show slide";stop()}
    }
    TextButton(onClick={if(requested){stop();disconnect()}else requested=true}){
        Text(if(requested)"End presentation" else "Present on second display")
    }
    if(note.isNotBlank())Text(note)
}
