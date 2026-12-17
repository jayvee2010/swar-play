package com.swarplay.sensor

import org.junit.Assert.*
import org.junit.Test

class FaceTurnDetectorTest {
    @Test fun oneEventPerHeadTurn() {
        val d = FaceTurnDetector()
        assertNull(d.observe(-23f))
        assertNull(d.observe(-23f))
        assertEquals(FaceTurnDetector.Turn.LEFT,d.observe(-23f))
        repeat(12) { assertNull(d.observe(-26f)) }
        repeat(3) { assertNull(d.observe(0f)) }
        assertNull(d.observe(25f))
        assertNull(d.observe(25f))
        assertEquals(FaceTurnDetector.Turn.RIGHT,d.observe(25f))
    }

    @Test fun missingOrMultipleFacesNeverEmit() {
        val d = FaceTurnDetector()
        repeat(10) { assertNull(d.observe(27f,oneFace=false)) }
        repeat(10) { assertNull(d.observe(null)) }
    }

    @Test fun smallHeadMotionIgnored() {
        val d = FaceTurnDetector()
        repeat(20) { assertNull(d.observe(8f)) }
    }
}
