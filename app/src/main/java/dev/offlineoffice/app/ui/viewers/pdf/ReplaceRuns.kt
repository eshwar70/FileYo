// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui.viewers.pdf

import android.os.ParcelFileDescriptor
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.offlineoffice.app.session.PdfSession
import dev.offlineoffice.app.session.scanWords
import dev.offlineoffice.app.session.changeWord
import dev.offlineoffice.pdf.FormField
import java.util.UUID
import dev.offlineoffice.app.ui.savedFile
import dev.offlineoffice.pdf.PdfDocument
import dev.offlineoffice.pdf.PdfTextRun
import java.io.File
import kotlinx.coroutines.*

internal data class RunChange(val run:PdfTextRun,val after:String,val field:FormField?=null)
internal data class ReplacementPlan(val revision:Int,val changes:List<RunChange>)

internal fun planChange(run:PdfTextRun,from:String,to:String): RunChange? {
    require(from.isNotBlank() && to.isNotBlank() && from!=to && from.length<=128 && to.length<=128)
    if(run.id<0 || !run.text.contains(from))return null
    require(run.text.length<=2048 && !to.any { it.isISOControl() }){"Choose a shorter replacement without line breaks."}
    val value=run.text.replace(from,to)
    require(value.length<=2048){"This replacement makes a line too long."}
    return RunChange(run,value)
}

internal fun fieldChange(field:FormField,from:String,to:String):RunChange? {
    if(field.type!=FormField.Type.TEXT || field.password || field.readOnly || field.multiline) return null
    val proxy=PdfTextRun(field.page,field.annotIndex,field.rect,400,false,field.value)
    return planChange(proxy,from,to)?.copy(field=field)
}

private suspend fun prepareChanges(session:PdfSession,from:String,to:String,forms:Boolean,scans:Boolean,status:(String)->Unit):ReplacementPlan {
    require(!session.prefersSaveAsNew && session.marks.value.isEmpty()){"Use an unsigned, unprotected file with no pending marks."}
    val revision=session.revision.value
    val changes=mutableListOf<RunChange>()
    val count=session.pageSizes.size
    require(count in 1..200 && session.sourceBytes <= 64L*1024*1024){"Choose a PDF up to 200 pages and 64 MiB."}
    for (index in 0 until count) {
        currentCoroutineContext().ensureActive()
        status("Searching page ${index+1} of $count…")
        val native=session.editableText(index)
        if(forms) withContext(Dispatchers.Main.immediate){ session.fields(index) }.forEach { field ->
            fieldChange(field,from,to)?.let{changes.add(it)}
            require(changes.size<=100){"Over 100 matches. Narrow the search."}
        }
        if(scans) {
            session.scanWords(index,native).forEach { run ->
                planChange(run.copy(id=0),from,to)?.let {
                    require(changes.count{ c-> c.run.id<0 }<10 && changes.size<100){"Limit 10 scanned words and 100 total changes."}
                    changes.add(it.copy(run=run))
                }
            }
        }
        native.forEach { run ->
            planChange(run,from,to)?.let {
                require(changes.size<100){"Over 100 matching text areas. Narrow the search."}
                changes.add(it)
            }
        }
    }
    check(session.revision.value==revision){"The document changed. Search again."}
    require(changes.isNotEmpty()){"No matching editable text. Try a shorter, case-sensitive phrase."}
    return ReplacementPlan(revision,changes)
}

private fun openCopy(file:File)=ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY).use { PdfDocument.open(it) }

/** A failed edit always abandons the private copy. Never apply a partial batch to the live session. */
internal suspend fun replaceCopy(session:PdfSession,folder:File,plan:ReplacementPlan,status:(String)->Unit):File {
    fun current()=check(session.revision.value==plan.revision && !session.prefersSaveAsNew && session.marks.value.isEmpty()){
        "Document changed. Close this dialog and search again."
    }
    current()
    check(folder.usableSpace > session.sourceBytes*3 + 32L*1024*1024){"Not enough free space for a copy."}
    val source=File(folder,"source.pdf")
    val result=File(folder,"changed.pdf")
    session.writeTo(source)
    current()
    val scanned=plan.changes.filter { it.run.id<0 }
    val forms=plan.changes.filter { it.field!=null }
    val grouped=plan.changes.filter { it.run.id>=0 && it.field==null }.groupBy { it.run.page }
    val edited=if(scanned.isEmpty())result else File(folder,"typed.pdf")
    val expected=mutableMapOf<Int,List<String>>()
    openCopy(source).use { pdf ->
        for ((page,changes) in grouped) {
            status("Replacing on page ${page+1}…")
            val runs=pdf.editableText(page)
            val replacements=changes.associateBy{it.run}
            check(runs.count { replacements.containsKey(it) } == changes.size){"The layout changed. No copy saved."}
            expected[page]=runs.map { replacements[it]?.after ?: it.text }
            // Work backwards so removing a fragment cannot shift a pending object's index.
            for(change in changes.sortedByDescending { it.run.id }) {
                currentCoroutineContext().ensureActive()
                check(pdf.replaceText(change.run,change.after)) {
                    "The font or layout on page ${page+1} rejected this change. No copy saved."
                }
            }
        }
        for(change in forms){
            val field=checkNotNull(change.field)
            check(pdf.formFields(field.page).any { it==field } && pdf.setText(field,change.after)){
                "A field changed or rejected the replacement. No copy saved."
            }
        }
        pdf.saveTo(edited,false)
    }
    val recognized=mutableMapOf<Int,List<String>>()
    if(scanned.isNotEmpty()) {
        val temp=PdfSession(UUID.randomUUID().toString())
        try {
            temp.load(edited,null)
            for ((page,words) in scanned.groupBy { it.run.page }) {
                val before=temp.editableText(page).map{it.text}
                check(expected[page]==null || expected[page]==before){"Text verification failed."}
                val size=session.pageSizes[page]
                check(size==temp.pageSizes[page])
                words.forEachIndexed { i, change ->
                    currentCoroutineContext().ensureActive()
                    status("Editing scanned word on page ${page+1}…")
                    val b=change.run.rect
                    check(words.take(i).none {
                        val a=it.run.rect
                        a.right>b.left && a.left<b.right && a.top<b.bottom && a.bottom>b.top
                    }){"Overlapping OCR regions. Edit words individually."}
                    check(folder.usableSpace>edited.length()*3 + 32L*1024*1024){"Not enough temporary space."}
                    check(temp.changeWord(change.run,change.after,temp.revision.value)){"Scan edit failed. No copy saved."}
                }
                recognized[page]=before+words.map { it.after }
            }
            temp.writeTo(result)
        } finally { withContext(NonCancellable){temp.close()} }
    }
    status("Reopening and checking text…")
    openCopy(result).use { pdf ->
        check(pdf.pageCount==session.pageSizes.size)
        for(change in forms){
            val field=checkNotNull(change.field)
            check(pdf.formFields(field.page).any { it.annotIndex==field.annotIndex && it.name==field.name && it.value==change.after }){
                "Form verification failed. No copy saved."
            }
        }
        for ((page,lines) in recognized){
            check(pdf.editableText(page).map { it.text }.sorted()==lines.sorted()){"Scan verification failed. No copy saved."}
        }
        for ((page,lines) in expected.filterKeys { it !in recognized }) {
            currentCoroutineContext().ensureActive()
            check(pdf.editableText(page).map { it.text }==lines) {
                "Could not verify every text area on page ${page+1}. No copy saved."
            }
        }
    }
    current()
    return result
}

@Composable
internal fun ReplaceRunsDialog(state:PdfViewerState,close:()->Unit) {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var forms by remember { mutableStateOf(false) }
    var scans by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf(state.searchQuery.take(128)) }
    var replacement by remember { mutableStateOf("") }
    var plan by remember { mutableStateOf<ReplacementPlan?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    fun run() {
        val staged=plan
        status="Preparing…"
        error=null
        scope.launch {
            try {
                if(staged==null) {
                    plan=withContext(Dispatchers.Default) { prepareChanges(state.session,query,replacement,forms,scans){status=it} }
                } else {
                    withContext(Dispatchers.IO) {
                        val dir=java.nio.file.Files.createTempDirectory(context.cacheDir.toPath(),"replace-").toFile()
                        try {
                            val result=replaceCopy(state.session,dir,staged){status=it}
                            currentCoroutineContext().ensureActive()
                            publishPdf(context,result,"Replaced.pdf")
                        } finally { dir.deleteRecursively() }
                    }
                    savedFile(context)
                    state.showMessage("Copy saved in Downloads/FileYo")
                    close()
                }
            } catch(e:CancellationException) { throw e }
            catch(e:Exception) { error=e.message ?: "Could not prepare a verified copy." }
            finally { status=null }
        }
    }
    AlertDialog(onDismissRequest={if(status==null) close()},title={Text("Find and replace")},
        text={ Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
            val edits=plan?.changes
            when {
                status!=null -> { Text(status.orEmpty()); LinearProgressIndicator(Modifier.fillMaxWidth()) }
                edits==null -> {
                    Text("Case-sensitive. Review every change before saving.",style=MaterialTheme.typography.bodySmall)
                    Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
                        Checkbox(forms,{forms=it})
                        Text("Single-line text fields")
                    }
                    Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
                        Checkbox(scans,{scans=it})
                        Text("Scan words · offline OCR (up to 10)")
                    }
                    OutlinedTextField(query,{ query=it.take(128);error=null },singleLine=true,label={Text("Find")})
                    OutlinedTextField(replacement,{replacement=it.take(128);error=null},singleLine=true,label={Text("Replace with")})
                }
                else -> {
                    Text("${edits.size} text areas · new copy in Downloads/FileYo. Longer text may look narrow.")
                    LazyColumn(Modifier.weight(1f,fill=false)) {
                        items(edits.size) { i ->
                            val edit=edits[i]
                            val kind=when { edit.field!=null ->"Field";edit.run.id<0 ->"Scan";else -> "Text" }
                            Text("$kind · page ${edit.run.page+1}",style=MaterialTheme.typography.labelMedium,modifier=Modifier.padding(top=10.dp))
                            Text(edit.run.text,style=MaterialTheme.typography.bodySmall)
                            Text(edit.after,color=MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
            error?.let { Text(it,color=MaterialTheme.colorScheme.error) }
        } },
        confirmButton={TextButton(onClick={run()},enabled=status==null && query.isNotBlank() && replacement.isNotBlank() && replacement!=query){
            Text(if(plan==null)"Review" else "Save copy")
        }},
        dismissButton={TextButton(onClick={ if(plan==null) close() else {plan=null;error=null} },enabled=status==null){
            Text(if(plan==null)"Cancel" else "Back")
        }})
}
