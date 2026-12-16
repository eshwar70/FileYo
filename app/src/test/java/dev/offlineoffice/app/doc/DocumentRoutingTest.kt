// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class DocumentRoutingTest {
    @Test fun extensionsWinEvenWithIncorrectMime() {
        val examples = mapOf(
            DocumentKind.WORD to listOf("doc", "DOCX", "DotM", "docm"),
            DocumentKind.SPREADSHEET to listOf("xls", "XLSX", "xltm", "xlsm"),
            DocumentKind.PRESENTATION to listOf("ppt", "PPTX", "ppsx", "potm", "ppsm"),
            DocumentKind.PDF to listOf("Pdf"),
            DocumentKind.CSV to listOf("csv"),
        )
        for ((kind, suffixes) in examples) {
            for (suffix in suffixes) {
                val (name, mime) = DocumentKind.resolve("Final.2026.$suffix ", "application/zip", "application/msword")
                assertEquals("Final.2026.$suffix", name)
                assertEquals(kind, DocumentKind.detect(name, mime))
            }
        }
    }

    @Test fun inferExactSuffixForUnnamedAttachments() {
        val examples = mapOf(
            "application/msword" to "doc",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document" to "docx",
            "application/x-msexcel" to "xls",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" to "xlsx",
            "application/vnd.ms-powerpoint" to "ppt",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation" to "pptx",
            "application/vnd.ms-powerpoint.slideshow.macroEnabled.12" to "ppsm",
            "application/pdf" to "pdf",
        )
        for ((mime, suffix) in examples) {
            val (name, type) = DocumentKind.resolve("123", "application/octet-stream", " $mime; charset=UTF-8")
            assertEquals("123.$suffix", name)
            assertEquals(mime.lowercase(), type)
            assertEquals(DocumentKind.detect(name, null), DocumentKind.detect(null, type))
        }
    }

    @Test fun perFileMimeOutranksSharedBatchMime() {
        val (name, type) = DocumentKind.resolve("item.bin", "APPLICATION/X-PDF", "application/msword")
        assertEquals("item.bin.pdf", name)
        assertEquals(DocumentKind.PDF, DocumentKind.detect(name, type))
    }

    @Test fun unrelatedBinariesAreUnsupported() {
        for (mime in listOf("application/zip", "application/octet-stream", "application/*", "text/*", "*/*", null)) {
            val (name, type) = DocumentKind.resolve("not_a_document.docx.exe", mime, null)
            assertNull(DocumentKind.detect(name, type))
        }
    }

    @Test fun providerNamesRemainSingleBoundedComponents() {
        assertEquals("Untitled", DocumentKind.safeName(".."))
        val path = DocumentKind.safeName("../../share/\\file\u202E.pdf")
        assertFalse(path.contains('/'))
        assertFalse(path.contains('\\'))
        assertFalse(path.contains('\u202E'))
        for (prefix in listOf("封面", "📄", "A")) {
            val name = DocumentKind.safeName(prefix.repeat(500) + ".DOCX")
            assertTrue(name.endsWith(".DOCX"))
            assertTrue(name.toByteArray().size <= 220)
            assertEquals(name, String(name.toByteArray()))
            assertEquals(name, DocumentKind.safeName(name))
        }
    }

    @Test fun manifestMatchesSupportedTypesAndDoesNotClaimAllBinaryFiles() {
        val file = File("src/main/AndroidManifest.xml")
        val filters = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
            .getElementsByTagName("intent-filter")
        val expected = DocumentKind.entries.filter { it.engine != DocumentKind.Engine.TEXT }.flatMap { it.mimeTypes }
        val covered = mutableSetOf<String>()
        for (i in 0 until filters.length) {
            val filter = filters.item(i) as Element
            fun values(tag: String, attribute: String): Set<String> {
                val nodes = filter.getElementsByTagName(tag)
                return (0 until nodes.length).map { (nodes.item(it) as Element).getAttribute("android:$attribute") }
                    .filter { it.isNotEmpty() }.toSet()
            }
            val actions = values("action", "name").map { it.substringAfterLast('.') }
            val types = values("data", "mimeType")
            val schemes = values("data", "scheme")
            assertFalse("*/*" in types)
            if (types.containsAll(expected)) {
                covered += actions
                if ("SEND" in actions) assertTrue(schemes.isEmpty())
                if ("VIEW" in actions) assertEquals(setOf("content"), schemes)
            }
            if ("application/octet-stream" in types || ("VIEW" in actions && types.isEmpty())) {
                assertEquals(setOf("*"), values("data", "host"))
                val suffixes = values("data", "pathSuffix")
                assertTrue(suffixes.containsAll(listOf(".doc", ".docx", ".ppt", ".pptx", ".xls", ".xlsx", ".pdf")))
                assertTrue(suffixes.all { DocumentKind.detect(it, null) != null })
            }
        }
        assertTrue(covered.containsAll(listOf("VIEW", "EDIT", "SEND", "SEND_MULTIPLE")))
    }
}
