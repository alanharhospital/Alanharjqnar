package com.example.data.remote.vision

import com.example.data.remote.ai.GatewayFailureText

/**
 * The client half of the clinical vision path (PR-013).
 *
 * ## What this class is responsible for, and what it refuses to do
 *
 * It turns **one photograph** plus the clinician's question into the exact request body the gateway's
 * vision path validates, and turns the answer back into text. It does not read pixels, does not resize,
 * does not retry and does not analyse: reading medicine off a film is the gateway's job, and duplicating
 * any of it here would create a second opinion that disagrees with the first.
 *
 * ## Why the encoding is written out by hand
 *
 * `android.util.Base64` is not on the headless verification classpath, and `java.util.Base64` only exists
 * from API 26 while this app ships to API 24. A thirty-line encoder that the suite can exercise on any
 * machine is worth more than an API-level branch nobody tests.
 *
 * ## The contract it keeps with the server
 *
 * The server accepts `images: [{ mime, data }]`, refuses more than one image, caps the bytes and lists
 * the MIME types it takes. Those limits are repeated here **before** the upload rather than after it, so
 * a 12 MP photograph is refused on the phone with a sentence instead of spending the clinician's data
 * to earn a 413.
 */
object ClinicalVisionClient {

    /** The hospital's official gateway (PR-007). Never a `workers.dev` hostname. */
    const val ENDPOINT = "https://ai.alanharhospital.com/v1/chat/completions"

    /** One image per request — the deployed vision model reads one byte array, and the server says so. */
    const val MAX_IMAGE_BYTES = 5_000_000

    /** What the gateway accepts, mirrored so a refusal happens before the upload. */
    val ALLOWED_MIME: Set<String> = setOf("image/jpeg", "image/jpg", "image/png", "image/webp", "image/heic", "image/heif")

    /** Connection budget: a hospital Wi-Fi handshake may take a moment. */
    const val CONNECT_TIMEOUT_MS = 15_000

    /**
     * Read budget for a **reading**, not a chat completion.
     *
     * Vision inference is slower than text on the same hardware, and the gateway's own ceiling is 38 s
     * (PR-010). 60 s here means the phone waits for the gateway's answer or its 504 — it never abandons
     * an answer that the server is still about to send.
     */
    const val READ_TIMEOUT_MS = 60_000

    /** Why a body could not be built. Each carries the sentence the UI shows. */
    enum class Refusal(val arabic: String, val english: String) {
        NO_IMAGE("لا توجد صورة مرفقة.", "No image attached."),
        UNSUPPORTED_TYPE("صيغة الصورة غير مدعومة. استخدم JPG أو PNG.", "Unsupported image type. Use JPG or PNG."),
        TOO_LARGE("حجم الصورة يتجاوز 5 ميغابايت. صوّر التقرير بدقة أقل.", "Image exceeds 5 MB. Capture the report at a lower resolution."),
    }

    /** The result of building a request: either a body or the reason there is none. */
    sealed interface Request {
        data class Ready(val body: String) : Request
        data class Refused(val refusal: Refusal) : Request
    }

    /** What a reading attempt produced. Failure carries a sentence, never a stack trace. */
    sealed interface Outcome {
        data class Answer(val text: String) : Outcome
        data class Failed(val refusal: Refusal?, val detail: String) : Outcome

        /** The account's daily inference quota is exhausted — not the doctor's fault, not a bad image. */
        object Quota : Outcome

        /** The vision model's one-time licence acceptance is outstanding on this account. */
        object Licence : Outcome
    }

    /**
     * Sends one photograph and returns the reading, or a sentence explaining why there is none.
     *
     * Every failure is silent by design: a film the gateway could not read must not turn the scan screen
     * into an error dialog. No retry — a second POST of 4 MB on a ward connection costs more than the
     * clinician's patience and rarely fixes an unreadable photograph.
     */
    suspend fun interpret(question: String, image: ByteArray?, mime: String?): Outcome {
        val request = buildRequest(question, image, mime)
        if (request is Request.Refused) return Outcome.Failed(request.refusal, request.refusal.english)

        var connection: java.net.HttpURLConnection? = null
        return try {
            val body = (request as Request.Ready).body
            connection = (java.net.URL(ENDPOINT).openConnection() as java.net.HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
            }
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val text = (if (status in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val answer = extractAnswer(text)
            when {
                status !in 200..299 && GatewayFailureText.isQuota(text) -> Outcome.Quota
                status !in 200..299 && GatewayFailureText.isLicence(text) -> Outcome.Licence
                status !in 200..299 -> Outcome.Failed(null, "HTTP $status: ${text.take(180)}")
                answer.isNullOrBlank() -> Outcome.Failed(null, "EMPTY")
                else -> Outcome.Answer(answer)
            }
        } catch (e: Exception) {
            Outcome.Failed(null, e.javaClass.simpleName)
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    /** Normalises the MIME string a ContentResolver reports ("image/jpg" → "image/jpg", case-insensitive). */
    fun normaliseMime(mime: String?): String =
        (mime ?: "image/jpeg").trim().lowercase().substringBefore(';')

    /**
     * Builds the JSON body the gateway's vision path expects, or refuses it here.
     *
     * `question` may be empty: a clinician who photographs a report and presses the button wants the
     * reading, and the gateway's prompt asks for the diagnosis first regardless.
     */
    fun buildRequest(question: String, image: ByteArray?, mime: String?): Request {
        if (image == null || image.isEmpty()) return Request.Refused(Refusal.NO_IMAGE)
        val type = normaliseMime(mime)
        if (type !in ALLOWED_MIME) return Request.Refused(Refusal.UNSUPPORTED_TYPE)
        if (image.size > MAX_IMAGE_BYTES) return Request.Refused(Refusal.TOO_LARGE)

        val prompt = question.trim().ifBlank {
            "اقرأ هذه الصورة الطبية: ما التشخيص الصريح، وما خطة التدخل العاجل، وما المحاذير القاتلة؟"
        }
        val body = StringBuilder(prompt.length + image.size * 4 / 3 + 160)
            .append("{\"prompt\":\"").append(jsonEscape(prompt)).append('"')
            .append(",\"images\":[{\"mime\":\"").append(jsonEscape(type)).append('"')
            .append(",\"data\":\"").append(base64(image)).append("\"}]}")
        return Request.Ready(body.toString())
    }

    /**
     * The answer text from a gateway response, or null.
     *
     * Both envelope shapes are read — `response` first (what this gateway sends) and
     * `choices[0].message.content` (what an OpenAI-shaped client expects) — because the two are the same
     * string by construction and a client that only knows one of them would call a good answer empty.
     */
    fun extractAnswer(json: String?): String? {
        val text = json ?: return null
        firstString(text, "\"response\"")?.let { if (it.isNotBlank()) return it }
        val choices = firstString(text, "\"content\"")
        return choices?.takeIf { it.isNotBlank() }
    }

    /** `{"latest_version_code":…}` style flat reads are enough here: the envelope is one level deep. */
    private fun firstString(json: String, key: String): String? {
        val at = json.indexOf(key)
        if (at < 0) return null
        var i = json.indexOf(':', at + key.length)
        if (i < 0) return null
        i++
        while (i < json.length && json[i].isWhitespace()) i++
        if (i >= json.length || json[i] != '"') return null
        val out = StringBuilder()
        i++
        while (i < json.length) {
            val c = json[i]
            when {
                c == '\\' && i + 1 < json.length -> {
                    when (val n = json[i + 1]) {
                        'n' -> out.append('\n')
                        't' -> out.append('\t')
                        'r' -> out.append('\r')
                        'u' -> {
                            val hex = json.substring(i + 2, minOf(i + 6, json.length))
                            out.append(hex.toIntOrNull(16)?.toChar() ?: ' ')
                            i += 4
                        }
                        else -> out.append(n)
                    }
                    i += 2
                }
                c == '"' -> return out.toString()
                else -> { out.append(c); i++ }
            }
        }
        return null
    }

    /** Minimal JSON string escaping: the question is Arabic prose and may contain quotes and newlines. */
    fun jsonEscape(value: String): String {
        val out = StringBuilder(value.length + 16)
        for (c in value) {
            when (c) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                else -> if (c < ' ') out.append(' ') else out.append(c)
            }
        }
        return out.toString()
    }

    /** Standard base64 with padding — the only alphabet the gateway's validator accepts. */
    fun base64(bytes: ByteArray): String {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        val out = StringBuilder((bytes.size + 2) / 3 * 4)
        var i = 0
        while (i + 2 < bytes.size) {
            val n = ((bytes[i].toInt() and 0xff) shl 16) or
                ((bytes[i + 1].toInt() and 0xff) shl 8) or
                (bytes[i + 2].toInt() and 0xff)
            out.append(alphabet[(n shr 18) and 0x3f])
                .append(alphabet[(n shr 12) and 0x3f])
                .append(alphabet[(n shr 6) and 0x3f])
                .append(alphabet[n and 0x3f])
            i += 3
        }
        when (bytes.size - i) {
            1 -> {
                val n = (bytes[i].toInt() and 0xff) shl 16
                out.append(alphabet[(n shr 18) and 0x3f]).append(alphabet[(n shr 12) and 0x3f]).append("==")
            }
            2 -> {
                val n = ((bytes[i].toInt() and 0xff) shl 16) or ((bytes[i + 1].toInt() and 0xff) shl 8)
                out.append(alphabet[(n shr 18) and 0x3f]).append(alphabet[(n shr 12) and 0x3f])
                    .append(alphabet[(n shr 6) and 0x3f]).append('=')
            }
        }
        return out.toString()
    }
}
