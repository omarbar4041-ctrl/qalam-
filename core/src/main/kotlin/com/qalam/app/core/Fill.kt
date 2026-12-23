package com.qalam.app.core

import kotlin.math.abs

/**
 * Rebuilds the background of a part of a picture from what surrounds it. [pixels] are ARGB, row by row,
 * [w] wide; [hole] marks the pixels to be rebuilt.
 */
object Fill {
    private const val NEAR = 24

    private fun close(a: Int, b: Int) = abs((a shr 16 and 255) - (b shr 16 and 255)) <= NEAR &&
        abs((a shr 8 and 255) - (b shr 8 and 255)) <= NEAR && abs((a and 255) - (b and 255)) <= NEAR

    /** The colour that fills most of the ring around the hole, and what share of the ring is near it. */
    fun background(pixels: IntArray, w: Int, h: Int, hole: BooleanArray, reach: Int = 6): Pair<Int, Float>? {
        val ring = ArrayList<Int>()
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            if (hole[i]) continue
            if ((x >= reach && hole[i - reach]) || (x + reach < w && hole[i + reach]) ||
                (y >= reach && hole[i - reach * w]) || (y + reach < h && hole[i + reach * w])
            ) ring.add(pixels[i])
        }
        if (ring.isEmpty()) return null
        // bucket (4 bits a channel) -> count and the sums of its colours
        val seen = HashMap<Int, IntArray>()
        for (c in ring) {
            val e = seen.getOrPut((c shr 12 and 0xF00) or (c shr 8 and 0xF0) or (c shr 4 and 0xF)) { IntArray(4) }
            e[0]++; e[1] += c shr 16 and 255; e[2] += c shr 8 and 255; e[3] += c and 255
        }
        val top = seen.values.maxByOrNull { it[0] }!!
        val colour = (255 shl 24) or (top[1] / top[0] shl 16) or (top[2] / top[0] shl 8) or (top[3] / top[0])
        return colour to ring.count { close(it, colour) }.toFloat() / ring.size
    }

    /**
     * The hole painted from its own edges, so shades and bands of colour run on through it; every other
     * pixel is left clear. Each edge colour is the middle one of a small window, which passes over thin
     * writing. Where the surroundings are mostly [base] (share above a half), strays are taken as [base].
     */
    fun rebuild(pixels: IntArray, w: Int, h: Int, hole: BooleanArray, base: Int, share: Float): IntArray {
        val red = FloatArray(w * h)
        val green = FloatArray(w * h)
        val blue = FloatArray(w * h)
        val weight = FloatArray(w * h)
        val window = IntArray(80)

        fun edge(x: Int, y: Int, dx: Int, dy: Int): Int? {
            var n = 0
            for (out in 1..10) for (side in -6..6 step 2) {
                val px = x + dx * out + dy * side
                val py = y + dy * out + dx * side
                if (px in 0 until w && py in 0 until h && !hole[py * w + px] && n < window.size) window[n++] = pixels[py * w + px]
            }
            if (n == 0) return null
            val sorted = window.copyOf(n).sortedBy { (it shr 16 and 255) * 3 + (it shr 8 and 255) * 6 + (it and 255) }
            val middle = sorted[n / 2]
            return if (share > 0.6f && !close(middle, base)) base else middle
        }

        fun add(i: Int, c: Int?, distance: Int) {
            if (c == null) return
            val k = 1f / distance
            red[i] += (c shr 16 and 255) * k; green[i] += (c shr 8 and 255) * k; blue[i] += (c and 255) * k
            weight[i] += k
        }

        // every run of hole pixels, along the rows and then along the columns, takes from both its ends
        for (down in listOf(false, true)) {
            val lines = if (down) w else h
            val length = if (down) h else w
            fun at(line: Int, p: Int) = if (down) p * w + line else line * w + p
            for (line in 0 until lines) {
                var p = 0
                while (p < length) {
                    if (!hole[at(line, p)]) { p++; continue }
                    val from = p
                    while (p < length && hole[at(line, p)]) p++
                    val first = if (down) edge(line, from, 0, -1) else edge(from, line, -1, 0)
                    val last = if (down) edge(line, p - 1, 0, 1) else edge(p - 1, line, 1, 0)
                    for (q in from until p) {
                        add(at(line, q), first, q - from + 1)
                        add(at(line, q), last, p - q)
                    }
                }
            }
        }
        return IntArray(w * h) { i ->
            if (!hole[i]) 0
            else if (weight[i] == 0f) base
            else (255 shl 24) or ((red[i] / weight[i]).toInt() shl 16) or ((green[i] / weight[i]).toInt() shl 8) or (blue[i] / weight[i]).toInt()
        }
    }
}
