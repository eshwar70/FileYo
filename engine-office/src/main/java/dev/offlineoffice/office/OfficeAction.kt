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

    WORD_PAGE("Page","Paper, margins and orientation","text","PageDialog"),
    WORD_HEADER("Page","Enable headers on all pages","text","InsertPageHeader?On:bool=true"),
    WORD_FOOTER("Page","Enable footers on all pages","text","InsertPageFooter?On:bool=true"),
    WORD_COLUMNS("Page","Columns","text","FormatColumns"),
    WORD_COVER("Page","Title page","text","TitlePageDialog"),
    WORD_SPELL("Review","Spelling and grammar","text","SpellingAndGrammarDialog"),
    WORD_THEME("Page","Document theme","text","ThemeDialog"),
    WORD_IMAGE_POSITION("Picture","Position and size","text","TransformDialog"),
    WORD_COLUMN_WIDTH("Table","Column width","text","ColumnWidth"),
    WORD_ROW_HEIGHT("Table","Row height","text","RowHeight"),
    WORD_SELECT_TABLE("Table","Select table","text","SelectTable"),
    SHEET_HEADER("Sheet","Headers and footers","spreadsheet","EditHeaderAndFooter"),
    SHEET_RULES("Rules","New condition","spreadsheet","ConditionalFormatDialog"),
    SHEET_DATES("Rules","Date rule","spreadsheet","CondDateFormatDialog"),
    SHEET_COLORS("Rules","Color scale","spreadsheet","ColorScaleFormatDialog"),
    SHEET_BARS("Rules","Data bars","spreadsheet","DataBarFormatDialog"),
    SHEET_ICONS("Rules","Icon set","spreadsheet","IconSetFormatDialog"),
    SHEET_STYLE("Cells","Cell properties","spreadsheet","FormatCellDialog"),
    SLIDE_SIZE("Arrange","Position and size","presentation","TransformDialog"),
    SLIDE_FILL("Arrange","Fill style","presentation","FormatArea"),
    SLIDE_LINE("Arrange","Line style","presentation","FormatLine"),
    SLIDE_THEME("Slide","Theme settings","presentation","ThemeDialog"),
    SLIDE_RENAME("Slide","Rename slide","presentation","RenamePage"),
    SLIDE_HEADER("Slide","Header and footer","presentation","HeaderAndFooter"),
    LAYOUT_TOP("Layout","Two content areas above one","presentation","layout:16"),
    LAYOUT_STACK("Layout","Two stacked content areas","presentation","layout:14"),
    LAYOUT_FOUR("Layout","Four content areas","presentation","layout:18"),
    LAYOUT_SIX("Layout","Six content areas","presentation","layout:34"),
    LAYOUT_VERTICAL("Layout","Title with vertical text","presentation","layout:29"),
    LAYOUT_ASIDE("Layout","Two content areas beside one","presentation","layout:15"),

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
    SHAPE_RECTANGLE("Shapes", "Rectangle", "presentation", "BasicShapes.rectangle"),
    SHAPE_ROUNDED_RECTANGLE("Shapes", "Rounded rectangle", "presentation", "BasicShapes.round-rectangle"),
    SHAPE_SQUARE("Shapes", "Square", "presentation", "BasicShapes.quadrat"),
    SHAPE_CIRCLE("Shapes", "Circle", "presentation", "BasicShapes.circle"),
    SHAPE_OVAL("Shapes", "Oval", "presentation", "BasicShapes.ellipse"),
    SHAPE_TRIANGLE("Shapes", "Triangle", "presentation", "BasicShapes.isosceles-triangle"),
    SHAPE_RIGHT_TRIANGLE("Shapes", "Right triangle", "presentation", "BasicShapes.right-triangle"),
    SHAPE_DIAMOND("Shapes", "Diamond", "presentation", "BasicShapes.diamond"),
    SHAPE_PENTAGON("Shapes", "Pentagon", "presentation", "BasicShapes.pentagon"),
    SHAPE_HEXAGON("Shapes", "Hexagon", "presentation", "BasicShapes.hexagon"),
    SHAPE_STAR("Shapes", "Star", "presentation", "StarShapes.star5"),
    SHAPE_HEART("Shapes", "Heart", "presentation", "SymbolShapes.heart"),
    SHAPE_CLOUD("Shapes", "Cloud", "presentation", "SymbolShapes.cloud"),
    SHAPE_SPEECH_BUBBLE("Shapes", "Speech bubble", "presentation", "CalloutShapes.round-rectangular-callout"),
    SHAPE_THOUGHT_BUBBLE("Shapes", "Thought bubble", "presentation", "CalloutShapes.cloud-callout"),
    SHAPE_RIGHT_ARROW("Arrows", "Right arrow", "presentation", "ArrowShapes.right-arrow"),
    SHAPE_LEFT_ARROW("Arrows", "Left arrow", "presentation", "ArrowShapes.left-arrow"),
    SHAPE_UP_ARROW("Arrows", "Up arrow", "presentation", "ArrowShapes.up-arrow"),
    SHAPE_DOWN_ARROW("Arrows", "Down arrow", "presentation", "ArrowShapes.down-arrow"),
    SHAPE_TWO_WAY_ARROW("Arrows", "Two-way arrow", "presentation", "ArrowShapes.left-right-arrow"),
    SHAPE_CHEVRON("Arrows", "Chevron", "presentation", "ArrowShapes.chevron"),
    SHAPE_CONNECTOR("Arrows", "Connector", "presentation", "Connector"),
    SHAPE_ARROW_CONNECTOR("Arrows", "Arrow connector", "presentation", "ConnectorArrowEnd"),
    SHAPE_CURVED_CONNECTOR("Arrows", "Curved connector", "presentation", "ConnectorCurveArrowEnd"),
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
    UNGROUP("Arrange", "Ungroup objects", "presentation", "FormatUngroup"),

    TEXT_BOLD("Format", "Bold", "text", "Bold"),
    TEXT_ITALIC("Format", "Italic", "text", "Italic"),
    TEXT_UNDERLINE("Format", "Underline", "text", "Underline"),
    TEXT_STRIKEOUT("Format", "Strikethrough", "text", "Strikeout"),
    TEXT_FONTDIALOG("Format", "Font settings", "text", "FontDialog"),
    TEXT_FORMATPAINTBRUSH("Format", "Copy formatting", "text", "FormatPaintbrush"),
    TEXT_LEFTPARA("Paragraph", "Align left", "text", "LeftPara"),
    TEXT_CENTERPARA("Paragraph", "Center", "text", "CenterPara"),
    TEXT_RIGHTPARA("Paragraph", "Align right", "text", "RightPara"),
    TEXT_DEFAULTBULLET("Paragraph", "Bullets", "text", "DefaultBullet"),
    TEXT_DEFAULTNUMBERING("Paragraph", "Numbered list", "text", "DefaultNumbering"),
    TEXT_PARAGRAPHDIALOG("Paragraph", "Paragraph settings", "text", "ParagraphDialog"),
    TEXT_INSERTTABLE("Table", "Insert table", "text", "InsertTable"),
    TEXT_INSERTROWSAFTER("Table", "Row below", "text", "InsertRowsAfter"),
    TEXT_INSERTCOLUMNSAFTER("Table", "Column to right", "text", "InsertColumnsAfter"),
    TEXT_MERGECELLS("Table", "Merge cells", "text", "MergeCells"),
    TEXT_SPLITCELL("Table", "Split cell", "text", "SplitCell"),
    TEXT_TABLEDIALOG("Table", "Table properties", "text", "TableDialog"),
    TEXT_WRAPOFF("Picture", "No wrapping", "text", "WrapOff"),
    TEXT_WRAPIDEAL("Picture", "Optimal wrap", "text", "WrapIdeal"),
    TEXT_WRAPLEFT("Picture", "Wrap left", "text", "WrapLeft"),
    TEXT_WRAPRIGHT("Picture", "Wrap right", "text", "WrapRight"),
    SPREADSHEET_BOLD("Cells", "Bold", "spreadsheet", "Bold"),
    SPREADSHEET_WRAPTEXT("Cells", "Wrap text", "spreadsheet", "WrapText"),
    SPREADSHEET_AUTOSUM("Cells", "AutoSum", "spreadsheet", "AutoSum"),
    SPREADSHEET_INSERTROWSBEFORE("Cells", "Insert row above", "spreadsheet", "InsertRowsBefore"),
    SPREADSHEET_INSERTCOLUMNSBEFORE("Cells", "Insert column left", "spreadsheet", "InsertColumnsBefore"),
    SPREADSHEET_ROWHEIGHT("Cells", "Row height", "spreadsheet", "RowHeight"),
    SPREADSHEET_COLUMNWIDTH("Cells", "Column width", "spreadsheet", "ColumnWidth"),
    SPREADSHEET_SORTASCENDING("Cells", "Sort ascending", "spreadsheet", "SortAscending"),
    SPREADSHEET_SORTDESCENDING("Cells", "Sort descending", "spreadsheet", "SortDescending"),
    PRESENTATION_OBJECTALIGNLEFT("Align", "Align left", "presentation", "ObjectAlignLeft"),
    PRESENTATION_ALIGNCENTER("Align", "Center horizontally", "presentation", "AlignCenter"),
    PRESENTATION_OBJECTALIGNRIGHT("Align", "Align right", "presentation", "ObjectAlignRight"),
    PRESENTATION_ALIGNUP("Align", "Align top", "presentation", "AlignUp"),
    PRESENTATION_ALIGNMIDDLE("Align", "Center vertically", "presentation", "AlignMiddle"),
    PRESENTATION_ALIGNDOWN("Align", "Align bottom", "presentation", "AlignDown"),
    PRESENTATION_FLIPHORIZONTAL("Align", "Flip horizontally", "presentation", "FlipHorizontal"),
    PRESENTATION_FLIPVERTICAL("Align", "Flip vertically", "presentation", "FlipVertical"),
    PRESENTATION_LINE("Shapes", "Line", "presentation", "Line"),
    PRESENTATION_INSERTTABLE("Slide", "Insert table", "presentation", "InsertTable"),
    PRESENTATION_BOLD("Text", "Bold", "presentation", "Bold"),
    PRESENTATION_ITALIC("Text", "Italic", "presentation", "Italic"),
    PRESENTATION_UNDERLINE("Text", "Underline", "presentation", "Underline"),
    PRESENTATION_FONTDIALOG("Text", "Font settings", "presentation", "FontDialog");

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

internal fun numberScript(raw:String):String? {
    if(!Regex("""-?[0-9]{1,15}(?:\.[0-9]{1,14})?""").matches(raw) || raw.count {it.isDigit()}>15)return null
    return inEditor("spreadsheet","""
        if (app.file.textCursor.visible || map.formulabar?.isInEditMode()) return 'editing';
        map.sendUnoCommand('.uno:EnterString', {StringName:{type:'string',value:${JSONObject.quote(raw)}}})
    """.trimIndent())
}
