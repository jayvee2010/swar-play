package com.swarplay.mediapipe

sealed class DetectorEvent {
    data class MovementDetected(val timestampMs: Long, val signal: Float) : DetectorEvent()
    data class Uncertain(val timestampMs: Long, val reason: String) : DetectorEvent()
    data class StatusChanged(val timestampMs: Long, val state: TrackingState, val message: String) : DetectorEvent()
}

/**
 * Hysteresis + dwell + return-to-neutral detector for calibrated hand opening.
 * Guarantees at most one MovementDetected per arming cycle.
 */
class HandGestureDetector(
    private var profile: HandCalibrationProfile = HandCalibrationProfile()
) {
    enum class Phase { STOPPED, READY, DWELLING, WAITING_FOR_RETURN, UNCERTAIN }

    var phase: Phase = Phase.STOPPED
        private set

    private var dwellStartMs: Long? = null
    private var eventConsumed = false

    fun updateProfile(newProfile: HandCalibrationProfile) {
        profile = newProfile
    }

    fun arm() {
        dwellStartMs = null
        eventConsumed = false
        phase = if (profile.autoConfirmEnabled) Phase.READY else Phase.UNCERTAIN
    }

    fun disarm() {
        phase = Phase.STOPPED
        dwellStartMs = null
    }

    fun process(features: HandMovementFeatures): DetectorEvent? {
        if (phase == Phase.STOPPED) return null
        if (!profile.autoConfirmEnabled) {
            return DetectorEvent.Uncertain(
                features.timestampMs,
                "Calibration signals overlap — use manual confirmation or recalibrate."
            )
        }
        if (!features.handPresence || features.trackingState == TrackingState.UNAVAILABLE ||
            features.trackingState == TrackingState.UNCERTAIN
        ) {
            dwellStartMs = null
            return DetectorEvent.StatusChanged(
                features.timestampMs,
                features.trackingState,
                features.issueReason ?: "Hand tracking unavailable."
            )
        }

        val triggered = MediaPipeCalibrationMath.isTriggered(features.opennessSignal, profile.triggerThreshold, true)
        val released = MediaPipeCalibrationMath.isReleased(features.opennessSignal, profile.releaseThreshold, true)

        when (phase) {
            Phase.READY -> {
                if (triggered && !eventConsumed) {
                    dwellStartMs = features.timestampMs
                    phase = Phase.DWELLING
                }
            }
            Phase.DWELLING -> {
                if (!triggered) {
                    dwellStartMs = null
                    phase = Phase.READY
                } else {
                    val start = dwellStartMs ?: features.timestampMs
                    if (features.timestampMs - start >= profile.dwellMs && !eventConsumed) {
                        eventConsumed = true
                        dwellStartMs = null
                        phase = Phase.WAITING_FOR_RETURN
                        return DetectorEvent.MovementDetected(features.timestampMs, features.opennessSignal)
                    }
                }
            }
            Phase.WAITING_FOR_RETURN -> {
                if (released) {
                    phase = Phase.READY
                    return DetectorEvent.StatusChanged(
                        features.timestampMs,
                        TrackingState.RETURN_TO_NEUTRAL,
                        "Returned to neutral."
                    )
                }
            }
            Phase.UNCERTAIN, Phase.STOPPED -> Unit
        }
        return null
    }
}
