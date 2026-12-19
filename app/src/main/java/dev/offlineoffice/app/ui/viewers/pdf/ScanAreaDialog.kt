// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui.viewers.pdf

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.offlineoffice.pdf.PageRect
import kotlinx.coroutines.CancellationException

@Composable
internal fun ScanAreaDialog(state:PdfViewerState,index:Int,back:()->Unit,start:(PageRect)->Unit) {
    val session=state.session
    val size=session.pageSizes.getOrNull(index) ?: return
    var area by remember(index) { mutableStateOf<Mask?>(null) }
    var failed by remember(index) { mutableStateOf(false) }
    val bitmap by produceState<Bitmap?>(null,index) {
        try {
            val scale=1200f/maxOf(size.width,size.height)
            val width=(scale*size.width).toInt().coerceIn(1,1200)
            val height=(scale*size.height).toInt().coerceIn(1,1200)
            value=session.renderRegion(index,width,height,0,0,width,height)
        } catch(e:CancellationException) { throw e }
        catch(_:Exception) { failed=true }
    }
    AlertDialog(onDismissRequest=back,title={Text("Recognize an area")},
        text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text("Drag around complete words, leaving space at the edges. This does not crop or change the page.")
            bitmap?.let { MaskCanvas(it,Cleanup(crop=area),true){box->area=box} }
            if(failed) Text("Could not display page.") else if(bitmap==null) LinearProgressIndicator()
        }},
        confirmButton={ TextButton(enabled=area!=null,onClick={
            area?.let { start(PageRect(it.x*size.width,it.y*size.height,it.x2*size.width,it.y2*size.height)) }
        }){Text("Find words")} },
        dismissButton={ TextButton(onClick=back){Text("Back")} })
}
