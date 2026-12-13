package com.example.domain.drugs

import com.example.core.security.ClinicalSecurityGuard
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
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

@JsonClass(generateAdapter = true)
data class IndicationDoseRule(
    @Json(name = "indication_name_en") val indicationNameEn: String = "",
    @Json(name = "indication_name_ar") val indicationNameAr: String = "",
    @Json(name = "dose_min") val doseMin: Double? = null,
    @Json(name = "dose_max") val doseMax: Double? = null,
    @Json(name = "unit") val unit: String = "",
    @Json(name = "frequency_label") val frequencyLabel: String = "",
    @Json(name = "max_dose_ceiling") val maxDoseCeiling: Double? = null,
    @Json(name = "notes") val notes: String = ""
)

@JsonClass(generateAdapter = true)
data class RenalDoseRule(
    @Json(name = "min_crcl") val minCrCl: Double? = null,
    @Json(name = "max_crcl") val maxCrCl: Double? = null,
    @Json(name = "adjustment_factor_or_dose") val adjustmentFactorOrDose: String = "",
    @Json(name = "interval_recommendation") val intervalRecommendation: String = ""
)

@JsonClass(generateAdapter = true)
data class DosingCalculatorSpec(
    @Json(name = "weight_basis") val weightBasis: String = "ACTUAL",
    @Json(name = "supported_age_groups") val supportedAgeGroups: List<String> = emptyList(),
    @Json(name = "default_dose_min") val defaultDoseMin: Double? = null,
    @Json(name = "default_dose_max") val defaultDoseMax: Double? = null,
    @Json(name = "dose_unit") val doseUnit: String = "",
    @Json(name = "frequency_hours") val frequencyHours: Int? = null,
    @Json(name = "max_single_dose") val maxSingleDose: Double? = null,
    @Json(name = "max_daily_dose") val maxDailyDose: Double? = null,
    @Json(name = "indication_dosing_rules") val indicationDosingRules: List<IndicationDoseRule> = emptyList(),
    @Json(name = "renal_thresholds") val renalThresholds: List<RenalDoseRule> = emptyList()
)

@JsonClass(generateAdapter = true)
data class StandardDilutionOption(
    @Json(name = "ampoules_count") val ampoulesCount: Double? = null,
    @Json(name = "total_drug_amount") val totalDrugAmount: String = "",
    @Json(name = "diluent_volume_ml") val diluentVolumeMl: Double? = null,
    @Json(name = "final_volume_ml") val finalVolumeMl: Double? = null,
    @Json(name = "final_concentration_value") val finalConcentrationValue: Double? = null,
    @Json(name = "final_concentration_unit") val finalConcentrationUnit: String = "",
    @Json(name = "access_route") val accessRoute: String = ""
)

@JsonClass(generateAdapter = true)
data class InfusionProtocolSpec(
    @Json(name = "presentation_strength_amount") val presentationStrengthAmount: Double? = null,
    @Json(name = "presentation_strength_unit") val presentationStrengthUnit: String = "",
    @Json(name = "ampoule_volume_ml") val ampouleVolumeMl: Double? = null,
    @Json(name = "compatible_diluents") val compatibleDiluents: List<String> = emptyList(),
    @Json(name = "standard_dilutions") val standardDilutions: List<StandardDilutionOption> = emptyList(),
    @Json(name = "rate_unit_options") val rateUnitOptions: List<String> = emptyList(),
    @Json(name = "min_rate") val minRate: Double? = null,
    @Json(name = "max_rate") val maxRate: Double? = null,
    @Json(name = "titration_step_note") val titrationStepNote: String = ""
)

@JsonClass(generateAdapter = true)
data class ClinicalSourceReference(
    @Json(name = "source_id") val sourceId: String = "",
    @Json(name = "source_title") val sourceTitle: String = "",
    @Json(name = "preparation_and_dilution") val preparationAndDilution: String = "",
    @Json(name = "final_concentration") val finalConcentration: String = "",
    @Json(name = "dosing_range_and_titration") val dosingRangeAndTitration: String = "",
    @Json(name = "max_dose_and_precautions") val maxDoseAndPrecautions: String = ""
)

@JsonClass(generateAdapter = true)
data class MasterRenalStageEntry(
    @Json(name = "crcl_stage") val crclStage: String = "",
    @Json(name = "recommendation_ar") val recommendationAr: String = "",
    @Json(name = "recommendation_en") val recommendationEn: String = ""
)

@JsonClass(generateAdapter = true)
data class DrugMonograph(
    val id: String,
    @Json(name = "generic_name") val genericName: String,
    @Json(name = "trade_names") val tradeNames: List<String> = emptyList(),
    @Json(name = "drug_class") val drugClass: String,
    val indications: List<String> = emptyList(),
    @Json(name = "adult_dosage") val adultDosage: String,
    @Json(name = "pediatric_dosage") val pediatricDosage: String,
    @Json(name = "renal_adjustment") val renalAdjustment: String,
    @Json(name = "pregnancy_category") val pregnancyCategory: String = "",
    val contraindications: List<String> = emptyList(),
    @Json(name = "black_box_warning") val blackBoxWarning: String? = null,
    @Json(name = "adverse_effects") val adverseEffects: List<String> = emptyList(),
    @Json(name = "reference_source") val referenceSource: String,
    @Json(name = "primary_section") val primarySection: String = "GENERAL_WARD",
    @Json(name = "icu_subcategory") val icuSubcategory: String? = null,
    @Json(name = "general_subcategory") val generalSubcategory: String? = null,
    @Json(name = "dosing_calculator_spec") val dosingCalculatorSpec: DosingCalculatorSpec? = null,
    @Json(name = "infusion_protocol_spec") val infusionProtocolSpec: InfusionProtocolSpec? = null,
    @Json(name = "source_comparisons") val sourceComparisons: List<ClinicalSourceReference> = emptyList(),
    @Json(name = "discrepancy_note") val discrepancyNote: String? = null,
    @Json(name = "is_cached") val isCached: Boolean = true,
    @Json(name = "cached_at_label") val cachedAtLabel: String = "Offline ICU Drug Vault",
    @Json(name = "name_ar") val nameAr: String = "",
    @Json(name = "drug_class_ar") val drugClassAr: String = "",
    @Json(name = "indications_ar") val indicationsAr: List<String> = emptyList(),
    @Json(name = "adult_dosage_ar") val adultDosageAr: String = "",
    @Json(name = "is_high_alert") val isHighAlertFlag: Boolean = false,
    @Json(name = "high_alert_warning_ar") val highAlertWarningAr: String? = null,
    @Json(name = "high_alert_warning_en") val highAlertWarningEn: String? = null,
    @Json(name = "dilution_label_ar") val dilutionLabelAr: String = "",
    @Json(name = "dilution_label_en") val dilutionLabelEn: String = "",
    @Json(name = "renal_adjustments") val renalAdjustments: List<MasterRenalStageEntry> = emptyList(),
    @Json(name = "dialysis_note_ar") val dialysisNoteAr: String = "",
    @Json(name = "dialysis_note_en") val dialysisNoteEn: String = "",
    @Json(name = "master_category") val masterCategory: String? = null
) {
    val isHighAlert: Boolean
        get() = isHighAlertFlag || !blackBoxWarning.isNullOrBlank()

    val hasVerifiedPregnancyCategory: Boolean
        get() {
            val cleaned = pregnancyCategory.trim().uppercase(Locale.ROOT)
            return cleaned.isNotEmpty() && cleaned != "N/A" && cleaned != "UNSPECIFIED"
        }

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
            val structuredText = renalAdjustments.joinToString(" ") {
                "${it.crclStage} ${it.recommendationEn} ${it.recommendationAr}"
            }.lowercase(Locale.ROOT)
            val lower = (renalAdjustment + " " + structuredText).lowercase(Locale.ROOT)
            val explicitlyNoAdjustment = (
                lower.contains("no dosage adjustment required") ||
                    lower.contains("no renal dose adjustment required") ||
                    lower.contains("no renal dosage adjustment required") ||
                    lower.contains("no dose reduction required") ||
                    lower.contains("no renal adjustment required") ||
                    lower.contains("no adjustment needed") ||
                    lower.contains("no adjustment for") ||
                    lower.contains("no dose reduction;") ||
                    lower.contains("لا يلزم تعديل") ||
                    lower.contains("لا يتطلب تعديل")
                ) && !lower.contains("reduce") &&
                !lower.contains("50%") &&
                !lower.contains("q12h") &&
                !lower.contains("q24h") &&
                !lower.contains("q36h") &&
                !lower.contains("q48h") &&
                !lower.contains("redose") &&
                !lower.contains("avoid repeat")

            if (explicitlyNoAdjustment && !lower.contains("renal warning")) {
                return false
            }

            return lower.contains("renal warning") ||
                lower.contains("crcl") ||
                lower.contains("nephrotoxic") ||
                lower.contains("reduce dose") ||
                lower.contains("reduce continuous") ||
                lower.contains("reduce repeat") ||
                lower.contains("accumulates") ||
                lower.contains("extend interval") ||
                lower.contains("renal failure") ||
                lower.contains("renal impairment") ||
                lower.contains("50% of unit dose") ||
                lower.contains("redose")
        }

    fun matchesCategory(category: DrugFilterCategory): Boolean {
        val sectionUpper = primarySection.trim().uppercase(Locale.ROOT)
        val icuSubUpper = icuSubcategory?.trim()?.uppercase(Locale.ROOT)
        val genSubLower = generalSubcategory?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val cls = drugClass.lowercase(Locale.ROOT)

        return when (category) {
            DrugFilterCategory.ALL -> true
            DrugFilterCategory.ANTIBIOTICS -> {
                when {
                    sectionUpper == "ANTIMICROBIALS" -> true
                    sectionUpper == "ICU_CRITICAL_CARE" -> false
                    genSubLower.contains("carbapenem") ||
                        genSubLower.contains("cephalosporin") ||
                        genSubLower.contains("glycopeptide") ||
                        genSubLower.contains("penicillin") ||
                        genSubLower.contains("macrolide") ||
                        genSubLower.contains("fluoroquinolone") ||
                        genSubLower.contains("nitroimidazole") -> true
                    else -> cls.contains("antibacterial") ||
                        cls.contains("antibiotic") ||
                        cls.contains("cephalosporin") ||
                        cls.contains("carbapenem") ||
                        cls.contains("glycopeptide") ||
                        cls.contains("beta-lactam")
                }
            }
            DrugFilterCategory.EMERGENCY_ICU -> {
                when {
                    sectionUpper == "ICU_CRITICAL_CARE" -> true
                    sectionUpper == "ANTIMICROBIALS" -> false
                    !icuSubUpper.isNullOrEmpty() -> true
                    sectionUpper == "GENERAL_WARD" && generalSubcategory != null -> false
                    else -> cls.contains("emergency") ||
                        cls.contains("icu") ||
                        cls.contains("vasopressor") ||
                        cls.contains("inotrope") ||
                        cls.contains("catecholamine") ||
                        cls.contains("respiratory") ||
                        cls.contains("sedative")
                }
            }
            DrugFilterCategory.ANALGESICS -> {
                icuSubUpper == "ANALGESICS" ||
                    cls.contains("analgesic") ||
                    cls.contains("opioid") ||
                    cls.contains("antipyretic")
            }
            DrugFilterCategory.CARDIOVASCULAR -> {
                icuSubUpper in setOf(
                    "VASOPRESSORS",
                    "INOTROPES",
                    "ANTIARRHYTHMICS",
                    "VASODILATORS",
                    "ANTICOAGULANTS_THROMBOLYTICS",
                    "DIURETICS"
                ) ||
                    cls.contains("cardiovascular") ||
                    cls.contains("diuretic") ||
                    cls.contains("anticoagulant") ||
                    cls.contains("vasopressor") ||
                    cls.contains("inotrope") ||
                    cls.contains("antiarrhythmic")
            }
            DrugFilterCategory.RENAL_WARNING -> hasRenalWarning
        }
    }

    fun formatForClipboard(): String {
        val rawText = buildString {
            appendLine("AL-ANHAR CLINICAL DRUG MONOGRAPH (${id})")
            appendLine("Generic Name: $genericName")
            if (nameAr.isNotBlank()) {
                appendLine("Arabic Name: $nameAr")
            }
            if (tradeNames.isNotEmpty()) {
                appendLine("Trade Names: ${tradeNames.joinToString(", ")}")
            }
            appendLine("Section: $primarySection")
            if (!icuSubcategory.isNullOrBlank()) {
                appendLine("ICU Category: $icuSubcategory")
            }
            if (!generalSubcategory.isNullOrBlank()) {
                appendLine("Subcategory: $generalSubcategory")
            }
            appendLine("Class: $drugClass${if (drugClassAr.isNotBlank()) " ($drugClassAr)" else ""}")
            if (hasVerifiedPregnancyCategory) {
                appendLine("Pregnancy Category: $normalizedPregnancyCategory")
            }
            if (!blackBoxWarning.isNullOrBlank()) {
                appendLine("HIGH-ALERT / BLACK BOX WARNING: $blackBoxWarning")
            }
            appendLine()
            appendLine("INDICATIONS:")
            indications.forEach { appendLine("- $it") }
            if (indicationsAr.isNotEmpty()) {
                indicationsAr.forEach { appendLine("- $it") }
            }
            appendLine()
            appendLine("ADULT DOSAGE:")
            appendLine(adultDosage)
            if (adultDosageAr.isNotBlank()) {
                appendLine(adultDosageAr)
            }
            if (dilutionLabelEn.isNotBlank() || dilutionLabelAr.isNotBlank()) {
                appendLine()
                appendLine("IV DILUTION PROTOCOL:")
                if (dilutionLabelEn.isNotBlank()) appendLine(dilutionLabelEn)
                if (dilutionLabelAr.isNotBlank()) appendLine(dilutionLabelAr)
            }
            appendLine()
            appendLine("PEDIATRIC DOSAGE:")
            appendLine(pediatricDosage)
            appendLine()
            appendLine("RENAL ADJUSTMENT:")
            appendLine(renalAdjustment)
            if (renalAdjustments.isNotEmpty()) {
                renalAdjustments.forEach { stage ->
                    appendLine("- ${stage.crclStage}: ${stage.recommendationEn}${if (stage.recommendationAr.isNotBlank()) " (${stage.recommendationAr})" else ""}")
                }
            }
            if (dialysisNoteEn.isNotBlank() || dialysisNoteAr.isNotBlank()) {
                appendLine("DIALYSIS (HD / CRRT):")
                if (dialysisNoteEn.isNotBlank()) appendLine(dialysisNoteEn)
                if (dialysisNoteAr.isNotBlank()) appendLine(dialysisNoteAr)
            }
            if (sourceComparisons.isNotEmpty()) {
                appendLine()
                appendLine("ICU REFERENCE SOURCES:")
                sourceComparisons.forEach { src ->
                    appendLine("[${src.sourceId}] ${src.sourceTitle}")
                    appendLine("  Preparation/Dilution: ${src.preparationAndDilution}")
                    appendLine("  Concentration: ${src.finalConcentration}")
                    appendLine("  Dosing/Titration: ${src.dosingRangeAndTitration}")
                    if (src.maxDoseAndPrecautions.isNotBlank()) {
                        appendLine("  Max Dose/Precautions: ${src.maxDoseAndPrecautions}")
                    }
                }
            }
            if (!discrepancyNote.isNullOrBlank()) {
                appendLine()
                appendLine("SOURCE DISCREPANCY NOTE:")
                appendLine(discrepancyNote)
            }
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
