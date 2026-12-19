// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.text
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import dev.offlineoffice.app.doc.DocumentKind
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.offlineoffice.app.doc.Conversion
import kotlinx.coroutines.launch
import kotlin.math.abs

internal enum class Destination(val title:String,val suffix:String) {
    PDF("PDF","pdf"), EXCEL("Excel","xlsx"), WORD("Word","docx"), TEXT("Text","txt"),
    SLIDES("PPT","pptx"), CSV("CSV","csv"), JPG("JPG","jpg"), PNG("PNG","png");
    val choices get()=Conversion.entries.filter{it.extension==suffix}
}

@Composable internal fun ConversionPages(close:()->Unit, office:((DocumentKind)->Unit)?=null, choose:(Conversion)->Unit){
    val pages=Destination.entries
    // Always land in the middle copy with one real neighbor on either side.
    val middle=pages.size*500
    val pager=rememberPagerState(initialPage=middle,pageCount={middle*2})
    val reduced=!feedbackMotionEnabled()
    val duration=if(reduced)0 else LocalStyle.current.ms(230)
    val motion=tween<Float>(duration)
    // Cache a few blur radii instead of allocating a full render effect per frame.
    val density=androidx.compose.ui.platform.LocalDensity.current.density
    val blur=remember(density,reduced){
        if(reduced)emptyList() else List(4){i->
            val px=density*(i+1)*.65f
            BlurEffect(px,px,TileMode.Clamp)
        }
    }
    var settling by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val scope=rememberCoroutineScope()
    val dark=LocalDarkTheme.current
    var requested by remember{mutableIntStateOf(middle)}
    fun settle(index:Int){
        settling?.cancel()
        requested=index.coerceIn(0,middle*2-1)
        settling=scope.launch {
            pager.animateScrollToPage(requested,animationSpec=motion)
            if(index<pages.size || index>=middle*2-pages.size){
                pager.scrollToPage(middle+index%pages.size)
            }
        }
    }
    fun stepPage(step:Int){
        val base=if(settling?.isActive==true)requested else pager.currentPage
        settle((base+step).coerceIn(pager.currentPage-2,pager.currentPage+2))
    }
    val context=androidx.compose.ui.platform.LocalContext.current
    val prefs=remember(context){context.getSharedPreferences("imagePdf",android.content.Context.MODE_PRIVATE)}
    var previewCopy by remember{mutableStateOf(prefs.getBoolean("previewCopy",false))}
    var openAfter by remember{mutableStateOf(prefs.getBoolean("openAfter",true))}
    var pinned by remember{mutableStateOf(prefs.getStringSet("pinned",emptySet()).orEmpty().toSet())}
    var browse by remember{mutableStateOf(false)}
    var options by remember{mutableStateOf(false)}
    var query by remember{mutableStateOf("")}
    Dialog(close,properties=DialogProperties(usePlatformDefaultWidth=false)){
      Surface(Modifier.fillMaxSize()){
       Column(Modifier.fillMaxSize().safeDrawingPadding()){
        Row(Modifier.fillMaxWidth().padding(horizontal=5.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically){
            IconButton(onClick=close){Icon(Icons.AutoMirrored.Outlined.ArrowBack,"Close conversion")}
            Text("Convert files",Modifier.weight(1f),style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
            TextButton(onClick={browse=!browse}){Text(if(browse)"Cards" else "Find")}
        }
        if(browse){
            if(options)ConversionOptions{options=false}
            OutlinedTextField(query,{query=it.take(60)},label={Text("Search conversions")},trailingIcon={TextButton(onClick={options=true}){Text("Options")}},singleLine=true,modifier=Modifier.padding(horizontal=16.dp).fillMaxWidth())
            Row(Modifier.padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically){
                Text("Open supported documents after saving",Modifier.weight(1f))
                Switch(openAfter,{openAfter=it;prefs.edit().putBoolean("openAfter",it).apply()})
            }
            Row(Modifier.padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically){
                Text("Preview single copies before saving",Modifier.weight(1f))
                Switch(previewCopy,{previewCopy=it;prefs.edit().putBoolean("previewCopy",it).apply()})
            }
            val results=Conversion.entries.filter{choice->
                val description=choice.label+" "+choice.hint+" "+choice.extension
                if(query.contains(" to ",true))choice.label.contains(query.trim(),true) else query.trim().split(" ").all{description.contains(it,true)}
            }.sortedByDescending{it.name in pinned}
            LazyColumn(Modifier.weight(1f).fillMaxWidth(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                if(results.isEmpty())item{Text("No matching conversions")}
                for(choice in results)item(key=choice.name){
                    OutlinedCard(onClick={choose(choice)},modifier=Modifier.fillMaxWidth()){
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                        Column(Modifier.weight(1f).padding(16.dp)){
                            Text(choice.label,style=MaterialTheme.typography.titleMedium)
                            Text(choice.hint,style=MaterialTheme.typography.bodySmall)
                        }
                        val favorite=choice.name in pinned
                        IconButton(onClick={
                            pinned=if(favorite)pinned-choice.name else pinned+choice.name
                            prefs.edit().putStringSet("pinned",pinned).apply()
                        }){
                            Icon(if(favorite)Icons.Filled.Star else Icons.Outlined.StarOutline,if(favorite)"Unpin ${choice.label}" else "Pin ${choice.label}",tint=MaterialTheme.colorScheme.primary)
                        }
                        }
                    }
                }
            }
        }else{
        val rtl=androidx.compose.ui.platform.LocalLayoutDirection.current==androidx.compose.ui.unit.LayoutDirection.Rtl
        // One horizontal gesture moves at most one card. Let vertical movement scroll the list.
        Box(Modifier.fillMaxWidth().weight(1f).clipToBounds().pointerInput(pager,rtl,duration){
            var start=0
            var distance=0f
            detectHorizontalDragGestures(
                onDragStart={
                    settling?.cancel()
                    start=pager.currentPage
                    // Re-grabbing during a snap begins at the visible position.
                    distance=pager.currentPageOffsetFraction*pager.layoutInfo.pageSize
                },
                onDragCancel={settle(start)},
                onDragEnd={settle(start+when{
                    distance>size.width*.19f->1
                    distance< -size.width*.19f-> -1
                    else->0
                })}
            ){change,delta->
                change.consume()
                val step=if(rtl)delta else -delta
                val limit=pager.layoutInfo.pageSize.toFloat()
                val next=(distance+step).coerceIn(-limit,limit)
                distance+=pager.dispatchRawDelta(next-distance)
            }
        }){
        HorizontalPager(pager,Modifier.fillMaxSize(),userScrollEnabled=false,
            contentPadding=PaddingValues(horizontal=31.dp,vertical=12.dp),
            beyondViewportPageCount=1){i->
            val number=i%pages.size
            val target=pages[number]
            val choices=remember(i){target.choices}
            val black=LocalAmoled.current
            val hue=when(target){
                Destination.PDF->Color(0xffaecfff)
                Destination.EXCEL->Color(0xff99e4c9)
                Destination.PNG, Destination.WORD->Color(0xffffc9a4)
                Destination.TEXT->Color(0xffd1baff)
                Destination.JPG, Destination.SLIDES->Color(0xffffc0d1)
                Destination.CSV->Color(0xffd7eba4)
            }
            val (start,end)=when(target){
                Destination.PDF -> if(black) Color(0xff1B3351) to Color(0xff000000) else if(dark) Color(0xff1B3351) to Color(0xff070C10) else Color(0xffEAF4F3) to Color(0xffFAFBFB)
                Destination.EXCEL -> if(black) Color(0xff113C32) to Color(0xff000000) else if(dark) Color(0xff113C32) to Color(0xff070C10) else Color(0xffEAF4F3) to Color(0xffFAFBFB)
                Destination.PNG, Destination.WORD -> if(black) Color(0xff402B22) to Color(0xff000000) else if(dark) Color(0xff402B22) to Color(0xff070C10) else Color(0xffEAF4F3) to Color(0xffFAFBFB)
                Destination.TEXT -> if(black) Color(0xff312747) to Color(0xff000000) else if(dark) Color(0xff312747) to Color(0xff070C10) else Color(0xffEAF4F3) to Color(0xffFAFBFB)
                Destination.JPG, Destination.SLIDES -> if(black) Color(0xff402632) to Color(0xff000000) else if(dark) Color(0xff402632) to Color(0xff070C10) else Color(0xffEAF4F3) to Color(0xffFAFBFB)
                Destination.CSV -> if(black) Color(0xff2D391E) to Color(0xff000000) else if(dark) Color(0xff2D391E) to Color(0xff070C10) else Color(0xffEAF4F3) to Color(0xffFAFBFB)
            }
            val accent=if(dark)hue else MaterialTheme.colorScheme.primary
            val shape=RoundedCornerShape(30.dp)
            val active=pager.currentPage==i
            Box(Modifier.fillMaxSize().zIndex(if(active)1f else 0f).graphicsLayer{
                val offset=(pager.currentPage-i+pager.currentPageOffsetFraction).coerceIn(-1f,1f)
                val depth=abs(offset)
                scaleX=1f-.10f*depth
                scaleY=1f-.17f*depth
                translationX=offset*size.width*(if(rtl)-.095f else .095f)
                translationY=depth*9.dp.toPx()
                alpha=1f-.56f*depth
                shadowElevation=(12f-9f*depth).dp.toPx()
                this.shape=shape
                renderEffect=if(depth>.20f && !reduced)blur[((depth-.2f)*5).toInt().coerceIn(0,3)] else null
            }.clip(shape).background(Brush.verticalGradient(listOf(start,end))).border(1.dp,hue.copy(.46f),shape)
                .then(if(active)Modifier else Modifier.clearAndSetSemantics{})){
                LazyColumn(Modifier.fillMaxSize(),userScrollEnabled=active,
                    contentPadding=PaddingValues(horizontal=14.dp,vertical=18.dp),
                    verticalArrangement=Arrangement.spacedBy(7.dp)){
                    item{
                        Row(Modifier.padding(horizontal=6.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically){
                            Column(Modifier.weight(1f)){
                                Text("OUTPUT  /  ${(number+1).toString().padStart(2,'0')}",color=accent,fontSize=11.sp,fontWeight=FontWeight.Bold,letterSpacing=1.sp)
                                Text("Create "+if(target==Destination.SLIDES)"Slides" else target.title,
                                    Modifier.semantics{heading()},style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Bold)
                            }
                            Canvas(Modifier.size(48.dp).background(hue.copy(.18f),RoundedCornerShape(16.dp))){
                                val u=size.width/48f
                                fun line(x:Int,y:Int,a:Int,b:Int)=drawLine(accent,Offset(x*u,y*u),Offset(a*u,b*u),2*u,StrokeCap.Round)
                                line(24,11,24,30);line(17,23,24,30);line(31,23,24,30)
                                line(12,30,12,36);line(12,36,36,36);line(36,36,36,30)
                            }
                        }
                    }
                    for(choice in choices){
                        if(choice==Conversion.OFFICE_PDF){
                            for((kind,title) in listOf(DocumentKind.WORD to "Word",DocumentKind.SPREADSHEET to "Excel",DocumentKind.PRESENTATION to "PowerPoint")){
                                item{ConversionLine("$title to PDF","",active,accent){if(office==null) choose(choice) else office(kind)}}
                            }
                        }else item{ConversionLine(choice.label,choice.hint,active,accent){choose(choice)}}
                    }
                    item{Text("Select multiple files for a batch.",Modifier.padding(6.dp),style=MaterialTheme.typography.bodySmall)}
                }
                if(!active)Box(Modifier.matchParentSize().clickable{settle(i)})
            }
        }
        // Keep edge targets in the visible gutters, outside the transformed contents.
        for(step in listOf(-1,1)){
            val next=pager.currentPage+step
            Box(Modifier.align(if(step<0)Alignment.CenterStart else Alignment.CenterEnd)
                .width(28.dp).fillMaxHeight(.78f).clickable(onClickLabel=pages[Math.floorMod(next,pages.size)].title){
                    settle(next)
                })
        }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal=10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
            val pos=pager.currentPage%pages.size
            TextButton(onClick={stepPage(-1)}){Text("Back")}
            Row(horizontalArrangement=Arrangement.spacedBy(5.dp)){
                pages.indices.forEach{index->
                    val width by animateDpAsState(if(pos==index)18.dp else 7.dp,tween(if(reduced)0 else 200),label="Output indicator")
                    Box(Modifier.size(width,7.dp).background(if(pos==index)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,RoundedCornerShape(4.dp)))
                }
            }
            TextButton(onClick={stepPage(1)}){Text("Next")}
        }
       }
       }
      }
    }
}

@Composable private fun ConversionLine(title:String,hint:String,active:Boolean,accent:Color,choose:()->Unit){
    val press=remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val source=title.substringBefore(" to ")
    val destination=title.substringAfter(" to ").substringBefore(" · ")
    val variant=title.substringAfter(" · ","")
    val kind=when(source){
        "Word"->DocumentKind.WORD
        "Excel","CSV or TSV"->DocumentKind.SPREADSHEET
        "PowerPoint"->DocumentKind.PRESENTATION
        "PDF"->DocumentKind.PDF
        else->DocumentKind.TEXT
    }
    val format=formats.find{it.kind==kind}
    val dark=LocalDarkTheme.current
    val ink=(if(dark)format?.tint else format?.ink)?:accent
    Surface(onClick=choose,enabled=active,interactionSource=press,modifier=Modifier.fillMaxWidth().pressSpring(press),
        shape=RoundedCornerShape(18.dp),border=BorderStroke(1.dp,accent.copy(.10f)),
        color=if(dark)Color(0xff090F15) else Color.White,contentColor=MaterialTheme.colorScheme.onSurface){
        Row(Modifier.heightIn(min=66.dp).padding(horizontal=14.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(12.dp)){
            Box(Modifier.size(38.dp).background(ink.copy(.1f),RoundedCornerShape(12.dp)),contentAlignment=Alignment.Center){
                Icon(kind.icon,null,tint=ink)
            }
            Column(Modifier.weight(1f).clearAndSetSemantics{
                text=AnnotatedString(title)
                if(hint.isNotEmpty())stateDescription=hint
            }){
                Text(when{
                    variant.isNotEmpty()->"$source · $variant"
                    title=="Word to Excel"->"Word tables"
                    title=="PDF to Word"->"PDF · editable"
                    title=="Images to JPG" || title=="Images to PNG"->"Images · HEIC, WebP"
                    else->source
                },style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold)
                Text("to $destination",color=accent,style=MaterialTheme.typography.bodyMedium)
            }
            Canvas(Modifier.size(16.dp)){
                val u=size.width/16f
                val side=if(layoutDirection==androidx.compose.ui.unit.LayoutDirection.Rtl)11f else 5f
                for(y in listOf(3f,13f))drawLine(accent,Offset(side*u,y*u),Offset((16-side)*u,8*u),2*u,StrokeCap.Round)
            }
        }
    }
}
