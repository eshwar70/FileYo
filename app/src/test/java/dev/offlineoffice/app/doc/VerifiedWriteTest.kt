// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VerifiedWriteTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun staleReadbackWithIdenticalSizeFails() {
        val file = temp.newFile().apply { writeText("new") }
        assertThrows(IOException::class.java) {
            verifiedWrite(file, { ByteArrayOutputStream() }, { "old".byteInputStream() })
        }
    }

    @Test fun savedBytesMatch() {
        val file = temp.newFile().apply { writeText("Test €") }
        val out = ByteArrayOutputStream()
        assertEquals(file.length(), verifiedWrite(file, { out }, { out.toByteArray().inputStream() }))
        assertArrayEquals(file.readBytes(), out.toByteArray())
    }

    @Test fun failedLocalCopyPreservesPreviousVersion() {
        val original = temp.newFile().apply { writeText("last good") }
        assertThrows(IOException::class.java) { replaceCopy(File(temp.root,"absent"), original) }
        assertEquals("last good",original.readText())
    }
}
