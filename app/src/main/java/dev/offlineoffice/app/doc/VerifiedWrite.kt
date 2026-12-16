// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.DigestInputStream
import java.security.MessageDigest

/** A provider can silently discard writes or serve the old file with exactly the same size. */
internal fun verifiedWrite(source: File, openOutput: () -> OutputStream?, readBack: () -> InputStream?): Long {
    val length = source.length()
    val digest = MessageDigest.getInstance("SHA-256")
    // Open our input first. Opening the destination in "wt" can immediately truncate it.
    val written = DigestInputStream(source.inputStream(), digest).use { input ->
        val destination = openOutput() ?: throw IOException("The destination is unavailable")
        destination.use { input.copyTo(it, 64 * 1024) }
    }
    if (written != length) throw IOException("Incomplete write ($written of $length bytes)")
    val expected = digest.digest()
    val saved = readBack() ?: throw IOException("Could not verify the saved document")
    saved.use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count == -1) break
            digest.update(buffer, 0, count)
        }
    }
    if (!expected.contentEquals(digest.digest())) {
        throw IOException("The saved file differs from your changes. Try Save as in another location.")
    }
    return written
}

/** Replace only after the full copy exists, keeping the last good version if copying fails. */
internal fun replaceCopy(source: File, destination: File) {
    val dir = checkNotNull(destination.parentFile)
    dir.mkdirs()
    val temp = File.createTempFile("pending-", ".tmp", dir)
    try {
        source.inputStream().use { input -> temp.outputStream().use { input.copyTo(it) } }
        if (!temp.renameTo(destination)) throw IOException("Cannot refresh the local copy")
    } finally {
        temp.delete()
    }
}
