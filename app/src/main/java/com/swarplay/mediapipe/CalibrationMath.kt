package com.swarplay.mediapipe

import kotlin.math.sqrt

enum class HandSide(val label: String) {
    LEFT("Left hand"),
    RIGHT("Right hand"),
    EITHER("Either hand")
}

enum class HeadCueSide(val label: String) {
    LEFT("Left-side cue"),
    RIGHT("Right-side cue")
}

enum class TrackingState(val label: String) {
    WAITING_FOR_TARGET("Waiting for target"),
    DETECTED("Detected"),
    READY("Ready"),
    MOVEMENT_DETECTED("Movement detected"),
    RETURN_TO_NEUTRAL("Return to neutral"),
    UNCERTAIN("Recognition uncertain"),
    UNAVAILABLE("Tracking unavailable")
}

enum class CalibrationQuality(val label: String, val autoConfirmAllowed: Boolean) {
    GOOD_SEPARATION("Clear separation — automatic confirmation ready", true),
    MARGINAL("Small separation — test carefully or use manual fallback", true),
    OVERLAPPING("Signals overlap — automatic confirmation disabled", false),
    INSUFFICIENT_SAMPLES("Not enough samples — manual confirmation active", false)
}

data class ThresholdComputation(
    val restMean: Float,
    val restUpperBound: Float,
    val restNoiseFloor: Float,
    val intentionalLowerBound: Float,
    val triggerThreshold: Float,
    val releaseThreshold: Float,
    val separation: Float,
    val increasingDirection: Boolean,
    val quality: CalibrationQuality,
    val summaryMessage: String
)

/**
 * Transparent personal threshold calculator for Hand and Head calibration.
 * For an increasing signal with rest edge R and intentional edge A:
 *   - trigger = R + 0.60 * (A - R)
 *   - release = R + 0.25 * (A - R)
 * Reversed cleanly for decreasing signals (e.g., opposite-sign head yaw).
 * Software interaction parameters only — never clinical thresholds.
 */
object MediaPipeCalibrationMath {
    const val DEFAULT_ACTIVATION_RATIO = 0.60f
    const val DEFAULT_RELEASE_RATIO = 0.25f
    const val DEFAULT_DWELL_MS = 150L

    fun computeThresholds(
        neutralSamples: List<Float>,
        intentionalSamples: List<Float>,
        minSeparation: Float = 0.05f,
        goodSeparation: Float = 0.12f,
        activationRatio: Float = DEFAULT_ACTIVATION_RATIO,
        releaseRatio: Float = DEFAULT_RELEASE_RATIO
    ): ThresholdComputation {
        if (neutralSamples.size < 2 || intentionalSamples.isEmpty()) {
            return ThresholdComputation(
                restMean = neutralSamples.average().toFloat().takeIf { !it.isNaN() } ?: 0f,
                restUpperBound = 0f,
                restNoiseFloor = 0f,
                intentionalLowerBound = 0f,
                triggerThreshold = 0f,
                releaseThreshold = 0f,
                separation = 0f,
                increasingDirection = true,
                quality = CalibrationQuality.INSUFFICIENT_SAMPLES,
                summaryMessage = "Need at least 2 resting samples and 1 comfortable movement sample."
            )
        }

        val restMean = neutralSamples.average().toFloat()
        val intentMean = intentionalSamples.average().toFloat()
        val increasing = intentMean >= restMean
        val restStd = stdDev(neutralSamples, restMean)
        val noiseFloor = maxOf(restStd * 1.5f, 0.01f)

        val rEdge: Float
        val aEdge: Float
        val separation: Float
        val trigger: Float
        val release: Float

        if (increasing) {
            rEdge = maxOf(neutralSamples.maxOrNull() ?: restMean, restMean + noiseFloor)
            aEdge = intentionalSamples.minOrNull() ?: intentMean
            separation = aEdge - rEdge
            trigger = rEdge + activationRatio * maxOf(separation, 0f)
            release = rEdge + releaseRatio * maxOf(separation, 0f)
        } else {
            rEdge = minOf(neutralSamples.minOrNull() ?: restMean, restMean - noiseFloor)
            aEdge = intentionalSamples.maxOrNull() ?: intentMean
            separation = rEdge - aEdge
            trigger = rEdge - activationRatio * maxOf(separation, 0f)
            release = rEdge - releaseRatio * maxOf(separation, 0f)
        }

        val quality = when {
            separation <= 0f || separation < minSeparation -> CalibrationQuality.OVERLAPPING
            separation < goodSeparation -> CalibrationQuality.MARGINAL
            else -> CalibrationQuality.GOOD_SEPARATION
        }

        val message = when (quality) {
            CalibrationQuality.GOOD_SEPARATION ->
                "Rest and comfortable movement are clearly separated. Automatic confirmation ready."
            CalibrationQuality.MARGINAL ->
                "Small separation detected. Manual confirmation remains available."
            CalibrationQuality.OVERLAPPING ->
                "Rest and movement signals overlap. Automatic confirmation disabled — use manual fallback."
            CalibrationQuality.INSUFFICIENT_SAMPLES ->
                "Not enough samples collected."
        }

        return ThresholdComputation(
            restMean = restMean,
            restUpperBound = rEdge,
            restNoiseFloor = noiseFloor,
            intentionalLowerBound = aEdge,
            triggerThreshold = trigger,
            releaseThreshold = release,
            separation = separation,
            increasingDirection = increasing,
            quality = quality,
            summaryMessage = message
        )
    }

    fun isTriggered(value: Float, threshold: Float, increasing: Boolean): Boolean =
        if (increasing) value >= threshold else value <= threshold

    fun isReleased(value: Float, releaseThreshold: Float, increasing: Boolean): Boolean =
        if (increasing) value <= releaseThreshold else value >= releaseThreshold

    private fun stdDev(values: List<Float>, mean: Float): Float {
        if (values.size < 2) return 0f
        val variance = values.map { (it - mean) * (it - mean) }.average()
        return sqrt(variance).toFloat()
    }
}

data class HandCalibrationProfile(
    val selectedHand: HandSide = HandSide.EITHER,
    val neutralSamples: List<Float> = emptyList(),
    val voluntarySamples: List<Float> = emptyList(),
    val restUpperBound: Float = 0f,
    val triggerThreshold: Float = 0f,
    val releaseThreshold: Float = 0f,
    val dwellMs: Long = MediaPipeCalibrationMath.DEFAULT_DWELL_MS,
    val quality: CalibrationQuality = CalibrationQuality.INSUFFICIENT_SAMPLES,
    val summaryMessage: String = "Not yet calibrated."
) {
    val autoConfirmEnabled: Boolean
        get() = quality.autoConfirmAllowed && triggerThreshold > releaseThreshold

    companion object {
        fun build(
            selectedHand: HandSide,
            neutralSamples: List<Float>,
            voluntarySamples: List<Float>
        ): HandCalibrationProfile {
            val comp = MediaPipeCalibrationMath.computeThresholds(
                neutralSamples = neutralSamples,
                intentionalSamples = voluntarySamples,
                minSeparation = 0.06f,
                goodSeparation = 0.14f
            )
            return HandCalibrationProfile(
                selectedHand = selectedHand,
                neutralSamples = neutralSamples,
                voluntarySamples = voluntarySamples,
                restUpperBound = comp.restUpperBound,
                triggerThreshold = comp.triggerThreshold,
                releaseThreshold = comp.releaseThreshold,
                quality = comp.quality,
                summaryMessage = comp.summaryMessage
            )
        }
    }
}

data class HeadCalibrationProfile(
    val neutralYawDeg: Float = 0f,
    val neutralPitchDeg: Float = 0f,
    val leftTriggerRelDeg: Float? = null,
    val leftReleaseRelDeg: Float? = null,
    val leftQuality: CalibrationQuality = CalibrationQuality.INSUFFICIENT_SAMPLES,
    val rightTriggerRelDeg: Float? = null,
    val rightReleaseRelDeg: Float? = null,
    val rightQuality: CalibrationQuality = CalibrationQuality.INSUFFICIENT_SAMPLES,
    val dwellMs: Long = MediaPipeCalibrationMath.DEFAULT_DWELL_MS,
    val acceptedSides: Set<HeadCueSide> = emptySet(),
    val summaryMessage: String = "Not yet calibrated."
) {
    fun isSideEnabled(side: HeadCueSide): Boolean = side in acceptedSides

    fun triggerFor(side: HeadCueSide): Float? = when (side) {
        HeadCueSide.LEFT -> leftTriggerRelDeg
        HeadCueSide.RIGHT -> rightTriggerRelDeg
    }

    fun releaseFor(side: HeadCueSide): Float? = when (side) {
        HeadCueSide.LEFT -> leftReleaseRelDeg
        HeadCueSide.RIGHT -> rightReleaseRelDeg
    }

    fun isIncreasingFor(side: HeadCueSide): Boolean {
        val t = triggerFor(side) ?: return true
        val r = releaseFor(side) ?: return true
        return t >= r
    }

    companion object {
        fun build(
            neutralYawDeg: Float,
            neutralPitchDeg: Float,
            neutralAbsoluteSamplesDeg: List<Float>,
            leftRelativeSamplesDeg: List<Float>,
            rightRelativeSamplesDeg: List<Float>
        ): HeadCalibrationProfile {
            val neutralRel = neutralAbsoluteSamplesDeg.map { it - neutralYawDeg }
            val leftComp = if (leftRelativeSamplesDeg.isNotEmpty()) {
                MediaPipeCalibrationMath.computeThresholds(neutralRel, leftRelativeSamplesDeg, 4.0f, 8.0f)
            } else null
            val rightComp = if (rightRelativeSamplesDeg.isNotEmpty()) {
                MediaPipeCalibrationMath.computeThresholds(neutralRel, rightRelativeSamplesDeg, 4.0f, 8.0f)
            } else null

            val accepted = buildSet {
                if (leftComp?.quality?.autoConfirmAllowed == true) add(HeadCueSide.LEFT)
                if (rightComp?.quality?.autoConfirmAllowed == true) add(HeadCueSide.RIGHT)
            }

            val message = when {
                accepted.size == 2 -> "Left and right comfortable turns calibrated."
                HeadCueSide.LEFT in accepted -> "Left turn calibrated. Right side uses manual fallback."
                HeadCueSide.RIGHT in accepted -> "Right turn calibrated. Left side uses manual fallback."
                else -> "Automatic confirmation disabled — neutral and turn signals overlap or need more samples."
            }

            return HeadCalibrationProfile(
                neutralYawDeg = neutralYawDeg,
                neutralPitchDeg = neutralPitchDeg,
                leftTriggerRelDeg = leftComp?.triggerThreshold,
                leftReleaseRelDeg = leftComp?.releaseThreshold,
                leftQuality = leftComp?.quality ?: CalibrationQuality.INSUFFICIENT_SAMPLES,
                rightTriggerRelDeg = rightComp?.triggerThreshold,
                rightReleaseRelDeg = rightComp?.releaseThreshold,
                rightQuality = rightComp?.quality ?: CalibrationQuality.INSUFFICIENT_SAMPLES,
                acceptedSides = accepted,
                summaryMessage = message
            )
        }
    }
}
