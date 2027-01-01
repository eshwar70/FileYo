// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui.viewers.text

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.key
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import dev.offlineoffice.app.ui.LoadingShimmer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.offlineoffice.app.text.CsvParser
import dev.offlineoffice.app.ui.LocalAmoled
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private class CsvTable(val rows: List<List<String>>, val columns: Int)
private class Detail(val row: Int, val column: Int, val text: String)

private const val PAGE_SIZE = 16
private const val MAX_CELL_CHARS = 300

/** Read-only grid of a CSV/TSV text. The first record is shown as a sticky header. */
@Composable
fun CsvTableView(text: String) {
    val table by produceState<CsvTable?>(null, text) {
        value = withContext(Dispatchers.Default) {
            val delimiter = CsvParser.detectDelimiter(text)
            val rows = CsvParser.parse(text, delimiter)
            CsvTable(rows, rows.maxOfOrNull { it.size } ?: 0)
        }
    }
    val t = table ?: return Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingShimmer() }
    if (t.rows.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("No rows") }
        return
    }
    var first by remember(t) { mutableStateOf(0) }
    var detail by remember(t) { mutableStateOf<Detail?>(null) }
    val end = minOf(first + PAGE_SIZE, t.columns)
    val widths = remember(t, first) {
        (first until end).map { c ->
            val chars = t.rows.asSequence().take(500).maxOfOrNull { r -> r.getOrNull(c)?.length ?: 0 } ?: 0
            (chars * 8 + 24).coerceIn(56, 320).dp
        }
    }
    val numberWidth = (t.rows.size.toString().length * 9 + 20).dp
    val totalWidth = numberWidth + widths.fold(0.dp) { a, b -> a + b }
    Column(Modifier.fillMaxSize()) {
        Text("Table preview · Tap a cell to read its full value", Modifier.padding(8.dp), style = MaterialTheme.typography.labelMedium)
        if (t.columns > PAGE_SIZE) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                TextButton(enabled = first > 0, onClick = { first -= PAGE_SIZE }) { Text("Previous") }
                Text("${first + 1}–$end of ${t.columns}", Modifier.weight(1f), textAlign = TextAlign.Center)
                TextButton(enabled = end < t.columns, onClick = { first = end }) { Text("Next") }
            }
        }
        val state = androidx.compose.foundation.lazy.rememberLazyListState()
        key(first) {
            Box(Modifier.fillMaxSize().horizontalScroll(rememberScrollState())) {
                LazyColumn(Modifier.width(totalWidth).fillMaxHeight(), state = state) {
                    stickyHeader {
                        CsvRow(1, t.rows[0], first, widths, numberWidth) { detail = it }
                    }
                    itemsIndexed(t.rows.subList(1, t.rows.size)) { i, row ->
                        CsvRow(i + 2, row, first, widths, numberWidth) { detail = it }
                    }
                }
            }
        }
    }
    detail?.let { selected ->
        AlertDialog(
            onDismissRequest = { detail = null },
            title = { Text("Row ${selected.row} · Column ${selected.column}") },
            text = {
                val parts = remember(selected) { dev.offlineoffice.app.text.cellParts(selected.text) }
                if (parts.isEmpty()) Text("Empty cell")
                else LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    itemsIndexed(parts) { _, part -> SelectionContainer { Text(part) } }
                }
            },
            confirmButton = { TextButton(onClick = { detail = null }) { Text("Close") } },
        )
    }
}

@Composable
private fun CsvRow(number: Int, cells: List<String>, first: Int, widths: List<Dp>, numberWidth: Dp, show: (Detail) -> Unit) {
    val header = number == 1
    val colors = MaterialTheme.colorScheme
    val amoled = LocalAmoled.current
    val bg = when {
        header && amoled -> Color(0xFF0E1319)
        header -> colors.surfaceContainerHigh
        else -> colors.surface
    }
    val gutterBg = if (amoled) Color(0xFF0A0E13) else colors.surfaceContainer
    val style = MaterialTheme.typography.bodySmall.let { if (header) it.copy(fontWeight = FontWeight.SemiBold) else it }
    Row(Modifier.background(bg).height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
        Text(
            number.toString(),
            Modifier.width(numberWidth).fillMaxHeight().background(gutterBg)
                .border(0.5.dp, colors.outlineVariant).padding(horizontal = 6.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.End,
        )
        widths.forEachIndexed { c, w ->
            val value = cells.getOrNull(first + c).orEmpty()
            Text(
                if (value.length > MAX_CELL_CHARS) value.take(MAX_CELL_CHARS) + "…" else value,
                Modifier.width(w).fillMaxHeight().clickable { show(Detail(number, first + c + 1, value)) }.border(0.5.dp, colors.outlineVariant).padding(horizontal = 6.dp, vertical = 4.dp),
                style = style,
                color = colors.onSurface,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
