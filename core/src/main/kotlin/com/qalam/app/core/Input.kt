package com.qalam.app.core

import kotlin.math.hypot

/**
 * Light low-pass filter. [amount] 0 = raw input, 1 = strongest.
 * The first point is never moved and the lag is capped, so dots and small marks survive.
 */
class Smoother(private val amount: Float, private val maxLag: Float = 1.5f) {
    private var last: Point? = null

    fun add(p: Point): Point {
        val prev = last ?: return p.also { last = it }
        val k = 1f - amount.coerceIn(0f, 1f) * 0.7f
        var x = prev.x + (p.x - prev.x) * k
        var y = prev.y + (p.y - prev.y) * k
        val lag = hypot(p.x - x, p.y - y)
        if (lag > maxLag) {
            x = p.x - (p.x - x) * maxLag / lag
            y = p.y - (p.y - y) * maxLag / lag
        }
        return Point(x, y, prev.pressure + (p.pressure - prev.pressure) * k, p.tilt).also { last = it }
    }
}

/** Short linear extrapolation, drawn only on screen and never saved. */
object Predictor {
    fun predict(a: Point, aTime: Long, b: Point, bTime: Long, aheadMs: Long = 12, maxDistance: Float = 20f): Point? {
        val dt = bTime - aTime
        if (dt <= 0 || dt > 50) return null
        var dx = (b.x - a.x) * aheadMs / dt
        var dy = (b.y - a.y) * aheadMs / dt
        val d = hypot(dx, dy)
        if (d > maxDistance) {
            dx *= maxDistance / d
            dy *= maxDistance / d
        }
        return b.copy(x = b.x + dx, y = b.y + dy)
    }
}
