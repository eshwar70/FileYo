package dev.offlineoffice.app.data

import java.io.File
import java.io.IOException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VersionHistoryTest {
    @get:Rule val folder = TemporaryFolder()
    private fun history(limit: Long = 1024) = VersionHistory(File(folder.root, "versions"), limit)
    private fun store(text: String, uri: String = "first") = history().record(uri, "draft.txt", text.byteInputStream())

    @Test fun separateDocumentsWithMatchingNames() {
        repeat(7) { store("revision $it") }
        store("different", "second")
        val saved = history().list()
        assertEquals(6, saved.size)
        assertTrue(saved.any { it.file.readText() == "different" })
        assertTrue(saved.any { it.file.readText() == "revision 6" })
    }

    @Test fun selectableRetention(){
        for(limit in listOf(10,5,3,1)){
            repeat(12){history().record("a","a.txt","new $it".byteInputStream(),limit)}
            assertEquals(limit,history().list().size)
            assertTrue(history().list().any{it.file.readText()=="new 11"})
        }
    }
    @Test fun budgetIsSharedAcrossFiles() {
        store("123456789")
        history(10).record("new", "draft.txt", "ab".byteInputStream())
        assertEquals("ab", history().list().single().file.readText())
    }

    @Test fun failedWritesDoNotDeleteVersions() {
        store("keep")
        assertThrows(IOException::class.java) { history(4).record("new", "x", "too large".byteInputStream()) }
        assertThrows(IllegalArgumentException::class.java) { storeInvalidName() }
        assertEquals("keep", history().list().single().file.readText())
    }

    private fun storeInvalidName() = history().record("id", "../unsafe", "bad".byteInputStream())

    @Test fun clearLeavesRecoveryUntouched() {
        val draft = folder.newFile("recovery")
        draft.writeText("pending")
        store("before")
        history().clear()
        assertTrue(history().list().isEmpty())
        assertEquals("pending", draft.readText())
    }
}
