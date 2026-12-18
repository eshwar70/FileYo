package dev.offlineoffice.app.text

import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ExcerptTest {
    @get:Rule val folder = TemporaryFolder()
    private fun File.index() = LineIndex.build(this, Charsets.UTF_8, 0L, length())

    @Test fun preserveMixedEndingsAndVeryLongLines() {
        val file = folder.newFile()
        val middle = "hello\r" + "温".repeat(20000) + "\r\n"
        file.writeText("before\n" + middle + "after")
        assertEquals(middle, file.index().excerpt(2, 3))
        assertEquals("after", file.index().excerpt(4, 4))
    }

    @Test fun crossesBlockAndPreservesWideEncoding() {
        val file = folder.newFile()
        file.writeText((1..300).joinToString("\r\n") { "Row $it" }, Charsets.UTF_16LE)
        val index = LineIndex.build(file, Charsets.UTF_16LE, 0, file.length())
        assertEquals("Row 128\r\nRow 129\r\n", index.excerpt(128,129))
    }

    @Test fun rejectOversizeAndInvalidLines() {
        val file = folder.newFile()
        file.writeText("a".repeat(2_097_153))
        val index = file.index()
        assertThrows(IllegalArgumentException::class.java) { index.excerpt(1,1) }
        assertThrows(IllegalArgumentException::class.java) { index.excerpt(0,1) }
    }

    @Test fun wideCsvAndLongCellRemainComplete() {
        val value = "x".repeat(4095) + "😀" + "y".repeat(8192)
        val row = CsvParser.parse(",".repeat(500) + value, ',').single()
        assertEquals(501, row.size)
        val chunks = cellParts(row.last())
        assertEquals(value, chunks.joinToString(""))
        assertTrue(chunks.none { it.last().isHighSurrogate() })
    }
}
