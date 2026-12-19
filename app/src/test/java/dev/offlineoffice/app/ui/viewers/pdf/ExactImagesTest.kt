// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui.viewers.pdf
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder

class ExactImagesTest {
    @Test fun encryptedTrailerHints(){
        val f=tmp.newFile("locked.pdf")
        f.writeText("4 0 obj << /Filter /Standard /P -12 >> endobj\ntrailer << /Encrypt 4 0 R >>")
        val hint=dev.offlineoffice.app.session.restrictions(f)
        assertTrue(hint.orEmpty().contains("editing"))
        f.writeText("trailer << /Encrypt 6 0 R >>")
        assertTrue(dev.offlineoffice.app.session.restrictions(f).orEmpty().contains("unknown"))
        f.writeText("trailer << /Encrypt<< /Filter /Standard >> >>")
        assertTrue(dev.offlineoffice.app.session.restrictions(f).orEmpty().contains("unknown"))
        f.writeText("/EncryptMetadata false")
        assertNull(dev.offlineoffice.app.session.restrictions(f))
    }
    @get:Rule val tmp=TemporaryFolder()
    @Test fun streamsRetainedAndEditsRejected(){
        val pages=(0 until 3).map {i->
            val f=tmp.newFile("photo$i")
            f.writeBytes(ByteArray(115000){(it+i).toByte()})
            ExportPage(f,101,210,emptyList(),553.7f,750f,i==1)
        }
        val file=tmp.newFile("input.pdf")
        CompactPdf.write(pages,file)
        val parsed=checkNotNull(exactImages(file,tmp.newFolder(),3))
        for(i in parsed.indices)assertArrayEquals(pages[i].image.readBytes(),parsed[i].image.readBytes())
        file.appendText("another revision")
        assertNull(exactImages(file,tmp.newFolder(),3))
    }
    @Test fun maskInteriorMustBeOpaqueBlack(){
        val box=PixelBox(15,16,30,32)
        val masks=listOf(PixelBox(21,16,27,21))
        verifyMaskInteriors(box,masks){_,r->r.fill(0xff000000.toInt())}
        assertThrows(IllegalStateException::class.java){
            verifyMaskInteriors(box,masks){y,r->r.fill(0xff000000.toInt());if(y==1)r[7]=0}
        }
    }
}
