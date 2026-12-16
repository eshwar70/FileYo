// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.office

import org.json.JSONObject

/** The palette and the service share a closed list. No arbitrary script crosses the IPC boundary. */
enum class OfficeAction(
    val group: String,
    val label: String,
    val type: String,
    private val command: String,
) {
    TITLE("Style", "Title", "text", "style:Title"),
    HEADING1("Style", "Heading 1", "text", "style:Heading 1"),
    HEADING2("Style", "Heading 2", "text", "style:Heading 2"),
    HEADING3("Style", "Heading 3", "text", "style:Heading 3"),
    BODY("Style", "Body text", "text", "style:Text body"),
    PLAIN("Style", "Clear direct formatting", "text", "ResetAttributes"),
    PAGE_BREAK("Insert", "Page break", "text", "InsertPagebreak"),
    FOOTNOTE("Insert", "Footnote", "text", "InsertFootnote"),
    ENDNOTE("Insert", "Endnote", "text", "InsertEndnote"),
    PAGE_NUMBER("Insert", "Page number", "text", "InsertPageNumberField"),
    PAGE_COUNT("Insert", "Page count", "text", "InsertPageCountField"),
    DATE("Insert", "Date", "text", "InsertDateField"),
    TIME("Insert", "Time", "text", "InsertTimeField"),
    SINGLE("Spacing", "Single", "text", "SpacePara1"),
    COMPACT("Spacing", "1.15 lines", "text", "SpacePara115"),
    ONE_HALF("Spacing", "1.5 lines", "text", "SpacePara15"),
    DOUBLE("Spacing", "Double", "text", "SpacePara2"),
    UPPER("Case", "UPPERCASE", "text", "ChangeCaseToUpper"),
    LOWER("Case", "lowercase", "text", "ChangeCaseToLower"),
    SENTENCE("Case", "Sentence case", "text", "ChangeCaseToSentenceCase"),
    CAPITALIZE("Case", "Capitalize Words", "text", "ChangeCaseToTitleCase"),

    GENERAL("Number", "General", "spreadsheet", "NumberFormatStandard"),
    NUMBER("Number", "Number", "spreadsheet", "NumberFormatDecimal"),
    PERCENT("Number", "Percent", "spreadsheet", "NumberFormatPercent"),
    MONEY("Number", "Currency", "spreadsheet", "NumberFormatCurrency"),
    CALENDAR("Number", "Date", "spreadsheet", "NumberFormatDate"),
    CLOCK("Number", "Time", "spreadsheet", "NumberFormatTime"),
    MORE_DECIMALS("Number", "More decimals", "spreadsheet", "NumberFormatIncDecimals"),
    LESS_DECIMALS("Number", "Fewer decimals", "spreadsheet", "NumberFormatDecDecimals"),
    ABOVE("Insert", "Rows above", "spreadsheet", "InsertRowsBefore"),
    BELOW("Insert", "Rows below", "spreadsheet", "InsertRowsAfter"),
    LEFT("Insert", "Columns to the left", "spreadsheet", "InsertColumnsBefore"),
    RIGHT("Insert", "Columns to the right", "spreadsheet", "InsertColumnsAfter"),
    FILTER("Data", "Toggle filters", "spreadsheet", "DataFilterAutoFilter"),
    WRAP("Data", "Wrap text", "spreadsheet", "WrapText"),
    FREEZE("Data", "Freeze or unfreeze panes", "spreadsheet", "FreezePanes"),
    RECALC("Data", "Recalculate", "spreadsheet", "CalculateHard"),

    NEW_SLIDE("Slide", "New slide", "presentation", "insertPage"),
    DUPLICATE("Slide", "Duplicate slide", "presentation", "duplicatePage"),
    TEXT_BOX("Slide", "Text box", "presentation", "DrawText"),
    TITLE_SLIDE("Layout", "Title slide", "presentation", "layout:0"),
    CONTENT("Layout", "Title and content", "presentation", "layout:1"),
    COLUMNS("Layout", "Title and two columns", "presentation", "layout:3"),
    TITLE_ONLY("Layout", "Title only", "presentation", "layout:19"),
    BLANK("Layout", "Blank", "presentation", "layout:20"),
    FRONT("Arrange", "Bring to front", "presentation", "BringToFront"),
    UP("Arrange", "Bring forward", "presentation", "ObjectForwardOne"),
    DOWN("Arrange", "Send backward", "presentation", "ObjectBackOne"),
    BACK("Arrange", "Send to back", "presentation", "SendToBack"),
    GROUP("Arrange", "Group objects", "presentation", "FormatGroup"),
    UNGROUP("Arrange", "Ungroup objects", "presentation", "FormatUngroup");

    internal fun script(): String {
        val action = when {
            command.startsWith("style:") -> "map.applyStyle('${command.substringAfter(':')}', 'ParagraphStyles')"
            command.startsWith("layout:") -> "map.applyLayout('${command.substringAfter(':')}')"
            command == "insertPage" || command == "duplicatePage" -> "map.$command()"
            else -> "map.sendUnoCommand('.uno:$command')"
        }
        return inEditor(type, action)
    }
}

/** Shortcuts take A1 references only. More complex formulas go through the full formula bar. */
enum class SheetFunction(val description: String) {
    SUM("Add values"), AVERAGE("Average"), COUNT("Count numbers"), COUNTA("Count nonempty cells"),
    MAX("Largest value"), MIN("Smallest value"), MEDIAN("Median"), PRODUCT("Multiply values");

    fun formula(input: String): String? {
        val cells = input.split(':').map { it.trim().uppercase() }
        if (cells.size !in 1..2 || cells.any { coordinates(it) == null }) return null
        return "=$name(${cells.joinToString(":")})"
    }

    internal fun script(input: String): String {
        val value = requireNotNull(formula(input))
        val cells = input.split(':').map { checkNotNull(coordinates(it.trim().uppercase())) }
        val columns = cells.map { it.first }
        val rows = cells.map { it.second }
        // Check the live target at dispatch. A selection may have moved while the dialog was open.
        return inEditor("spreadsheet", """
            if (app.file.textCursor.visible || map.formulabar?.isInEditMode()) return 'editing';
            const target = app.calc.cellAddress;
            if (target && target.x + 1 >= ${columns.min()} && target.x + 1 <= ${columns.max()} &&
                target.y + 1 >= ${rows.min()} && target.y + 1 <= ${rows.max()}) return 'circular';
            map.sendUnoCommand('.uno:EnterString', {StringName:{type:'string', value:${JSONObject.quote(value)}}})
        """.trimIndent())
    }

    private fun coordinates(s: String): Pair<Int, Int>? {
        val (column, row) = cell.matchEntire(s)?.destructured ?: return null
        val number = column.fold(0) { n, letter -> n * 26 + (letter - 'A') + 1 }
        if (number > 16_384 || row.toInt() > 1_048_576) return null
        return number to row.toInt()
    }

    private companion object {
        val cell = Regex("""[$]?([A-Z]{1,3})[$]?([1-9][0-9]{0,6})""")
    }
}

internal fun inEditor(type: String, command: String): String =
    """(function () {
        const map = window.app && app.map;
        if (!map || !map.isEditMode() || map.getDocType() !== '$type') return false;
        if (map.uiManager.isUIBlocked() || map.dialog.hasOpenedDialog() || map.jsdialog?.hasDialogOpened()) return false;
        app.idleHandler.notifyActive();
        $command;
        return true;
    })()"""

// The same search service used for highlighting, with SearchItem.Command = REPLACE_ALL.
internal fun replaceAllScript(query: String, replacement: String): String =
    inEditor("text", "app.searchService.search(${JSONObject.quote(query)}, false, ${JSONObject.quote(replacement)}, 3)")
