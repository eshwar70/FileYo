// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui.viewers.pdf

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.offlineoffice.app.ui.savedFile
import dev.offlineoffice.pdf.PdfTextRun
import kotlinx.coroutines.*

@Composable internal fun LayoutEditor(state:PdfViewerState,origin:PdfTextRun,back:()->Unit){
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Detecting lines and cells…") }
    var grid by remember { mutableStateOf<List<List<PdfTextRun>>>(emptyList()) }
    var lines by remember { mutableStateOf<List<PdfTextRun>>(emptyList()) }
    var text by remember { mutableStateOf("") }
    val cells=remember { mutableStateMapOf<PdfTextRun,String>() }
    val paint=remember { android.graphics.Paint().apply{ textSize=36f; isFakeBoldText=origin.weight>=600 } }
    val wrapped=remember(text,lines){wrapIntoLines(text,lines){paint.measureText(it)}}
    val revision=state.textRevision
    LaunchedEffect(origin) {
        try {
            val runs=state.session.editableText(origin.page)
            check(runs.size<=1500 && origin in runs){"Choose a less complex page or select the text again."}
            val (rows,paragraph)=withContext(Dispatchers.Default){
                tableRegion(origin,runs) to paragraphRegion(origin,runs)
            }
            grid=rows; lines=paragraph
            text=paragraph.joinToString(" "){it.text}
            status=if(rows.isEmpty() && lines.isEmpty()) "No aligned table or consecutive lines detected. Try the first line." else ""
        } catch(e:CancellationException){throw e}
        catch(e:Exception){status=e.message ?: "Could not inspect page."}
    }
    val changes=if(grid.isNotEmpty()) cells.mapNotNull { (cell,s)->if(s!=cell.text)RunChange(cell,s)else null }
        else lines.zip(wrapped.orEmpty()).mapNotNull { (line,s)->if(s!=line.text)RunChange(line,s)else null }
    AlertDialog(onDismissRequest={if(!busy)back()},title={Text(if(grid.isEmpty())"Reflow lines" else "Edit cells")},
        text={ Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text("Verify the detected layout. Saves a separate copy to Downloads/FileYo using the original text boxes.",style=MaterialTheme.typography.bodySmall)
            if(grid.isNotEmpty()) {
                val scroll=rememberScrollState()
                grid.forEachIndexed { i,row ->
                    Row(Modifier.horizontalScroll(scroll),horizontalArrangement=Arrangement.spacedBy(4.dp)){
                        row.forEachIndexed { j,cell ->
                            OutlinedTextField(cells[cell] ?: cell.text,{if(it.length<=2048)cells[cell]=it},
                                Modifier.width(152.dp),enabled=!busy,singleLine=true,
                                label={Text("Row ${i+1} · Col ${j+1}")})
                        }
                    }
                }
            }else if(lines.isNotEmpty()){
                OutlinedTextField(text,{if(it.length<=4096)text=it},label={Text("Paragraph")},enabled=!busy)
                if(wrapped==null) Text("Adjust text to fit ${lines.size} lines.",color=MaterialTheme.colorScheme.error)
                else Text(wrapped.joinToString("\n"))
            }
            if(status.isNotEmpty())Text(status)
        } },
        confirmButton={TextButton(enabled=!busy && changes.isNotEmpty() && changes.all{it.after.isNotBlank()},onClick={
            busy=true
            scope.launch {
                try{
                    withContext(Dispatchers.IO){
                        val dir=java.nio.file.Files.createTempDirectory(context.cacheDir.toPath(),"layout-").toFile()
                        try {
                            val file=replaceCopy(state.session,dir,ReplacementPlan(revision,changes)){status=it}
                            ensureActive()
                            publishPdf(context,file,"Layout.pdf")
                        }finally{dir.deleteRecursively()}
                    }
                    savedFile(context)
                    state.showMessage("Copy saved in Downloads/FileYo")
                    state.textTarget=null
                }catch(e:CancellationException){throw e}
                catch(e:Exception){status=e.message ?: "Unable to verify the copy."}
                finally{busy=false}
            }
        }){Text("Save copy")}},
        dismissButton={TextButton(enabled=!busy,onClick=back){Text("Back")}})
}
