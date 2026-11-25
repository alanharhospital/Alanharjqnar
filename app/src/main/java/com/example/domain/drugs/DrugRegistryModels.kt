package com.example.domain.drugs

import com.example.core.security.ClinicalSecurityGuard
import com.squareup.moshi.Json
import java.util.Locale

enum class DrugFilterCategory(
    val labelEn: String,
    val labelAr: String
) {
    ALL("All", "الكل"),
    ANTIBIOTICS("Antibiotics", "المضادات الحيوية"),
    EMERGENCY_ICU("Emergency / ICU", "الطوارئ والعناية المركزة"),
    ANALGESICS("Analgesics", "المسكنات"),
    CARDIOVASCULAR("Cardiovascular", "القلب والأوعية"),
    RENAL_WARNING("Renal Warning", "تحذير كلوي")
}

enum class PregnancyRiskTier {
    LOW_A,
    MODERATE_B_C,
    HIGH_D_X
}

data class DrugMonograph(
    val id: String,
    @Json(name = "generic_name") val genericName: String,
    @Json(name = "trade_names") val tradeNames: List<String> = emptyList(),
    @Json(name = "drug_class") val drugClass: String,
    val indications: List<String> = emptyList(),
    @Json(name = "adult_dosage") val adultDosage: String,
    @Json(name = "pediatric_dosage") val pediatricDosage: String,
    @Json(name = "renal_adjustment") val renalAdjustment: String,
    @Json(name = "pregnancy_category") val pregnancyCategory: String,
    val contraindications: List<String> = emptyList(),
    @Json(name = "black_box_warning") val blackBoxWarning: String? = null,
    @Json(name = "adverse_effects") val adverseEffects: List<String> = emptyList(),
    @Json(name = "reference_source") val referenceSource: String
) {
    val normalizedPregnancyCategory: String
        get() = pregnancyCategory.trim().uppercase(Locale.ROOT).ifEmpty { "C" }

    val pregnancyRiskTier: PregnancyRiskTier
        get() = when (normalizedPregnancyCategory) {
            "A" -> PregnancyRiskTier.LOW_A
            "D", "X" -> PregnancyRiskTier.HIGH_D_X
            else -> PregnancyRiskTier.MODERATE_B_C
        }

    val hasRenalWarning: Boolean
        get() {
            val lower = renalAdjustment.lowercase(Locale.ROOT)
            return lower.contains("renal warning") ||
                lower.contains("crcl") ||
                lower.contains("nephrotoxic") ||
                lower.contains("reduce dose") ||
                lower.contains("accumulates") ||
                lower.contains("extend interval")
        }

    fun matchesCategory(category: DrugFilterCategory): Boolean {
        val cls = drugClass.lowercase(Locale.ROOT)
        return when (category) {
            DrugFilterCategory.ALL -> true
            DrugFilterCategory.ANTIBIOTICS ->
                cls.contains("antibacterial") || cls.contains("antibiotic") || cls.contains("cephalosporin") ||
                    cls.contains("carbapenem") || cls.contains("glycopeptide") || cls.contains("beta-lactam")
            DrugFilterCategory.EMERGENCY_ICU ->
                cls.contains("emergency") || cls.contains("icu") || cls.contains("vasopressor") ||
                    cls.contains("inotrope") || cls.contains("catecholamine") || cls.contains("respiratory") ||
                    cls.contains("sedative")
            DrugFilterCategory.ANALGESICS ->
                cls.contains("analgesic") || cls.contains("opioid") || cls.contains("antipyretic")
            DrugFilterCategory.CARDIOVASCULAR ->
                cls.contains("cardiovascular") || cls.contains("diuretic") || cls.contains("anticoagulant") ||
                    cls.contains("vasopressor") || cls.contains("inotrope") || cls.contains("antiarrhythmic")
            DrugFilterCategory.RENAL_WARNING -> hasRenalWarning
        }
    }

    fun formatForClipboard(): String {
        val rawText = buildString {
            appendLine("AL-ANHAR CLINICAL DRUG MONOGRAPH (${id})")
            appendLine("Generic Name: $genericName")
            if (tradeNames.isNotEmpty()) {
                appendLine("Trade Names: ${tradeNames.joinToString(", ")}")
            }
            appendLine("Class: $drugClass")
            appendLine("Pregnancy Category: $normalizedPregnancyCategory")
            if (!blackBoxWarning.isNullOrBlank()) {
                appendLine("BLACK BOX WARNING: $blackBoxWarning")
            }
            appendLine()
            appendLine("INDICATIONS:")
            indications.forEach { appendLine("- $it") }
            appendLine()
            appendLine("ADULT DOSAGE:")
            appendLine(adultDosage)
            appendLine()
            appendLine("PEDIATRIC DOSAGE:")
            appendLine(pediatricDosage)
            appendLine()
            appendLine("RENAL ADJUSTMENT:")
            appendLine(renalAdjustment)
            if (contraindications.isNotEmpty()) {
                appendLine()
                appendLine("CONTRAINDICATIONS:")
                contraindications.forEach { appendLine("- $it") }
            }
            if (adverseEffects.isNotEmpty()) {
                appendLine()
                appendLine("ADVERSE EFFECTS:")
                adverseEffects.forEach { appendLine("- $it") }
            }
            appendLine()
            appendLine("Reference: $referenceSource")
        }.trimEnd()
        return ClinicalSecurityGuard.deIdentifyPatientText(rawText)
    }
}
