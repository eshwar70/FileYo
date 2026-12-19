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
import kotlinx.coroutines.*
import java.io.File
@Composable
internal fun WorkbookRows(close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val app = context.applicationContext as OfficeApp
    var input by rememberSaveable { mutableStateOf<String?>(null) }
    var stage by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }

    var entry by remember { mutableStateOf(false) }
    val create = rememberLauncherForActivityResult(CreateTypedDocument()) { uri ->
        val output = stage?.let { File(context.cacheDir,File(it).name) } ?: return@rememberLauncherForActivityResult
        stage = null
        if (uri == null) output.delete()
        else scope.launch {
            busy = true
            try {
                require(uri.toString() != input && app.tabs.tabs.value.none { it.uri == uri.toString() }) { "Choose a new file." }
                require(output.length() > 0) { "Please create the workbook again." }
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
            catch(e: Exception) { note = e.message ?: "Cannot create this workbook." }
            finally { if (file != null) { file.delete(); stage=null }; busy=false }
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
    AlertDialog(onDismissRequest={if(!busy)close()},title={Text("Excel rows")},text={
        Column(Modifier.verticalScroll(rememberScrollState())) {
            TextButton(enabled=!busy,onClick={selectBook.launch(arrayOf(NewFileType.SHEET_XLSX.mimeType))}){
                Text("Edit existing rows")
            }
            TextButton(enabled=!busy,onClick={entry=true}){Text("New row entry form")}
            if(busy)LinearProgressIndicator()
            note?.let{Text(it)}
        }
    },confirmButton={TextButton(close,enabled=!busy){Text("Close")}})
}
