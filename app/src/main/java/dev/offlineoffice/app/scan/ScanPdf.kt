// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.scan

import java.io.File
import java.io.OutputStream
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

internal data class ScanWord(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int)
internal fun fullFrameCorners() = floatArrayOf(0f,0f, 1f,0f, 1f,1f, 0f,1f)
internal data class ScanPage @JvmOverloads constructor(
    val image: File, val width: Int, val height: Int, val words: List<ScanWord>,
    val original: File = image, val corners: FloatArray = fullFrameCorners(), val detected: FloatArray? = null,
)

/** Stream each JPEG once. Invisible searchable words do not alter the visible photograph. */
internal object ScanPdf {
    private val encoding = charset("windows-1252")

    private class Sink(val out: OutputStream) {
        var position = 0L
        fun put(bytes: ByteArray) { out.write(bytes); position += bytes.size }
        fun put(s: String) = put(s.toByteArray(Charsets.ISO_8859_1))
    }

    fun write(pages: List<ScanPage>, target: File) {
        require(pages.isNotEmpty())
        val offsets = LongArray(4 + 3 * pages.size)
        val numbers = DecimalFormat("0.####", DecimalFormatSymbols(Locale.US))
        fun n(x: Double) = numbers.format(x)
        target.outputStream().buffered(65536).use { output ->
            with(Sink(output)) {
                fun start(id: Int) { offsets[id] = position; put("$id 0 obj\n") }
                put("%PDF-1.5\n%âãÏÓ\n")
                start(1)
                put("<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")
                start(2)
                put("<< /Type /Pages /Count ${pages.size} /Kids [")
                pages.indices.forEach { put("${4 + it * 3} 0 R ") }
                put("] >>\nendobj\n")
                start(3)
                put("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>\nendobj\n")
                pages.forEachIndexed { index, page ->
                    val (image, width, height, words) = page
                    require(width > 0 && height > 0 && image.length() > 0)
                    val id = 4 + 3 * index
                    val scale = 842.0 / maxOf(width, height)
                    val w = n(width * scale)
                    val h = n(height * scale)
                    start(id)
                    put("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 $w $h] " +
                        "/Resources << /Font << /F 3 0 R >> /XObject << /Im ${id+1} 0 R >> >> " +
                        "/Contents ${id+2} 0 R >>\nendobj\n")
                    start(id + 1)
                    val length = image.length()
                    put("<< /Type /XObject /Subtype /Image /Width $width /Height $height /ColorSpace /DeviceRGB " +
                        "/BitsPerComponent 8 /Filter /DCTDecode /Length $length >>\nstream\n")
                    val copied = image.inputStream().use { it.copyTo(out, 65536) }
                    check(copied == length)
                    position += copied
                    put("\nendstream\nendobj\n")
                    val content = buildString {
                        append("q $w 0 0 $h 0 0 cm /Im Do Q\n")
                        val encoder = encoding.newEncoder()
                        for ((text, l, t, r, b) in words) {
                            if (l < 0 || t < 0 || r > width || b > height || r <= l || b <= t ||
                                text.isBlank() || text.any { it.isISOControl() } || !encoder.canEncode(text)) continue
                            val encoded = String(text.toByteArray(encoding), Charsets.ISO_8859_1)
                            val size = (b - t) * scale
                            val sx = (r-l) * scale / text.sumOf { advance(it) }
                            append("BT /F 1 Tf 3 Tr ${n(sx)} 0 0 ${n(size)} ${n(l*scale)} ${n((height-b)*scale+size*.2)} Tm (")
                            for (ch in encoded) {
                                if (ch == '(' || ch == ')' || ch == '\\') append('\\')
                                append(ch)
                            }
                            append(") Tj ET\n")
                        }
                    }
                    start(id + 2)
                    put("<< /Length ${content.length} >>\nstream\n")
                    put(content)
                    put("endstream\nendobj\n")
                }
                val xref = position
                put("xref\n0 ${offsets.size}\n0000000000 65535 f \n")
                for (i in 1 until offsets.size) put(offsets[i].toString().padStart(10, '0') + " 00000 n \n")
                put("trailer\n<< /Root 1 0 R /Size ${offsets.size} >>\nstartxref\n$xref\n%%EOF\n")
            }
        }
    }

    // Helvetica advances in ems for positioning selection boxes.
    private fun advance(c: Char): Double = when (c) {
        'i','j','l' -> .222
        ' ','.',',','!','I',':',';', 'f','t','/' -> .278
        'r','(',')','-' -> .333
        'm','M' -> .833
        'w','H','D','U','C','N','R' -> .722
        'W' -> .944
        'O','G','Q' -> .778
        'c','s','x','z','v','y','k' -> .5
        in 'A'..'Z' -> .667
        else -> .556
    }
}
