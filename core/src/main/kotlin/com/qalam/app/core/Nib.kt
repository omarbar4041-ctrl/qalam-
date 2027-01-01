package com.qalam.app.core

import kotlin.math.ceil
import kotlin.math.hypot

/**
 * The shape of the platforms pen. The thickness of every point, as a share of the pen size, is kept in
 * the point's pressure, so writing keeps its look when the settings change later or a part of it is erased.
 */
object Nib {
    /**
     * [stability] 0..7 steadies the hand, [sharpen] 0..1 narrows the two ends, [sensitivity] 0..1 lets
     * the pressure change the thickness. While the pen is still down ([live]) the moving end is not narrowed.
     */
    fun shape(raw: List<Point>, width: Float, stability: Int, sharpen: Float, sensitivity: Float, live: Boolean = false): List<Point> {
        if (raw.size < 2) return raw.map { it.copy(pressure = 1f) }
        val steady = if (stability <= 0) raw else Curve.faithful(raw, stability, 40f)
        val along = FloatArray(steady.size)
        for (i in 1 until steady.size) along[i] = along[i - 1] + hypot(steady[i].x - steady[i - 1].x, steady[i].y - steady[i - 1].y)
        val total = along.last()
        // dots and tiny marks stay full
        val tip = minOf(width * 4f, total * 0.3f)
        val narrow = if (total < width * 3f) 0f else sharpen.coerceIn(0f, 1f) * 0.55f

        fun factor(at: Float, pressure: Float): Float {
            val press = 1f + (pressure - 0.5f).coerceIn(-0.5f, 0.5f) * sensitivity.coerceIn(0f, 1f) * 0.6f
            var end = 1f
            if (tip > 0f) {
                val head = (at / tip).coerceIn(0f, 1f)
                val tail = if (live) 1f else ((total - at) / tip).coerceIn(0f, 1f)
                end = 1f - narrow * (1f - minOf(head, tail))
            }
            return press * end
        }

        val out = ArrayList<Point>(steady.size)
        out.add(steady[0].copy(pressure = factor(0f, steady[0].pressure)))
        for (i in 1 until steady.size) {
            val a = steady[i - 1]
            val b = steady[i]
            val length = along[i] - along[i - 1]
            // a fast movement leaves few points: more are needed where the thickness changes
            val inTip = tip > 0f && (along[i - 1] < tip || along[i] > total - tip)
            val n = if (inTip) ceil(length / (tip / 5f)).toInt().coerceIn(1, 12) else 1
            for (k in 1..n) {
                val t = k / n.toFloat()
                out.add(Point(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t,
                    factor(along[i - 1] + length * t, a.pressure + (b.pressure - a.pressure) * t), b.tilt))
            }
        }
        return out
    }
}
