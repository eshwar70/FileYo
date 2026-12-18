package dev.offlineoffice.office

import java.io.File
import java.io.IOException
import java.security.MessageDigest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EngineCacheTest {
    @get:Rule val folder = TemporaryFolder()
    private val bytes = ByteArray(320000) { it.toByte() }
    private val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    private fun cache() = EngineCache(folder.root, bytes.size.toLong(), hash)

    @Test fun coldAndWarm() {
        val file = cache().install { it.writeBytes(bytes) }
        assertArrayEquals(bytes, file.readBytes())
        assertEquals(file, cache().install { fail("unexpected extraction") })
    }

    @Test fun modifiedCacheRebuilt() {
        val file = cache().install { it.writeBytes(bytes) }
        file.writeBytes(bytes.reversedArray())
        assertArrayEquals(bytes, cache().install { it.writeBytes(bytes) }.readBytes())
    }

    @Test fun interruptedWrite() {
        File(folder.root, "engine.partial").writeText("stale")
        assertThrows(IOException::class.java) {
            cache().install { it.writeText("partial"); throw IOException("simulated disk full") }
        }
        assertTrue(folder.root.listFiles()!!.isEmpty())
        assertArrayEquals(bytes, cache().install { it.writeBytes(bytes) }.readBytes())
    }

    @Test fun corruptOrShortOutputNeverPublished() {
        for (bad in listOf(bytes.reversedArray(), bytes.copyOf(75))) {
            assertThrows(IOException::class.java) { cache().install { it.writeBytes(bad) } }
            assertTrue(folder.root.listFiles()!!.isEmpty())
        }
    }

    @Test fun lowSpaceSkipsDecoder() {
        assertThrows(IOException::class.java) {
            EngineCache(folder.root, Long.MAX_VALUE, hash).install { fail("Should not decode") }
        }
    }
}
