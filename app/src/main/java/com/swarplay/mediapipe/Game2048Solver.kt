package com.swarplay.mediapipe

import com.swarplay.core.GameAction

/**
 * Offline, zero-cost expectimax solver for the built-in 4x4 2048 board.
 * Used only when the player explicitly enables "Auto-pick best move" in Hand/Head practice.
 */
object Game2048Solver {
    // Classic snake weight layout favoring largest tiles tucked in the top-left corner.
    private val SNAKE_WEIGHTS = doubleArrayOf(
        32768.0, 16384.0, 8192.0, 4096.0,
        256.0, 512.0, 1024.0, 2048.0,
        128.0, 64.0, 32.0, 16.0,
        1.0, 2.0, 4.0, 8.0
    )

    fun bestMove(board: Game2048Board): GameAction? {
        var bestAction: GameAction? = null
        var bestScore = Double.NEGATIVE_INFINITY
        for (action in GameAction.entries) {
            val (slid, gained) = board.applySlideOnly(action)
            if (slid == board.cells) continue
            val value = gained * 2.0 + expectValue(slid, depth = 1)
            if (value > bestScore) {
                bestScore = value
                bestAction = action
            }
        }
        return bestAction
    }

    private fun expectValue(cells: List<Int>, depth: Int): Double {
        if (depth <= 0) return evaluate(cells)
        val empties = cells.indices.filter { cells[it] == 0 }
        if (empties.isEmpty()) return evaluate(cells)
        // Cap sampled empty cells so every move stays responsive (<5 ms) even under ARM translation.
        val sample = if (empties.size <= 6) empties else {
            List(6) { k -> empties[k * (empties.size - 1) / 5] }
        }
        val mutable = cells.toMutableList()
        var total = 0.0
        for (idx in sample) {
            mutable[idx] = 2
            total += 0.9 * maxPlayerValue(Game2048Board(mutable.toList()), depth - 1)
            mutable[idx] = 4
            total += 0.1 * maxPlayerValue(Game2048Board(mutable.toList()), depth - 1)
            mutable[idx] = 0
        }
        return total / sample.size
    }

    private fun maxPlayerValue(board: Game2048Board, depth: Int): Double {
        var best = Double.NEGATIVE_INFINITY
        for (action in GameAction.entries) {
            val (slid, gained) = board.applySlideOnly(action)
            if (slid == board.cells) continue
            val value = gained * 2.0 + expectValue(slid, depth)
            if (value > best) best = value
        }
        return if (best.isInfinite()) -1e12 else best
    }

    private fun evaluate(cells: List<Int>): Double {
        var weighted = 0.0
        var empty = 0
        var merges = 0
        for (i in 0 until 16) {
            val v = cells[i]
            if (v == 0) {
                empty++
                continue
            }
            weighted += v * SNAKE_WEIGHTS[i]
            val r = i / 4
            val c = i % 4
            if (c < 3 && cells[i + 1] == v) merges++
            if (r < 3 && cells[i + 4] == v) merges++
        }
        return weighted + empty * 8000.0 + merges * 1500.0
    }
}
