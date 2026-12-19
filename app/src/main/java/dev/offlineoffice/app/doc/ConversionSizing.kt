// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

/** Broad planning ranges only. Scans and embedded media may exceed these bounds. */
internal fun planningSize(bytes:Long?,extension:String):LongRange?{
    if(bytes==null || bytes !in 1..(1L shl 42))return null
    val (low,high)=when(extension){
        "jpg","png","zip"->0.2 to 6.0
        "html","md","txt","json","csv"->0.05 to 4.0
        else->0.25 to 3.0
    }
    return (bytes*low).toLong().coerceAtLeast(1)..(bytes*high+32768).toLong()
}


/** Excel built-in numeric formats only. Leave custom styles and ambiguous dates untouched. */
internal fun formattedCell(raw:String,format:Int?):String {
    val pattern=when(format){
        1->"0"
        2->"0.00"
        3->"#,##0"
        4->"#,##0.00"
        9->"0%"
        10->"0.00%"
        11->"0.00E00"
        else->return raw
    }
    if(raw.length>64)return raw
    val value=raw.toBigDecimalOrNull()?:return raw
    if(value.scale() !in -308..308)return raw
    return java.text.DecimalFormat(pattern,java.text.DecimalFormatSymbols(java.util.Locale.US)).apply{
        roundingMode=java.math.RoundingMode.HALF_UP
    }.format(value)
}
