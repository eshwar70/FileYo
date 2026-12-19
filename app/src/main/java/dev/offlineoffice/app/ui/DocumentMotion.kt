// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.offlineoffice.app.data.TabEntity

internal class Origin {
    var row: Rect? = null
    var tappedAt = 0L
    var viewport = Rect.Zero
    var previous: TabEntity? = null
    var index = -1
}

internal val LocalOrigin = staticCompositionLocalOf<Origin?> { null }

@Composable
internal fun Modifier.documentOrigin(action: () -> Unit): Modifier {
    val target = LocalOrigin.current
    val row = remember { Origin() }
    return onGloballyPositioned { row.row = it.boundsInRoot() }
        .clickable(role = Role.Button) {
            target?.row = row.row
            target?.tappedAt = SystemClock.elapsedRealtime()
            action()
        }
}

@Composable
internal fun DocumentMotion(active: TabEntity?, index: Int, content: @Composable () -> Unit) {
    val origin = remember { Origin() }
    val previous = remember(active?.id) { origin.previous }
    val fromIndex = remember(active?.id) { origin.index }
    val enabled = feedbackMotionEnabled() && previous?.id != active?.id
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == LayoutDirection.Rtl
    val progress = remember(active?.id) { Animatable(if (enabled) 0f else 1f) }
    val switch = previous != null && active != null
    val destination = remember(active?.id) {
        origin.row?.takeIf { active == null || !switch && SystemClock.elapsedRealtime() - origin.tappedAt < 3000L }
    }
    SideEffect {
        origin.previous = active
        origin.index = index
        if (active != null) origin.row = destination
    }
    val duration=LocalStyle.current.ms(if(switch) 180 else if(active==null) 240 else 280)
    val corners = remember { RoundedCornerShape(24.dp) }
    val closing by remember(progress) { derivedStateOf { progress.value < 1f } }
    LaunchedEffect(progress,enabled,duration) {
        if (enabled) progress.animateTo(1f, tween(duration)) else progress.snapTo(1f)
    }
    Box(Modifier.fillMaxSize().onGloballyPositioned { origin.viewport = it.boundsInRoot() }) {
        val moving = Modifier.graphicsLayer {
            val remaining = 1f - progress.value
            if (switch) {
                val forward = if (index >= fromIndex) 1 else -1
                val direction = if (rtl) -forward else forward
                translationX = size.width * .22f * direction * remaining
                rotationY = -6f * direction * remaining
                cameraDistance = 22f * density
                scaleX = 1f - .08f * remaining
                scaleY = scaleX
                alpha = 1f - .65f * remaining
            } else {
                val collapse = if (active == null) progress.value else remaining
                val bounds = origin.viewport
                val row = destination?.takeIf { !it.isEmpty && bounds.contains(it.center) }
                translationY = ((row?.center?.y ?: bounds.center.y) - bounds.center.y) * collapse
                translationX = ((row?.center?.x ?: bounds.center.x) - bounds.center.x) * collapse
                val width = row?.width ?: size.width * .75f
                val height = row?.height ?: 70.dp.toPx()
                scaleX = 1f - (1f - width / size.width.coerceAtLeast(1f)) * collapse
                scaleY = 1f - (1f - height / size.height.coerceAtLeast(1f)) * collapse
                alpha = (1f - collapse * collapse * collapse).coerceIn(0f,1f)
                if (collapse > 0f) {
                    shape = corners
                    clip = true
                }
            }
        }
        CompositionLocalProvider(LocalOrigin provides origin) {
            Box(if (active == null) Modifier.fillMaxSize() else moving.fillMaxSize()) { content() }
        }
        // The old session may already be closed. Never keep its views or native pages alive.
        if (active == null && previous != null && closing) {
            Surface(moving.fillMaxSize().clearAndSetSemantics { }, color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(Modifier.padding(24.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(previous.kind.icon, null)
                    Text(previous.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
internal fun ErrorNotice(message: String, modifier: Modifier = Modifier) {
    val view = LocalView.current
    val offset = remember { Animatable(0f) }
    val enabled = feedbackMotionEnabled()
    val haptic=LocalStyle.current.haptic
    LaunchedEffect(message,enabled) {
        offset.snapTo(0f)
        if (enabled) {
            if(haptic) view.performHapticFeedback(HapticFeedbackConstants.REJECT)
            offset.animateTo(0f, keyframes {
                durationMillis = 235
                (-5f) at 42
                4f at 95
                (-2f) at 150
                1f at 196
            })
        }
    }
    Surface(modifier.graphicsLayer { translationX = offset.value.dp.toPx() }
        .semantics { liveRegion = LiveRegionMode.Assertive },
        color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.medium) {
        Text(message, modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
            color = MaterialTheme.colorScheme.onErrorContainer)
    }
}
