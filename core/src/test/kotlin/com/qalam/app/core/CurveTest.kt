package com.qalam.app.core

import org.junit.Assert.*
import org.junit.Test

class CurveTest {
    @Test fun curveKeepsSamplesAndAddsDetail() {
        val raw = listOf(Point(0f, 0f), Point(10f, 5f), Point(20f, 0f))
        val smooth = Curve.smooth(raw)
        assertTrue(smooth.size > raw.size)
        assertTrue(smooth.containsAll(raw))
    }

    @Test fun shapesStayStraight() {
        val square = listOf(Point(0f, 0f), Point(100f, 0f), Point(100f, 100f), Point(0f, 100f), Point(0f, 0f))
        assertEquals(square, Curve.smooth(square))
    }
}
