package com.qalam.app.core

/** Round places on the screen where nothing may be written, such as around the floating circle. */
class NoWriteZones {
    private val zones = HashMap<Any, FloatArray>()

    fun put(key: Any, x: Float, y: Float, radius: Float) { zones[key] = floatArrayOf(x, y, radius) }
    fun remove(key: Any) { zones.remove(key) }

    /** Screen coordinates, so turning or scrolling the page does not move a zone. */
    fun covers(x: Float, y: Float): Boolean = zones.values.any { (cx, cy, r) ->
        (x - cx) * (x - cx) + (y - cy) * (y - cy) <= r * r
    }
}
