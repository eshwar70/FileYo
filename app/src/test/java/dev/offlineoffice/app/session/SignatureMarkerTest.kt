package dev.offlineoffice.app.session
import org.junit.Assert.*
import org.junit.Test

class SignatureMarkerTest {
    @Test fun detectsSplitMarker() {
        val pdf = "x".repeat(65530) + "/ByteRange [0 99 501 2048]"
        assertTrue(signatureMarker(pdf.byteInputStream()))
    }
    @Test fun ignoresPartialMarker() {
        assertFalse(signatureMarker("/Type /Page /ByteRan".byteInputStream()))
    }
}
