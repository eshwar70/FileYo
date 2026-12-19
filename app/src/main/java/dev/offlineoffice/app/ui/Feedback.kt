// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import android.animation.ValueAnimator
import android.os.PowerManager
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.progressSemantics
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Composable
internal fun feedbackMotionEnabled(): Boolean {
    return LocalStyle.current.motion!=0 && LocalAnimationScale.current > 0f && ValueAnimator.areAnimatorsEnabled()
}

internal val LocalAnimationScale = compositionLocalOf { 1f }

@Composable
internal fun animationScale(): Float {
    val resolver = LocalContext.current.contentResolver
    var scale by remember(resolver) { mutableFloatStateOf(ValueAnimator.getDurationScale()) }
    DisposableEffect(resolver) {
        val observer = object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) {
            override fun onChange(selfChange:Boolean) {
                scale = android.provider.Settings.Global.getFloat(resolver,
                    android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, ValueAnimator.getDurationScale())
            }
        }
        resolver.registerContentObserver(android.provider.Settings.Global.getUriFor(
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE),false,observer)
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    return scale
}

/** Reuse the button's own press events so scrolling or paging cancels the lift. */
@Composable
internal fun Modifier.pressSpring(source: MutableInteractionSource): Modifier {
    val pressed by source.collectIsPressedAsState()
    if (!feedbackMotionEnabled()) return this
    val scale by animateFloatAsState(
        targetValue = if (pressed) .968f else 1f,
        animationSpec = if (pressed) tween(85) else spring(dampingRatio = .72f, stiffness = 540f),
        label = "Press"
    )
    return graphicsLayer { scaleX = scale; scaleY = scale }
}

/** Three finite sweeps. Long operations continue to show status without an idle animation. */
@Composable
internal fun LoadingShimmer(modifier: Modifier = Modifier) {
    val ink = MaterialTheme.colorScheme.onSurface
    val base = ink.copy(alpha = .09f)
    val colors = remember(ink) { listOf(base, ink.copy(alpha = .18f), base) }
    val phase = remember { Animatable(-.5f) }
    val motion = feedbackMotionEnabled() && LocalContext.current.getSystemService(PowerManager::class.java)?.isPowerSaveMode != true
    LaunchedEffect(motion) {
        phase.snapTo(-.5f)
        if (motion) repeat(3) {
            phase.animateTo(1.5f, tween(1450, easing = LinearEasing))
            phase.snapTo(-.5f)
        }
    }
    Canvas(modifier.widthIn(max = 220.dp).fillMaxWidth().height(44.dp).progressSemantics()) {
        val x = phase.value * size.width
        if (size.width < 1f) return@Canvas
        val band = Brush.horizontalGradient(colors, x - size.width * .38f, x + size.width * .38f)
        repeat(3) { line ->
            val fraction = when (line) { 0 -> .76f; 1 -> 1f; else -> .58f }
            drawRoundRect(band, Offset(0f, line * size.height * .4f),
                Size(size.width * fraction, size.height * .2f), CornerRadius(5.dp.toPx()))
        }
    }
}
