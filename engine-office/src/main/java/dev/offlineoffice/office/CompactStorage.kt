// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.office

import java.io.File
import java.io.RandomAccessFile

/** Serialize upgrade cleanup against extraction in the separate Office process. */
object CompactStorage {
    private const val KEEP_MARKER = "fileyo-office.keep"

    /** In-memory flag for callers that check before touching disk. */
    @Volatile
    var keepUnpacked: Boolean = false

    fun isKeepUnpacked(root: File): Boolean = keepUnpacked || File(root, KEEP_MARKER).isFile

    /** Persists the keep-unpacked flag across processes and discards cached code when turned off. */
    fun setKeepUnpacked(root: File, enabled: Boolean) {
        keepUnpacked = enabled
        if (!root.isDirectory) root.mkdirs()
        locked(root) {
            val marker = File(root, KEEP_MARKER)
            if (enabled) {
                if (!marker.exists()) marker.createNewFile()
            } else {
                if (marker.exists()) marker.delete()
                discard(root)
            }
        }
    }

    internal fun <T> locked(root: File, work: () -> T): T {
        return RandomAccessFile(File(root,"fileyo-office.lock"), "rw").use { f ->
            f.channel.lock().use { work() }
        }
    }

    // Only generated code. Never touch document workspaces or user caches.
    internal fun discard(root: File) {
        val dir = File(root,"fileyo-office")
        for(name in listOf("liblo-native-code.so", "engine.partial")) {
            val file = File(dir,name)
            if(file.isFile) file.delete()
        }
    }

    fun cleanOrphans(root: File) {
        if (File(root,"fileyo-office").isDirectory && !isKeepUnpacked(root)) {
            locked(root) {
                if (!isKeepUnpacked(root)) discard(root)
            }
        }
    }
}
