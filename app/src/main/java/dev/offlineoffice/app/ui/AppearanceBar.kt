// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.offlineoffice.app.data.Settings
import dev.offlineoffice.app.data.Settings.ThemeMode

@Composable
internal fun AppearanceBar(selected:ThemeMode, initialScroll:Int, select:(ThemeMode,Offset,Int)->Unit){
    val colors=MaterialTheme.colorScheme
    val duration=if(feedbackMotionEnabled())LocalStyle.current.ms(210) else 0
    val shape=RoundedCornerShape(23.dp)
    val scroll=rememberScrollState(initialScroll)
    val large=LocalDensity.current.fontScale>1.18f || LocalConfiguration.current.screenWidthDp<350
    val wide=if(large)Modifier.horizontalScroll(scroll) else Modifier
    Column(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=6.dp)){
        Row(Modifier.fillMaxWidth().clip(shape).background(colors.surfaceContainer)
            .border(1.dp,colors.outlineVariant,shape).then(wide).padding(4.dp).selectableGroup()){
            ThemeMode.entries.forEach{mode->
                val active=mode==selected
                val tint=when(mode){
                    ThemeMode.LIGHT->Color(0xffffe3b5)
                    ThemeMode.DARK->Color(0xffd8dfff)
                    ThemeMode.AMOLED->Color(0xffa8e9d6)
                    ThemeMode.SYSTEM->Color(0xffefd9fc)
                }
                val ink=if(active)Color(0xff182826) else colors.onSurfaceVariant
                val scale by animateFloatAsState(if(active)1f else .9f,tween(duration),label="Mode icon")
                var position by remember{mutableStateOf(Offset.Zero)}
                val width=if(large)Modifier.widthIn(min=86.dp) else Modifier.weight(1f)
                Column(width.heightIn(min=68.dp).onGloballyPositioned{position=it.boundsInRoot().center}
                    .clip(RoundedCornerShape(19.dp)).background(if(active)tint else Color.Transparent)
                    .selectable(active,role=Role.RadioButton){
                        if(!active){
                            select(mode,position,scroll.value)
                        }
                    }.padding(horizontal=3.dp,vertical=8.dp),
                    horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
                    Canvas(Modifier.size(24.dp).graphicsLayer{scaleX=scale;scaleY=scale}){
                        val r=size.minDimension*.39f
                        val stroke=Stroke(1.8.dp.toPx(),cap=StrokeCap.Round)
                        when(mode){
                            ThemeMode.LIGHT->{
                                drawCircle(ink,r*.55f,style=stroke)
                                repeat(8){rotate(45f*it){drawLine(ink,center-Offset(0f,r*.87f),center-Offset(0f,r*1.12f),stroke.width,StrokeCap.Round)}}
                            }
                            ThemeMode.DARK->drawPath(Path.combine(PathOperation.Difference,
                                Path().apply{addOval(Rect(center,r))},
                                Path().apply{addOval(Rect(center+Offset(.45f*r,-.44f*r),r*.89f))}),ink)
                            ThemeMode.AMOLED->{
                                drawCircle(if(active)Color.Black else ink,r)
                                drawCircle(if(active)tint else colors.surface,r*.26f,center+Offset(.29f*r,-.29f*r))
                            }
                            ThemeMode.SYSTEM->{
                                drawCircle(ink,r,style=stroke)
                                clipRect(right=center.x){drawCircle(ink,r)}
                            }
                        }
                    }
                    Spacer(Modifier.height(5.dp))
                    Text(mode.label,color=ink,fontSize=12.sp,fontWeight=if(active)FontWeight.Bold else FontWeight.Medium,
                        letterSpacing=0.sp,maxLines=1)
                }
            }
        }
        Text(when(selected){
            ThemeMode.SYSTEM->"Follows your device appearance."
            ThemeMode.LIGHT->"Light surfaces with soft pastel accents."
            ThemeMode.DARK->"Deep slate surfaces for low light."
            ThemeMode.AMOLED->"Pure black surfaces with soft, high-contrast text."
        },Modifier.padding(horizontal=4.dp,vertical=9.dp),style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
    }
}
