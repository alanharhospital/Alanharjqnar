package org.json

/*
 * TEST-ONLY shim of Android's bundled org.json, used by the local JVM verification toolchain.
 * Android ships org.json in the platform, so this file is NEVER compiled into the APK — it only
 * lets us execute the vault parsers head-less. Semantics follow Android's implementation closely
 * (lenient parsing, opt* returning defaults instead of throwing).
 */

import java.util.LinkedHashMap

class JSONException(message: String) : RuntimeException(message)

open class JSONObject {
    private val values = LinkedHashMap<String, Any?>()

    constructor()
    constructor(json: String) {
        if (json.isBlank()) throw JSONException("Empty JSON")
        val parser = Parser(json)
        parser.skipWhitespace()
        if (!parser.consume('{')) throw JSONException("Not an object")
        parser.parseObjectInto(this)
        parser.skipWhitespace()
        if (!parser.atEnd()) throw JSONException("Trailing data")
    }

    internal fun putRaw(key: String, value: Any?) {
        values[key] = value
    }

    /** org.json fluent put: returns this so builders can chain. */
    fun put(key: String, value: Any?): JSONObject {
        values[key] = value
        return this
    }

    fun keys(): Iterator<String> = values.keys.iterator()

    fun has(key: String): Boolean = values.containsKey(key)

    fun isNull(key: String): Boolean = !values.containsKey(key) || values[key] == null

    fun opt(key: String): Any? = values[key]

    fun optJSONObject(key: String): JSONObject? = values[key] as? JSONObject

    fun optJSONArray(key: String): JSONArray? = values[key] as? JSONArray

    fun optString(key: String, fallback: String = ""): String {
        val value = values[key] ?: return fallback
        return when (value) {
            is String -> value
            is Number, is Boolean -> value.toString()
            JSONObject.NULL -> fallback
            else -> fallback
        }
    }

    fun optInt(key: String, fallback: Int): Int {
        val value = values[key] ?: return fallback
        return when (value) {
            is Int -> value
            is Long -> value.toInt()
            is Double -> value.toInt()
            is String -> value.trim().toIntOrNull() ?: fallback
            is Boolean -> if (value) 1 else 0
            else -> fallback
        }
    }

    fun optBoolean(key: String, fallback: Boolean = false): Boolean {
        val value = values[key] ?: return fallback
        return when (value) {
            is Boolean -> value
            is String -> value.equals("true", true) || value == "1"
            is Number -> value.toInt() != 0
            else -> fallback
        }
    }

    fun optDouble(key: String, fallback: Double): Double {
        val value = values[key] ?: return fallback
        return when (value) {
            is Number -> value.toDouble()
            is String -> value.trim().toDoubleOrNull() ?: fallback
            else -> fallback
        }
    }

    fun length(): Int = values.size

    // org.json contract: toString() is real JSON, not a debug dump. The debug form previously made
    // any `JSONObject(x.toString())` round-trip throw "Not an object" — which is exactly how the
    // assistant payload is serialised before it goes on the wire.
    override fun toString(): String {
        val sb = StringBuilder("{")
        var first = true
        values.forEach { (k, v) ->
            if (!first) sb.append(',')
            first = false
            sb.append(escapeJsonString(k)).append(':').append(renderJsonValue(v))
        }
        return sb.append('}').toString()
    }


    companion object {
        val NULL: Any? = null
    }

    /** Minimal recursive-descent parser covering the subset used by the vaults. */
    private class Parser(private val text: String) {
        private var index = 0

        fun atEnd(): Boolean = index >= text.length

        fun skipWhitespace() {
            while (index < text.length && text[index].isWhitespace()) index++
        }

        fun consume(c: Char): Boolean {
            skipWhitespace()
            if (index < text.length && text[index] == c) {
                index++
                return true
            }
            return false
        }

        fun parseObjectInto(target: JSONObject) {
            skipWhitespace()
            if (consume('}')) return
            while (true) {
                skipWhitespace()
                if (!consume('"')) throw JSONException("Expected key at $index")
                val key = parseString()
                skipWhitespace()
                if (!consume(':')) throw JSONException("Expected : at $index")
                target.putRaw(key, parseValue())
                skipWhitespace()
                when {
                    consume(',') -> continue
                    consume('}') -> return
                    else -> throw JSONException("Expected , or } at $index")
                }
            }
        }

        fun parseArray(): JSONArray {
            val array = JSONArray()
            skipWhitespace()
            if (consume(']')) return array
            while (true) {
                array.putRaw(parseValue())
                skipWhitespace()
                when {
                    consume(',') -> continue
                    consume(']') -> return array
                    else -> throw JSONException("Expected , or ] at $index")
                }
            }
        }

        fun parseValue(): Any? {
            skipWhitespace()
            if (index >= text.length) throw JSONException("Unexpected end")
            return when (val c = text[index]) {
                '{' -> {
                    index++
                    val obj = JSONObject()
                    obj.let { parseObjectInto(it) }
                    obj
                }
                '[' -> {
                    index++
                    parseArray()
                }
                '"' -> {
                    index++
                    parseString()
                }
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> {
                    if (c == '-' || c.isDigit()) parseNumber() else throw JSONException("Unexpected $c at $index")
                }
            }
        }

        private fun literal(word: String, result: Any?): Any? {
            if (!text.startsWith(word, index)) throw JSONException("Bad literal at $index")
            index += word.length
            return result
        }

        private fun parseNumber(): Any {
            val start = index
            if (text[index] == '-') index++
            while (index < text.length && (text[index].isDigit() || text[index] in ".eE+-")) index++
            val raw = text.substring(start, index)
            return raw.toLongOrNull() ?: raw.toDoubleOrNull() ?: throw JSONException("Bad number $raw")
        }

        fun parseString(): String {
            val sb = StringBuilder()
            while (index < text.length) {
                when (val c = text[index]) {
                    '"' -> {
                        index++
                        return sb.toString()
                    }
                    '\\' -> {
                        index++
                        when (val esc = text[index]) {
                            'n' -> sb.append('\n')
                            't' -> sb.append('\t')
                            'r' -> sb.append('\r')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'u' -> {
                                val hex = text.substring(index + 1, index + 5)
                                sb.append(hex.toInt(16).toChar())
                                index += 4
                            }
                            else -> sb.append(esc)
                        }
                        index++
                    }
                    else -> {
                        sb.append(c)
                        index++
                    }
                }
            }
            throw JSONException("Unterminated string")
        }
    }
}

class JSONArray {
    private val items = ArrayList<Any?>()

    constructor()

    /** org.json put: appends and returns this. */
    fun put(value: Any?): JSONArray {
        items.add(value)
        return this
    }

    internal fun putRaw(value: Any?) {
        items.add(value)
    }

    fun length(): Int = items.size

    fun opt(index: Int): Any? = items.getOrNull(index)

    fun optJSONObject(index: Int): JSONObject? = items.getOrNull(index) as? JSONObject

    fun optJSONArray(index: Int): JSONArray? = items.getOrNull(index) as? JSONArray

    fun optString(index: Int, fallback: String = ""): String {
        val value = items.getOrNull(index) ?: return fallback
        return when (value) {
            is String -> value
            is Number, is Boolean -> value.toString()
            else -> fallback
        }
    }

    override fun toString(): String {
        val sb = StringBuilder("[")
        items.forEachIndexed { index, v ->
            if (index > 0) sb.append(',')
            sb.append(renderJsonValue(v))
        }
        return sb.append(']').toString()
    }
}

/** Escapes a JSON string value per RFC 8259. */
internal fun escapeJsonString(value: String): String {
    val sb = StringBuilder("\"")
    value.forEach { c ->
        when (c) {
            '"' -> sb.append("\\\"")
            '\\' -> sb.append("\\\\")
            '\n' -> sb.append("\\n")
            '\r' -> sb.append("\\r")
            '\t' -> sb.append("\\t")
            else -> if (c < ' ') sb.append("\\u%04x".format(c.code)) else sb.append(c)
        }
    }
    return sb.append('"').toString()
}

/** Renders any supported value as JSON text. */
internal fun renderJsonValue(value: Any?): String = when (value) {
    null -> "null"
    is String -> escapeJsonString(value)
    is Boolean, is Number -> value.toString()
    is JSONObject, is JSONArray -> value.toString()
    is Map<*, *> -> JSONObject().also { obj -> value.forEach { (k, v) -> if (k != null) obj.put(k.toString(), v) } }.toString()
    is Iterable<*> -> JSONArray().also { arr -> value.forEach { arr.put(it) } }.toString()
    else -> escapeJsonString(value.toString())
}
