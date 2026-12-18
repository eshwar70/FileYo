// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import dev.offlineoffice.app.data.Settings
import kotlin.math.*
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription

// A distinct transition per tap lets a rapid reversal start at its own origin.
internal class ThemeFill(
    val previous: Settings.ThemeMode,
    val origin: Offset,
    val scrollX: Int,
    val scrollY: Int,
) {
    val progress = Animatable(0f)
}

internal fun Modifier.wipe(fill: ThemeFill?) = drawWithContent {
    val t = fill?.progress?.value ?: 1f
    if (fill == null || t >= 1f) {
        drawContent()
    } else if (t > 0f) {
        val p = fill.origin
        val radius = (hypot(max(p.x,size.width-p.x),max(p.y,size.height-p.y)) + 2f) * t
        // Smoothly vary the edge while keeping the origin fixed and covering every corner.
        val swell=sin(PI*t).toFloat()*min(24.dp.toPx(),radius*.16f)
        val hole=Path()
        for(i in 0 until 240){
            val a=i*2*PI/240
            val d=radius+swell*(.52*sin(3*a+3*t)+.38*cos(7*a-2*t)+.44*sin(17*a+sin(5*a))+.26*cos(27*a+3*t)).toFloat()
            val x=p.x+d*cos(a).toFloat()
            val y=p.y+d*sin(a).toFloat()
            if(i==0)hole.moveTo(x,y) else hole.lineTo(x,y)
        }
        hole.close()
        // Detached ink drops merge into the advancing edge.
        for(i in 0..8){
            val angle=i*2.4f
            val distance=radius+swell*(1.8f+i%3*.36f)
            val center=p+Offset(cos(angle),sin(angle))*distance
            val drop=swell*(.16f+.075f*(i%4))
            if(drop>.5f)hole.addOval(Rect(center,drop))
        }
        clipPath(hole) { this@drawWithContent.drawContent() }
    }
}
@Composable
internal fun DrawCheck(modifier:Modifier=Modifier){
    val progress=remember{Animatable(0f)}
    val enabled=feedbackMotionEnabled()
    LaunchedEffect(enabled){if(enabled)progress.animateTo(1f,tween(520,easing=LinearEasing)) else progress.snapTo(1f)}
    val color=MaterialTheme.colorScheme.primary
    Canvas(modifier.size(26.dp)){
        val t=progress.value
        val stroke=Stroke(2.3.dp.toPx(),cap=StrokeCap.Round,join=StrokeJoin.Round)
        val d=size.minDimension
        drawArc(color,-90f,360f*(t/.57f).coerceAtMost(1f),false,Offset(d*.09f,d*.09f),Size(d*.82f,d*.82f),style=stroke)
        if(t>.57f){
            val full=Path().apply{moveTo(.28f*d,.5f*d);lineTo(.44f*d,.65f*d);lineTo(.73f*d,.35f*d)}
            val part=Path()
            PathMeasure().apply{setPath(full,false);getSegment(0f,length*((t-.57f)/.43f),part,true)}
            drawPath(part,color,style=stroke)
        }
    }
}

internal fun savedFile(context:android.content.Context){
    var owner=context
    while(owner is android.content.ContextWrapper){
        if(owner is dev.offlineoffice.app.MainActivity){ owner.savedCopy();return }
        val parent=owner.baseContext
        if(parent===owner)return
        owner=parent
    }
}
