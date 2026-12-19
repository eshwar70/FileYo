// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.compose.runtime.snapshots.Snapshot
import androidx.room.Room
import dev.offlineoffice.app.data.AppDatabase
import dev.offlineoffice.app.doc.FileAccess
import dev.offlineoffice.app.session.SessionBudget
import dev.offlineoffice.app.session.TextSession
import dev.offlineoffice.app.tabs.*
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AutoSaveHomeTest {
    @Test fun editsPersistAndUnchangedCloseDoesNotWriteTwice() = exercise(true, false)
    @Test fun lostWritePermissionKeepsEditsWithoutWriting() = exercise(false, false)
    @Test fun sameLengthExternalChangeBlocksOverwrite() = exercise(true, true)

    @Test fun privateTabKeepsEditsButSkipsHistory() = exercise(true,false,true)
    @Test fun versioningStoresPreEditBytes() = exercise(true,false,false,true)
    @Test fun resumeLastCursor() = exercise(true,false,resume=true)
    @Test fun optOutStartsAtTop() = exercise(true,false,resume=false)
    private fun exercise(writable: Boolean, conflict: Boolean, privateMode:Boolean=false,versions:Boolean=false,resume:Boolean?=null) {
        val app = RuntimeEnvironment.getApplication()
        val preferences=dev.offlineoffice.app.data.Settings(app)
        preferences.setPrivateMode(privateMode)
        preferences.setVersionHistory(versions || privateMode)
        val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).build()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val manager = TabManager(app, db, FileAccess(app), File(app.filesDir,"recovery"),
            SessionBudget.forHeap(256), scope)
        val uri = Uri.parse("content://test.document/draft.txt")
        val source = File(app.cacheDir, "draft.txt").apply { writeText("alpha") }
        val writes = AtomicInteger()
        val resolver = app.contentResolver
        shadowOf(resolver).registerInputStreamSupplier(uri) { source.inputStream() }
        shadowOf(resolver).registerOutputStreamSupplier(uri) {
            writes.incrementAndGet()
            source.outputStream()
        }
        val test = scope.async {
            val id = checkNotNull(manager.open(uri, OpenOrigin.PICKER, "text/plain"))
            val ready = manager.sessions.first { it[id] is SessionState.Ready || it[id] is SessionState.Failed }
            val session = (ready[id] as SessionState.Ready).session as TextSession
            try {
                assertEquals("alpha", session.state.text.toString())
                session.replaceAll("edited")
                Snapshot.sendApplyNotifications()
                session.dirty.first { it }
                manager.tabs.first { tabs -> tabs.any { it.id == id && it.dirty } }
                if (!writable) resolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                if (conflict) source.writeText("bravo")
                val result = manager.autoSaveOnClose(id)
                if (!writable || conflict) {
                    if (conflict) assertEquals(SaveResult.Conflict, result) else assertNull(result)
                    assertEquals(0, writes.get())
                    assertEquals(if (conflict) "bravo" else "alpha", source.readText())
                    assertTrue(session.dirty.value)
                    assertEquals("edited", session.state.text.toString())
                } else {
                    assertEquals(SaveResult.Saved, result)
                    assertEquals("edited", source.readText())
                    assertFalse(session.dirty.value)
                    assertEquals(SaveResult.Saved, manager.autoSaveOnClose(id))
                    assertEquals(1, writes.get())
                    val history=dev.offlineoffice.app.data.VersionHistory(File(app.noBackupFilesDir,"versions")).list()
                    if(versions)assertEquals("alpha",history.single().file.readText())
                    if(resume!=null){
                        app.getSharedPreferences("settings",0).edit().putBoolean("resumePosition",resume).commit()
                        session.state.edit{ selection=androidx.compose.ui.text.TextRange(3) }
                        manager.close(id)
                        manager.tabs.first{it.isEmpty()}
                        val newId=checkNotNull(manager.open(uri,OpenOrigin.PICKER,"text/plain"))
                        val loaded=manager.sessions.first{it[newId] is SessionState.Ready || it[newId] is SessionState.Failed}
                        val reopened=(loaded[newId] as SessionState.Ready).session as TextSession
                        assertEquals(if(resume)3 else 0,reopened.state.selection.start)
                        assertEquals("edited",reopened.state.text.toString())
                        manager.close(newId)
                        manager.tabs.first{it.isEmpty()}
                    }
                    if(privateMode){
                        assertTrue(manager.recents.first().isEmpty())
                        assertTrue(history.isEmpty())
                        assertFalse(manager.hasRecentCopy(uri.toString()))
                        manager.close(id)
                        manager.tabs.first{it.isEmpty()}
                        assertTrue(manager.closedTabs.first().isEmpty())
                    }
                }
            } finally {
                session.close()
            }
        }
        try {
            // Drive Android's paused main looper while real Room and stream IO finish.
            val deadline = System.nanoTime() + 30_000_000_000L
            while (!test.isCompleted && System.nanoTime() < deadline) {
                shadowOf(Looper.getMainLooper()).idle()
                Thread.sleep(10)
            }
            assertTrue("Timed out opening or saving the test file", test.isCompleted)
            runBlocking { test.await() }
        } finally {
            scope.cancel()
            db.close()
        }
    }
}
