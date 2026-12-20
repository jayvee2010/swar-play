package com.swarplay.mediapipe

import android.content.Context

/**
 * Local SharedPreferences store for calibrated Hand & Head interaction thresholds.
 * Stores ONLY numeric thresholds, preferred hand/cue side, and mirroring flag.
 * Never persists raw camera frames, videos, images, or biometric identity data.
 */
class CalibrationStore(context: Context) {
    private val prefs = context.getSharedPreferences("swarplay_mediapipe_cal", Context.MODE_PRIVATE)

    fun saveHand(profile: HandCalibrationProfile) {
        prefs.edit()
            .putString("hand_side", profile.selectedHand.name)
            .putFloat("hand_rest_upper", profile.restUpperBound)
            .putFloat("hand_trigger", profile.triggerThreshold)
            .putFloat("hand_release", profile.releaseThreshold)
            .putLong("hand_dwell", profile.dwellMs)
            .putString("hand_quality", profile.quality.name)
            .putString("hand_msg", profile.summaryMessage)
            .apply()
    }

    fun loadHand(): HandCalibrationProfile? {
        val qName = prefs.getString("hand_quality", null) ?: return null
        val quality = runCatching { CalibrationQuality.valueOf(qName) }
            .getOrDefault(CalibrationQuality.INSUFFICIENT_SAMPLES)
        val side = runCatching { HandSide.valueOf(prefs.getString("hand_side", "") ?: "") }
            .getOrDefault(HandSide.EITHER)
        return HandCalibrationProfile(
            selectedHand = side,
            restUpperBound = prefs.getFloat("hand_rest_upper", 0f),
            triggerThreshold = prefs.getFloat("hand_trigger", 0f),
            releaseThreshold = prefs.getFloat("hand_release", 0f),
            dwellMs = prefs.getLong("hand_dwell", MediaPipeCalibrationMath.DEFAULT_DWELL_MS),
            quality = quality,
            summaryMessage = prefs.getString("hand_msg", quality.label) ?: quality.label
        )
    }

    fun saveHead(profile: HeadCalibrationProfile, mirrored: Boolean) {
        prefs.edit()
            .putFloat("head_neutral_yaw", profile.neutralYawDeg)
            .putFloat("head_neutral_pitch", profile.neutralPitchDeg)
            .putFloat("head_left_trigger", profile.leftTriggerRelDeg ?: Float.NaN)
            .putFloat("head_left_release", profile.leftReleaseRelDeg ?: Float.NaN)
            .putString("head_left_quality", profile.leftQuality.name)
            .putFloat("head_right_trigger", profile.rightTriggerRelDeg ?: Float.NaN)
            .putFloat("head_right_release", profile.rightReleaseRelDeg ?: Float.NaN)
            .putString("head_right_quality", profile.rightQuality.name)
            .putLong("head_dwell", profile.dwellMs)
            .putBoolean("head_mirrored", mirrored)
            .putString("head_msg", profile.summaryMessage)
            .apply()
    }

    fun loadHead(): Pair<HeadCalibrationProfile, Boolean>? {
        val lqName = prefs.getString("head_left_quality", null) ?: return null
        val rqName = prefs.getString("head_right_quality", null) ?: return null
        val lq = runCatching { CalibrationQuality.valueOf(lqName) }
            .getOrDefault(CalibrationQuality.INSUFFICIENT_SAMPLES)
        val rq = runCatching { CalibrationQuality.valueOf(rqName) }
            .getOrDefault(CalibrationQuality.INSUFFICIENT_SAMPLES)
        val lt = prefs.getFloat("head_left_trigger", Float.NaN).takeIf { it.isFinite() }
        val lr = prefs.getFloat("head_left_release", Float.NaN).takeIf { it.isFinite() }
        val rt = prefs.getFloat("head_right_trigger", Float.NaN).takeIf { it.isFinite() }
        val rr = prefs.getFloat("head_right_release", Float.NaN).takeIf { it.isFinite() }
        val accepted = buildSet {
            if (lq.autoConfirmAllowed && lt != null && lr != null) add(HeadCueSide.LEFT)
            if (rq.autoConfirmAllowed && rt != null && rr != null) add(HeadCueSide.RIGHT)
        }
        val profile = HeadCalibrationProfile(
            neutralYawDeg = prefs.getFloat("head_neutral_yaw", 0f),
            neutralPitchDeg = prefs.getFloat("head_neutral_pitch", 0f),
            leftTriggerRelDeg = lt,
            leftReleaseRelDeg = lr,
            leftQuality = lq,
            rightTriggerRelDeg = rt,
            rightReleaseRelDeg = rr,
            rightQuality = rq,
            dwellMs = prefs.getLong("head_dwell", MediaPipeCalibrationMath.DEFAULT_DWELL_MS),
            acceptedSides = accepted,
            summaryMessage = prefs.getString("head_msg", "Loaded saved calibration.") ?: "Loaded saved calibration."
        )
        return profile to prefs.getBoolean("head_mirrored", true)
    }

    fun clear() {
        prefs.edit().clear().apply()
    }
}
