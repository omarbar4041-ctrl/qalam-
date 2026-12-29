package com.qalam.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PenNumberTest {
    @Test fun theEndsStayAsTheyWere() {
        assertEquals(0.1f, PenNumber.width(1), 0.001f)
        assertEquals(10f, PenNumber.width(100), 0.001f)
    }

    @Test fun everyNumberReadsBackAndGrows() {
        for (n in 1..300) assertEquals(n, PenNumber.of(PenNumber.width(n)))
        for (n in 2..300) assertTrue(PenNumber.width(n) > PenNumber.width(n - 1))
    }

    @Test fun equalStepsAreEqualSizes() =
        assertEquals(PenNumber.width(40) - PenNumber.width(20), PenNumber.width(100) - PenNumber.width(80), 0.001f)
}
