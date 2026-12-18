package com.swarplay.access

/** Recognition belongs to teammates; the scanner consumes one generic switch edge. */
enum class SwitchSource {
    TOUCH, EXTERNAL_SWITCH, EYEBROW, HEAD, HUM, HAND, CUSTOM
}

/**
 * Only an explicitly chosen source may activate scanning. A large on-screen
 * backup button is always allowed. Pulse devices still have to re-arm
 * themselves before emitting a second pulse.
 */
class SwitchInputRouter(
    selected: SwitchSource = SwitchSource.TOUCH
) {
    var selectedSource: SwitchSource = selected
        private set
    var pressedSource: SwitchSource? = null
        private set

    fun select(source: SwitchSource) {
        // Keep ownership of a held edge until its real release arrives.
        selectedSource = source
    }

    fun press(source: SwitchSource): Boolean {
        if (source != SwitchSource.TOUCH && source != selectedSource) return false
        if (pressedSource != null) return false
        pressedSource = source
        return true
    }

    fun release(source: SwitchSource): Boolean {
        if (pressedSource != source) return false
        pressedSource = null
        return true
    }

    fun reset() { pressedSource = null }
}
