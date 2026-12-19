package com.example.data.remote

import com.example.domain.updates.AppUpdateManifest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/**
 * Fetches the published build manifest from the hospital gateway.
 *
 * ## Contract
 *
 *   `GET https://ai.alanharhospital.com/v1/app-version` → the five-field manifest.
 *
 * The `/v1/` prefix is deliberate and was chosen by the owner: the Cloudflare WAF skip rule already
 * covers `starts_with(http.request.uri.path, "/v1/")`, so an update check inherits the existing
 * exception instead of needing a new rule. A path outside that prefix would answer with the managed
 * challenge (a 403 HTML page), which this client would read — correctly, but uselessly — as "no update".
 *
 * ## Failure policy: silent, and silent means *silent*
 *
 * An update check that reports its own failure is worse than none: it interrupts a clinician on a 4G
 * link at three in the morning to tell them the version of an app they are already using could not be
 * confirmed. Every failure here — no network, TLS, a challenge page, non-200, truncated JSON — returns
 * null and the app carries on. The caller (the UI gate) shows nothing at all.
 *
 * ### Why 15 seconds
 *
 * Same lesson as PR-009: an 8 s budget is a Wi-Fi budget. The probe runs once, on a cold radio, and a
 * health document is a few hundred bytes — anything still silent after 15 s is a real outage.
 */
class AppUpdateClient(
    private val endpoint: String = ENDPOINT,
    private val timeoutMs: Int = TIMEOUT_MS
) {

    suspend fun fetch(): AppUpdateManifest? = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                // Ask for JSON explicitly: the same host content-negotiates, and a caller that accepts
                // text/html can be handed the simulator page.
                setRequestProperty("Accept", "application/json")
                instanceFollowRedirects = true
            }
            val code = connection.responseCode
            if (code !in 200..299) return@withContext null
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            AppUpdateManifest.parse(body)
        } catch (error: Exception) {
            // UnknownHost, timeout, TLS, socket reset, malformed body: all mean "no update", never an
            // exception on the first frame after launch.
            null
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    companion object {
        /**
         * The update document.
         *
         * `/v1/` for the WAF reason above; the official domain because PR-007 removed the second
         * hostname on purpose, and an update channel is the last place to reintroduce one.
         */
        const val ENDPOINT: String = "https://ai.alanharhospital.com/v1/app-version"

        const val TIMEOUT_MS: Int = 15_000
    }
}
