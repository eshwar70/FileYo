// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.offlineoffice.app.CreateTypedDocument
import dev.offlineoffice.app.doc.*
import dev.offlineoffice.app.tabs.OpenOrigin
import dev.offlineoffice.app.tabs.TabManager
import java.io.File
import kotlinx.coroutines.*

@Composable
internal fun ConvertShortcut(onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val press = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
        FilledTonalButton(
            interactionSource = press,
            onClick = onClick,
            modifier = Modifier.weight(1f).heightIn(min = 48.dp).pressSpring(press),
            contentPadding = PaddingValues(horizontal = 8.dp),
            shape = MaterialTheme.shapes.large,
        ) {
            val ink = LocalContentColor.current
            Canvas(Modifier.size(21.dp)) {
                val u = size.width/24f
                fun stroke(x: Int,y: Int,a: Int,b: Int) =
                    drawLine(ink, Offset(x*u,y*u), Offset(a*u,b*u),2*u,StrokeCap.Round)
                stroke(3,7,21,7); stroke(17,3,21,7); stroke(17,11,21,7)
                stroke(21,17,3,17); stroke(7,13,3,17); stroke(7,21,3,17)
            }
            Spacer(Modifier.width(10.dp))
            Text("Convert files")
        }
    }
}

/** Hosted above the tab content so opening Office doesn't cancel the conversion. */
@Composable
internal fun ConvertFiles(
    tabs: TabManager,
    show: Boolean,
    dismiss: () -> Unit,
    message: (String) -> Unit,
    savedCopy: () -> Unit,
    onHome: (() -> Unit)? = null,
    onOpen: (() -> Unit)? = null,
    onTools: (() -> Unit)? = null,
    onNew: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var kind by rememberSaveable { mutableStateOf(Conversion.IMAGE_PDF) }
    var previewName by rememberSaveable { mutableStateOf<String?>(null) }
    var logAllowed by rememberSaveable{mutableStateOf(false)}
    var staged by rememberSaveable { mutableStateOf<String?>(null) }
    var sources by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var busy by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    var estimate by remember { mutableStateOf("") }
    var progress by remember { mutableStateOf("") }
    var batchCount by remember { mutableIntStateOf(0) }
    var complete by remember { mutableStateOf(false) }
    var saved by remember { mutableIntStateOf(0) }
    val failures = remember { mutableStateListOf<BatchFailure>() }
    var summary by remember { mutableStateOf<String?>(null) }
    val defaults = remember(context) { context.getSharedPreferences("imagePdf",android.content.Context.MODE_PRIVATE) }
    var separate by rememberSaveable { mutableStateOf(false) }
    var review by rememberSaveable { mutableStateOf(false) }
    fun photoOptions() = PhotoOptions(
        PhotoPaper.entries.firstOrNull { it.name == defaults.getString("paper","A4") } ?: PhotoPaper.A4,
        defaults.getInt("margin",0).takeIf { it in listOf(0,18,36) } ?: 0,
        defaults.getInt("quality",92).takeIf { it in listOf(72,92,100) } ?: 92
    )
    var setup by remember { mutableStateOf(false) }
    var options by rememberSaveable { mutableStateOf(TableImport()) }
    var folder by remember { mutableStateOf<Uri?>(null) }
    fun runBatch(tree: Uri?) {
        if (tree != null && !busy) {
            val pending = sources.map { Uri.parse(it) }
            failures.clear()
            complete=false
            batchCount = pending.size
            saved = 0
            busy = true
            progress = "Preparing ${pending.size} files…"
            job = scope.launch {
                try {
                    kind.convertBatch(context,tabs,pending,tree,{ progress = it },{ failures.add(it) },{ saved++ },photoOptions(),options)
                    complete=saved>0 && saved==pending.size && failures.isEmpty()
                    summary = "$saved of ${pending.size} copies saved"
                } catch (e: CancellationException) {
                    summary = "Stopped · $saved copies saved"
                    throw e
                } catch (e: Exception) {
                    summary = e.message ?: "Could not open the destination folder."
                } finally {
                    progress = ""
                    batchCount = 0
                    busy = false
                    job = null
                }
            }
        }
    }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()){folder=it}
    folder?.let { tree ->
        var files by remember(tree) { mutableStateOf("") }
        LaunchedEffect(tree){
            files=sources.take(60).map { uri->
                val name=runCatching { FileAccess(context).meta(Uri.parse(uri)).displayName }.getOrDefault("Copy")
                name.substringBeforeLast('.').take(80)+"."+kind.extension
            }.joinToString("\n")
        }
        AlertDialog(onDismissRequest={folder=null},title={Text("Save ${sources.size} copies?")},
            text={Column(Modifier.verticalScroll(rememberScrollState())){
                Text("Folder · "+tree.lastPathSegment.orEmpty())
                Text("The provider may rename duplicates.",style=MaterialTheme.typography.bodySmall)
                Text(files)
                if(sources.size>60)Text("… and ${sources.size-60} more")
            }},confirmButton={TextButton(enabled=files.isNotEmpty(),onClick={folder=null;runBatch(tree)}){Text("Convert")}},
            dismissButton={TextButton(onClick={folder=null}){Text("Cancel")}})
    }
    val save = rememberLauncherForActivityResult(CreateTypedDocument()) { uri ->
        val file = staged?.let { File(context.cacheDir, File(it).name) } ?: return@rememberLauncherForActivityResult
        staged = null
        when {
            uri == null -> file.delete()
            uri.toString() in sources || tabs.tabs.value.any { it.uri == uri.toString() } -> {
                file.delete()
                message("Choose a new destination. The source and open files cannot be replaced.")
            }
            else -> scope.launch {
                busy = true
                try {
                    check(file.length()>0) { "Temporary copy missing" }
                    withContext(NonCancellable) { FileAccess(context).safeWrite(uri, file) }
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) {
                    message("Could not verify the saved copy. Try another location.")
                    return@launch
                } finally { file.delete(); busy = false }
                ensureActive()
                savedCopy()
                if(logAllowed)context.logConversion(kind)
                message("Converted copy saved")
                if(!defaults.getBoolean("openAfter",true) || kind.extension in setOf("jpg","png"))return@launch
                try {
                    if (tabs.open(uri, OpenOrigin.PICKER, kind.mime) == null) {
                        message("Saved. Use Open file to view the copy.")
                    }
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { message("Saved. Use Open file to view the copy.") }
            }
        }
    }
    previewName?.let { name ->
        staged?.let { path ->
            val file=File(context.cacheDir,File(path).name)
            ConversionPreview(file,name,cancel={
                previewName=null
                staged=null
                file.delete()
            },save={
                if(previewName!=null)try{
                    save.launch(kind.mime to name)
                    previewName=null
                } catch(_:Exception){message("Cannot open the save picker. Try again.")}
            })
        }
    }
    fun convert(uris: List<Uri>) {
        if (uris.isEmpty() || busy || staged != null) return
        if (uris.size > 1 && (!kind.images || separate || kind.extension in setOf("jpg","png"))) {
            sources = ArrayList(uris.distinct().map { it.toString() })
            folderPicker.launch(null)
            return
        }
        busy = true
        job = scope.launch {
            var temp: File? = null
            try {
                val type = kind
                logAllowed=context.canLogConversion()
                val file = File.createTempFile("convert-", "." + type.extension, context.cacheDir)
                temp = file
                // The Office engine expects to create its output itself.
                file.delete()
                val meta=if(uris.size==1)FileAccess(context).meta(uris.first()) else null
                estimate=planningSize(meta?.size,type.extension)?.let{r->
                    val a=android.text.format.Formatter.formatShortFileSize(context,r.first)
                    val b=android.text.format.Formatter.formatShortFileSize(context,r.last)
                    "Rough estimate · $a – $b. Actual size may vary."
                }.orEmpty()
                val name = if (meta!=null) DocumentKind.safeName(meta.displayName)
                    .substringBeforeLast('.').take(90) else "Images"
                kind.convert(context,tabs,uris,file,photoOptions().copy(progress={progress=it}),options)
                ensureActive()
                check(file.length() > 0) { "No output was produced." }
                sources = ArrayList(uris.map { it.toString() })
                staged = file.name
                val outputName="$name.${type.extension}"
                if(defaults.getBoolean("previewCopy",false))previewName=outputName
                else save.launch(type.mime to outputName)
                temp = null
            } catch (e: TimeoutCancellationException) {
                message("This file took too long to open. Open it first and try Export a copy.")
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { message(e.message ?: "Could not convert the file.") }
            finally {
                progress = ""
                estimate = ""
                if (temp != null) { staged = null; temp.delete() }
                busy = false
                job = null
            }
        }
    }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { photos ->
        if(kind.extension in setOf("jpg","png"))convert(photos)
        else if (photos.isNotEmpty() && (photos.size>1 || kind==Conversion.IMAGE_PDF)) {
            sources = ArrayList(photos.distinct().map { it.toString() })
            review = true
        } else convert(photos)
    }
    if (review) PhotoOrder(sources,kind==Conversion.IMAGE_PDF,separate,photoOptions(),{review=false}) { ordered,split,options ->
        review = false
        separate = split
        if (kind == Conversion.IMAGE_PDF) defaults.edit().putString("paper",options.paper.name)
            .putInt("margin",options.margin).putInt("quality",options.quality).apply()
        convert(ordered)
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { files ->
        convert(files)
    }
    if(setup) {
        val csv=kind==Conversion.CSV_EXCEL
        AlertDialog(onDismissRequest={setup=false},title={Text(kind.label)},text={
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if(csv){
                    Text("Values stay as text, including leading zeros.")
                    TextButton(onClick={
                        val enc=listOf("","UTF-8","UTF-16LE","UTF-16BE","windows-1252","ISO-8859-1")
                        options=options.copy(encoding=enc[(enc.indexOf(options.encoding)+1)%enc.size])
                    }){Text("Encoding · "+options.encoding.ifEmpty{"Automatic"})}
                    val delimiters=listOf("",";",",","\t","|")
                    val index=delimiters.indexOf(options.separator)
                    TextButton(onClick={options=options.copy(separator=delimiters[(index+1)%delimiters.size])}){
                        Text("Separator · "+listOf("Automatic","Semicolon","Comma","Tab","Pipe")[index])
                    }
                    TextButton(onClick={options=options.copy(dateOrder=when(options.dateOrder){""->"DMY";"DMY"->"MDY";else->""})}){
                        Text("Dates · "+options.dateOrder.ifEmpty{"Keep unchanged"})
                    }
                    if(options.dateOrder.isNotEmpty())OutlinedTextField(options.dateColumns,{options=options.copy(dateColumns=it.take(120))},
                        label={Text("Date columns e.g. 2,4")},supportingText={Text("Convert valid dates with a four-digit year to YYYY-MM-DD.")})
                } else {
                    Text("Leave blank to estimate columns or enter vertical boundaries as percentages from the left. Applies to all pages.")
                    OutlinedTextField(options.boundaries,{options=options.copy(boundaries=it.take(200))},label={Text("Column edges e.g. 20,65,80")})
                }
            }
        },confirmButton={TextButton(enabled=runCatching { options.edges();options.dates() }.isSuccess,onClick={
            setup=false
            if(csv)filePicker.launch(arrayOf("text/*","application/vnd.ms-excel","application/octet-stream"))
            else if(kind.images)imagePicker.launch(arrayOf("image/*"))
            else filePicker.launch(arrayOf("application/pdf","application/x-pdf"))
        }){Text("Choose files")}},dismissButton={TextButton(onClick={setup=false}){Text("Cancel")}})
    }
    if (show) ConversionPages(
        close = dismiss,
        office = { source ->
            kind = Conversion.OFFICE_PDF
            options = TableImport()
            dismiss()
            filePicker.launch(source.mimeTypes.toTypedArray())
        },
        onHome = onHome,
        onOpen = onOpen,
        onTools = onTools,
        onNew = onNew,
    ) { option ->
                        kind = option
                        options=TableImport()
                        dismiss()
                        when (option) {
                            Conversion.EPUB_PDF -> filePicker.launch(arrayOf("application/epub+zip","application/zip","application/octet-stream"))
                            Conversion.JSON_EXCEL -> filePicker.launch(arrayOf("application/json","text/*","application/octet-stream"))
                            Conversion.XLSX_WORD -> filePicker.launch(arrayOf(NewFileType.SHEET_XLSX.mimeType,"application/octet-stream"))
                            Conversion.PPT_WORD -> filePicker.launch(arrayOf(NewFileType.SLIDES_PPTX.mimeType,"application/octet-stream"))
                            Conversion.OFFICE_DOCX -> filePicker.launch(DocumentKind.WORD.mimeTypes.toTypedArray())
                            Conversion.OFFICE_XLSX -> filePicker.launch(DocumentKind.SPREADSHEET.mimeTypes.toTypedArray())
                            Conversion.OFFICE_PPTX -> filePicker.launch(DocumentKind.PRESENTATION.mimeTypes.toTypedArray())
                            Conversion.WORD_SLIDES,Conversion.WORD_EXCEL -> filePicker.launch(arrayOf("application/vnd.openxmlformats-officedocument.wordprocessingml.document","application/octet-stream"))
                            Conversion.OFFICE_PDF -> filePicker.launch(DocumentKind.entries
                                .filter { it.engine == DocumentKind.Engine.OFFICE }.flatMap { it.mimeTypes }.distinct().toTypedArray())
                            Conversion.PDF_WORD, Conversion.PDF_TEXT, Conversion.PDF_VISUAL_WORD, Conversion.PDF_SLIDES ->
                                filePicker.launch(arrayOf("application/pdf", "application/x-pdf"))
                            Conversion.CSV_EXCEL, Conversion.PDF_EXCEL, Conversion.PDF_GRID, Conversion.PDF_CSV, Conversion.IMAGE_EXCEL -> setup=true
                            Conversion.MARKDOWN_SLIDES, Conversion.MARKDOWN_WORD, Conversion.TEXT_WORD, Conversion.TEXT_PDF, Conversion.MARKDOWN_PDF -> filePicker.launch(arrayOf("text/*","application/octet-stream"))
                            else -> imagePicker.launch(arrayOf("image/*"))
                        }
    }
    if (busy) AlertDialog(
        onDismissRequest = {},
        icon = {
            if (batchCount > 0) {
                CircularProgressIndicator(progress = { (saved + failures.size).toFloat() / batchCount.coerceAtLeast(1) })
            } else if (feedbackMotionEnabled()) {
                CircularProgressIndicator()
            }
        },
        title = { Text(if (job == null) "Saving and verifying…" else "Converting…") },
        text = {
            Column {
                if(estimate.isNotBlank())Text(estimate,style=MaterialTheme.typography.bodySmall)
                if (progress.isNotBlank()) Text(progress, Modifier.padding(bottom = 12.dp))
                if (batchCount > 0) {
                    Text("$saved verified · ${failures.size} failed · $batchCount total",style=MaterialTheme.typography.bodySmall)
                } else if (progress.isBlank()) {
                    Text(kind.label,style=MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = { job?.let { TextButton(onClick = { it.cancel() }) { Text("Cancel") } } }
    )
    summary?.let { result ->
        val selected=remember(result){mutableStateListOf<Uri>().apply { addAll(failures.map{it.uri}) }}
        AlertDialog(
            onDismissRequest = { summary = null },
            icon = if(complete) ({DrawCheck(Modifier.size(40.dp))}) else null,
            title = { Text(result) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (complete) Text("Completed copies are in the selected folder.")
                    failures.forEach { failure->
                        Row(verticalAlignment=Alignment.CenterVertically){
                            Checkbox(failure.uri in selected,onCheckedChange={checked->if(checked)selected.add(failure.uri) else selected.remove(failure.uri)})
                            Text(failure.message,Modifier.padding(vertical=5.dp))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { summary = null }) { Text("Done") } },
            dismissButton = {
                if (failures.isNotEmpty()) TextButton(enabled=selected.isNotEmpty(),onClick = {
                    sources = ArrayList(selected.map { it.toString() })
                    summary = null
                    folderPicker.launch(null)
                }) { Text("Retry selected") }
            }
        )
    }
}
