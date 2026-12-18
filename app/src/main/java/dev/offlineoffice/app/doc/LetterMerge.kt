// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import dev.offlineoffice.app.text.CsvParser

internal data class LetterMerge(val keys: List<String>, val records: List<List<String>>) {
    fun letters(template: String, preview: Boolean = false): List<String> {
        val field = Regex("""\{\{([^{}]+)\}\}""")
        require(template.length in 1..20000 && field.containsMatchIn(template)) { "Include a {{column}} from your CSV." }
        val unknown = field.findAll(template).map { it.groupValues[1] }.firstOrNull { it !in keys }
        require(unknown == null) { "Unknown column · $unknown" }
        var budget = 1_000_000
        return (if (preview) records.take(1) else records).map { row ->
            budget -= template.length
            require(budget >= 0) { "Use a smaller batch of letters." }
            field.replace(template) {
                val value = row[keys.indexOf(it.groupValues[1])]
                budget -= value.length
                require(budget >= 0) { "Use a smaller batch of letters." }
                value
            }
        }
    }

    companion object {
        fun parse(text: String): LetterMerge {
            val rows = CsvParser.parse(text,maxRows=502)
            require(rows.size in 2..501) { "Include a header and 1–500 rows." }
            val keys = rows.first().map { it.trim() }
            require(keys.size in 1..100 && keys.distinct().size == keys.size &&
                keys.none { it.isBlank() || it.length>80 || '{' in it || '}' in it }) {
                "Use up to 100 distinct column names without braces."
            }
            val records = rows.drop(1)
            require(records.all { it.size == keys.size }) { "Every row must match the header width." }
            return LetterMerge(keys,records)
        }
    }
}

internal fun LetterMerge.select(selection:String):LetterMerge {
    if(selection.isBlank()) return this
    val chosen=linkedSetOf<Int>()
    selection.split(',').forEach {
        val pair=it.trim().split('-')
        val first=pair.first().trim().toIntOrNull()
        val last=pair.last().trim().toIntOrNull()
        require(first!=null && last!=null && pair.size<=2 && first in 1..records.size && last in first..records.size) {
            "Choose rows 1 through ${records.size}."
        }
        chosen.addAll(first..last)
    }
    return copy(records=chosen.map { records[it-1] })
}
