// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WordTextTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun generatedDocxPreservesTextAndPageBreaks() {
        val file = folder.newFile("test.docx")
        writeTextDocument(file, listOf("Apple & Pear <€>\nA\tB", "Plan 2\u0000"))
        ZipFile(file).use { zip ->
            val parser = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            zip.entries().asSequence().forEach { parser.parse(zip.getInputStream(it)) }
            val xml = parser.parse(zip.getInputStream(zip.getEntry("word/document.xml")))
            assertEquals("Apple & Pear <€>ABPlan 2", xml.documentElement.textContent)
            assertEquals(1, xml.getElementsByTagName("w:tab").length)
            assertEquals(1, xml.getElementsByTagName("w:pageBreakBefore").length)
        }
    }

    @Test fun noTextIsNotAnEmptyOutput() {
        val file = folder.root.resolve("empty.docx")
        assertThrows(IllegalArgumentException::class.java) { writeTextDocument(file, listOf("", " ")) }
        assertFalse(file.exists())
    }
}
