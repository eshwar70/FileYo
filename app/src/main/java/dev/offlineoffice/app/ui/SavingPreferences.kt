// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.offlineoffice.app.CreateTypedDocument
import dev.offlineoffice.app.data.Settings
import dev.offlineoffice.app.data.VersionHistory
import dev.offlineoffice.app.doc.FileAccess
import dev.offlineoffice.app.doc.NewFileType
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun PreferenceSwitch(label: String, detail: String, enabled: Boolean, set: (Boolean) -> Unit) {
    ListItem(
        modifier = Modifier.toggleable(value = enabled, role = Role.Switch, onValueChange = set),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        headlineContent = { Text(label) },
        supportingContent = { Text(detail) },
        trailingContent = { Switch(checked = enabled, onCheckedChange = null) },
    )
}

@Composable
private fun SavingHairline() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
    )
}

@Composable
internal fun SavingPreferences(settings: Settings) {
    val history by settings.versionHistory.collectAsState()
    val seconds by settings.recoverySeconds.collectAsState()
    val timed by settings.timedText.collectAsState()
    var show by rememberSaveable { mutableStateOf(false) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = context.getSharedPreferences("settings", 0)
    var copies by remember{mutableIntStateOf(prefs.getInt("keepVersions",5))}
    PreferenceSwitch("Version history", "Keep previous versions before in-place saves, up to 100 MiB total. Turning off keeps existing versions.", history, settings::setVersionHistory)
    if(history){
        Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)) {
            Text(
                "Copies per file",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for(n in listOf(1,3,5,10)) FilterChip(copies==n,{copies=n;prefs.edit().putInt("keepVersions",n).apply()},{Text(n.toString())})
            }
        }
    }
    SavingHairline()
    val privateMode by settings.privateMode.collectAsState()
    PreferenceSwitch("Private session","Hide task previews and skip history, versions and recent copies for newly opened files. Open tabs and recovery drafts remain until you close them. Existing history stays.",privateMode,settings::setPrivateMode)
    Row(Modifier.padding(horizontal = 8.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = { show = true }) { Text("Saved versions") }
        TextButton(onClick = { confirmClear = true }) { Text("Clear saved versions") }
    }
    SavingHairline()
    PreferenceSwitch("Timed text auto-save", "Write active text, Markdown and CSV edits to eligible originals at the recovery interval. Independent of auto-save on close.", timed, settings::setTimedText)
    SavingHairline()
    ListItem(
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        headlineContent = { Text("Recovery interval") },
        supportingContent = {
            Column {
                Text("Refresh private recovery drafts while files have unsaved changes.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((value, label) in listOf(30 to "30 sec", 60 to "1 min", 300 to "5 min")) {
                        FilterChip(seconds == value, { settings.setRecoverySeconds(value) }, { Text(label) })
                    }
                }
            }
        },
    )
    if (show) VersionDialog { show = false }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Clear saved versions?") },
        text = { Text("All previous versions will be permanently deleted. Original files and recovery drafts are kept.") },
        confirmButton = {
            TextButton(onClick = {
                confirmClear = false
                scope.launch {
                    val dir = File(context.noBackupFilesDir, "versions")
                    val cleared = withContext(Dispatchers.IO) {
                        !dir.exists() || dir.deleteRecursively()
                    }
                    Toast.makeText(
                        context,
                        if (cleared) "Saved versions cleared" else "Could not clear saved versions",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }) { Text("Clear") }
        },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
    )
}

@Composable
private fun VersionDialog(close: () -> Unit) {
    val context = LocalContext.current
    val history = remember { VersionHistory(File(context.noBackupFilesDir, "versions")) }
    val scope = rememberCoroutineScope()
    var entries by remember { mutableStateOf<List<VersionHistory.Entry>?>(null) }
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    LaunchedEffect(history) { entries = withContext(Dispatchers.IO) { history.list() } }
    val export = rememberLauncherForActivityResult(CreateTypedDocument()) { uri ->
        val path = pending
        pending = null
        if (uri != null && path != null) {
            busy = true
            scope.launch {
                try {
                    val file = withContext(Dispatchers.IO) { history.list().find { it.file.path == path }?.file }
                    if (file != null) FileAccess(context).safeWrite(uri, file)
                    if(file!=null)savedFile(context)
                    Toast.makeText(context, if (file == null) "Version no longer available" else "Saved a copy", Toast.LENGTH_SHORT).show()
                } catch (_: Exception) {
                    Toast.makeText(context, "Could not verify the copy. Try another location.", Toast.LENGTH_LONG).show()
                } finally { busy = false }
            }
        }
    }
    AlertDialog(
        onDismissRequest = { if (!busy) close() },
        title = { Text("Saved versions") },
        text = {
            val saved = entries
            when {
                saved == null || busy -> LinearProgressIndicator()
                saved.isEmpty() -> Text("No previous versions yet. Turn on Version history and save changes to an existing file.")
                else -> LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(saved, key = { it.file.path }) { item ->
                        val name = item.file.name
                        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                            Text(name, style = MaterialTheme.typography.titleSmall)
                            Text(DateFormat.getDateTimeInstance().format(Date(item.timestamp)) + " · " + Formatter.formatShortFileSize(context, item.bytes))
                            TextButton(onClick = {
                                pending = item.file.path
                                export.launch(NewFileType.mimeTypeFor(name) to "Restored-$name")
                            }) { Text("Save a copy") }
                        }
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = close, enabled = !busy) { Text("Close") } },
        dismissButton = {
            if (!entries.isNullOrEmpty()) TextButton(onClick = { confirm = true }, enabled = !busy) { Text("Clear versions") }
        },
    )
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Clear all saved versions?") },
        text = { Text("Previous versions will be permanently deleted. Original files and recovery drafts are kept.") },
        confirmButton = {
            TextButton(onClick = {
                confirm = false
                busy = true
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) { history.clear() }
                        entries = emptyList()
                    } catch (_: Exception) {
                        entries = withContext(Dispatchers.IO) { history.list() }
                        Toast.makeText(context, "Some versions could not be removed.", Toast.LENGTH_LONG).show()
                    } finally { busy = false }
                }
            }) { Text("Clear") }
        },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
    )
}
