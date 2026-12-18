// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import kotlin.math.abs
import kotlin.math.roundToInt

internal fun previewSize(width: Float, height: Float, edge: Int): Pair<Int, Int> {
    require(width.isFinite() && height.isFinite() && width > 0 && height > 0 && edge > 0)
    val longest = maxOf(width,height)
    return (width / longest * edge).roundToInt().coerceIn(1,edge) to
        (height / longest * edge).roundToInt().coerceIn(1,edge)
}

internal fun markChanges(a: IntArray, b: IntArray): Int {
    require(a.size == b.size)
    var count = 0
    for (i in a.indices) {
        val l = a[i]
        val r = b[i]
        val changed = abs((l and 255) - (r and 255)) > 28 ||
            abs(((l ushr 8) and 255) - ((r ushr 8) and 255)) > 28 ||
            abs(((l ushr 16) and 255) - ((r ushr 16) and 255)) > 28
        if (changed) count++
        a[i] = if (changed) 0xb0ff2020.toInt() else 0
    }
    return count
}
