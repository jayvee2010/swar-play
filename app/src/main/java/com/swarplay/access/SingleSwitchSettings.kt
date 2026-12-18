package com.swarplay.access

import android.content.Context
import com.swarplay.core.GameAction

/** Only access preferences; never stores recordings, diagnosis or sensor samples. */
data class SingleSwitchSettings(
    val enabled: Boolean = true,
    val source: SwitchSource = SwitchSource.TOUCH,
    val intervalMillis: Long = 1400L,
    val confirmation: Boolean = false,
    val firstDirection: GameAction = GameAction.LEFT
) {
    init { require(intervalMillis in 600L..5000L) }

    fun directionOrder(): List<GameAction> {
        val standard = listOf(GameAction.LEFT, GameAction.UP, GameAction.RIGHT, GameAction.DOWN)
        val offset = standard.indexOf(firstDirection)
        return standard.drop(offset) + standard.take(offset)
    }
}

/**
 * Access-only on-device preferences. Invalid or stale values fall back to
 * safe defaults, and the user can change them without any rehabilitation plan.
 */
class SingleSwitchSettingsStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        "swarplay_single_switch_settings", Context.MODE_PRIVATE
    )

    fun load(): SingleSwitchSettings {
        val source = SwitchSource.entries.firstOrNull {
            it.name == preferences.getString("source", null)
        } ?: SwitchSource.TOUCH
        val direction = GameAction.entries.firstOrNull {
            it.name == preferences.getString("first_direction", null)
        } ?: GameAction.LEFT
        val interval = preferences.getLong("interval", 1400L).coerceIn(600L,5000L)
        return SingleSwitchSettings(
            enabled = preferences.getBoolean("enabled", true),
            source = source,
            intervalMillis = interval,
            confirmation = preferences.getBoolean("confirmation", false),
            firstDirection = direction
        )
    }

    fun save(value: SingleSwitchSettings) {
        preferences.edit()
            .putBoolean("enabled",value.enabled)
            .putString("source",value.source.name)
            .putLong("interval",value.intervalMillis)
            .putBoolean("confirmation",value.confirmation)
            .putString("first_direction",value.firstDirection.name)
            .apply()
    }
}
