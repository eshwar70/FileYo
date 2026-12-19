// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlin.math.*
import kotlinx.coroutines.launch

internal fun swipeAction(distance:Float,width:Int):Int =
    if(width<=0 || abs(distance)<width*.28f) 0 else if(distance>0)1 else -1

internal fun movedIndex(from:Int,travel:Float,height:Int,count:Int):Int =
    if(height<=0 || count==0)from else (from+(travel/height).roundToInt()).coerceIn(0,count-1)

// Preview the gap without mutating the lazy list beneath the active pointer.
@Stable
internal class RecentDrag {
    var source by mutableIntStateOf(-1)
    var destination by mutableIntStateOf(-1)
    var stride by mutableIntStateOf(0)
    fun offset(index:Int):Float = when {
        source<0 || destination<0 -> 0f
        index>source && index<=destination -> -stride.toFloat()
        index<source && index>=destination -> stride.toFloat()
        else -> 0f
    }
}

@Composable
internal fun RecentMotion(modifier:Modifier,index:Int,count:Int,share:()->Unit,delete:()->Unit,
                          reorder:(Int)->Unit,drag:RecentDrag=remember{RecentDrag()},content:@Composable ()->Unit){
    var dx by remember{mutableFloatStateOf(0f)}
    var dy by remember{mutableFloatStateOf(0f)}
    var raised by remember{mutableStateOf(false)}
    var swiping by remember{mutableStateOf(false)}
    // While a finger is down, update the layer directly. Going through
    // animate*AsState for every event was one frame behind the pointer.
    val motion=feedbackMotionEnabled()
    val style=LocalStyle.current
    val direction by remember{derivedStateOf{dx.compareTo(0f)}}
    val rounded=remember{RoundedCornerShape(16.dp)}
    var rebound by remember{mutableStateOf<kotlinx.coroutines.Job?>(null)}
    val lift by animateFloatAsState(if(raised)1f else 0f,tween(if(motion)style.ms(160) else 0),label="lift")
    val scope=rememberCoroutineScope()
    var settling by remember{mutableStateOf<kotlinx.coroutines.Job?>(null)}
    val gap by animateFloatAsState(drag.offset(index),if(!motion || drag.source<0)snap() else tween(style.ms(165)),label="gap")
    val move by rememberUpdatedState(reorder)
    val send by rememberUpdatedState(share)
    val remove by rememberUpdatedState(delete)
    Box(modifier.zIndex(if(raised)2f else 0f).semantics{
        customActions=buildList{
            add(CustomAccessibilityAction("Share file"){send();true})
            add(CustomAccessibilityAction("Delete file"){remove();true})
            if(index>0)add(CustomAccessibilityAction("Move up"){move(index-1);true})
            if(index<count-1)add(CustomAccessibilityAction("Move down"){move(index+1);true})
        }
    }.pointerInput(index,count,drag,motion){
        // One recognizer. Yield early vertical movement to the scrolling list.
        val slop=viewConfiguration.touchSlop
        val hold=viewConfiguration.longPressTimeoutMillis
        kotlinx.coroutines.coroutineScope {
            val owner=this
            awaitEachGesture {
                val down=awaitFirstDown(requireUnconsumed=false)
                rebound?.cancel()
                dx=0f
                val width=size.width
                val height=size.height
                fun liftRow(){
                    settling?.cancel()
                    dy=0f
                    drag.stride=height
                    drag.destination=index
                    drag.source=index
                    raised=true
                }
                val timer=owner.launch {
                    kotlinx.coroutines.delay(hold)
                    if(!swiping && count>1)liftRow()
                }
                var action=0
                var target=index
                try {
                    while(true){
                        val pointers=awaitPointerEvent(PointerEventPass.Initial).changes
                        val event=pointers.singleOrNull()?:break
                        if(event.id!=down.id)break
                        if(!event.pressed){
                            if(raised || swiping)event.consume()
                            if(raised)target=movedIndex(index,dy,height,count)
                            if(swiping)action=swipeAction(dx,width)
                            break
                        }
                        if(event.isConsumed)break
                        val delta=event.position-down.position
                        if(!swiping && !raised){
                            if(count>1 && event.uptimeMillis-down.uptimeMillis>=hold)liftRow()
                            else if(delta.getDistance()>=slop){
                                if(abs(delta.y)>=abs(delta.x))break
                                swiping=true
                                timer.cancel()
                            }
                        }
                        when{
                            raised->{
                                event.consume()
                                dy=delta.y.coerceIn(-index*height.toFloat(),(count-1-index)*height.toFloat())
                                drag.destination=movedIndex(index,dy,height,count)
                            }
                            swiping->{
                                event.consume()
                                dx=delta.x.coerceIn(-width*.55f,width*.55f)
                            }
                        }
                    }
                } finally {
                    timer.cancel()
                    if(raised){
                        drag.source=-1
                        drag.destination=-1
                        // The drop commits the new list position in this frame.
                        dy-=(target-index)*height
                        if(!motion)dy=0f else if(dy!=0f)settling=scope.launch {
                            animate(dy,0f,animationSpec=spring(dampingRatio=1f,stiffness=460f)){value,_->dy=value}
                        }
                    }
                    swiping=false;raised=false
                    if(!motion)dx=0f else if(dx!=0f)rebound=scope.launch {
                        animate(dx,0f,animationSpec=spring(dampingRatio=1f,stiffness=600f)){value,_->dx=value}
                    }
                }
                when(action){1->send();-1->remove();else->if(target!=index)move(target)}
            }
        }
    }.padding(horizontal=14.dp,vertical=4.dp)){
        if(direction!=0){
            Surface(Modifier.matchParentSize(),shape=rounded,color=if(direction>0)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error){
                Box(Modifier.fillMaxSize().padding(horizontal=18.dp),contentAlignment=if(direction>0)Alignment.CenterStart else Alignment.CenterEnd){
                    Text(if(direction>0)"Share" else "Delete")
                }
            }
        }
        Box(Modifier.graphicsLayer{
            translationX=dx;translationY=dy+if(drag.source<0)0f else gap
            scaleX=1f+.036f*lift;scaleY=1f+.045f*lift
            rotationZ=1.45f*lift
            shadowElevation=lift*20.dp.toPx()
            shape=rounded
            clip=lift>0f
        }){content()}
    }
}
