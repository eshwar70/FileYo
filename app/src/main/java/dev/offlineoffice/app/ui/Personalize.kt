// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.*

internal data class StyleOptions(val accent:Int=0,val motion:Int=1,val size:Int=0,val haptic:Boolean=true) {
    fun ms(base:Int)=when(motion){0->0;2->base*3/4;else->base}
}
internal val LocalStyle=compositionLocalOf{ StyleOptions() }
internal val LocalApplyStyle=compositionLocalOf<(StyleOptions)->Unit>{{}}
@Composable internal fun Personalize(content:@Composable ()->Unit) {
    val prefs=LocalContext.current.getSharedPreferences("settings",Context.MODE_PRIVATE)
    var style by remember { mutableStateOf(StyleOptions(prefs.getInt("accent32",0),prefs.getInt("motion32",1),
        prefs.getInt("size32",0),prefs.getBoolean("haptic32",true))) }
    val density=LocalDensity.current
    val update:(StyleOptions)->Unit={next->
        style=next
        prefs.edit().putInt("accent32",next.accent).putInt("motion32",next.motion)
            .putInt("size32",next.size).putBoolean("haptic32",next.haptic).apply()
    }
    val scaled=remember(density,style.size){Density(density.density,density.fontScale*(1f+.1f*style.size))}
    CompositionLocalProvider(LocalAnimationScale provides animationScale(), LocalStyle provides style, LocalApplyStyle provides update, LocalDensity provides scaled,content=content)
}
@Composable internal fun StyleSettings(){
    val style=LocalStyle.current
    val apply=LocalApplyStyle.current
    val prefs=LocalContext.current.getSharedPreferences("settings",Context.MODE_PRIVATE)
    var resume by remember { mutableStateOf(prefs.getBoolean("resumePosition",true)) }
    var expanded by remember { mutableStateOf(false) }
    TextButton(onClick={expanded=!expanded},modifier=Modifier.padding(horizontal=8.dp)){
        Text(if(expanded)"Hide display options" else "Accent, text size and motion")
    }
    if(expanded){
        ChoiceRow("Accent",listOf("Mint","Blue","Lilac","Wallpaper"),style.accent){apply(style.copy(accent=it))}
        ChoiceRow("App text size",listOf("System","+10%","+20%"),style.size){apply(style.copy(size=it))}
        ChoiceRow("Screen transitions",listOf("Reduced","Standard","Quick"),style.motion){apply(style.copy(motion=it))}
        PreferenceSwitch("Error vibration","Follows system vibration settings.",style.haptic){apply(style.copy(haptic=it))}
    }
    PreferenceSwitch("Resume reading","Remember the page, sheet, slide or text position in recently closed files.",resume){
        resume=it
        prefs.edit().putBoolean("resumePosition",it).apply()
    }
}
@Composable private fun ChoiceRow(title:String,labels:List<String>,selected:Int,change:(Int)->Unit){
    Text(title,Modifier.padding(start=16.dp,top=6.dp),style=MaterialTheme.typography.labelLarge)
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal=16.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)){
        labels.forEachIndexed{i,label->FilterChip(selected==i,{change(i)},{Text(label)})}
    }
}
