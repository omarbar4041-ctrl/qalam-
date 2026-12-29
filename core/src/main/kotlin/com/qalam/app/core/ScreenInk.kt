package com.qalam.app.core

/**
 * How far the app underneath has scrolled, from what Android reports. A report carries either the
 * distance moved or only the new position (-1 means "not told"); positions are turned into distances
 * by remembering the last one of the same list.
 */
class ScrollMeter {
    private val last = HashMap<String, Pair<Int, Int>>()

    fun moved(list: String, dx: Int, dy: Int, x: Int, y: Int): Pair<Int, Int> {
        val before = last[list]
        last[list] = x to y
        fun way(delta: Int, now: Int, was: Int?) =
            if (delta != -1 && delta != 0) delta else if (now >= 0 && was != null && was >= 0) now - was else 0
        return way(dx, x, before?.first) to way(dy, y, before?.second)
    }

    fun forget() = last.clear()
}
