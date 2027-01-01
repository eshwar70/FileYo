// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.office

import android.content.Context
import android.content.res.AssetManager
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** Only the dedicated Office process enters here, serialized by OfficeEngine.prepareLock. */
internal object PackedOffice {
    private const val LENGTH = 161887232L
    private const val SHA = "4037e95857e1633bc0f2cefe7c15b89c777d49e63b6959f8c857613aec4f2cc4"
    private external fun unpack(assets: AssetManager, name: String, fd: Int, length: Long): Boolean
    private external fun preload(path: String)

    fun prepare(context: Context) {
        try {
            System.loadLibrary("fileyoxz")
            val library = EngineCache(File(context.codeCacheDir, "fileyo-office"), LENGTH, SHA).install { temp ->
                ParcelFileDescriptor.open(temp, ParcelFileDescriptor.MODE_WRITE_ONLY).use { out ->
                    // Mark read-only before writing through the already-open private descriptor.
                    if (!temp.setReadOnly() || !unpack(context.assets, "office-engine.xz", out.fd, LENGTH)) {
                        throw IOException("Could not unpack Office. Check available storage and retry.")
                    }
                    out.fileDescriptor.sync()
                }
            }
            preload(library.absolutePath)
        } catch (error: UnsatisfiedLinkError) {
            throw IOException("Could not load the Office decoder.", error)
        }
    }
}

internal class EngineCache(private val dir: File, private val size: Long, private val sha: String) {
    private fun matches(file: File): Boolean {
        if (!file.isFile || file.length() != size) return false
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val bytes = ByteArray(128 * 1024)
            while (true) {
                val n = input.read(bytes)
                if (n < 0) break
                digest.update(bytes, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) } == sha
    }

    fun install(write: (File) -> Unit): File {
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Office cache unavailable.")
        val library = File(dir, "liblo-native-code.so")
        val temp = File(dir, "engine.partial")
        if (temp.exists() && !temp.delete()) throw IOException("Office cache unavailable.")
        if (matches(library) && library.setReadOnly()) return library
        if (library.exists() && !library.delete()) throw IOException("Cannot refresh Office cache.")
        val availableBytes = dir.usableSpace
        if (availableBytes < size || availableBytes - size < HEADROOM_BYTES) {
            val neededMb = (size / BYTES_PER_MB) + (HEADROOM_BYTES / BYTES_PER_MB) + 1L
            val availableMb = availableBytes / BYTES_PER_MB
            throw IOException("Not enough storage to prepare Office: need at least $neededMb MB free, but only $availableMb MB is available.")
        }
        if (!temp.createNewFile()) throw IOException("Cannot prepare Office cache.")
        try {
            write(temp)
            if (!matches(temp)) throw IOException("Office integrity check failed. Please retry.")
            if (!temp.renameTo(library)) throw IOException("Could not install the Office engine.")
            return library
        } finally {
            temp.delete()
        }
    }

    private companion object {
        const val BYTES_PER_MB = 1024L * 1024L
        const val HEADROOM_BYTES = 16L * BYTES_PER_MB
    }
}
