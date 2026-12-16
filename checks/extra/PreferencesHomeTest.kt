// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app

import android.app.Application
import android.content.*
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import dev.offlineoffice.app.data.Settings
import dev.offlineoffice.app.doc.FileAccess
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PreferencesHomeTest {
    @Test fun preferencesPersistIndependently() {
        val app = RuntimeEnvironment.getApplication()
        val settings = Settings(app)
        settings.setTheme(Settings.ThemeMode.DARK)
        assertFalse(settings.darkPages.value)
        assertFalse(settings.autoSaveScans.value)
        settings.setAutoSaveScans(true)
        settings.setDarkPages(true)
        settings.setLightPages("tab", true)
        val restored = Settings(app)
        assertTrue(restored.darkPages.value)
        assertTrue(restored.autoSaveScans.value)
        assertTrue("tab" in restored.lightTabs.value)
        restored.retainLightTabs(emptySet())
        restored.setAutoSaveScans(false)
        assertTrue(Settings(app).darkPages.value)
        assertFalse(Settings(app).autoSaveScans.value)
        assertTrue(Settings(app).lightTabs.value.isEmpty())
    }

    @Test fun scopedDownloadsDeletionRechecksOwnershipAndMetadata() = runBlocking {
        val app = RuntimeEnvironment.getApplication()
        val files = FileAccess(app)
        var owner = app.packageName
        var modified = 100L
        val deleted = mutableListOf<Uri>()
        val provider = object : ContentProvider() {
            override fun onCreate() = true
            override fun getType(uri: Uri) = "application/pdf"
            override fun insert(uri: Uri, values: ContentValues?) = null
            override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
            override fun query(uri: Uri, fields: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor {
                return MatrixCursor(requireNotNull(fields)).apply { addRow(arrayOf("sample.pdf", 10L, modified, owner)) }
            }
            override fun delete(uri: Uri, selection: String?, args: Array<out String>?): Int {
                deleted.add(uri)
                return 1
            }
        }
        provider.attachInfo(app, android.content.pm.ProviderInfo().apply { authority = "media" })
        ShadowContentResolver.registerProviderInternal("media", provider)
        val primary = Uri.parse("content://media/external_primary/downloads/12")
        val shared = Uri.parse("content://media/external/downloads/12")
        assertNull(files.deletionTarget(Uri.parse("content://media/external/downloads")))
        assertNull(files.deletionTarget(Uri.parse("content://media/external/images/12")))
        assertNull(files.deletionTarget(Uri.parse("content://media/external/downloads/12?foo=true")))
        val target = checkNotNull(files.deletionTarget(primary))
        assertNotNull(files.deletionTarget(shared))
        owner = "another.app"
        assertNull(files.deletionTarget(primary))
        assertFalse(files.deleteConfirmed(target))
        owner = app.packageName
        modified++
        assertFalse(files.deleteConfirmed(target))
        assertTrue(deleted.isEmpty())
        assertTrue(files.deleteConfirmed(checkNotNull(files.deletionTarget(primary))))
        assertEquals(listOf(primary), deleted)
    }
}
