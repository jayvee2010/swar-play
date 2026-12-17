package com.swarplay.core

/**
 * JSON codec for session history.
 *
 * Hand-written on purpose: the app has no serialization dependency and the domain layer
 * stays free of Android APIs, so the exact same document can be produced on the device and
 * consumed by the standalone service in `backend/`.
 *
 * Document shape (schema `swarplay.session-history`, version 2):
 * `{"schema":"...","version":2,"exported_at":0,"sessions":[{...}]}`
 *
 * Version 2 adds the reconciled gesture outcomes `completed_moves` and `cancelled_moves`.
 * Older documents are rejected rather than guessed at.
 *
 * Unknown top-level keys are ignored for forward compatibility; unknown session keys are
 * rejected so a mismatched client fails loudly instead of silently losing data.
 */
object SessionSummaryJson {
    const val SCHEMA = "swarplay.session-history"
    const val VERSION = 2

    private val SESSION_FIELDS = setOf(
        "id", "mode", "started_at", "ended_at", "prompts_used",
        "confirmed_cues", "skipped_cues", "uncertain_cues", "approved_moves",
        "completed_moves", "cancelled_moves"
    )

    fun write(
        sessions: List<SessionSummary>,
        exportedAtMillis: Long = System.currentTimeMillis()
    ): String = buildString {
        append('{')
        append("\"schema\":").append(MiniJson.quote(SCHEMA))
        append(",\"version\":").append(VERSION)
        append(",\"exported_at\":").append(exportedAtMillis)
        append(",\"sessions\":[")
        sessions.forEachIndexed { index, session ->
            if (index > 0) append(',')
            append('{')
            append("\"id\":").append(MiniJson.quote(session.id))
            append(",\"mode\":").append(MiniJson.quote(session.mode.name))
            append(",\"started_at\":").append(session.startedAtMillis)
            append(",\"ended_at\":").append(session.endedAtMillis)
            append(",\"prompts_used\":").append(session.promptsUsed)
            append(",\"confirmed_cues\":").append(session.confirmedPracticeCues)
            append(",\"skipped_cues\":").append(session.skippedPracticeCues)
            append(",\"uncertain_cues\":").append(session.uncertainPracticeCues)
            append(",\"approved_moves\":").append(session.approvedMoves)
            append(",\"completed_moves\":").append(session.completedMoves)
            append(",\"cancelled_moves\":").append(session.cancelledMoves)
            append('}')
        }
        append("]}")
    }

    fun read(json: String): List<SessionSummary> {
        val root = MiniJson.parse(json)
        val document = root as? Map<*, *> ?: fail("document must be a JSON object")
        val schema = document["schema"] as? String ?: fail("missing 'schema'")
        if (schema != SCHEMA) fail("unsupported schema '$schema', expected '$SCHEMA'")
        val version = when (val raw = document["version"]) {
            is Long -> raw.toInt()
            is Double -> if (raw % 1.0 == 0.0) raw.toInt() else fail("invalid 'version'")
            else -> fail("missing 'version'")
        }
        if (version != VERSION) fail("unsupported version $version, expected $VERSION")
        val sessions = document["sessions"] as? List<*> ?: fail("missing 'sessions' array")
        return sessions.map { decodeSession(it) }
    }

    private fun decodeSession(value: Any?): SessionSummary {
        val fields = value as? Map<*, *> ?: fail("session entry must be a JSON object")
        val unknown = fields.keys.filterNot { key -> key is String && key in SESSION_FIELDS }
        if (unknown.isNotEmpty()) fail("unknown session field(s): ${unknown.joinToString()}")
        for (required in SESSION_FIELDS) {
            if (!fields.containsKey(required)) fail("missing session field '$required'")
        }
        val modeName = fields["mode"] as? String ?: fail("'mode' must be a string")
        val mode = PlayMode.entries.firstOrNull { it.name == modeName }
            ?: fail("unknown mode '$modeName'")
        return try {
            SessionSummary(
                id = fields.string("id"),
                mode = mode,
                startedAtMillis = fields.long("started_at"),
                endedAtMillis = fields.long("ended_at"),
                promptsUsed = fields.int("prompts_used"),
                confirmedPracticeCues = fields.int("confirmed_cues"),
                skippedPracticeCues = fields.int("skipped_cues"),
                uncertainPracticeCues = fields.int("uncertain_cues"),
                approvedMoves = fields.int("approved_moves"),
                completedMoves = fields.int("completed_moves"),
                cancelledMoves = fields.int("cancelled_moves")
            )
        } catch (e: IllegalArgumentException) {
            fail(e.message ?: "invalid session entry")
        }
    }

    private fun Map<*, *>.string(key: String): String =
        get(key) as? String ?: fail("'$key' must be a string")

    private fun Map<*, *>.long(key: String): Long = when (val raw = get(key)) {
        is Long -> raw
        is Double -> if (raw % 1.0 == 0.0 && raw in Long.MIN_VALUE.toDouble()..Long.MAX_VALUE.toDouble())
            raw.toLong() else fail("'$key' must be an integer")
        else -> fail("'$key' must be an integer")
    }

    /** Reads an integer counter, rejecting values that would silently overflow an [Int]. */
    private fun Map<*, *>.int(key: String): Int {
        val value = long(key)
        if (value !in Int.MIN_VALUE..Int.MAX_VALUE) fail("'$key' is out of range")
        return value.toInt()
    }

    private fun fail(message: String): Nothing =
        throw IllegalArgumentException("invalid session history JSON: $message")
}
