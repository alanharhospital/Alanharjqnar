package com.example.domain.clinical.model

import com.example.core.clinical.ClinicalTopicFamily
import org.json.JSONArray
import org.json.JSONObject

/**
 * Brunner & Suddarth's Textbook of Medical-Surgical Nursing, 15th Ed — bedside nursing pearl.
 *
 * Source asset: `assets/clinical_vaults/brunner_nursing_pearls_vault.json` → `pearls[]`.
 *
 * Deliberately shaped as a recognition/action pair rather than a disease monograph: a nurse at the
 * bedside needs "what do I see" and "what do I do before the doctor arrives", in that order. The
 * document carries no dose arithmetic of its own — dose figures stay in the formulary so there is
 * exactly one place a dose can be wrong.
 */
data class BrunnerPearl(
    val pearlId: String,
    val category: String,
    val nameEn: String,
    val nameAr: String,
    val chapter: String,
    val recognitionEn: String,
    val recognitionAr: String,
    val actionEn: String,
    val actionAr: String,
    val criticalThreshold: String,
    val criticalThresholdAr: String,
    val escalationEn: String,
    val escalationAr: String,
    val aliases: List<String>,
    val family: ClinicalTopicFamily = ClinicalTopicFamily.NURSING,
    val sourceReference: String = "Brunner & Suddarth 15th Ed"
) {
    fun title(isArabic: Boolean): String = if (isArabic) nameAr.ifBlank { nameEn } else nameEn.ifBlank { nameAr }

    fun recognition(isArabic: Boolean): String = if (isArabic) recognitionAr.ifBlank { recognitionEn } else recognitionEn

    fun action(isArabic: Boolean): String = if (isArabic) actionAr.ifBlank { actionEn } else actionEn

    fun threshold(isArabic: Boolean): String = if (isArabic) criticalThresholdAr.ifBlank { criticalThreshold } else criticalThreshold

    fun escalation(isArabic: Boolean): String = if (isArabic) escalationAr.ifBlank { escalationEn } else escalationEn

    /**
     * Entity keys used by topic matching and by the assistant's token intersection.
     *
     * Aliases are included because a nurse types "chest tube", not "post-operative chest drain";
     * without them the intersection test would reject the one row that answers the question.
     */
    val matchKeys: List<String>
        get() = (syndromeIdTokens(pearlId) +
            nameEn.lowercase().split(' ', '/', ',', '-') +
            nameAr.split(' ', '/', '،') +
            aliases.flatMap { it.lowercase().split(' ', '/', ',', '-') })
            .map { it.trim() }
            .filter { it.length >= 3 }
            .distinct()

    /** Ready-to-render body for report/card surfaces, in the requested language. */
    fun protocolBody(isArabic: Boolean): String = buildString {
        if (isArabic) {
            appendLine("• المرجع: $sourceReference — $chapter")
            if (recognitionAr.isNotBlank()) appendLine("• ما تراه: $recognitionAr")
            if (actionAr.isNotBlank()) appendLine("• ما تفعله: $actionAr")
            if (criticalThresholdAr.isNotBlank()) appendLine("• عتبة التصعيد: $criticalThresholdAr")
            if (escalationAr.isNotBlank()) appendLine("• التصعيد: $escalationAr")
        } else {
            appendLine("• Source: $sourceReference — $chapter")
            if (recognitionEn.isNotBlank()) appendLine("• What you see: $recognitionEn")
            if (actionEn.isNotBlank()) appendLine("• What you do: $actionEn")
            if (criticalThreshold.isNotBlank()) appendLine("• Escalation threshold: $criticalThreshold")
            if (escalationEn.isNotBlank()) appendLine("• Escalate to: $escalationEn")
        }
    }

    companion object {
        /** Tolerant parse: a malformed row is skipped, never thrown. */
        fun fromJson(json: JSONObject): BrunnerPearl = BrunnerPearl(
            pearlId = json.optString("pearlId"),
            category = json.optString("category", "SURGICAL_NURSING"),
            nameEn = json.optString("nameEn"),
            nameAr = json.optString("nameAr"),
            chapter = json.optString("chapter"),
            recognitionEn = json.optString("recognitionEn"),
            recognitionAr = json.optString("recognitionAr"),
            actionEn = json.optString("actionEn"),
            actionAr = json.optString("actionAr"),
            criticalThreshold = json.optString("criticalThreshold"),
            criticalThresholdAr = json.optString("criticalThresholdAr"),
            escalationEn = json.optString("escalationEn"),
            escalationAr = json.optString("escalationAr"),
            aliases = json.optJSONArray("aliases").toStringList()
        )

        private fun JSONArray?.toStringList(): List<String> {
            if (this == null) return emptyList()
            return buildList {
                for (i in 0 until length()) {
                    optString(i).takeIf { it.isNotBlank() }?.let { add(it.trim()) }
                }
            }
        }
    }
}
