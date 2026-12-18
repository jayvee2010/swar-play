package com.swarplay.core

import org.junit.Assert.*
import org.junit.Test

class PersonalCueCalibratorTest {
    @Test fun personalRangeEnablesPartialOpening() {
        val profile = PersonalCueCalibrator.fit(
            listOf(.20, .21, .19, .20, .22),
            listOf(.44, .46, .45, .47, .43)
        )!!
        assertEquals(1.0, profile.progress(.45), .001)
        assertEquals(0.0, profile.progress(.20), .001)
    }

    @Test fun rejectsAmbiguousCalibration() {
        assertNull(PersonalCueCalibrator.fit(
            listOf(.21, .20, .23, .20, .24),
            listOf(.23, .22, .21, .24, .23)
        ))
    }

    @Test fun oneTriggerPerMovementRequiresRest() {
        val profile = CueCalibration(.20, .50)
        val detector = PersonalCueDetector(profile)
        repeat(2) { assertFalse(detector.observe(.48)) }
        assertTrue(detector.observe(.48))
        repeat(20) { assertFalse(detector.observe(.50)) }
        repeat(3) { assertFalse(detector.observe(.20)) }
        repeat(2) { assertFalse(detector.observe(.48)) }
        assertTrue(detector.observe(.48))
    }

    @Test fun poorQualityFramesCannotTrigger() {
        val detector = PersonalCueDetector(CueCalibration(.20, .50))
        repeat(100) { assertFalse(detector.observe(.50, reliableFrame = false)) }
    }

    @Test fun supportsInverseFeatures() {
        val detector = PersonalCueDetector(CueCalibration(.80, .30))
        repeat(2) { assertFalse(detector.observe(.30)) }
        assertTrue(detector.observe(.30))
    }
}
