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
}
