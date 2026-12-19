// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui.viewers.pdf

/** Large documents can require several temporary copies. Keep their preview opt-in. */
internal fun autoPreviewAllowed(bytes: Long, isProtected: Boolean, pages: Int): Boolean =
    !isProtected && bytes in 1L..(6L * 1024 * 1024) && pages in 1..60

/** PDF ink annotations have one width per annotation. Bound the number of width groups. */
internal fun pressureBand(pressure:Float): Float = when {
    !pressure.isFinite() || pressure <= 0f -> 1f
    pressure < .3f -> .65f
    pressure > .72f -> 1.35f
    else -> 1f
}

/** Append without copying the entire stroke on every pointer event. */
internal class StrokePoints {
    var data = FloatArray(128)
        private set
    var size = 0
        private set
    private var samples = 0
    private var sum = 0f
    val width get() = if (samples == 0) 1f else pressureBand(sum/samples)
    fun add(x:Float,y:Float,pressure:Float = 0f) {
        if (!x.isFinite() || !y.isFinite()) return
        if (size == data.size) data = data.copyOf(size*2)
        data[size++] = x
        data[size++] = y
        if (pressure.isFinite() && pressure > 0f) {
            sum += pressure.coerceAtMost(1f)
            samples++
        }
    }
}

private val amountPattern = Regex("""(?i)(?:(?:GST|CGST|IGST|SGST|VAT|TAX)\s*:?\s*)?[(]?[-+]?\s*(?:₹|[$]|€|£|¥|Rs\.?|INR|USD|EUR|GBP|AED)?\s*\d(?:[\d,. \u00A0]*\d)?\s*(?:%|INR|USD|EUR|GBP|AED|CR|DR)?[)]?""")
internal fun amountLike(value:String):Boolean = amountPattern.matches(value.trim())
