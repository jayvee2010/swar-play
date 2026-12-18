package com.swarplay.access

import com.swarplay.core.GameAction

/**
 * Device-independent, pure-Kotlin scanning state machine.
 *
 * A switch may be a big on-screen button, an external assistive switch, or a
 * calibrated face/hand/voice detector. It supplies down/up edges; the scanner
 * never owns a camera or chooses gameplay strategy. A held input cannot auto-
 * repeat, including when the menu changes or a gesture finishes.
 */
class SingleSwitchScanner(
    private val nowMillis: () -> Long = { System.nanoTime() / 1_000_000L },
    initialIntervalMillis: Long = 1400,
    private val confirmationEnabled: Boolean = false,
    private val allowPractice: Boolean = false,
    directionOrder: List<GameAction> = listOf(
        GameAction.LEFT, GameAction.UP, GameAction.RIGHT, GameAction.DOWN
    )
) {
    enum class Page { DIRECTIONS, OPTIONS, PRACTICE, CONFIRM, PAUSED, WAITING, STOPPED }

    enum class Choice {
        LEFT, UP, RIGHT, DOWN, OPTIONS, PAUSE, RESUME, STOP, BACK,
        SLOWER, FASTER, CHANGE_INPUT, PLAY_MOVE, CANCEL_MOVE, END_PRACTICE
    }

    sealed class Effect {
        data class SelectDirection(val direction: GameAction) : Effect()
        data class CommitDirection(val direction: GameAction) : Effect()
        object CancelMove : Effect()
        object EndPractice : Effect()
        object Pause : Effect()
        object Resume : Effect()
        object Stop : Effect()
        object ChangeInput : Effect()
        data class SpeedChanged(val intervalMillis: Long) : Effect()
    }

    private val directions = directionOrder.toList()
    init {
        require(directions.size == 4 && directions.toSet() == GameAction.entries.toSet())
        require(initialIntervalMillis in 600L..5000L)
    }

    var intervalMillis: Long = initialIntervalMillis
        private set
    var page: Page = Page.STOPPED
        private set
    var highlightedIndex: Int = 0
        private set
    var isPressed: Boolean = false
        private set
    private var lastAdvance: Long = nowMillis()
    private var lastRelease: Long = Long.MIN_VALUE
    private var pending: GameAction? = null

    val choices: List<Choice> get() = when (page) {
        Page.DIRECTIONS -> directions.map {
            when (it) {
                GameAction.LEFT -> Choice.LEFT
                GameAction.UP -> Choice.UP
                GameAction.RIGHT -> Choice.RIGHT
                GameAction.DOWN -> Choice.DOWN
            }
        } + Choice.OPTIONS
        Page.OPTIONS -> listOf(
            Choice.PAUSE, Choice.SLOWER, Choice.FASTER, Choice.CHANGE_INPUT
        ) + (if (allowPractice) listOf(Choice.END_PRACTICE) else emptyList()) +
            listOf(Choice.STOP, Choice.BACK)
        Page.PRACTICE -> listOf(
            Choice.PLAY_MOVE, Choice.CANCEL_MOVE, Choice.END_PRACTICE,
            Choice.PAUSE, Choice.STOP
        )
        Page.CONFIRM -> listOf(Choice.PLAY_MOVE, Choice.CANCEL_MOVE, Choice.STOP)
        Page.PAUSED -> listOf(Choice.RESUME, Choice.STOP)
        Page.WAITING, Page.STOPPED -> emptyList()
    }

    val highlighted: Choice? get() = choices.getOrNull(highlightedIndex)
    val pendingDirection: GameAction? get() = pending

    fun start() {
        page = Page.DIRECTIONS
        highlightedIndex = 0
        pending = null
        isPressed = false
        lastRelease = Long.MIN_VALUE
        lastAdvance = nowMillis()
    }

    /** Advance by one item, never skip multiple items after a slow UI frame. */
    fun tick(): Boolean {
        if (choices.isEmpty() || isPressed) return false
        val current = nowMillis()
        if (current < lastAdvance || current - lastAdvance < intervalMillis) return false
        highlightedIndex = (highlightedIndex + 1) % choices.size
        lastAdvance = current
        return true
    }

    /** True only on a deliberate rising edge after release and debounce. */
    fun press(): Effect? {
        if (isPressed) return null
        val current = nowMillis()
        isPressed = true
        if (page == Page.STOPPED || page == Page.WAITING ||
            (lastRelease != Long.MIN_VALUE && current - lastRelease < 130L)) return null
        val item = highlighted ?: return null
        return when (item) {
            Choice.LEFT, Choice.RIGHT, Choice.UP, Choice.DOWN -> {
                pending = when (item) {
                    Choice.LEFT -> GameAction.LEFT
                    Choice.RIGHT -> GameAction.RIGHT
                    Choice.UP -> GameAction.UP
                    else -> GameAction.DOWN
                }
                if (confirmationEnabled) {
                    switchTo(Page.CONFIRM)
                    null
                } else {
                    switchTo(Page.WAITING)
                    Effect.SelectDirection(requireNotNull(pending))
                }
            }
            Choice.OPTIONS -> { switchTo(Page.OPTIONS); null }
            Choice.PAUSE -> { switchTo(Page.PAUSED); Effect.Pause }
            Choice.RESUME -> { pending = null; switchTo(Page.DIRECTIONS); Effect.Resume }
            Choice.STOP -> { stop(); Effect.Stop }
            Choice.BACK -> { switchTo(Page.DIRECTIONS); null }
            Choice.SLOWER -> {
                intervalMillis = (intervalMillis + 200L).coerceAtMost(5000L)
                switchTo(Page.OPTIONS)
                Effect.SpeedChanged(intervalMillis)
            }
            Choice.FASTER -> {
                intervalMillis = (intervalMillis - 200L).coerceAtLeast(600L)
                switchTo(Page.OPTIONS)
                Effect.SpeedChanged(intervalMillis)
            }
            Choice.CHANGE_INPUT -> { switchTo(Page.OPTIONS); Effect.ChangeInput }
            Choice.PLAY_MOVE -> {
                val action = pending
                switchTo(Page.WAITING)
                if (action != null) Effect.CommitDirection(action) else null
            }
            Choice.CANCEL_MOVE -> { pending = null; switchTo(Page.DIRECTIONS); Effect.CancelMove }
            Choice.END_PRACTICE -> { pending = null; switchTo(Page.DIRECTIONS); Effect.EndPractice }
        }
    }

    fun release() {
        if (!isPressed) return
        isPressed = false
        lastRelease = nowMillis()
        lastAdvance = lastRelease
    }

    /** Move is awaiting the user's separate practice cue, with fallback choices. */
    fun awaitPractice() {
        if (page == Page.STOPPED) return
        switchTo(Page.PRACTICE)
    }

    /** A separate approved practice detector may dispatch the pending move. */
    fun awaitingGestureOutcome() {
        if (page == Page.PRACTICE) switchTo(Page.WAITING)
    }

    /** Called only when Android returns an outcome (or refuses dispatch). */
    fun dispatchFinished() {
        if (page != Page.WAITING) return
        pending = null
        switchTo(Page.DIRECTIONS)
    }

    /** Clears a pending scan choice when stopped/paused by another controller. */
    fun pauseExternally() {
        if (page != Page.STOPPED) {
            pending = null
            switchTo(Page.PAUSED)
        }
    }

    fun stop() {
        pending = null
        page = Page.STOPPED
        highlightedIndex = 0
    }

    private fun switchTo(next: Page) {
        page = next
        highlightedIndex = 0
        lastAdvance = nowMillis()
    }
}
