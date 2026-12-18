// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui.viewers.text

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import dev.offlineoffice.app.CreateTypedDocument
import dev.offlineoffice.app.doc.FileAccess
import dev.offlineoffice.app.doc.NewFileType
import dev.offlineoffice.app.doc.writeTextDocument
import dev.offlineoffice.app.session.TextSession
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun TextExports(session: TextSession, menu: @Composable (() -> Unit, () -> Unit) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by rememberSaveable(session.tabId) { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var show by remember { mutableStateOf(false) }
    fun feedback(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    val picker = rememberLauncherForActivityResult(CreateTypedDocument()) { uri ->
        val file = pending?.let { File(context.cacheDir, it) }
        pending = null
        if (file != null) scope.launch {
            busy = true
            try {
                if (uri != null) {
                    FileAccess(context).safeWrite(uri, file)
                    dev.offlineoffice.app.ui.savedFile(context)
                    feedback("Saved a copy")
                }
            } catch (_: Exception) {
                feedback("Could not verify the copy. Try another location.")
            } finally {
                file.delete()
                busy = false
            }
        }
    }
    fun stage(type: NewFileType, name: String, write: (File) -> Unit) {
        if (busy || pending != null) return
        busy = true
        scope.launch {
            var file: File? = null
            try {
                val tmp = File.createTempFile("text-export-", "." + type.extension, context.cacheDir)
                file = tmp
                withContext(Dispatchers.IO) { write(tmp) }
                pending = tmp.name
                picker.launch(type.mimeType to name)
                file = null
            } catch (e: Exception) {
                pending = null
                feedback(e.message ?: "Could not export the text.")
            } finally {
                file?.delete()
                busy = false
            }
        }
    }
    menu({
        val text = session.state.text.toString()
        stage(NewFileType.WORD_DOCX, "Text.docx") { writeTextDocument(it, listOf(text)) }
    }, { show = true })
    val index = session.index
    if (show && index != null) {
        var start by remember { mutableStateOf("1") }
        var end by remember { mutableStateOf(minOf(100, index.lineCount).toString()) }
        val first = start.toIntOrNull() ?: 0
        val last = end.toIntOrNull() ?: 0
        AlertDialog(
            onDismissRequest = { show = false },
            title = { Text("Save lines as editable text") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("Choose lines 1–${index.lineCount} in the loaded view. Saves up to 2 MiB of UTF-8 text. Open the copy to edit it.")
                    OutlinedTextField(start, { start = it.filter(Char::isDigit).take(9) }, label = { Text("First line") },
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    OutlinedTextField(end, { end = it.filter(Char::isDigit).take(9) }, label = { Text("Last line") },
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                }
            },
            confirmButton = {
                TextButton(enabled = first in 1..index.lineCount && last in first..index.lineCount, onClick = {
                    show = false
                    stage(NewFileType.TEXT_TXT, "Lines-$first-$last.txt") { it.writeText(index.excerpt(first, last)) }
                }) { Text("Save a copy") }
            },
            dismissButton = { TextButton(onClick = { show = false }) { Text("Cancel") } },
        )
    }
    if (busy) AlertDialog(onDismissRequest = {}, title = { Text("Preparing copy…") },
        text = { LinearProgressIndicator() }, confirmButton = {})
}
