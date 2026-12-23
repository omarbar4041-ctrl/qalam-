package com.qalam.app.core

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.ln

/**
 * Tells what two fingers mean: scrolling only, or zooming (which may scroll at the same time).
 * Distances are in screen units that do not depend on density (dp). Feed it the middle point of the
 * fingers and their mean distance from it, doubled, so that for two fingers [apart] is the gap between them.
 */
class TwoFingers {
    private var started = false
    private var startX = 0f
    private var startY = 0f
    private var startApart = 0f
    private var scrolling = false
    var zooms = false
        private set

    fun reset() { started = false; scrolling = false; zooms = false }

    /** True once the fingers are meant to zoom. */
    fun feed(x: Float, y: Float, apart: Float): Boolean {
        if (!started) {
            started = true; startX = x; startY = y; startApart = apart
            return zooms
        }
        if (zooms) return true
        val moved = hypot(x - startX, y - startY)
        val spread = abs(apart - startApart)
        if (!scrolling) {
            // fingers opening or closing faster than they travel: a zoom
            if (spread >= 24f && spread >= moved * 0.6f) zooms = true
            // travelling together with the gap hardly changing: a scroll
            else if (moved >= 14f && spread < moved * 0.35f) scrolling = true
            // neither is clear after a long way: both at once
            else if (spread >= 30f) zooms = true
        } else if (spread >= 70f && startApart > 0f && apart > 0f && abs(ln(apart / startApart)) > 0.24f) {
            // while scrolling, only a clear deliberate pinch adds zooming
            zooms = true
        }
        return zooms
    }
}
