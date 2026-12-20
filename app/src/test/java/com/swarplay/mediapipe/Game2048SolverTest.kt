package com.swarplay.mediapipe

import com.swarplay.core.GameAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class Game2048SolverTest {

    @Test
    fun `returns null when board is game over`() {
        val stuck = Game2048Board(
            cells = listOf(
                2, 4, 2, 4,
                4, 2, 4, 2,
                2, 4, 2, 4,
                4, 2, 4, 2
            )
        )
        assertTrue(stuck.isGameOver())
        assertNull(Game2048Solver.bestMove(stuck))
    }

    @Test
    fun `chooses legal move that keeps playing cleanly`() {
        val random = Random(123)
        var board = Game2048Board(cells = Game2048Board.deterministicDemoBoard())
        repeat(20) {
            val move = Game2048Solver.bestMove(board)
            assertNotNull("Solver must pick a legal move while board is not stuck", move)
            assertTrue("Solver move must be legal: $move", board.canMove(move!!))
            board = board.move(move, random)
        }
        assertEquals(20, board.moves)
        assertTrue("Expected solver to build score over 20 moves", board.score > 0)
    }

    @Test
    fun `prefers merging high tiles into top-left corner`() {
        val board = Game2048Board(
            cells = listOf(
                64, 64, 0, 0,
                32, 0, 0, 0,
                0, 0, 0, 0,
                0, 0, 0, 0
            )
        )
        assertEquals(GameAction.LEFT, Game2048Solver.bestMove(board))
    }
}
