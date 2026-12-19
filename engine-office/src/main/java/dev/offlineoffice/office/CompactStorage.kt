// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.office

import java.io.File
import java.io.RandomAccessFile

/** Serialize upgrade cleanup against extraction in the separate Office process. */
object CompactStorage {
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
        if (File(root,"fileyo-office").isDirectory) locked(root) { discard(root) }
    }
}
