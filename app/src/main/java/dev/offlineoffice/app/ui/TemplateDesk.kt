// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.offlineoffice.app.CreateTypedDocument
import dev.offlineoffice.app.OfficeApp
import dev.offlineoffice.app.doc.*
import dev.offlineoffice.app.tabs.OpenOrigin
import dev.offlineoffice.app.text.TextCodec
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream
import java.io.File

private val letters = linkedMapOf(
    "Letterhead" to "COMPANY NAME\nAddress · Phone · Email\n\nDate\nAddressee\n\nSubject\n\nMessage\n\nRegards,\nName and title",
    "Meeting minutes" to "MEETING MINUTES\nDate · Venue · Chair\nAttendees\n\nAGENDA\n1. Topic\n\nDECISIONS\n\nACTIONS\nTask · Owner · Due date\n\nNext meeting",
    "Résumé" to "YOUR NAME\nRole · City · Email · Phone\n\nPROFILE\nSummarize your strengths in two lines.\n\nEXPERIENCE\nRole • Organization • Dates\n• Result and measurable impact\n• Key responsibility\n\nEDUCATION\nQualification • Institution • Year\n\nSKILLS\nLanguages • Tools • Certifications",
    "Letter" to "Sender name\nAddress · Phone · Email\n\nDate\nRecipient name\nRecipient address\n\nSubject · \n\nDear recipient,\n\nWrite your message here.\n\nRegards,\nSender name",
    "Invoice" to "INVOICE\nCompany name · Address · Contact\nInvoice no.\tDate\tDue date\n\nBILL TO\nCustomer name and address\n\nDESCRIPTION\tQTY\tRATE\tAMOUNT\nItem or service\t1\t0.00\t0.00\n\nSubtotal\t0.00\nTax\t0.00\nTotal due\t0.00\n\nPayment details\nThank you for your business.",
    "Quotation" to "QUOTATION\nCompany · Address · Contact\nQuote no.\tDate\tValid until\n\nPREPARED FOR\nName · Organization\n\nSCOPE\nDescribe the work and deliverables.\n\nDESCRIPTION\tQTY\tRATE\tAMOUNT\nService\t1\t0.00\t0.00\n\nEstimated total\t0.00\n\nTimelines and terms\nAccepted by\tDate",
    "Cover letter" to "YOUR NAME\nCity · Phone · Email\n\nDate\nHiring manager · Company\n\nApplication for [role]\n\nDear hiring manager,\n\nExplain your interest in the team.\n\nDescribe a relevant accomplishment.\n\nThank you for considering my application.\n\nSincerely,\nYour name"
)

@Composable
fun TemplateDesk(close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val app = context.applicationContext as OfficeApp
    var merge by remember { mutableStateOf<LetterMerge?>(null) }
    var input by rememberSaveable { mutableStateOf<String?>(null) }
    var body by rememberSaveable { mutableStateOf("") }
    var stage by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }

    var selection by remember { mutableStateOf("") }
    var personal by remember { mutableStateOf(false) }
    var entry by remember { mutableStateOf(false) }
    val prefs=remember { context.getSharedPreferences("letterTemplates",android.content.Context.MODE_PRIVATE) }
    var names by remember { mutableStateOf(prefs.all.keys.sorted()) }
    var name by remember { mutableStateOf("") }
    var draft by remember { mutableStateOf("") }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()){ tree->
        val data=merge
        if(tree!=null && data!=null) scope.launch {
            busy=true
            var count=0
            try {
                data.select(selection).pdfCopies(context,tree,body) { count=it;note="Saved $it PDFs" }
                note="Completed · $count PDFs"
            } catch(e:CancellationException){throw e}
            catch(e:Exception){note="Saved $count PDFs. ${e.message}"}
            finally{busy=false}
        }
    }
    val create = rememberLauncherForActivityResult(CreateTypedDocument()) { uri ->
        val output = stage?.let { File(context.cacheDir,File(it).name) } ?: return@rememberLauncherForActivityResult
        stage = null
        if (uri == null) output.delete()
        else scope.launch {
            busy = true
            try {
                require(uri.toString() != input && app.tabs.tabs.value.none { it.uri == uri.toString() }) { "Choose a new file." }
                require(output.length() > 0) { "Please create the template again." }
                FileAccess(context).safeWrite(uri,output)
                    savedFile(context)
                app.tabs.open(uri,OpenOrigin.PICKER,NewFileType.mimeTypeFor(output.name))
                close()
            } catch(e: CancellationException) { throw e }
            catch(e: Exception) { note = e.message ?: "Could not save and open the copy." }
            finally { output.delete(); busy = false }
        }
    }
    fun start(title: String, type: NewFileType, write: suspend (File) -> Unit) {
        if (busy || stage != null) return
        busy = true
        scope.launch {
            var file: File? = null
            try {
                val temp = File.createTempFile("template-",".${type.extension}",context.cacheDir)
                file = temp
                withContext(Dispatchers.IO) { write(temp) }
                stage = temp.name
                create.launch(type.mimeType to "$title.${type.extension}")
                file = null
            } catch(e: CancellationException) { throw e }
            catch(e: Exception) { note = e.message ?: "Cannot create this template." }
            finally { if (file != null) { file.delete(); stage=null }; busy=false }
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            busy = true
            note = null
            try {
                val data = withContext(Dispatchers.IO) {
                    val bytes = ByteArrayOutputStream()
                    checkNotNull(context.contentResolver.openInputStream(uri)).use { stream ->
                        val buffer = ByteArray(8192)
                        while (true) {
                            val n = stream.read(buffer)
                            if (n<0) break
                            require(bytes.size()+n <= 512*1024) { "Choose up to 512 KiB." }
                            bytes.write(buffer,0,n)
                        }
                    }
                    val decoded = TextCodec.decode(bytes.toByteArray())
                    require(!decoded.lossy) { "Cannot read this text encoding." }
                    LetterMerge.parse(decoded.text)
                }
                input = uri.toString()
                selection=""
                merge = data
                if (body.isBlank()) body = "Dear {{${data.keys.first()}}},\n\nYour message here.\n\nRegards,\nYour name"
            } catch(e: CancellationException) { throw e }
            catch(e: Exception) { note = e.message ?: "Cannot read that table." }
            finally { busy=false }
        }
    }
    var existing by remember { mutableStateOf<RowBook?>(null) }
    val selectBook=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null)scope.launch{
            busy=true
            note=null
            try{
                existing=withContext(Dispatchers.IO){checkNotNull(context.contentResolver.openInputStream(uri)).use{RowBook(it)}}
                input=uri.toString()
            }catch(e:Exception){note=e.message?:"Cannot read workbook"}
            finally{busy=false}
        }
    }
    existing?.let{book->
        ExistingRows(book,busy,note,{existing=null;note=null}){edits->
            start("Edited rows",NewFileType.SHEET_XLSX){book.write(it,edits)}
        }
        return
    }
    if (entry) {
        SheetForm(busy,note,{entry=false}) { rows ->
            start("Records",NewFileType.SHEET_XLSX){ file->exportWorkbook(file,1){rows} }
        }
        return
    }
    AlertDialog(
        onDismissRequest = { if (!busy) close() },
        title = { Text("Templates") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                note?.let { Text(it,color=MaterialTheme.colorScheme.error) }
                val data = merge
                if (data == null) {
                    Text("Create an editable copy and personalize it.",style=MaterialTheme.typography.bodyMedium)
                    TextButton(enabled=!busy,onClick={selectBook.launch(arrayOf(NewFileType.SHEET_XLSX.mimeType))}){Text("Edit existing rows · XLSX copy")}
                    TextButton(enabled=!busy,onClick={entry=true}){Text("Row entry form · Excel")}
                    TextButton(enabled=!busy,onClick={personal=!personal}){Text("My templates · Word")}
                    if(personal){
                        Text("Saved privately on this device. Use a new name for each template.")
                        names.forEach { key ->
                            Row {
                                TextButton(enabled=!busy,onClick={draft=prefs.getString(key,"").orEmpty();name=key},modifier=Modifier.weight(1f)){Text(key)}
                                TextButton(enabled=!busy,onClick={prefs.edit().remove(key).apply();names=names-key}){Text("Remove")}
                            }
                        }
                        OutlinedTextField(name,{name=it.take(60)},label={Text("Name")},singleLine=true)
                        OutlinedTextField(draft,{draft=it.take(15000)},label={Text("Template text")},minLines=3,maxLines=8)
                        TextButton(enabled=!busy && name.isNotBlank() && draft.isNotBlank() && name.trim() !in names && names.size<30,onClick={
                            prefs.edit().putString(name.trim(),draft).apply()
                            names=prefs.all.keys.sorted()
                        }){Text("Save template")}
                        TextButton(enabled=!busy && draft.isNotBlank(),onClick={
                            val text=draft
                            start(DocumentKind.safeName(name.ifBlank{"Letter"}),NewFileType.WORD_DOCX){writeTextDocument(it,listOf(text))}
                        }){Text("Create Word copy")}
                    }
                    letters.forEach { (name, text) ->
                        TextButton(enabled=!busy,onClick={ start(name,NewFileType.WORD_DOCX) { writeTextDocument(it,listOf(text)) } }) {
                            Text("$name · Word")
                        }
                    }
                    TextButton(enabled=!busy,onClick={ start("Expenses",NewFileType.SHEET_XLSX) { file ->
                        exportWorkbook(file,1) { listOf(listOf("Date","Merchant","Category","Payment","Amount","Currency","Notes")) }
                    } }) { Text("Expense log · Excel") }
                    HorizontalDivider()
                    Text("Mail merge",Modifier.padding(top=12.dp),style=MaterialTheme.typography.titleMedium)
                    Text("Select a CSV with column names. Create one Word document with a new page for each record.",style=MaterialTheme.typography.bodyMedium)
                } else {
                    Text("${data.records.size} letters · use {{column}} fields")
                    Text(data.keys.joinToString("  ") { "{{$it}}" },style=MaterialTheme.typography.bodySmall)
                    OutlinedTextField(value=body,onValueChange={body=it.take(20000)},label={Text("Letter")},minLines=4,maxLines=10)
                    OutlinedTextField(selection,{selection=it.take(1000)},enabled=!busy,label={Text("Rows · blank for all or 1,3-5")})
                    val first = remember(data,body,selection) { runCatching { data.select(selection).letters(body,true).first() } }
                    Text("First record",Modifier.padding(top=12.dp),style=MaterialTheme.typography.titleSmall)
                    Text(first.getOrNull()?.take(1500) ?: first.exceptionOrNull()?.message.orEmpty(),style=MaterialTheme.typography.bodyMedium)
                    Button(enabled=!busy && first.isSuccess,onClick={ start("Letters",NewFileType.WORD_DOCX) {
                        writeTextDocument(it,data.select(selection).letters(body))
                    } }) { Text("Create Word file") }
                    TextButton(enabled=!busy && first.isSuccess,onClick={folder.launch(null)}){ Text("One PDF per selected row") }
                }
                TextButton(enabled=!busy,onClick={pick.launch(arrayOf("text/*","application/vnd.ms-excel","application/octet-stream"))}) { Text("Choose CSV") }
            }
        },
        confirmButton={TextButton(enabled=!busy,onClick=close){Text("Close")}}
    )
}
