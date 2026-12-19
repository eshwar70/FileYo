package dev.offlineoffice.office

import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CompactStorageTest {
    @get:Rule val folder=TemporaryFolder()
    @Test fun linkedMappingAndOnlyGeneratedNames(){
        val dir=folder.newFolder("fileyo-office")
        val old=File(dir,"liblo-native-code.so").apply { writeText("contents"); setReadOnly() }
        val temp=File(dir,"engine.partial").apply { writeText("broken") }
        val doc=File(dir,"document.odt").apply {writeText("keep")}
        old.inputStream().use {
            val mapped=it.channel.map(java.nio.channels.FileChannel.MapMode.READ_ONLY,0,old.length())
            CompactStorage.cleanOrphans(folder.root)
            assertFalse(old.exists() || temp.exists())
            assertEquals('c'.code,mapped.get().toInt())
            assertEquals("keep",doc.readText())
        }
    }
    @Test fun releaseLockAfterFailure(){
        assertThrows(IllegalStateException::class.java){CompactStorage.locked(folder.root){error("failure")}}
        assertEquals(7,CompactStorage.locked(folder.root){7})
    }
}
