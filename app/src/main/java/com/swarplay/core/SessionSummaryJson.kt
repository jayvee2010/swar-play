package com.swarplay.core

/**
 * JSON codec for session history.
 *
 * Hand-written on purpose: the app has no serialization dependency and the domain layer
 * stays free of Android APIs, so the exact same document can be produced on the device and
 * consumed by the standalone service in `backend/`.
 *
 * Document shape (schema `swarplay.session-history`, version 1):
 * `{"schema":"...","version":1,"exported_at":0,"sessions":[{...}]}`
 *
 * Unknown top-level keys are ignored for forward compatibility; unknown session keys are
 * rejected so a mismatched client fails loudly instead of silently losing data.
 */
object SessionSummaryJson {
    const val SCHEMA = "swarplay.session-history"
    const val VERSION = 1

    private val SESSION_FIELDS = setOf(
        "id", "mode", "started_at", "ended_at", "prompts_used",
        "confirmed_cues", "skipped_cues", "uncertain_cues", "approved_moves"
    )

    fun write(
        sessions: List<SessionSummary>,
        exportedAtMillis: Long = System.currentTimeMillis()
    ): String = buildString {
        append('{')
        append("\"schema\":").append(quote(SCHEMA))
        append(",\"version\":").append(VERSION)
        append(",\"exported_at\":").append(exportedAtMillis)
        append(",\"sessions\":[")
        sessions.forEachIndexed { index, session ->
            if (index > 0) append(',')
            append('{')
            append("\"id\":").append(quote(session.id))
            append(",\"mode\":").append(quote(session.mode.name))
            append(",\"started_at\":").append(session.startedAtMillis)
            append(",\"ended_at\":").append(session.endedAtMillis)
            append(",\"prompts_used\":").append(session.promptsUsed)
            append(",\"confirmed_cues\":").append(session.confirmedPracticeCues)
            append(",\"skipped_cues\":").append(session.skippedPracticeCues)
            append(",\"uncertain_cues\":").append(session.uncertainPracticeCues)
            append(",\"approved_moves\":").append(session.approvedMoves)
            append('}')
        }
        append("]}")
    }

    fun read(json: String): List<SessionSummary> {
        val root = Reader(json).parse()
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
                promptsUsed = fields.long("prompts_used").toInt(),
                confirmedPracticeCues = fields.long("confirmed_cues").toInt(),
                skippedPracticeCues = fields.long("skipped_cues").toInt(),
                uncertainPracticeCues = fields.long("uncertain_cues").toInt(),
                approvedMoves = fields.long("approved_moves").toInt()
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

    private fun quote(value: String): String = buildString {
        append('"')
        for (ch in value) when (ch) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> if (ch.code < 0x20) append("\\u").append(ch.code.toString(16).padStart(4, '0'))
            else append(ch)
        }
        append('"')
    }

    private fun fail(message: String): Nothing =
        throw IllegalArgumentException("invalid session history JSON: $message")

    /** Minimal recursive-descent JSON reader covering exactly what this schema needs. */
    private class Reader(private val source: String) {
        private var pos = 0

        fun parse(): Any? {
            val value = value()
            skipWhitespace()
            if (pos != source.length) fail("unexpected trailing characters at $pos")
            return value
        }

        private fun value(): Any? {
            skipWhitespace()
            if (pos >= source.length) fail("unexpected end of input")
            return when (val ch = source[pos]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> string()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> if (ch == '-' || ch.isDigit()) number() else fail("unexpected character '$ch'")
            }
        }

        private fun obj(): Map<String, Any?> {
            expect('{')
            val out = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (peek() == '}') {
                pos++
                return out
            }
            while (true) {
                skipWhitespace()
                if (peek() != '"') fail("expected an object key")
                val key = string()
                skipWhitespace()
                expect(':')
                out[key] = value()
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return out
                    }
                    else -> fail("expected ',' or '}' in object")
                }
            }
        }

        private fun arr(): List<Any?> {
            expect('[')
            val out = ArrayList<Any?>()
            skipWhitespace()
            if (peek() == ']') {
                pos++
                return out
            }
            while (true) {
                out.add(value())
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return out
                    }
                    else -> fail("expected ',' or ']' in array")
                }
            }
        }

        private fun string(): String {
            expect('"')
            val out = StringBuilder()
            while (true) {
                if (pos >= source.length) fail("unterminated string")
                when (val ch = source[pos++]) {
                    '"' -> return out.toString()
                    '\\' -> {
                        if (pos >= source.length) fail("unterminated escape")
                        when (val esc = source[pos++]) {
                            '"' -> out.append('"')
                            '\\' -> out.append('\\')
                            '/' -> out.append('/')
                            'b' -> out.append('\b')
                            'f' -> out.append('\u000C')
                            'n' -> out.append('\n')
                            'r' -> out.append('\r')
                            't' -> out.append('\t')
                            'u' -> {
                                if (pos + 4 > source.length) fail("truncated \\u escape")
                                val hex = source.substring(pos, pos + 4)
                                val code = hex.toIntOrNull(16) ?: fail("invalid \\u escape '$hex'")
                                out.append(code.toChar())
                                pos += 4
                            }
                            else -> fail("invalid escape '\\$esc'")
                        }
                    }
                    else -> if (ch.code < 0x20) fail("unescaped control character in string")
                    else out.append(ch)
                }
            }
        }

        private fun number(): Any {
            val start = pos
            if (peek() == '-') pos++
            while (pos < source.length && source[pos].isDigit()) pos++
            var fractional = false
            if (pos < source.length && source[pos] == '.') {
                fractional = true
                pos++
                while (pos < source.length && source[pos].isDigit()) pos++
            }
            if (pos < source.length && (source[pos] == 'e' || source[pos] == 'E')) {
                fractional = true
                pos++
                if (pos < source.length && (source[pos] == '+' || source[pos] == '-')) pos++
                while (pos < source.length && source[pos].isDigit()) pos++
            }
            val text = source.substring(start, pos)
            if (text.isEmpty() || text == "-") fail("invalid number '$text'")
            if (!fractional) text.toLongOrNull()?.let { return it }
            return text.toDoubleOrNull() ?: fail("invalid number '$text'")
        }

        private fun literal(text: String, value: Any?): Any? {
            if (!source.startsWith(text, pos)) fail("expected '$text'")
            pos += text.length
            return value
        }

        private fun skipWhitespace() {
            while (pos < source.length && source[pos] in WHITESPACE) pos++
        }

        private fun peek(): Char {
            if (pos >= source.length) fail("unexpected end of input")
            return source[pos]
        }

        private fun expect(expected: Char) {
            if (peek() != expected) fail("expected '$expected'")
            pos++
        }

        companion object {
            private val WHITESPACE = charArrayOf(' ', '\t', '\n', '\r')
        }
    }
}
