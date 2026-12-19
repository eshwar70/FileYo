// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import android.content.Context
import dev.offlineoffice.app.OfficeApp

internal fun Context.copyPrefs()=getSharedPreferences("imagePdf",Context.MODE_PRIVATE)
internal fun Context.canLogConversion()=
    (applicationContext as? OfficeApp)?.settings?.privateMode?.value==false && copyPrefs().getBoolean("rememberConversions",false)

/** No names, URIs, file contents or document hashes are retained. Only call after safeWrite verifies the destination. */
internal fun Context.logConversion(kind:Conversion){
    if(!canLogConversion())return
    val p=copyPrefs()
    val previous=p.getString("conversionLog","").orEmpty().lines().filter{it.isNotEmpty()}
    val next=listOf("${System.currentTimeMillis()} ${kind.name}")+previous.take(19)
    p.edit().putString("conversionLog",next.joinToString("\n")).apply()
}

internal fun Context.rasterQuality()=copyPrefs().getInt("rasterQuality",92).takeIf{it in listOf(72,92,100)}?:92
internal fun rasterEdge(quality:Int)=when(quality){72->1280;100->3200;else->2000}
