// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.session

import java.io.InputStream

/** Conservative warning only. A raw marker cannot establish authenticity or signature validity. */
internal fun signatureMarker(source: InputStream): Boolean {
    val marker = "/ByteRange".toByteArray()
    val bytes = ByteArray(65536)
    var offset = 0
    while (true) {
        val count = source.read(bytes)
        if (count < 0) return false
        for (i in 0 until count) {
            val value = bytes[i]
            offset = if (marker[offset] == value) offset+1 else if (value == marker[0]) 1 else 0
            if (offset == marker.size) return true
        }
    }
}
