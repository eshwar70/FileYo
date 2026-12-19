// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.session

import java.io.File
import java.io.RandomAccessFile

// Advisory only. This must never grant access. Prefer copy-only when encryption
// metadata is present, including files whose opening password is empty.
internal fun restrictions(file:File):String?=RandomAccessFile(file,"r").use { input->
    val len=input.length()
    fun chunk(at:Long,size:Int):String{
        input.seek(at)
        val bytes=ByteArray(size)
        input.readFully(bytes)
        return String(bytes,Charsets.ISO_8859_1)
    }
    val bound=minOf(len,131072L).toInt()
    val tail=chunk(len-bound,bound)
    val ref=Regex("""/Encrypt\s+(\d{1,10})\s+(\d{1,5})\s+R\b""").findAll(tail).lastOrNull()
        ?:return@use if(Regex("""/Encrypt\s*<<""").containsMatchIn(tail))
            "Encryption marker found. Restrictions unknown." else null
    val header=Regex("""(?:^|[\r\n])\s*${ref.groupValues[1]}\s+${ref.groupValues[2]}\s+obj\b""")
    val section=if(header.containsMatchIn(tail))tail else chunk(0,bound)
    val start=header.findAll(section).lastOrNull()?.range?.last
    val fallback="Encryption marker found. Restrictions unknown."
    if(start==null)return@use fallback
    val dict=section.substring(start).take(4096).substringBefore("endobj")
    if(!dict.contains(Regex("""/Filter\s*/Standard\b""")))return@use fallback
    val flags=Regex("""/P\s+(-?\d{1,10})\b""").find(dict)?.groupValues?.get(1)?.toLongOrNull()?:return@use fallback
    val denied=listOf(4L to "printing",8L to "editing",16L to "copying",32L to "annotations")
        .filter{(bit,_)->flags and bit==0L}.map{it.second}
    if(denied.isEmpty())"Encrypted PDF. Additional restrictions may apply."
    else "Possible restrictions on "+denied.joinToString()+"."
}
