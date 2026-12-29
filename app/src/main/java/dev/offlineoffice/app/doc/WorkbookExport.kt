// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs

/** Coordinates are top-down, in page points or image pixels. */
internal data class TableWord(val text: String, val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val center get() = (top + bottom) / 2
    val height get() = (bottom - top).coerceAtLeast(1f)
}

internal fun inferTable(words: List<TableWord>): List<List<String>> {
    val sorted = words.filter { it.text.isNotBlank() }.sortedBy { it.center }
    if (sorted.isEmpty()) return emptyList()
    val height = sorted.map { it.height }.sorted()[sorted.size / 2]
    val lines = mutableListOf<MutableList<TableWord>>()
    for (word in sorted) {
        val last = lines.lastOrNull()
        if (last == null || word.center - last.first().center > 0.55f * height) lines.add(mutableListOf(word))
        else last.add(word)
    }
    val rows = lines.map { line ->
        val cells = mutableListOf<TableWord>()
        for (word in line.sortedBy { it.left }) {
            val last = cells.lastOrNull()
            val gap = word.left - (last?.right ?: 0f)
            if (last == null || gap > 0.85f * height || last.text.length > 4096) cells.add(word)
            else {
                val space = if (gap > .13f * height && !last.text.endsWith(' ') && !word.text.startsWith(' ')) " " else ""
                cells[cells.lastIndex] = last.copy(text = last.text + space + word.text, right = maxOf(last.right,word.right))
            }
        }
        cells
    }
    // Use the most common multi-cell row width. Align missing entries to the nearest
    // column in a complete row, accounting for both left- and right-aligned amounts.
    val width = rows.map { it.size }.filter { it in 2..128 }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
    val reference = rows.firstOrNull { it.size == width }
    return rows.map { row ->
        if (reference == null || row.size >= reference.size) row.map { it.text.trim() }
        else {
            var start = 0
            val values = MutableList(reference.size) { "" }
            row.forEachIndexed { i, cell ->
                val col = (start..reference.size - (row.size-i)).minByOrNull {
                    minOf(abs(reference[it].left - cell.left), abs(reference[it].right - cell.right))
                } ?: start
                values[col] = cell.text.trim()
                start = col + 1
            }
            values
        }
    }
}

private fun columnName(index: Int): String {
    var n = index + 1
    var result = ""
    while (n > 0) {
        n--
        result = ('A' + n % 26) + result
        n /= 26
    }
    return result
}

private val reservedEscape = Regex("_(?=x[0-9A-Fa-f]{4}_)")
private fun cellText(text: String): String {
    require(text.length <= 32767) { "A field exceeds Excel’s cell length limit. Split the field first." }
    return text.filter { (it >= ' ' && it < '\uFFFE') || it in "\n\r\t" }
        .replace(reservedEscape, "_x005F_")
        .replace("&", "&amp;").replace("<","&lt;").replace(">","&gt;")
}

private val forbiddenSheetChars = Regex("""[\\/?*\[\]:]""")
private fun sanitizeSheetName(raw: String, fallback: String, used: MutableSet<String>): String {
    val cleaned = raw.replace(forbiddenSheetChars, " ").trim().trim('\'').trim()
    val base = (if (cleaned.isEmpty()) fallback else cleaned).take(31).trimEnd()
    var candidate = base
    var suffix = 2
    while (!used.add(candidate.lowercase())) {
        val tag = " $suffix"
        candidate = base.take((31 - tag.length).coerceAtLeast(1)).trimEnd() + tag
        suffix++
    }
    return candidate
}

private fun xmlAttr(text: String): String =
    text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

/** All fields are literal strings. Preserve leading zeros and never execute imported formulas. */
internal suspend fun exportWorkbook(
    file: File,
    sheets: Int,
    sheetNames: List<String>? = null,
    readSheet: suspend (Int) -> List<List<String>>,
) {
    require(sheets in 1..500) { "Select 1 to 500 pages per workbook." }
    var anyText = false
    val main = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
    val pkg = "http://schemas.openxmlformats.org/package/2006"
    val rel = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    val usedNames = mutableSetOf<String>()
    val resolvedNames = (1..sheets).map { id ->
        val raw = sheetNames?.getOrNull(id - 1).orEmpty()
        sanitizeSheetName(raw, "Page $id", usedNames)
    }
    ZipOutputStream(file.outputStream().buffered()).use { zip ->
        fun xml(path: String, content: String) {
            zip.putNextEntry(ZipEntry(path))
            zip.write(content.toByteArray())
            zip.closeEntry()
        }
        val ids = 1..sheets
        val mime = "application/vnd.openxmlformats-officedocument.spreadsheetml"
        xml("[Content_Types].xml","""<Types xmlns="$pkg/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="$mime.sheet.main+xml"/>""" +
            ids.joinToString("") { """<Override PartName="/xl/worksheets/sheet$it.xml" ContentType="$mime.worksheet+xml"/>""" } + "</Types>")
        xml("_rels/.rels","""<Relationships xmlns="$pkg/relationships"><Relationship Id="rId1" Type="$rel/officeDocument" Target="xl/workbook.xml"/></Relationships>""")
        xml("xl/workbook.xml","""<workbook xmlns="$main" xmlns:r="$rel"><sheets>""" +
            ids.joinToString("") { """<sheet name="${xmlAttr(resolvedNames[it - 1])}" sheetId="$it" r:id="rId$it"/>""" } + "</sheets></workbook>")
        xml("xl/_rels/workbook.xml.rels","""<Relationships xmlns="$pkg/relationships">""" +
            ids.joinToString("") { """<Relationship Id="rId$it" Type="$rel/worksheet" Target="worksheets/sheet$it.xml"/>""" } + "</Relationships>")
        for (id in ids) {
            val rows = readSheet(id-1)
            require(rows.size <= 1_048_576) { "Too many rows for Excel." }
            zip.putNextEntry(ZipEntry("xl/worksheets/sheet$id.xml"))
            val out = zip.bufferedWriter()
            out.write("""<worksheet xmlns="$main"><sheetFormatPr defaultColWidth="21" defaultRowHeight="16"/><sheetData>""")
            rows.forEachIndexed { i, row ->
                require(row.size <= 16384) { "Too many columns for Excel." }
                out.write("""<row r="${i+1}">""")
                row.forEachIndexed { j, value ->
                    if (value.isNotBlank()) anyText = true
                    out.write("""<c r="${columnName(j)}${i+1}" t="inlineStr"><is><t xml:space="preserve">${cellText(value)}</t></is></c>""")
                }
                out.write("</row>")
            }
            out.write("</sheetData></worksheet>")
            out.flush()
            zip.closeEntry()
        }
    }
    require(anyText) { "No readable text found. Try a clearer image." }
}
