package com.swarplay.core

/**
 * Bounded, in-memory history of completed sessions with aggregate totals.
 *
 * Pure Kotlin so the same rules are exercised by JVM unit tests and by the app.
 * The store keeps at most [maxEntries] records and silently drops the oldest ones,
 * which bounds both memory and the size of an exported document.
 */
class SessionHistory(private val maxEntries: Int = MAX_ENTRIES) {
    init {
        require(maxEntries > 0) { "maxEntries must be positive" }
    }

    private val items = ArrayDeque<SessionSummary>()

    /** Records [summary], ignoring duplicates by id. Returns true when it was stored. */
    fun record(summary: SessionSummary): Boolean {
        if (items.any { it.id == summary.id }) return false
        items.addLast(summary)
        while (items.size > maxEntries) items.removeFirst()
        return true
    }

    /** Records every summary, oldest first. Returns how many were newly stored. */
    fun recordAll(summaries: Iterable<SessionSummary>): Int =
        summaries.count { record(it) }

    fun entries(): List<SessionSummary> = items.toList()

    fun latest(): SessionSummary? = items.lastOrNull()

    /** The newest [limit] sessions, newest first; used for compact on-screen recaps. */
    fun recent(limit: Int = 5): List<SessionSummary> {
        require(limit > 0) { "limit must be positive" }
        return items.takeLast(limit).reversed()
    }

    val size: Int get() = items.size

    fun isEmpty(): Boolean = items.isEmpty()

    fun clear() {
        items.clear()
    }

    fun totals(): SessionTotals = SessionTotals(
        sessions = items.size,
        promptsUsed = items.sumOf { it.promptsUsed },
        confirmedPracticeCues = items.sumOf { it.confirmedPracticeCues },
        skippedPracticeCues = items.sumOf { it.skippedPracticeCues },
        uncertainPracticeCues = items.sumOf { it.uncertainPracticeCues },
        approvedMoves = items.sumOf { it.approvedMoves },
        completedMoves = items.sumOf { it.completedMoves },
        cancelledMoves = items.sumOf { it.cancelledMoves },
        totalDurationMillis = items.sumOf { it.durationMillis }
    )

    /** Privacy-minimal export document; the backend in `backend/` reads the same schema. */
    fun exportJson(exportedAtMillis: Long = System.currentTimeMillis()): String =
        SessionSummaryJson.write(entries(), exportedAtMillis)

    /** Replaces the contents with the sessions described by [json]. Returns how many were stored. */
    fun loadJson(json: String): Int {
        clear()
        return recordAll(SessionSummaryJson.read(json))
    }

    companion object {
        const val MAX_ENTRIES = 50
    }
}
