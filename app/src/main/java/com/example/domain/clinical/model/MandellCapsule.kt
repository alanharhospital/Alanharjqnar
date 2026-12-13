package com.example.domain.clinical.model

import com.example.core.clinical.ClinicalTopicFamily
import org.json.JSONObject

/**
 * EXTENDED CLINICAL VAULTS — Mandell (Mandell, Douglas, and Bennett's Principles and Practice of
 * Infectious Diseases, 10th Ed) capsule.
 *
 * Source asset: `assets/clinical_vaults/mandell_infectious_pearls_vault.json` → `capsules[]`.
 */
data class MandellCapsule(
    val syndromeId: String,
    val nameAr: String,
    val nameEn: String,
    val chapter: String,
    val diagnosticCriteria: String,
    val empiricAntimicrobialRegimen: List<String>,
    val treatmentDuration: String,
    val antimicrobialStewardshipAlert: String,
    /** Family used by the Topic-Scope Guard so a Mandell deck can never attach to an unrelated topic. */
    val family: ClinicalTopicFamily = ClinicalTopicFamily.INFECTIOUS,
    val specialty: String = "INFECTIOUS_DISEASES",
    val sourceReference: String = "Mandell 10th Ed"
) {
    /** Display title honouring the active language. */
    fun title(isArabic: Boolean): String = if (isArabic) nameAr.ifBlank { nameEn } else nameEn.ifBlank { nameAr }

    /** Every lower-case key usable for topic matching (id tokens, names, chapter). */
    val matchKeys: List<String>
        get() = (syndromeIdTokens(syndromeId) +
            nameEn.lowercase().split(' ', '/', ',') +
            nameAr.split(' ', '/', '،'))
            .map { it.trim().lowercase() }
            .filter { it.length >= 3 }
            .distinct()

    /** Ready-to-render protocol body for the case reports / guideline cards. */
    fun protocolBody(isArabic: Boolean): String = buildString {
        if (isArabic) {
            if (diagnosticCriteria.isNotBlank()) appendLine("• معايير التشخيص (${chapter}): $diagnosticCriteria")
            if (empiricAntimicrobialRegimen.isNotEmpty()) {
                appendLine("• النظام المضادي التجريبي:")
                empiricAntimicrobialRegimen.forEach { appendLine("   - $it") }
            }
            if (treatmentDuration.isNotBlank()) appendLine("• مدة العلاج: $treatmentDuration")
            if (antimicrobialStewardshipAlert.isNotBlank()) appendLine("• تنبيه ترشيد المضادات: $antimicrobialStewardshipAlert")
        } else {
            if (diagnosticCriteria.isNotBlank()) appendLine("• Diagnostic criteria ($chapter): $diagnosticCriteria")
            if (empiricAntimicrobialRegimen.isNotEmpty()) {
                appendLine("• Empiric antimicrobial regimen:")
                empiricAntimicrobialRegimen.forEach { appendLine("   - $it") }
            }
            if (treatmentDuration.isNotBlank()) appendLine("• Treatment duration: $treatmentDuration")
            if (antimicrobialStewardshipAlert.isNotBlank()) appendLine("• Antimicrobial stewardship alert: $antimicrobialStewardshipAlert")
        }
    }.trim()

    companion object {
        fun fromJson(json: JSONObject): MandellCapsule {
            val id = json.firstString("syndromeId", "syndrome_id", "id")
            val nameEn = json.firstString("nameEn", "name_en")
            val nameAr = json.firstString("nameAr", "name_ar")
            val specialty = json.firstString("specialty", default = "INFECTIOUS_DISEASES")
            return MandellCapsule(
                syndromeId = id,
                nameAr = nameAr,
                nameEn = nameEn,
                chapter = json.firstString("chapter", "chapterRef", "chapter_reference"),
                diagnosticCriteria = json.firstString("diagnosticCriteria", "diagnostic_criteria"),
                empiricAntimicrobialRegimen = json.firstStringList(
                    "empiricAntimicrobialRegimen",
                    "empiric_antimicrobial_regimen",
                    "regimen"
                ),
                treatmentDuration = json.firstString("treatmentDuration", "treatment_duration"),
                antimicrobialStewardshipAlert = json.firstString(
                    "antimicrobialStewardshipAlert",
                    "antimicrobial_stewardship_alert",
                    "stewardshipAlert"
                ),
                family = inferVaultFamily(id, nameEn, specialty),
                specialty = specialty,
                sourceReference = json.firstString("source", default = "Mandell 10th Ed")
            )
        }
    }
}
