// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.data

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID

/** All access is serialized on IO. No access to recovery drafts or the original document. */
internal class VersionHistory(private val root: File, private val limit: Long = 100L * 1024 * 1024) {
    data class Entry(val file: File, val timestamp: Long, val bytes: Long)

    private fun entries(): List<Entry> = root.listFiles().orEmpty().mapNotNull { dir ->
        val time = dir.name.substringBefore('-').toLongOrNull() ?: return@mapNotNull null
        val file = dir.listFiles()?.singleOrNull()?.takeIf { it.isFile } ?: return@mapNotNull null
        Entry(file, time, file.length())
    }.sortedByDescending { it.timestamp }

    fun list() = synchronized(lock) { entries() }

    fun clear() = synchronized(lock) {
        if (root.exists() && !root.deleteRecursively()) throw IOException("Some versions could not be removed.")
    }

    fun record(uri: String, name: String, source: InputStream, retain:Int=5) = synchronized(lock) {
        require(name.isNotBlank() && File(name).name == name && name != "." && name != "..")
        val key = MessageDigest.getInstance("SHA-256").digest(uri.toByteArray())
            .joinToString("") { "%02x".format(it) }
        val pending = File(root, ".pending")
        if (pending.exists()) pending.deleteRecursively()
        if (!pending.mkdirs()) throw IOException("Version storage unavailable")
        try {
            val target = File(pending, name)
            target.outputStream().use { out ->
                var length = 0L
                val buffer = ByteArray(65536)
                while (true) {
                    val n = source.read(buffer)
                    if (n < 0) break
                    length += n
                    if (length > limit) throw IOException("File exceeds the version storage limit")
                    out.write(buffer, 0, n)
                }
                out.fd.sync()
            }
            val destination = File(root, "${System.currentTimeMillis()}-$key-${UUID.randomUUID()}")
            if (!pending.renameTo(destination)) throw IOException("Could not finish version")
            var size = File(destination, name).length()
            var count = 1
            for (old in entries()) {
                val dir = old.file.parentFile ?: continue
                if (dir == destination) continue
                val same = dir.name.substringAfter('-').startsWith("$key-")
                if ((same && count >= retain.coerceIn(1,10)) || size + old.bytes > limit) {
                    if (!dir.deleteRecursively()) throw IOException("Could not trim version history")
                } else {
                    if (same) count++
                    size += old.bytes
                }
            }
        } finally {
            pending.deleteRecursively()
        }
    }

    companion object { private val lock = Any() }
}
