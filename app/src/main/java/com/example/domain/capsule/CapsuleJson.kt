package com.example.domain.capsule

/**
 * A small, strict JSON reader/writer for the capsule payload.
 *
 * **Why not Moshi.** The capsule is fetched from a bot, cached on disk, and re-parsed on a reader's
 * phone that may be offline for weeks — so the parse path has to be testable in this repository's
 * headless Kotlin harness, which has `kotlin-stdlib` and nothing else. A hand-written reader also
 * lets the app decide *what to do* with a hostile payload (depth bombs, 10 MB strings, invalid
 * escapes) instead of trusting a library's defaults: this is the one network surface in the app
 * whose content is read as clinical reference text.
 *
 * The tree it produces is `Map<String, Any?>`, `List<Any?>`, `String`, `Double`, `Boolean` or null.
 * Integers arrive as `Double` (JSON has one number type); callers use [asInt] when they need one.
 */
internal object CapsuleJson {

    /** Deeper than any legitimate capsule (the bot emits 5 levels) and shallow enough to be safe. */
    private const val MAX_DEPTH = 64

    class Malformed(message: String) : Exception(message)

    fun parse(text: String): Any? {
        val reader = Reader(text)
        val value = reader.readValue(depth = 0)
        reader.skipWhitespace()
        if (!reader.atEnd()) throw Malformed("trailing content at offset ${reader.offset}")
        return value
    }

    fun write(value: Any?): String = StringBuilder().also { writeInto(value, it) }.toString()

    private fun writeInto(value: Any?, out: StringBuilder) {
        when (value) {
            null -> out.append("null")
            is String -> writeString(value, out)
            is Boolean -> out.append(if (value) "true" else "false")
            is Int -> out.append(value.toString())
            is Long -> out.append(value.toString())
            is Number -> {
                val d = value.toDouble()
                if (d.isNaN() || d.isInfinite()) out.append("null") else out.append(d.toString())
            }
            is Map<*, *> -> {
                out.append('{')
                var first = true
                for ((k, v) in value) {
                    if (!first) out.append(',')
                    first = false
                    writeString(k?.toString() ?: "", out)
                    out.append(':')
                    writeInto(v, out)
                }
                out.append('}')
            }
            is Iterable<*> -> {
                out.append('[')
                var first = true
                for (v in value) {
                    if (!first) out.append(',')
                    first = false
                    writeInto(v, out)
                }
                out.append(']')
            }
            else -> writeString(value.toString(), out)
        }
    }

    private fun writeString(value: String, out: StringBuilder) {
        out.append('"')
        for (char in value) {
            when (char) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                '\b' -> out.append("\\b")
                '\u000C' -> out.append("\\f")
                else -> if (char < ' ') out.append(String.format("\\u%04x", char.code)) else out.append(char)
            }
        }
        out.append('"')
    }

    // ------------------------------------------------------------------ typed accessors

    @Suppress("UNCHECKED_CAST")
    fun asObject(value: Any?): Map<String, Any?>? = value as? Map<String, Any?>

    fun asArray(value: Any?): List<Any?>? = value as? List<Any?>

    fun asString(value: Any?): String? = value as? String

    fun asInt(value: Any?): Int? = when (value) {
        is Double -> value.toInt()
        is Int -> value
        is Long -> value.toInt()
        else -> null
    }

    /**
     * Epoch milliseconds do not fit in an [Int] (1 800 000 000 000 overflows to 2 147 483 647), and
     * reading a timestamp with [asInt] silently made every cache entry look 40 years old — which is how
     * this accessor came to exist.
     */
    fun asLong(value: Any?): Long? = when (value) {
        is Double -> value.toLong()
        is Int -> value.toLong()
        is Long -> value
        else -> null
    }

    fun asBoolean(value: Any?): Boolean? = value as? Boolean

    private class Reader(private val text: String) {
        var offset = 0
            private set

        fun atEnd(): Boolean = offset >= text.length

        fun skipWhitespace() {
            while (offset < text.length) {
                when (text[offset]) {
                    ' ', '\t', '\n', '\r' -> offset++
                    else -> return
                }
            }
        }

        fun readValue(depth: Int): Any? {
            if (depth > MAX_DEPTH) throw Malformed("nesting deeper than $MAX_DEPTH levels")
            skipWhitespace()
            if (atEnd()) throw Malformed("unexpected end of input")
            return when (val c = text[offset]) {
                '{' -> readObject(depth)
                '[' -> readArray(depth)
                '"' -> readString()
                't' -> readLiteral("true", true)
                'f' -> readLiteral("false", false)
                'n' -> readLiteral("null", null)
                else -> if (c == '-' || c in '0'..'9') readNumber() else throw Malformed("unexpected '$c' at offset $offset")
            }
        }

        private fun readObject(depth: Int): Map<String, Any?> {
            val result = LinkedHashMap<String, Any?>()
            expect('{')
            skipWhitespace()
            if (!atEnd() && text[offset] == '}') {
                offset++
                return result
            }
            while (true) {
                skipWhitespace()
                val key = readString()
                skipWhitespace()
                expect(':')
                result[key] = readValue(depth + 1)
                skipWhitespace()
                if (atEnd()) throw Malformed("unterminated object")
                when (text[offset]) {
                    ',' -> offset++
                    '}' -> {
                        offset++
                        return result
                    }
                    else -> throw Malformed("expected ',' or '}' at offset $offset")
                }
            }
        }

        private fun readArray(depth: Int): List<Any?> {
            val result = ArrayList<Any?>()
            expect('[')
            skipWhitespace()
            if (!atEnd() && text[offset] == ']') {
                offset++
                return result
            }
            while (true) {
                result.add(readValue(depth + 1))
                skipWhitespace()
                if (atEnd()) throw Malformed("unterminated array")
                when (text[offset]) {
                    ',' -> offset++
                    ']' -> {
                        offset++
                        return result
                    }
                    else -> throw Malformed("expected ',' or ']' at offset $offset")
                }
            }
        }

        private fun readString(): String {
            expect('"')
            val out = StringBuilder()
            while (true) {
                if (atEnd()) throw Malformed("unterminated string")
                when (val c = text[offset]) {
                    '"' -> {
                        offset++
                        return out.toString()
                    }
                    '\\' -> {
                        offset++
                        if (atEnd()) throw Malformed("unterminated escape")
                        when (val escape = text[offset]) {
                            '"' -> out.append('"')
                            '\\' -> out.append('\\')
                            '/' -> out.append('/')
                            'b' -> out.append('\b')
                            'f' -> out.append('\u000C')
                            'n' -> out.append('\n')
                            'r' -> out.append('\r')
                            't' -> out.append('\t')
                            'u' -> {
                                if (offset + 4 >= text.length) throw Malformed("truncated \\u escape")
                                val hex = text.substring(offset + 1, offset + 5)
                                val code = hex.toIntOrNull(16) ?: throw Malformed("bad \\u escape '$hex'")
                                out.append(code.toChar())
                                offset += 4
                            }
                            else -> throw Malformed("bad escape '\\$escape'")
                        }
                        offset++
                    }
                    else -> {
                        out.append(c)
                        offset++
                    }
                }
            }
        }

        private fun readNumber(): Double {
            val start = offset
            if (!atEnd() && text[offset] == '-') offset++
            while (!atEnd() && (text[offset].isDigit() || text[offset] == '.' || text[offset] == 'e' || text[offset] == 'E' || text[offset] == '+' || text[offset] == '-')) {
                offset++
            }
            val raw = text.substring(start, offset)
            return raw.toDoubleOrNull() ?: throw Malformed("bad number '$raw'")
        }

        private fun readLiteral(literal: String, value: Any?): Any? {
            if (!text.startsWith(literal, offset)) throw Malformed("expected '$literal' at offset $offset")
            offset += literal.length
            return value
        }

        private fun expect(char: Char) {
            if (atEnd() || text[offset] != char) throw Malformed("expected '$char' at offset $offset")
            offset++
        }
    }
}
