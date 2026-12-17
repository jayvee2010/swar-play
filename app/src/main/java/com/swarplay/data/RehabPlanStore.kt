package com.swarplay.data

import android.content.Context
import com.swarplay.core.RehabPlan
import com.swarplay.core.RehabPlanJson

/**
 * On-device persistence for the remembered rehabilitation plan.
 *
 * One JSON document in SharedPreferences so the chosen exercise, prompt limit and rest
 * cadence survive app restarts without a database dependency. Only practice settings are
 * stored. A corrupt or out-of-range document falls back to [RehabPlanJson.DEFAULT] instead
 * of crashing or scheduling unsafe rests.
 */
class RehabPlanStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): RehabPlan {
        val stored = prefs.getString(KEY_JSON, null) ?: return RehabPlanJson.DEFAULT
        return runCatching { RehabPlanJson.read(stored) }.getOrDefault(RehabPlanJson.DEFAULT)
    }

    fun save(plan: RehabPlan) {
        prefs.edit().putString(KEY_JSON, RehabPlanJson.write(plan)).apply()
    }

    fun clear() {
        prefs.edit().remove(KEY_JSON).apply()
    }

    companion object {
        const val PREFS_NAME = "swarplay_rehab_plan"
        const val KEY_JSON = "plan_json"
    }
}
