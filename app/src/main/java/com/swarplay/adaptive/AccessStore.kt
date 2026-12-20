package com.swarplay.adaptive

import android.content.Context
import com.swarplay.core.Cue

/** One device-local player. Never uploaded alongside session summaries. */
class AccessStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("access_learning_v1",Context.MODE_PRIVATE)

    fun history() = Route.entries.associateWith { route ->
        AccessCodec.decode(prefs.all[route.name] as? String ?: "")
    }

    fun learn(route: Route, block: Block) {
        val next = history().getValue(route) + block
        prefs.edit().putString(route.name,AccessCodec.encode(next)).apply()
    }

    fun approved(available: Set<Route>, task: Cue? = null): AccessSetting? = runCatching {
        val snapshot = prefs.all
        val route = Route.valueOf(snapshot["approved"] as String)
        require(route in available && route.independentOf(task))
        AccessSetting(route,snapshot["interval"] as Long)
    }.getOrNull()

    fun plan(activity: ActivityKind): ControlPlan = ControlPlan(activity,
        approved(touchRoutes,activity.task) ?: AccessSetting(Route.DIRECT,0))

    fun approve(setting: AccessSetting, available: Set<Route>): Boolean {
        val suggested = AccessLearner.estimate(setting.route,history().getValue(setting.route))?.suggested
            ?: return false
        if (setting.route !in available || setting.intervalMs < suggested.intervalMs) return false
        prefs.edit().putString("approved",setting.route.name).putLong("interval",setting.intervalMs).apply()
        return true
    }

    fun disable() { prefs.edit().remove("approved").remove("interval").apply() }
    fun clear() { prefs.edit().clear().apply() }

    companion object {
        // Extend only when the corresponding partner's detector and switch router are connected.
        val touchRoutes = setOf(Route.DIRECT,Route.TOUCH)
    }
}
