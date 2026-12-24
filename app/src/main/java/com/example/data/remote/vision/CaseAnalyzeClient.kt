package com.example.data.remote.vision

import com.example.data.remote.ai.GatewayFailureText
import com.example.domain.model.CaseResearchLink
import com.example.domain.vision.RemoteCaseReading
import org.json.JSONArray
import org.json.JSONObject

/**
 * PR-022 — the client for `POST /v1/case/analyze`: one case in, one typed surgical record out.
 *
 * ## Why this is not [ClinicalVisionClient]
 *
 * That one asks the *chat* route a question and gets prose back, which is what an assistant needs. This one
 * asks the *case* route for a record and gets eight typed fields, which is what four tabs need. Keeping them
 * apart also keeps the fallback honest: when a deployment predates the case route (a `404`), [analyze]
 * answers [Outcome.Unavailable] and the caller can fall back to the vision route it already had, instead of
 * degrading to an error card.
 *
 * ## What it refuses to do
 *
 * It never sends the original photograph (the caller compresses first), never retries (a second 1 MB POST on
 * a ward connection costs more than the answer is worth), and never throws: every failure is a value the
 * ViewModel can print in one sentence.
 */
object CaseAnalyzeClient {

    /** The hospital's official gateway (PR-007) — never a `workers.dev` hostname. */
    const val ENDPOINT = "https://ai.alanharhospital.com/v1/case/analyze"

    /** Mirrors the vision route's ceiling: the gateway refuses anything larger before it reads it. */
    const val MAX_IMAGE_BYTES = 5_000_000

    const val CONNECT_TIMEOUT_MS = 15_000

    /**
     * Longer than the vision route's 60 s.
     *
     * The case route may read an image *and* reconcile it against the local reading and the capsules, and a
     * 70B model doing both on a hospital link is slower than a single reading. The server's own budget stays
     * below this, so a timeout here means the network, not the engine.
     */
    const val READ_TIMEOUT_MS = 90_000

    /** The label the record carries in the UI, so the clinician knows which engine wrote it. */
    const val PROVIDER_LABEL = "Cloudflare Case Engine — Campbell's 15th"

    sealed interface Outcome {
        /** The raw JSON body, ready for [parse]. */
        data class Analysis(val json: String) : Outcome

        /** The account's inference quota is exhausted — not the clinician's fault, not a bad photograph. */
        object Quota : Outcome

        /** The vision model's one-time licence acceptance is outstanding on the gateway account. */
        object Licence : Outcome

        /** The deployed worker does not carry `/v1/case/analyze` yet: fall back, do not fail. */
        object Unavailable : Outcome

        data class Failed(val detail: String) : Outcome
    }

    /**
     * Sends the case and returns the record.
     *
     * @param caseData the de-identified case text (the app's own summary, not the raw form).
     * @param localVaultContext the local reading the server is asked to agree with rather than override.
     * @param image the **compressed** photograph, or null for a text-only case.
     */
    suspend fun analyze(
        caseData: String,
        localVaultContext: String,
        image: ByteArray?,
        mime: String?,
        isArabic: Boolean
    ): Outcome {
        val body = buildRequest(caseData, localVaultContext, image, mime, isArabic)
        var connection: java.net.HttpURLConnection? = null
        return try {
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
            val contentType = connection.contentType.orEmpty().lowercase()
            val text = (if (status in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            when {
                // A worker without the route answers 404/405, and the custom domain's fallback answers HTML.
                // Both mean "this deployment predates PR-022", which the caller can survive.
                status == 404 || status == 405 || contentType.startsWith("text/html") -> Outcome.Unavailable
                status !in 200..299 && GatewayFailureText.isQuota(text) -> Outcome.Quota
                status !in 200..299 && GatewayFailureText.isLicence(text) -> Outcome.Licence
                status !in 200..299 -> Outcome.Failed("HTTP $status: ${text.take(180)}")
                text.isBlank() -> Outcome.Failed("EMPTY")
                else -> Outcome.Analysis(text)
            }
        } catch (e: Exception) {
            Outcome.Failed(e.javaClass.simpleName)
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    /**
     * The body the route documents.
     *
     * Field names are the server's (`caseData`, `localVaultContext`, `imageBase64`, `imageMime`, `isArabic`)
     * and are asserted on both sides: the Kotlin suite reads this file for them, and `verify-edge.mjs` posts
     * them to the engine. A rename on one side is a failing check, not an empty tab in the ward.
     */
    fun buildRequest(
        caseData: String,
        localVaultContext: String,
        image: ByteArray?,
        mime: String?,
        isArabic: Boolean
    ): String {
        val escapedCase = ClinicalVisionClient.jsonEscape(caseData.take(8000))
        val escapedContext = ClinicalVisionClient.jsonEscape(localVaultContext.take(4000))
        val body = StringBuilder(escapedCase.length + escapedContext.length + (image?.size ?: 0) * 4 / 3 + 256)
        body.append("{\"caseData\":\"").append(escapedCase).append('"')
        body.append(",\"localVaultContext\":\"").append(escapedContext).append('"')
        body.append(",\"isArabic\":").append(if (isArabic) "true" else "false")
        if (image != null && image.isNotEmpty()) {
            val type = ClinicalVisionClient.normaliseMime(mime)
            body.append(",\"imageMime\":\"").append(ClinicalVisionClient.jsonEscape(type)).append('"')
            body.append(",\"imageBase64\":\"").append(ClinicalVisionClient.base64(image)).append('"')
        }
        body.append('}')
        return body.toString()
    }

    /**
     * Reads the record out of the route's JSON.
     *
     * Tolerant on purpose: a field that is absent, null or of the wrong type becomes an empty value rather
     * than an exception, because the fusion treats "empty" as "nothing to add" and an exception here would
     * cost the clinician the whole reading.
     */
    fun parse(json: String): RemoteCaseReading? {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return null
        val isProse = root.optString("status").equals("prose", ignoreCase = true)
        return RemoteCaseReading(
            radiologicalFindings = root.optString("radiologicalFindings").trim(),
            clinicalAssessment = root.optString("clinicalAssessment").trim(),
            treatmentPlan = root.optString("treatmentPlan").trim(),
            rationalizedInvestigations = root.optString("rationalizedInvestigations").trim(),
            medicalReferences = root.optString("medicalReferences").trim(),
            differentialDiagnoses = stringList(root.optJSONArray("differentialDiagnoses")),
            missingPriorityItems = priorityItems(root.optJSONArray("missingPriorityItems")),
            activeResearchLinks = researchLinks(root.optJSONArray("activeResearchLinks")),
            providerLabel = PROVIDER_LABEL,
            isProse = isProse,
            canonChapters = chapterTitles(root.optJSONArray("campbell_chapters"))
        ).takeIf {
            it.clinicalAssessment.isNotBlank() || it.radiologicalFindings.isNotBlank() ||
                it.differentialDiagnoses.isNotEmpty()
        }
    }

    private fun stringList(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        val out = ArrayList<String>(array.length())
        for (i in 0 until array.length()) {
            val text = array.optString(i).trim()
            if (text.isNotBlank()) out.add(text)
        }
        return out
    }

    private fun priorityItems(array: JSONArray?): List<RemoteCaseReading.PriorityItem> {
        if (array == null) return emptyList()
        val out = ArrayList<RemoteCaseReading.PriorityItem>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i)
            if (obj != null) {
                val item = obj.optString("item").trim()
                if (item.isNotBlank()) {
                    out.add(RemoteCaseReading.PriorityItem(item = item, priority = obj.optString("priority").trim()))
                }
            } else {
                val text = array.optString(i).trim()
                if (text.isNotBlank()) out.add(RemoteCaseReading.PriorityItem(item = text, priority = ""))
            }
        }
        return out
    }

    private fun researchLinks(array: JSONArray?): List<CaseResearchLink> {
        if (array == null) return emptyList()
        val out = ArrayList<CaseResearchLink>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val url = obj.optString("url").trim()
            if (url.isBlank()) continue
            out.add(
                CaseResearchLink(
                    title = obj.optString("title").trim().ifBlank { url },
                    url = url,
                    source = obj.optString("source").trim()
                )
            )
        }
        return out
    }

    private fun chapterTitles(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        val out = ArrayList<String>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i)
            val title = (obj?.optString("title") ?: array.optString(i)).trim()
            if (title.isNotBlank()) out.add(title)
        }
        return out
    }
}
