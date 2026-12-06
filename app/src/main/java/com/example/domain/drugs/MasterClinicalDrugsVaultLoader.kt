package com.example.domain.drugs

import android.content.Context
import com.example.core.security.ClinicalSecurityGuard
import com.squareup.moshi.JsonReader
import java.io.File
import java.io.InputStream
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okio.buffer
import okio.source

/**
 * Streaming lazy Moshi [JsonReader] loader for `app/src/main/assets/master_clinical_drugs_vault.json`
 * (`ICU-DRUG-01`..`ICU-DRUG-24`), executing on [Dispatchers.IO] with [withTimeoutOrNull] Zero-Hang guard.
 */
object MasterClinicalDrugsVaultLoader {

    const val ASSET_FILE_NAME = "master_clinical_drugs_vault.json"
    private const val IO_TIMEOUT_MS = 10_000L

    @Volatile
    private var cachedMasterDrugs: List<DrugMonograph>? = null

    private val lock = Any()

    suspend fun loadFromAssetsOnIo(
        context: Context? = null,
        assetFileName: String = ASSET_FILE_NAME
    ): List<DrugMonograph> {
        cachedMasterDrugs?.let { if (it.isNotEmpty()) return it }
        return withContext(Dispatchers.IO) {
            withTimeoutOrNull(IO_TIMEOUT_MS) {
                synchronized(lock) {
                    cachedMasterDrugs?.let { if (it.isNotEmpty()) return@synchronized it }
                    val parsed = openAssetOrFallbackStream(context, assetFileName)?.use { stream ->
                        parseFromStream(stream)
                    }.orEmpty()
                    if (parsed.isNotEmpty()) {
                        cachedMasterDrugs = parsed
                    }
                    parsed
                }
            } ?: emptyList()
        }
    }

    fun parseFromStream(inputStream: InputStream): List<DrugMonograph> {
        return ClinicalSecurityGuard.safeExecute(fallback = emptyList()) {
            val results = mutableListOf<DrugMonograph>()
            var vaultName = "Al-Anhar Master ICU Clinical Drugs Vault"
            var vaultRef = "Handbook of Drugs in Intensive Care (7E)"

            JsonReader.of(inputStream.source().buffer()).use { reader ->
                if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) return@safeExecute emptyList()
                reader.beginObject()
                while (reader.hasNext()) {
                    when (reader.nextName()) {
                        "vault_name" -> vaultName = reader.nextStringSafe()
                        "reference" -> vaultRef = reader.nextStringSafe()
                        "drugs" -> {
                            if (reader.peek() == JsonReader.Token.BEGIN_ARRAY) {
                                reader.beginArray()
                                while (reader.hasNext()) {
                                    readSingleDrug(reader, vaultName, vaultRef)?.let { results.add(it) }
                                }
                                reader.endArray()
                            } else {
                                reader.skipValue()
                            }
                        }
                        else -> reader.skipValue()
                    }
                }
                reader.endObject()
            }
            results
        }
    }

    private fun readSingleDrug(
        reader: JsonReader,
        vaultName: String,
        vaultRef: String
    ): DrugMonograph? {
        if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
            reader.skipValue()
            return null
        }
        var id = ""
        var genericName = ""
        var nameAr = ""
        var tradeNames = emptyList<String>()
        var category = ""
        var drugClassEn = ""
        var drugClassAr = ""
        var isHighAlert = false
        var highAlertWarningAr: String? = null
        var highAlertWarningEn: String? = null
        var indicationsEn = emptyList<String>()
        var indicationsAr = emptyList<String>()
        var standardDoseAr = ""
        var standardDoseEn = ""
        var isContinuousInfusion = false
        var dilutionLabelAr = ""
        var dilutionLabelEn = ""
        var drugAmountMg: Double? = null
        var bagVolumeMl: Double? = null
        var concentrationMcgMl: Double? = null
        var doseUnit = "mcg/kg/min"
        var minDose: Double? = null
        var maxDose: Double? = null
        var defaultDose: Double? = null
        var renalAdjustments = emptyList<MasterRenalStageEntry>()
        var dialysisNoteAr = ""
        var dialysisNoteEn = ""
        var referenceSource = ""

        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "id" -> id = reader.nextStringSafe()
                "generic_name" -> genericName = reader.nextStringSafe()
                "name_ar" -> nameAr = reader.nextStringSafe()
                "trade_names" -> tradeNames = reader.nextStringListSafe()
                "category" -> category = reader.nextStringSafe()
                "drug_class_en" -> drugClassEn = reader.nextStringSafe()
                "drug_class_ar" -> drugClassAr = reader.nextStringSafe()
                "is_high_alert" -> isHighAlert = reader.nextBooleanSafe()
                "high_alert_warning_ar" -> highAlertWarningAr = reader.nextStringOrNullSafe()
                "high_alert_warning_en" -> highAlertWarningEn = reader.nextStringOrNullSafe()
                "indications_en" -> indicationsEn = reader.nextStringListSafe()
                "indications_ar" -> indicationsAr = reader.nextStringListSafe()
                "standard_dose_ar" -> standardDoseAr = reader.nextStringSafe()
                "standard_dose_en" -> standardDoseEn = reader.nextStringSafe()
                "is_continuous_infusion" -> isContinuousInfusion = reader.nextBooleanSafe()
                "dilution_label_ar" -> dilutionLabelAr = reader.nextStringSafe()
                "dilution_label_en" -> dilutionLabelEn = reader.nextStringSafe()
                "drug_amount_mg" -> drugAmountMg = reader.nextDoubleOrNullSafe()
                "bag_volume_ml" -> bagVolumeMl = reader.nextDoubleOrNullSafe()
                "concentration_mcg_ml" -> concentrationMcgMl = reader.nextDoubleOrNullSafe()
                "dose_unit" -> doseUnit = reader.nextStringSafe().ifBlank { "mcg/kg/min" }
                "min_dose_mcg_kg_min" -> minDose = reader.nextDoubleOrNullSafe()
                "max_dose_mcg_kg_min" -> maxDose = reader.nextDoubleOrNullSafe()
                "default_dose_mcg_kg_min" -> defaultDose = reader.nextDoubleOrNullSafe()
                "renal_adjustments" -> renalAdjustments = reader.nextRenalAdjustmentsListSafe()
                "dialysis_note_ar" -> dialysisNoteAr = reader.nextStringSafe()
                "dialysis_note_en" -> dialysisNoteEn = reader.nextStringSafe()
                "reference_source" -> referenceSource = reader.nextStringSafe()
                else -> reader.skipValue()
            }
        }
        reader.endObject()

        if (id.isBlank() || genericName.isBlank()) return null

        val (primarySection, icuSubcategory, generalSubcategory) = mapClassification(
            category = category,
            genericName = genericName,
            drugClassEn = drugClassEn
        )

        val resolvedRef = referenceSource.ifBlank { vaultRef }
        val concValue = concentrationMcgMl ?: 100.0
        val totalAmountStr = drugAmountMg?.let { mg ->
            if (mg >= 1000.0) "${String.format(Locale.US, "%.1f", mg / 1000.0)} g"
            else "${String.format(Locale.US, "%.1f", mg)} mg"
        } ?: "Standard ICU Dilution"

        val renalSummary = buildString {
            if (renalAdjustments.isNotEmpty()) {
                append(
                    renalAdjustments.joinToString(" | ") { stage ->
                        val rec = stage.recommendationEn.ifBlank { stage.recommendationAr }
                        "${stage.crclStage}: $rec"
                    }
                )
            }
            if (dialysisNoteEn.isNotBlank()) {
                if (isNotEmpty()) append(" • ")
                append(dialysisNoteEn)
            } else if (dialysisNoteAr.isNotBlank()) {
                if (isNotEmpty()) append(" • ")
                append(dialysisNoteAr)
            }
        }.ifBlank { "Monitor renal clearance and adjust per institutional ICU protocol." }

        val combinedBlackBox = if (isHighAlert) {
            listOfNotNull(
                highAlertWarningEn?.takeIf { it.isNotBlank() },
                highAlertWarningAr?.takeIf { it.isNotBlank() }
            ).joinToString("\n").ifBlank { null }
        } else {
            null
        }

        val contraindicationsList = buildList {
            if (!isHighAlert) {
                highAlertWarningEn?.takeIf { it.isNotBlank() }?.let { add(it) }
                highAlertWarningAr?.takeIf { it.isNotBlank() }?.let { add(it) }
            }
        }

        val sourceComp = ClinicalSourceReference(
            sourceId = "MASTER_ICU_VAULT",
            sourceTitle = resolvedRef,
            preparationAndDilution = dilutionLabelEn.ifBlank { dilutionLabelAr },
            finalConcentration = "${String.format(Locale.US, "%.1f", concValue)} mcg/mL",
            dosingRangeAndTitration = standardDoseEn.ifBlank { standardDoseAr },
            maxDoseAndPrecautions = highAlertWarningEn ?: highAlertWarningAr.orEmpty()
        )

        val renalRules = renalAdjustments.mapNotNull { entry ->
            val stageLower = entry.crclStage.lowercase(Locale.ROOT)
            val numbers = Regex("(\\d+)").findAll(stageLower).mapNotNull { it.groupValues[1].toDoubleOrNull() }.toList()
            val (minCr, maxCr) = when {
                stageLower.contains(">") && numbers.isNotEmpty() -> numbers.first() to null
                stageLower.contains("<") && numbers.isNotEmpty() -> null to numbers.first()
                numbers.size >= 2 -> numbers[0] to numbers[1]
                else -> null to null
            }
            RenalDoseRule(
                minCrCl = minCr,
                maxCrCl = maxCr,
                adjustmentFactorOrDose = entry.recommendationEn.ifBlank { entry.recommendationAr },
                intervalRecommendation = entry.crclStage
            )
        }

        val weightBasis = if (genericName.contains("Gentamicin", ignoreCase = true) ||
            genericName.contains("Vancomycin", ignoreCase = true)
        ) "IBW_OR_ACTUAL" else "ACTUAL"

        val infusionSpec = if (isContinuousInfusion || concentrationMcgMl != null) {
            InfusionProtocolSpec(
                presentationStrengthAmount = drugAmountMg,
                presentationStrengthUnit = "mg",
                ampouleVolumeMl = bagVolumeMl,
                compatibleDiluents = listOf("NS 0.9%", "D5W"),
                standardDilutions = listOf(
                    StandardDilutionOption(
                        totalDrugAmount = totalAmountStr,
                        diluentVolumeMl = bagVolumeMl,
                        finalVolumeMl = bagVolumeMl,
                        finalConcentrationValue = concValue,
                        finalConcentrationUnit = "mcg/mL",
                        accessRoute = if (dilutionLabelEn.contains("central", ignoreCase = true) ||
                            highAlertWarningEn.orEmpty().contains("central", ignoreCase = true)
                        ) "Central Venous Line (CVC)" else "Dedicated IV / Standard Route"
                    )
                ),
                rateUnitOptions = listOf(doseUnit, "mg/kg/hr").distinct(),
                minRate = minDose,
                maxRate = maxDose,
                titrationStepNote = standardDoseEn.ifBlank { standardDoseAr }
            )
        } else {
            null
        }

        return DrugMonograph(
            id = id,
            genericName = genericName,
            tradeNames = tradeNames,
            drugClass = drugClassEn.ifBlank { drugClassAr },
            indications = indicationsEn.ifEmpty { indicationsAr },
            adultDosage = standardDoseEn.ifBlank { standardDoseAr },
            pediatricDosage = "Verify pediatric/neonatal weight-based ICU ceiling in institutional protocol.",
            renalAdjustment = renalSummary,
            pregnancyCategory = "",
            contraindications = contraindicationsList,
            blackBoxWarning = combinedBlackBox,
            adverseEffects = listOfNotNull(
                highAlertWarningEn?.takeIf { it.isNotBlank() },
                highAlertWarningAr?.takeIf { it.isNotBlank() }
            ),
            referenceSource = resolvedRef,
            primarySection = primarySection,
            icuSubcategory = icuSubcategory,
            generalSubcategory = generalSubcategory,
            dosingCalculatorSpec = DosingCalculatorSpec(
                weightBasis = weightBasis,
                defaultDoseMin = defaultDose ?: minDose,
                defaultDoseMax = maxDose,
                doseUnit = doseUnit,
                renalThresholds = renalRules
            ),
            infusionProtocolSpec = infusionSpec,
            sourceComparisons = listOf(sourceComp),
            isCached = true,
            cachedAtLabel = vaultName,
            nameAr = nameAr,
            drugClassAr = drugClassAr,
            indicationsAr = indicationsAr,
            adultDosageAr = standardDoseAr,
            isHighAlertFlag = isHighAlert,
            highAlertWarningAr = highAlertWarningAr,
            highAlertWarningEn = highAlertWarningEn,
            dilutionLabelAr = dilutionLabelAr,
            dilutionLabelEn = dilutionLabelEn,
            renalAdjustments = renalAdjustments,
            dialysisNoteAr = dialysisNoteAr,
            dialysisNoteEn = dialysisNoteEn,
            masterCategory = category.ifBlank { null }
        )
    }

    private fun mapClassification(
        category: String,
        genericName: String,
        drugClassEn: String
    ): Triple<String, String?, String?> {
        val catUpper = category.trim().uppercase(Locale.ROOT)
        val lowerName = (genericName + " " + drugClassEn).lowercase(Locale.ROOT)
        return when (catUpper) {
            "ANTIDOTES_REVERSAL" -> Triple("ICU_CRITICAL_CARE", "ANTIDOTES_REVERSAL", null)
            "RESPIRATORY_INHALATION" -> Triple("ICU_CRITICAL_CARE", "BRONCHODILATORS", null)
            "ANTIBIOTICS_RENAL" -> Triple("ANTIMICROBIALS", null, "ICU Renal-Adjusted Antimicrobials")
            "CARDIOVASCULAR_ACLS" -> {
                val sub = when {
                    lowerName.contains("nitroglycerin") || lowerName.contains("vasodilator") -> "VASODILATORS"
                    else -> "ANTIARRHYTHMICS"
                }
                Triple("ICU_CRITICAL_CARE", sub, null)
            }
            "CRITICAL_INFUSIONS" -> {
                val sub = when {
                    lowerName.contains("norepinephrine") || lowerName.contains("noradrenaline") ||
                        lowerName.contains("epinephrine") || lowerName.contains("adrenaline") ||
                        lowerName.contains("dopamine") -> "VASOPRESSORS"
                    lowerName.contains("dobutamine") -> "INOTROPES"
                    else -> "SEDATIVES"
                }
                Triple("ICU_CRITICAL_CARE", sub, null)
            }
            else -> Triple("ICU_CRITICAL_CARE", "SEDATIVES", null)
        }
    }

    private fun openAssetOrFallbackStream(context: Context?, assetName: String): InputStream? {
        if (context != null) {
            runCatching { return context.assets.open(assetName) }
        }
        val candidates = listOf(
            File("app/src/main/assets/$assetName"),
            File("src/main/assets/$assetName"),
            File("/app/app/src/main/assets/$assetName")
        )
        for (file in candidates) {
            if (file.exists() && file.isFile) {
                return file.inputStream()
            }
        }
        return null
    }

    private fun JsonReader.nextStringSafe(): String {
        return when (peek()) {
            JsonReader.Token.STRING -> nextString().trim()
            JsonReader.Token.NUMBER -> nextString().trim()
            JsonReader.Token.NULL -> {
                nextNull<Unit>()
                ""
            }
            else -> {
                skipValue()
                ""
            }
        }
    }

    private fun JsonReader.nextStringOrNullSafe(): String? {
        return nextStringSafe().takeIf { it.isNotBlank() }
    }

    private fun JsonReader.nextBooleanSafe(): Boolean {
        return when (peek()) {
            JsonReader.Token.BOOLEAN -> nextBoolean()
            JsonReader.Token.STRING -> nextString().trim().equals("true", ignoreCase = true)
            else -> {
                skipValue()
                false
            }
        }
    }

    private fun JsonReader.nextDoubleOrNullSafe(): Double? {
        return when (peek()) {
            JsonReader.Token.NUMBER -> runCatching { nextDouble() }.getOrNull()
            JsonReader.Token.STRING -> nextString().trim().toDoubleOrNull()
            else -> {
                skipValue()
                null
            }
        }
    }

    private fun JsonReader.nextStringListSafe(): List<String> {
        if (peek() != JsonReader.Token.BEGIN_ARRAY) {
            skipValue()
            return emptyList()
        }
        val items = mutableListOf<String>()
        beginArray()
        while (hasNext()) {
            val v = nextStringSafe()
            if (v.isNotEmpty()) items.add(v)
        }
        endArray()
        return items
    }

    private fun JsonReader.nextRenalAdjustmentsListSafe(): List<MasterRenalStageEntry> {
        if (peek() != JsonReader.Token.BEGIN_ARRAY) {
            skipValue()
            return emptyList()
        }
        val items = mutableListOf<MasterRenalStageEntry>()
        beginArray()
        while (hasNext()) {
            if (peek() != JsonReader.Token.BEGIN_OBJECT) {
                skipValue()
                continue
            }
            var stage = ""
            var recAr = ""
            var recEn = ""
            beginObject()
            while (hasNext()) {
                when (nextName()) {
                    "crcl_stage" -> stage = nextStringSafe()
                    "recommendation_ar" -> recAr = nextStringSafe()
                    "recommendation_en" -> recEn = nextStringSafe()
                    else -> skipValue()
                }
            }
            endObject()
            if (stage.isNotBlank() || recEn.isNotBlank() || recAr.isNotBlank()) {
                items.add(MasterRenalStageEntry(crclStage = stage, recommendationAr = recAr, recommendationEn = recEn))
            }
        }
        endArray()
        return items
    }
}
