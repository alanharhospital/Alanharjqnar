package com.example.domain.clinical.model

import com.example.core.clinical.ClinicalTopicFamily
import org.json.JSONObject

/**
 * EXTENDED CLINICAL VAULTS — CURRENT Medical Diagnosis & Treatment (CMDT) capsule.
 *
 * Source asset: `assets/clinical_vaults/current_medical_diagnosis_vault.json` → `capsules[]`.
 * This is the "quick diagnosis" deck used by ambulatory / clinic workflows.
 */
data class CurrentCapsule(
    val syndromeId: String,
    val nameAr: String,
    val nameEn: String,
    val chapter: String,
    val essentialsOfDiagnosis: List<String>,
    val firstLineTherapy: List<String>,
    val clinicalPearl: String,
    val family: ClinicalTopicFamily = ClinicalTopicFamily.UNKNOWN,
    val specialty: String = "AMBULATORY_INTERNAL_MED",
    val sourceReference: String = "CURRENT CMDT"
) {
    fun title(isArabic: Boolean): String = if (isArabic) nameAr.ifBlank { nameEn } else nameEn.ifBlank { nameAr }

    val matchKeys: List<String>
        get() = (syndromeIdTokens(syndromeId) +
            nameEn.lowercase().split(' ', '/', ',') +
            nameAr.split(' ', '/', '،'))
            .map { it.trim().lowercase() }
            .filter { it.length >= 3 }
            .distinct()

    /** Ready-to-render quick-diagnosis body. */
    fun protocolBody(isArabic: Boolean): String = buildString {
        if (isArabic) {
            if (essentialsOfDiagnosis.isNotEmpty()) {
                appendLine("• خلاصة التشخيص (${chapter}):")
                essentialsOfDiagnosis.forEach { appendLine("   - $it") }
            }
            if (firstLineTherapy.isNotEmpty()) {
                appendLine("• العلاج الأولي:")
                firstLineTherapy.forEach { appendLine("   - $it") }
            }
            if (clinicalPearl.isNotBlank()) appendLine("• لؤلؤة سريرية: $clinicalPearl")
        } else {
            if (essentialsOfDiagnosis.isNotEmpty()) {
                appendLine("• Essentials of diagnosis ($chapter):")
                essentialsOfDiagnosis.forEach { appendLine("   - $it") }
            }
            if (firstLineTherapy.isNotEmpty()) {
                appendLine("• First-line therapy:")
                firstLineTherapy.forEach { appendLine("   - $it") }
            }
            if (clinicalPearl.isNotBlank()) appendLine("• Clinical pearl: $clinicalPearl")
        }
    }.trim()

    companion object {
        fun fromJson(json: JSONObject): CurrentCapsule {
            val id = json.firstString("syndromeId", "syndrome_id", "id")
            val nameEn = json.firstString("nameEn", "name_en")
            val nameAr = json.firstString("nameAr", "name_ar")
            val specialty = json.firstString("specialty", default = "AMBULATORY_INTERNAL_MED")
            return CurrentCapsule(
                syndromeId = id,
                nameAr = nameAr,
                nameEn = nameEn,
                chapter = json.firstString("chapter", "chapterRef", "chapter_reference"),
                essentialsOfDiagnosis = json.firstStringList(
                    "essentialsOfDiagnosis",
                    "essentials_of_diagnosis",
                    "diagnosisEssentials"
                ),
                firstLineTherapy = json.firstStringList(
                    "firstLineTherapy",
                    "first_line_therapy",
                    "initialTherapy"
                ),
                clinicalPearl = json.firstString("clinicalPearl", "clinical_pearl", "pearl"),
                family = inferVaultFamily(id, nameEn, specialty),
                specialty = specialty,
                sourceReference = json.firstString("source", default = "CURRENT CMDT")
            )
        }
    }
}
