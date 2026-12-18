package com.swarplay.mediapipe

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.sqrt

enum class HeadOrientationState { NEUTRAL, LEFT, RIGHT, OUT_OF_RANGE, UNKNOWN }

data class FaceDetectionFrame(
    val timestampMs: Long,
    val faceCount: Int,
    val facialTransformationMatrix: FloatArray? = null,
    val imageLandmarks: List<LandmarkPoint> = emptyList(),
    val trackingQuality: Float = 1f
)

data class HeadPoseFeatures(
    val timestampMs: Long,
    val facePresence: Boolean,
    val faceCount: Int,
    val yawDeg: Float,
    val pitchDeg: Float,
    val rollDeg: Float,
    val relativeYawDeg: Float,
    val usedMatrix: Boolean,
    val orientationState: HeadOrientationState,
    val trackingState: TrackingState,
    val issueReason: String? = null
)

/**
 * Pure Kotlin head-pose analyzer for MediaPipe Face Landmarker.
 * Extracts yaw/pitch/roll from the 4x4 column-major facial transformation matrix
 * (with a documented nose-to-cheek landmark fallback).
 *
 * Does NOT establish visual attention, gaze direction, or diagnose neglect/hemianopia.
 */
class HeadPoseAnalyzer(
    private val smoothingAlpha: Float = 0.35f,
    private val maxPlausibleYawDeg: Float = 75f
) {
    private var smoothedYaw: Float? = null

    fun resetSmoothing() {
        smoothedYaw = null
    }

    fun analyze(
        frame: FaceDetectionFrame,
        neutralYawDeg: Float = 0f,
        leftThresholdRelDeg: Float? = null,
        rightThresholdRelDeg: Float? = null
    ): HeadPoseFeatures {
        if (frame.faceCount == 0) {
            return HeadPoseFeatures(frame.timestampMs, false, 0, 0f, 0f, 0f, 0f, false, HeadOrientationState.UNKNOWN, TrackingState.WAITING_FOR_TARGET, "No face detected.")
        }
        if (frame.faceCount > 1) {
            return HeadPoseFeatures(frame.timestampMs, false, frame.faceCount, 0f, 0f, 0f, 0f, false, HeadOrientationState.UNKNOWN, TrackingState.UNCERTAIN, "Multiple faces visible.")
        }

        val matrix = frame.facialTransformationMatrix
        val raw: Triple<Float, Float, Float>?
        val usedMatrix: Boolean

        if (matrix != null && matrix.size == 16) {
            raw = extractEulerFromColumnMajor4x4(matrix)
            usedMatrix = true
        } else if (frame.imageLandmarks.size >= 455) {
            raw = estimateFromLandmarksFallback(frame.imageLandmarks)
            usedMatrix = false
        } else {
            return HeadPoseFeatures(frame.timestampMs, false, 1, 0f, 0f, 0f, 0f, false, HeadOrientationState.UNKNOWN, TrackingState.UNAVAILABLE, "Face pose data unavailable.")
        }

        val yaw = smoothedYaw?.let { it * (1f - smoothingAlpha) + raw.first * smoothingAlpha } ?: raw.first
        smoothedYaw = yaw
        val relYaw = yaw - neutralYawDeg
        val outOfRange = abs(relYaw) > maxPlausibleYawDeg

        val state = when {
            outOfRange -> HeadOrientationState.OUT_OF_RANGE
            rightThresholdRelDeg != null && crossed(relYaw, rightThresholdRelDeg) -> HeadOrientationState.RIGHT
            leftThresholdRelDeg != null && crossed(relYaw, leftThresholdRelDeg) -> HeadOrientationState.LEFT
            else -> HeadOrientationState.NEUTRAL
        }

        return HeadPoseFeatures(
            timestampMs = frame.timestampMs,
            facePresence = true,
            faceCount = 1,
            yawDeg = yaw,
            pitchDeg = raw.second,
            rollDeg = raw.third,
            relativeYawDeg = relYaw,
            usedMatrix = usedMatrix,
            orientationState = state,
            trackingState = if (outOfRange) TrackingState.UNCERTAIN else TrackingState.DETECTED,
            issueReason = if (outOfRange) "Head turn outside calibrated range." else null
        )
    }

    private fun crossed(value: Float, threshold: Float): Boolean =
        if (threshold >= 0f) value >= threshold else value <= threshold

    companion object {
        fun extractEulerFromColumnMajor4x4(m: FloatArray): Triple<Float, Float, Float> {
            val yawRad = atan2(m[8].toDouble(), m[10].toDouble())
            val pitchRad = asin((-m[9].coerceIn(-1f, 1f)).toDouble())
            val rollRad = atan2(m[1].toDouble(), m[5].toDouble())
            return Triple(
                Math.toDegrees(yawRad).toFloat(),
                Math.toDegrees(pitchRad).toFloat(),
                Math.toDegrees(rollRad).toFloat()
            )
        }

        private fun estimateFromLandmarksFallback(pts: List<LandmarkPoint>): Triple<Float, Float, Float> {
            val nose = pts[1]
            val lCheek = pts[234]
            val rCheek = pts[454]
            val width = sqrt((rCheek.x - lCheek.x) * (rCheek.x - lCheek.x) + (rCheek.y - lCheek.y) * (rCheek.y - lCheek.y)).coerceAtLeast(1e-4f)
            val ratio = ((nose.x - (lCheek.x + rCheek.x) / 2f) / width).coerceIn(-0.8f, 0.8f)
            return Triple(ratio * 65f, 0f, 0f)
        }
    }
}

/**
 * State machine: NEUTRAL -> CUE_PRESENTED -> WAITING_FOR_ORIENTATION
 *   -> ORIENTATION_DETECTED -> EVENT_CONSUMED -> WAITING_FOR_RETURN -> REARMED
 */
class HeadOrientationDetector(
    private var profile: HeadCalibrationProfile = HeadCalibrationProfile()
) {
    enum class State {
        NEUTRAL,
        CUE_PRESENTED,
        WAITING_FOR_ORIENTATION,
        ORIENTATION_DETECTED,
        EVENT_CONSUMED,
        WAITING_FOR_RETURN,
        REARMED,
        UNCERTAIN,
        STOPPED
    }

    var state: State = State.STOPPED
        private set

    private var activeCueSide: HeadCueSide? = null
    private var dwellStartMs: Long? = null
    private var eventConsumed = false

    fun updateProfile(newProfile: HeadCalibrationProfile) {
        profile = newProfile
    }

    fun presentCue(cueSide: HeadCueSide) {
        activeCueSide = cueSide
        dwellStartMs = null
        eventConsumed = false
        state = if (profile.isSideEnabled(cueSide)) {
            state = State.CUE_PRESENTED
            State.WAITING_FOR_ORIENTATION
        } else {
            State.UNCERTAIN
        }
    }

    fun stop() {
        state = State.STOPPED
        activeCueSide = null
        dwellStartMs = null
    }

    fun process(features: HeadPoseFeatures): DetectorEvent? {
        val side = activeCueSide ?: return null
        if (state == State.STOPPED) return null

        val trigger = profile.triggerFor(side)
        val release = profile.releaseFor(side)
        if (!profile.isSideEnabled(side) || trigger == null || release == null) {
            state = State.UNCERTAIN
            return DetectorEvent.Uncertain(features.timestampMs, "This orientation side is not calibrated yet.")
        }
        if (!features.facePresence || features.faceCount != 1) {
            dwellStartMs = null
            return DetectorEvent.StatusChanged(features.timestampMs, features.trackingState, features.issueReason ?: "Face tracking interrupted.")
        }
        if (features.orientationState == HeadOrientationState.OUT_OF_RANGE) {
            dwellStartMs = null
            return DetectorEvent.StatusChanged(features.timestampMs, TrackingState.UNCERTAIN, "Head turn outside range.")
        }

        val inc = profile.isIncreasingFor(side)
        val triggered = MediaPipeCalibrationMath.isTriggered(features.relativeYawDeg, trigger, inc)
        val released = MediaPipeCalibrationMath.isReleased(features.relativeYawDeg, release, inc)

        when (state) {
            State.NEUTRAL, State.CUE_PRESENTED, State.REARMED, State.WAITING_FOR_ORIENTATION -> {
                if (triggered && !eventConsumed) {
                    val start = dwellStartMs ?: run {
                        dwellStartMs = features.timestampMs
                        features.timestampMs
                    }
                    if (features.timestampMs - start >= profile.dwellMs) {
                        eventConsumed = true
                        dwellStartMs = null
                        state = State.ORIENTATION_DETECTED
                        state = State.EVENT_CONSUMED
                        state = State.WAITING_FOR_RETURN
                        return DetectorEvent.MovementDetected(features.timestampMs, features.relativeYawDeg)
                    }
                } else {
                    dwellStartMs = null
                }
            }
            State.ORIENTATION_DETECTED, State.EVENT_CONSUMED, State.WAITING_FOR_RETURN -> {
                if (released) {
                    state = State.REARMED
                    return DetectorEvent.StatusChanged(features.timestampMs, TrackingState.RETURN_TO_NEUTRAL, "Returned to neutral.")
                }
            }
            State.UNCERTAIN, State.STOPPED -> Unit
        }
        return null
    }
}
