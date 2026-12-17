package com.swarplay.core

import kotlin.math.abs

/**
 * Converts numeric local model features into a personalised discrete trigger.
 * This deliberately has no access to the microphone, camera or Android gesture bridge.
 * Camera landmarks and acoustic models can both produce numeric observations later.
 */
data class CueCalibration(
    val restingMedian: Double,
    val activeMedian: Double,
    val triggerFraction: Double = 0.75,
    val releaseFraction: Double = 0.30
) {
    init {
        require(restingMedian.isFinite() && activeMedian.isFinite())
        require(abs(activeMedian - restingMedian) >= 0.10)
        require(triggerFraction in 0.0..1.0 && releaseFraction in 0.0..1.0)
        require(releaseFraction < triggerFraction)
    }

    fun progress(value: Double): Double =
        if (!value.isFinite()) 0.0 else
            ((value - restingMedian) / (activeMedian - restingMedian)).coerceIn(0.0, 1.0)
}

object PersonalCueCalibrator {
    /**
     * Only enables a control if resting and active features can be distinguished.
     * Values should already be dimensionless, normalised model features.
     * This is NOT a clinical movement-range measurement.
     */
    fun fit(restSamples: List<Double>, activeSamples: List<Double>): CueCalibration? {
        if (restSamples.size < 5 || activeSamples.size < 5 ||
            (restSamples + activeSamples).any { !it.isFinite() }) return null
        val resting = median(restSamples)
        val active = median(activeSamples)
        val span = abs(active - resting)
        val restNoise = median(restSamples.map { abs(it - resting) })
        val activeNoise = median(activeSamples.map { abs(it - active) })
        if (span < 0.10 || span < 4 * maxOf(restNoise, activeNoise)) return null
        return CueCalibration(resting, active)
    }

    private fun median(values: List<Double>): Double {
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 0) (sorted[mid - 1] + sorted[mid]) / 2
            else sorted[mid]
    }
}

/** Hysteresis + stable-frame + return-to-rest: an extended hold only emits once. */
class PersonalCueDetector(
    private val profile: CueCalibration,
    private val stableFrames: Int = 3,
    private val rearmFrames: Int = 3
) {
    init { require(stableFrames > 0 && rearmFrames > 0) }

    private var armed = true
    private var activeCount = 0
    private var restCount = 0

    fun observe(feature: Double, reliableFrame: Boolean = true): Boolean {
        if (!reliableFrame || !feature.isFinite()) {
            activeCount = 0
            restCount = 0
            return false
        }
        val progress = profile.progress(feature)
        if (!armed) {
            restCount = if (progress <= profile.releaseFraction) restCount + 1 else 0
            if (restCount >= rearmFrames) {
                armed = true
                restCount = 0
            }
            return false
        }
        activeCount = if (progress >= profile.triggerFraction) activeCount + 1 else 0
        if (activeCount < stableFrames) return false
        armed = false
        activeCount = 0
        return true
    }

    fun reset() {
        armed = true
        activeCount = 0
        restCount = 0
    }
}
