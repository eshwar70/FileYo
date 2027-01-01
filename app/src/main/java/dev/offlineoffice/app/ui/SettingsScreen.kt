// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import android.content.Context
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.semantics.clearAndSetSemantics
import dev.offlineoffice.app.data.Settings.ThemeMode
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import dev.offlineoffice.app.R
import dev.offlineoffice.app.data.Settings
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Full-screen settings: theme, the tab bar, and about. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(settings: Settings, onLicenses: () -> Unit, onDismiss: () -> Unit) {
    val theme by settings.theme.collectAsState()
    val darkPages by settings.darkPages.collectAsState()
    val autoSave by settings.autoSave.collectAsState()
    val autoSaveNotes by settings.autoSaveNotes.collectAsState()
    val hideUnused by settings.hideUnused.collectAsState()
    val keepEngineUnpacked by settings.keepEngineUnpacked.collectAsState()
    val tabBar by settings.tabBar.collectAsState()
    val context = LocalContext.current
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
    }
    var engineCacheBytes by remember { mutableLongStateOf(0L) }
    LaunchedEffect(keepEngineUnpacked) {
        engineCacheBytes = withContext(Dispatchers.IO) {
            val dir = File(context.codeCacheDir, "fileyo-office")
            if (dir.exists()) dir.walkTopDown().filter { it.isFile }.sumOf { it.length() } else 0L
        }
    }
    val engineDetail = remember(engineCacheBytes) {
        if (engineCacheBytes > 0L) {
            val mb = engineCacheBytes / (1024.0 * 1024.0)
            "Faster opens · ${String.format(Locale.US, "%.1f", mb)} MB cached"
        } else {
            "Faster opens · ~162 MB cached"
        }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        // Drawn edge to edge: give the status and navigation bar icons the theme's contrast.
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        val dark = LocalDarkTheme.current
        SideEffect {
            window?.let { WindowCompat.getInsetsController(it, it.decorView) }?.apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
        val scroll = rememberScrollState()
        var fill by remember { mutableStateOf<ThemeFill?>(null) }
        val wipeMs=LocalStyle.current.ms(495)
        val animate=feedbackMotionEnabled()
        val current = fill
        LaunchedEffect(current, animate) {
            if (current != null) {
                if(!animate){fill=null;return@LaunchedEffect}
                // Start after the incoming palette has been laid out.
                androidx.compose.runtime.withFrameNanos { }
                current.progress.animateTo(1f, tween(wipeMs, easing = CubicBezierEasing(.33f,.04f,.36f,1f)))
                if (fill === current) fill = null
            }
        }
        val panel: @Composable (ThemeMode, ScrollState, Int, Modifier) -> Unit = { mode, vertical, horizontal, layer ->
        val itemColors = ListItemDefaults.colors(containerColor = Color.Transparent)
        Scaffold(modifier=layer,
            topBar = {
                TopAppBar(
                    title = { Text("Settings") },
                    navigationIcon = { IconButton(onClick = onDismiss) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
                )
            },
        ) { padding ->
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(vertical)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                SettingsGroup("APPEARANCE") {
                    AppearanceBar(mode, horizontal) { next, origin, offset ->
                        fill = if (animate) {
                            ThemeFill(theme, origin, offset, scroll.value)
                        } else null
                        settings.setTheme(next)
                    }
                    SettingsHairline()
                    ListItem(
                        modifier = Modifier.toggleable(value = darkPages, role = Role.Switch, onValueChange = settings::setDarkPages),
                        colors = itemColors,
                        headlineContent = { Text("Dark document pages") },
                        supportingContent = { Text("Invert PDF colors for reading") },
                        trailingContent = { Switch(checked = darkPages, onCheckedChange = null) },
                    )
                    SettingsHairline()
                    PreferenceSwitch(
                        "Hide unused tools",
                        "Simplify secondary menus",
                        hideUnused,
                        settings::setHideUnused,
                    )
                }

                SettingsGroup("SAVING") {
                    ListItem(
                        modifier = Modifier.toggleable(value = autoSave, role = Role.Switch, onValueChange = settings::setAutoSave),
                        colors = itemColors,
                        headlineContent = { Text("Auto-save on close") },
                        supportingContent = { Text("Eligible writable files") },
                        trailingContent = { Switch(checked = autoSave, onCheckedChange = null) },
                    )
                    SettingsHairline()
                    ListItem(
                        modifier = Modifier.toggleable(value = autoSaveNotes, role = Role.Switch, onValueChange = settings::setAutoSaveNotes),
                        colors = itemColors,
                        headlineContent = { Text("Auto-save notes") },
                        supportingContent = { Text("Text & Markdown files") },
                        trailingContent = { Switch(checked = autoSaveNotes, onCheckedChange = null) },
                    )
                    SettingsHairline()
                    SavingPreferences(settings)
                    SettingsHairline()
                    PreferenceSwitch(
                        "Keep engine unpacked",
                        engineDetail,
                        keepEngineUnpacked,
                        settings::setKeepEngineUnpacked,
                    )
                }

                SettingsGroup("TABS & FONTS") {
                    ListItem(
                        modifier = Modifier.toggleable(value = tabBar, role = Role.Switch) { settings.setTabBar(it) },
                        colors = itemColors,
                        headlineContent = { Text("Tab bar on wide screens") },
                        supportingContent = { Text("Landscape & tablets") },
                        trailingContent = { Switch(checked = tabBar, onCheckedChange = null) },
                    )
                    SettingsHairline()
                    FontSettings()
                }

                SettingsGroup("TIPS & ABOUT") {
                    ListItem(
                        colors = itemColors,
                        headlineContent = { Text("Keyboard shortcuts") },
                        supportingContent = { Text("Ctrl + O to open · Ctrl + N to create · Ctrl + S to save · Ctrl + W to close tab · Ctrl + Tab to switch tabs · Ctrl + , for settings") },
                    )
                    SettingsHairline()
                    ListItem(
                        modifier = Modifier.selectable(selected = false, role = Role.Button) {
                            settings.resetTips()
                            Toast.makeText(context, "Tips will show again", Toast.LENGTH_SHORT).show()
                        },
                        colors = itemColors,
                        headlineContent = { Text("Show all tips again") },
                        supportingContent = { Text("The tips shown the first few times you use FileYo, such as how to select text while editing") },
                        leadingContent = { Icon(Icons.Outlined.Lightbulb, null) },
                    )
                    SettingsHairline()
                    ListItem(
                        colors = itemColors,
                        headlineContent = { Text("${stringResource(R.string.app_name)} $version") },
                        supportingContent = { Text("${stringResource(R.string.app_tagline)}. Built on Libreon 1.1.1, LibreOffice and PDFium.") },
                    )
                    SettingsHairline()
                    ListItem(
                        modifier = Modifier.selectable(selected = false, role = Role.Button, onClick = onLicenses),
                        colors = itemColors,
                        headlineContent = { Text("Open-source licenses") },
                    )
                    SettingsHairline()
                    ListItem(
                        colors = itemColors,
                        headlineContent = { Text("Opening attachments") },
                        supportingContent = { Text("Select FileYo and choose Always when Android asks which app to use. If a file opens elsewhere, clear that app’s defaults in Android settings.") },
                    )
                }

                Spacer(Modifier.height(12.dp))
            }
        }
        }
        // Keep the interactive panel mounted. Render the previous palette only while
        // revealing the new one, without a software screenshot of the hardware window.
        Box(Modifier.fillMaxSize()) {
            if (current != null) {
                val previous = current.previous
                val wasDark = when (previous) {
                    ThemeMode.SYSTEM -> isSystemInDarkTheme()
                    ThemeMode.LIGHT -> false
                    else -> true
                }
                AppTheme(wasDark, previous == ThemeMode.AMOLED) {
                    panel(previous, remember(current) { ScrollState(current.scrollY) },
                        current.scrollX, Modifier.clearAndSetSemantics { }.graphicsLayer())
                }
            }
            panel(theme, scroll, 0, Modifier.wipe(current, MaterialTheme.colorScheme.primary).graphicsLayer())
        }
    }
}

@Composable
private fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            title.uppercase(Locale.ROOT),
            Modifier.padding(start = 16.dp),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp,
            color = MaterialTheme.colorScheme.primary,
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = if (LocalAmoled.current) Color(0xFF0A0E13) else MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(content = content)
        }
    }
}

@Composable
private fun SettingsHairline() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
    )
}
