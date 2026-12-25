package com.qalam.app.core

import org.junit.Assert.assertEquals
import org.junit.Test

class GestureTest {
    @Test fun quickTaps() {
        assertEquals(Gesture.UNDO, Gesture.of(2, 100, 4f, 0f, 0f))
        assertEquals(Gesture.REDO, Gesture.of(3, 150, 8f, 0f, 0f))
        assertEquals(Gesture.FIT, Gesture.of(4, 150, 8f, 0f, 0f))
    }

    @Test fun threeFingerSwipes() {
        assertEquals(Gesture.TURN, Gesture.of(3, 300, 150f, 120f, 10f))
        assertEquals(Gesture.BAR, Gesture.of(3, 300, 150f, -10f, 120f))
        assertEquals(null, Gesture.of(3, 300, 150f, 90f, 90f))
    }

    @Test fun theFingersAreThePersonsChoice() {
        val on = Gesture.choose(Gesture.defaults, Gesture.UNDO, 3)
        // redo had three fingers, so it gives them up
        assertEquals(mapOf(Gesture.UNDO to 3), on)
        assertEquals(Gesture.UNDO, Gesture.of(3, 100, 4f, 0f, 0f, on))
        assertEquals(null, Gesture.of(2, 100, 4f, 0f, 0f, on))
        assertEquals(emptyMap<Gesture, Int>(), Gesture.choose(on, Gesture.UNDO, 0))
    }

    @Test fun scrollingIsNotATap() = assertEquals(null, Gesture.of(2, 200, 200f, 0f, 0f))
}
