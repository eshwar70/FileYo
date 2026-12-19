// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import java.io.File
import java.util.zip.ZipFile

/** Supply a classic PyMuPDF PDF with one direct JPEG, output ZIP and original JPEG. */
fun main(args:Array<String>) {
    val result=File(args[1])
    val original=File(args[2]).readBytes()
    val b=File(args[0]).readBytes()
    check(b.inputStream().use { extractJpegs(it,result) }==1)
    ZipFile(result).use { zip ->
        check(zip.getInputStream(zip.getEntry("image-1.jpg")).use { it.readBytes() }.contentEquals(original))
    }
    val tmp=File.createTempFile("malformed-",".zip")
    try {
        fun reject(bytes:ByteArray) {
            check(runCatching { extractJpegs(bytes.inputStream(),tmp) }.exceptionOrNull() is IllegalArgumentException)
        }
        reject(b.copyOf(b.size/2))
        val text=String(b,Charsets.ISO_8859_1)
        for((field,bad) in listOf(
            "/DCTDecode" to "/XYZDecode",
            "/Length ${original.size}" to "/Length ${"0".repeat(original.size.toString().length)}",
            "/Root" to "/Prev",
            "/Root 1 0 R" to "/Encrypt   ",
            "/Image" to "/Other"
        )) {
            check(field in text && field.length==bad.length)
            reject(text.replace(field,bad).toByteArray(Charsets.ISO_8859_1))
        }
    } finally { tmp.delete() }
    println("PASS JPEG byte equality and six malformed/unsupported cases")
}
