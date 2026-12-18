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

    TRACK("Review", "Toggle track changes", "text", "trackChanges"),
    SHOW_CHANGES("Review", "Show or hide changes", "text", "ShowTrackedChanges"),
    NEXT_CHANGE("Review", "Next change", "text", "NextTrackedChange"),
    PREVIOUS_CHANGE("Review", "Previous change", "text", "PreviousTrackedChange"),
    ACCEPT_NEXT("Review", "Accept and go to next", "text", "AcceptTrackedChangeToNext"),
    REJECT_NEXT("Review", "Reject and go to next", "text", "RejectTrackedChangeToNext"),
    WORD_COMMENT("Review", "Add comment", "text", "insertComment"),
    CHECK_SPELLING("Review", "Toggle spell check", "text", "SpellOnline"),
    WORD_INDEX("Insert", "Table of contents or index", "text", "InsertMultiIndex"),
    COLUMN_BREAK("Insert", "Column break", "text", "InsertColumnBreak"),
    MORE_INDENT("Spacing", "Increase indent", "text", "IncrementIndent"),
    LESS_INDENT("Spacing", "Decrease indent", "text", "DecrementIndent"),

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

    SCIENTIFIC("Number", "Scientific", "spreadsheet", "NumberFormatScientific"),
    THOUSANDS("Number", "Thousands separator", "spreadsheet", "NumberFormatThousands"),
    DATE_CELL("Insert", "Current date", "spreadsheet", "InsertCurrentDate"),
    TIME_CELL("Insert", "Current time", "spreadsheet", "InsertCurrentTime"),
    SHEET_CHART("Insert", "Chart", "spreadsheet", "InsertObjectChart"),
    SHEET_COMMENT("Insert", "Comment", "spreadsheet", "insertComment"),
    SORT("Data", "Sort range", "spreadsheet", "DataSort"),
    VALIDATION("Data", "Data validation", "spreadsheet", "Validation"),
    DUPLICATES("Data", "Manage duplicates", "spreadsheet", "HandleDuplicateRecords"),
    SPLIT_TEXT("Data", "Text to columns", "spreadsheet", "TextToColumns"),
    PIVOT("Data", "Pivot table", "spreadsheet", "DataDataPilotRun"),
    CONDITIONS("Sheet", "Conditional formatting", "spreadsheet", "ConditionalFormatManagerDialog"),
    GRID("Sheet", "Toggle gridlines", "spreadsheet", "ToggleSheetGrid"),
    COPY_SHEET("Sheet", "Duplicate sheet", "spreadsheet", "DuplicateSheet"),
    FIT_COLUMN("Sheet", "Fit column width", "spreadsheet", "SetOptimalColumnWidthDirect"),

    NEW_SLIDE("Slide", "New slide", "presentation", "insertPage"),
    DUPLICATE("Slide", "Duplicate slide", "presentation", "duplicatePage"),
    TEXT_BOX("Slide", "Text box", "presentation", "DrawText"),
    HIDE_SLIDE("Slide", "Hide slide", "presentation", "hideSlide"),
    SHOW_SLIDE("Slide", "Show slide", "presentation", "showSlide"),
    SLIDE_COMMENT("Slide", "Add comment", "presentation", "insertComment"),
    SLIDE_NUMBER("Fields", "Slide number", "presentation", "InsertPageField"),
    SLIDE_COUNT("Fields", "Slide count", "presentation", "InsertPagesField"),
    SLIDE_TITLE("Fields", "Slide title", "presentation", "InsertPageTitleField"),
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

    val hotkey: String? get() = when (this) {
        NEXT_CHANGE -> "F8"
        PREVIOUS_CHANGE -> "F7"
        GRID -> "F8"
        else -> null
    }

    internal fun script(): String {
        val action = when {
            command.startsWith("style:") -> "map.applyStyle('${command.substringAfter(':')}', 'ParagraphStyles')"
            command.startsWith("layout:") -> "map.applyLayout('${command.substringAfter(':')}')"
            command == "trackChanges" -> """
                const tracking = map.stateChangeHandler.getItemValue('.uno:TrackChanges');
                map.sendUnoCommand(tracking === true || tracking === 'true' ?
                  '.uno:TrackChanges?TrackChanges:bool=false' : '.uno:TrackChangesInAllViews')
            """.trimIndent()
            command in listOf("insertPage", "duplicatePage", "hideSlide", "showSlide", "insertComment") -> "map.$command()"
            else -> "map.sendUnoCommand('.uno:$command')"
        }
        return inEditor(type, action)
    }
}

/** Shortcuts take A1 references only. More complex formulas go through the full formula bar. */
enum class SheetFunction(val description: String) {
    SUM("Add values"), AVERAGE("Average"), COUNT("Count numbers"), COUNTA("Count nonempty cells"),
    MAX("Largest value"), MIN("Smallest value"), MEDIAN("Median"), PRODUCT("Multiply values"),
    COUNTBLANK("Count blank cells"), STDEV("Sample standard deviation"), STDEVP("Population standard deviation"),
    VAR("Sample variance"), VARP("Population variance"), SUMSQ("Sum of squares"),
    GEOMEAN("Geometric mean"), HARMEAN("Harmonic mean"), MODE("Most common number"),
    AND("All conditions true"), OR("Any condition true");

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

/** Only intercept our own modified function keys in an active editor. */
internal val officeHotkeys by lazy {
    val cases = OfficeAction.entries.mapNotNull { action ->
        val key = action.hotkey ?: return@mapNotNull null
        "case '${action.type}:$key': handled = ${action.script()}; break;"
    }.joinToString("\n")
    """
        (function () {
          if (window.fileyoHotkeysInstalled) return;
          window.fileyoHotkeysInstalled = true;
          window.addEventListener('keydown', function (e) {
            if (!e.ctrlKey || !e.shiftKey || e.altKey || e.metaKey || e.repeat ||
                e.isComposing || e.defaultPrevented || !window.app || !app.map) return;
            let handled = false;
            switch (app.map.getDocType() + ':' + e.key) {
              $cases
            }
            if (handled === true) {
              e.preventDefault();
              e.stopImmediatePropagation();
            }
          }, true);
        })()
    """.trimIndent()
}
