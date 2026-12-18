package com.swarplay.sensor

/**
 * A deliberately conservative discrete head-turn detector, not a medical measure.
 * A cue is emitted after several reliable frames and another cue is blocked
 * until the head returns to a neutral orientation for several frames.
 */
class FaceTurnDetector(
    private val thresholdDegrees: Float = 19f,
    private val neutralDegrees: Float = 9f,
    private val requiredFrames: Int = 3
) {
    enum class Turn { LEFT, RIGHT }
    private var candidate: Turn? = null
    private var heldFrames = 0
    private var neutralFrames = 0
    private var armed = true

    init {
        require(thresholdDegrees > neutralDegrees && neutralDegrees >= 0f)
        require(requiredFrames > 0)
    }

    fun observe(yaw: Float?, oneFace: Boolean = true): Turn? {
        if (yaw == null || !yaw.isFinite() || !oneFace) {
            candidate = null
            heldFrames = 0
            neutralFrames = 0
            return null
        }
        if (!armed) {
            neutralFrames = if (kotlin.math.abs(yaw) <= neutralDegrees) neutralFrames + 1 else 0
            if (neutralFrames >= requiredFrames) {
                armed = true
                neutralFrames = 0
            }
            return null
        }
        val observed = when {
            yaw <= -thresholdDegrees -> Turn.LEFT
            yaw >= thresholdDegrees -> Turn.RIGHT
            else -> null
        }
        heldFrames = if (observed != null && observed == candidate) heldFrames + 1 else if (observed != null) 1 else 0
        candidate = observed
        if (heldFrames < requiredFrames || candidate == null) return null
        val event = candidate
        armed = false
        candidate = null
        heldFrames = 0
        return event
    }

    fun reset() {
        candidate = null
        heldFrames = 0
        neutralFrames = 0
        armed = true
    }
}
