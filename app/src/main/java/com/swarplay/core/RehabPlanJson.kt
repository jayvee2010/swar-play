package com.swarplay.core

/**
 * JSON codec for the locally remembered rehabilitation plan.
 *
 * Hand-written for the same reason as [SessionSummaryJson]: no serialization dependency and
 * the domain layer stays free of Android APIs. The plan holds practice settings only — an
 * exercise cue, a prompt limit and a rest cadence — never anything identifying a person.
 *
 * Canonical document (schema `swarplay.rehab-plan`, version 1):
 * `{"schema":"swarplay.rehab-plan","version":1,"exercise":"RECALL","prompt_limit":8,"rest_every":4,"rest_seconds":10}`
 *
 * Read-side validation is intentionally tighter than [RehabPlan] itself: a corrupt or
 * hand-edited document must not be able to schedule hours-long rests, so every value is
 * range-checked and every key is checked — unknown, missing or mistyped fields are rejected
 * for the caller to replace with [DEFAULT].
 */
object RehabPlanJson {
    const val SCHEMA = "swarplay.rehab-plan"
    const val VERSION = 1

    val PROMPT_LIMIT_RANGE = 1..100
    val REST_EVERY_RANGE = 0..100
    val REST_SECONDS_RANGE = 0..600

    /** What a fresh install remembers: the defaults the home screen has always used. */
    val DEFAULT = RehabPlan(exercise = Cue.RECALL, promptLimit = 8, restEvery = 4, restSeconds = 10)

    private val FIELDS = setOf("schema", "version", "exercise", "prompt_limit", "rest_every", "rest_seconds")

    fun write(plan: RehabPlan): String {
        require(plan.exercise != Cue.TOUCH) { "exercise must not be TOUCH" }
        require(plan.promptLimit in PROMPT_LIMIT_RANGE) {
            "prompt limit must be between ${PROMPT_LIMIT_RANGE.first} and ${PROMPT_LIMIT_RANGE.last}"
        }
        require(plan.restEvery in REST_EVERY_RANGE) {
            "rest cadence must be between ${REST_EVERY_RANGE.first} and ${REST_EVERY_RANGE.last} prompts"
        }
        require(plan.restSeconds in REST_SECONDS_RANGE) {
            "rest seconds must be between ${REST_SECONDS_RANGE.first} and ${REST_SECONDS_RANGE.last}"
        }
        return buildString {
            append('{')
            append("\"schema\":").append(MiniJson.quote(SCHEMA))
            append(",\"version\":").append(VERSION)
            append(",\"exercise\":").append(MiniJson.quote(plan.exercise.name))
            append(",\"prompt_limit\":").append(plan.promptLimit)
            append(",\"rest_every\":").append(plan.restEvery)
            append(",\"rest_seconds\":").append(plan.restSeconds)
            append('}')
        }
    }

    fun read(json: String): RehabPlan {
        val root = MiniJson.parse(json)
        val document = root as? Map<*, *> ?: fail("document must be a JSON object")
        val unknown = document.keys.filterNot { key -> key is String && key in FIELDS }
        if (unknown.isNotEmpty()) fail("unknown field(s): ${unknown.joinToString()}")
        for (required in FIELDS) {
            if (!document.containsKey(required)) fail("missing field '$required'")
        }
        val schema = document["schema"] as? String ?: fail("'schema' must be a string")
        if (schema != SCHEMA) fail("unsupported schema '$schema', expected '$SCHEMA'")
        val version = document.integer("version")
        if (version != VERSION) fail("unsupported version $version, expected $VERSION")
        val exerciseName = document["exercise"] as? String ?: fail("'exercise' must be a string")
        val exercise = Cue.entries.firstOrNull { it.name == exerciseName }
            ?: fail("unknown exercise '$exerciseName'")
        if (exercise == Cue.TOUCH) fail("'exercise' must not be TOUCH")
        val promptLimit = document.integer("prompt_limit")
        if (promptLimit !in PROMPT_LIMIT_RANGE) fail("'prompt_limit' must be between ${PROMPT_LIMIT_RANGE.first} and ${PROMPT_LIMIT_RANGE.last}")
        val restEvery = document.integer("rest_every")
        if (restEvery !in REST_EVERY_RANGE) fail("'rest_every' must be between ${REST_EVERY_RANGE.first} and ${REST_EVERY_RANGE.last}")
        val restSeconds = document.integer("rest_seconds")
        if (restSeconds !in REST_SECONDS_RANGE) fail("'rest_seconds' must be between ${REST_SECONDS_RANGE.first} and ${REST_SECONDS_RANGE.last}")
        return RehabPlan(exercise = exercise, promptLimit = promptLimit, restEvery = restEvery, restSeconds = restSeconds)
    }

    private fun Map<*, *>.integer(key: String): Int = when (val raw = get(key)) {
        is Long -> if (raw in Int.MIN_VALUE..Int.MAX_VALUE) raw.toInt() else fail("'$key' is out of range")
        is Double -> if (raw % 1.0 == 0.0 && raw in Int.MIN_VALUE.toDouble()..Int.MAX_VALUE.toDouble())
            raw.toInt() else fail("'$key' must be an integer")
        else -> fail("'$key' must be an integer")
    }

    private fun fail(message: String): Nothing =
        throw IllegalArgumentException("invalid rehab plan JSON: $message")
}
