// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui.viewers

import java.math.BigDecimal
import java.math.MathContext

internal data class SelectionMath(val count:Int,val sum:BigDecimal,val skipped:Int) {
    val average:BigDecimal get()=sum.divide(count.toBigDecimal(),MathContext.DECIMAL64)
}

// Only use unambiguous plain decimal cells. Never silently reinterpret dates or localized values.
internal fun calculateSelection(raw:String):SelectionMath? {
    if(raw.length>250000) return null
    var count=0
    var skipped=0
    var sum=BigDecimal.ZERO
    val pattern=Regex("""[+-]?(?:[0-9]+(?:\.[0-9]*)?|\.[0-9]+)""")
    for(line in raw.lineSequence()) for(cell in line.split('\t')){
        val value=cell.trim()
        if(value.isEmpty())continue
        if(value.length>80 || !pattern.matches(value)){skipped++;continue}
        sum+=BigDecimal(value)
        count++
    }
    return if(count==0)null else SelectionMath(count,sum,skipped)
}
