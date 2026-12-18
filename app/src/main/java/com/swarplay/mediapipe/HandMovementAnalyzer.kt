package com.swarplay.mediapipe

import kotlin.math.acos
import kotlin.math.sqrt

data class LandmarkPoint(val x: Float, val y: Float, val z: Float = 0f)

data class SingleHandData(
    val handedness: HandSide,
    val confidence: Float,
    val imageLandmarks: List<LandmarkPoint>,
    val worldLandmarks: List<LandmarkPoint> = emptyList()
)

data class HandDetectionFrame(
    val timestampMs: Long,
    val detectedHands: List<SingleHandData>
)

data class HandMovementFeatures(
    val timestampMs: Long,
    val handSide: HandSide,
    val handPresence: Boolean,
    val landmarkQuality: Float,
    val opennessSignal: Float,
    val trackingState: TrackingState,
    val issueReason: String? = null
)

/**
 * Pure Kotlin analyzer for MediaPipe 21-landmark hands.
 * Combines palm-width-normalised fingertip distances (median across 4 fingers)
 * and PIP/DIP joint extension angles. Measures visible shape change only —
 * never grip force or muscle strength.
 */
class HandMovementAnalyzer(
    private val smoothingAlpha: Float = 0.35f,
    private val minPalmWidth: Float = 0.025f
) {
    private var smoothedOpenness: Float? = null

    fun resetSmoothing() {
        smoothedOpenness = null
    }

    fun analyze(frame: HandDetectionFrame, selectedHand: HandSide): HandMovementFeatures {
        if (frame.detectedHands.isEmpty()) {
            return unavailable(frame.timestampMs, selectedHand, TrackingState.WAITING_FOR_TARGET, "No hand detected.")
        }
        if (frame.detectedHands.size > 1 && selectedHand == HandSide.EITHER) {
            return unavailable(frame.timestampMs, selectedHand, TrackingState.UNCERTAIN, "Multiple hands visible. Choose left or right.")
        }

        val matching = if (selectedHand == HandSide.EITHER) frame.detectedHands
        else frame.detectedHands.filter { it.handedness == selectedHand }

        if (matching.isEmpty()) {
            return unavailable(frame.timestampMs, selectedHand, TrackingState.WAITING_FOR_TARGET, "Selected ${selectedHand.label.lowercase()} not visible.")
        }
        if (matching.size > 1) {
            return unavailable(frame.timestampMs, selectedHand, TrackingState.UNCERTAIN, "Multiple matching hands detected.")
        }

        val hand = matching.first()
        val pts = if (hand.worldLandmarks.size >= 21) hand.worldLandmarks else hand.imageLandmarks
        if (pts.size < 21) {
            return unavailable(frame.timestampMs, hand.handedness, TrackingState.UNAVAILABLE, "Incomplete landmarks.")
        }

        val wrist = pts[0]
        val indexMcp = pts[5]
        val middleMcp = pts[9]
        val ringMcp = pts[13]
        val pinkyMcp = pts[17]
        val palmWidth = dist(indexMcp, pinkyMcp)
        if (palmWidth < minPalmWidth) {
            return unavailable(frame.timestampMs, hand.handedness, TrackingState.UNCERTAIN, "Hand too far or turned edge-on.")
        }

        val palmCenter = LandmarkPoint(
            (wrist.x + indexMcp.x + middleMcp.x + ringMcp.x + pinkyMcp.x) / 5f,
            (wrist.y + indexMcp.y + middleMcp.y + ringMcp.y + pinkyMcp.y) / 5f,
            (wrist.z + indexMcp.z + middleMcp.z + ringMcp.z + pinkyMcp.z) / 5f
        )

        val fingerIndices = listOf(
            intArrayOf(5, 6, 7, 8),
            intArrayOf(9, 10, 11, 12),
            intArrayOf(13, 14, 15, 16),
            intArrayOf(17, 18, 19, 20)
        )
        val normDists = mutableListOf<Float>()
        val extValues = mutableListOf<Float>()

        for (f in fingerIndices) {
            val tipToWrist = dist(pts[f[3]], wrist) / palmWidth
            val tipToPalm = dist(pts[f[3]], palmCenter) / palmWidth
            normDists += (tipToWrist * 0.6f + tipToPalm * 0.4f)

            val pip = angleDeg(pts[f[0]], pts[f[1]], pts[f[2]])
            val dip = angleDeg(pts[f[1]], pts[f[2]], pts[f[3]])
            val ext = ((((pip + dip) / 2f) - 60f) / 115f).coerceIn(0f, 1f)
            extValues += ext
        }

        val rawOpenness = (median(normDists) / 3.2f) * 0.55f + median(extValues) * 0.45f
        val smoothed = smoothedOpenness?.let { it * (1f - smoothingAlpha) + rawOpenness * smoothingAlpha } ?: rawOpenness
        smoothedOpenness = smoothed

        return HandMovementFeatures(
            timestampMs = frame.timestampMs,
            handSide = hand.handedness,
            handPresence = true,
            landmarkQuality = hand.confidence,
            opennessSignal = smoothed,
            trackingState = if (hand.confidence < 0.45f) TrackingState.UNCERTAIN else TrackingState.DETECTED,
            issueReason = if (hand.confidence < 0.45f) "Low hand tracking confidence." else null
        )
    }

    private fun unavailable(ts: Long, side: HandSide, state: TrackingState, reason: String) =
        HandMovementFeatures(ts, side, false, 0f, 0f, state, reason)

    private fun dist(a: LandmarkPoint, b: LandmarkPoint): Float {
        val dx = a.x - b.x; val dy = a.y - b.y; val dz = a.z - b.z
        return sqrt(dx * dx + dy * dy + dz * dz)
    }

    private fun angleDeg(a: LandmarkPoint, b: LandmarkPoint, c: LandmarkPoint): Float {
        val v1x = a.x - b.x; val v1y = a.y - b.y; val v1z = a.z - b.z
        val v2x = c.x - b.x; val v2y = c.y - b.y; val v2z = c.z - b.z
        val m1 = sqrt(v1x * v1x + v1y * v1y + v1z * v1z)
        val m2 = sqrt(v2x * v2x + v2y * v2y + v2z * v2z)
        if (m1 < 1e-5f || m2 < 1e-5f) return 180f
        val cos = ((v1x * v2x + v1y * v2y + v1z * v2z) / (m1 * m2)).coerceIn(-1f, 1f)
        return Math.toDegrees(acos(cos.toDouble())).toFloat()
    }

    private fun median(values: List<Float>): Float {
        if (values.isEmpty()) return 0f
        val s = values.sorted()
        val m = s.size / 2
        return if (s.size % 2 == 0) (s[m - 1] + s[m]) / 2f else s[m]
    }
}
