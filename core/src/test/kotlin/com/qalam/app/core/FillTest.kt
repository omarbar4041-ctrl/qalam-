package com.qalam.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FillTest {
    private val w = 80
    private val h = 60
    private val hole = BooleanArray(w * h) { it % w in 20..59 && it / w in 15..44 }
    private fun grey(v: Int) = (255 shl 24) or (v shl 16) or (v shl 8) or v

    @Test fun writingOnAPlainPageDoesNotChangeItsColour() {
        val page = IntArray(w * h) { if (hole[it] || it / w == 12) grey(0) else grey(240) }
        val (colour, share) = Fill.background(page, w, h, hole)!!
        assertEquals(grey(240), colour)
        assertTrue(share > 0.85f)
    }

    @Test fun aShadeRunsOnThroughTheHole() {
        val page = IntArray(w * h) { if (hole[it]) grey(0) else grey(100 + it % w) }
        val (colour, share) = Fill.background(page, w, h, hole)!!
        val filled = Fill.rebuild(page, w, h, hole, colour, share)
        val middle = filled[30 * w + 40] and 255
        assertTrue("$middle", middle in 130..150)
        assertEquals(0, filled[0])
    }
}
