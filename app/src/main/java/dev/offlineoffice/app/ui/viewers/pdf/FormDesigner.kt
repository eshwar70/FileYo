// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui.viewers.pdf

import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.offlineoffice.app.ui.savedFile
import dev.offlineoffice.pdf.FormField
import dev.offlineoffice.pdf.PdfDocument
import java.io.File
import kotlinx.coroutines.*

@Composable internal fun FormDesigner(state:PdfViewerState,close:()->Unit){
    val context=LocalContext.current
    val session=state.session
    val page=remember { session.currentPage }
    val size=session.pageSizes.getOrNull(page) ?: return
    val fields=remember{mutableStateListOf<InputBox>()}
    var checkbox by remember{mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf("")}
    val scope=rememberCoroutineScope()
    val bitmap by produceState<Bitmap?>(null,page) {
        try{
            val scale=2400f/maxOf(size.width,size.height)
            val w=(scale*size.width).toInt().coerceIn(1,2400)
            val h=(scale*size.height).toInt().coerceIn(1,2400)
            value=session.renderRegion(page,w,h,0,0,w,h)
        } catch(e:CancellationException){throw e}
        catch(_:Exception){error="Page unavailable."}
    }
    DisposableEffect(bitmap) {
        val current = bitmap
        onDispose { current?.recycle() }
    }
    AlertDialog(onDismissRequest={if(!busy)close()},title={Text("Create form · page ${page+1}")},
        text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)){
            Text("Drag to add up to 30 inputs. Saves just this page as a new PDF with a picture background. Existing fields and links become static.",style=MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                FilterChip(!checkbox,{checkbox=false},label={Text("Text")},enabled=!busy)
                FilterChip(checkbox,{checkbox=true},label={Text("Checkbox")},enabled=!busy)
            }
            bitmap?.let{ image ->
                MaskCanvas(image,Cleanup(masks=fields.map{Mask(it.left,it.top,it.right,it.bottom)}),true,form=true){m->
                    if(!busy)error=when{
                        fields.size>=30 ->"30 inputs added."
                        (m.x2-m.x)*size.width<6 || (m.y2-m.y)*size.height<6 ->"Draw a larger input."
                        fields.any{it.left<m.x2 && it.right>m.x && it.top<m.y2 && it.bottom>m.y}->"Choose an empty area."
                        else->{fields.add(InputBox(m.x,m.y,m.x2,m.y2,checkbox));""}
                    }
                }
            }
            TextButton(enabled=!busy && fields.isNotEmpty(),onClick={fields.removeAt(fields.lastIndex);error=""}){Text("Undo · ${fields.size} fields")}
            if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
            if(busy)LinearProgressIndicator()
        }},
        confirmButton={TextButton(enabled=fields.isNotEmpty() && !busy,onClick={
            val boxes=fields.toList()
            val image=bitmap ?: return@TextButton
            busy=true
            scope.launch{
                try{
                    withContext(Dispatchers.IO){
                        val dir=java.nio.file.Files.createTempDirectory(context.cacheDir.toPath(),"fields-").toFile()
                        try{
                            val jpg=File(dir,"paper.jpg")
                            jpg.outputStream().use { check(image.compress(Bitmap.CompressFormat.JPEG,95,it)) }
                            val dest=File(dir,"form.pdf")
                            CompactPdf.write(listOf(ExportPage(jpg,image.width,image.height,emptyList(),size.width,size.height)),dest,boxes)
                            ParcelFileDescriptor.open(dest,ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                                PdfDocument.open(pfd).use{ pdf ->
                                    val actual=pdf.formFields(0)
                                    check(actual.size==boxes.size && boxes.indices.all {i->
                                        val type=if(boxes[i].checkbox)FormField.Type.CHECKBOX else FormField.Type.TEXT
                                        actual.any { it.name=="Field${i+1}" && it.type==type && !it.readOnly }
                                    }){"Unable to verify the fields."}
                                }
                            }
                            ensureActive()
                            publishPdf(context,dest,"Form.pdf")
                        }finally{dir.deleteRecursively()}
                    }
                    savedFile(context);state.showMessage("Form saved in Downloads/FileYo");close()
                }catch(e:CancellationException){throw e}
                catch(e:Exception){error=e.message ?: "Could not save form."}
                finally{busy=false}
            }
        }){Text("Save form")}},
        dismissButton={TextButton(enabled=!busy,onClick=close){Text("Cancel")}})
}
