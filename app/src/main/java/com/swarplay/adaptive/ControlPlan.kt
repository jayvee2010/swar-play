package com.swarplay.adaptive

import com.swarplay.access.SingleSwitchSettings
import com.swarplay.access.SwitchSource
import com.swarplay.core.Cue

/** One entry per player goal. A practice cue can never set the access route. */
enum class ActivityKind(val task: Cue?, val title: String, val detail: String) {
    HAND(Cue.HAND_OPEN, "Hand movement", "Open your hand to move a tile"),
    HEAD(Cue.HEAD_RIGHT, "Head movement", "Turn towards a cue to confirm"),
    WORDS(Cue.WORD, "Words", "Name a picture in Hindi or English"),
    RECALL(Cue.RECALL, "Picture recall", "Remember which picture goes with a rope"),
    FREE(null, "Free Play", "Choose your own moves without exercises")
}

data class ControlPlan(val activity: ActivityKind, val access: AccessSetting) {
    init { require(access.route.independentOf(activity.task)) }
    val scanMs get() = access.intervalMs
    val label get() = if (scanMs == 0L) "Direct touch" else "${access.route.label} · $scanMs ms"

    /** Preserve game-specific order and confirmation when importing a player-approved route. */
    fun forOverlay(previous: SingleSwitchSettings): SingleSwitchSettings = previous.copy(
        enabled = scanMs != 0L,
        source = if (access.route == Route.DIRECT) SwitchSource.TOUCH else SwitchSource.valueOf(access.route.name),
        intervalMillis = if (scanMs > 0) scanMs else previous.intervalMillis
    )
}
