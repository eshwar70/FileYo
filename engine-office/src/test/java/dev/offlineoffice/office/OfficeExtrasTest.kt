package dev.offlineoffice.office

import org.junit.Assert.*
import org.junit.Test

class OfficeExtrasTest {
    @Test fun shortcutsAreScopedAndNonDestructive() {
        val shortcuts = OfficeAction.entries.filter { it.hotkey != null }
        assertEquals(shortcuts.size, shortcuts.distinctBy { it.type to it.hotkey }.size)
        assertTrue("e.ctrlKey" in officeHotkeys && "e.shiftKey" in officeHotkeys && "e.repeat" in officeHotkeys)
        for (entry in shortcuts) {
            assertTrue(entry.script() in officeHotkeys)
            assertTrue("map.isEditMode()" in entry.script())
        }
        assertFalse("AcceptTrackedChange" in officeHotkeys || "RejectTrackedChange" in officeHotkeys)
    }

    @Test fun engineCommandsArePresentInBundledEditor() {
        val bundle = java.io.File("../third_party/lok/assets/dist/bundle.js")
        if (!bundle.isFile) return
        val source = bundle.readText().replace("\\\n","")
        val actionNames = Regex("[.]uno:([A-Za-z0-9]+)")
        for (action in OfficeAction.entries) {
            for (match in actionNames.findAll(action.script())) {
                assertTrue(match.value, source.contains(match.value))
            }
        }
    }

    @Test fun slideShapesUseCompleteBundledInsertionCommands() {
        val actions = OfficeAction.entries.filter { it.name.startsWith("SHAPE_") }
        assertEquals(24, actions.size)
        assertEquals(actions.size, actions.distinctBy { it.script() }.size)
        val bundle = java.io.File("../third_party/lok/assets/dist/bundle.js")
        val source = if (bundle.isFile) bundle.readText().replace("\\\n", "") else null
        for (action in actions) {
            assertEquals("presentation", action.type)
            assertTrue(action.group in setOf("Shapes", "Arrows"))
            val command = action.script().substringAfter("map.sendUnoCommand('.uno:").substringBefore("')")
            assertTrue(command.matches(Regex("[A-Za-z0-9.-]+")))
            if (source != null) assertTrue(command, source.contains("uno:\"$command\""))
        }
    }

    @Test fun expandedFormulaReferences() {
        assertEquals("=STDEV(B3:C12)", SheetFunction.STDEV.formula("b3:c12"))
        assertEquals("=COUNTBLANK(A1:A2)", SheetFunction.COUNTBLANK.formula("a1:A2"))
        assertNull(SheetFunction.SUMSQ.formula("SUM(A1)"))
    }
}
