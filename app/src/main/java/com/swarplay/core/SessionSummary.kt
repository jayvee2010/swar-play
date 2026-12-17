package com.swarplay.core

import java.util.UUID

/**
 * Privacy-minimal record of one completed session: aggregate counts and timings only.
 *
 * Deliberately excluded, matching the product invariant that raw recordings are never
 * persisted: foreground package name, per-prompt event log, capability scores,
 * microphone samples and camera frames.
 *
 * [approvedMoves] counts moves the session policy approved for dispatch; [completedMoves] and
 * [cancelledMoves] are the reconciled dispatch outcomes, so their sum never exceeds
 * [approvedMoves] (a gesture still in flight when the session stopped has no outcome).
 */
data class SessionSummary(
    val id: String,
    val mode: PlayMode,
    val startedAtMillis: Long,
    val endedAtMillis: Long,
    val promptsUsed: Int,
    val confirmedPracticeCues: Int,
    val skippedPracticeCues: Int,
    val uncertainPracticeCues: Int,
    val approvedMoves: Int,
    val completedMoves: Int = 0,
    val cancelledMoves: Int = 0
) {
    init {
        require(id.isNotBlank()) { "session id must not be blank" }
        require(startedAtMillis >= 0) { "start must not be negative" }
        require(endedAtMillis >= startedAtMillis) { "end must not precede start" }
        require(promptsUsed >= 0 && confirmedPracticeCues >= 0 && skippedPracticeCues >= 0) {
            "practice counters must not be negative"
        }
        require(uncertainPracticeCues >= 0 && approvedMoves >= 0) {
            "cue and move counters must not be negative"
        }
        require(completedMoves >= 0 && cancelledMoves >= 0) {
            "gesture outcome counters must not be negative"
        }
        require(completedMoves.toLong() + cancelledMoves <= approvedMoves) {
            "completed and cancelled moves must not exceed approved moves"
        }
    }

    val durationMillis: Long get() = endedAtMillis - startedAtMillis

    companion object {
        fun newId(): String = UUID.randomUUID().toString()

        /** Snapshot of a controller after [stopControls][com.swarplay.game.SwarAccessibilityService] saved it. */
        fun from(
            session: SessionController,
            endedAtMillis: Long,
            id: String = newId()
        ): SessionSummary = SessionSummary(
            id = id,
            mode = session.mode,
            startedAtMillis = session.startedAtMillis ?: endedAtMillis,
            endedAtMillis = endedAtMillis,
            promptsUsed = session.promptsUsed,
            confirmedPracticeCues = session.confirmedPracticeCues,
            skippedPracticeCues = session.skippedPracticeCues,
            uncertainPracticeCues = session.uncertainPracticeCues,
            approvedMoves = session.approvedMoves,
            completedMoves = session.completedMoves,
            cancelledMoves = session.cancelledMoves
        )
    }
}

/** Aggregate view over a whole history. Counts are engineering logs, not clinical outcomes. */
data class SessionTotals(
    val sessions: Int,
    val promptsUsed: Int,
    val confirmedPracticeCues: Int,
    val skippedPracticeCues: Int,
    val uncertainPracticeCues: Int,
    val approvedMoves: Int,
    val completedMoves: Int,
    val cancelledMoves: Int,
    val totalDurationMillis: Long
)
