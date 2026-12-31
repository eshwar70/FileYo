// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Slideshow
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.TextSnippet
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import dev.offlineoffice.app.doc.DocumentKind
import androidx.compose.foundation.pager.*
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

private data class SourceIconStyle(val icon: ImageVector, val tile: Color, val ink: Color)

private data class MixCCardStyle(
    val accent: Color,
    val lightSurface: Color,
)

private fun Destination.mixCStyle(dark: Boolean): MixCCardStyle = when (this) {
    Destination.PDF -> MixCCardStyle(
        accent = if (dark) Color(0xFFA8B8C8) else Color(0xFF4A6075),
        lightSurface = Color(0xFFF2F5F8),
    )
    Destination.EXCEL -> MixCCardStyle(
        accent = if (dark) Color(0xFF9EC4B8) else Color(0xFF1E735A),
        lightSurface = Color(0xFFF1F7F4),
    )
    Destination.WORD, Destination.PNG -> MixCCardStyle(
        accent = if (dark) Color(0xFFA6BDD4) else Color(0xFF335A84),
        lightSurface = Color(0xFFF1F5FA),
    )
    Destination.SLIDES, Destination.JPG -> MixCCardStyle(
        accent = if (dark) Color(0xFFB4BFC9) else Color(0xFF586978),
        lightSurface = Color(0xFFF3F5F7),
    )
    Destination.CSV -> MixCCardStyle(
        accent = if (dark) Color(0xFF99BFC2) else Color(0xFF2D6E73),
        lightSurface = Color(0xFFF0F6F6),
    )
    Destination.TEXT -> MixCCardStyle(
        accent = if (dark) Color(0xFFB3ADC4) else Color(0xFF5D5475),
        lightSurface = Color(0xFFF4F3F7),
    )
}

private fun sourceIconStyle(source: String, dark: Boolean, amoled: Boolean): SourceIconStyle {
    val (icon, ink) = when (source) {
        "Word", "DOC or ODT" -> Icons.Outlined.Description to (if (dark) Color(0xFFA6BDD4) else Color(0xFF335A84))
        "Excel", "XLS or ODS" -> Icons.Outlined.TableChart to (if (dark) Color(0xFF9EC4B8) else Color(0xFF1E735A))
        "CSV or TSV", "JSON" -> Icons.Outlined.GridOn to (if (dark) Color(0xFF99BFC2) else Color(0xFF2D6E73))
        "PowerPoint", "PPT or ODP" -> Icons.Outlined.Slideshow to (if (dark) Color(0xFFB4BFC9) else Color(0xFF586978))
        "PDF" -> Icons.Outlined.PictureAsPdf to (if (dark) Color(0xFFA8B8C8) else Color(0xFF4A6075))
        "Images" -> Icons.Outlined.Image to (if (dark) Color(0xFF99BFC2) else Color(0xFF2D6E73))
        "EPUB" -> Icons.AutoMirrored.Outlined.Article to (if (dark) Color(0xFFB3ADC4) else Color(0xFF5D5475))
        "Markdown" -> Icons.AutoMirrored.Outlined.Article to (if (dark) Color(0xFF9EB0B8) else Color(0xFF52656B))
        else -> Icons.Outlined.TextSnippet to (if (dark) Color(0xFF9EB0B8) else Color(0xFF52656B))
    }
    val tile = ink.copy(alpha = if (amoled) 0.14f else if (dark) 0.16f else 0.11f)
    return SourceIconStyle(icon = icon, tile = tile, ink = ink)
}

@Composable internal fun ConversionPages(
    close: () -> Unit,
    office: ((DocumentKind) -> Unit)? = null,
    onHome: (() -> Unit)? = null,
    onOpen: (() -> Unit)? = null,
    onTools: (() -> Unit)? = null,
    onNew: (() -> Unit)? = null,
    choose: (Conversion) -> Unit,
){
    val pages=Destination.entries
    // Always land in the middle copy with one real neighbor on either side.
    val middle=pages.size*500
    val pager=rememberPagerState(initialPage=middle,pageCount={middle*2})
    val reduced=!feedbackMotionEnabled()
    val snapSpec=remember(reduced){
        if(reduced) snap<Float>() else spring(dampingRatio=0.80f,stiffness=Spring.StiffnessMediumLow)
    }
    val flingBehavior=PagerDefaults.flingBehavior(
        state=pager,
        pagerSnapDistance=PagerSnapDistance.atMost(1),
        snapAnimationSpec=snapSpec,
        snapPositionalThreshold=0.25f,
    )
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
    fun settle(index:Int){
        settling?.cancel()
        val target=index.coerceIn(0,middle*2-1)
        settling=scope.launch {
            pager.animateScrollToPage(target,animationSpec=snapSpec)
            if(target<pages.size || target>=middle*2-pages.size){
                pager.scrollToPage(middle+Math.floorMod(target,pages.size))
            }
        }
    }
    LaunchedEffect(pager.isScrollInProgress,pager.settledPage){
        if(!pager.isScrollInProgress && (pager.settledPage<pages.size || pager.settledPage>=middle*2-pages.size)){
            pager.scrollToPage(middle+Math.floorMod(pager.settledPage,pages.size))
        }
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
                    val iconStyle=sourceIconStyle(choice.label.substringBefore(" to "),dark,LocalAmoled.current)
                    OutlinedCard(onClick={choose(choice)},modifier=Modifier.fillMaxWidth()){
                        Row(Modifier.fillMaxWidth().padding(start=14.dp),verticalAlignment=Alignment.CenterVertically){
                        Box(Modifier.size(38.dp).background(iconStyle.tile,RoundedCornerShape(11.dp)),contentAlignment=Alignment.Center){
                            Icon(iconStyle.icon,null,modifier=Modifier.size(20.dp),tint=iconStyle.ink)
                        }
                        Column(Modifier.weight(1f).padding(14.dp)){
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
        // True 1:1 finger-tracking drag with a magnetic low-bounce spring snap.
        Box(Modifier.fillMaxWidth().weight(1f)){
        HorizontalPager(pager,Modifier.fillMaxSize(),
            flingBehavior=flingBehavior,
            contentPadding=PaddingValues(horizontal=30.dp,vertical=16.dp),
            beyondViewportPageCount=1){i->
            val number=Math.floorMod(i,pages.size)
            val target=pages[number]
            val choices=remember(i){target.choices}
            val black=LocalAmoled.current
            val mixC = target.mixCStyle(dark || black)
            val accent = mixC.accent
            val cardDark = dark || black
            val cardBase = Color(0xFF090C0E)
            val cardBrush = if (cardDark) {
                Brush.verticalGradient(
                    0f to accent.copy(alpha = 0.18f).compositeOver(cardBase),
                    0.48f to cardBase,
                    1f to cardBase,
                )
            } else {
                Brush.verticalGradient(listOf(mixC.lightSurface, mixC.lightSurface))
            }
            val cardBorderColor = accent.copy(alpha = if (cardDark) 0.28f else 0.22f)
            val shape = RoundedCornerShape(30.dp)
            val active=pager.currentPage==i
            val rawOffset=pager.currentPage-i+pager.currentPageOffsetFraction
            val zOrder=1f-abs(rawOffset).coerceIn(0f,1f)
            Box(Modifier.fillMaxSize().zIndex(zOrder).graphicsLayer{
                val offset=(pager.currentPage-i+pager.currentPageOffsetFraction).coerceIn(-1f,1f)
                val depth=abs(offset)
                scaleX=1f-.08f*depth
                scaleY=1f-.14f*depth
                translationX=offset*size.width*(if(rtl)-.075f else .075f)
                translationY=depth*6.dp.toPx()
                alpha=1f-.50f*depth
                shadowElevation=if(cardDark)(12f-9f*depth).dp.toPx() else (6f-4.5f*depth).dp.toPx()
                ambientShadowColor=if(cardDark)Color.Black else Color.Black.copy(alpha=0.14f)
                spotShadowColor=if(cardDark)Color.Black else Color.Black.copy(alpha=0.16f)
                this.shape=shape
                renderEffect=if(depth>.18f && !reduced)blur[((depth-.18f)*4.8f).toInt().coerceIn(0,3)] else null
            }.clip(shape).background(cardBrush).border(1.dp,cardBorderColor,shape)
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
                            Canvas(Modifier.size(48.dp).background(accent.copy(alpha=if(cardDark)0.16f else 0.12f),RoundedCornerShape(16.dp))){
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
        val pos = Math.floorMod(pager.currentPage, pages.size)
        val currentAccent = pages[pos].mixCStyle(dark || LocalAmoled.current).accent
        Row(
            Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ){
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically){
                pages.indices.forEach{ index ->
                    val selected = pos == index
                    val width by animateDpAsState(
                        if(selected) 22.dp else 7.dp,
                        if(reduced) snap() else spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
                        label = "Output indicator"
                    )
                    Box(
                        Modifier
                            .size(width, 7.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(
                                if(selected) currentAccent
                                else currentAccent.copy(alpha = if (dark || LocalAmoled.current) 0.28f else 0.24f)
                            )
                    )
                }
            }
        }
        Box(
            Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            ConvertBottomBar(
                onHome = { (onHome ?: close)() },
                onOpen = { (onOpen ?: close)() },
                onConvert = { browse = false },
                onTools = { (onTools ?: close)() },
                onNew = { (onNew ?: close)() },
            )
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
    val dark=LocalDarkTheme.current
    val amoled=LocalAmoled.current
    val iconStyle=sourceIconStyle(source,dark,amoled)
    val rowDark = dark || amoled
    Surface(onClick=choose,enabled=active,interactionSource=press,modifier=Modifier.fillMaxWidth().pressSpring(press),
        shape=RoundedCornerShape(18.dp),border=BorderStroke(1.dp,accent.copy(if(rowDark)0.16f else 0.14f)),
        color=if(rowDark)Color(0xFF0E1317) else Color.White,contentColor=MaterialTheme.colorScheme.onSurface){
        Row(Modifier.heightIn(min=66.dp).padding(horizontal=14.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(12.dp)){
            Box(Modifier.size(40.dp).background(iconStyle.tile,RoundedCornerShape(12.dp)),contentAlignment=Alignment.Center){
                Icon(iconStyle.icon,null,modifier=Modifier.size(20.dp),tint=iconStyle.ink)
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

@Composable
private fun ConvertBottomBar(
    onHome: () -> Unit,
    onOpen: () -> Unit,
    onConvert: () -> Unit,
    onTools: () -> Unit,
    onNew: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val amoled = LocalAmoled.current
    val motion = feedbackMotionEnabled()
    val pillColor = if (amoled) Color(0xFF0E1319) else colors.surfaceContainerLowest
    val pillBorder = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = if (amoled) 0.9f else 0.75f))
    val barHeight = 62.dp

    Row(
        modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            modifier = Modifier.weight(1f).height(barHeight),
            shape = CircleShape,
            color = pillColor,
            shadowElevation = if (amoled) 0.dp else 8.dp,
            border = pillBorder,
        ) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 5.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ConvertPillNavItem(
                    label = "Home",
                    active = false,
                    motion = motion,
                    onClick = onHome,
                    modifier = Modifier.weight(1f),
                ) { tint ->
                    Icon(Icons.Outlined.Home, null, Modifier.size(21.dp), tint = tint)
                }
                ConvertPillNavItem(
                    label = "Open",
                    active = false,
                    motion = motion,
                    onClick = onOpen,
                    modifier = Modifier.weight(1f),
                ) { tint ->
                    Icon(Icons.Outlined.FolderOpen, null, Modifier.size(20.dp), tint = tint)
                }
                ConvertPillNavItem(
                    label = "Convert",
                    active = true,
                    motion = motion,
                    onClick = onConvert,
                    modifier = Modifier.weight(1f),
                ) { tint ->
                    Canvas(Modifier.size(19.dp)) {
                        val u = size.width / 24f
                        fun line(x: Int, y: Int, a: Int, b: Int) =
                            drawLine(tint, Offset(x * u, y * u), Offset(a * u, b * u), 2 * u)
                        line(2, 8, 21, 8); line(21, 8, 16, 3); line(22, 16, 3, 16); line(3, 16, 8, 21)
                    }
                }
                ConvertPillNavItem(
                    label = "Tools",
                    active = false,
                    motion = motion,
                    onClick = onTools,
                    modifier = Modifier.weight(1f),
                ) { tint ->
                    Canvas(Modifier.size(18.dp)) {
                        val u = size.width / 24f
                        for (x in listOf(2f, 14f)) for (y in listOf(2f, 14f))
                            drawRect(tint, Offset(x * u, y * u), Size(8 * u, 8 * u), style = Stroke(2 * u))
                    }
                }
            }
        }

        val fabPress = remember { MutableInteractionSource() }
        Surface(
            onClick = onNew,
            interactionSource = fabPress,
            modifier = Modifier
                .size(barHeight)
                .pressSpring(fabPress)
                .semantics { contentDescription = "New file" },
            shape = CircleShape,
            color = colors.primary,
            contentColor = colors.onPrimary,
            shadowElevation = if (amoled) 0.dp else 8.dp,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Add, null, Modifier.size(26.dp))
            }
        }
    }
}

@Composable
private fun ConvertPillNavItem(
    label: String,
    active: Boolean,
    motion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: @Composable (Color) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val style = LocalStyle.current
    val animMs = if (motion) style.ms(180) else 0
    val bg by animateColorAsState(
        targetValue = if (active) colors.primaryContainer else Color.Transparent,
        animationSpec = tween(animMs),
        label = "ConvertNavItemBg",
    )
    val contentColor by animateColorAsState(
        targetValue = if (active) colors.onPrimaryContainer else colors.onSurfaceVariant,
        animationSpec = tween(animMs),
        label = "ConvertNavItemInk",
    )
    val press = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .fillMaxHeight()
            .pressSpring(press)
            .clip(CircleShape)
            .background(bg)
            .clickable(
                interactionSource = press,
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            )
            .semantics {
                if (active) stateDescription = "Selected"
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        icon(contentColor)
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            color = contentColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
