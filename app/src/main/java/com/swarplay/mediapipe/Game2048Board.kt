package com.swarplay.mediapipe

import com.swarplay.core.GameAction
import kotlin.random.Random

/**
 * Pure Kotlin 4x4 2048 board engine used for the in-app playable Hand & Head practice flow.
 * Ensures immediate, reliable, single-move-per-event gameplay without faking moves.
 *
 * External third-party game control continues to go through SwarAccessibilityService.
 */
data class Game2048Board(
    val cells: List<Int> = initialBoard(),
    val score: Int = 0,
    val moves: Int = 0,
    val lastAction: GameAction? = null
) {
    val size: Int = 4

    fun valueAt(row: Int, col: Int): Int = cells[row * size + col]

    fun canMove(action: GameAction): Boolean {
        val next = applySlideOnly(action).first
        return next != cells
    }

    fun move(action: GameAction, random: Random = Random.Default): Game2048Board {
        val (slid, gained) = applySlideOnly(action)
        if (slid == cells) return this
        val spawned = spawnTile(slid, random)
        return Game2048Board(
            cells = spawned,
            score = score + gained,
            moves = moves + 1,
            lastAction = action
        )
    }

    fun isGameOver(): Boolean = GameAction.entries.none { canMove(it) }

    internal fun applySlideOnly(action: GameAction): Pair<List<Int>, Int> {
        val grid = MutableList(size * size) { cells[it] }
        var gained = 0

        fun getLine(index: Int): IntArray = when (action) {
            GameAction.LEFT -> IntArray(size) { c -> grid[index * size + c] }
            GameAction.RIGHT -> IntArray(size) { c -> grid[index * size + (size - 1 - c)] }
            GameAction.UP -> IntArray(size) { r -> grid[r * size + index] }
            GameAction.DOWN -> IntArray(size) { r -> grid[(size - 1 - r) * size + index] }
        }

        fun setLine(index: Int, line: IntArray) {
            for (i in 0 until size) {
                when (action) {
                    GameAction.LEFT -> grid[index * size + i] = line[i]
                    GameAction.RIGHT -> grid[index * size + (size - 1 - i)] = line[i]
                    GameAction.UP -> grid[i * size + index] = line[i]
                    GameAction.DOWN -> grid[(size - 1 - i) * size + index] = line[i]
                }
            }
        }

        for (idx in 0 until size) {
            val nonZero = getLine(idx).filter { it != 0 }
            val merged = mutableListOf<Int>()
            var i = 0
            while (i < nonZero.size) {
                if (i + 1 < nonZero.size && nonZero[i] == nonZero[i + 1]) {
                    val v = nonZero[i] * 2
                    merged += v
                    gained += v
                    i += 2
                } else {
                    merged += nonZero[i]
                    i += 1
                }
            }
            while (merged.size < size) merged += 0
            setLine(idx, merged.toIntArray())
        }
        return grid to gained
    }

    companion object {
        fun initialBoard(random: Random = Random.Default): List<Int> {
            val empty = MutableList(16) { 0 }
            val first = spawnTile(empty, random)
            return spawnTile(first, random)
        }

        /**
         * Deterministic starter board with a guaranteed legal LEFT merge for testing/demos.
         */
        fun deterministicDemoBoard(): List<Int> = listOf(
            2, 2, 0, 0,
            4, 0, 0, 0,
            0, 0, 0, 0,
            0, 0, 0, 0
        )

        fun spawnTile(cells: List<Int>, random: Random = Random.Default): List<Int> {
            val emptyIndices = cells.indices.filter { cells[it] == 0 }
            if (emptyIndices.isEmpty()) return cells
            val pick = emptyIndices[random.nextInt(emptyIndices.size)]
            val value = if (random.nextFloat() < 0.9f) 2 else 4
            return cells.toMutableList().also { it[pick] = value }
        }
    }
}
