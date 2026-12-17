package com.swarplay.core

import org.junit.Assert.*
import org.junit.Test

class RecallExerciseTest {
    @Test fun cannotAnswerEarly() {
        var time = 1000L
        val task = RecallExercise({ time }, 3000L)
        task.start(GameAction.LEFT)
        assertFalse(task.answer(GameAction.LEFT))
        assertEquals(RecallExercise.Phase.MEMORISE, task.phase)
        time = 4000
        assertTrue(task.isAnswerReady())
        assertTrue(task.answer(GameAction.LEFT))
        assertEquals(RecallExercise.Phase.CORRECT, task.phase)
        assertFalse(task.answer(GameAction.LEFT))
    }

    @Test fun incorrectGuessDoesNotPass() {
        var time = 0L
        val task = RecallExercise({ time }, 2000L)
        task.start(GameAction.UP)
        time = 2000
        assertFalse(task.answer(GameAction.DOWN))
        assertEquals(RecallExercise.Phase.INCORRECT, task.phase)
    }

    @Test fun cancelClearsPrompt() {
        val task = RecallExercise(revealDelayMillis = 0)
        task.start(GameAction.RIGHT)
        task.reset()
        assertFalse(task.answer(GameAction.RIGHT))
        assertEquals(RecallExercise.Phase.IDLE, task.phase)
    }
}
