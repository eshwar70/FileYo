// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui.viewers.pdf

import java.io.File
import java.io.OutputStream
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

internal data class InputBox(val left:Float,val top:Float,val right:Float,val bottom:Float,val checkbox:Boolean)
internal data class ExportWord(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int)
internal data class ExportPage(
    val image: File, val width: Int, val height: Int, val words: List<ExportWord>,
    val widthPt: Float, val heightPt: Float, val lossless: Boolean = false, val searchableRaster: Boolean = false,
)

/** Stream each image once. Invisible searchable words do not alter the visible photograph. */
internal object CompactPdf {
    private val encoding = charset("windows-1252")

    private class Sink(val out: OutputStream) {
        var position = 0L
        fun put(bytes: ByteArray) { out.write(bytes); position += bytes.size }
        fun put(s: String) = put(s.toByteArray(Charsets.ISO_8859_1))
    }

    fun write(pages: List<ExportPage>, target: File, boxes:List<InputBox> = emptyList()): LongArray {
        val imageStarts = LongArray(pages.size)
        require(pages.isNotEmpty())
        require(boxes.isEmpty() || (pages.size==1 && !pages.first().lossless && boxes.size<=30))
        val base = 4 + 3 * pages.size
        val offsets = LongArray(base + boxes.size + if(boxes.isEmpty()) 0 else 2)
        val refs=boxes.indices.joinToString(" "){"${it+base} 0 R"}
        val form=if(boxes.isEmpty())"" else "/AcroForm << /Fields [$refs] /DA (/Helv 11 Tf 0 g) /DR << /Font << /Helv 3 0 R >> >> >> "
        val annots=if(boxes.isEmpty())"" else "/Annots [$refs] "
        val numbers = DecimalFormat("0.####", DecimalFormatSymbols(Locale.US))
        fun n(x: Double) = numbers.format(x)
        target.outputStream().buffered(65536).use { output ->
            with(Sink(output)) {
                fun start(id: Int) { offsets[id] = position; put("$id 0 obj\n") }
                put("%PDF-1.5\n%âãÏÓ\n")
                start(1)
                put("<< /Type /Catalog /Pages 2 0 R ${form}>>\nendobj\n")
                start(2)
                put("<< /Type /Pages /Count ${pages.size} /Kids [")
                pages.indices.forEach { put("${4 + it * 3} 0 R ") }
                put("] >>\nendobj\n")
                start(3)
                put("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>\nendobj\n")
                pages.forEachIndexed { index, page ->
                    val (image, width, height, words) = page
                    require(width > 0 && height > 0 && image.length() > 0)
                    require(page.widthPt.isFinite() && page.heightPt.isFinite() && page.widthPt >= .1f && page.heightPt >= .1f)
                    require(!page.lossless || words.isEmpty()) { "Redaction copies must never include text." }
                    val id = 4 + 3 * index
                    val scale = page.heightPt.toDouble() / height
                    val scaleX = page.widthPt.toDouble() / width
                    val w = n(width * scaleX)
                    val h = n(height * scale)
                    start(id)
                    put("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 $w $h] " +
                        "/Resources << /Font << /F 3 0 R >> /XObject << /Im ${id+1} 0 R >> >> " +
                        "${annots}/Contents ${id+2} 0 R >>\nendobj\n")
                    start(id + 1)
                    val length = image.length()
                    put("<< /Type /XObject /Subtype /Image /Width $width /Height $height /ColorSpace /DeviceRGB " +
                        "/BitsPerComponent 8 /Filter /${if(page.lossless || page.searchableRaster) "FlateDecode" else "DCTDecode"} /Length $length >>\nstream\n")
                    imageStarts[index] = position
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
                            val sx = (r-l) * scaleX / text.sumOf { advance(it) }
                            append("BT /F 1 Tf 3 Tr ${n(sx)} 0 0 ${n(size)} ${n(l*scaleX)} ${n((height-b)*scale+size*.2)} Tm (")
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
                if(boxes.isNotEmpty()) {
                    val sheet=pages.single()
                    val w=sheet.widthPt.toDouble()
                    val h=sheet.heightPt.toDouble()
                    val off=base+boxes.size
                    boxes.forEachIndexed { i,b ->
                        require(b.left>=0 && b.top>=0 && b.right<=1 && b.bottom<=1 && b.right>b.left && b.bottom>b.top)
                        val rect="${n(w*b.left)} ${n(h*(1-b.bottom))} ${n(w*b.right)} ${n(h*(1-b.top))}"
                        start(base+i)
                        val kind=if(b.checkbox) "/FT /Btn /V /Off /AS /Off /AP << /N << /Off $off 0 R /Yes ${off+1} 0 R >> >>"
                            else "/FT /Tx /DA (/Helv 0 Tf 0 g) /V ()"
                        put("<< /Type /Annot /Subtype /Widget /F 4 /P 4 0 R /Rect [$rect] /T (Field${i+1}) $kind /MK << /BC [0 0.38 0.35] >> /BS << /W 1 >> >>\nendobj\n")
                    }
                    for(i in 0..1) {
                        val tick=if(i==1)"0 0.38 0.35 RG 2 w 3 9 m 8 4 l 17 16 l S\n" else ""
                        val drawing="0 0.38 0.35 RG 1 w 0.5 0.5 19 19 re S\n$tick"
                        start(off+i)
                        put("<< /Type /XObject /Subtype /Form /BBox [0 0 20 20] /Resources << >> /Length ${drawing.length} >>\nstream\n${drawing}endstream\nendobj\n")
                    }
                }
                val xref = position
                put("xref\n0 ${offsets.size}\n0000000000 65535 f \n")
                for (i in 1 until offsets.size) put(offsets[i].toString().padStart(10, '0') + " 00000 n \n")
                put("trailer\n<< /Root 1 0 R /Size ${offsets.size} >>\nstartxref\n$xref\n%%EOF\n")
            }
        }
        return imageStarts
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
