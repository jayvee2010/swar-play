package com.swarplay.core

import org.junit.Assert.*
import org.junit.Test

class SessionHistoryTest {
    private fun summary(
        id: String,
        mode: PlayMode = PlayMode.ACCESSIBILITY,
        start: Long = 0L,
        end: Long = 1_000L,
        prompts: Int = 0,
        confirmed: Int = 0,
        skipped: Int = 0,
        uncertain: Int = 0,
        moves: Int = 0,
        completed: Int = 0,
        cancelled: Int = 0
    ) = SessionSummary(
        id = id, mode = mode, startedAtMillis = start, endedAtMillis = end,
        promptsUsed = prompts, confirmedPracticeCues = confirmed,
        skippedPracticeCues = skipped, uncertainPracticeCues = uncertain, approvedMoves = moves,
        completedMoves = completed, cancelledMoves = cancelled
    )

    @Test fun recordsSessionsInOrder() {
        val history = SessionHistory()
        history.record(summary("first"))
        history.record(summary("second"))
        assertEquals(listOf("first", "second"), history.entries().map { it.id })
        assertEquals("second", history.latest()?.id)
        assertEquals(2, history.size)
        assertFalse(history.isEmpty())
    }

    @Test fun ignoresDuplicateIds() {
        val history = SessionHistory()
        assertTrue(history.record(summary("same", prompts = 1)))
        assertFalse(history.record(summary("same", prompts = 9)))
        assertEquals(1, history.size)
        assertEquals(1, history.totals().promptsUsed)
    }

    @Test fun dropsOldestEntriesBeyondTheBound() {
        val history = SessionHistory(maxEntries = 2)
        history.record(summary("one"))
        history.record(summary("two"))
        history.record(summary("three"))
        assertEquals(listOf("two", "three"), history.entries().map { it.id })
    }

    @Test fun totalsAggregateEveryStoredSession() {
        val history = SessionHistory()
        history.record(
            summary("a", mode = PlayMode.REHABILITATION, start = 0L, end = 2_000L,
                prompts = 3, confirmed = 2, skipped = 1, uncertain = 1, moves = 3,
                completed = 2, cancelled = 1)
        )
        history.record(
            summary("b", start = 10_000L, end = 11_500L, moves = 4, completed = 4, cancelled = 0)
        )

        val totals = history.totals()
        assertEquals(2, totals.sessions)
        assertEquals(3, totals.promptsUsed)
        assertEquals(2, totals.confirmedPracticeCues)
        assertEquals(1, totals.skippedPracticeCues)
        assertEquals(1, totals.uncertainPracticeCues)
        assertEquals(7, totals.approvedMoves)
        assertEquals(6, totals.completedMoves)
        assertEquals(1, totals.cancelledMoves)
        assertEquals(3_500L, totals.totalDurationMillis)
    }

    @Test fun recentReturnsNewestFirstAndCapped() {
        val history = SessionHistory()
        history.record(summary("one"))
        history.record(summary("two"))
        history.record(summary("three"))
        assertEquals(listOf("three", "two", "one"), history.recent(3).map { it.id })
        assertEquals(listOf("three", "two"), history.recent(2).map { it.id })
        assertEquals(listOf("three", "two", "one"), history.recent(10).map { it.id })
        assertTrue(SessionHistory().recent().isEmpty())
        try {
            history.recent(0)
            fail("expected an IllegalArgumentException")
        } catch (expected: IllegalArgumentException) {
            // Expected.
        }
    }

    @Test fun clearEmptiesHistoryAndTotals() {
        val history = SessionHistory()
        history.record(summary("a", prompts = 5, moves = 5))
        history.clear()
        assertTrue(history.isEmpty())
        assertEquals(0, history.totals().sessions)
        assertEquals(0, history.totals().promptsUsed)
        assertNull(history.latest())
    }

    @Test fun exportAndLoadRoundTripRestoresEverySession() {
        val history = SessionHistory()
        history.record(summary("a", mode = PlayMode.REHABILITATION, prompts = 2, moves = 2, completed = 1, cancelled = 1))
        history.record(summary("b", uncertain = 1, moves = 1, completed = 1))

        val restored = SessionHistory()
        assertEquals(2, restored.loadJson(history.exportJson(exportedAtMillis = 7L)))
        assertEquals(history.entries(), restored.entries())
    }

    @Test fun loadingReplacesPreviousContents() {
        val history = SessionHistory()
        history.record(summary("old"))

        history.loadJson(SessionHistory().apply { record(summary("new")) }.exportJson())

        assertEquals(listOf("new"), history.entries().map { it.id })
    }

    @Test fun recordAllCountsOnlyNewlyStoredSessions() {
        val history = SessionHistory()
        val batch = listOf(summary("a"), summary("b"), summary("a"))
        assertEquals(2, history.recordAll(batch))
        assertEquals(2, history.size)
    }

    @Test fun rejectsNonPositiveBound() {
        try {
            SessionHistory(maxEntries = 0)
            fail("expected an IllegalArgumentException")
        } catch (expected: IllegalArgumentException) {
            // Expected.
        }
    }
}
