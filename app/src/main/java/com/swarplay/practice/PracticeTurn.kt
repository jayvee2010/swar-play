package com.swarplay.practice

import com.swarplay.core.Cue

/** A game supplies opaque identifiers. Detectors cannot supply a replacement action. */
data class Choice(val id: String, val label: String, val symbol: Symbol)
enum class Symbol { APPLE, SUN }
enum class Evidence { NONE, SIMILAR, SELF_REPORTED, SKIPPED, RECALLED, UNCERTAIN }
enum class Stage { CHECK, SELECT, WORD, LISTENING, LEARN, ANSWER, REVIEW, CONFIRM, SENDING, RESET, STOPPED }

data class TurnRecord(
    val move: String, val cue: Cue?, val evidence: Evidence = Evidence.NONE,
    val hints: Int = 0, val mismatch: Boolean = false, val unclear: Boolean = false
)

/** Main-thread only. Each instance represents one explicitly started sample session. */
class PracticeTurn(
    choices: List<Choice>,
    cue: Cue?,
    private val save: (TurnRecord, String) -> Boolean
) {
    val choices = choices.toList()
    init {
        require(cue == null || cue == Cue.WORD || cue == Cue.RECALL)
        require(choices.size in 1..2 && choices.distinctBy { it.id }.size == choices.size)
        require(choices.distinctBy { it.symbol }.size == choices.size)
    }
    var remaining = cue
        private set
    var stage = Stage.CHECK
        private set
    var record: TurnRecord? = null
        private set
    var revision = 0L
        private set
    val selected get() = choices.find { it.id == record?.move }
    private fun change(next: Stage) {
        revision++
        stage = next
    }
    fun arm() {
        if (stage == Stage.CHECK || stage == Stage.RESET) change(Stage.SELECT)
    }
    fun disarmSelection() {
        if (stage == Stage.SELECT) change(Stage.CHECK)
    }
    fun choose(id: String) {
        if (stage != Stage.SELECT || choices.none { it.id == id }) return
        val r = TurnRecord(id, remaining)
        remaining = null
        if (!save(r, "INTERRUPTED_IF_UNRESOLVED")) {
            change(Stage.STOPPED)
            return
        }
        record = r
        change(when (r.cue) {
            Cue.RECALL -> Stage.LEARN
            Cue.WORD -> Stage.WORD
            else -> Stage.CONFIRM
        })
    }
    fun hideLegend(token: Long) {
        if (revision == token && stage == Stage.LEARN) change(Stage.ANSWER)
    }
    fun answer(symbol: Symbol) {
        if (stage != Stage.ANSWER) return
        if (selected?.symbol == symbol) approve(Evidence.RECALLED)
        else {
            record = record!!.copy(mismatch = true)
            change(Stage.REVIEW)
        }
    }
    fun hint() {
        if (stage !in setOf(Stage.ANSWER, Stage.REVIEW, Stage.WORD)) return
        val r = record!!
        record = r.copy(hints = (r.hints + 1).coerceAtMost(3))
        change(if (r.cue == Cue.WORD) Stage.WORD else Stage.LEARN)
    }
    fun listen() {
        if (stage == Stage.WORD && record?.unclear == false) change(Stage.LISTENING)
    }
    fun result(token: Long, similar: Boolean) {
        if (stage != Stage.LISTENING || token != revision) return
        if (similar) approve(Evidence.SIMILAR)
        else {
            record = record!!.copy(evidence = Evidence.UNCERTAIN, unclear = true)
            change(Stage.WORD)
        }
    }
    fun tried() {
        if (stage == Stage.WORD) approve(Evidence.SELF_REPORTED)
    }
    fun skip() {
        if (stage in setOf(Stage.WORD, Stage.LISTENING, Stage.LEARN, Stage.REVIEW, Stage.ANSWER))
            approve(Evidence.SKIPPED)
    }
    private fun approve(evidence: Evidence) {
        record = record!!.copy(evidence = evidence)
        change(Stage.CONFIRM)
    }
    fun take(token: Long, aligned: Boolean): String? {
        if (stage != Stage.CONFIRM || revision != token) return null
        if (!aligned) { stop(); return null }
        change(Stage.SENDING)
        if (!save(record!!, "UNKNOWN")) {
            change(Stage.STOPPED)
            return null
        }
        return record!!.move
    }
    fun finish(token: Long, outcome: String) {
        if (stage != Stage.SENDING || revision != token) return
        save(record!!, outcome)
        record = null
        change(Stage.RESET)
    }
    fun endPractice() {
        if (stage == Stage.SENDING || stage == Stage.STOPPED) return
        remaining = null
        record?.let { save(it, "CANCELLED") }
        record = null
        change(Stage.CHECK)
    }
    fun stop() {
        if (stage != Stage.SENDING) record?.let { save(it, "INTERRUPTED") }
        record = null
        remaining = null
        change(Stage.STOPPED)
    }
}

data class Stroke(val x: Float, val y: Float, val endX: Float, val endY: Float) {
    fun safe() = listOf(x,y,endX,endY).all { it in 0.01f..0.99f } &&
        (x-endX)*(x-endX) + (y-endY)*(y-endY) >= 0.0004f
}

object RopeOpening {
    val single = listOf(Choice("CUT_ONLY", "Only rope", Symbol.APPLE))
    val pair = listOf(Choice("CUT_LEFT", "Left rope", Symbol.APPLE), Choice("CUT_RIGHT", "Right rope", Symbol.SUN))
}
