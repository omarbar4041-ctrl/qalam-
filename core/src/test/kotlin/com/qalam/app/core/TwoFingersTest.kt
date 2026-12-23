package com.qalam.app.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TwoFingersTest {
    private fun run(steps: Int, dy: Float, spread: Float, sense: TwoFingers = TwoFingers()): Boolean {
        var zoom = false
        for (i in 0..steps) zoom = sense.feed(100f, 100f + dy * i / steps, 200f + spread * i / steps)
        return zoom
    }

    @Test fun scrollingWithWobblingFingersDoesNotZoom() = assertFalse(run(40, 400f, 40f))

    @Test fun pinchingZooms() = assertTrue(run(20, 5f, 90f))

    @Test fun pinchingInZooms() = assertTrue(run(20, 5f, -90f))

    @Test fun movingWhilePinchingDoesBoth() = assertTrue(run(30, 100f, 120f))

    @Test fun aBigPinchAfterScrollingAddsZoom() {
        val sense = TwoFingers()
        assertFalse(run(20, 200f, 0f, sense))
        assertTrue(sense.feed(100f, 300f, 320f))
    }
}
