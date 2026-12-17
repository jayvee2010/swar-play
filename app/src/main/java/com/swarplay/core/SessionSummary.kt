package com.swarplay.core

import java.util.UUID

/**
 * Privacy-minimal record of one completed session: aggregate counts and timings only.
 *
 * Deliberately excluded, matching the product invariant that raw recordings are never
 * persisted: foreground package name, per-prompt event log, capability scores,
 * microphone samples and camera frames.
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
    val approvedMoves: Int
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
            approvedMoves = session.approvedMoves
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
    val totalDurationMillis: Long
)
