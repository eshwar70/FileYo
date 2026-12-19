// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui.viewers

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Test

class SlidePlaybackTest {
    private val sample=byteArrayOf(0,0,0,12)+"ftypisom".toByteArray()
    private fun deck(mode:String="",show:Int=1,bytes:ByteArray=sample,check:(File)->Unit){
        val file=File.createTempFile("slide-test-",".pptx")
        try{
            val r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
            val p="http://schemas.openxmlformats.org/presentationml/2006/main"
            val a="http://schemas.openxmlformats.org/drawingml/2006/main"
            ZipOutputStream(file.outputStream()).use{z->
                fun put(path:String,value:String){
                    z.putNextEntry(ZipEntry(path)); z.write(value.toByteArray()); z.closeEntry()
                }
                put("ppt/presentation.xml","""<p:presentation xmlns:p="$p" xmlns:r="$r"><p:sldId r:id="slide"/></p:presentation>""")
                put("ppt/_rels/presentation.xml.rels","""<Relationships><Relationship Id="slide" Type="$r/slide" Target="slides/slide9.xml"/></Relationships>""")
                put("ppt/slides/slide9.xml","""<p:sld xmlns:p="$p" xmlns:a="$a" xmlns:r="$r" show="$show">
                   <p:transition spd="med"><p:wipe dir="r"/></p:transition><a:videoFile r:link="clip"/></p:sld>""")
                put("ppt/slides/_rels/slide9.xml.rels","""<Relationships><Relationship Id="clip" Type="$r/video" Target="../media/test.mp4" TargetMode="$mode"/></Relationships>""")
                z.putNextEntry(ZipEntry("ppt/media/test.mp4")); z.write(bytes); z.closeEntry()
            }
            check(file)
        }finally{file.delete()}
    }
    @Test fun readMetadataAndVideo(){
        deck{file->
            val cue=slidePlayback(file,1).single()
            assertEquals("wipe",cue.effect)
            assertEquals("r",cue.direction)
            assertEquals(425,cue.duration)
            val out=File.createTempFile("clip-test-",".mp4")
            try{
                extractClip(file,cue.videos.single(),out){}
                assertArrayEquals(sample,out.readBytes())
            }finally{out.delete()}
        }
    }
    @Test fun rejectExternalAndAmbiguous(){
        deck("External"){assertTrue(slidePlayback(it,1).single().videos.isEmpty())}
        deck(show=0){assertTrue(runCatching{slidePlayback(it,1)}.isFailure)}
        deck{assertTrue(runCatching{slidePlayback(it,2)}.isFailure)}
    }
    @Test fun rejectOtherBytes(){
        deck(bytes=ByteArray(40)){file->
            val out=File.createTempFile("clip-test-",".mp4")
            try{
                assertTrue(runCatching{extractClip(file,"ppt/media/test.mp4",out){}}.isFailure)
                assertTrue(runCatching{extractClip(file,"ppt/media/../test.mp4",out){}}.isFailure)
                assertEquals(0L,out.length())
            }finally{out.delete()}
        }
    }
}
