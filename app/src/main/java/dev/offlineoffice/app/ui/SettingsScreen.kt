// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import android.content.Context
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.semantics.clearAndSetSemantics
import dev.offlineoffice.app.data.Settings.ThemeMode
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import dev.offlineoffice.app.R
import dev.offlineoffice.app.data.Settings

/** Full-screen settings: theme, the tab bar, and about. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(settings: Settings, onLicenses: () -> Unit, onDismiss: () -> Unit) {
    val theme by settings.theme.collectAsState()
    val darkPages by settings.darkPages.collectAsState()
    val autoSave by settings.autoSave.collectAsState()
    val hideUnused by settings.hideUnused.collectAsState()
    val keepEngineUnpacked by settings.keepEngineUnpacked.collectAsState()
    val tabBar by settings.tabBar.collectAsState()
    val context = LocalContext.current
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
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
        Scaffold(modifier=layer,
            topBar = {
                TopAppBar(
                    title = { Text("Settings") },
                    navigationIcon = { IconButton(onClick = onDismiss) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
                )
            },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).verticalScroll(vertical)) {
                SectionTitle("Appearance")
                AppearanceBar(mode,horizontal) { next, origin, offset ->
                    fill = if (animate) {
                        ThemeFill(theme, origin, offset, scroll.value)
                    } else null
                    settings.setTheme(next)
                }
                ListItem(
                    modifier = Modifier.toggleable(value = darkPages, role = Role.Switch, onValueChange = settings::setDarkPages),
                    headlineContent = { Text("Dark document pages") },
                    supportingContent = { Text("Pages stay light by default. Dark pages invert PDF colors for reading only.") },
                    trailingContent = { Switch(checked = darkPages, onCheckedChange = null) },
                )
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                PreferenceSwitch("Hide unused tools", "Simplify menus by hiding less frequently used tools. Turn this off to see all tools.", hideUnused, settings::setHideUnused)
                SectionTitle("Saving")
                ListItem(
                    modifier = Modifier.toggleable(value = autoSave, role = Role.Switch, onValueChange = settings::setAutoSave),
                    headlineContent = { Text("Auto-save on close") },
                    supportingContent = { Text("Save changes when you close a writable file. If a save needs your attention, FileYo will ask.") },
                    trailingContent = { Switch(checked = autoSave, onCheckedChange = null) },
                )
                SavingPreferences(settings)
                PreferenceSwitch(
                    "Keep Office engine unpacked",
                    "Faster Word, Excel & PowerPoint opens (uses ~162 MB extra storage).",
                    keepEngineUnpacked,
                    settings::setKeepEngineUnpacked,
                )
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                SectionTitle("Tabs")
                ListItem(
                    modifier = Modifier.toggleable(value = tabBar, role = Role.Switch) { settings.setTabBar(it) },
                    headlineContent = { Text("Tab bar on wide screens") },
                    supportingContent = { Text("Shown in landscape and on tablets. The arrow button in the top bar also hides it.") },
                    trailingContent = { Switch(checked = tabBar, onCheckedChange = null) },
                )
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                StyleSettings()
                SectionTitle("Fonts")
                FontSettings()
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                SectionTitle("Tips")
                ListItem(headlineContent={Text("Keyboard shortcuts")},supportingContent={Text("Ctrl + O to open · Ctrl + N to create · Ctrl + S to save · Ctrl + W to close tab · Ctrl + Tab to switch tabs · Ctrl + , for settings")})
                ListItem(
                    modifier = Modifier.selectable(selected = false, role = Role.Button) {
                        settings.resetTips()
                        Toast.makeText(context, "Tips will show again", Toast.LENGTH_SHORT).show()
                    },
                    headlineContent = { Text("Show all tips again") },
                    supportingContent = { Text("The tips shown the first few times you use FileYo, such as how to select text while editing") },
                    leadingContent = { Icon(Icons.Outlined.Lightbulb, null) },
                )
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                SectionTitle("About")
                ListItem(
                    headlineContent = { Text("${stringResource(R.string.app_name)} $version") },
                    supportingContent = { Text("${stringResource(R.string.app_tagline)}. Built on Libreon 1.1.1, LibreOffice and PDFium.") },
                )
                ListItem(
                    modifier = Modifier.selectable(selected = false, role = Role.Button, onClick = onLicenses),
                    headlineContent = { Text("Open-source licenses") },
                )
                ListItem(
                    headlineContent = { Text("Opening attachments") },
                    supportingContent = { Text("Select FileYo and choose Always when Android asks which app to use. If a file opens elsewhere, clear that app’s defaults in Android settings.") },
                )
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
private fun SectionTitle(text: String) {
    Text(
        text,
        Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
}
