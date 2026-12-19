// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import dev.offlineoffice.app.doc.DocumentKind
import dev.offlineoffice.app.doc.NewFile
import dev.offlineoffice.app.doc.NewFileType
import kotlin.math.*

private data class Selection(val file:NewFile, val point:Offset, val color:Color, val edge:Color)

private fun smooth(x:Float):Float {
    val t=x.coerceIn(0f,1f)
    return t*t*(3-2*t)
}

@Composable
internal fun NewFileSheet(origin:Rect, onCreate:(NewFile)->Unit, onDismiss:()->Unit) {
    var naming by rememberSaveable { mutableStateOf(false) }
    var more by rememberSaveable { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Selection?>(null) }
    val motion=feedbackMotionEnabled()
    val timing=LocalStyle.current
    val morph=remember { Animatable(if(motion)0f else 1f) }
    val panelPath=remember { Path() }
    val ink=remember { Path() }
    val complete by rememberUpdatedState(onCreate)
    val dismiss by rememberUpdatedState(onDismiss)
    val paint=remember { Animatable(0f) }
    val colors=MaterialTheme.colorScheme
    val dark=LocalDarkTheme.current
    val black=LocalAmoled.current
    val end=if(black) Color(0xff0b1214) else colors.surface
    val tints=when{
        black->listOf(Color(0xff203759),Color(0xff103f35),Color(0xff492e23),Color(0xff512438))
        dark->listOf(Color(0xff263b53),Color(0xff1c493f),Color(0xff402d25),Color(0xff44242d))
        else->formats.map{it.tint}
    }
    val edges=if(dark)listOf(Color(0xffb9d5ff),Color(0xff99e4cf),Color(0xffffcbab),Color(0xffffbac8)) else formats.map{it.ink}
    fun choose(file:NewFile,coordinates:LayoutCoordinates?,index:Int){
        // Layout callbacks need not run when just the popup graphics layer moves.
        // Sample the actual screen position at activation, after all transforms.
        val point=coordinates?.takeIf { it.isAttached }?.boundsInRoot()?.center ?: Offset.Zero
        if(!closing && selected==null) selected=Selection(file,point,tints[index],edges[index])
    }
    LaunchedEffect(closing,motion){
        val target=if(closing)0f else 1f
        if(motion) morph.animateTo(target,tween(timing.ms(if(closing)195 else 250),easing=LinearEasing))
        else morph.snapTo(target)
        if(closing) dismiss()
    }
    LaunchedEffect(selected,motion){
        val pick=selected ?: return@LaunchedEffect
        if(motion)paint.animateTo(1f,tween(timing.ms(350),easing=FastOutSlowInEasing))
        if(selected===pick && !closing)complete(pick.file)
    }
    BackHandler {
        when {
            selected!=null -> {selected=null;closing=true}
            more -> more=false
            else -> closing=true
        }
    }
    Box(Modifier.fillMaxSize()){
        Box(Modifier.matchParentSize().graphicsLayer {alpha=.56f * smooth(morph.value)}.background(Color.Black)
            .pointerInput(selected){detectTapGestures { if(selected==null)closing=true }})
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp),contentAlignment=Alignment.Center){
            val density=LocalDensity.current
            val height=minOf(maxHeight,404.dp * density.fontScale.coerceIn(1f,1.6f))
            var target by remember { mutableStateOf(Rect.Zero) }
            Box(Modifier.widthIn(max=342.dp).fillMaxWidth().height(height)
                .onGloballyPositioned { target=it.boundsInRoot() }
                .graphicsLayer {
                    val t=morph.value
                    if(origin.isEmpty){
                        // Overflow menu and keyboard shortcuts have no button bounds.
                        alpha=smooth(t)
                        scaleX=.86f+.14f*smooth(t)
                        scaleY=scaleX
                    }else if(!target.isEmpty){
                        translationX=(origin.left-target.left)*(1-t).pow(3)
                        translationY=(origin.top-target.top)*(1-smooth(t))
                    }
                }.drawWithContent {
                    val t=if(origin.isEmpty)1f else morph.value
                    val p=smooth(t)
                    val q=1-(1-t).pow(3)
                    val w=origin.width+(size.width-origin.width)*q
                    val h=origin.height+(size.height-origin.height)*p
                    val corner=CornerRadius((16+12*p).dp.toPx())
                    val path=panelPath.apply{reset();addRoundRect(RoundRect(Rect(Offset.Zero,Size(w,h)),corner))}
                    drawPath(path,lerp(colors.primary,end,smooth(t*1.45f)))
                    clipPath(path){this@drawWithContent.drawContent()}
                    drawPath(path,lerp(colors.primary,colors.outlineVariant,q),style=Stroke(1.dp.toPx()))
                }.pointerInput(Unit){detectTapGestures { }}){
                if(!origin.isEmpty){
                    Row(Modifier.clearAndSetSemantics{}.size(with(density){origin.width.toDp()},with(density){origin.height.toDp()})
                        .graphicsLayer{alpha=1-smooth(morph.value*2.4f)},
                        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.Center){
                        Text("+   New",color=colors.onPrimary,style=MaterialTheme.typography.labelLarge)
                    }
                }
                Column(Modifier.fillMaxSize().graphicsLayer {alpha=smooth((morph.value-.32f)/.64f)}
                    .verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Text(if(more)"More formats" else "New document",Modifier.weight(1f).semantics{heading()},
                            style=MaterialTheme.typography.titleLarge,color=colors.onSurface)
                        IconButton(onClick={if(selected==null)closing=true}){Icon(Icons.Outlined.Close,"Close new document",tint=colors.onSurface)}
                    }
                    if(!more){
                        repeat(2){row->
                            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
                                repeat(2){column->
                                    val i=row*2+column
                                    val f=formats[i]
                                    var point by remember { mutableStateOf<LayoutCoordinates?>(null) }
                                    Surface(onClick={choose(NewFile.of(f.type),point,i)},
                                        modifier=Modifier.weight(1f).onGloballyPositioned{point=it},
                                        color=tints[i],contentColor=colors.onSurface,shape=MaterialTheme.shapes.large){
                                        Column(Modifier.heightIn(min=120.dp).padding(8.dp),
                                            verticalArrangement=Arrangement.spacedBy(6.dp,Alignment.CenterVertically),
                                            horizontalAlignment=Alignment.CenterHorizontally){
                                            Icon(f.kind.icon,null,tint=edges[i])
                                            Text(f.label,style=MaterialTheme.typography.titleMedium)
                                            Text(f.type.extension.uppercase(),color=edges[i],style=MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                            }
                        }
                        OutlinedButton(onClick={more=true},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){
                            Text("More formats")
                        }
                    }else{
                        for(type in NewFileType.entries.filter{t->formats.none{it.type==t}}){
                            var point by remember { mutableStateOf<LayoutCoordinates?>(null) }
                            val i=when(type.category){
                                NewFileType.Category.SPREADSHEET->1
                                NewFileType.Category.PRESENTATION->2
                                else->0
                            }
                            TextButton(onClick={choose(NewFile.of(type),point,i)},
                                modifier=Modifier.fillMaxWidth().onGloballyPositioned{point=it}){
                                Text(type.label,Modifier.weight(1f),color=colors.onSurface)
                                Text(type.extension.uppercase(),color=edges[i])
                            }
                        }
                        TextButton(onClick={naming=true}) {Text("Empty file…")}
                        TextButton(onClick={more=false}) {Text("Main formats")}
                    }
                }
            }
        }
        selected?.let{pick->
            Canvas(Modifier.matchParentSize().pointerInput(Unit){detectTapGestures { }}){
                val t=paint.value
                val o=if(pick.point==Offset.Zero)center else pick.point
                val path=ink
                path.reset()
                InkContour.trace(o.x,o.y,size.width,size.height,t,24.dp.toPx()){i,x,y->
                    if(i==0)path.moveTo(x,y) else path.lineTo(x,y)
                }
                path.close()
                if(black){
                    drawPath(path,pick.edge.copy(alpha=.18f),style=Stroke(13.dp.toPx()))
                    drawPath(path,pick.edge.copy(alpha=.84f),style=Stroke(5.dp.toPx()))
                }
                drawPath(path,pick.color)
            }
        }
    }
    if(naming) EmptyFileDialog(onCreate={naming=false; choose(it,null,0)},onDismiss={naming=false})
}

@Composable
private fun EmptyFileDialog(onCreate: (NewFile) -> Unit, onDismiss: () -> Unit) {
    // The name is selected up to the extension, ready to type over.
    var name by remember { mutableStateOf(TextFieldValue("Untitled.txt", TextRange(0, "Untitled".length))) }
    val trimmed = name.text.trim()
    val ext = trimmed.substringAfterLast('.', "")
    val valid = trimmed.isNotEmpty() && ext.isNotEmpty() && trimmed.substringBeforeLast('.').isNotBlank() && '/' !in trimmed
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Empty file") },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.focusRequester(focus),
                    label = { Text("File name") },
                    singleLine = true,
                    isError = trimmed.isNotEmpty() && !valid,
                    supportingText = {
                        Text(
                            when {
                                trimmed.isNotEmpty() && !valid -> "Add an extension, such as .txt"
                                DocumentKind.detect(trimmed, NewFileType.mimeTypeFor(trimmed)) == null -> "FileYo will open it as plain text."
                                else -> "The extension decides how FileYo opens it."
                            },
                        )
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (valid) onCreate(NewFile.named(trimmed)) }),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onCreate(NewFile.named(trimmed)) }, enabled = valid) { Text("Create") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
