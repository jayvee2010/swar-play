package com.swarplay.core

/**
 * Tiny JSON reader/writer shared by the session codecs.
 *
 * Internal on purpose: it covers only the subset of JSON the SwarPlay documents use and is
 * not a general-purpose replacement for a library. Objects become [Map], arrays [List],
 * integral numbers [Long], other numbers [Double], plus [String], [Boolean] and null.
 */
internal object MiniJson {
    fun parse(text: String): Any? = Reader(text).parse()

    fun quote(value: String): String = buildString {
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
        throw IllegalArgumentException("invalid JSON: $message")

    /** Minimal recursive-descent JSON reader. */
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
