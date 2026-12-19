// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.session

import dev.offlineoffice.pdf.PdfTextRun
import dev.offlineoffice.pdf.PageRect
import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine
import kotlin.math.roundToInt

private val scannerLock = Mutex()

internal suspend fun recognize(image: Bitmap): com.google.mlkit.vision.text.Text {
    val scanner = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    return try {
        suspendCoroutine { continuation ->
            scanner.process(InputImage.fromBitmap(image, 0)).addOnCompleteListener { task ->
                if (task.isSuccessful) continuation.resume(task.result)
                else continuation.resumeWithException(task.exception ?: IllegalStateException("Scan stopped"))
            }
        }
    } finally { scanner.close() }
}

private fun PdfSession.scanWidth(index: Int): Int {
    val size = pageSizes[index]
    return (2400f * size.width / maxOf(size.width, size.height)).roundToInt()
}

// Recognition is read-only. Keep the original page until a specific edit is committed.
suspend fun PdfSession.scanWords(index: Int, native: List<PdfTextRun>, region:PageRect?=null, review:(PdfTextRun,Float)->Unit={_,_->}): List<PdfTextRun> = scannerLock.withLock {
    if (!scanSource(index,true) || scanWidth(index)<32) return@withLock emptyList()
    val image = renderScan(index, scanWidth(index))
    try {
        val size = pageSizes[index]
        val sx = size.width/image.width
        val sy = size.height/image.height
        // Render at the same scale as a later patch. Only the selected pixels go to OCR.
        val left=region?.let { (it.left/sx).roundToInt().coerceIn(0,image.width) } ?: 0
        val top=region?.let { (it.top/sy).roundToInt().coerceIn(0,image.height) } ?: 0
        val right=region?.let { (it.right/sx).roundToInt().coerceIn(0,image.width) } ?: image.width
        val bottom=region?.let { (it.bottom/sy).roundToInt().coerceIn(0,image.height) } ?: image.height
        if (right-left<32 || bottom-top<32) return@withLock emptyList()
        val cut=if(region==null) image else Bitmap.createBitmap(image,left,top,right-left,bottom-top)
        val result=try { recognize(cut) } finally { if(cut!==image) cut.recycle() }
        result.textBlocks.flatMap { it.lines }.filter { kotlin.math.abs(it.angle)<=8f }
            .flatMap { it.elements }.mapIndexedNotNull { i, element ->
                val b = element.boundingBox ?: return@mapIndexedNotNull null
                if(region!=null) {
                    // Never treat a word clipped by a selection edge as a complete replacement.
                    if (b.left<=0 || b.top<=0 || b.right>=right-left || b.bottom>=bottom-top) return@mapIndexedNotNull null
                    b.offset(left,top)
                }
                if (element.text.isBlank() || !b.intersect(0,0,image.width,image.height)) return@mapIndexedNotNull null
                val rect = PageRect(b.left*sx,b.top*sy,b.right*sx,b.bottom*sy)
                if (native.any { val r=it.rect; r.left<rect.right && r.right>rect.left && r.top<rect.bottom && r.bottom>rect.top })
                    return@mapIndexedNotNull null
                PdfTextRun(index,-1-i,rect,400,false,element.text).also{review(it,element.confidence)}
            }
    } finally { image.recycle() }
}

suspend fun PdfSession.changeWord(run: PdfTextRun, value: String, before: Int, fit: ScanFit = ScanFit(),
    onPlacement: ((PageRect) -> Unit)? = null
): Boolean = scannerLock.withLock {
    if (before != revision.value || run.id >= 0 || value.length > 2048) return@withLock false
    val size = pageSizes[run.page]
    val width = scanWidth(run.page)
    val height = (width*size.height/size.width).toInt().coerceIn(1,2401)
    val sx = size.width / width
    val sy = size.height / height
    val x = (run.rect.left/sx).roundToInt().coerceAtLeast(0)
    val y = (run.rect.top/sy).roundToInt().coerceAtLeast(0)
    val w = (run.rect.right/sx).roundToInt().coerceAtMost(width) - x
    val h = (run.rect.bottom/sy).roundToInt().coerceAtMost(height) - y
    if (w < 2 || h < 2) return@withLock false
    val patch = renderScan(run.page,width)
    try {
        val data = IntArray(w*h)
        patch.getPixels(data,0,w,x,y,w,h)
        val original=data.copyOf()
        // Sample the real border outside the word. Never write any of these neighbors.
        val padX=if(x>0)1 else 0
        val padY=if(y>0)1 else 0
        val stride=w+padX+(if(x+w<patch.width)1 else 0)
        val rows=h+padY+(if(y+h<patch.height)1 else 0)
        val samples=IntArray(stride*rows)
        patch.getPixels(samples,0,stride,x-padX,y-padY,stride,rows)
        val ink = ScanPixels.clean(samples,stride,rows,padX,padY,padX+w,padY+h)
        ink[2]-=padX;ink[4]-=padX;ink[3]-=padY;ink[5]-=padY
        for(row in 0 until h) {
            val start=(row+padY)*stride+padX
            samples.copyInto(data,row*w,start,start+w)
        }
        preserveRules(original,data,w,h)
        if (ink[4]<=ink[2] || ink[5]<=ink[3]) return@withLock false
        val box = floatArrayOf((x+ink[2])*sx,(y+ink[3])*sy,(x+ink[4])*sx,(y+ink[5])*sy,ink[1].toFloat(),
            x*sx,y*sy,(x+w)*sx,(y+h)*sy)
        fit.fit(box)
        // Share the exact fitted ink bounds with the preview. OCR boxes can have uneven margins.
        onPlacement?.invoke(PageRect(box[0],box[1],box[2],box[3]))
        val cleaned = Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        try {
            cleaned.setPixels(data,0,w,0,0,w,h)
            applyRegion(run,before,cleaned,box,ink[0],value)
        } finally { cleaned.recycle() }
    } finally { patch.recycle() }
}

// Full conversion is opt-in and only allowed for a page consisting of a single scan.
suspend fun PdfSession.convertScan(index: Int, skipText: Boolean): Int = scannerLock.withLock {
    val before = revision.value
    if (!scanSource(index,false) || pageText(index).isNotBlank()) return@withLock -1
    val size = pageSizes[index]
    val width = scanWidth(index)
    if (width < 32) return@withLock 0
    val image = renderScan(index, width)
    try {
        val text = recognize(image)
        withContext(Dispatchers.Default) {
            val w = image.width
            val h = image.height
            val sx = size.width / w
            val sy = size.height / h
            val pixels = IntArray(w*h)
            image.getPixels(pixels,0,w,0,0,w,h)
            val words = mutableListOf<String>()
            val layout = mutableListOf<Float>()
            val colors = mutableListOf<Int>()
            for (block in text.textBlocks) for (line in block.lines) {
                val box = line.boundingBox ?: continue
                val value = line.text.trim().replace(Regex("\\s+")," ")
                if (value.isBlank() || !box.intersect(0,0,w,h) || kotlin.math.abs(line.angle) > 8f) continue
                val ink = ScanPixels.clean(pixels,w,h,box.left,box.top,box.right,box.bottom)
                if (ink[4]<=ink[2] || ink[5]<=ink[3]) continue
                words.add(value)
                colors.add(ink[0])
                layout.addAll(listOf(ink[2]*sx,ink[3]*sy,ink[4]*sx,ink[5]*sy,ink[1].toFloat()))
            }
            if (words.isEmpty()) return@withContext 0
            image.setPixels(pixels,0,w,0,0,w,h)
            if (!applyScan(index,before,image,words.toTypedArray(),layout.toFloatArray(),colors.toIntArray())) {
                error("Could not verify the rebuilt text. Page left unchanged.")
            }
            words.size
        }
    } finally { image.recycle() }
}
