// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.compose.animation.core.*
import kotlinx.coroutines.launch

internal fun gridDrop(index:Int,count:Int,x:Float,y:Float):Int {
    if(index !in 0 until count)return index
    val column=(index%2+x.roundToInt()).coerceIn(0,1)
    val row=(index/2+y.roundToInt()).coerceIn(0,(count-1)/2)
    return (row*2+column).coerceAtMost(count-1)
}

@Composable
internal fun GridGestures(modifier:Modifier,index:Int,count:Int,enabled:Boolean,
    share:()->Unit,delete:()->Unit,move:(Int)->Unit,content:@Composable ()->Unit) {
    var offset by remember{mutableStateOf(Offset.Zero)}
    val onShare by rememberUpdatedState(share)
    val onDelete by rememberUpdatedState(delete)
    val onMove by rememberUpdatedState(move)
    var width by remember{mutableIntStateOf(1)}
    var height by remember{mutableIntStateOf(1)}
    val active by remember{derivedStateOf{offset!=Offset.Zero}}
    var dragging by remember{mutableStateOf(false)}
    val swipeDirection by remember{derivedStateOf{if(dragging)0 else offset.x.compareTo(0f)}}
    val motion=feedbackMotionEnabled()
    val scope=rememberCoroutineScope()
    var settle by remember{mutableStateOf<kotlinx.coroutines.Job?>(null)}
    val lift by animateFloatAsState(if(dragging && motion)1f else 0f,tween(LocalStyle.current.ms(155)),label="Grid lift")
    val card=remember{androidx.compose.foundation.shape.RoundedCornerShape(18.dp)}
    fun take(drag:Boolean){
        settle?.cancel()
        offset=Offset.Zero
        dragging=drag
    }
    fun release(){
        dragging=false
        if(!motion)offset=Offset.Zero
        else {
            val start=offset
            settle=scope.launch {
                animate(1f,0f,animationSpec=spring(dampingRatio=1f,stiffness=570f)){t,_->offset=start*t}
            }
        }
    }
    val rtl=androidx.compose.ui.platform.LocalLayoutDirection.current==androidx.compose.ui.unit.LayoutDirection.Rtl
    Box(modifier.zIndex(if(active)2f else 0f).onSizeChanged{width=it.width;height=it.height}
        .then(if(!enabled)Modifier else Modifier.semantics {
            customActions=buildList{
                add(CustomAccessibilityAction("Share file"){onShare();true})
                add(CustomAccessibilityAction("Delete file"){onDelete();true})
                if(index>0)add(CustomAccessibilityAction("Move earlier"){onMove(index-1);true})
                if(index<count-1)add(CustomAccessibilityAction("Move later"){onMove(index+1);true})
            }
        }.pointerInput(index,count,motion){
            detectHorizontalDragGestures(onDragStart={take(false)},onDragCancel={release()},onDragEnd={
                val action=swipeAction(offset.x,size.width)
                release()
                if(action>0)onShare() else if(action<0)onDelete()
            }){change,dx->change.consume();offset=Offset((offset.x+dx).coerceIn(-width*.55f,width*.55f),0f)}
        })){
        if(swipeDirection!=0)Text(if(swipeDirection>0)"Share" else "Delete",Modifier.align(if(swipeDirection>0)Alignment.CenterStart else Alignment.CenterEnd),style=MaterialTheme.typography.labelSmall)
        Box(Modifier.fillMaxWidth().graphicsLayer{translationX=offset.x;translationY=offset.y
            scaleX=1f+.035f*lift;scaleY=scaleX;rotationZ=1.3f*lift
            shape=card;shadowElevation=lift*16.dp.toPx()
        }){
            content()
            if(enabled && count>1){
                val ink=MaterialTheme.colorScheme.onSurfaceVariant
                Canvas(Modifier.align(Alignment.TopEnd).size(44.dp).semantics{contentDescription="Drag within group"}.pointerInput(index,count,rtl,motion){
                    detectDragGestures(onDragStart={take(true)},onDragCancel={dragging=false;offset=Offset.Zero},onDragEnd={
                        val to=gridDrop(index,count,offset.x*(if(rtl)-1 else 1)/width,offset.y/height)
                        dragging=false
                        offset=Offset.Zero
                        if(to!=index)onMove(to)
                    }){change,delta->change.consume();offset+=delta}
                }){
                    for(x in listOf(-1,1))for(y in -1..1)
                        drawCircle(ink,1.6.dp.toPx(),center+Offset(x*3.dp.toPx(),y*6.dp.toPx()))
                }
            }
        }
    }
}
