package com.swarplay.mediapipe

import com.swarplay.core.Cue
import com.swarplay.core.GameAction
import com.swarplay.core.PlayMode
import com.swarplay.core.RecognitionStatus
import com.swarplay.core.RehabPlan
import com.swarplay.core.SessionController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

class Game2048AndEndToEndTest {

    private fun yawFrame(ts: Long, yawDeg: Float): FaceDetectionFrame {
        val rad = Math.toRadians(yawDeg.toDouble())
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        return FaceDetectionFrame(ts, 1, floatArrayOf(c, 0f, -s, 0f, 0f, 1f, 0f, 0f, s, 0f, c, 0f, 0f, 0f, 0f, 1f))
    }

    @Test
    fun `2048 board merges deterministic row left and increments score`() {
        val initial = Game2048Board(cells = Game2048Board.deterministicDemoBoard())
        val next = initial.move(GameAction.LEFT, Random(42))
        assertEquals(4, next.valueAt(0, 0))
        assertEquals(4, next.score)
        assertEquals(1, next.moves)
        assertEquals(GameAction.LEFT, next.lastAction)
    }

    @Test
    fun `end to end head movement right cue confirms player chosen LEFT move exactly once`() {
        var now = 1000L
        val session = SessionController(clockMillis = { now })
        session.start(PlayMode.REHABILITATION, RehabPlan(Cue.HEAD_RIGHT, promptLimit = 1, restEvery = 0, restSeconds = 0))
        var board = Game2048Board(cells = Game2048Board.deterministicDemoBoard())

        // Player chooses LEFT independently
        assertTrue(session.choose(GameAction.LEFT))
        assertEquals(SessionController.State.AWAITING_CUE, session.state)

        // Head calibration & RIGHT-side orientation cue
        val analyzer = HeadPoseAnalyzer(smoothingAlpha = 1f)
        val profile = HeadCalibrationProfile.build(0f, 0f, listOf(-1f, 1f), listOf(-18f), listOf(18f))
        val detector = HeadOrientationDetector(profile).apply { presentCue(HeadCueSide.RIGHT) }

        detector.process(analyzer.analyze(yawFrame(1000L, 22f)))
        val detected = detector.process(analyzer.analyze(yawFrame(1200L, 22f)))
        assertTrue(detected is DetectorEvent.MovementDetected)

        val confirmed = session.confirm(RecognitionStatus.DETECTED)
        assertEquals(GameAction.LEFT, confirmed)
        board = board.move(confirmed!!, Random(7))
        session.reportGestureCompleted()

        assertEquals(4, board.valueAt(0, 0))
        assertEquals(1, board.moves)
        assertEquals(1, session.completedMoves)
        assertEquals(1, session.confirmedPracticeCues)
        // After promptLimit=1, session transitions seamlessly to FREE_PLAY
        assertEquals(SessionController.State.FREE_PLAY, session.state)

        // Sustained head turn must NOT produce a second move
        assertEquals(null, detector.process(analyzer.analyze(yawFrame(1400L, 22f))))
        assertEquals(1, board.moves)
    }

    @Test
    fun `manual fallback records skipped cue and moves chosen direction once`() {
        val session = SessionController(clockMillis = { 2000L })
        session.start(PlayMode.REHABILITATION, RehabPlan(Cue.HAND_OPEN, promptLimit = 2, restEvery = 0, restSeconds = 0))
        var board = Game2048Board(cells = Game2048Board.deterministicDemoBoard())

        assertTrue(session.choose(GameAction.LEFT))
        val moved = session.skipAndMove()
        assertEquals(GameAction.LEFT, moved)
        board = board.move(moved!!, Random(9))
        session.reportGestureCompleted()

        assertEquals(0, session.confirmedPracticeCues)
        assertEquals(1, session.skippedPracticeCues)
        assertEquals(1, board.moves)
    }
}
