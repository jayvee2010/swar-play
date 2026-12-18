package com.swarplay.mediapipe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class MediaPipeDetectorsTest {

    private fun handFrame(ts: Long, openness: Float, side: HandSide = HandSide.RIGHT): HandDetectionFrame {
        val pts = MutableList(21) { LandmarkPoint(0f, 0f, 0f) }
        pts[0] = LandmarkPoint(0f, 0f, 0f)
        pts[5] = LandmarkPoint(-0.05f, -0.08f, 0f)
        pts[9] = LandmarkPoint(-0.015f, -0.085f, 0f)
        pts[13] = LandmarkPoint(0.02f, -0.08f, 0f)
        pts[17] = LandmarkPoint(0.05f, -0.07f, 0f)
        val xs = listOf(-0.05f, -0.015f, 0.02f, 0.05f)
        val mcps = listOf(5, 9, 13, 17)
        for (i in 0..3) {
            val reach = 0.04f + 0.14f * openness
            val curlZ = (1f - openness) * 0.08f
            pts[mcps[i] + 1] = LandmarkPoint(xs[i], -0.08f - reach * 0.35f, curlZ * 0.5f)
            pts[mcps[i] + 2] = LandmarkPoint(xs[i], -0.08f - reach * 0.70f, curlZ)
            pts[mcps[i] + 3] = LandmarkPoint(xs[i], -0.08f - reach, curlZ * 1.2f)
        }
        return HandDetectionFrame(ts, listOf(SingleHandData(side, 0.9f, pts, pts)))
    }

    private fun yawFrame(ts: Long, yawDeg: Float, faceCount: Int = 1): FaceDetectionFrame {
        if (faceCount == 0) return FaceDetectionFrame(ts, 0)
        val rad = Math.toRadians(yawDeg.toDouble())
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        val mat = floatArrayOf(c, 0f, -s, 0f, 0f, 1f, 0f, 0f, s, 0f, c, 0f, 0f, 0f, 0f, 1f)
        return FaceDetectionFrame(ts, faceCount, mat)
    }

    @Test
    fun `hand detector triggers once after dwell and waits for neutral`() {
        val analyzer = HandMovementAnalyzer(smoothingAlpha = 1f)
        val rest = analyzer.analyze(handFrame(0, 0.1f), HandSide.RIGHT).opennessSignal
        val open = analyzer.analyze(handFrame(10, 0.9f), HandSide.RIGHT).opennessSignal
        val profile = HandCalibrationProfile.build(HandSide.RIGHT, listOf(rest, rest + 0.01f), listOf(open, open - 0.01f))
        assertTrue(profile.autoConfirmEnabled)

        val detector = HandGestureDetector(profile).apply { arm() }
        assertNull(detector.process(analyzer.analyze(handFrame(100, 0.1f), HandSide.RIGHT)))
        assertNull(detector.process(analyzer.analyze(handFrame(200, 0.9f), HandSide.RIGHT)))
        assertTrue(detector.process(analyzer.analyze(handFrame(360, 0.9f), HandSide.RIGHT)) is DetectorEvent.MovementDetected)
        assertNull(detector.process(analyzer.analyze(handFrame(500, 0.9f), HandSide.RIGHT)))
        val ret = detector.process(analyzer.analyze(handFrame(700, 0.1f), HandSide.RIGHT))
        assertTrue(ret is DetectorEvent.StatusChanged && ret.state == TrackingState.RETURN_TO_NEUTRAL)
    }

    @Test
    fun `overlapping hand calibration disables auto confirm`() {
        val profile = HandCalibrationProfile.build(HandSide.RIGHT, listOf(0.2f, 0.22f), listOf(0.21f))
        assertEquals(CalibrationQuality.OVERLAPPING, profile.quality)
        assertFalse(profile.autoConfirmEnabled)
    }

    @Test
    fun `head detector triggers once and blocks multi face`() {
        val analyzer = HeadPoseAnalyzer(smoothingAlpha = 1f)
        val profile = HeadCalibrationProfile.build(0f, 0f, listOf(-1f, 1f), listOf(-18f), listOf(18f))
        val detector = HeadOrientationDetector(profile).apply { presentCue(HeadCueSide.RIGHT) }

        assertFalse(detector.process(analyzer.analyze(yawFrame(100, 25f, faceCount = 2))) is DetectorEvent.MovementDetected)
        assertNull(detector.process(analyzer.analyze(yawFrame(200, 22f))))
        assertTrue(detector.process(analyzer.analyze(yawFrame(370, 22f))) is DetectorEvent.MovementDetected)
        assertNull(detector.process(analyzer.analyze(yawFrame(500, 22f))))
        assertEquals(HeadOrientationDetector.State.WAITING_FOR_RETURN, detector.state)
        detector.process(analyzer.analyze(yawFrame(700, 0f)))
        assertEquals(HeadOrientationDetector.State.REARMED, detector.state)
    }
}
