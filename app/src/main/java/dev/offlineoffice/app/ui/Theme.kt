// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Slideshow
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.TextSnippet
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.vector.ImageVector
import dev.offlineoffice.app.doc.DocumentKind

/** Whether the current theme is dark; documents follow it (an Office page switches with it). */
val LocalDarkTheme = staticCompositionLocalOf { false }

@Composable
fun AppTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val colors = if (dark) darkColorScheme(
        primary = Color(0xff76e0c6), onPrimary = Color(0xff00382f),
        primaryContainer = Color(0xff164d44), onPrimaryContainer = Color(0xffa1f4df),
        surface = Color(0xff101918), background = Color(0xff101918),
        onSurface = Color(0xffe7f2ee), onBackground = Color(0xffe7f2ee),
        onSurfaceVariant = Color(0xffabbdb9), surfaceContainerLow = Color(0xff182421),
        surfaceContainer = Color(0xff1d2b28), surfaceVariant = Color(0xff2c3c38),
        secondaryContainer = Color(0xff304942), onSecondaryContainer = Color(0xffdcf5ed),
        outlineVariant = Color(0xff34443f), outline = Color(0xff80938e),
    ) else lightColorScheme(
        primary = Color(0xff006854), onPrimary = Color.White,
        primaryContainer = Color(0xffd2f6eb), onPrimaryContainer = Color(0xff004539),
        surface = Color(0xfffafbf9), background = Color(0xfffafbf9),
        onSurface = Color(0xff182b29), onBackground = Color(0xff182b29),
        onSurfaceVariant = Color(0xff586965), surfaceContainerLow = Color(0xfff1f5f2),
        surfaceContainer = Color(0xffe9f1ee), surfaceVariant = Color(0xffe8f0ec),
        secondaryContainer = Color(0xffdeefe9), onSecondaryContainer = Color(0xff164236),
        outlineVariant = Color(0xffdbe5df), outline = Color(0xff72867e),
    )
    CompositionLocalProvider(LocalDarkTheme provides dark) {
        MaterialTheme(colorScheme = colors, content = content)
    }
}

val DocumentKind.icon: ImageVector
    get() = when (this) {
        DocumentKind.PDF -> Icons.Outlined.PictureAsPdf
        DocumentKind.WORD -> Icons.Outlined.Description
        DocumentKind.SPREADSHEET -> Icons.Outlined.TableChart
        DocumentKind.PRESENTATION -> Icons.Outlined.Slideshow
        DocumentKind.MARKDOWN -> Icons.AutoMirrored.Outlined.Article
        DocumentKind.CSV -> Icons.Outlined.GridOn
        DocumentKind.TEXT -> Icons.Outlined.TextSnippet
    }
