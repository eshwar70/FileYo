// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import androidx.compose.foundation.*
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
    SLIDES("PPT","pptx"), CSV("CSV","csv"), JSON("JSON","json");
    val choices get()=Conversion.entries.filter{it.extension==suffix}
}

@Composable internal fun ConversionPages(close:()->Unit, office:((DocumentKind)->Unit)?=null, choose:(Conversion)->Unit){
    val pages=Destination.entries
    val pager=rememberPagerState(pageCount={pages.size})
    val scope=rememberCoroutineScope()
    val dark=LocalDarkTheme.current
    ToolWindow("Convert files",close){
        val rtl=androidx.compose.ui.platform.LocalLayoutDirection.current==androidx.compose.ui.unit.LayoutDirection.Rtl
        // One horizontal gesture moves at most one card. Let vertical movement scroll the list.
        Box(Modifier.fillMaxWidth().weight(1f).clipToBounds().pointerInput(pager,rtl){
            var start=0
            var distance=0f
            var settling:kotlinx.coroutines.Job?=null
            fun settle(index:Int) {
                settling=scope.launch { pager.animateScrollToPage(index.coerceIn(0,pages.lastIndex)) }
            }
            detectHorizontalDragGestures(
                onDragStart={settling?.cancel();start=pager.currentPage;distance=0f},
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
                pager.dispatchRawDelta(next-distance)
                distance=next
            }
        }){
        HorizontalPager(pager,Modifier.fillMaxSize(),userScrollEnabled=false,
            contentPadding=PaddingValues(horizontal=28.dp,vertical=18.dp),
            beyondViewportPageCount=1){i->
            val target=pages[i]
            val choices=remember(i){target.choices}
            val black=LocalAmoled.current
            val (start,end)=when(target){
                Destination.PDF -> if(black) Color(0xff1A293A) to Color(0xff101B29) else if(dark) Color(0xff34475B) to Color(0xff293B4E) else Color(0xffDFE9F7) to Color(0xffC6D8EE)
                Destination.EXCEL -> if(black) Color(0xff122F27) to Color(0xff0A1E1A) else if(dark) Color(0xff2C4D46) to Color(0xff213F3B) else Color(0xffDBF1E9) to Color(0xffBDE2D5)
                Destination.WORD -> if(black) Color(0xff31241C) to Color(0xff211813) else if(dark) Color(0xff514239) to Color(0xff43352D) else Color(0xffF9E8DC) to Color(0xffF0D3BE)
                Destination.TEXT -> if(black) Color(0xff271F35) to Color(0xff191425) else if(dark) Color(0xff443D55) to Color(0xff383247) else Color(0xffEAE5F5) to Color(0xffDAD1EC)
                Destination.SLIDES -> if(black) Color(0xff321D29) to Color(0xff24131D) else if(dark) Color(0xff503943) to Color(0xff402D38) else Color(0xffF5E3E8) to Color(0xffECCAD4)
                Destination.CSV -> if(black) Color(0xff222D18) to Color(0xff172111) else if(dark) Color(0xff414E35) to Color(0xff303D27) else Color(0xffE7EFDB) to Color(0xffD6E4BF)
                Destination.JSON -> if(black) Color(0xff142E36) to Color(0xff0D2029) else if(dark) Color(0xff314B54) to Color(0xff213C45) else Color(0xffDCEEF2) to Color(0xffC4DEE6)
            }
            val shape=RoundedCornerShape(30.dp)
            val active=pager.currentPage==i
            Box(Modifier.fillMaxSize().zIndex(if(active)1f else 0f).graphicsLayer{
                val offset=(pager.currentPage-i+pager.currentPageOffsetFraction).coerceIn(-1f,1f)
                val depth=abs(offset)
                scaleX=1f-.15f*depth
                scaleY=1f-.20f*depth
                translationX=offset*size.width*(if(rtl)-.24f else .24f)
                translationY=depth*9.dp.toPx()
                alpha=1f-.42f*depth
                shadowElevation=(12f-9f*depth).dp.toPx()
                this.shape=shape
                renderEffect=if(depth>.1f)BlurEffect(depth*3.dp.toPx(),depth*3.dp.toPx(),TileMode.Clamp) else null
            }.clip(shape).background(Brush.linearGradient(listOf(start,end)))
                .then(if(active)Modifier else Modifier.clearAndSetSemantics{})){
                LazyColumn(Modifier.fillMaxSize(),userScrollEnabled=active,
                    contentPadding=PaddingValues(horizontal=14.dp,vertical=18.dp),
                    verticalArrangement=Arrangement.spacedBy(7.dp)){
                    item{
                        Text("Create "+when(target){Destination.SLIDES->"PowerPoint";else->target.title},
                            Modifier.padding(horizontal=6.dp,vertical=8.dp),style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
                    }
                    for(choice in choices){
                        if(choice==Conversion.OFFICE_PDF){
                            for((kind,title) in listOf(DocumentKind.WORD to "Word",DocumentKind.SPREADSHEET to "Excel",DocumentKind.PRESENTATION to "PowerPoint")){
                                item{ConversionLine("$title to PDF","",active){if(office==null) choose(choice) else office(kind)}}
                            }
                        }else item{ConversionLine(choice.label,choice.hint,active){choose(choice)}}
                    }
                    item{Text("Select multiple files for a batch.",Modifier.padding(6.dp),style=MaterialTheme.typography.bodySmall)}
                }
                if(!active)Box(Modifier.matchParentSize().clickable{scope.launch{pager.animateScrollToPage(i)}})
            }
        }
        // Keep edge targets in the visible gutters, outside the transformed contents.
        for(step in listOf(-1,1)){
            val next=pager.currentPage+step
            if(next in pages.indices)Box(Modifier.align(if(step<0)Alignment.CenterStart else Alignment.CenterEnd)
                .width(28.dp).fillMaxHeight(.78f).clickable(onClickLabel=pages[next].title){
                    scope.launch{pager.animateScrollToPage(next)}
                })
        }
        }
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
            val pos=pager.currentPage
            TextButton(enabled=pos>0,onClick={scope.launch{pager.animateScrollToPage(pos-1)}}){Text("Back")}
            Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){
                pages.indices.forEach{index-> Box(Modifier.size(if(pos==index)14.dp else 6.dp,6.dp)
                    .background(if(pos==index)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,RoundedCornerShape(4.dp)))}
            }
            TextButton(enabled=pos<pages.lastIndex,onClick={scope.launch{pager.animateScrollToPage(pos+1)}}){Text("Next")}
        }
    }
}

@Composable private fun ConversionLine(title:String,hint:String,active:Boolean,choose:()->Unit){
    val press = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Surface(onClick=choose,enabled=active,interactionSource=press,modifier=Modifier.fillMaxWidth().pressSpring(press),shape=RoundedCornerShape(16.dp),
        color=MaterialTheme.colorScheme.surface.copy(alpha=.68f),contentColor=MaterialTheme.colorScheme.onSurface){
        Column(Modifier.heightIn(min=52.dp).padding(horizontal=14.dp,vertical=9.dp),verticalArrangement=Arrangement.Center){
            Text(title,style=MaterialTheme.typography.titleSmall,fontWeight=FontWeight.Bold)
            if(hint.isNotBlank())Text(hint,style=MaterialTheme.typography.bodySmall)
        }
    }
}
