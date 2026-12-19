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

/** The application and document containers select their themes independently. */
val LocalAmoled = staticCompositionLocalOf { false }
val LocalDarkTheme = staticCompositionLocalOf { false }

@Composable
fun AppTheme(dark: Boolean = isSystemInDarkTheme(), amoled:Boolean=LocalAmoled.current, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalDarkTheme provides dark, LocalAmoled provides (dark && amoled)) {
        val base=when { !dark->lightColors; amoled->amoledColors; else->darkColors }
        val palette=when(LocalStyle.current.accent){
            1->base.copy(primary=base.secondary,onPrimary=base.onSecondary,primaryContainer=base.secondaryContainer,onPrimaryContainer=base.onSecondaryContainer)
            2->base.copy(primary=base.tertiary,onPrimary=base.onTertiary,primaryContainer=base.tertiaryContainer,onPrimaryContainer=base.onTertiaryContainer)
            3->{
                val ctx=androidx.compose.ui.platform.LocalContext.current
                val system=if(dark) androidx.compose.material3.dynamicDarkColorScheme(ctx) else androidx.compose.material3.dynamicLightColorScheme(ctx)
                base.copy(primary=system.primary,onPrimary=system.onPrimary,primaryContainer=system.primaryContainer,onPrimaryContainer=system.onPrimaryContainer)
            }
            else->base
        }
        MaterialTheme(colorScheme = palette, content = content)
    }
}

// Avoid Material elevation overlays tinting black backgrounds on OLED panels.
internal val amoledColors = darkColorScheme(
        primary = Color(0xff87E2C9), onPrimary = Color(0xff00382f),
        primaryContainer = Color(0xff164d44), onPrimaryContainer = Color(0xffa1f4df),
        surface = Color.Black, background = Color.Black, surfaceTint = Color.Black,
        surfaceBright = Color.Black, surfaceDim = Color.Black,
        surfaceContainerLowest = Color.Black, surfaceContainerLow = Color.Black,
        surfaceContainer = Color.Black, surfaceContainerHigh = Color.Black,
        surfaceContainerHighest = Color.Black, surfaceVariant = Color.Black,
        onSurface = Color(0xffE7EEEC), onBackground = Color(0xffE7EEEC),
        onSurfaceVariant = Color(0xffB4C7C0),
        secondary=Color(0xffB9CEFA),onSecondary=Color(0xff182E50),
        secondaryContainer=Color(0xff263958),onSecondaryContainer=Color(0xffDBE6FF),
        tertiary=Color(0xffE0C0ED),onTertiary=Color(0xff41234D),
        tertiaryContainer=Color(0xff4A3158),onTertiaryContainer=Color(0xffF4E1FF),
        error=Color(0xffFFB9AF),onError=Color(0xff5B190F),
        inverseSurface=Color(0xffE3ECE9),inverseOnSurface=Color(0xff122722),inversePrimary=Color(0xff006B58),
        outlineVariant = Color(0xff34443f), outline = Color(0xff80938e),
    )

internal val darkColors=amoledColors.copy(
    primary=Color(0xff8ADBC5),onSurface=Color(0xffE6EFEC),onBackground=Color(0xffE6EFEC),
    surface=Color(0xff141A1C),background=Color(0xff141A1C),
    surfaceDim=Color(0xff10191E),surfaceBright=Color(0xff344449),
    surfaceContainerLowest=Color(0xff0E171B),surfaceContainerLow=Color(0xff19262B),
    surfaceContainer=Color(0xff1E2D32),surfaceContainerHigh=Color(0xff26363B),
    surfaceContainerHighest=Color(0xff304046),surfaceVariant=Color(0xff29393E),
    outlineVariant=Color(0xff43555C),outline=Color(0xff90A5AD),surfaceTint=Color(0xff99E4CF)
)

internal val lightColors = lightColorScheme(
        primary = Color(0xff006B58), onPrimary = Color.White,
        primaryContainer = Color(0xffd2f6eb), onPrimaryContainer = Color(0xff004539),
        surface = Color(0xffF8FAF9), background = Color(0xffF8FAF9),
        onSurface = Color(0xff182724), onBackground = Color(0xff182724),
        onSurfaceVariant = Color(0xff586965), surfaceContainerLow = Color(0xfff1f5f2),
        surfaceContainer = Color(0xffe9f1ee), surfaceVariant = Color(0xffe8f0ec),
        surfaceContainerLowest=Color.White,surfaceContainerHigh=Color(0xffE4EEEA),
        surfaceContainerHighest=Color(0xffDCE8E4), surfaceTint=Color(0xff006B58),
        secondary=Color(0xff405980),onSecondary=Color.White,
        secondaryContainer = Color(0xffDEE9FF), onSecondaryContainer = Color(0xff193454),
        tertiary=Color(0xff6F487D),onTertiary=Color.White,
        tertiaryContainer=Color(0xffF3E2FE),onTertiaryContainer=Color(0xff42274B),
        error=Color(0xffA63A32),onError=Color.White,
        inverseSurface=Color(0xff1B302B),inverseOnSurface=Color(0xffEEF9F5),inversePrimary=Color(0xff99E4CF),
        outlineVariant = Color(0xffdbe5df), outline = Color(0xff72867e),
    )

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
