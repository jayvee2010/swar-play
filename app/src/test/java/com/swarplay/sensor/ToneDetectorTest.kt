package com.swarplay.sensor

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class ToneDetectorTest {
    @Test fun silenceIsRejected() {
        assertFalse(ToneDetector.isVoicedTone(ShortArray(2048),2048))
    }

    @Test fun sustainedVoicedToneRecognised() {
        val tone=ShortArray(2048) { i -> (2500*sin(2*PI*220*i/16000)).toInt().toShort() }
        assertTrue(ToneDetector.isVoicedTone(tone,tone.size))
    }

    @Test fun veryQuietToneRejected() {
        val tone=ShortArray(2048) { i -> (80*sin(2*PI*220*i/16000)).toInt().toShort() }
        assertFalse(ToneDetector.isVoicedTone(tone,tone.size))
    }
}
