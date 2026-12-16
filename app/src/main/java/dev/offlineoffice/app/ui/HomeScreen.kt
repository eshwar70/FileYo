// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import android.net.Uri
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.offlineoffice.app.doc.DocumentKind
import dev.offlineoffice.app.doc.NewFile
import dev.offlineoffice.app.doc.NewFileType
import dev.offlineoffice.app.tabs.TabManager
import kotlinx.coroutines.launch

private data class Format(
    val label: String, val type: NewFileType, val kind: DocumentKind, val ink: Color, val tint: Color,
    val title: String, val asset: String,
) {
    fun starter() = NewFile("$title.${type.extension}", type.mimeType, "templates/$asset.${type.extension}")
}

private val formats = listOf(
    Format("Word", NewFileType.WORD_DOCX, DocumentKind.WORD, Color(0xff3165c2), Color(0xffe6efff), "Meeting notes", "meeting"),
    Format("Excel", NewFileType.SHEET_XLSX, DocumentKind.SPREADSHEET, Color(0xff107554), Color(0xffdff4e9), "Monthly budget", "budget"),
    Format("Slides", NewFileType.SLIDES_PPTX, DocumentKind.PRESENTATION, Color(0xffba511b), Color(0xffffebdc), "Project update", "project"),
    Format("PDF", NewFileType.PDF_A4, DocumentKind.PDF, Color(0xffbb3646), Color(0xffffe6e9), "Daily planner", "planner"),
)

@Composable
fun HomeScreen(
    tabs: TabManager, onOpen: () -> Unit, onCreate: (NewFile) -> Unit, onNew: () -> Unit,
    onDelete: (String, String, Long?) -> Unit, onConvert: () -> Unit, onSelectTab: (String) -> Unit, onMessage: (String) -> Unit,
) {
    val open by tabs.tabs.collectAsState()
    val recents by tabs.recents.collectAsState(emptyList())
    val closed by tabs.closedTabs.collectAsState(emptyList())
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var shelf by rememberSaveable { mutableIntStateOf(0) }
    val terms = remember(query) { query.split(Regex("\\s+")).filter { it.isNotEmpty() } }
    fun matches(name: String) = terms.all { name.contains(it, ignoreCase = true) }
    val history = recents.filter { matches(it.displayName) && (shelf != 1 || it.pinned) }
    val closedMatches = closed.filter { matches(it.displayName) }
    val active = open.filter { matches(it.displayName) }
    val hasHistory = open.isNotEmpty() || recents.isNotEmpty() || closed.isNotEmpty()
    val colors = MaterialTheme.colorScheme
    val dark = LocalDarkTheme.current
    fun reopen(name: String, action: suspend () -> TabManager.Reopened) {
        scope.launch {
            runCatching { action() }.onSuccess {
                when (it) {
                    TabManager.Reopened.ORIGINAL -> Unit
                    TabManager.Reopened.COPY -> onMessage("Opened a local copy. Choose where to save your changes.")
                    TabManager.Reopened.UNAVAILABLE -> onMessage("Use Open file to locate $name again.")
                }
            }.onFailure { onMessage("Couldn’t open $name. Check its location and permissions.") }
        }
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(Modifier.widthIn(max = 800.dp).fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
            item {
                Surface(onClick = onOpen, modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
                    shape = RoundedCornerShape(20.dp), color = Color(if (dark) 0xff125b4e else 0xff006654), contentColor = Color.White) {
                    Box {
                        Canvas(Modifier.matchParentSize()) {
                            for (r in 0..5) drawCircle(Color.White.copy(alpha = .10f), size.height * (.53f + r * .19f),
                                Offset(size.width - size.height * .86f, size.height * 1.34f), style = Stroke(1.3.dp.toPx()))
                        }
                        Row(Modifier.padding(horizontal = 20.dp, vertical = 21.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.FolderOpen, null, Modifier.size(31.dp))
                            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                                Text("Open file", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                                Text("Browse your device", style = MaterialTheme.typography.bodyMedium, color = Color(0xffc5eee1))
                            }
                            Icon(Icons.AutoMirrored.Outlined.ArrowForward, null)
                        }
                    }
                }
            }
            item {
                ConvertShortcut(onConvert) {
                    context.startActivity(android.content.Intent(context, dev.offlineoffice.app.scan.ScanActivity::class.java))
                }
                Row(Modifier.padding(start = 20.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Heading("Create new")
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onNew) { Text("All formats") }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    formats.forEach { f ->
                        Surface(onClick = { onCreate(NewFile.of(f.type)) }, modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(16.dp), color = if (dark) f.ink.copy(.28f) else f.tint) {
                            Column(Modifier.padding(vertical = 15.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(f.kind.icon, null, Modifier.size(30.dp), tint = if (dark) f.tint else f.ink)
                                Spacer(Modifier.height(8.dp))
                                Text(f.label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (dark) f.tint else f.ink)
                            }
                        }
                    }
                }
            }
            if (hasHistory) {
                item {
                    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp),
                        placeholder = { Text("Search files") }, leadingIcon = { Icon(Icons.Outlined.Search, null) },
                        trailingIcon = if (query.isNotEmpty()) ({
                            IconButton(onClick = { query = "" }) { Icon(Icons.Outlined.Clear, "Clear search") }
                        }) else null,
                        singleLine = true, shape = RoundedCornerShape(18.dp),
                        colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = colors.outlineVariant))
                }
                if (active.isNotEmpty()) {
                    item { Heading("Open tabs", Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) }
                    items(active, key = { "tab-" + it.id }) { tab ->
                        FileRow(tab.kind, tab.displayName, if (tab.dirty) "Unsaved changes" else "Open", { onSelectTab(tab.id) })
                    }
                }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(3) { index ->
                            FilterChip(shelf == index, { shelf = index }, { Text(listOf("Recent", "Starred", "Closed")[index]) },
                                shape = RoundedCornerShape(50))
                        }
                    }
                }
                if (shelf == 2) {
                    items(closedMatches, key = { "closed-" + it.id }) { tab ->
                        FileRow(tab.kind, tab.displayName, "Closed " + DateUtils.getRelativeTimeSpanString(tab.closedAt ?: 0), {
                            reopen(tab.displayName) { tabs.reopen(tab) }
                        })
                    }
                } else {
                    items(history, key = { "recent-" + it.uri }) { file ->
                        val size = file.size?.let { Formatter.formatShortFileSize(context, it) + " · " }.orEmpty()
                        val status = if (file.reopenable) "" else if (tabs.hasRecentCopy(file.uri)) " · Local copy" else " · Locate file"
                        FileRow(file.kind, file.displayName, size + DateUtils.getRelativeTimeSpanString(file.lastOpenedAt) + status,
                            { reopen(file.displayName) { tabs.openRecent(Uri.parse(file.uri), file.mimeType) } }) {
                            var menu by remember(file.uri) { mutableStateOf(false) }
                            Row {
                                IconButton(onClick = { tabs.pin(file.uri, !file.pinned) }) {
                                    if (file.pinned) Icon(Icons.Filled.Star, "Remove star", tint = colors.primary)
                                    else Icon(Icons.Outlined.StarOutline, "Star file", tint = colors.outline)
                                }
                                Box {
                                    IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "Actions for ${file.displayName}") }
                                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                        DropdownMenuItem(text = { Text("Remove from recent files") }, onClick = {
                                            menu = false
                                            tabs.forgetRecent(file.uri)
                                        })
                                        DropdownMenuItem(
                                            text = { Text("Delete file", color = colors.error) },
                                            leadingIcon = { Icon(Icons.Outlined.Delete, null) },
                                            onClick = {
                                                menu = false
                                                onDelete(file.uri, file.displayName, file.size)
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (if (shelf == 2) closedMatches.isEmpty() else history.isEmpty()) {
                    item {
                        Text(when {
                            terms.isNotEmpty() -> "No matching files in this list."
                            shelf == 1 -> "Tap the star next to a recent file to keep it here."
                            shelf == 2 -> "No recently closed files."
                            else -> "Your recent files will appear here."
                        }, Modifier.padding(20.dp), color = colors.onSurfaceVariant)
                    }
                }
            }
            if (query.isBlank()) {
                item {
                    Heading("Templates", Modifier.padding(start = 20.dp, top = 24.dp, bottom = 14.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(horizontal = 18.dp)) {
                        items(formats) { f ->
                            Column(Modifier.width(148.dp).clickable(role = Role.Button) { onCreate(f.starter()) }) {
                                TemplateArt(f)
                                Text(f.title, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleSmall)
                                Text(f.type.extension.uppercase(), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
                if (!hasHistory) item {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 28.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Lock, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
                        Text("Works offline  ·  No account required", Modifier.padding(start = 9.dp),
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun Heading(title: String, modifier: Modifier = Modifier) {
    Text(title, modifier, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, fontSize = 18.sp)
}

@Composable
private fun FileRow(kind: DocumentKind, name: String, detail: String, action: () -> Unit, trailing: (@Composable () -> Unit)? = null) {
    val format = formats.find { it.kind == kind }
    ListItem(
        modifier = Modifier.clickable(role = Role.Button, onClick = action),
        leadingContent = {
            val color = format?.ink ?: MaterialTheme.colorScheme.primary
            Box(Modifier.size(42.dp).background(color.copy(.12f), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                Icon(kind.icon, null, tint = if (LocalDarkTheme.current) format?.tint ?: color else color)
            }
        },
        headlineContent = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium) },
        supportingContent = { Text(detail, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailingContent = trailing,
    )
}

@Composable
private fun TemplateArt(f: Format) {
    Canvas(Modifier.fillMaxWidth().height(112.dp)) {
        drawRoundRect(f.tint, cornerRadius = CornerRadius(15.dp.toPx()))
        scale(size.width / 148f, size.height / 112f, Offset.Zero) {
            fun block(x: Float, y: Float, w: Float, h: Float, c: Color) =
                drawRect(c, Offset(x, y), Size(w, h))
            val ink = f.ink
            val paper = Color.White
            if (f.kind == DocumentKind.PRESENTATION) {
                block(14f, 22f, 120f, 68f, ink)
                drawCircle(Color(0xffffb975), 22f, Offset(103f, 55f))
                drawCircle(Color(0xffffdfac), 13f, Offset(105f, 46f))
                block(25f, 45f, 46f, 6f, paper)
                block(25f, 55f, 32f, 6f, paper)
                block(25f, 70f, 19f, 2f, f.tint)
            } else {
                block(33f, 13f, 84f, 99f, paper)
                block(42f, 24f, 46f, 5f, ink)
                block(42f, 34f, 64f, 2f, f.tint)
                when (f.kind) {
                    DocumentKind.SPREADSHEET -> {
                        block(42f, 43f, 66f, 9f, ink)
                        for (i in 0..4) for (j in 0..2) block(42f + 23*j, 55f + i*10, 20f, 8f, f.tint)
                    }
                    DocumentKind.PDF -> for (i in 0..5) {
                        block(42f, 44f + i*11, 5f, 5f, ink)
                        block(52f, 47f + i*11, 52f, 2f, f.tint)
                    }
                    else -> for (i in 0..2) {
                        block(42f, 44f + i*23, 23f, 3f, ink)
                        block(42f, 51f + i*23, 64f, 2f, Color(0xffccd4e4))
                        block(42f, 57f + i*23, 50f, 2f, Color(0xffccd4e4))
                    }
                }
            }
        }
    }
}
