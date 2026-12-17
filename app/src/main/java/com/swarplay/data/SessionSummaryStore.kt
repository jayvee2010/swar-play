package com.swarplay.data

import android.content.Context
import com.swarplay.core.SessionHistory
import com.swarplay.core.SessionSummary

/**
 * On-device persistence for the bounded session history.
 *
 * One JSON document is stored in SharedPreferences so the history survives process restarts
 * without adding a database dependency. The document holds aggregate counts only; no package
 * names, no per-prompt events and no raw sensor recordings.
 */
class SessionSummaryStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun history(): SessionHistory {
        val history = SessionHistory()
        val stored = prefs.getString(KEY_JSON, null) ?: return history
        // A corrupt or hand-edited document must never crash the app; keep an empty history.
        runCatching { history.loadJson(stored) }
        return history
    }

    /** Appends [summary], trims to the history bound and persists the result. */
    fun append(summary: SessionSummary): SessionHistory {
        val history = history()
        history.record(summary)
        write(history)
        return history
    }

    fun clear() {
        prefs.edit().remove(KEY_JSON).apply()
    }

    private fun write(history: SessionHistory) {
        prefs.edit().putString(KEY_JSON, history.exportJson()).apply()
    }

    companion object {
        const val PREFS_NAME = "swarplay_session_history"
        const val KEY_JSON = "history_json"
    }
}
