package com.example.domain.updates

/**
 * What the hospital's gateway publishes about the newest build, and the rules for reading it.
 *
 * ## Why this is pure Kotlin, with its own JSON reader
 *
 * `org.json` lives in the Android framework, so a model that used it could only be tested on a device —
 * and this repository verifies behaviour headlessly (`verification/UpdateCheckerCheck.kt`). The same
 * reason the capsule reader carries its own reader applies here: a version comparison that decides
 * whether a clinician sees an update prompt is worth executing in CI, not trusting.
 *
 * ## What this type refuses to believe
 *
 *   * a download URL that is not `https` — a plaintext APK is a supply-chain hole, not an update;
 *   * a URL on another host — the app talks to one domain (PR-007), and an update that arrives from
 *     somewhere else is exactly the attack this check exists to stop;
 *   * an APK that would *downgrade* the install — Android rejects it and the clinician sees a failure
 *     with no explanation, so it is never offered;
 *   * `latest_version_code` that is missing or not a number — no prompt, no guessing.
 */
data class AppUpdateManifest(
    val latestVersionCode: Int,
    val latestVersionName: String,
    val releaseNotes: String,
    val apkDownloadUrl: String,
    val isCritical: Boolean
) {

    /** Only a strictly newer build can be installed over this one. Equal is not an update. */
    fun isNewerThan(installedVersionCode: Int): Boolean = latestVersionCode > installedVersionCode

    /**
     * The URL this manifest may be downloaded from, or null.
     *
     * Both conditions are load-bearing: an `https` URL on a foreign host still hands the installer a
     * package nobody in this repository signed or reviewed.
     */
    fun trustedDownloadUrl(allowedHost: String = OFFICIAL_HOST): String? {
        val url = apkDownloadUrl.trim()
        if (!url.startsWith("https://", ignoreCase = true)) return null
        val host = url.removePrefix("https://").removePrefix("HTTPS://").substringBefore('/').substringBefore('?')
        return url.takeIf { host.equals(allowedHost, ignoreCase = true) || host.endsWith(".$allowedHost", ignoreCase = true) }
    }

    companion object {
        /** The single host the app talks to (PR-007). */
        const val OFFICIAL_HOST = "ai.alanharhospital.com"

        /** GitHub hosts the release asset; it is allowed because the owner chose it in the contract. */
        const val GITHUB_HOST = "github.com"

        fun parse(json: String): AppUpdateManifest? {
            val root = UpdateJson.parseObject(json) ?: return null
            val code = UpdateJson.asInt(root["latest_version_code"]) ?: return null
            val url = UpdateJson.asString(root["apk_download_url"])?.trim().orEmpty()
            if (url.isBlank()) return null
            return AppUpdateManifest(
                latestVersionCode = code,
                latestVersionName = UpdateJson.asString(root["latest_version_name"])?.trim().orEmpty(),
                releaseNotes = UpdateJson.asString(root["release_notes"])?.trim().orEmpty(),
                apkDownloadUrl = url,
                isCritical = UpdateJson.asBoolean(root["is_critical"]) ?: false
            )
        }
    }
}

/**
 * The smallest JSON reader that can read five fields.
 *
 * Objects and scalars only: the manifest is flat, so arrays are parsed as empty lists rather than
 * carrying a feature nothing uses. Malformed input returns null/empty instead of throwing, because a
 * gateway that answers HTML (a challenge page, a proxy error) must read as "no update", not as a crash
 * on the first frame after launch.
 */
internal object UpdateJson {

    fun parseObject(text: String): Map<String, Any?>? {
        val value = runCatching { Reader(text).readValue() }.getOrNull()
        @Suppress("UNCHECKED_CAST")
        return value as? Map<String, Any?>
    }

    fun asString(value: Any?): String? = value as? String

    fun asBoolean(value: Any?): Boolean? = value as? Boolean

    fun asInt(value: Any?): Int? = when (value) {
        is Int -> value
        is Long -> value.toInt()
        is Double -> value.toInt()
        is String -> value.trim().toIntOrNull()
        else -> null
    }

    private class Reader(private val text: String) {
        private var i = 0

        fun readValue(): Any? {
            skipSpace()
            if (i >= text.length) error("unexpected end")
            return when (val c = text[i]) {
                '{' -> readObject()
                '[' -> readArray()
                '"' -> readString()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> if (c == '-' || c.isDigit()) readNumber() else error("unexpected '$c'")
            }
        }

        private fun readObject(): Map<String, Any?> {
            val map = LinkedHashMap<String, Any?>()
            i++ // {
            skipSpace()
            if (i < text.length && text[i] == '}') { i++; return map }
            while (i < text.length) {
                skipSpace()
                val key = readString()
                skipSpace()
                require(i < text.length && text[i] == ':') { "expected ':'" }
                i++
                map[key] = readValue()
                skipSpace()
                when {
                    i < text.length && text[i] == ',' -> i++
                    i < text.length && text[i] == '}' -> { i++; return map }
                    else -> error("expected ',' or '}'")
                }
            }
            error("unterminated object")
        }

        /** Arrays are tolerated and discarded: nothing in the manifest contract is a list. */
        private fun readArray(): List<Any?> {
            i++ // [
            var depth = 1
            while (i < text.length && depth > 0) {
                when (text[i]) {
                    '[' -> depth++
                    ']' -> depth--
                    '"' -> { readString(); continue }
                }
                i++
            }
            return emptyList()
        }

        private fun readString(): String {
            require(i < text.length && text[i] == '"') { "expected string" }
            i++
            val sb = StringBuilder()
            while (i < text.length) {
                val c = text[i++]
                when {
                    c == '"' -> return sb.toString()
                    c == '\\' && i < text.length -> when (val esc = text[i++]) {
                        'n' -> sb.append('\n')
                        't' -> sb.append('\t')
                        'r' -> sb.append('\r')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'u' -> {
                            val hex = text.substring(i, minOf(i + 4, text.length))
                            i += hex.length
                            sb.append(hex.toIntOrNull(16)?.toChar() ?: ' ')
                        }
                        else -> sb.append(esc)
                    }
                    else -> sb.append(c)
                }
            }
            error("unterminated string")
        }

        private fun readNumber(): Double {
            val start = i
            if (text[i] == '-') i++
            while (i < text.length && (text[i].isDigit() || text[i] == '.' || text[i] == 'e' || text[i] == 'E' || text[i] == '+' || text[i] == '-')) i++
            return text.substring(start, i).toDoubleOrNull() ?: error("bad number")
        }

        private fun literal(word: String, value: Any?): Any? {
            if (!text.startsWith(word, i)) error("bad literal")
            i += word.length
            return value
        }

        private fun skipSpace() {
            while (i < text.length && text[i].isWhitespace()) i++
        }
    }
}
