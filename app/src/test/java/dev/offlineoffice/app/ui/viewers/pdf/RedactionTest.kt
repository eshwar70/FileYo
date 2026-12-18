package dev.offlineoffice.app.ui.viewers.pdf

import java.io.ByteArrayOutputStream
import java.util.zip.InflaterInputStream
import org.junit.Assert.*
import org.junit.Test

class RedactionTest {
    @Test fun masksExpandAndCropContracts() {
        val box=Mask(.015f,.023f,.149f,.199f)
        assertEquals(PixelBox(1,2,15,20),box.pixels(100,100))
        assertEquals(PixelBox(2,3,14,19),box.pixels(100,100,true))
    }
    @Test fun noHiddenPixels() {
        val out=ByteArrayOutputStream()
        writeMaskedPixels(out,PixelBox(10,2,13,4),listOf(PixelBox(9,1,12,3),PixelBox(11,3,22,5)),false) { _,row ->
            row.fill(0xff010203.toInt())
        }
        val pixels=InflaterInputStream(out.toByteArray().inputStream()).readBytes()
        assertArrayEquals(byteArrayOf(0,0,0,0,0,0,1,2,3,1,2,3,0,0,0,0,0,0),pixels)
    }
    @Test fun rejectsInvalidRectangle() {
        assertThrows(IllegalArgumentException::class.java) { Mask(0f,0f,Float.NaN,1f) }
        assertThrows(IllegalArgumentException::class.java) { Mask(.7f,0f,.5f,1f) }
    }
}
