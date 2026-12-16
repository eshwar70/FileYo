// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Keep in sync with docs/licenses.md. */
private val notices = listOf(
    "LibreOffice core (LibreOfficeKit), Collabora Online front-end" to
        "MPL-2.0 (some files MPL-2.0 / LGPL-3.0+); source: libreoffice.org, collaboraonline.github.io",
    "LibreOffice bundled libraries (ICU, Boost, libxml2, HarfBuzz, cairo, NSS and others)" to
        "Unicode, BSL-1.0, MIT, MPL-1.1 / LGPL-2.1, MPL-2.0 (each library's own license)",
    "librevenge, libodfgen, libetonyek, libvisio" to "MPL-2.0 / LGPL-2.1+",
    "PDFium" to "BSD-3-Clause / Apache-2.0 (incl. FreeType FTL, libjpeg-turbo, OpenJPEG BSD-2, lcms2 MIT, zlib)",
    "pdfium-binaries packaging" to "MIT",
    "commonmark-java 0.24.0 (core, GFM tables, strikethrough, task list items)" to "BSD-2-Clause",
    "Kotlin, kotlinx.coroutines" to "Apache-2.0",
    "AndroidX (Compose, Material 3, Activity, Lifecycle, Room, CameraX, ExifInterface)" to "Apache-2.0",
    "Google ML Kit Text Recognition 16.0.1" to
        "Google ML Kit Terms and Policies (developers.google.com/ml-kit/terms) and Google APIs Terms of Service.",
)

@Composable
fun LicensesDialog(onDismiss: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    if (expanded) {
        val context = LocalContext.current
        val blocks = remember(context) {
            context.assets.open("fileyo-notices.txt").bufferedReader().use { reader ->
                reader.lineSequence().chunked(22).map { it.joinToString("\n") }.toList()
            }
        }
        AlertDialog(
            onDismissRequest = { expanded = false },
            title = { Text("License texts") },
            text = { LazyColumn { items(blocks) { Text(it, style = MaterialTheme.typography.bodySmall) } } },
            confirmButton = { TextButton(onClick = { expanded = false }) { Text("Back") } },
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Licenses and notices") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "FileYo is a modified version of Libreon 1.1.1 by jainiakhil (github.com/jainiakhil/Libreon), licensed under the GNU General Public License v3.0 or later. " +
                        "See the privacy policy in Settings for details about local processing and SDK diagnostics.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                TextButton(onClick = { expanded = true }) { Text("Read license texts") }
                notices.forEach { (name, license) ->
                    Text(name, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleSmall)
                    Text(license, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
