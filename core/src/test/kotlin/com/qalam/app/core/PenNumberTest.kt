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

    @Test fun smallNumbersAreTellableApart() = assertTrue(PenNumber.width(5) - PenNumber.width(1) > 0.8f)
}
