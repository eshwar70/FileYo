// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

/**
 * Hands a link from a document (web page, e-mail address or phone number) to whichever app
 * handles it, usually the browser. Libreon itself has no internet access and never opens it.
 */
private val ALLOWED_SCHEMES = setOf("http", "https", "mailto", "tel", "geo")

fun openExternalLink(context: Context, uri: String) {
    val parsed = Uri.parse(uri)
    val scheme = parsed.scheme?.lowercase()
    if (scheme == null || scheme !in ALLOWED_SCHEMES) {
        Toast.makeText(context, "Blocked unsafe or unsupported link", Toast.LENGTH_SHORT).show()
        return
    }
    val mail = scheme == "mailto"
    val intent = Intent(Intent.ACTION_VIEW, parsed).addCategory(Intent.CATEGORY_BROWSABLE)
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, if (mail) "No e-mail app is installed" else "No app can open this link", Toast.LENGTH_SHORT).show()
    } catch (_: SecurityException) {
        Toast.makeText(context, "No app can open this link", Toast.LENGTH_SHORT).show()
    }
}
