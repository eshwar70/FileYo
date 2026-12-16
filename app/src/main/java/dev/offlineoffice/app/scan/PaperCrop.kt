// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.scan

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Clockwise normalized TL, TR, BR, BL. A null result needs manual framing. */
internal fun detectPaper(source: Bitmap): FloatArray? {
    val scale = minOf(1f, 416f / maxOf(source.width, source.height))
    val w = (source.width * scale).roundToInt()
    val h = (source.height * scale).roundToInt()
    if (minOf(w, h) < 64) return null
    val sample = Bitmap.createScaledBitmap(source, w, h, true)
    val pixels = IntArray(w * h)
    try {
        sample.getPixels(pixels, 0, w, 0, 0, w, h)
    } finally {
        if (sample !== source) sample.recycle()
    }
    val quad = paperCorners(pixels, w, h) ?: return null
    for (i in quad.indices step 2) {
        quad[i] /= w.toFloat()
        quad[i+1] /= h.toFloat()
    }
    return quad
}

/** Apply the crop and any resampling in one pass over the original photograph. */
internal fun projectPaper(source: Bitmap, corners: FloatArray): Bitmap =
    project(source, corners, enhance = true)

internal fun cropPaper(source: Bitmap): Bitmap =
    detectPaper(source)?.let { project(source, it, enhance = false) } ?: source

internal fun pageScale(longEdge: Int): Float =
    (1600f / longEdge.coerceAtLeast(1)).coerceIn(1f, 1.5f)

private fun project(source: Bitmap, corners: FloatArray, enhance: Boolean): Bitmap {
    require(corners.size == 8 && corners.all { it in 0f..1f })
    val quad = FloatArray(8) { corners[it] * if (it % 2 == 0) source.width else source.height }
    for (i in 0..6 step 2) {
        val j = (i + 2) % 8
        val k = (i + 4) % 8
        require((quad[j]-quad[i])*(quad[k+1]-quad[j+1]) > (quad[j+1]-quad[i+1])*(quad[k]-quad[j]))
    }
    fun length(a: Int, b: Int) = hypot(quad[b] - quad[a], quad[b+1] - quad[a+1])
    val width = maxOf(length(0, 2), length(6, 4))
    val height = maxOf(length(0, 6), length(2, 4))
    val longest = maxOf(width, height)
    val scale = minOf(3000f / longest, if (enhance) pageScale(longest.roundToInt()) else 1f)
    val x = (width * scale).roundToInt().coerceAtLeast(1)
    val y = (height * scale).roundToInt().coerceAtLeast(1)
    val dst = floatArrayOf(0f, 0f, x.toFloat(), 0f, x.toFloat(), y.toFloat(), 0f, y.toFloat())
    val matrix = Matrix()
    require(matrix.setPolyToPoly(quad, 0, dst, 0, 4))
    if (matrix.isIdentity) return source
    return Bitmap.createBitmap(x, y, Bitmap.Config.ARGB_8888).also {
        Canvas(it).drawBitmap(source, matrix, Paint(Paint.FILTER_BITMAP_FLAG))
    }
}

/** Clockwise corners in sample coordinates, starting at the top left. */
internal fun paperCorners(pixels: IntArray, w: Int, h: Int): FloatArray? {
    if (minOf(w,h) < 64 || h > pixels.size / w) return null
    val brightness = IntArray(w * h)
    val border = IntArray(256)
    for (y in 0 until h) for (x in 0 until w) {
        val i = y*w+x
        val c = pixels[i]
        val r = c shr 16 and 255
        val g = c shr 8 and 255
        val b = c and 255
        // Neutral paper stands out from wood, fabric or colored desks of similar luminance.
        val value = (r + 2*g + b + 4*minOf(r,g,b))/8
        brightness[i] = value
        if (x == 0 || y == 0 || x == w-1 || y == h-1) border[value]++
    }
    fun percentile(percent: Int): Int {
        var remaining = border.sum() * percent / 100
        for (i in border.indices) if (border[i] > remaining) return i else remaining -= border[i]
        return 255
    }
    fun edge(side: Boolean, reverse: Boolean) =
        if (side) fitEdges(brightness, h, w, w, 1, reverse)
        else fitEdges(brightness, w, h, 1, w, reverse)
    val leftEdges = edge(true,false)
    val rightEdges = edge(true,true)
    val topEdges = edge(false,false)
    val bottomEdges = edge(false,true)
    val corners = FloatArray(8)
    fun corner(i: Int, side: Line, cap: Line): Boolean {
        val x = (side.intercept + side.slope * cap.intercept) / (1 - side.slope * cap.slope)
        val y = cap.slope * x + cap.intercept
        corners[i] = x
        corners[i+1] = y
        return x in 0f..w.toFloat() && y in 0f..h.toFloat()
    }
    var best = 0f
    var result: FloatArray? = null
    for (l in leftEdges) for (r in rightEdges) for (t in topEdges) for (b in bottomEdges) {
        if (!corner(0,l,t) || !corner(2,r,t) || !corner(4,r,b) || !corner(6,l,b)) continue
        val score = edgeSupport(brightness,w,h,corners)
        if (score > best) {
            best = score
            result = corners.copyOf()
        }
    }
    if (result != null) {
        // Border intersections have about one sample pixel of uncertainty.
        for (axis in 0..1) {
            val mid = (result[axis]+result[axis+2]+result[axis+4]+result[axis+6]) / 4
            val limit = (if (axis == 0) w else h).toFloat()
            for (i in axis..7 step 2) result[i] = (mid + (result[i]-mid)*1.006f).coerceIn(0f,limit)
        }
        return result
    }
    val outside = percentile(50)
    if (outside < 178 || percentile(95) - percentile(5) > 22) return null
    // A white sheet can fill the frame without detectable edges. Keep all marks, including stamps.
    var l = w
    var t = h
    var r = 0
    var b = 0
    var marks = 0
    for (i in brightness.indices) {
        val c = pixels[i]
        if (brightness[i] >= outside - 20 && minOf(c shr 16 and 255, c shr 8 and 255, c and 255) >= outside - 32) continue
        l = minOf(l, i % w)
        t = minOf(t, i / w)
        r = maxOf(r, i % w + 1)
        b = maxOf(b, i / w + 1)
        marks++
    }
    if (marks < w*h/250 || marks > w*h/2 || r-l < w/3 || b-t < h/3) return null
    val pad = minOf(w,h) / 16
    val left = (l - pad).coerceAtLeast(0).toFloat()
    val top = (t - pad).coerceAtLeast(0).toFloat()
    val right = (r + pad).coerceAtMost(w).toFloat()
    val bottom = (b + pad).coerceAtMost(h).toFloat()
    if ((right-left)*(bottom-top) > w*h*.94f) return null
    return floatArrayOf(left,top, right,top, right,bottom, left,bottom)
}

/** A continuous margin is stronger evidence than text strokes or an isolated shadow. */
private fun edgeSupport(values: IntArray, w: Int, h: Int, corners: FloatArray): Float {
    fun opposite(a: Float,b: Float) = minOf(a,b) > .4f * maxOf(a,b)
    if (!opposite(corners[2]-corners[0], corners[4]-corners[6]) ||
        !opposite(corners[7]-corners[1], corners[5]-corners[3])) return 0f
    var area = 0f
    var total = 0
    for (i in 0..6 step 2) {
        val j = (i + 2) % 8
        val dx = corners[j] - corners[i]
        val dy = corners[j+1] - corners[i+1]
        val span = when (i) { 0 -> dx/w; 2 -> dy/h; 4 -> -dx/w; else -> -dy/h }
        if (span < .185f) return 0f
        area += corners[i]*corners[j+1] - corners[j]*corners[i+1]
        val length = hypot(dx, dy)
        var votes = 0
        var margin = 0
        var interrupted = 0
        for (n in 1..32) {
            val x = corners[i] + dx*n/33f
            val y = corners[i+1] + dy*n/33f
            fun at(d: Float): Int {
                val sx = (x - d*dy/length).toInt().coerceIn(0,w-1)
                val sy = (y + d*dx/length).toInt().coerceIn(0,h-1)
                return values[sy*w+sx]
            }
            if (at(2f)+at(4f)-at(-2f)-at(-4f) >= 14) {
                votes++
                if (at(10f)+at(13f)-at(-10f)-at(-13f) >= 12) margin++
                // If bright paper resumes just beyond a dark strip, this is likely a photo or table inside the sheet.
                val far = -.25f * minOf(w,h)
                if (at(far) > at(-3f) + 24 && at(far) >= at(3f)-20) interrupted++
            }
        }
        if (votes < 16 || margin < 10 || interrupted > 9) return 0f
        total += votes + margin
    }
    return if (total >= 148 && area > .14f*w*h) area * total * total * total else 0f
}

private data class Line(val slope: Float, val intercept: Float)

/**
 * Keep the strongest transitions within each strip, then vote over slope and intercept.
 * Unlike a global brightness cutoff, the local contrast stays usable across a shadow.
 */
private fun fitEdges(values: IntArray, rows: Int, width: Int, stride: Int, step: Int, reverse: Boolean): List<Line> {
    val strips = 12
    val points = IntArray(rows * strips) { -1 }
    val strengths = IntArray(points.size)
    for (row in 1 until rows-1) {
        var i = row*stride + 3*step
        fun sum(k: Int) = values[k-stride]+values[k]+values[k+stride]
        for (x in 3..width-3) {
            val diff = sum(i)+sum(i+step)+sum(i+2*step) - sum(i-step)-sum(i-2*step)-sum(i-3*step)
            i += step
            val contrast = if (reverse) -diff else diff
            if (contrast < 7*9) continue
            val bin = row*strips+x*strips/width
            if (contrast > strengths[bin]) {
                points[bin] = x
                strengths[bin] = contrast
            }
        }
    }
    val votes = IntArray(width + 2*rows + 4)
    val lines = mutableListOf<Line>()
    repeat(4) {
        var best = rows / 8
        var slope = 0f
        var intercept = 0f
        val steps = maxOf(8,rows/5)
        for (s in -steps..steps) {
            votes.fill(0)
            for (row in 1 until rows-1) {
                val bias = rows - row*s/steps
                for (p in row*strips until row*strips+strips) {
                    if (points[p] >= 0) votes[points[p]+bias]++
                }
            }
            for (i in 2 until votes.size-2) {
                val count = votes[i-2]+votes[i-1]+votes[i]+votes[i+1]+votes[i+2]
                if (count > best) {
                    best = count
                    slope = s.toFloat()/steps
                    intercept = (i-rows).toFloat()
                }
            }
        }
        if (best <= rows / 8) return lines
        var n = 0
        var x = 0.0
        var y = 0.0
        var xx = 0.0
        var xy = 0.0
        for (i in points.indices) {
            val p = points[i]
            val row = i / strips
            if (p < 0 || abs(p - slope*row - intercept) > 3.5f) continue
            points[i] = -1
            n++
            x += row
            y += p
            xx += row*row
            xy += row*p
        }
        if (n*xx <= x*x) return lines
        val m = (n*xy - x*y) / (n*xx - x*x)
        lines += Line(m.toFloat(), ((y - m*x) / n - .5*m).toFloat())
    }
    return lines
}
