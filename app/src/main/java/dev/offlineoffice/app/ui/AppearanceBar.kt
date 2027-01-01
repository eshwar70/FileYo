// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.offlineoffice.app.data.Settings.ThemeMode

@Composable
internal fun AppearanceBar(selected:ThemeMode, initialScroll:Int, select:(ThemeMode,Offset,Int)->Unit){
    val colors=MaterialTheme.colorScheme
    val duration=if(feedbackMotionEnabled())LocalStyle.current.ms(210) else 0
    val shape=CircleShape
    val scroll=rememberScrollState(initialScroll)
    val large=LocalDensity.current.fontScale>1.18f || LocalConfiguration.current.screenWidthDp<350
    val wide=if(large)Modifier.horizontalScroll(scroll) else Modifier
    val amoled=LocalAmoled.current
    val trackBg=if(amoled) Color(0xFF141B23) else colors.surfaceContainer
    Row(
        Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=12.dp)
            .clip(shape).background(trackBg)
            .then(if(amoled) Modifier.border(1.dp,colors.outlineVariant.copy(alpha=0.8f),shape) else Modifier)
            .then(wide).padding(3.dp).selectableGroup(),
        verticalAlignment=Alignment.CenterVertically,
    ){
        ThemeMode.entries.forEach{mode->
            val active=mode==selected
            val bg by animateColorAsState(if(active)colors.primaryContainer else Color.Transparent,tween(duration),label="Mode bg")
            val ink by animateColorAsState(if(active)colors.onPrimaryContainer else colors.onSurfaceVariant,tween(duration),label="Mode ink")
            var position by remember{mutableStateOf(Offset.Zero)}
            val width=if(large)Modifier.widthIn(min=74.dp) else Modifier.weight(1f)
            Box(
                width.heightIn(min=38.dp)
                    .onGloballyPositioned{position=it.boundsInRoot().center}
                    .clip(shape)
                    .background(bg)
                    .selectable(active,role=Role.RadioButton){
                        if(!active){
                            select(mode,position,scroll.value)
                        }
                    }
                    .padding(horizontal=8.dp,vertical=8.dp),
                contentAlignment=Alignment.Center,
            ){
                Text(
                    mode.label,
                    color=ink,
                    fontSize=13.sp,
                    fontWeight=if(active)FontWeight.Bold else FontWeight.Medium,
                    letterSpacing=0.sp,
                    maxLines=1,
                    softWrap=false,
                )
            }
        }
    }
}
