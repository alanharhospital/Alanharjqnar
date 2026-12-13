package com.example.domain.clinical.model

import com.example.core.clinical.ClinicalTopicFamily
import org.json.JSONArray
import org.json.JSONObject

/**
 * EXTENDED CLINICAL VAULTS — shared parsing helpers.
 *
 * The four strategic vaults shipped under `assets/clinical_vaults/` are read with the Android-bundled
 * `org.json` parser only (no new Gradle dependency). Every reader is deliberately tolerant: a missing
 * optional field yields a sane default instead of an exception, so a partially curated vault can never
 * crash a screen. Malformed records are skipped by the loader, never surfaced.
 */

/** Reads a string, accepting the first present key of [candidates] (camelCase / snake_case variants). */
internal fun JSONObject.firstString(vararg candidates: String, default: String = ""): String {
    for (key in candidates) {
        if (!has(key) || isNull(key)) continue
        val raw = optString(key, "")
        if (raw.isNotEmpty() && raw != "null") return raw.trim()
    }
    return default
}

/** Reads a string list; tolerates a single string, a JSON array, or a null. */
internal fun JSONObject.firstStringList(vararg candidates: String): List<String> {
    for (key in candidates) {
        if (!has(key) || isNull(key)) continue
        when (val raw = opt(key)) {
            is JSONArray -> {
                val items = ArrayList<String>(raw.length())
                for (index in 0 until raw.length()) {
                    val value = raw.optString(index, "").trim()
                    if (value.isNotEmpty() && value != "null") items.add(value)
                }
                if (items.isNotEmpty()) return items
            }
            is String -> {
                val value = raw.trim()
                if (value.isNotEmpty()) return listOf(value)
            }
            else -> Unit
        }
    }
    return emptyList()
}

internal fun JSONObject.firstInt(vararg candidates: String, default: Int = 0): Int {
    for (key in candidates) {
        if (!has(key) || isNull(key)) continue
        val value = optInt(key, Int.MIN_VALUE)
        if (value != Int.MIN_VALUE) return value
    }
    return default
}

internal fun JSONObject.firstBoolean(vararg candidates: String, default: Boolean = false): Boolean {
    for (key in candidates) {
        if (!has(key) || isNull(key)) continue
        return optBoolean(key, default)
    }
    return default
}

/** Infers the [ClinicalTopicFamily] a syndrome belongs to, from its id/name/specialty text. */
internal fun inferVaultFamily(vararg hints: String): ClinicalTopicFamily {
    val blob = hints.joinToString(" ").lowercase()
    if (blob.isBlank()) return ClinicalTopicFamily.UNKNOWN
    return when {
        blob.contains("malaria") || blob.contains("endocarditis") || blob.contains("fasciitis") ||
            blob.contains("difficile") || blob.contains("clostridioides") || blob.contains("neutropenia") ||
            blob.contains("pneumonia") || blob.contains("sepsis") || blob.contains("infect") ->
            ClinicalTopicFamily.INFECTIOUS
        blob.contains("thrombo") || blob.contains("dvt") || blob.contains("embol") ->
            ClinicalTopicFamily.RESPIRATORY
        // H. pylori / peptic ulcer disease is curated by CURRENT under the GI chapter.
        blob.contains("ulcer") || blob.contains("pylori") || blob.contains("gastritis") ->
            ClinicalTopicFamily.HEPATIC_GI
        // Gout is a crystal arthropathy: no family exists for it, so it stays UNKNOWN and can only
        // be reached by an explicit syndrome-id match — never by borrowing a GI or cardiac deck.
        blob.contains("gout") || blob.contains("arthritis") || blob.contains("arthropathy") ->
            ClinicalTopicFamily.UNKNOWN
        blob.contains("cardio") || blob.contains("stemi") || blob.contains("nstemi") || blob.contains("chest_pain") ->
            ClinicalTopicFamily.CARDIAC
        else -> ClinicalTopicFamily.UNKNOWN
    }
}

/** Extra matching keys (lower-case) derived from a syndrome id: SEVERE_FALCIPARUM_MALARIA -> severe, falciparum, malaria. */
internal fun syndromeIdTokens(syndromeId: String): List<String> =
    syndromeId.split('_', '-', ' ')
        .map { it.trim().lowercase() }
        .filter { it.length >= 3 && it !in VAULT_STOP_TOKENS }

internal val VAULT_STOP_TOKENS: Set<String> = setOf(
    "the", "and", "for", "with", "severe", "acute", "chronic", "score", "syndrome",
    "score_", "pathway", "step", "tree"
)
