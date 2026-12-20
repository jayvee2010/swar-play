package com.swarplay.adaptive

import com.swarplay.access.*
import com.swarplay.core.*
import com.swarplay.mediapipe.Game2048Board
import com.swarplay.practice.*
import org.junit.Assert.*
import org.junit.Test

class MergedActivitiesTest {
    private val approved = AccessSetting(Route.TOUCH,3400)

    @Test fun everyHomeDestinationUsesTheSameApprovedTiming() {
        assertEquals(5,ActivityKind.entries.size)
        assertEquals(1,ActivityKind.entries.count { it.task == null })
        for (activity in ActivityKind.entries) {
            val plan = ControlPlan(activity,approved)
            assertEquals(3400L,plan.scanMs)
            assertEquals(0L,ControlPlan(activity,AccessSetting(Route.DIRECT,0)).scanMs)
        }
    }

    @Test fun overlayImportPreservesConfirmationAndOrder() {
        val previous = SingleSwitchSettings(source=SwitchSource.HEAD,confirmation=true,firstDirection=GameAction.DOWN)
        val imported = ControlPlan(ActivityKind.FREE,approved).forOverlay(previous)
        assertTrue(imported.enabled)
        assertEquals(SwitchSource.TOUCH,imported.source)
        assertEquals(3400L,imported.intervalMillis)
        assertEquals(GameAction.DOWN,imported.directionOrder().first())
        assertTrue(imported.confirmation)
        assertFalse(ControlPlan(ActivityKind.FREE,AccessSetting(Route.DIRECT,0)).forOverlay(imported).enabled)
    }

    @Test fun practiceCannotReuseACollidingControl() {
        for ((activity,source) in listOf(ActivityKind.HAND to Route.HAND,ActivityKind.HEAD to Route.HEAD,
            ActivityKind.HEAD to Route.EYEBROW,ActivityKind.WORDS to Route.HUM)) {
            assertThrows(IllegalArgumentException::class.java) { ControlPlan(activity,AccessSetting(source,1600)) }
        }
    }

    @Test fun freePlayRequiresNoPlanOrCamera() {
        val session = SessionController()
        session.start(PlayMode.ACCESSIBILITY)
        session.endPractice()
        assertNull(session.activeExercise)
        assertEquals(4,BoardChoice.available(session.state).count { it.move != null })
        assertTrue(session.choose(GameAction.LEFT))
        assertEquals(GameAction.LEFT,session.accessibleMove())
        assertNull(session.accessibleMove())
        assertEquals(0,session.promptsUsed)
    }

    @Test fun cameraActivityUsesTheSameMoveBeforeAndAfterTheCap() {
        for (kind in listOf(ActivityKind.HAND,ActivityKind.HEAD)) {
            val session = SessionController()
            session.start(PlayMode.REHABILITATION,RehabPlan(kind.task!!,1,0,0))
            val board = Game2048Board(cells=Game2048Board.deterministicDemoBoard())
            val chosen = GameAction.entries.first { board.canMove(it) }
            assertTrue(session.choose(chosen))
            assertTrue(BoardChoice.SKIP in BoardChoice.available(session.state))
            assertTrue(BoardChoice.available(session.state).none { it.move != null })
            val move = session.confirm(RecognitionStatus.DETECTED)!!
            assertEquals(chosen,move)
            assertEquals(1,board.move(move).moves)
            assertNull(session.confirm(RecognitionStatus.DETECTED))
            assertTrue(session.reportGestureCompleted())
            assertEquals(SessionController.State.FREE_PLAY,session.state)
            assertTrue(session.choose(chosen))
            assertEquals(chosen,session.accessibleMove())
            assertEquals(1,session.promptsUsed)
        }
    }

    @Test fun wordAndRecallKeepOpaqueRopeIntent() {
        for (kind in listOf(ActivityKind.WORDS,ActivityKind.RECALL)) {
            val turn = PracticeTurn(RopeOpening.pair,kind.task) { _,_ -> true }
            turn.arm()
            turn.choose("CUT_RIGHT")
            if (kind == ActivityKind.WORDS) turn.tried() else {
                turn.hideLegend(turn.revision)
                turn.answer(com.swarplay.practice.Symbol.APPLE)
                assertNull(turn.take(turn.revision,true))
                turn.hint()
                turn.hideLegend(turn.revision)
                turn.answer(com.swarplay.practice.Symbol.SUN)
            }
            assertEquals("CUT_RIGHT",turn.take(turn.revision,true))
            turn.finish(turn.revision,"success")
            assertNull(turn.remaining)
            turn.arm()
            turn.choose("CUT_LEFT")
            assertEquals(Stage.CONFIRM,turn.stage)
        }
    }
}
