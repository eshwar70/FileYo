// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.office

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.UUID
import java.util.zip.ZipFile

/** A failed conversion must leave an existing destination intact. */
internal inline fun writeOfficeExport(target: File, write: (File, String) -> Unit) {
    val format = target.extension.lowercase()
    val part = when (format) {
        "docx" -> "word/document.xml"
        "xlsx" -> "xl/workbook.xml"
        "pptx" -> "ppt/presentation.xml"
        "odt", "ods", "odp" -> "content.xml"
        "pdf" -> null
        else -> throw IllegalArgumentException("Unsupported format")
    }
    val staged = File(target.parentFile, "folio-${UUID.randomUUID()}.$format")
    try {
        write(staged, format)
        if (part == null) {
            RandomAccessFile(staged, "r").use { pdf ->
                if (pdf.length() < 5) throw IOException("Incomplete PDF export")
                val header = ByteArray(5)
                pdf.readFully(header)
                val tail = ByteArray(minOf(pdf.length(), 1024L).toInt())
                pdf.seek(pdf.length() - tail.size)
                pdf.readFully(tail)
                if (header.decodeToString() != "%PDF-" || "%%EOF" !in tail.decodeToString())
                    throw IOException("Incomplete PDF export")
            }
        } else ZipFile(staged).use { archive ->
            if (archive.getEntry(part) == null) throw IOException("This format is unavailable.")
        }
        if (!staged.renameTo(target)) throw IOException("Could not replace the destination")
    } finally {
        staged.delete()
    }
}
