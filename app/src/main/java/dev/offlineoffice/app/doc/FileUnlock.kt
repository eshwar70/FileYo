// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.StringReader
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.xml.sax.InputSource

/** Result of removing editing/protection locks from an unencrypted OOXML file. */
sealed interface UnlockResult {
    data class Unlocked(val removedLocks: List<String>, val partsModified: Int) : UnlockResult
    data class NoLocksFound(val message: String = "No editing locks found in this file.") : UnlockResult
    data class Error(val message: String) : UnlockResult
}

private val OLE2_MAGIC = byteArrayOf(
    0xD0.toByte(), 0xCF.toByte(), 0x11.toByte(), 0xE0.toByte(),
    0xA1.toByte(), 0xB1.toByte(), 0x1A.toByte(), 0xE1.toByte(),
)

private val WORD_EXTENSIONS = setOf("docx", "docm", "dotx", "dotm")
private val EXCEL_EXTENSIONS = setOf("xlsx", "xlsm", "xltx", "xltm")
private val POWERPOINT_EXTENSIONS = setOf("pptx", "pptm", "potx", "potm")

private const val MAX_XML_BYTES = 16L * 1024 * 1024
private const val MAX_ENTRIES = 10_000
private const val MAX_ENTRY_BYTES = 256L * 1024 * 1024
private const val MAX_TOTAL_BYTES = 512L * 1024 * 1024

private fun isSafeZipEntryName(name: String): Boolean {
    if (name.isEmpty() || name.length > 1024) return false
    if (name.startsWith('/') || '\\' in name || '\u0000' in name) return false
    return name.split('/').none { it == ".." }
}

private data class LockSpec(val localName: String, val description: (String) -> String)

private fun isOle2Package(file: File): Boolean {
    if (!file.isFile || file.length() < OLE2_MAGIC.size) return false
    return runCatching {
        file.inputStream().use { input ->
            val header = ByteArray(OLE2_MAGIC.size)
            val read = input.read(header)
            read == OLE2_MAGIC.size && header.contentEquals(OLE2_MAGIC)
        }
    }.getOrDefault(false)
}

private fun lockSpecsFor(ext: String, entryName: String): List<LockSpec> = when {
    ext in WORD_EXTENSIONS && entryName == "word/settings.xml" -> listOf(
        LockSpec("documentProtection") { path -> "Document editing protection ($path)" },
    )
    ext in EXCEL_EXTENSIONS && entryName == "xl/workbook.xml" -> listOf(
        LockSpec("workbookProtection") { path -> "Workbook structure/window protection ($path)" },
    )
    ext in EXCEL_EXTENSIONS && entryName.startsWith("xl/worksheets/") && entryName.endsWith(".xml") -> listOf(
        LockSpec("sheetProtection") { path -> "Sheet protection ($path)" },
    )
    ext in POWERPOINT_EXTENSIONS && entryName == "ppt/presentation.xml" -> listOf(
        LockSpec("modifyVerifier") { path -> "Modify protection verifier ($path)" },
    )
    else -> emptyList()
}

private fun isKnownProtectionPart(ext: String, entryName: String): Boolean =
    lockSpecsFor(ext, entryName).isNotEmpty()

private fun readBoundedEntry(zip: ZipFile, entry: ZipEntry, maxBytes: Long): ByteArray {
    zip.getInputStream(entry).use { input ->
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16384)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            require(total <= maxBytes) { "XML part ${entry.name} is too large to process safely." }
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}

private fun parseXmlSafe(xmlBytes: ByteArray): Document {
    val xml = xmlBytes.decodeToString(throwOnInvalidSequence = true)
    require(!xml.contains("<!DOCTYPE", ignoreCase = true) && '\u0000' !in xml) {
        "Unsupported XML document type or invalid content."
    }
    val factory = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        isExpandEntityReferences = false
        runCatching { setFeature(javax.xml.XMLConstants.FEATURE_SECURE_PROCESSING, true) }
        runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
    }
    val builder = factory.newDocumentBuilder()
    builder.setEntityResolver { _, _ -> throw IOException("External XML entities are not supported.") }
    return builder.parse(InputSource(StringReader(xml)))
}

private fun serializeXml(doc: Document): ByteArray {
    val factory = TransformerFactory.newInstance().apply {
        runCatching { setFeature(javax.xml.XMLConstants.FEATURE_SECURE_PROCESSING, true) }
    }
    val transformer = factory.newTransformer().apply {
        setOutputProperty(OutputKeys.ENCODING, "UTF-8")
        setOutputProperty(OutputKeys.INDENT, "no")
    }
    val out = ByteArrayOutputStream()
    transformer.transform(DOMSource(doc), StreamResult(out))
    return out.toByteArray()
}

private fun findMatchingElements(doc: Document, localName: String): List<Element> {
    val nodes = doc.getElementsByTagNameNS("*", localName)
    return List(nodes.length) { nodes.item(it) as Element }
}

/**
 * Inspects an OOXML file and returns human-readable descriptions of any editing or protection
 * locks found. Returns an empty list if the file has no such locks, is unreadable, or is not
 * an unencrypted OOXML package.
 */
fun inspectOfficeLocks(file: File): List<String> {
    if (!file.isFile || isOle2Package(file)) return emptyList()
    val ext = file.extension.lowercase()
    if (ext !in WORD_EXTENSIONS && ext !in EXCEL_EXTENSIONS && ext !in POWERPOINT_EXTENSIONS) {
        return emptyList()
    }
    return runCatching {
        val found = mutableListOf<String>()
        ZipFile(file).use { zip ->
            val entries = zip.entries()
            var entryCount = 0
            while (entries.hasMoreElements()) {
                entryCount++
                if (entryCount > MAX_ENTRIES) break
                val entry = entries.nextElement()
                if (!isSafeZipEntryName(entry.name)) continue
                val specs = lockSpecsFor(ext, entry.name)
                if (specs.isEmpty()) continue
                val bytes = readBoundedEntry(zip, entry, MAX_XML_BYTES)
                if (bytes.isEmpty()) continue
                val doc = parseXmlSafe(bytes)
                for (spec in specs) {
                    if (findMatchingElements(doc, spec.localName).isNotEmpty()) {
                        found += spec.description(entry.name)
                    }
                }
            }
        }
        found
    }.getOrDefault(emptyList())
}

/**
 * Removes editing/protection locks from an unencrypted OOXML file (`source`) and writes the
 * unlocked copy atomically to `target`.
 *
 * Only affected XML parts are rewritten; all other ZIP entries are copied raw to preserve
 * formatting, formulas, charts, and embedded media.
 */
fun removeOfficeLocks(source: File, target: File): UnlockResult {
    if (!source.isFile) {
        return UnlockResult.Error("Source file does not exist.")
    }
    if (isOle2Package(source)) {
        return UnlockResult.Error(
            "This file is encrypted (not just edit-locked). Open it with its password in the Office editor, or use the PDF unlock tool for encrypted PDFs.",
        )
    }
    val ext = source.extension.lowercase()
    if (ext !in WORD_EXTENSIONS && ext !in EXCEL_EXTENSIONS && ext !in POWERPOINT_EXTENSIONS) {
        return UnlockResult.Error(
            "Unsupported file format (.${ext.ifEmpty { "unknown" }}). Only OOXML files (.docx, .docm, .dotx, .dotm, .xlsx, .xlsm, .xltx, .xltm, .pptx, .pptm, .potx, .potm) are supported.",
        )
    }

    val parent = target.absoluteFile.parentFile ?: return UnlockResult.Error("Invalid destination folder.")
    if (!parent.exists() && !parent.mkdirs()) {
        return UnlockResult.Error("Could not create destination folder.")
    }

    val removedLocks = mutableListOf<String>()
    var partsModified = 0
    val modifiedParts = linkedMapOf<String, ByteArray>()

    try {
        ZipFile(source).use { zip ->
            // First pass: inspect and rewrite only affected XML parts in memory.
            val entries = zip.entries()
            var entryCount = 0
            while (entries.hasMoreElements()) {
                entryCount++
                require(entryCount <= MAX_ENTRIES) { "Archive contains too many entries to process safely." }
                val entry = entries.nextElement()
                require(isSafeZipEntryName(entry.name)) { "Archive contains an unsafe entry path." }
                if (!isKnownProtectionPart(ext, entry.name)) continue
                val specs = lockSpecsFor(ext, entry.name)
                val bytes = readBoundedEntry(zip, entry, MAX_XML_BYTES)
                if (bytes.isEmpty()) continue
                val doc = parseXmlSafe(bytes)
                var changed = false
                for (spec in specs) {
                    val elements = findMatchingElements(doc, spec.localName)
                    if (elements.isEmpty()) continue
                    for (el in elements) {
                        el.parentNode?.removeChild(el)
                    }
                    removedLocks += spec.description(entry.name)
                    changed = true
                }
                if (changed) {
                    modifiedParts[entry.name] = serializeXml(doc)
                    partsModified++
                }
            }

            if (partsModified == 0) {
                return UnlockResult.NoLocksFound()
            }

            val temp = File.createTempFile("unlock-", ".tmp", parent)
            try {
                ZipOutputStream(temp.outputStream().buffered()).use { out ->
                    val allEntries = zip.entries()
                    var totalCopied = 0L
                    val buf = ByteArray(16384)
                    while (allEntries.hasMoreElements()) {
                        val entry = allEntries.nextElement()
                        val updated = modifiedParts[entry.name]
                        if (updated != null) {
                            totalCopied += updated.size
                            require(totalCopied <= MAX_TOTAL_BYTES) { "Expanded archive exceeds safe size limit." }
                            val newEntry = ZipEntry(entry.name).apply {
                                if (entry.time != -1L) time = entry.time
                                if (entry.comment != null) comment = entry.comment
                            }
                            out.putNextEntry(newEntry)
                            out.write(updated)
                            out.closeEntry()
                        } else {
                            val copyEntry = ZipEntry(entry.name).apply {
                                if (entry.time != -1L) time = entry.time
                                if (entry.comment != null) comment = entry.comment
                                if (entry.extra != null) extra = entry.extra
                                method = entry.method
                            }
                            if (entry.isDirectory) {
                                out.putNextEntry(copyEntry)
                                out.closeEntry()
                            } else if (copyEntry.method == ZipEntry.STORED) {
                                val remaining = minOf(MAX_ENTRY_BYTES, MAX_TOTAL_BYTES - totalCopied)
                                val data = readBoundedEntry(zip, entry, remaining)
                                totalCopied += data.size
                                val crc = CRC32().apply { update(data) }.value
                                copyEntry.size = data.size.toLong()
                                copyEntry.compressedSize = data.size.toLong()
                                copyEntry.crc = crc
                                out.putNextEntry(copyEntry)
                                out.write(data)
                                out.closeEntry()
                            } else {
                                out.putNextEntry(copyEntry)
                                zip.getInputStream(entry).use { input ->
                                    var entryBytes = 0L
                                    while (true) {
                                        val n = input.read(buf)
                                        if (n < 0) break
                                        entryBytes += n
                                        totalCopied += n
                                        require(entryBytes <= MAX_ENTRY_BYTES && totalCopied <= MAX_TOTAL_BYTES) {
                                            "Expanded archive exceeds safe size limit."
                                        }
                                        out.write(buf, 0, n)
                                    }
                                }
                                out.closeEntry()
                            }
                        }
                    }
                }

                // Verify the resulting ZIP is readable and contains the expected parts.
                ZipFile(temp).use { check ->
                    val verifyEntries = check.entries()
                    var count = 0
                    while (verifyEntries.hasMoreElements()) {
                        val e = verifyEntries.nextElement()
                        count++
                        if (e.name in modifiedParts) {
                            val data = readBoundedEntry(check, e, MAX_XML_BYTES)
                            parseXmlSafe(data)
                        }
                    }
                    check(count > 0) { "Resulting archive is empty." }
                }

                if (!temp.renameTo(target)) {
                    target.delete()
                    if (!temp.renameTo(target)) {
                        return UnlockResult.Error("Could not write the unlocked file to the destination.")
                    }
                }
            } finally {
                if (temp.exists()) temp.delete()
            }
        }
    } catch (e: Exception) {
        return UnlockResult.Error(e.message ?: "Could not read or unlock this Office file.")
    }

    return UnlockResult.Unlocked(removedLocks = removedLocks, partsModified = partsModified)
}
