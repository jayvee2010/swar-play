package com.swarplay.core

/**
 * Deterministic short-term direction recall exercise.
 * Used only when a therapist selects RECALL as the practice task.
 * A success is a task response, not a clinical cognitive assessment.
 */
class RecallExercise(
    private val clockMillis: () -> Long = System::currentTimeMillis,
    private val revealDelayMillis: Long = 2500L
) {
    enum class Phase { IDLE, MEMORISE, ANSWER, CORRECT, INCORRECT }
    init { require(revealDelayMillis >= 0) }
    var phase: Phase = Phase.IDLE
        private set
    private var target: GameAction? = null
    private var revealAt: Long = 0

    fun start(action: GameAction) {
        target = action
        revealAt = clockMillis() + revealDelayMillis
        phase = Phase.MEMORISE
    }

    fun isAnswerReady(): Boolean {
        if (phase == Phase.MEMORISE && clockMillis() >= revealAt) phase = Phase.ANSWER
        return phase == Phase.ANSWER
    }

    fun answer(action: GameAction): Boolean {
        if (!isAnswerReady()) return false
        val correct = action == target
        phase = if (correct) Phase.CORRECT else Phase.INCORRECT
        return correct
    }

    fun reset() {
        phase = Phase.IDLE
        target = null
        revealAt = 0
    }
}
