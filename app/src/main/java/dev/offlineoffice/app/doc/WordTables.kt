// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler

/** Import literal text from body tables only. Keep blank slots for horizontally merged cells. */
internal suspend fun wordTablesToExcel(input: InputStream, cache: File, target: File) {
    val copy = File.createTempFile("tables-", ".docx", cache)
    try {
        copy.outputStream().use { out ->
            val chunk = ByteArray(65536)
            var remaining = 64 * 1024 * 1024
            while (true) {
                val n = input.read(chunk)
                if (n < 0) break
                remaining -= n
                require(remaining >= 0) { "Choose a DOCX up to 64 MiB." }
                out.write(chunk, 0, n)
            }
        }
        val tables = ZipFile(copy).use { zip ->
            val part = zip.getEntry("word/document.xml") ?: error("Choose an unencrypted DOCX with tables.")
            val out = ByteArrayOutputStream()
            zip.getInputStream(part).use { stream ->
                val chunk = ByteArray(16384)
                var total = 0
                while (true) {
                    val n = stream.read(chunk)
                    if (n < 0) break
                    total += n
                    require(total <= 8_388_608) { "Choose a smaller Word document." }
                    out.write(chunk, 0, n)
                }
            }
            val bytes = out.toByteArray()
            require(bytes.isNotEmpty()) { "Choose a smaller Word document." }
            readWordTables(bytes.toString(Charsets.UTF_8))
        }
        exportWorkbook(target, tables.size) { tables[it] }
    } finally {
        copy.delete()
    }
}

internal fun readWordTables(xml: String): List<List<List<String>>> {
    require(!xml.contains("<!DOCTYPE", ignoreCase = true) && '\u0000' !in xml) { "Unsupported Word XML." }
    val sheets = mutableListOf<List<List<String>>>()
    val parser = SAXParserFactory.newInstance().apply {
        isNamespaceAware = true
        runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
    }.newSAXParser()
    parser.parse(InputSource(xml.reader()), object : DefaultHandler() {
        var table: MutableList<List<String>>? = null
        var row: MutableList<String>? = null
        var cell: StringBuilder? = null
        var span = 1
        var reading = false
        var left = 200_000
        var depth = 0

        private fun word(uri: String) = uri == "http://schemas.openxmlformats.org/wordprocessingml/2006/main" ||
            uri == "http://purl.oclc.org/ooxml/wordprocessingml/main"

        private fun appendSlots(value: String, count: Int) {
            val cells = checkNotNull(row)
            require(count in 1..left && cells.size + count <= 16384) { "This table is too large for import." }
            left -= count
            cells.add(value)
            repeat(count - 1) { cells.add("") }
        }

        override fun startElement(uri: String, name: String, qName: String, attrs: Attributes) {
            require(++depth <= 128) { "Word document nesting is too deep." }
            if (!word(uri)) return
            when (name) {
                "tbl" -> {
                    require(table == null) { "Nested Word tables are unsupported. Flatten them before importing." }
                    require(sheets.size < 500) { "Import up to 500 tables at once." }
                    table = mutableListOf()
                }
                "tr" -> if (table != null) row = mutableListOf()
                "gridBefore" -> if (row != null) {
                    val count = attrs.getValue(uri, "val")?.toIntOrNull() ?: 0
                    if (count != 0) appendSlots("", count)
                }
                "tc" -> if (row != null) { cell = StringBuilder(); span = 1 }
                "gridSpan" -> span = attrs.getValue(uri, "val")?.toIntOrNull() ?: 1
                "t" -> reading = true
                "br", "cr" -> cell?.append('\n')
                "tab" -> cell?.append('\t')
            }
        }

        override fun characters(chars: CharArray, start: Int, length: Int) {
            if (reading) cell?.append(chars, start, length)
        }

        override fun endElement(uri: String, name: String, qName: String) {
            depth--
            if (!word(uri)) return
            when (name) {
                "t" -> reading = false
                "p" -> cell?.append('\n')
                "tc" -> {
                    cell?.let {
                        val text = it.toString().removeSuffix("\n")
                        require(text.length <= 32767) { "A cell exceeds Excel’s text limit." }
                        appendSlots(text, span)
                    }
                    cell = null
                }
                "tr" -> {
                    row?.let { if (it.isNotEmpty()) table?.add(it) }
                    row = null
                }
                "tbl" -> {
                    table?.let { if (it.isNotEmpty()) sheets.add(it) }
                    table = null
                }
            }
        }
    })
    require(sheets.any { it.any { row -> row.any { value -> value.isNotBlank() } } }) {
        "No text tables found in this DOCX. Choose a document with Word tables."
    }
    return sheets
}
