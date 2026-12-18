// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import dev.offlineoffice.app.data.Settings
import dev.offlineoffice.app.ui.amoledColors
import dev.offlineoffice.app.ui.lightColors
import dev.offlineoffice.app.ui.darkColors
import androidx.compose.ui.graphics.luminance
import java.io.File
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AmoledHomeTest {
    @Test fun allDarkSurfacesAndElevationAreBlack() {
        with(amoledColors) {
            listOf(background,surface,surfaceContainer,surfaceContainerLowest,surfaceContainerLow,
                surfaceContainerHigh,surfaceContainerHighest,surfaceVariant,surfaceDim,surfaceBright,
                surfaceColorAtElevation(3.dp),surfaceColorAtElevation(24.dp)).forEach {
                assertEquals(Color.BLACK,it.toArgb())
            }
            assertNotEquals(Color.BLACK,onSurface.toArgb())
        }
        assertEquals(0xfffafbf9.toInt(),lightColors.background.toArgb())
    }

    private fun checkHome(mode:Settings.ThemeMode, dark:Boolean) {
        val app=RuntimeEnvironment.getApplication() as OfficeApp
        app.settings.setTheme(mode)
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val root=controller.get().window.decorView
            repeat(4) {
                Snapshot.sendApplyNotifications()
                shadowOf(Looper.getMainLooper()).idleFor(500,TimeUnit.MILLISECONDS)
            }
            val bitmap=Bitmap.createBitmap(root.width,root.height,Bitmap.Config.ARGB_8888)
            root.draw(Canvas(bitmap))
            val dir=File(System.getProperty("folio.output")).apply{mkdirs()}
            File(dir,"home-${mode.name}.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
            val pixels=IntArray(root.width*root.height)
            bitmap.getPixels(pixels,0,root.width,0,0,root.width,root.height)
            val expected=when{mode==Settings.ThemeMode.AMOLED->Color.BLACK;dark->darkColors.background.toArgb();else->lightColors.background.toArgb()}
            val count=pixels.count { it==expected }
            assertTrue("Unexpected background area $count of ${pixels.size}",count > pixels.size / 2)
            assertTrue(pixels.count { it != expected } > pixels.size/30)
            // Sample background margins and reject any flat 2x2 area in the old palette.
            // Antialiased glyph edges can independently land on the same RGB triplet.
            for (y in 0 until root.height-1) for(x in 0 until root.width-1) {
                val i=y*root.width+x
                val c=pixels[i]
                if(c==0xff101918.toInt() || c==0xff182421.toInt() || c==0xff1d2b28.toInt())
                    assertFalse("Old surface at $x,$y", pixels[i+1]==c && pixels[i+root.width]==c && pixels[i+root.width+1]==c)
            }
            assertEquals(expected,pixels[(root.height/2)*root.width+4])
            assertFalse(app.settings.darkPages.value)
        }
    }

    @Test fun forcedBlack()=checkHome(Settings.ThemeMode.AMOLED,true)
    @Test fun readablePairs(){
        for(theme in listOf(lightColors,darkColors,amoledColors))with(theme){
            for((ink,paper) in listOf(onSurface to surface,onSurfaceVariant to surface,onSurfaceVariant to surfaceContainer,
                onPrimary to primary,onPrimaryContainer to primaryContainer,onSecondary to secondary,onSecondaryContainer to secondaryContainer,
                onTertiary to tertiary,onTertiaryContainer to tertiaryContainer,primary to background,error to background)){
                val a=ink.luminance()
                val b=paper.luminance()
                val ratio=(maxOf(a,b)+0.05f)/(minOf(a,b)+0.05f)
                assertTrue("Contrast $ratio using $ink on $paper",ratio>=4.5f)
            }
        }
    }
    @Test fun forcedDark()=checkHome(Settings.ThemeMode.DARK,true)
    @Test @Config(qualifiers="w390dp-h844dp-night-xhdpi")
    fun followNight()=checkHome(Settings.ThemeMode.SYSTEM,true)
    @Test @Config(qualifiers="w390dp-h844dp-night-xhdpi")
    fun forceLightAtNight()=checkHome(Settings.ThemeMode.LIGHT,false)
}
