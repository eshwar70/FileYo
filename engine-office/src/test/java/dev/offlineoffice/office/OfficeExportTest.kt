// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.office

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OfficeExportTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun incompleteOrUnsupportedExportKeepsDestination() {
        for (extension in listOf("pdf", "docx", "xlsx", "pptx", "unknown")) {
            val target = folder.newFile("existing.$extension")
            target.writeText("original")
            assertTrue(runCatching {
                writeOfficeExport(target) { file, _ -> file.writeText("%PDF-1.7\ntruncated") }
            }.isFailure)
            assertEquals("original", target.readText())
        }
        assertEquals(5, folder.root.list()?.size)
    }

    @Test fun validatedExportsReplaceDestination() {
        for ((ext, part) in mapOf("docx" to "word/document.xml", "xlsx" to "xl/workbook.xml",
            "pptx" to "ppt/presentation.xml", "pdf" to null)) {
            val target = File(folder.root, "existing.$ext").apply { writeText("original") }
            writeOfficeExport(target) { file, format ->
                assertEquals(ext, format)
                if (part == null) file.writeText("%PDF-1.7\n%%EOF\n")
                else ZipOutputStream(file.outputStream()).use { it.putNextEntry(ZipEntry(part)) }
            }
            assertTrue(target.length() > 8)
        }
    }
}
