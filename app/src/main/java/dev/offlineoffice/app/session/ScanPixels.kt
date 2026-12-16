// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.session

import kotlin.math.abs
import kotlin.math.roundToInt

/** Approximate typographic cues from a rendered OCR box. Coordinates are half-open. */
object ScanPixels {
    private fun channel(c: Int, shift: Int) = (c ushr shift) and 255
    private fun color(r: Int, g: Int, b: Int) = (255 shl 24) or (r shl 16) or (g shl 8) or b

    private fun contrast(c: Int, bg: Int) = maxOf(
        abs(channel(c, 16) - channel(bg, 16)),
        abs(channel(c, 8) - channel(bg, 8)),
        abs(channel(c, 0) - channel(bg, 0)),
    )

    private fun blend(a: Int, b: Int, t: Int, n: Int): Int {
        fun mix(s: Int) = (channel(a, s) * (n - t) + channel(b, s) * t + n / 2) / n
        return color(mix(16), mix(8), mix(0))
    }

    /** Returns ARGB, style flags, and tight left/top/right/bottom. Zero bounds mean no ink. */
    fun clean(pixels: IntArray, width: Int, height: Int, left: Int, top: Int, right: Int, bottom: Int): IntArray {
        require(width > 0 && height > 0 && height <= pixels.size / width)
        val l = left.coerceIn(0, width)
        val r = right.coerceIn(0, width)
        val t = top.coerceIn(0, height)
        val b = bottom.coerceIn(0, height)
        val w = r - l
        val h = b - t
        if (w <= 0 || h <= 0) return IntArray(6)

        // Sample just outside the box. Median rejects stems crossing one edge.
        val xs = IntArray(w * 2 + h * 2)
        val above = (t - 1).coerceAtLeast(0)
        val below = b.coerceAtMost(height - 1)
        val before = (l - 1).coerceAtLeast(0)
        val after = r.coerceAtMost(width - 1)
        for (x in 0 until w) {
            xs[x] = pixels[above * width + l + x]
            xs[x + w] = pixels[below * width + l + x]
        }
        for (y in 0 until h) {
            xs[2*w + y] = pixels[(t+y)*width + before]
            xs[2*w + h + y] = pixels[(t+y)*width + after]
        }
        fun median(s: Int): Int {
            val values = IntArray(xs.size) { channel(xs[it],s) }
            values.sort()
            return values[values.size / 2]
        }
        val bg = color(median(16),median(8),median(0))
        val hist = IntArray(256)
        for (y in t until b) for (x in l until r) hist[contrast(pixels[y*width+x], bg)]++
        var level = 255
        var count = 0
        while (level > 0) {
            count += hist[level]
            if (count >= maxOf(2, w*h/50)) break
            level--
        }
        if (level < 14) return IntArray(6)
        var rr = 0L
        var gg = 0L
        var bb = 0L
        var n = 0
        for (y in t until b) for (x in l until r) {
            val c = pixels[y*width+x]
            if (contrast(c,bg) >= level) {
                rr += channel(c,16); gg += channel(c,8); bb += channel(c,0); n++
            }
        }
        val fg = color((rr/n).toInt(), (gg/n).toInt(), (bb/n).toInt())
        val span = contrast(fg,bg)
        if (span < 12) return IntArray(6)
        val mask = BooleanArray(w*h)
        var x0 = w
        var x1 = 0
        var y0 = h
        var y1 = 0
        // Keep unrelated colors intact. Replace strokes including their antialiased edges.
        val dominant = listOf(16,8,0).maxBy { abs(channel(fg,it) - channel(bg,it)) }
        val direction = if (channel(fg,dominant) < channel(bg,dominant)) -1 else 1
        val noise = maxOf(3, span / 45)
        for (y in 0 until h) for (x in 0 until w) {
            val pos = (t+y)*width + l+x
            val c = pixels[pos]
            val delta = (channel(c,dominant)-channel(bg,dominant))*direction
            if (delta < noise) continue
            val predicted = blend(bg,fg,delta.coerceAtMost(span),span)
            if (contrast(c,predicted) > maxOf(28,span/4)) continue
            if (delta * 2 >= span) {
                mask[y*w+x] = true
                x0 = minOf(x0,x); y0 = minOf(y0,y)
                x1 = maxOf(x1,x+1); y1 = maxOf(y1,y+1)
            }
        }
        if (x1 <= x0 || y1 <= y0) return IntArray(6)
        fun paper(c: Int) = if (contrast(c,bg) <= maxOf(7,span/8)) c else bg
        for (y in 0 until h) for (x in 0 until w) {
            val pos = (t+y)*width + l+x
            val c = pixels[pos]
            val delta = (channel(c,dominant)-channel(bg,dominant))*direction
            if (delta < noise || contrast(c,blend(bg,fg,delta.coerceAtMost(span),span)) > maxOf(28,span/4)) continue
            val vertical = blend(paper(xs[x]),paper(xs[x+w]),y+1,h+1)
            val horizontal = blend(paper(xs[2*w+y]),paper(xs[2*w+h+y]),x+1,w+1)
            pixels[pos] = blend(vertical,horizontal,h,w+h)
        }
        return intArrayOf(fg,style(mask,w,y0,y1),l+x0,t+y0,l+x1,t+y1)
    }

    // Compare straight and slanted stem continuity. Serif terminals widen at the baseline.
    private fun style(ink: BooleanArray, w: Int, top: Int, bottom: Int): Int {
        val h = bottom - top
        if (h < 7) return 0
        val stride = maxOf(2,h/5)
        val lean = maxOf(1,(stride*0.22f).roundToInt())
        fun score(dx: Int): Long {
            var hits = 0L
            for (y in top until bottom-2*stride) for (x in 2*dx until w) {
                val i = y*w+x
                if (ink[i] && ink[i+stride*w-dx] && ink[i+2*(stride*w-dx)]) hits++
            }
            return hits
        }
        val italic = score(lean)*100 > score(0)*110
        val stems = IntArray(h+1)
        var total = 0
        var serif = 0
        for (y in top+stride until bottom-stride) {
            var x = 0
            while (x < w) {
                if (!ink[y*w+x]) { x++; continue }
                val start = x
                while (x < w && ink[y*w+x]) x++
                val mid = (start+x-1)/2
                val shift = if (italic) lean else 0
                if (x-start > h/3 || mid < shift || mid+shift >= w) continue
                if (!ink[(y-stride)*w+mid+shift] || !ink[(y+stride)*w+mid-shift]) continue
                stems[x-start]++
                total++
                val edge = y+stride
                if (edge >= bottom-h/3 && start > 0 && x < w && ink[edge*w+start-1] && ink[edge*w+x]) serif++
            }
        }
        var flags = if (italic) 2 else 0
        if (total >= 3) {
            var cumulative = 0
            for (s in stems.indices) {
                cumulative += stems[s]
                if (cumulative*2 >= total) {
                    if (s*100 >= h*15) flags = flags or 1
                    break
                }
            }
            if (serif*10 >= total) flags = flags or 4
        }
        return flags
    }
}
