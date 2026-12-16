// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
    var showPolicy by rememberSaveable { mutableStateOf(false) }
    val goBack: () -> Unit = { if (showPolicy) showPolicy = false else onDismiss() }
    val settingsScroll = rememberScrollState()
    val theme by settings.theme.collectAsState()
    val darkPages by settings.darkPages.collectAsState()
    val autoSave by settings.autoSaveScans.collectAsState()
    val tabBar by settings.tabBar.collectAsState()
    val context = LocalContext.current
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
    }
    Dialog(onDismissRequest = goBack, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        // Drawn edge to edge: give the status and navigation bar icons the theme's contrast.
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        val dark = LocalDarkTheme.current
        SideEffect {
            window?.let { WindowCompat.getInsetsController(it, it.decorView) }?.apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(if (showPolicy) "Privacy policy" else "Settings") },
                    navigationIcon = { IconButton(onClick = goBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
                )
            },
        ) { padding ->
            if (showPolicy) {
                val sections = remember(context) {
                    context.assets.open("privacy.txt").bufferedReader().use { it.readText() }
                        .trim().split("\n\n")
                }
                SelectionContainer {
                    Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp)) {
                        sections.forEach { section ->
                            Text(
                                section.substringBefore('\n'),
                                Modifier.semantics { heading() }.padding(bottom = 6.dp),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(section.substringAfter('\n'), Modifier.padding(bottom = 20.dp))
                        }
                    }
                }
            } else Column(Modifier.fillMaxSize().padding(padding).verticalScroll(settingsScroll)) {
                SectionTitle("Appearance")
                Column(Modifier.selectableGroup()) {
                    Settings.ThemeMode.entries.forEach { mode ->
                        ListItem(
                            modifier = Modifier.selectable(selected = theme == mode, role = Role.RadioButton) { settings.setTheme(mode) },
                            headlineContent = { Text(mode.label) },
                            supportingContent = if (mode == Settings.ThemeMode.SYSTEM) ({ Text("Light or dark, as set on this device") }) else null,
                            leadingContent = { RadioButton(selected = theme == mode, onClick = null) },
                        )
                    }
                }
                ListItem(
                    modifier = Modifier.toggleable(value = darkPages, role = Role.Switch, onValueChange = settings::setDarkPages),
                    headlineContent = { Text("Dark document pages") },
                    supportingContent = { Text("Pages stay light by default. Dark pages invert PDF colors for reading only.") },
                    trailingContent = { Switch(checked = darkPages, onCheckedChange = null) },
                )
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                SectionTitle("Scanner")
                ListItem(
                    modifier = Modifier.toggleable(value = autoSave, role = Role.Switch, onValueChange = settings::setAutoSaveScans),
                    headlineContent = { Text("Auto-save scans") },
                    supportingContent = { Text("Save to Downloads/FileYo when you finish scanning. Turn off to review before saving.") },
                    trailingContent = { Switch(checked = autoSave, onCheckedChange = null) },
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
                SectionTitle("Fonts")
                FontSettings()
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                SectionTitle("Tips")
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
                    modifier = Modifier.clickable(role = Role.Button) { showPolicy = true },
                    headlineContent = { Text("Privacy policy") },
                    supportingContent = { Text("Read how FileYo handles your files and scans offline") },
                )
                ListItem(
                    headlineContent = { Text("${stringResource(R.string.app_name)} $version") },
                    supportingContent = { Text("${stringResource(R.string.app_tagline)}. Built on Libreon 1.1.1, LibreOffice and PDFium.") },
                )
                ListItem(
                    modifier = Modifier.selectable(selected = false, role = Role.Button, onClick = onLicenses),
                    headlineContent = { Text("Licenses and notices") },
                )
                ListItem(
                    headlineContent = { Text("Opening attachments") },
                    supportingContent = { Text("Select FileYo and choose Always when Android asks which app to use. If a file opens elsewhere, clear that app’s defaults in Android settings.") },
                )
            }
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
