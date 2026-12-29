package com.qalam.app.core

import org.junit.Assert.assertEquals
import org.junit.Test

class ScrollMeterTest {
    @Test fun distanceIsUsedWhenTold() = assertEquals(0 to 40, ScrollMeter().moved("a", -1, 40, -1, -1))

    @Test fun positionsBecomeDistances() {
        val meter = ScrollMeter()
        assertEquals(0 to 0, meter.moved("a", -1, -1, 0, 100))
        assertEquals(0 to 60, meter.moved("a", -1, -1, 0, 160))
        assertEquals(0 to -160, meter.moved("a", -1, -1, 0, 0))
    }
}
