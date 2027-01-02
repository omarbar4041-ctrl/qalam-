package com.qalam.app.core

import kotlin.math.ceil
import kotlin.math.hypot

/**
 * The shape of the platforms pen. The thickness of every point, as a share of the pen size, is kept in
 * the point's pressure, so writing keeps its look when the settings change later or a part of it is erased.
 */
object Nib {
    /**
     * [stability] 0..7 steadies the hand, [sharpen] 0..1 narrows the start of a line, [sensitivity] 0..1 lets
     * the pressure change the thickness. The thickness of a point depends only on what came before it, so
     * what is drawn never changes: not while the line grows, and not when the pen lifts.
     */
    fun shape(raw: List<Point>, width: Float, stability: Int, sharpen: Float, sensitivity: Float, done: Boolean = true): List<Point> {
        if (raw.size < 2) return raw.map { it.copy(pressure = if (done) 1f else 1f - sharpen.coerceIn(0f, 1f) * 0.4f) }
        val steady = if (stability <= 0) raw else Curve.faithful(raw, stability, 40f)
        val along = FloatArray(steady.size)
        for (i in 1 until steady.size) along[i] = along[i - 1] + hypot(steady[i].x - steady[i - 1].x, steady[i].y - steady[i - 1].y)
        val tip = width * 2.5f
        // a dot stays full
        val narrow = if (done && along.last() < width * 0.6f) 0f else sharpen.coerceIn(0f, 1f) * 0.4f

        fun factor(at: Float, pressure: Float): Float {
            val press = 1f + (pressure - 0.5f).coerceIn(-0.5f, 0.5f) * sensitivity.coerceIn(0f, 1f) * 0.6f
            val head = if (tip > 0f) (at / tip).coerceIn(0f, 1f) else 1f
            return press * (1f - narrow * (1f - head))
        }

        val out = ArrayList<Point>(steady.size)
        out.add(steady[0].copy(pressure = factor(0f, steady[0].pressure)))
        for (i in 1 until steady.size) {
            val a = steady[i - 1]
            val b = steady[i]
            val length = along[i] - along[i - 1]
            // a fast movement leaves few points: more are needed where the thickness changes
            val inTip = tip > 0f && along[i - 1] < tip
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
