package com.swarplay.core

/**
 * Single source of truth. Recognition NEVER dispatches Android gestures directly.
 * A prompt is counted when issued (including uncertain and skipped attempts).
 * Rest is timed, not a manual bypass, and stop always clears pending work.
 */
class SessionController(private val clockMillis: () -> Long = System::currentTimeMillis) {
    enum class State { STOPPED, READY, AWAITING_CUE, RESTING, FREE_PLAY, PAUSED }

    var state = State.STOPPED
        private set
    var promptsUsed = 0
        private set
    var approvedMoves = 0
        private set
    /** Approved moves that Android confirmed with `onCompleted`. */
    var completedMoves = 0
        private set
    /** Approved moves that did not complete: cancelled by Android, rejected, or never dispatched. */
    var cancelledMoves = 0
        private set
    var confirmedPracticeCues = 0
        private set
    var skippedPracticeCues = 0
        private set
    var uncertainPracticeCues = 0
        private set
    var pendingAction: GameAction? = null
        private set
    var restUntilMillis: Long? = null
        private set
    /** Wall-clock start of the current session; retained after stop so a summary can be saved. */
    var startedAtMillis: Long? = null
        private set
    var mode = PlayMode.ACCESSIBILITY
        private set
    private var plan: RehabPlan? = null
    val activeExercise: Cue? get() = if (mode == PlayMode.REHABILITATION) plan?.exercise else null
    /** Approved moves still waiting for a dispatch outcome; at most one while a gesture is in flight. */
    val pendingGestureOutcomes: Int get() = approvedMoves - completedMoves - cancelledMoves
    private var previousState = State.READY

    fun start(playMode: PlayMode, rehabPlan: RehabPlan? = null) {
        require(playMode != PlayMode.REHABILITATION || rehabPlan != null)
        mode = playMode
        plan = rehabPlan
        promptsUsed = 0
        approvedMoves = 0
        completedMoves = 0
        cancelledMoves = 0
        confirmedPracticeCues = 0
        skippedPracticeCues = 0
        uncertainPracticeCues = 0
        pendingAction = null
        restUntilMillis = null
        startedAtMillis = clockMillis()
        state = State.READY
    }

    fun choose(action: GameAction): Boolean {
        updateRest()
        if (state != State.READY && state != State.FREE_PLAY) return false
        pendingAction = action
        if (mode == PlayMode.REHABILITATION && state == State.READY) {
            val p = requireNotNull(plan)
            if (promptsUsed >= p.promptLimit) {
                state = State.FREE_PLAY
            } else {
                promptsUsed++
                state = State.AWAITING_CUE
            }
        }
        return true
    }

    fun confirm(status: RecognitionStatus): GameAction? {
        if (state != State.AWAITING_CUE) return null
        if (status == RecognitionStatus.UNCERTAIN) {
            uncertainPracticeCues++
            return null
        }
        val action = pendingAction ?: return null
        pendingAction = null
        approvedMoves++
        if (status == RecognitionStatus.DETECTED) confirmedPracticeCues++
        if (status == RecognitionStatus.SKIPPED) skippedPracticeCues++
        val p = requireNotNull(plan)
        state = when {
            promptsUsed >= p.promptLimit -> State.FREE_PLAY
            p.restEvery > 0 && promptsUsed % p.restEvery == 0 && p.restSeconds > 0 -> {
                restUntilMillis = clockMillis() + p.restSeconds * 1000L
                State.RESTING
            }
            else -> State.READY
        }
        return action
    }

    fun skipAndMove(): GameAction? = confirm(RecognitionStatus.SKIPPED)

    /**
     * Cancel a chosen move without sending it or interpreting it as exercise
     * success. If a prompt was issued its allowance stays spent.
     */
    fun cancelPending() {
        updateRest()
        if (state != State.READY && state != State.FREE_PLAY &&
            state != State.AWAITING_CUE) return
        pendingAction = null
        if (state == State.AWAITING_CUE) {
            val p = requireNotNull(plan)
            state = if (promptsUsed >= p.promptLimit) State.FREE_PLAY else State.READY
        }
    }

    /**
     * Independent Free Play remains available after voluntarily ending
     * practice. Never changes the session's original mode for record keeping.
     */
    fun endPractice() {
        if (state == State.STOPPED) return
        pendingAction = null
        restUntilMillis = null
        previousState = State.FREE_PLAY
        state = State.FREE_PLAY
    }


    /**
     * Records that Android reported the most recently approved gesture as completed.
     * Returns false when there is no unresolved approved move (for example a stale callback
     * arriving after a new session started), so outcome counters can never exceed approvals.
     */
    fun reportGestureCompleted(): Boolean {
        if (pendingGestureOutcomes <= 0) return false
        completedMoves++
        return true
    }

    /**
     * Records that an approved move did not reach the game: Android cancelled the gesture,
     * refused to dispatch it, or the service rejected it after approval. Returns false when
     * there is no unresolved approved move.
     */
    fun reportGestureCancelled(): Boolean {
        if (pendingGestureOutcomes <= 0) return false
        cancelledMoves++
        return true
    }

    fun accessibleMove(): GameAction? {
        updateRest()
        if (state != State.READY && state != State.FREE_PLAY) return null
        val action = pendingAction ?: return null
        pendingAction = null
        approvedMoves++
        return action
    }

    fun pause() {
        if (state == State.STOPPED || state == State.PAUSED) return
        previousState = state
        pendingAction = null
        // A pending practice prompt was already counted and cannot be silently retried.
        if (previousState == State.AWAITING_CUE) previousState = State.READY
        state = State.PAUSED
    }

    fun resume() {
        if (state != State.PAUSED) return
        state = previousState
        updateRest()
    }

    fun updateRest() {
        if (state == State.RESTING && clockMillis() >= (restUntilMillis ?: Long.MAX_VALUE)) {
            restUntilMillis = null
            state = State.READY
        }
    }

    fun stop() {
        state = State.STOPPED
        pendingAction = null
        restUntilMillis = null
    }
}
