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

class FileLockTest {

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
    fun docxLockAndUnlockRoundTripWithoutPassword() {
        val src = tempFolder.newFile("plain.docx")
        val locked = File(tempFolder.root, "locked.docx")
        val unlocked = File(tempFolder.root, "unlocked.docx")
        val media = byteArrayOf(10, 20, 30, 40)
        val settings = """<?xml version="1.0" encoding="UTF-8"?>
            |<w:settings xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
            |  <w:defaultTabStop w:val="720"/>
            |</w:settings>""".trimMargin()
        val document = """<?xml version="1.0" encoding="UTF-8"?>
            |<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body><w:p><w:r><w:t>Hello</w:t></w:r></w:p></w:body></w:document>""".trimMargin()

        writeZip(
            src,
            mapOf(
                "word/settings.xml" to settings.toByteArray(),
                "word/document.xml" to document.toByteArray(),
                "word/media/pic.bin" to media,
            ),
            storedKeys = setOf("word/media/pic.bin"),
        )

        assertTrue(inspectOfficeLocks(src).isEmpty())

        val lockResult = applyOfficeLocks(src, locked)
        assertTrue(lockResult is LockResult.Locked)
        lockResult as LockResult.Locked
        assertEquals(1, lockResult.partsModified)

        val lockedSettings = readEntryText(locked, "word/settings.xml")
        assertTrue(lockedSettings.contains("documentProtection"))
        assertTrue(lockedSettings.contains("readOnly"))
        assertTrue(lockedSettings.contains("enforcement=\"1\""))
        assertEquals(document, readEntryText(locked, "word/document.xml"))
        assertArrayEquals(media, readEntryBytes(locked, "word/media/pic.bin"))

        val foundLocks = inspectOfficeLocks(locked)
        assertEquals(1, foundLocks.size)
        assertTrue(foundLocks[0].contains("word/settings.xml"))

        val unlockResult = removeOfficeLocks(locked, unlocked)
        assertTrue(unlockResult is UnlockResult.Unlocked)
        assertTrue(inspectOfficeLocks(unlocked).isEmpty())
        assertFalse(readEntryText(unlocked, "word/settings.xml").contains("documentProtection"))
    }

    @Test
    fun docxLockWithPasswordWritesSha512AttributesAndReplacesExisting() {
        val src = tempFolder.newFile("existing.docx")
        val locked = File(tempFolder.root, "pw-locked.docx")
        val unlocked = File(tempFolder.root, "pw-unlocked.docx")
        val settings = """<?xml version="1.0" encoding="UTF-8"?>
            |<w:settings xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
            |  <w:documentProtection w:edit="comments" w:enforcement="1"/>
            |  <w:zoom w:percent="100"/>
            |</w:settings>""".trimMargin()
        writeZip(src, mapOf("word/settings.xml" to settings.toByteArray()))

        val lockResult = applyOfficeLocks(src, locked, password = "secret-password")
        assertTrue(lockResult is LockResult.Locked)

        val lockedSettings = readEntryText(locked, "word/settings.xml")
        assertEquals(1, Regex("documentProtection").findAll(lockedSettings).count())
        assertTrue(lockedSettings.contains("rsaAES"))
        assertTrue(lockedSettings.contains("cryptAlgorithmSid=\"14\""))
        assertTrue(lockedSettings.contains("cryptSpinCount=\"100000\""))
        assertTrue(lockedSettings.contains("hash="))
        assertTrue(lockedSettings.contains("salt="))
        assertFalse(lockedSettings.contains("comments"))

        assertEquals(1, inspectOfficeLocks(locked).size)
        assertTrue(removeOfficeLocks(locked, unlocked) is UnlockResult.Unlocked)
        assertTrue(inspectOfficeLocks(unlocked).isEmpty())
    }

    @Test
    fun xlsxLockAndUnlockRoundTripWithPassword() {
        val src = tempFolder.newFile("book.xlsx")
        val locked = File(tempFolder.root, "book-locked.xlsx")
        val unlocked = File(tempFolder.root, "book-unlocked.xlsx")
        val workbook = """<?xml version="1.0" encoding="UTF-8"?>
            |<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
            |  <sheets><sheet name="Data" sheetId="1"/></sheets>
            |</workbook>""".trimMargin()
        val sheet1 = """<?xml version="1.0" encoding="UTF-8"?>
            |<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
            |  <sheetData><row r="1"><c r="A1"><v>42</v></c></row></sheetData>
            |</worksheet>""".trimMargin()
        val sheet2 = """<?xml version="1.0" encoding="UTF-8"?>
            |<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
            |  <sheetData><row r="1"><c r="A1"><v>7</v></c></row></sheetData>
            |</worksheet>""".trimMargin()

        writeZip(
            src,
            mapOf(
                "xl/workbook.xml" to workbook.toByteArray(),
                "xl/worksheets/sheet1.xml" to sheet1.toByteArray(),
                "xl/worksheets/sheet2.xml" to sheet2.toByteArray(),
            ),
        )

        val lockResult = applyOfficeLocks(src, locked, password = "sheet-pw")
        assertTrue(lockResult is LockResult.Locked)
        lockResult as LockResult.Locked
        assertEquals(3, lockResult.partsModified)

        val wb = readEntryText(locked, "xl/workbook.xml")
        assertTrue(wb.contains("workbookProtection"))
        assertTrue(wb.contains("lockStructure=\"1\""))
        assertTrue(wb.contains("SHA-512"))

        val s1 = readEntryText(locked, "xl/worksheets/sheet1.xml")
        assertTrue(s1.contains("sheetProtection"))
        assertTrue(s1.contains("sheet=\"1\""))
        assertTrue(s1.contains("objects=\"1\""))
        assertTrue(s1.contains("scenarios=\"1\""))
        assertTrue(s1.contains("SHA-512"))

        assertEquals(3, inspectOfficeLocks(locked).size)
        val unlockResult = removeOfficeLocks(locked, unlocked)
        assertTrue(unlockResult is UnlockResult.Unlocked)
        unlockResult as UnlockResult.Unlocked
        assertEquals(3, unlockResult.partsModified)
        assertTrue(inspectOfficeLocks(unlocked).isEmpty())
    }

    @Test
    fun pptxLockAndUnlockRoundTrip() {
        val src = tempFolder.newFile("deck.pptx")
        val locked = File(tempFolder.root, "deck-locked.pptx")
        val unlocked = File(tempFolder.root, "deck-unlocked.pptx")
        val presentation = """<?xml version="1.0" encoding="UTF-8"?>
            |<p:presentation xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
            |  <p:sldIdLst/>
            |</p:presentation>""".trimMargin()
        writeZip(src, mapOf("ppt/presentation.xml" to presentation.toByteArray()))

        val lockResult = applyOfficeLocks(src, locked, password = "deck-pw")
        assertTrue(lockResult is LockResult.Locked)
        val updated = readEntryText(locked, "ppt/presentation.xml")
        assertTrue(updated.contains("modifyVerifier"))
        assertTrue(updated.contains("saltData="))
        assertTrue(updated.contains("hashData="))

        assertEquals(1, inspectOfficeLocks(locked).size)
        assertTrue(removeOfficeLocks(locked, unlocked) is UnlockResult.Unlocked)
        assertTrue(inspectOfficeLocks(unlocked).isEmpty())
    }

    @Test
    fun rejectsOle2AndInvalidAndUnsupportedFiles() {
        val ole2 = tempFolder.newFile("encrypted.docx").apply {
            writeBytes(
                byteArrayOf(
                    0xD0.toByte(), 0xCF.toByte(), 0x11.toByte(), 0xE0.toByte(),
                    0xA1.toByte(), 0xB1.toByte(), 0x1A.toByte(), 0xE1.toByte(),
                    0, 0, 0, 0,
                ),
            )
        }
        val out = File(tempFolder.root, "out.docx")
        assertTrue(applyOfficeLocks(ole2, out) is LockResult.Error)
        assertFalse(out.exists())

        val badZip = tempFolder.newFile("bad.docx").apply { writeText("not a zip") }
        assertTrue(applyOfficeLocks(badZip, out) is LockResult.Error)

        val unsupported = tempFolder.newFile("notes.txt").apply { writeText("hello") }
        assertTrue(applyOfficeLocks(unsupported, File(tempFolder.root, "out.txt")) is LockResult.Error)
    }
}
