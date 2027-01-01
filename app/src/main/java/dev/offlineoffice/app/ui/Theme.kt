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

// Keep pure OLED black for main canvas/surface while giving containers subtle slate elevation
// and keeping surfaceTint black so Material elevation overlays never wash out OLED panels.
internal val amoledColors = darkColorScheme(
        primary = Color(0xffA6BDD4), onPrimary = Color(0xff101D2B),
        primaryContainer = Color(0xff172432), onPrimaryContainer = Color(0xffCBD9E8),
        surface = Color.Black, background = Color.Black, surfaceTint = Color.Black,
        surfaceBright = Color(0xff1E262E), surfaceDim = Color.Black,
        surfaceContainerLowest = Color.Black, surfaceContainerLow = Color(0xff0A0E13),
        surfaceContainer = Color(0xff0E1319), surfaceContainerHigh = Color(0xff131920),
        surfaceContainerHighest = Color(0xff1A222B), surfaceVariant = Color(0xff161D25),
        onSurface = Color(0xffE3E8EE), onBackground = Color(0xffE3E8EE),
        onSurfaceVariant = Color(0xff95A3B2),
        secondary=Color(0xffB9C6D6),onSecondary=Color(0xff1B2836),
        secondaryContainer=Color(0xff1E2A36),onSecondaryContainer=Color(0xffD4DEE9),
        tertiary=Color(0xffC8BFD6),onTertiary=Color(0xff2B2238),
        tertiaryContainer=Color(0xff2A2434),onTertiaryContainer=Color(0xffE2DCEB),
        error=Color(0xffFFB4AB),onError=Color(0xff5B190F),
        errorContainer=Color(0xff4E1814),onErrorContainer=Color(0xffFFDAD6),
        inverseSurface=Color(0xffE3E8EE),inverseOnSurface=Color(0xff16212C),inversePrimary=Color(0xff3A5470),
        outlineVariant = Color(0xff232B34), outline = Color(0xff6D7C8B),
    )

internal val darkColors=amoledColors.copy(
    surface=Color(0xff11161B),background=Color(0xff11161B),
    surfaceDim=Color(0xff0D1216),surfaceBright=Color(0xff313A44),
    surfaceContainerLowest=Color(0xff0C1014),surfaceContainerLow=Color(0xff161C22),
    surfaceContainer=Color(0xff1B2229),surfaceContainerHigh=Color(0xff222B34),
    surfaceContainerHighest=Color(0xff2B3540),surfaceVariant=Color(0xff252F38),
    outlineVariant=Color(0xff38434F),outline=Color(0xff7E8E9E),surfaceTint=Color(0xffA6BDD4)
)

internal val lightColors = lightColorScheme(
        primary = Color(0xff006B58), onPrimary = Color.White,
        primaryContainer = Color(0xffD2F6EB), onPrimaryContainer = Color(0xff004539),
        surface = Color(0xffF3F5F4), background = Color(0xffF3F5F4),
        onSurface = Color(0xff182724), onBackground = Color(0xff182724),
        onSurfaceVariant = Color(0xff586965), surfaceContainerLow = Color(0xffEEF2F0),
        surfaceContainer = Color(0xffE8EEEC), surfaceVariant = Color(0xffE6ECE9),
        surfaceContainerLowest=Color.White,surfaceContainerHigh=Color(0xffE2EAE6),
        surfaceContainerHighest=Color(0xffDCE5E1), surfaceTint=Color(0xff006B58),
        secondary=Color(0xff405980),onSecondary=Color.White,
        secondaryContainer = Color(0xffDEE9FF), onSecondaryContainer = Color(0xff193454),
        tertiary=Color(0xff6F487D),onTertiary=Color.White,
        tertiaryContainer=Color(0xffF3E2FE),onTertiaryContainer=Color(0xff42274B),
        error=Color(0xffA63A32),onError=Color.White,
        inverseSurface=Color(0xff1B302B),inverseOnSurface=Color(0xffEEF9F5),inversePrimary=Color(0xff99E4CF),
        outlineVariant = Color(0xffE2E9E5), outline = Color(0xff72867E),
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
