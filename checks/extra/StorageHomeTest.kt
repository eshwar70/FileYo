package dev.offlineoffice.app

import dev.offlineoffice.app.ui.outlineCover
import dev.offlineoffice.app.doc.pruneTempExports
import java.io.File
import java.util.zip.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StorageHomeTest {
    @Test fun extractedPreviewHasInkAndBoundedMemory(){
        val samples=File("../../samples32")
        for(ext in listOf("docx","xlsx","pptx"))for(i in 1..32){
            ZipFile(File(samples,"sample-"+i.toString().padStart(2,'0')+"."+ext)).use { zip->
                val image=checkNotNull(outlineCover(zip)){zip.name}
                assertTrue(image.allocationByteCount<=500000)
                val px=IntArray(image.width*image.height)
                image.getPixels(px,0,image.width,0,0,image.width,image.height)
                assertTrue(px.count{it!=android.graphics.Color.WHITE}>25)
                image.recycle()
            }
        }
    }
    @Test fun cacheCleanupKeepsRecentAndPersonalFiles(){
        val cache=java.nio.file.Files.createTempDirectory("prune-fileyo").toFile()
        try{
            val now=System.currentTimeMillis()
            val old=File(cache,"review-123.tmp").apply{writeText("old");setLastModified(now-86401000)}
            val keep=File(cache,"draft.pdf").apply{writeText("draft");setLastModified(now-90000000)}
            val fresh=File(cache,"review-125.tmp").apply{writeText("new")}
            val share=File(cache,"share/row-"+java.util.UUID.randomUUID()).apply{mkdirs()}
            File(share,"shared.pdf").writeText("old")
            share.setLastModified(now-86401000)
            assertEquals(2,pruneTempExports(cache,now))
            assertTrue(keep.exists() && fresh.exists() && !old.exists() && !share.exists())
        }finally{cache.deleteRecursively()}
    }
}
