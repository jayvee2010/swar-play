package com.swarplay.access

import com.swarplay.core.GameAction
import org.junit.Assert.*
import org.junit.Test

class SingleSwitchScannerTest {
    @Test fun onePressSelectsExactlyOneMoveAndMustRelease() {
        var time = 0L
        val s = SingleSwitchScanner({time},1000)
        s.start()
        assertEquals(SingleSwitchScanner.Choice.LEFT,s.highlighted)
        assertEquals(SingleSwitchScanner.Effect.SelectDirection(GameAction.LEFT),s.press())
        repeat(4) { assertNull(s.press()) }
        time += 5000
        assertFalse(s.tick())
        assertEquals(SingleSwitchScanner.Page.WAITING,s.page)
        s.dispatchFinished()
        assertEquals(SingleSwitchScanner.Page.DIRECTIONS,s.page)
        assertNull(s.press())
        s.release()
        time += 131
        assertNull(s.press()) // selects and advances to waiting, but returns selection
    }

    @Test fun scannerCyclesInUserSpecifiedOrderAndDoesNotSkipFrames() {
        var time=0L
        val s=SingleSwitchScanner({time},1000,directionOrder=listOf(
            GameAction.UP,GameAction.RIGHT,GameAction.DOWN,GameAction.LEFT
        ))
        s.start()
        assertEquals(SingleSwitchScanner.Choice.UP,s.highlighted)
        time=3400
        assertTrue(s.tick())
        assertEquals(SingleSwitchScanner.Choice.RIGHT,s.highlighted)
        assertFalse(s.tick())
        time=4400
        assertTrue(s.tick())
        assertEquals(SingleSwitchScanner.Choice.DOWN,s.highlighted)
    }

    @Test fun optionsPauseAndStopReachableFromSameSwitch() {
        var time=0L
        val s=SingleSwitchScanner({time},1000)
        s.start()
        repeat(4) { time+=1000; s.tick() }
        assertEquals(SingleSwitchScanner.Choice.OPTIONS,s.highlighted)
        assertNull(s.press())
        assertEquals(SingleSwitchScanner.Page.OPTIONS,s.page)
        s.release()
        time+=1000
        assertEquals(SingleSwitchScanner.Effect.Pause,s.press())
        assertEquals(SingleSwitchScanner.Page.PAUSED,s.page)
        s.release()
        time+=1000
        assertEquals(SingleSwitchScanner.Effect.Resume,s.press())
        assertEquals(SingleSwitchScanner.Page.DIRECTIONS,s.page)
        s.release()
        time+=5000
        repeat(4) { s.tick() }
    }

    @Test fun practiceFallbackNeverPicksNewGameDirection() {
        var time=0L
        val s=SingleSwitchScanner({time},1000)
        s.start()
        assertEquals(SingleSwitchScanner.Effect.SelectDirection(GameAction.LEFT),s.press())
        s.release()
        s.awaitPractice()
        time+=1000
        assertEquals(SingleSwitchScanner.Choice.PLAY_MOVE,s.highlighted)
        assertEquals(SingleSwitchScanner.Effect.CommitDirection(GameAction.LEFT),s.press())
        assertEquals(SingleSwitchScanner.Page.WAITING,s.page)
        s.release()
        s.dispatchFinished()
        assertNull(s.pendingDirection)
    }

    @Test fun cancelAndStopLeaveNoQueuedMove() {
        var time=0L
        val s=SingleSwitchScanner({time},1000)
        s.start()
        s.press()
        s.release()
        s.awaitPractice()
        time+=1000
        assertNull(s.tick()) // after awaitPractice no time elapsed at this clock
        time+=1000
        assertTrue(s.tick())
        assertEquals(SingleSwitchScanner.Choice.CANCEL_MOVE,s.highlighted)
        assertSame(SingleSwitchScanner.Effect.CancelMove,s.press())
        assertNull(s.pendingDirection)
        s.stop()
        assertNull(s.press())
    }

    @Test fun configurableConfirmationPreventsImmediateDispatch() {
        var time=0L
        val s=SingleSwitchScanner({time},1000,confirmationEnabled=true)
        s.start()
        assertNull(s.press())
        assertEquals(SingleSwitchScanner.Page.CONFIRM,s.page)
        s.release()
        time+=150
        assertEquals(SingleSwitchScanner.Effect.CommitDirection(GameAction.LEFT),s.press())
    }

    @Test fun scanSpeedBoundedAndValidatesOrder() {
        assertThrows(IllegalArgumentException::class.java) {
            SingleSwitchScanner(directionOrder=listOf(GameAction.LEFT,GameAction.LEFT,GameAction.UP,GameAction.DOWN))
        }
        assertThrows(IllegalArgumentException::class.java) {
            SingleSwitchScanner(initialIntervalMillis=200)
        }
    }

    @Test fun inputRouterAllowsOnlyChosenSourceOrBackupAndRequiresRelease() {
        val r=SwitchInputRouter(SwitchSource.EYEBROW)
        assertFalse(r.press(SwitchSource.HUM))
        assertTrue(r.press(SwitchSource.EYEBROW))
        assertFalse(r.press(SwitchSource.EYEBROW))
        assertFalse(r.release(SwitchSource.HUM))
        assertTrue(r.release(SwitchSource.EYEBROW))
        assertTrue(r.press(SwitchSource.TOUCH))
        r.reset()
        assertTrue(r.press(SwitchSource.EYEBROW))
    }
}
