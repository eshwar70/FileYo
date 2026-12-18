// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

/** Semicolons separate output files, commas concatenate ranges, descending ranges reverse pages. */
internal fun parsePageGroups(input: String, count: Int): List<List<Int>> {
    require(count > 0) { "This PDF has no pages." }
    if (input.isBlank()) return listOf((0 until count).toList())
    require(input.length <= 2048 && input.count { it == ';' } < 100) { "Choose up to 100 outputs." }
    var total = 0
    fun index(raw: String): Int {
        val n = raw.trim().toIntOrNull() ?: error("Enter page numbers or ranges such as 1-3,5.")
        require(n in 1..count) { "Choose pages between 1 and $count." }
        return n-1
    }
    return input.split(';').map { group ->
        group.split(',').flatMap { item ->
            val ends = item.split('-',limit=2)
            val start = index(ends.first())
            val end = index(ends.last())
            total += kotlin.math.abs(end-start)+1
            require(total in 1..20000) { "Select fewer than 20,001 pages." }
            if (end<start) (start downTo end).toList() else (start..end).toList()
        }
    }
}
