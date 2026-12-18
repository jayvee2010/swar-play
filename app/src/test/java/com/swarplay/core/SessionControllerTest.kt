package com.swarplay.core

import org.junit.Assert.*
import org.junit.Test

class SessionControllerTest {
    @Test fun accessibilityHasNoPracticeGate() {
        val c = SessionController()
        c.start(PlayMode.ACCESSIBILITY)
        assertTrue(c.choose(GameAction.LEFT))
        assertEquals(GameAction.LEFT, c.accessibleMove())
        assertEquals(0, c.promptsUsed)
        assertEquals(SessionController.State.READY, c.state)
    }

    @Test fun uncertainCueCannotTriggerMove() {
        val c = SessionController()
        c.start(PlayMode.REHABILITATION, RehabPlan(Cue.HAND_OPEN, 2, 0, 0))
        assertTrue(c.choose(GameAction.UP))
        assertNull(c.confirm(RecognitionStatus.UNCERTAIN))
        assertEquals(0, c.approvedMoves)
        assertEquals(GameAction.UP, c.skipAndMove())
        assertEquals(1, c.promptsUsed)
    }

    @Test fun freePlayFollowsLimit() {
        val c = SessionController()
        c.start(PlayMode.REHABILITATION, RehabPlan(Cue.WORD, 1, 0, 0))
        assertTrue(c.choose(GameAction.RIGHT))
        assertEquals(GameAction.RIGHT, c.confirm(RecognitionStatus.DETECTED))
        assertEquals(SessionController.State.FREE_PLAY, c.state)
        assertTrue(c.choose(GameAction.LEFT))
        assertEquals(GameAction.LEFT, c.accessibleMove())
        assertEquals(1, c.promptsUsed)
    }

    @Test fun restBlocksUntilElapsed() {
        var now = 10_000L
        val c = SessionController { now }
        c.start(PlayMode.REHABILITATION, RehabPlan(Cue.HAND_OPEN, 3, 1, 10))
        c.choose(GameAction.LEFT)
        assertEquals(GameAction.LEFT, c.skipAndMove())
        assertEquals(SessionController.State.RESTING, c.state)
        assertFalse(c.choose(GameAction.RIGHT))
        now += 10_001L
        assertTrue(c.choose(GameAction.RIGHT))
    }

    @Test fun stopAndPausePreventActions() {
        val c = SessionController()
        c.start(PlayMode.ACCESSIBILITY)
        c.choose(GameAction.DOWN)
        c.pause()
        assertNull(c.accessibleMove())
        c.resume()
        assertNull(c.accessibleMove()) // Previously pending action was cleared.
        c.stop()
        assertFalse(c.choose(GameAction.UP))
        assertNull(c.confirm(RecognitionStatus.DETECTED))
    }

    @Test fun countsConfirmedSkippedAndUncertainWithoutCountingAsClinicalOutcomes() {
        val c = SessionController()
        c.start(PlayMode.REHABILITATION, RehabPlan(Cue.RECALL, 3, 0, 0))
        assertTrue(c.choose(GameAction.LEFT))
        assertNull(c.confirm(RecognitionStatus.UNCERTAIN))
        assertEquals(1, c.promptsUsed)
        assertEquals(1, c.uncertainPracticeCues)
        assertEquals(GameAction.LEFT, c.confirm(RecognitionStatus.DETECTED))
        assertEquals(1, c.confirmedPracticeCues)
        assertTrue(c.choose(GameAction.DOWN))
        assertEquals(GameAction.DOWN, c.skipAndMove())
        assertEquals(1, c.skippedPracticeCues)
        assertEquals(2, c.approvedMoves)
        c.stop()
        assertEquals(2, c.promptsUsed)
    }

    @Test fun reconcilesGestureOutcomesAgainstApprovals() {
        val c = SessionController()
        c.start(PlayMode.ACCESSIBILITY)
        assertFalse(c.reportGestureCompleted()) // nothing approved yet
        assertFalse(c.reportGestureCancelled())
        assertEquals(0, c.completedMoves)
        assertEquals(0, c.cancelledMoves)

        c.choose(GameAction.LEFT)
        assertEquals(GameAction.LEFT, c.accessibleMove())
        assertEquals(1, c.approvedMoves)
        assertEquals(1, c.pendingGestureOutcomes)
        assertTrue(c.reportGestureCompleted())
        assertEquals(1, c.completedMoves)
        assertEquals(0, c.cancelledMoves)
        assertEquals(0, c.pendingGestureOutcomes)
        assertFalse(c.reportGestureCompleted()) // each approval has at most one outcome
        assertFalse(c.reportGestureCancelled())

        c.choose(GameAction.RIGHT)
        assertEquals(GameAction.RIGHT, c.accessibleMove())
        assertTrue(c.reportGestureCancelled())
        assertEquals(1, c.cancelledMoves)
        assertEquals(1, c.completedMoves)
        assertEquals(2, c.approvedMoves)
        assertFalse(c.reportGestureCompleted())
    }

    @Test fun rehabilitationConfirmationsAlsoReconcile() {
        val c = SessionController()
        c.start(PlayMode.REHABILITATION, RehabPlan(Cue.HAND_OPEN, 2, 0, 0))
        c.choose(GameAction.LEFT)
        assertEquals(GameAction.LEFT, c.confirm(RecognitionStatus.DETECTED))
        assertEquals(1, c.approvedMoves)
        assertTrue(c.reportGestureCompleted())
        assertFalse(c.reportGestureCompleted())
        assertEquals(1, c.completedMoves)
        assertEquals(0, c.cancelledMoves)
    }

    @Test fun startResetsGestureOutcomeCountersSoStaleCallbacksCannotLeak() {
        val c = SessionController()
        c.start(PlayMode.ACCESSIBILITY)
        c.choose(GameAction.UP)
        c.accessibleMove()
        c.reportGestureCancelled()
        assertEquals(1, c.cancelledMoves)
        c.start(PlayMode.ACCESSIBILITY)
        assertEquals(0, c.completedMoves)
        assertEquals(0, c.cancelledMoves)
        assertEquals(0, c.approvedMoves)
        assertFalse(c.reportGestureCompleted()) // a callback from the old session is ignored
        assertFalse(c.reportGestureCancelled())
    }

    @Test fun startedAtIsStampedOnStartAndSurvivesStopForSummarySaving() {
        var now = 4_000L
        val c = SessionController { now }
        assertNull(c.startedAtMillis)
        c.start(PlayMode.ACCESSIBILITY)
        assertEquals(4_000L, c.startedAtMillis)
        now = 6_500L
        c.choose(GameAction.LEFT)
        c.accessibleMove()
        c.stop()
        assertEquals(4_000L, c.startedAtMillis)
        c.start(PlayMode.ACCESSIBILITY)
        assertEquals(6_500L, c.startedAtMillis)
    }
}
