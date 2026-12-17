package com.swarplay.core

enum class PlayMode { ACCESSIBILITY, REHABILITATION }
enum class GameAction { LEFT, RIGHT, UP, DOWN }
enum class Cue { TOUCH, HEAD_LEFT, HEAD_RIGHT, EYEBROW, HUM, HAND_OPEN, WORD, RECALL }
enum class RecognitionStatus { DETECTED, UNCERTAIN, SKIPPED }

data class Capability(
    val cue: Cue,
    val reliability: Double,
    val effort: Double,
    val accidentalActivation: Double,
    val permitted: Boolean = true
) {
    init {
        require(reliability in 0.0..1.0 && effort in 0.0..1.0 && accidentalActivation in 0.0..1.0)
    }
}

data class RehabPlan(
    val exercise: Cue,
    val promptLimit: Int,
    val restEvery: Int,
    val restSeconds: Int
) {
    init {
        require(exercise != Cue.TOUCH)
        require(promptLimit > 0 && restEvery >= 0 && restSeconds >= 0)
    }
}

data class GameProfile(
    val packageName: String,
    val title: String,
    val supportedActions: Set<GameAction> = GameAction.entries.toSet()
) {
    init {
        require(packageName.matches(Regex("[A-Za-z_][A-Za-z0-9_]*(\\.[A-Za-z_][A-Za-z0-9_]*)+")))
    }
}

data class Mapping(val action: GameAction, val cue: Cue)
