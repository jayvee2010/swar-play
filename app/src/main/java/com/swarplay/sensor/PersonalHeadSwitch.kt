package com.swarplay.sensor

import kotlin.math.abs
import kotlin.math.max

/**
 * A personalised *access switch*, not a rehabilitation assessment.
 *
 * The player explicitly records (1) comfortable resting head position and
 * (2) one small comfortable intentional movement. No motion is forced;
 * insufficient separation DISABLES automatic recognition.
 *
 * No samples are persisted. All thresholds are relative to the current
 * camera position. A single missing/extra face disarms the detector until
 * neutral is observed again. One accepted movement produces one switch pulse.
 */
class PersonalHeadSwitch(
    private val requiredRestSamples: Int = 18,
    private val requiredMovementSamples: Int = 12,
    private val stableFrames: Int = 3,
    private val neutralFrames: Int = 4
) {
    enum class Phase { IDLE, RECORDING_REST, REST_CAPTURED, RECORDING_MOVEMENT, READY, UNSUITABLE }
    data class Profile(
        val restYaw: Float,
        val directionSign: Int,
        val activationOffset: Float,
        val releaseOffset: Float,
        val restNoise: Float
    )

    init {
        require(requiredRestSamples >= 6 && requiredMovementSamples >= 6)
        require(stableFrames >= 2 && neutralFrames >= 2)
    }

    var phase: Phase = Phase.IDLE
        private set
    var profile: Profile? = null
        private set
    var message: String = "Start with comfortable neutral position."
        private set
    var sampleCount: Int = 0
        private set
    val targetCount: Int get() = when (phase) {
        Phase.RECORDING_REST -> requiredRestSamples
        Phase.RECORDING_MOVEMENT -> requiredMovementSamples
        else -> 0
    }
    private val restSamples = mutableListOf<Float>()
    private val actionSamples = mutableListOf<Float>()
    private var armed = false
    private var positiveFrames = 0
    private var returnedFrames = 0

    fun startRest() {
        reset()
        phase = Phase.RECORDING_REST
        message = "Look comfortably ahead. Keep the phone still."
    }

    /** Returns false if the neutral sample was not fully collected. */
    fun startMovement(): Boolean {
        if (phase != Phase.REST_CAPTURED) return false
        actionSamples.clear()
        sampleCount = 0
        phase = Phase.RECORDING_MOVEMENT
        message = "Gently move to your preferred comfortable side. Do not stretch."
        return true
    }

    fun reset() {
        phase = Phase.IDLE
        profile = null
        sampleCount = 0
        restSamples.clear()
        actionSamples.clear()
        armed = false
        positiveFrames = 0
        returnedFrames = 0
        message = "Calibration cleared."
    }

    /**
     * Feed yaw in degrees from exactly ONE visible face.
     * Emits true only for a fresh intentional movement after neutral.
     */
    fun observe(yaw: Float?, exactlyOneFace: Boolean): Boolean {
        if (!exactlyOneFace || yaw == null || !yaw.isFinite() || abs(yaw) > 90f) {
            positiveFrames = 0
            returnedFrames = 0
            armed = false
            if (phase == Phase.RECORDING_REST || phase == Phase.RECORDING_MOVEMENT)
                message = "Keep one face visible. Collection paused."
            return false
        }
        when (phase) {
            Phase.RECORDING_REST -> {
                restSamples.add(yaw)
                sampleCount = restSamples.size
                if (sampleCount >= requiredRestSamples) {
                    phase = Phase.REST_CAPTURED
                    message = "Rest captured. Choose a small, comfortable head turn."
                }
                return false
            }
            Phase.RECORDING_MOVEMENT -> {
                actionSamples.add(yaw)
                sampleCount = actionSamples.size
                if (sampleCount >= requiredMovementSamples) finishCalibration()
                return false
            }
            Phase.READY -> Unit
            else -> return false
        }
        val p = profile ?: return false
        val displacement = (yaw - p.restYaw) * p.directionSign
        // Neutral crossing is mandatory after startup, tracking loss, and
        // every successful pulse. Other movements never re-arm recognition.
        if (!armed) {
            returnedFrames = if (abs(yaw - p.restYaw) <= p.releaseOffset)
                returnedFrames + 1 else 0
            if (returnedFrames >= neutralFrames) {
                armed = true
                positiveFrames = 0
                returnedFrames = 0
                message = "Ready. Make your comfortable movement once."
            }
            return false
        }
        positiveFrames = if (displacement >= p.activationOffset)
            positiveFrames + 1 else 0
        if (positiveFrames < stableFrames) return false
        armed = false
        positiveFrames = 0
        returnedFrames = 0
        message = "Switch activated. Return comfortably to rest."
        return true
    }

    private fun finishCalibration() {
        val rest = median(restSamples)
        val movement = median(actionSamples)
        val restNoise = max(1f, median(restSamples.map { abs(it - rest) }))
        val movementNoise = median(actionSamples.map { abs(it - movement) })
        val delta = movement - rest
        val amplitude = abs(delta)
        // Require observable separation beyond ordinary motion and a stable
        // voluntary movement. These are conservative demo-only initial rules.
        val minSeparation = max(5f, restNoise * 5f)
        if (amplitude < minSeparation || movementNoise > max(3.5f, amplitude * .45f)) {
            profile = null
            phase = Phase.UNSUITABLE
            message = "Motion could not be distinguished reliably. Try a different comfortable switch or the large touch button."
            return
        }
        profile = Profile(
            restYaw = rest,
            directionSign = if (delta > 0f) 1 else -1,
            activationOffset = amplitude * .60f,
            releaseOffset = max(1.5f, amplitude * .22f).coerceAtMost(amplitude * .35f),
            restNoise = restNoise
        )
        armed = false
        returnedFrames = 0
        positiveFrames = 0
        phase = Phase.READY
        message = "Calibrated. Return to neutral before your first switch activation."
    }

    private fun median(values: List<Float>): Float {
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 0) (sorted[middle - 1] + sorted[middle]) / 2f
        else sorted[middle]
    }
}
