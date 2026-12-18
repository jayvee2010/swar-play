package com.swarplay.sensor

import org.junit.Assert.*
import org.junit.Test

class PersonalHeadSwitchTest {
    private fun ready(
        rest: Float = 0f,
        movement: Float = 11f
    ): PersonalHeadSwitch {
        val d = PersonalHeadSwitch(requiredRestSamples=8, requiredMovementSamples=8)
        d.startRest()
        repeat(8) { assertFalse(d.observe(rest + (it%2)*.4f,true)) }
        assertEquals(PersonalHeadSwitch.Phase.REST_CAPTURED,d.phase)
        assertTrue(d.startMovement())
        repeat(8) { assertFalse(d.observe(movement + (it%2)*.4f,true)) }
        assertEquals(PersonalHeadSwitch.Phase.READY,d.phase)
        return d
    }

    @Test fun smallerPersonalMovementWorksWhenDistinctFromRest() {
        val d=ready(2f,9f)
        assertTrue(d.profile!!.activationOffset < 7f)
        repeat(4) { assertFalse(d.observe(2f,true)) }
        assertFalse(d.observe(9f,true))
        assertFalse(d.observe(9f,true))
        assertTrue(d.observe(9f,true))
        repeat(20) { assertFalse(d.observe(9f,true)) }
        repeat(4) { assertFalse(d.observe(2f,true)) }
        repeat(3) { if (it<2) assertFalse(d.observe(9f,true)) else assertTrue(d.observe(9f,true)) }
    }

    @Test fun movementDirectionCanBeEitherSideAndRelativeToRest() {
        val d=ready(8f,-2f)
        assertEquals(-1,d.profile!!.directionSign)
        repeat(4) { assertFalse(d.observe(8f,true)) }
        repeat(2) { assertFalse(d.observe(-2f,true)) }
        assertTrue(d.observe(-2f,true))
    }

    @Test fun noisyOrTinyMovementDisablesAutomaticRecognition() {
        val d=PersonalHeadSwitch(requiredRestSamples=8,requiredMovementSamples=8)
        d.startRest()
        repeat(8) { d.observe(0f,true) }
        d.startMovement()
        repeat(8) { d.observe(2f,true) }
        assertEquals(PersonalHeadSwitch.Phase.UNSUITABLE,d.phase)
        repeat(20) { assertFalse(d.observe(20f,true)) }
    }

    @Test fun missingOrMultipleFacesDisarmUntilNeutral() {
        val d=ready()
        repeat(4) { d.observe(0f,true) }
        assertFalse(d.observe(null,false))
        repeat(5) { assertFalse(d.observe(12f,true)) }
        repeat(4) { assertFalse(d.observe(0f,true)) }
        repeat(2) { assertFalse(d.observe(12f,true)) }
        assertTrue(d.observe(12f,true))
    }

    @Test fun noActivationDuringCalibrationOrAfterReset() {
        val d=PersonalHeadSwitch(requiredRestSamples=8,requiredMovementSamples=8)
        d.startRest()
        repeat(8) { assertFalse(d.observe(30f,true)) }
        assertTrue(d.startMovement())
        repeat(8) { assertFalse(d.observe(40f,true)) }
        d.reset()
        repeat(20) { assertFalse(d.observe(30f,true)) }
        assertEquals(PersonalHeadSwitch.Phase.IDLE,d.phase)
    }

    @Test fun invalidFacesNeverCountTowardsCalibration() {
        val d=PersonalHeadSwitch(requiredRestSamples=8,requiredMovementSamples=8)
        d.startRest()
        repeat(100) { assertFalse(d.observe(null,false)) }
        assertEquals(0,d.sampleCount)
        assertEquals(PersonalHeadSwitch.Phase.RECORDING_REST,d.phase)
        repeat(8) { d.observe(0f,true) }
        assertEquals(PersonalHeadSwitch.Phase.REST_CAPTURED,d.phase)
    }
}
