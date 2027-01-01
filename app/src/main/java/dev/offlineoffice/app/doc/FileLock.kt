// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.StringReader
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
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

/** Result of applying editing/protection locks to an unencrypted OOXML file. */
sealed interface LockResult {
    data class Locked(val appliedLocks: List<String>, val partsModified: Int) : LockResult
    data class Error(val message: String) : LockResult
}

private val LOCK_OLE2_MAGIC = byteArrayOf(
    0xD0.toByte(), 0xCF.toByte(), 0x11.toByte(), 0xE0.toByte(),
    0xA1.toByte(), 0xB1.toByte(), 0x1A.toByte(), 0xE1.toByte(),
)

private val LOCK_WORD_EXTENSIONS = setOf("docx", "docm", "dotx", "dotm")
private val LOCK_EXCEL_EXTENSIONS = setOf("xlsx", "xlsm", "xltx", "xltm")
private val LOCK_POWERPOINT_EXTENSIONS = setOf("pptx", "pptm", "potx", "potm")

private const val WORD_NS = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
private const val SHEET_NS = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
private const val PRES_NS = "http://schemas.openxmlformats.org/presentationml/2006/main"
private const val LOCK_SPIN_COUNT = 100_000
private const val LOCK_MAX_XML_BYTES = 16L * 1024 * 1024
private const val LOCK_MAX_ENTRIES = 10_000
private const val LOCK_MAX_ENTRY_BYTES = 256L * 1024 * 1024
private const val LOCK_MAX_TOTAL_BYTES = 512L * 1024 * 1024

private fun isSafeZipEntryNameLock(name: String): Boolean {
    if (name.isEmpty() || name.length > 1024) return false
    if (name.startsWith('/') || '\\' in name || '\u0000' in name) return false
    return name.split('/').none { it == ".." }
}

private data class PasswordHash(val saltBase64: String, val hashBase64: String, val spinCount: Int)

private fun hashOoxmlPassword(password: String, spinCount: Int = LOCK_SPIN_COUNT): PasswordHash {
    val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
    val digest = MessageDigest.getInstance("SHA-512")
    val passwordBytes = password.toByteArray(Charsets.UTF_16LE)
    var hash: ByteArray
    try {
        digest.update(salt)
        digest.update(passwordBytes)
        hash = digest.digest()
    } finally {
        passwordBytes.fill(0)
    }
    val iter = ByteArray(4)
    for (i in 0 until spinCount) {
        iter[0] = (i and 0xFF).toByte()
        iter[1] = ((i ushr 8) and 0xFF).toByte()
        iter[2] = ((i ushr 16) and 0xFF).toByte()
        iter[3] = ((i ushr 24) and 0xFF).toByte()
        digest.reset()
        digest.update(hash)
        digest.update(iter)
        hash = digest.digest()
    }
    val enc = Base64.getEncoder()
    return PasswordHash(enc.encodeToString(salt), enc.encodeToString(hash), spinCount)
}

private fun isOle2Encrypted(file: File): Boolean {
    if (!file.isFile || file.length() < LOCK_OLE2_MAGIC.size) return false
    return runCatching {
        file.inputStream().use { input ->
            val header = ByteArray(LOCK_OLE2_MAGIC.size)
            val read = input.read(header)
            read == LOCK_OLE2_MAGIC.size && header.contentEquals(LOCK_OLE2_MAGIC)
        }
    }.getOrDefault(false)
}

private fun readEntryBounded(zip: ZipFile, entry: ZipEntry, maxBytes: Long): ByteArray {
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

private fun parseXmlSafeLock(xmlBytes: ByteArray): Document {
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

private fun serializeXmlLock(doc: Document): ByteArray {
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

private fun findElementsByLocalName(doc: Document, localName: String): List<Element> {
    val nodes = doc.getElementsByTagNameNS("*", localName)
    return List(nodes.length) { nodes.item(it) as Element }
}

private fun removeExistingElements(doc: Document, localName: String) {
    for (el in findElementsByLocalName(doc, localName)) {
        el.parentNode?.removeChild(el)
    }
}

private fun qualifiedName(root: Element, localName: String, defaultPrefix: String?): String {
    val prefix = root.prefix
    return when {
        !prefix.isNullOrEmpty() -> "$prefix:$localName"
        !defaultPrefix.isNullOrEmpty() -> "$defaultPrefix:$localName"
        else -> localName
    }
}

private fun setWordAttr(el: Element, prefix: String, name: String, value: String) {
    val qName = if (prefix.isNotEmpty()) "$prefix:$name" else name
    if (prefix.isNotEmpty()) {
        el.setAttributeNS(WORD_NS, qName, value)
    } else {
        el.setAttribute(name, value)
    }
}

private fun applyWordLock(doc: Document, hash: PasswordHash?) {
    val root = doc.documentElement
    removeExistingElements(doc, "documentProtection")
    val prefix = root.prefix ?: "w"
    val el = doc.createElementNS(WORD_NS, qualifiedName(root, "documentProtection", "w"))
    setWordAttr(el, prefix, "edit", "readOnly")
    setWordAttr(el, prefix, "enforcement", "1")
    if (hash != null) {
        setWordAttr(el, prefix, "cryptProviderType", "rsaAES")
        setWordAttr(el, prefix, "cryptAlgorithmClass", "hash")
        setWordAttr(el, prefix, "cryptAlgorithmType", "typeAny")
        setWordAttr(el, prefix, "cryptAlgorithmSid", "14")
        setWordAttr(el, prefix, "cryptSpinCount", hash.spinCount.toString())
        setWordAttr(el, prefix, "hash", hash.hashBase64)
        setWordAttr(el, prefix, "salt", hash.saltBase64)
    }
    root.appendChild(el)
}

private fun applyWorkbookLock(doc: Document, hash: PasswordHash?) {
    val root = doc.documentElement
    removeExistingElements(doc, "workbookProtection")
    val ns = root.namespaceURI ?: SHEET_NS
    val el = doc.createElementNS(ns, qualifiedName(root, "workbookProtection", null))
    el.setAttribute("lockStructure", "1")
    if (hash != null) {
        el.setAttribute("workbookAlgorithmName", "SHA-512")
        el.setAttribute("workbookHashValue", hash.hashBase64)
        el.setAttribute("workbookSaltValue", hash.saltBase64)
        el.setAttribute("workbookSpinCount", hash.spinCount.toString())
    }
    val sheets = findElementsByLocalName(doc, "sheets").firstOrNull()
    if (sheets != null && sheets.parentNode === root) {
        root.insertBefore(el, sheets)
    } else {
        root.appendChild(el)
    }
}

private fun applySheetLock(doc: Document, hash: PasswordHash?) {
    val root = doc.documentElement
    removeExistingElements(doc, "sheetProtection")
    val ns = root.namespaceURI ?: SHEET_NS
    val el = doc.createElementNS(ns, qualifiedName(root, "sheetProtection", null))
    el.setAttribute("sheet", "1")
    el.setAttribute("objects", "1")
    el.setAttribute("scenarios", "1")
    if (hash != null) {
        el.setAttribute("algorithmName", "SHA-512")
        el.setAttribute("hashValue", hash.hashBase64)
        el.setAttribute("saltValue", hash.saltBase64)
        el.setAttribute("spinCount", hash.spinCount.toString())
    }
    root.appendChild(el)
}

private fun applyPresentationLock(doc: Document, hash: PasswordHash?) {
    val root = doc.documentElement
    removeExistingElements(doc, "modifyVerifier")
    val ns = root.namespaceURI ?: PRES_NS
    val el = doc.createElementNS(ns, qualifiedName(root, "modifyVerifier", "p"))
    if (hash != null) {
        el.setAttribute("cryptProviderType", "rsaAES")
        el.setAttribute("cryptAlgorithmClass", "hash")
        el.setAttribute("cryptAlgorithmType", "typeAny")
        el.setAttribute("cryptAlgorithmSid", "14")
        el.setAttribute("spinCount", hash.spinCount.toString())
        el.setAttribute("saltData", hash.saltBase64)
        el.setAttribute("hashData", hash.hashBase64)
    } else {
        el.setAttribute("cryptProviderType", "rsaAES")
        el.setAttribute("cryptAlgorithmClass", "hash")
        el.setAttribute("cryptAlgorithmType", "typeAny")
        el.setAttribute("cryptAlgorithmSid", "14")
        el.setAttribute("spinCount", LOCK_SPIN_COUNT.toString())
    }
    root.appendChild(el)
}

/**
 * Applies editing/protection locks to an unencrypted OOXML file (`source`) and writes the
 * protected copy atomically to `target`.
 *
 * If [password] is non-null and non-empty, the protection element includes an OOXML SHA-512
 * password hash with a random 16-byte salt and 100,000 spin iterations.
 *
 * All unaffected ZIP entries are copied raw to preserve formatting, formulas, charts, and media.
 */
fun applyOfficeLocks(source: File, target: File, password: String? = null): LockResult {
    if (!source.isFile) {
        return LockResult.Error("Source file does not exist.")
    }
    if (isOle2Encrypted(source)) {
        return LockResult.Error(
            "This file is already encrypted. Remove encryption before applying an editing lock.",
        )
    }
    val ext = source.extension.lowercase()
    if (ext !in LOCK_WORD_EXTENSIONS && ext !in LOCK_EXCEL_EXTENSIONS && ext !in LOCK_POWERPOINT_EXTENSIONS) {
        return LockResult.Error(
            "Unsupported file format (.${ext.ifEmpty { "unknown" }}). Only OOXML files (.docx, .docm, .dotx, .dotm, .xlsx, .xlsm, .xltx, .xltm, .pptx, .pptm, .potx, .potm) are supported.",
        )
    }

    val parent = target.absoluteFile.parentFile ?: return LockResult.Error("Invalid destination folder.")
    if (!parent.exists() && !parent.mkdirs()) {
        return LockResult.Error("Could not create destination folder.")
    }

    val hash = password?.takeIf { it.isNotEmpty() }?.let { hashOoxmlPassword(it) }
    val appliedLocks = mutableListOf<String>()
    val modifiedParts = linkedMapOf<String, ByteArray>()

    try {
        ZipFile(source).use { zip ->
            val entries = zip.entries()
            var entryCount = 0
            while (entries.hasMoreElements()) {
                entryCount++
                require(entryCount <= LOCK_MAX_ENTRIES) { "Archive contains too many entries to process safely." }
                val entry = entries.nextElement()
                val name = entry.name
                require(isSafeZipEntryNameLock(name)) { "Archive contains an unsafe entry path." }
                when {
                    ext in LOCK_WORD_EXTENSIONS && name == "word/settings.xml" -> {
                        val doc = parseXmlSafeLock(readEntryBounded(zip, entry, LOCK_MAX_XML_BYTES))
                        applyWordLock(doc, hash)
                        modifiedParts[name] = serializeXmlLock(doc)
                        appliedLocks += "Document editing protection ($name)"
                    }
                    ext in LOCK_EXCEL_EXTENSIONS && name == "xl/workbook.xml" -> {
                        val doc = parseXmlSafeLock(readEntryBounded(zip, entry, LOCK_MAX_XML_BYTES))
                        applyWorkbookLock(doc, hash)
                        modifiedParts[name] = serializeXmlLock(doc)
                        appliedLocks += "Workbook structure protection ($name)"
                    }
                    ext in LOCK_EXCEL_EXTENSIONS && name.startsWith("xl/worksheets/") && name.endsWith(".xml") -> {
                        val doc = parseXmlSafeLock(readEntryBounded(zip, entry, LOCK_MAX_XML_BYTES))
                        applySheetLock(doc, hash)
                        modifiedParts[name] = serializeXmlLock(doc)
                        appliedLocks += "Sheet protection ($name)"
                    }
                    ext in LOCK_POWERPOINT_EXTENSIONS && name == "ppt/presentation.xml" -> {
                        val doc = parseXmlSafeLock(readEntryBounded(zip, entry, LOCK_MAX_XML_BYTES))
                        applyPresentationLock(doc, hash)
                        modifiedParts[name] = serializeXmlLock(doc)
                        appliedLocks += "Modify protection verifier ($name)"
                    }
                }
            }

            if (modifiedParts.isEmpty()) {
                return LockResult.Error("Could not find a supported settings or workbook part to lock.")
            }

            val temp = File.createTempFile("lock-", ".tmp", parent)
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
                            require(totalCopied <= LOCK_MAX_TOTAL_BYTES) { "Expanded archive exceeds safe size limit." }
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
                                val remaining = minOf(LOCK_MAX_ENTRY_BYTES, LOCK_MAX_TOTAL_BYTES - totalCopied)
                                val data = readEntryBounded(zip, entry, remaining)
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
                                        require(entryBytes <= LOCK_MAX_ENTRY_BYTES && totalCopied <= LOCK_MAX_TOTAL_BYTES) {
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

                // Verify the resulting ZIP is readable and all modified XML parts parse cleanly.
                ZipFile(temp).use { check ->
                    val verifyEntries = check.entries()
                    var count = 0
                    while (verifyEntries.hasMoreElements()) {
                        val e = verifyEntries.nextElement()
                        count++
                        if (e.name in modifiedParts) {
                            parseXmlSafeLock(readEntryBounded(check, e, LOCK_MAX_XML_BYTES))
                        }
                    }
                    check(count > 0) { "Resulting archive is empty." }
                }

                if (!temp.renameTo(target)) {
                    target.delete()
                    if (!temp.renameTo(target)) {
                        return LockResult.Error("Could not write the locked file to the destination.")
                    }
                }
            } finally {
                if (temp.exists()) temp.delete()
            }
        }
    } catch (e: Exception) {
        return LockResult.Error(e.message ?: "Could not read or lock this Office file.")
    }

    return LockResult.Locked(appliedLocks = appliedLocks, partsModified = modifiedParts.size)
}
