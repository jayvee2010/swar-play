package com.swarplay.adaptive

import com.swarplay.core.Cue
import kotlin.math.ceil
import kotlin.math.pow

/** These are access routes. Practice answers and game actions are deliberately absent. */
enum class Route(val label: String) {
    DIRECT("Direct touch"), TOUCH("One-button scan"), EXTERNAL_SWITCH("External switch"),
    HEAD("Head switch"), HAND("Hand switch"), EYEBROW("Brow switch"), HUM("Hum switch");

    fun independentOf(task: Cue?): Boolean = when (task) {
        Cue.HEAD_LEFT, Cue.HEAD_RIGHT -> this != HEAD && this != EYEBROW
        Cue.HAND_OPEN -> this != HAND
        Cue.WORD -> this != HUM
        else -> true
    }
}
enum class Effort { EASY, MANAGEABLE, TIRING }
enum class Result { HIT, MISS, EARLY, WRONG }

data class Trial(val result: Result, val responseMs: Long = 0) {
    init {
        require(if (result == Result.HIT) responseMs in 1..15000 else responseMs == 0L)
    }
}
data class Block(val trials: List<Trial>, val effort: Effort) {
    init { require(trials.size == 3) }
}
data class AccessSetting(val route: Route, val intervalMs: Long) {
    init {
        require(if (route == Route.DIRECT) intervalMs == 0L else intervalMs in 600..5000)
    }
}

data class Estimate(
    val route: Route, val n: Int, val hits: Int, val unintended: Int,
    val effort: Effort, val successMean: Double, val accidentMean: Double,
    val typicalMs: Long, val suggested: AccessSetting?, val reason: String
)

/**
 * Sliding, recency-discounted beta-Bernoulli models. One observation per
 * labelled trial. A no-response is a miss, never an accidental activation.
 * Priors and thresholds are engineering defaults, not clinical cutoffs.
 */
object AccessLearner {
    const val HISTORY = 6
    fun estimate(route: Route, history: List<Block>): Estimate? {
        val blocks = history.takeLast(HISTORY)
        val last = blocks.lastOrNull() ?: return null
        val trials = blocks.flatMap { it.trials }
        val times = trials.filter { it.result == Result.HIT }.map { it.responseMs }.sorted()
        var mass = 0.0
        var success = 0.0
        var falseMoves = 0.0
        var accidental = 0
        for ((age, block) in blocks.asReversed().withIndex()) {
            val weight = .75.pow(age)
            for (trial in block.trials) {
                mass += weight
                when (trial.result) {
                    Result.HIT -> success += weight
                    Result.EARLY, Result.WRONG -> { falseMoves += weight; accidental++ }
                    Result.MISS -> Unit
                }
            }
        }
        val recent = last.trials.filter { it.result == Result.HIT }
        val slowest = recent.maxOfOrNull { it.responseMs } ?: 0
        val interval = if (route == Route.DIRECT) 0L else
            (ceil((slowest * 1.2 + 150) / 100).toLong() * 100).coerceAtLeast(600)
        val reason = when {
            last.effort == Effort.TIRING -> "Marked tiring. Rest or try a different control."
            last.trials.any { it.result == Result.EARLY || it.result == Result.WRONG } ->
                "Unintended selection in the last test. Try another control or test again."
            recent.size < 2 -> "Need two deliberate hits in the latest test."
            interval > 5000 -> "The response needs more than the scanner’s 5 second range."
            else -> ""
        }
        return Estimate(route,trials.size,times.size,accidental,last.effort,
            (1 + success)/(2 + mass), (1 + falseMoves)/(2 + mass),
            times.getOrNull(times.size/2) ?: 0,
            if (reason.isEmpty()) AccessSetting(route,interval) else null, reason)
    }

    /** Only the host knows which routes are installed, permitted and tested together. */
    fun recommend(history: Map<Route,List<Block>>, available: Set<Route>, task: Cue? = null): Estimate? =
        available.filter { it.independentOf(task) }
            .mapNotNull { estimate(it,history[it].orEmpty()) }
            .filter { it.suggested != null }
            .minWithOrNull(compareBy<Estimate> { it.effort }
                .thenBy { it.accidentMean }.thenByDescending { it.successMean }
                .thenBy { it.typicalMs }.thenBy { it.route.ordinal })
}

/** Snapshot on down, commit once on release. The highlighted target freezes while held. */
class Probe(private val route: Route, val target: Int) {
    init { require(target in 0..1) }
    private var shownAt: Long? = null
    fun show(now: Long) {
        if (!held && result == null && shownAt == null) shownAt = now
    }
    private var pending: Trial? = null
    var result: Trial? = null
        private set
    val held get() = pending != null
    private fun elapsed(now: Long) = shownAt?.let { now-it } ?: -1L
    fun press(index: Int, now: Long) {
        if (held || result != null) return
        val t = elapsed(now)
        pending = when {
            t < 100 -> Trial(Result.EARLY)
            t > 5000 -> Trial(Result.MISS)
            route == Route.DIRECT && target != index -> Trial(Result.WRONG)
            else -> Trial(Result.HIT,t)
        }
    }
    fun release(): Trial? {
        if (result != null) return null
        val trial = pending ?: return null
        pending = null
        result = trial
        return trial
    }
    fun timeout(now: Long): Trial? {
        if (elapsed(now) <= 5000 || held || result != null) return null
        return Trial(Result.MISS).also { result = it }
    }
}

/** Small versioned, bounded format. Unknown or broken data never enables a control. */
object AccessCodec {
    fun encode(blocks: List<Block>) = blocks.takeLast(AccessLearner.HISTORY).joinToString("|") { block ->
        block.effort.name + "," + block.trials.joinToString(",") { "${it.result.name}:${it.responseMs}" }
    }
    fun decode(raw: String): List<Block> = runCatching {
        require(raw.length in 1..1024)
        raw.split('|').takeLast(AccessLearner.HISTORY).map { row ->
            val fields = row.split(',')
            Block(fields.drop(1).map {
                val parts = it.split(':')
                require(parts.size == 2)
                Trial(Result.valueOf(parts.first()),parts.last().toLong())
            },Effort.valueOf(fields.first()))
        }
    }.getOrDefault(emptyList())
}
