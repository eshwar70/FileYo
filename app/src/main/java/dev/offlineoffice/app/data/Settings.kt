// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.data

import android.content.Context
import dev.offlineoffice.office.CompactStorage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** App preferences, kept in SharedPreferences and exposed as state. */
class Settings(context: Context) {
    enum class ThemeMode(val label: String) { LIGHT("Light"), DARK("Dark"), AMOLED("AMOLED"), SYSTEM("Auto") }

    private val codeCacheDir = context.codeCacheDir
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _privateMode=MutableStateFlow(prefs.getBoolean("privateMode",false))
    val privateMode=_privateMode.asStateFlow()
    fun setPrivateMode(value:Boolean){
        prefs.edit().putBoolean("privateMode",value).apply()
        _privateMode.value=value
    }

    private val _theme = MutableStateFlow(
        ThemeMode.entries.firstOrNull { it.name == prefs.getString(KEY_THEME, null) } ?: ThemeMode.SYSTEM,
    )
    val theme: StateFlow<ThemeMode> = _theme.asStateFlow()

    /** Whether the tab strip shows on wide screens (it takes vertical room in landscape). */
    private val _tabBar = MutableStateFlow(prefs.getBoolean(KEY_TAB_BAR, true))
    val tabBar: StateFlow<Boolean> = _tabBar.asStateFlow()

    private val _darkPages = MutableStateFlow(prefs.getBoolean("darkPages", false))
    val darkPages: StateFlow<Boolean> = _darkPages.asStateFlow()

    fun setDarkPages(value: Boolean) {
        _darkPages.value = value
        prefs.edit().putBoolean("darkPages", value).apply()
    }

    private val _hideUnused = MutableStateFlow(prefs.getBoolean("hideUnused", false))
    val hideUnused = _hideUnused.asStateFlow()
    fun setHideUnused(value: Boolean) {
        _hideUnused.value = value
        prefs.edit().putBoolean("hideUnused", value).apply()
    }

    private val _versionHistory = MutableStateFlow(prefs.getBoolean("versionHistory", false))
    val versionHistory = _versionHistory.asStateFlow()
    fun setVersionHistory(value: Boolean) {
        _versionHistory.value = value
        prefs.edit().putBoolean("versionHistory", value).apply()
    }

    private val _recoverySeconds = MutableStateFlow(prefs.getInt("recoverySeconds", 60))
    val recoverySeconds = _recoverySeconds.asStateFlow()
    fun setRecoverySeconds(value: Int) {
        require(value in listOf(30, 60, 300))
        _recoverySeconds.value = value
        prefs.edit().putInt("recoverySeconds", value).apply()
    }

    private val _timedText = MutableStateFlow(prefs.getBoolean("timedText", false))
    val timedText = _timedText.asStateFlow()
    fun setTimedText(value: Boolean) {
        _timedText.value = value
        prefs.edit().putBoolean("timedText", value).apply()
    }

    private val _autoSave = MutableStateFlow(prefs.getBoolean("autoSave", false))
    val autoSave: StateFlow<Boolean> = _autoSave.asStateFlow()

    fun setAutoSave(value: Boolean) {
        _autoSave.value = value
        prefs.edit().putBoolean("autoSave", value).apply()
    }

    private val _autoSaveNotes = MutableStateFlow(prefs.getBoolean("autoSaveNotes", false))
    val autoSaveNotes: StateFlow<Boolean> = _autoSaveNotes.asStateFlow()

    fun setAutoSaveNotes(value: Boolean) {
        _autoSaveNotes.value = value
        prefs.edit().putBoolean("autoSaveNotes", value).apply()
    }

    private val _keepEngineUnpacked = MutableStateFlow(prefs.getBoolean("keepEngineUnpacked", false)).also {
        CompactStorage.keepUnpacked = it.value
    }
    val keepEngineUnpacked: StateFlow<Boolean> = _keepEngineUnpacked.asStateFlow()

    fun setKeepEngineUnpacked(value: Boolean) {
        _keepEngineUnpacked.value = value
        prefs.edit().putBoolean("keepEngineUnpacked", value).apply()
        CompactStorage.keepUnpacked = value
        Thread {
            runCatching { CompactStorage.setKeepUnpacked(codeCacheDir, value) }
        }.start()
    }

    /** Per-tab exceptions when dark document pages are enabled. */
    private val _lightTabs = MutableStateFlow(prefs.getStringSet(KEY_LIGHT_TABS, emptySet()).orEmpty().toSet())
    val lightTabs: StateFlow<Set<String>> = _lightTabs.asStateFlow()

    /** The one-time tip on selecting text in Office documents has been dismissed. */
    private val _officeTipSeen = MutableStateFlow(prefs.getBoolean(KEY_OFFICE_TIP, false))
    val officeTipSeen: StateFlow<Boolean> = _officeTipSeen.asStateFlow()

    fun dismissOfficeTip() {
        _officeTipSeen.value = true
        prefs.edit().putBoolean(KEY_OFFICE_TIP, true).apply()
    }

    /** How many times the tip on the long-press menu for selected text has been shown. */
    private val _selectionTipCount = MutableStateFlow(prefs.getInt(KEY_SELECTION_TIP, 0))
    val selectionTipCount: StateFlow<Int> = _selectionTipCount.asStateFlow()

    fun countSelectionTip() {
        _selectionTipCount.update { it + 1 }
        prefs.edit().putInt(KEY_SELECTION_TIP, _selectionTipCount.value).apply()
    }

    /** Shows every one-time tip again, as on first use. */
    fun resetTips() {
        _officeTipSeen.value = false
        _selectionTipCount.value = 0
        prefs.edit().remove(KEY_OFFICE_TIP).remove(KEY_SELECTION_TIP).apply()
    }

    fun setTheme(mode: ThemeMode) {
        _theme.value = mode
        prefs.edit().putString(KEY_THEME, mode.name).apply()
    }

    fun setTabBar(visible: Boolean) {
        _tabBar.value = visible
        prefs.edit().putBoolean(KEY_TAB_BAR, visible).apply()
    }

    fun setLightPages(tabId: String, light: Boolean) {
        _lightTabs.update { if (light) it + tabId else it - tabId }
        prefs.edit().putStringSet(KEY_LIGHT_TABS, _lightTabs.value).apply()
    }

    /** Drops entries for tabs that no longer exist. */
    fun retainLightTabs(openTabIds: Set<String>) {
        if (_lightTabs.value.all { it in openTabIds }) return
        _lightTabs.update { it intersect openTabIds }
        prefs.edit().putStringSet(KEY_LIGHT_TABS, _lightTabs.value).apply()
    }

    private companion object {
        const val KEY_THEME = "theme"
        const val KEY_TAB_BAR = "tabBar"
        const val KEY_LIGHT_TABS = "lightTabs"
        // Renamed when the tip gained the long-press hint, so it shows once more.
        const val KEY_OFFICE_TIP = "officeTipSeen2"
        const val KEY_SELECTION_TIP = "selectionTipCount"
    }
}
