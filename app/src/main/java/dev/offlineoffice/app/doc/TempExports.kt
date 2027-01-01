// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import java.io.File

// Only abandoned exports in the app cache. Never sweep working copies, drafts or provider files.
internal fun pruneTempExports(cache:File,now:Long=System.currentTimeMillis()):Int {
    val disposable=Regex("""(?:(?:convert|template|text-export|picture)-[0-9]+\.[a-z0-9]{2,6}|read-[0-9]+\.part|(?:review|member|mirror)-[0-9]+\.tmp|tables-[0-9]+\.docx|images-[0-9]+\.zip|(?:pages|show|letter)-[0-9]+\.pdf|(?:slides|print)-[0-9a-f-]{36}\.pdf)""")
    val cutoff=now-86400000L
    val shares=File(cache,"share").listFiles().orEmpty().count {
        it.name.matches(Regex("row-[0-9a-f-]{36}")) && it.lastModified() in 1L until cutoff &&
            it.canonicalFile.parentFile==File(cache,"share").canonicalFile && it.deleteRecursively()
    }
    val cacheRoot=cache.canonicalFile
    return shares+cache.listFiles().orEmpty().count { item->
        val stale=item.lastModified() in 1L until cutoff
        when {
            !stale || item.canonicalFile.parentFile!=cacheRoot -> false
            item.isDirectory && item.name.matches(Regex("search-[0-9a-f-]{36}")) -> item.deleteRecursively()
            item.isFile && disposable.matches(item.name) -> item.delete()
            else -> false
        }
    }
}
