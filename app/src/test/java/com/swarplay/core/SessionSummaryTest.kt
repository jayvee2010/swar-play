package com.swarplay.core

import org.junit.Assert.*
import org.junit.Test

class SessionSummaryTest {
    @Test fun durationIsEndMinusStart() {
        val summary = SessionSummary(
            id = "a", mode = PlayMode.ACCESSIBILITY,
            startedAtMillis = 1_000L, endedAtMillis = 4_500L,
            promptsUsed = 0, confirmedPracticeCues = 0,
            skippedPracticeCues = 0, uncertainPracticeCues = 0, approvedMoves = 6
        )
        assertEquals(3_500L, summary.durationMillis)
    }

    @Test fun fromSnapshotsControllerCountersAfterStop() {
        var now = 5_000L
        val session = SessionController { now }
        session.start(PlayMode.REHABILITATION, RehabPlan(Cue.RECALL, 3, 0, 0))
        session.choose(GameAction.LEFT)
        assertNull(session.confirm(RecognitionStatus.UNCERTAIN))
        // An uncertain cue leaves the same prompt pending; it must be resolved before the next one.
        assertEquals(GameAction.LEFT, session.confirm(RecognitionStatus.DETECTED))
        assertTrue(session.reportGestureCompleted())
        session.choose(GameAction.UP)
        assertEquals(GameAction.UP, session.skipAndMove())
        assertTrue(session.reportGestureCancelled())
        now = 9_000L
        session.stop()

        val summary = SessionSummary.from(session, endedAtMillis = now, id = "fixed-id")
        assertEquals("fixed-id", summary.id)
        assertEquals(PlayMode.REHABILITATION, summary.mode)
        assertEquals(5_000L, summary.startedAtMillis)
        assertEquals(9_000L, summary.endedAtMillis)
        assertEquals(2, summary.promptsUsed)
        assertEquals(1, summary.confirmedPracticeCues)
        assertEquals(1, summary.skippedPracticeCues)
        assertEquals(1, summary.uncertainPracticeCues)
        assertEquals(2, summary.approvedMoves)
        assertEquals(1, summary.completedMoves)
        assertEquals(1, summary.cancelledMoves)
    }

    @Test fun rejectsOutcomeCountersExceedingApprovedMoves() {
        assertThrows {
            SessionSummary(
                id = "a", mode = PlayMode.ACCESSIBILITY,
                startedAtMillis = 0L, endedAtMillis = 0L,
                promptsUsed = 0, confirmedPracticeCues = 0,
                skippedPracticeCues = 0, uncertainPracticeCues = 0, approvedMoves = 2,
                completedMoves = 2, cancelledMoves = 1
            )
        }
    }

    @Test fun rejectsNegativeOutcomeCounters() {
        assertThrows {
            SessionSummary(
                id = "a", mode = PlayMode.ACCESSIBILITY,
                startedAtMillis = 0L, endedAtMillis = 0L,
                promptsUsed = 0, confirmedPracticeCues = 0,
                skippedPracticeCues = 0, uncertainPracticeCues = 0, approvedMoves = 2,
                completedMoves = -1, cancelledMoves = 0
            )
        }
        assertThrows {
            SessionSummary(
                id = "a", mode = PlayMode.ACCESSIBILITY,
                startedAtMillis = 0L, endedAtMillis = 0L,
                promptsUsed = 0, confirmedPracticeCues = 0,
                skippedPracticeCues = 0, uncertainPracticeCues = 0, approvedMoves = 2,
                completedMoves = 0, cancelledMoves = -1
            )
        }
    }

    @Test fun rejectsEndBeforeStart() {
        assertThrows {
            SessionSummary(
                id = "a", mode = PlayMode.ACCESSIBILITY,
                startedAtMillis = 10L, endedAtMillis = 9L,
                promptsUsed = 0, confirmedPracticeCues = 0,
                skippedPracticeCues = 0, uncertainPracticeCues = 0, approvedMoves = 0
            )
        }
    }

    @Test fun rejectsNegativeCounters() {
        assertThrows {
            SessionSummary(
                id = "a", mode = PlayMode.ACCESSIBILITY,
                startedAtMillis = 0L, endedAtMillis = 0L,
                promptsUsed = -1, confirmedPracticeCues = 0,
                skippedPracticeCues = 0, uncertainPracticeCues = 0, approvedMoves = 0
            )
        }
    }

    @Test fun rejectsBlankId() {
        assertThrows {
            SessionSummary(
                id = "  ", mode = PlayMode.ACCESSIBILITY,
                startedAtMillis = 0L, endedAtMillis = 0L,
                promptsUsed = 0, confirmedPracticeCues = 0,
                skippedPracticeCues = 0, uncertainPracticeCues = 0, approvedMoves = 0
            )
        }
    }

    private fun assertThrows(block: () -> Unit) {
        try {
            block()
            fail("expected an IllegalArgumentException")
        } catch (expected: IllegalArgumentException) {
            // Expected.
        }
    }
}
