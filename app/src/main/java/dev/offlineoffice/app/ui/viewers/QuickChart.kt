// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui.viewers

import android.graphics.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.offlineoffice.office.OfficeClient
import java.io.File
import kotlinx.coroutines.*

internal fun chartValues(raw:String):List<Pair<String,Double>> {
    val rows=raw.trimEnd('\r','\n').lineSequence().take(26).toList()
    require(rows.size in 2..25)
    return rows.mapIndexedNotNull { i,row ->
        val fields=row.split('\t')
        require(fields.size in 1..2)
        val number=fields.last().trim().toDoubleOrNull()
        if(i==0 && number==null && fields.size==2)return@mapIndexedNotNull null
        require(number!=null && number.isFinite() && kotlin.math.abs(number)<=1e15)
        (if(fields.size==1)(i+1).toString() else fields.first().take(12)) to number
    }.also{require(it.size in 2..24)}
}

private fun paintChart(points:List<Pair<String,Double>>,title:String,line:Boolean,tint:Int):Bitmap {
    val image=Bitmap.createBitmap(1200,720,Bitmap.Config.ARGB_8888)
    val canvas=Canvas(image)
    canvas.drawColor(Color.WHITE)
    val pen=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=0xff1a3034.toInt();textSize=38f}
    canvas.drawText(title.take(42),48f,60f,pen)
    val hi=maxOf(0.0,points.maxOf{it.second})
    val lo=minOf(0.0,points.minOf{it.second})
    val span=if(hi>lo)hi-lo else 1.0
    fun y(n:Double)= (590-460*((n-lo)/span)).toFloat()
    val dx=1110f/points.size
    pen.strokeWidth=3f
    canvas.drawLine(45f,y(0.0),1155f,y(0.0),pen)
    pen.textAlign=Paint.Align.CENTER
    pen.textSize=if(points.size>12)16f else 22f
    val labelLimit=(dx/(pen.textSize*.68f)).toInt().coerceIn(2,12)
    points.forEachIndexed{i,p->
        val x=45+dx*(i+.5f)
        val top=y(p.second)
        pen.color=tint
        if(line) {
            pen.strokeWidth=5f
            if(i>0)canvas.drawLine(x-dx,y(points[i-1].second),x,top,pen)
            canvas.drawCircle(x,top,8f,pen)
        }else canvas.drawRect(x-dx*.31f,minOf(top,y(0.0)),x+dx*.31f,maxOf(top,y(0.0)),pen)
        pen.color=0xff1a3034.toInt()
        canvas.drawText(p.first.take(labelLimit),x,681f,pen)
        val label=p.second.toString().removeSuffix(".0")
        if(pen.measureText(label)<dx-2)canvas.drawText(label,x,top+if(p.second<0)32f else -16f,pen)
    }
    return image
}

@Composable internal fun QuickChart(client:OfficeClient,close:()->Unit){
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var data by remember{mutableStateOf<List<Pair<String,Double>>?>(null)}
    var title by remember{mutableStateOf("Overview")}
    var line by remember{mutableStateOf(false)}
    var blue by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    LaunchedEffect(client){
        try { data=chartValues(client.selectedText()) }
        catch(e:CancellationException){throw e}
        catch(_:Exception){error="Select 2–24 rows of plain numbers, optionally with one label column on the left."}
    }
    val image by produceState<Bitmap?>(null,data,title,line,blue) {
        val points=data?:return@produceState
        value=null
        value=withContext(Dispatchers.Default){paintChart(points,title,line,if(blue)0xff3459ae.toInt() else 0xff007968.toInt())}
    }
    AlertDialog(onDismissRequest={if(!busy)close()},title={Text("Chart from selection")},text={
        Column(Modifier.verticalScroll(rememberScrollState())){
            if(data!=null){
                OutlinedTextField(title,{title=it.take(42)},singleLine=true,enabled=!busy,label={Text("Title")})
                Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    FilterChip(!line,{line=false},{Text("Bar")},enabled=!busy)
                    FilterChip(line,{line=true},{Text("Line")},enabled=!busy)
                    FilterChip(blue,{blue=!blue},{Text(if(blue)"Blue" else "Mint")},enabled=!busy)
                }
                image?.let{Image(it.asImageBitmap(),"Chart preview",Modifier.fillMaxWidth())}
                Text("Inserts a picture. Use Insert → Chart for an editable chart.")
            }
            if(error.isNotEmpty())Text(error) else if(image==null || busy)LinearProgressIndicator()
        }
    },confirmButton={
        TextButton(enabled=image!=null && !busy,onClick={
            val bitmap=image?:return@TextButton
            busy=true
            scope.launch{
                try{
                    val uri=withContext(Dispatchers.IO){
                        val dir=File(context.cacheDir,"share/row-"+java.util.UUID.randomUUID())
                        check(dir.mkdirs())
                        val file=File(dir,"chart.png")
                        file.outputStream().use{check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it))}
                        androidx.core.content.FileProvider.getUriForFile(context,context.packageName+".files",file)
                    }
                    client.insertPicture(uri)
                    close()
                }catch(e:CancellationException){throw e}
                catch(_:Exception){error="Could not insert chart. Check available storage."}
                finally{busy=false}
            }
        }){Text("Insert picture")}
    },dismissButton={TextButton(close,enabled=!busy){Text("Cancel")}})
}
