// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileUnlockTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun writeZip(file: File, entries: Map<String, ByteArray>, storedKeys: Set<String> = emptySet()) {
        ZipOutputStream(file.outputStream().buffered()).use { zip ->
            for ((name, bytes) in entries) {
                val entry = ZipEntry(name)
                if (name in storedKeys) {
                    entry.method = ZipEntry.STORED
                    entry.size = bytes.size.toLong()
                    entry.compressedSize = bytes.size.toLong()
                    entry.crc = CRC32().apply { update(bytes) }.value
                }
                zip.putNextEntry(entry)
                zip.write(bytes)
                zip.closeEntry()
            }
        }
    }

    private fun readEntryText(file: File, name: String): String =
        ZipFile(file).use { zip ->
            zip.getInputStream(zip.getEntry(name)).use { it.readBytes().toString(Charsets.UTF_8) }
        }

    private fun readEntryBytes(file: File, name: String): ByteArray =
        ZipFile(file).use { zip ->
            zip.getInputStream(zip.getEntry(name)).use { it.readBytes() }
        }

    @Test
    fun docxRemovesSelfClosingDocumentProtectionAndPreservesMedia() {
        val src = tempFolder.newFile("locked.docx")
        val dst = File(tempFolder.root, "unlocked.docx")
        val media = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
        val settings = """<?xml version="1.0" encoding="UTF-8"?>
            |<w:settings xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
            |  <w:documentProtection w:edit="readOnly" w:enforcement="1" w:hash="abc=="/>
            |  <w:defaultTabStop w:val="720"/>
            |</w:settings>""".trimMargin()
        val document = """<?xml version="1.0" encoding="UTF-8"?>
            |<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body><w:p><w:r><w:t>Hello</w:t></w:r></w:p></w:body></w:document>""".trimMargin()

        writeZip(
            src,
            mapOf(
                "word/settings.xml" to settings.toByteArray(),
                "word/document.xml" to document.toByteArray(),
                "word/media/image1.bin" to media,
            ),
            storedKeys = setOf("word/media/image1.bin"),
        )

        val locks = inspectOfficeLocks(src)
        assertEquals(1, locks.size)
        assertTrue(locks[0].contains("word/settings.xml"))

        val result = removeOfficeLocks(src, dst)
        assertTrue(result is UnlockResult.Unlocked)
        result as UnlockResult.Unlocked
        assertEquals(1, result.partsModified)
        assertEquals(1, result.removedLocks.size)

        val newSettings = readEntryText(dst, "word/settings.xml")
        assertFalse(newSettings.contains("documentProtection"))
        assertTrue(newSettings.contains("defaultTabStop"))
        assertEquals(document, readEntryText(dst, "word/document.xml"))
        assertArrayEquals(media, readEntryBytes(dst, "word/media/image1.bin"))
        assertTrue(inspectOfficeLocks(dst).isEmpty())
    }

    @Test
    fun docxRemovesPairedDocumentProtectionTag() {
        val src = tempFolder.newFile("paired.docx")
        val dst = File(tempFolder.root, "paired-unlocked.docx")
        val settings = """<?xml version="1.0" encoding="UTF-8"?>
            |<w:settings xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
            |  <w:documentProtection w:edit="comments" w:enforcement="1"><w:extra/></w:documentProtection>
            |  <w:zoom w:percent="100"/>
            |</w:settings>""".trimMargin()
        writeZip(src, mapOf("word/settings.xml" to settings.toByteArray()))

        val result = removeOfficeLocks(src, dst)
        assertTrue(result is UnlockResult.Unlocked)
        val newSettings = readEntryText(dst, "word/settings.xml")
        assertFalse(newSettings.contains("documentProtection"))
        assertTrue(newSettings.contains("zoom"))
    }

    @Test
    fun xlsxRemovesWorkbookAndMultipleSheetProtections() {
        val src = tempFolder.newFile("locked.xlsx")
        val dst = File(tempFolder.root, "unlocked.xlsx")
        val workbook = """<?xml version="1.0" encoding="UTF-8"?>
            |<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
            |  <workbookProtection lockStructure="1" workbookPassword="1234"/>
            |  <sheets><sheet name="A" sheetId="1"/><sheet name="B" sheetId="2"/></sheets>
            |</workbook>""".trimMargin()
        val sheet1 = """<?xml version="1.0" encoding="UTF-8"?>
            |<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
            |  <sheetData><row r="1"><c r="A1"><v>42</v></c></row></sheetData>
            |  <sheetProtection sheet="1" objects="1" scenarios="1"/>
            |</worksheet>""".trimMargin()
        val sheet2 = """<?xml version="1.0" encoding="UTF-8"?>
            |<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
            |  <sheetData><row r="1"><c r="A1"><v>99</v></c></row></sheetData>
            |  <sheetProtection sheet="1" password="ABCD"/>
            |</worksheet>""".trimMargin()
        val sheet3 = """<?xml version="1.0" encoding="UTF-8"?>
            |<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
            |  <sheetData><row r="1"><c r="A1"><v>7</v></c></row></sheetData>
            |</worksheet>""".trimMargin()

        writeZip(
            src,
            mapOf(
                "xl/workbook.xml" to workbook.toByteArray(),
                "xl/worksheets/sheet1.xml" to sheet1.toByteArray(),
                "xl/worksheets/sheet2.xml" to sheet2.toByteArray(),
                "xl/worksheets/sheet3.xml" to sheet3.toByteArray(),
            ),
        )

        val locks = inspectOfficeLocks(src)
        assertEquals(3, locks.size)

        val result = removeOfficeLocks(src, dst)
        assertTrue(result is UnlockResult.Unlocked)
        result as UnlockResult.Unlocked
        assertEquals(3, result.partsModified)
        assertEquals(3, result.removedLocks.size)

        assertFalse(readEntryText(dst, "xl/workbook.xml").contains("workbookProtection"))
        assertFalse(readEntryText(dst, "xl/worksheets/sheet1.xml").contains("sheetProtection"))
        assertFalse(readEntryText(dst, "xl/worksheets/sheet2.xml").contains("sheetProtection"))
        assertEquals(sheet3, readEntryText(dst, "xl/worksheets/sheet3.xml"))
        assertTrue(inspectOfficeLocks(dst).isEmpty())
    }

    @Test
    fun pptxRemovesModifyVerifier() {
        val src = tempFolder.newFile("locked.pptx")
        val dst = File(tempFolder.root, "unlocked.pptx")
        val presentation = """<?xml version="1.0" encoding="UTF-8"?>
            |<p:presentation xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
            |  <p:sldIdLst/>
            |  <p:modifyVerifier cryptProviderType="rsaAES" hashData="xyz=="/>
            |</p:presentation>""".trimMargin()
        writeZip(src, mapOf("ppt/presentation.xml" to presentation.toByteArray()))

        assertEquals(1, inspectOfficeLocks(src).size)
        val result = removeOfficeLocks(src, dst)
        assertTrue(result is UnlockResult.Unlocked)
        val updated = readEntryText(dst, "ppt/presentation.xml")
        assertFalse(updated.contains("modifyVerifier"))
        assertTrue(updated.contains("sldIdLst"))
        assertTrue(inspectOfficeLocks(dst).isEmpty())
    }

    @Test
    fun alreadyUnlockedFileReturnsNoLocksFound() {
        val src = tempFolder.newFile("clean.docx")
        val dst = File(tempFolder.root, "clean-out.docx")
        val settings = """<?xml version="1.0" encoding="UTF-8"?>
            |<w:settings xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
            |  <w:defaultTabStop w:val="720"/>
            |</w:settings>""".trimMargin()
        writeZip(src, mapOf("word/settings.xml" to settings.toByteArray()))

        assertTrue(inspectOfficeLocks(src).isEmpty())
        val result = removeOfficeLocks(src, dst)
        assertTrue(result is UnlockResult.NoLocksFound)
        assertFalse(dst.exists())
    }

    @Test
    fun ole2EncryptedPackageReturnsClearError() {
        val src = tempFolder.newFile("encrypted.docx")
        val dst = File(tempFolder.root, "encrypted-out.docx")
        src.writeBytes(
            byteArrayOf(
                0xD0.toByte(), 0xCF.toByte(), 0x11.toByte(), 0xE0.toByte(),
                0xA1.toByte(), 0xB1.toByte(), 0x1A.toByte(), 0xE1.toByte(),
                0, 0, 0, 0,
            ),
        )

        assertTrue(inspectOfficeLocks(src).isEmpty())
        val result = removeOfficeLocks(src, dst)
        assertTrue(result is UnlockResult.Error)
        result as UnlockResult.Error
        assertTrue(result.message.contains("encrypted", ignoreCase = true))
        assertFalse(dst.exists())
    }

    @Test
    fun invalidNonZipFileReturnsError() {
        val src = tempFolder.newFile("invalid.docx")
        val dst = File(tempFolder.root, "invalid-out.docx")
        src.writeText("not a zip archive at all")

        assertTrue(inspectOfficeLocks(src).isEmpty())
        val result = removeOfficeLocks(src, dst)
        assertTrue(result is UnlockResult.Error)
        assertFalse(dst.exists())
    }
}
