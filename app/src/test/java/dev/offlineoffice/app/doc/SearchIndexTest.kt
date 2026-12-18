package dev.offlineoffice.app.doc
import org.junit.Test
import org.junit.Assert.*
import org.junit.Rule
import org.junit.rules.TemporaryFolder
class SearchIndexTest{
    @get:Rule val folder=TemporaryFolder()
    @Test fun filterMissAndRevocation(){
        val index=SearchIndex(folder.root)
        val key="content://sample"
        val hash="0".repeat(64)
        val txt="Capital Alpha Bêta ΟΣ देवनागरी Test"
        index.write(key,hash,txt)
        for(i in 0..txt.length-3)assertFalse(index.absent(key,hash,txt.substring(i,i+3).uppercase()))
        assertFalse(index.absent(key,hash,"A"))
        assertTrue(index.absent(key,hash,"not present"))
        assertFalse(index.absent(key,"1".repeat(64),"not present"))
        index.prune(emptySet())
        assertFalse(index.absent(key,hash,"not present"))
        assertEquals(0,folder.root.listFiles()!!.size)
    }
}
