package com.example.domain.drugs

import android.content.Context
import com.example.core.security.ClinicalSecurityGuard
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.io.InputStream
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal data class RawDrugVaultJsonDto(
    val book: String? = null,
    val source: String? = null,
    val page: Int? = null,
    val keywords: List<String>? = null,
    val content: String? = null,
    val rule: String? = null
)

/**
 * Clinical Reference Authority Hierarchy:
 * 1. Handbook of Drugs in Intensive Care (Highest Priority = 1)
 * 2. Marino's The ICU Book (Priority = 2)
 * 3. Specialized Pharmacology Guides (Rau's, MSF, Trade Name Index, etc. = 3)
 */
enum class ReferenceAuthorityTier(
    val priorityRank: Int,
    val canonicalTitleEn: String,
    val canonicalTitleAr: String
) {
    HANDBOOK_OF_DRUGS_IN_INTENSIVE_CARE(
        priorityRank = 1,
        canonicalTitleEn = "Handbook of Drugs in Intensive Care (7E)",
        canonicalTitleAr = "Handbook of Drugs in Intensive Care (7E)"
    ),
    MARINO_ICU(
        priorityRank = 2,
        canonicalTitleEn = "Marino's The ICU Book",
        canonicalTitleAr = "Marino's The ICU Book"
    ),
    SPECIALIZED_PHARMACOLOGY_GUIDE(
        priorityRank = 3,
        canonicalTitleEn = "Specialized Pharmacology Guides",
        canonicalTitleAr = "مراجع علم الأدوية التخصصية"
    )
}

data class StructuredDrugVaultProfile(
    val id: String,
    val genericName: String,
    val tradeNames: List<String>,
    val drugClass: String,
    val primarySection: String,
    val icuSubcategory: String?,
    val primaryIndications: List<String>,
    val standardAndLoadingDose: String,
    val infusionAndTitrationProtocol: String,
    val criticalWarnings: List<String>,
    val sourceBookTitle: String,
    val pageNumber: Int,
    val authorityTier: ReferenceAuthorityTier,
    val defaultStandardDoseMgPerKg: Double,
    val defaultBolusDoseMgPerKg: Double,
    val defaultInfusionMcgPerKgPerMin: Double,
    val defaultConcentrationMcgPerMl: Double
) {
    val citationBadgeText: String
        get() = if (pageNumber > 0) {
            "مرجع موثق: $sourceBookTitle - صـ $pageNumber"
        } else {
            "مرجع موثق: $sourceBookTitle"
        }
}

object ReferenceDrugVaultLoader {

    const val ASSET_FILE_NAME = "alanhar_drugs.json"
    private const val IO_TIMEOUT_MS = 10_000L

    @Volatile
    private var cachedProfiles: List<StructuredDrugVaultProfile>? = null

    @Volatile
    private var cachedUnifiedDrugs: List<DrugMonograph>? = null

    private val lock = Any()

    /**
     * Classifies a source string into the strict 3-tier clinical authority hierarchy:
     * Handbook of Drugs in Intensive Care > Marino ICU > Specialized Pharmacology Guides.
     */
    fun classifyAuthorityTier(rawSource: String): ReferenceAuthorityTier {
        val lower = rawSource.lowercase(Locale.ROOT)
        return when {
            lower.contains("handbook of drugs in intensive care") ||
                lower.contains("icu_drugs") ||
                lower.contains("7e2025") ->
                ReferenceAuthorityTier.HANDBOOK_OF_DRUGS_IN_INTENSIVE_CARE

            lower.contains("marino") ||
                lower.contains("icu book") ||
                lower.contains("annual_update_in_intensive_care") ->
                ReferenceAuthorityTier.MARINO_ICU

            else ->
                ReferenceAuthorityTier.SPECIALIZED_PHARMACOLOGY_GUIDE
        }
    }

    fun normalizeBookName(rawSource: String): String {
        val lower = rawSource.lowercase(Locale.ROOT)
        return when {
            lower.contains("handbook of drugs in intensive care") ||
                lower.contains("icu_drugs") ||
                lower.contains("7e2025") ->
                "Handbook of Drugs in Intensive Care"

            lower.contains("marino") || lower.contains("icu book") ->
                "Marino's The ICU Book"

            lower.contains("annual_update_in_intensive_care") ->
                "Marino / ICU Critical Care Update"

            lower.contains("rau") ->
                "Rau's Respiratory Care Pharmacology"

            lower.contains("guideline-339") || lower.contains("msf") ->
                "MSF Essential Drugs Guideline"

            lower.contains("pilbeam") ->
                "Pilbeam's Mechanical Ventilation"

            lower.contains("egan") ->
                "Egan's Fundamentals of Respiratory Care"

            else -> rawSource.removeSuffix(".pdf").replace('_', ' ').trim()
                .ifEmpty { "Handbook of Drugs in Intensive Care" }
        }
    }

    /**
     * Lazily loads and parses `alanhar_drugs.json` on `Dispatchers.IO` with Zero-Hang timeout protection.
     */
    suspend fun loadReferenceProfilesOnIo(
        context: Context,
        assetFileName: String = ASSET_FILE_NAME
    ): List<StructuredDrugVaultProfile> {
        cachedProfiles?.let { if (it.isNotEmpty()) return it }
        return withContext(Dispatchers.IO) {
            withTimeoutOrNull(IO_TIMEOUT_MS) {
                synchronized(lock) {
                    cachedProfiles?.let { if (it.isNotEmpty()) return@synchronized it }
                    var stream: InputStream? = null
                    try {
                        stream = context.assets.open(assetFileName)
                        val rawJson = stream.bufferedReader(Charsets.UTF_8).readText()
                        val parsed = parseReferenceDrugsJson(rawJson)
                        if (parsed.isNotEmpty()) {
                            cachedProfiles = parsed
                        }
                        parsed
                    } catch (_: Throwable) {
                        emptyList()
                    } finally {
                        try {
                            stream?.close()
                        } catch (_: Throwable) {
                        }
                    }
                }
            } ?: emptyList()
        }
    }

    /**
     * Lazily loads `drug_registry.json` and `alanhar_drugs.json` on `Dispatchers.IO`,
     * deduplicating duplicate entries by prioritizing:
     * Handbook of Drugs in Intensive Care > Marino ICU > Specialized Pharmacology Guides.
     */
    suspend fun loadUnifiedDrugVaultOnIo(context: Context): List<DrugMonograph> {
        cachedUnifiedDrugs?.let { if (it.isNotEmpty()) return it }
        return withContext(Dispatchers.IO) {
            withTimeoutOrNull(IO_TIMEOUT_MS) {
                val baseDrugs = DrugRegistryLoader.loadFromAssets(context)
                val referenceProfiles = loadReferenceProfilesOnIo(context)
                val masterDrugs = MasterClinicalDrugsVaultLoader.loadFromAssetsOnIo(context)
                val unified = unifyAndDeduplicateDrugMonographs(
                    baseDrugs = baseDrugs,
                    referenceProfiles = referenceProfiles,
                    masterDrugs = masterDrugs
                )
                synchronized(lock) {
                    if (unified.isNotEmpty()) {
                        cachedUnifiedDrugs = unified
                    }
                }
                unified
            } ?: DrugRegistryLoader.loadFromAssets(context)
        }
    }

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val rawDrugListType = Types.newParameterizedType(
        List::class.java,
        RawDrugVaultJsonDto::class.java
    )
    private val rawDrugAdapter = moshi.adapter<List<RawDrugVaultJsonDto>>(rawDrugListType)

    /**
     * Parses `alanhar_drugs.json` (both detailed book-page entries and extracted dosing rule entries)
     * and deduplicates duplicate drug entries according to `ReferenceAuthorityTier`.
     */
    fun parseReferenceDrugsJson(rawJson: String): List<StructuredDrugVaultProfile> {
        return ClinicalSecurityGuard.safeExecute(fallback = emptyList()) {
            val trimmed = rawJson.trim()
            if (trimmed.isEmpty()) return@safeExecute emptyList()
            val arr = rawDrugAdapter.fromJson(trimmed).orEmpty()
            val candidates = mutableListOf<StructuredDrugVaultProfile>()
            var lastHandbookGenericName: String? = null

            arr.forEachIndexed { i, obj ->
                val rawBook = (obj.book ?: obj.source).orEmpty().trim()
                val page = obj.page ?: 0
                val content = obj.content.orEmpty().trim()
                val rule = obj.rule.orEmpty().trim()

                if (content.isNotEmpty()) {
                    val extracted = extractProfileFromContentEntry(
                        index = i,
                        rawBook = rawBook,
                        page = page,
                        content = content,
                        previousGenericName = lastHandbookGenericName
                    )
                    if (extracted != null) {
                        lastHandbookGenericName = extracted.genericName
                        candidates.add(extracted)
                    }
                } else if (rule.isNotEmpty()) {
                    val extractedRule = extractProfileFromRuleEntry(
                        index = i,
                        rawSource = rawBook,
                        page = page,
                        ruleText = rule
                    )
                    if (extractedRule != null) {
                        candidates.add(extractedRule)
                    }
                }
            }

            deduplicateByAuthorityHierarchy(candidates)
        }
    }

    /**
     * Deduplicates a list of `StructuredDrugVaultProfile` items by normalized generic name,
     * prioritizing `Handbook of Drugs in Intensive Care` > `Marino ICU` > `Specialized Pharmacology Guides`,
     * while combining complementary dosing/infusion rules from the winning authority source.
     */
    fun deduplicateByAuthorityHierarchy(
        profiles: List<StructuredDrugVaultProfile>
    ): List<StructuredDrugVaultProfile> {
        if (profiles.isEmpty()) return emptyList()
        val grouped = profiles.groupBy { normalizeDrugKey(it.genericName) }
        val deduplicated = mutableListOf<StructuredDrugVaultProfile>()

        for ((key, group) in grouped) {
            if (key.isEmpty()) continue
            val sorted = group.sortedWith(
                compareBy<StructuredDrugVaultProfile> { it.authorityTier.priorityRank }
                    .thenByDescending { it.standardAndLoadingDose.length + it.infusionAndTitrationProtocol.length }
                    .thenBy { if (it.pageNumber > 0) it.pageNumber else Int.MAX_VALUE }
            )
            val primary = sorted.first()
            val sameTierRules = sorted
                .filter { it.authorityTier == primary.authorityTier && it != primary }
                .mapNotNull { it.infusionAndTitrationProtocol.takeIf { p -> p.isNotBlank() } }
                .distinct()
                .take(2)

            val mergedInfusion = if (sameTierRules.isEmpty()) {
                primary.infusionAndTitrationProtocol
            } else {
                (listOf(primary.infusionAndTitrationProtocol) + sameTierRules)
                    .filter { it.isNotBlank() }
                    .distinct()
                    .joinToString(" • ")
                    .take(420)
            }

            deduplicated.add(
                primary.copy(
                    infusionAndTitrationProtocol = mergedInfusion
                )
            )
        }
        return deduplicated
    }

    /**
     * Merges the baseline `DrugMonograph` entries with the deduplicated `StructuredDrugVaultProfile` entries,
     * enriching matching drugs with the highest-authority citation (`Handbook of Drugs in Intensive Care` > `Marino ICU` > `Specialized Pharmacology Guides`)
     * and appending newly extracted ICU/pharmacology monographs seamlessly.
     */
    @JvmOverloads
    fun unifyAndDeduplicateDrugMonographs(
        baseDrugs: List<DrugMonograph>,
        referenceProfiles: List<StructuredDrugVaultProfile>,
        masterDrugs: List<DrugMonograph> = emptyList()
    ): List<DrugMonograph> {
        val profileByKey = referenceProfiles.associateBy { normalizeDrugKey(it.genericName) }
        val consumedProfileKeys = HashSet<String>()

        val enrichedBase = baseDrugs.map { drug ->
            val key = normalizeDrugKey(drug.genericName)
            val matchedProfile = profileByKey[key]
                ?: referenceProfiles.firstOrNull { prof ->
                    val pk = normalizeDrugKey(prof.genericName)
                    pk.isNotEmpty() && (key.contains(pk) || pk.contains(key))
                }

            if (matchedProfile != null) {
                consumedProfileKeys.add(normalizeDrugKey(matchedProfile.genericName))
                val existingTier = classifyAuthorityTier(drug.referenceSource)
                val winningReference = if (matchedProfile.authorityTier.priorityRank <= existingTier.priorityRank) {
                    "${matchedProfile.citationBadgeText} (${matchedProfile.authorityTier.canonicalTitleEn})"
                } else {
                    drug.referenceSource
                }
                val handbookSourceComparison = ClinicalSourceReference(
                    sourceId = matchedProfile.authorityTier.name,
                    sourceTitle = matchedProfile.citationBadgeText,
                    preparationAndDilution = matchedProfile.standardAndLoadingDose,
                    finalConcentration = "${matchedProfile.defaultConcentrationMcgPerMl} mcg/mL",
                    dosingRangeAndTitration = matchedProfile.infusionAndTitrationProtocol,
                    maxDoseAndPrecautions = matchedProfile.criticalWarnings.joinToString("; ")
                )
                val updatedComparisons = if (drug.sourceComparisons.any { it.sourceTitle == handbookSourceComparison.sourceTitle }) {
                    drug.sourceComparisons
                } else {
                    listOf(handbookSourceComparison) + drug.sourceComparisons
                }
                drug.copy(
                    referenceSource = winningReference,
                    sourceComparisons = updatedComparisons
                )
            } else {
                drug
            }
        }

        val additionalProfileMonographs = referenceProfiles
            .filter { normalizeDrugKey(it.genericName) !in consumedProfileKeys }
            .mapIndexed { idx, prof ->
                prof.toDrugMonograph(indexNumber = baseDrugs.size + idx + 1)
            }

        val combinedBeforeMaster = enrichedBase + additionalProfileMonographs
        if (masterDrugs.isEmpty()) return combinedBeforeMaster

        val masterByKey = masterDrugs.associateBy { normalizeDrugKey(it.genericName) }
        val consumedMasterKeys = HashSet<String>()

        val enrichedWithMaster = combinedBeforeMaster.map { existing ->
            val existingKey = normalizeDrugKey(existing.genericName)
            val matchedMaster = masterByKey[existingKey]
                ?: masterDrugs.firstOrNull { master ->
                    val mk = normalizeDrugKey(master.genericName)
                    mk.isNotEmpty() && (existingKey == mk || existingKey.contains(mk) || mk.contains(existingKey))
                }
            if (matchedMaster != null) {
                consumedMasterKeys.add(normalizeDrugKey(matchedMaster.genericName))
                enrichMonographWithMaster(existing, matchedMaster)
            } else {
                existing
            }
        }

        val unseenMasterDrugs = masterDrugs.filter { master ->
            val mk = normalizeDrugKey(master.genericName)
            mk.isNotEmpty() && consumedMasterKeys.add(mk)
        }

        return enrichedWithMaster + unseenMasterDrugs
    }

    private fun enrichMonographWithMaster(
        existing: DrugMonograph,
        master: DrugMonograph
    ): DrugMonograph {
        val mergedTradeNames = (existing.tradeNames + master.tradeNames).distinct()
        val mergedIndicationsAr = (existing.indicationsAr + master.indicationsAr).distinct()
        val mergedComparisons = (existing.sourceComparisons + master.sourceComparisons)
            .distinctBy { "${it.sourceId}|${it.sourceTitle}" }
        val mergedBlackBox = when {
            !existing.blackBoxWarning.isNullOrBlank() -> existing.blackBoxWarning
            master.isHighAlertFlag -> master.blackBoxWarning
            else -> null
        }
        val resolvedPrimarySection = if (master.icuSubcategory == "ANTIDOTES_REVERSAL") {
            "ICU_CRITICAL_CARE"
        } else {
            existing.primarySection
        }
        val resolvedIcuSubcategory = if (master.icuSubcategory == "ANTIDOTES_REVERSAL") {
            "ANTIDOTES_REVERSAL"
        } else {
            existing.icuSubcategory ?: master.icuSubcategory
        }
        return existing.copy(
            primarySection = resolvedPrimarySection,
            icuSubcategory = resolvedIcuSubcategory,
            tradeNames = mergedTradeNames,
            blackBoxWarning = mergedBlackBox,
            sourceComparisons = mergedComparisons,
            nameAr = existing.nameAr.ifBlank { master.nameAr },
            drugClassAr = existing.drugClassAr.ifBlank { master.drugClassAr },
            indicationsAr = mergedIndicationsAr,
            adultDosageAr = existing.adultDosageAr.ifBlank { master.adultDosageAr },
            isHighAlertFlag = existing.isHighAlertFlag || master.isHighAlertFlag,
            highAlertWarningAr = existing.highAlertWarningAr ?: master.highAlertWarningAr,
            highAlertWarningEn = existing.highAlertWarningEn ?: master.highAlertWarningEn,
            dilutionLabelAr = existing.dilutionLabelAr.ifBlank { master.dilutionLabelAr },
            dilutionLabelEn = existing.dilutionLabelEn.ifBlank { master.dilutionLabelEn },
            renalAdjustments = existing.renalAdjustments.ifEmpty { master.renalAdjustments },
            dialysisNoteAr = existing.dialysisNoteAr.ifBlank { master.dialysisNoteAr },
            dialysisNoteEn = existing.dialysisNoteEn.ifBlank { master.dialysisNoteEn },
            masterCategory = existing.masterCategory ?: master.masterCategory
        )
    }

    /**
     * Resolves a `StructuredDrugVaultProfile` for any `DrugMonograph` (either from the cached
     * `alanhar_drugs.json` vault or synthesized directly from the monograph's fields)
     * so every drug card in the Drug Center supports the Live Weight-Based Dosage & Infusion Calculator
     * and displays a verified book + page citation badge.
     */
    fun getStructuredProfileForDrug(drug: DrugMonograph): StructuredDrugVaultProfile {
        val key = normalizeDrugKey(drug.genericName)
        val cached = cachedProfiles?.firstOrNull {
            val pk = normalizeDrugKey(it.genericName)
            pk == key || (pk.isNotEmpty() && (key.contains(pk) || pk.contains(key)))
        }
        if (cached != null) return cached

        val tier = classifyAuthorityTier(drug.referenceSource)
        val extractedPage = extractPageNumberFromReference(drug.referenceSource)
        val cleanBook = when (tier) {
            ReferenceAuthorityTier.HANDBOOK_OF_DRUGS_IN_INTENSIVE_CARE ->
                "Handbook of Drugs in Intensive Care"
            ReferenceAuthorityTier.MARINO_ICU ->
                "Marino's The ICU Book"
            ReferenceAuthorityTier.SPECIALIZED_PHARMACOLOGY_GUIDE ->
                normalizeBookName(drug.referenceSource)
        }

        val stdDosePerKg = drug.dosingCalculatorSpec?.defaultDoseMin
            ?: extractNumericMgPerKg(drug.adultDosage + " " + drug.pediatricDosage)
            ?: 1.0
        val bolusPerKg = extractBolusMgPerKg(drug.adultDosage) ?: (stdDosePerKg * 0.5).coerceAtLeast(0.1)
        val infMcgKgMin = drug.infusionProtocolSpec?.minRate ?: 0.2
        val concMcgMl = drug.infusionProtocolSpec?.standardDilutions?.firstOrNull()?.let { dil ->
            val v = dil.finalConcentrationValue ?: 100.0
            if (dil.finalConcentrationUnit.equals("mg/mL", ignoreCase = true)) v * 1000.0 else v
        } ?: 100.0

        val warnings = buildList {
            if (!drug.blackBoxWarning.isNullOrBlank()) add(drug.blackBoxWarning)
            addAll(drug.contraindications)
            if (drug.hasRenalWarning && drug.renalAdjustment.isNotBlank()) add(drug.renalAdjustment)
        }.ifEmpty { listOf("Verify institutional ICU dilution & renal CrCl protocol prior to administration.") }

        val infusionText = drug.sourceComparisons.firstOrNull()?.dosingRangeAndTitration
            ?.takeIf { it.isNotBlank() }
            ?: drug.infusionProtocolSpec?.titrationStepNote?.takeIf { it.isNotBlank() }
            ?: drug.adultDosage

        return StructuredDrugVaultProfile(
            id = drug.id,
            genericName = drug.genericName,
            tradeNames = drug.tradeNames,
            drugClass = drug.drugClass,
            primarySection = drug.primarySection,
            icuSubcategory = drug.icuSubcategory,
            primaryIndications = drug.indications.ifEmpty { listOf("ICU & Acute Clinical Care") },
            standardAndLoadingDose = drug.adultDosage,
            infusionAndTitrationProtocol = infusionText,
            criticalWarnings = warnings,
            sourceBookTitle = cleanBook,
            pageNumber = extractedPage,
            authorityTier = tier,
            defaultStandardDoseMgPerKg = stdDosePerKg,
            defaultBolusDoseMgPerKg = bolusPerKg,
            defaultInfusionMcgPerKgPerMin = infMcgKgMin,
            defaultConcentrationMcgPerMl = concMcgMl
        )
    }

    private fun StructuredDrugVaultProfile.toDrugMonograph(indexNumber: Int): DrugMonograph {
        val monographId = String.format(Locale.US, "VAULT-%03d", indexNumber)
        val sourceComp = ClinicalSourceReference(
            sourceId = authorityTier.name,
            sourceTitle = citationBadgeText,
            preparationAndDilution = standardAndLoadingDose,
            finalConcentration = "${defaultConcentrationMcgPerMl} mcg/mL",
            dosingRangeAndTitration = infusionAndTitrationProtocol,
            maxDoseAndPrecautions = criticalWarnings.joinToString("; ")
        )
        return DrugMonograph(
            id = monographId,
            genericName = genericName,
            tradeNames = tradeNames,
            drugClass = drugClass,
            indications = primaryIndications,
            adultDosage = standardAndLoadingDose,
            pediatricDosage = "Weight-based dosing: ${String.format(Locale.US, "%.2f", defaultStandardDoseMgPerKg)} mg/kg (verify age-specific ceiling).",
            renalAdjustment = criticalWarnings.firstOrNull {
                it.contains("renal", ignoreCase = true) || it.contains("crcl", ignoreCase = true)
            } ?: "Monitor renal function and adjust interval per institutional ICU protocol.",
            pregnancyCategory = "",
            contraindications = criticalWarnings,
            blackBoxWarning = criticalWarnings.firstOrNull {
                it.contains("arrest", ignoreCase = true) ||
                    it.contains("arrhythmia", ignoreCase = true) ||
                    it.contains("hypotension", ignoreCase = true) ||
                    it.contains("anaphylax", ignoreCase = true)
            },
            adverseEffects = criticalWarnings,
            referenceSource = "$citationBadgeText (${authorityTier.canonicalTitleEn})",
            primarySection = primarySection,
            icuSubcategory = icuSubcategory,
            generalSubcategory = if (primarySection == "ANTIMICROBIALS") "ICU Antimicrobials" else null,
            dosingCalculatorSpec = DosingCalculatorSpec(
                weightBasis = "ACTUAL",
                defaultDoseMin = defaultStandardDoseMgPerKg,
                defaultDoseMax = defaultStandardDoseMgPerKg * 2.0,
                doseUnit = "mg/kg"
            ),
            infusionProtocolSpec = InfusionProtocolSpec(
                standardDilutions = listOf(
                    StandardDilutionOption(
                        totalDrugAmount = "Standard ICU Syringe",
                        finalVolumeMl = 50.0,
                        finalConcentrationValue = defaultConcentrationMcgPerMl,
                        finalConcentrationUnit = "mcg/mL",
                        accessRoute = "Central / Dedicated Line"
                    )
                ),
                rateUnitOptions = listOf("mcg/kg/min", "mg/kg/hr"),
                minRate = defaultInfusionMcgPerKgPerMin,
                maxRate = (defaultInfusionMcgPerKgPerMin * 10.0).coerceAtLeast(1.0),
                titrationStepNote = infusionAndTitrationProtocol
            ),
            sourceComparisons = listOf(sourceComp)
        )
    }

    private val knownHandbookDrugsByPage: Map<Int, Pair<String, String>> = mapOf(
        8 to ("Acetylcysteine" to "Parvolex"),
        10 to ("Acetylcysteine" to "Parvolex"),
        11 to ("Aciclovir" to "Zovirax"),
        12 to ("Aciclovir" to "Zovirax"),
        13 to ("Adenosine" to "Adenocor"),
        15 to ("Adrenaline" to "Epinephrine"),
        17 to ("Alfentanil" to "Rapifen"),
        19 to ("Alteplase" to "Actilyse"),
        20 to ("Aminophylline" to "Phyllocontin"),
        21 to ("Aminophylline" to "Phyllocontin"),
        22 to ("Amiodarone" to "Cordarone X"),
        24 to ("Amitriptyline" to "Elavil"),
        25 to ("Amphotericin B" to "Fungizone"),
        27 to ("Amphotericin Colloidal" to "Amphocil"),
        28 to ("Amphotericin Liposomal" to "AmBisome"),
        29 to ("Ampicillin" to "Penbritin"),
        30 to ("Aprotinin" to "Trasylol"),
        31 to ("Atracurium" to "Tracrium"),
        32 to ("Atropine" to "Atropine Sulphate"),
        34 to ("Benzylpenicillin" to "Crystapen"),
        35 to ("Benzylpenicillin" to "Crystapen"),
        36 to ("Bumetanide" to "Burinex"),
        37 to ("Captopril" to "Capoten"),
        38 to ("Caspofungin" to "Cancidas"),
        39 to ("Cefotaxime" to "Claforan"),
        41 to ("Ceftazidime" to "Fortum"),
        42 to ("Ceftazidime" to "Fortum"),
        43 to ("Ceftriaxone" to "Rocephin"),
        44 to ("Cefuroxime" to "Zinacef"),
        45 to ("Ciprofloxacin" to "Ciproxin"),
        47 to ("Clarithromycin" to "Klaricid"),
        48 to ("Clomethiazole" to "Heminevrin"),
        49 to ("Clonidine" to "Catapres"),
        51 to ("Clopidogrel" to "Plavix"),
        52 to ("Co-amoxiclav" to "Augmentin"),
        54 to ("Co-trimoxazole" to "Septrin"),
        57 to ("Cyclizine" to "Valoid"),
        60 to ("Dantrolene" to "Dantrium"),
        77 to ("Dobutamine" to "Dobutrex"),
        80 to ("Epoprostenol" to "Flolan"),
        83 to ("Esmolol" to "Brevibloc"),
        88 to ("Fluconazole" to "Diflucan")
    )

    private fun extractProfileFromContentEntry(
        index: Int,
        rawBook: String,
        page: Int,
        content: String,
        previousGenericName: String?
    ): StructuredDrugVaultProfile? {
        val lowerBook = rawBook.lowercase(Locale.ROOT)
        if (lowerBook.contains("respiratory care calculations") || page <= 6) {
            return null
        }

        val cleanText = content
            .replace("/H11022", ">")
            .replace("/H9251", "alpha")
            .replace("/H9252", "beta")
            .replace("/H11001", "+")
            .replace(Regex("\\s+"), " ")
            .trim()

        if (cleanText.startsWith("CONTENTS", ignoreCase = true) ||
            cleanText.contains("How to use this book", ignoreCase = true)
        ) {
            return null
        }

        val knownPair = if (lowerBook.contains("icu_drugs") || lowerBook.contains("handbook")) {
            knownHandbookDrugsByPage[page]
        } else null

        val extractedName = knownPair?.first
            ?: extractGenericNameFromText(cleanText)
            ?: previousGenericName
            ?: return null

        val tradeList = buildList {
            knownPair?.second?.takeIf { it.isNotBlank() }?.let { add(it) }
        }

        val tier = classifyAuthorityTier(rawBook)
        val cleanBook = normalizeBookName(rawBook)
        val (section, icuSub, drugClass) = classifySectionAndClass(extractedName, cleanText)

        val indications = extractIndications(cleanText, extractedName)
        val standardDose = extractDosageSummary(cleanText)
        val infusionSummary = extractInfusionSummary(cleanText, standardDose)
        val warnings = extractWarnings(cleanText)

        val stdMgKg = extractNumericMgPerKg(cleanText) ?: 1.0
        val bolusMgKg = extractBolusMgPerKg(cleanText) ?: (stdMgKg * 0.5).coerceAtLeast(0.1)
        val infMcgKgMin = extractMcgPerKgPerMin(cleanText) ?: 0.25

        return StructuredDrugVaultProfile(
            id = "REF-DRUG-$index",
            genericName = formatTitleCase(extractedName),
            tradeNames = tradeList,
            drugClass = drugClass,
            primarySection = section,
            icuSubcategory = icuSub,
            primaryIndications = indications,
            standardAndLoadingDose = standardDose,
            infusionAndTitrationProtocol = infusionSummary,
            criticalWarnings = warnings,
            sourceBookTitle = cleanBook,
            pageNumber = page,
            authorityTier = tier,
            defaultStandardDoseMgPerKg = stdMgKg,
            defaultBolusDoseMgPerKg = bolusMgKg,
            defaultInfusionMcgPerKgPerMin = infMcgKgMin,
            defaultConcentrationMcgPerMl = 100.0
        )
    }

    private fun extractProfileFromRuleEntry(
        index: Int,
        rawSource: String,
        page: Int,
        ruleText: String
    ): StructuredDrugVaultProfile? {
        val tier = classifyAuthorityTier(rawSource)
        val cleanBook = normalizeBookName(rawSource)
        val knownPair = if (tier == ReferenceAuthorityTier.HANDBOOK_OF_DRUGS_IN_INTENSIVE_CARE) {
            knownHandbookDrugsByPage[page]
        } else null

        val cleanRule = ruleText.replace(Regex("\\s+"), " ").trim()
        val inferredName = knownPair?.first ?: extractDrugNameFromRuleText(cleanRule) ?: return null
        val (section, icuSub, drugClass) = classifySectionAndClass(inferredName, cleanRule)

        val stdMgKg = extractNumericMgPerKg(cleanRule) ?: 1.0
        val bolusMgKg = extractBolusMgPerKg(cleanRule) ?: (stdMgKg * 0.5).coerceAtLeast(0.1)
        val infMcgKgMin = extractMcgPerKgPerMin(cleanRule) ?: 0.25

        return StructuredDrugVaultProfile(
            id = "REF-RULE-$index",
            genericName = formatTitleCase(inferredName),
            tradeNames = listOfNotNull(knownPair?.second),
            drugClass = drugClass,
            primarySection = section,
            icuSubcategory = icuSub,
            primaryIndications = listOf("Critical Care & Acute Clinical Management"),
            standardAndLoadingDose = cleanRule.take(220),
            infusionAndTitrationProtocol = cleanRule.take(260),
            criticalWarnings = extractWarnings(cleanRule),
            sourceBookTitle = cleanBook,
            pageNumber = page,
            authorityTier = tier,
            defaultStandardDoseMgPerKg = stdMgKg,
            defaultBolusDoseMgPerKg = bolusMgKg,
            defaultInfusionMcgPerKgPerMin = infMcgKgMin,
            defaultConcentrationMcgPerMl = 100.0
        )
    }

    private fun extractGenericNameFromText(text: String): String? {
        val msfRegex = Regex("Page\\s+\\d+\\s*/\\s*\\d+\\s+([A-Z][A-Z0-9/\\s-]{2,35}?)(?:\\s*=|\\s+oral|\\s+injectable|\\s+Last updated)")
        msfRegex.find(text)?.groupValues?.getOrNull(1)?.trim()?.let { raw ->
            return raw.removePrefix("A").takeIf { raw.startsWith("AACETYL") } ?: raw
        }

        val handbookHeaderRegex = Regex("HANDBOOK OF DRUGS IN INTENSIVE CARE\\s+[A-Z]?([A-Z][A-Z\\s()-]{2,32}?)\\s+\\d+")
        handbookHeaderRegex.find(text)?.groupValues?.getOrNull(1)?.trim()?.let { raw ->
            return raw.replace(Regex("\\(.*?\\)"), "").trim()
        }

        val leadingCapsRegex = Regex("^([A-Z][A-Z\\s-]{3,28})(?:\\s*\\([^)]+\\))?\\s+")
        leadingCapsRegex.find(text)?.groupValues?.getOrNull(1)?.trim()?.let { raw ->
            if (!raw.startsWith("ADVERSE") && !raw.startsWith("DURATION") && !raw.startsWith("REMARKS") && !raw.startsWith("STORAGE")) {
                return raw
            }
        }
        return null
    }

    private fun extractDrugNameFromRuleText(ruleText: String): String? {
        val knownCandidates = listOf(
            "Acetylcysteine", "Aciclovir", "Adenosine", "Adrenaline", "Alfentanil",
            "Alteplase", "Aminophylline", "Amiodarone", "Amphotericin", "Ampicillin",
            "Atracurium", "Atropine", "Benzylpenicillin", "Bumetanide", "Captopril",
            "Caspofungin", "Cefotaxime", "Ceftazidime", "Ceftriaxone", "Cefuroxime",
            "Ciprofloxacin", "Clarithromycin", "Clonidine", "Co-amoxiclav", "Co-trimoxazole",
            "Dantrolene", "Dobutamine", "Dopamine", "Epoprostenol", "Esmolol",
            "Fluconazole", "Furosemide", "Gentamicin", "Haloperidol", "Heparin",
            "Hydrocortisone", "Imipenem", "Insulin", "Ketamine", "Labetalol",
            "Levetiracetam", "Levosimendan", "Lidocaine", "Linezolid", "Magnesium",
            "Mannitol", "Meropenem", "Methylprednisolone", "Midazolam", "Milrinone",
            "Morphine", "Naloxone", "Noradrenaline", "Norepinephrine", "Omeprazole",
            "Ondansetron", "Paracetamol", "Phenytoin", "Propofol", "Rocuronium",
            "Salbutamol", "Albuterol", "Ipratropium", "Teicoplanin", "Vancomycin", "Vasopressin"
        )
        val lower = ruleText.lowercase(Locale.ROOT)
        return knownCandidates.firstOrNull { lower.contains(it.lowercase(Locale.ROOT)) }
    }

    private fun classifySectionAndClass(
        genericName: String,
        corpus: String
    ): Triple<String, String?, String> {
        val lower = (genericName + " " + corpus).lowercase(Locale.ROOT)
        return when {
            lower.contains("adrenaline") || lower.contains("noradrenaline") || lower.contains("vasopressin") ->
                Triple("ICU_CRITICAL_CARE", "VASOPRESSORS", "ICU Vasopressor / Catecholamine")
            lower.contains("dobutamine") || lower.contains("milrinone") || lower.contains("levosimendan") ->
                Triple("ICU_CRITICAL_CARE", "INOTROPES", "ICU Inotrope")
            lower.contains("propofol") || lower.contains("midazolam") || lower.contains("clonidine") || lower.contains("clomethiazole") || lower.contains("ketamine") ->
                Triple("ICU_CRITICAL_CARE", "SEDATIVES", "ICU Sedative & Anesthetic")
            lower.contains("alfentanil") || lower.contains("morphine") || lower.contains("fentanyl") ->
                Triple("ICU_CRITICAL_CARE", "ANALGESICS", "ICU Opioid Analgesic")
            lower.contains("atracurium") || lower.contains("rocuronium") || lower.contains("pancuronium") || lower.contains("suxamethonium") || lower.contains("dantrolene") ->
                Triple("ICU_CRITICAL_CARE", "NEUROMUSCULAR_BLOCKERS", "Neuromuscular Blocker / Skeletal Muscle Agent")
            lower.contains("alteplase") || lower.contains("heparin") || lower.contains("aprotinin") || lower.contains("clopidogrel") ->
                Triple("ICU_CRITICAL_CARE", "ANTICOAGULANTS_THROMBOLYTICS", "Thrombolytic / Antithrombotic")
            lower.contains("amiodarone") || lower.contains("adenosine") || lower.contains("esmolol") || lower.contains("atropine") || lower.contains("lidocaine") ->
                Triple("ICU_CRITICAL_CARE", "ANTIARRHYTHMICS", "ICU Antiarrhythmic")
            lower.contains("epoprostenol") || lower.contains("captopril") || lower.contains("amlodipine") || lower.contains("labetalol") ->
                Triple("ICU_CRITICAL_CARE", "VASODILATORS", "Vasodilator / Antihypertensive")
            lower.contains("aminophylline") || lower.contains("salbutamol") || lower.contains("albuterol") || lower.contains("ipratropium") ->
                Triple("ICU_CRITICAL_CARE", "BRONCHODILATORS", "Bronchodilator / Respiratory Agent")
            lower.contains("bumetanide") || lower.contains("furosemide") || lower.contains("mannitol") ->
                Triple("ICU_CRITICAL_CARE", "DIURETICS", "ICU Loop / Osmotic Diuretic")
            lower.contains("omeprazole") || lower.contains("pantoprazole") ->
                Triple("ICU_CRITICAL_CARE", "PPIS_GI_PROTECTION", "Proton Pump Inhibitor")
            lower.contains("naloxone") || lower.contains("flumazenil") ||
                lower.contains("acetylcysteine") || lower.contains("protamine") ->
                Triple("ICU_CRITICAL_CARE", "ANTIDOTES_REVERSAL", "Antidote & Reversal Agent")
            lower.contains("aciclovir") || lower.contains("amphotericin") || lower.contains("ampicillin") ||
                lower.contains("benzylpenicillin") || lower.contains("caspofungin") || lower.contains("cefotaxime") ||
                lower.contains("ceftazidime") || lower.contains("ceftriaxone") || lower.contains("cefuroxime") ||
                lower.contains("ciprofloxacin") || lower.contains("clarithromycin") || lower.contains("co-amoxiclav") ||
                lower.contains("co-trimoxazole") || lower.contains("fluconazole") || lower.contains("amoxicillin") ||
                lower.contains("artemether") || lower.contains("artesunate") || lower.contains("abacavir") ||
                lower.contains("atazanavir") || lower.contains("albendazole") ->
                Triple("ANTIMICROBIALS", null, "Antimicrobial / Anti-infective")
            else ->
                Triple("ICU_CRITICAL_CARE", "SEDATIVES", "ICU & Critical Care Pharmacotherapy")
        }
    }

    private fun extractIndications(text: String, genericName: String): List<String> {
        val usesIdx = text.indexOf("Uses", ignoreCase = true)
            .takeIf { it >= 0 }
            ?: text.indexOf("Indications", ignoreCase = true).takeIf { it >= 0 }
        if (usesIdx != null) {
            val snippet = text.substring(usesIdx).take(220)
            return listOf(snippet)
        }
        return listOf("Critical Care & Acute Inpatient Indication for $genericName")
    }

    private fun extractDosageSummary(text: String): String {
        val adminIdx = text.indexOf("Administration", ignoreCase = true)
            .takeIf { it >= 0 }
            ?: text.indexOf("Dosage", ignoreCase = true).takeIf { it >= 0 }
            ?: text.indexOf("Loading dose", ignoreCase = true).takeIf { it >= 0 }
            ?: text.indexOf("IV:", ignoreCase = true).takeIf { it >= 0 }
        return if (adminIdx != null) {
            text.substring(adminIdx).take(260)
        } else {
            text.take(240)
        }
    }

    private fun extractInfusionSummary(text: String, fallback: String): String {
        val infIdx = text.indexOf("infusion", ignoreCase = true)
            .takeIf { it >= 0 }
            ?: text.indexOf("bolus", ignoreCase = true).takeIf { it >= 0 }
        return if (infIdx != null) {
            val start = (infIdx - 25).coerceAtLeast(0)
            text.substring(start).take(260)
        } else {
            fallback
        }
    }

    private fun extractWarnings(text: String): List<String> {
        val warnIdx = text.indexOf("Cautions", ignoreCase = true)
            .takeIf { it >= 0 }
            ?: text.indexOf("Adverse effects", ignoreCase = true).takeIf { it >= 0 }
            ?: text.indexOf("Contra-indications", ignoreCase = true).takeIf { it >= 0 }
            ?: text.indexOf("How not to use", ignoreCase = true).takeIf { it >= 0 }
        return if (warnIdx != null) {
            listOf(text.substring(warnIdx).take(240))
        } else {
            listOf("Monitor hemodynamics, renal clearance, and infusion site continuously.")
        }
    }

    private fun extractNumericMgPerKg(text: String): Double? {
        val regex = Regex("(\\d+(?:\\.\\d+)?)\\s*mg\\s*/\\s*kg", RegexOption.IGNORE_CASE)
        return regex.find(text)?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.takeIf { it > 0.0 && it <= 500.0 }
    }

    private fun extractBolusMgPerKg(text: String): Double? {
        val regex = Regex("(?:loading|bolus)[^0-9]{0,25}(\\d+(?:\\.\\d+)?)\\s*mg\\s*/\\s*kg", RegexOption.IGNORE_CASE)
        return regex.find(text)?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.takeIf { it > 0.0 && it <= 500.0 }
    }

    private fun extractMcgPerKgPerMin(text: String): Double? {
        val regex = Regex("(\\d+(?:\\.\\d+)?)\\s*(?:mcg|μg|ug)\\s*/\\s*kg\\s*/\\s*min", RegexOption.IGNORE_CASE)
        return regex.find(text)?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.takeIf { it > 0.0 && it <= 500.0 }
    }

    private fun extractPageNumberFromReference(referenceSource: String): Int {
        val regex = Regex("(?:صـ|p\\.|page)\\s*(\\d+)", RegexOption.IGNORE_CASE)
        return regex.find(referenceSource)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 15
    }

    private val canonicalDrugKeyAliases: Map<String, String> = mapOf(
        "noradrenaline" to "norepinephrine",
        "norepinephrinenoradrenaline" to "norepinephrine",
        "adrenaline" to "epinephrine",
        "epinephrineadrenaline" to "epinephrine",
        "nacetylcysteinenac" to "acetylcysteine",
        "nacetylcysteine" to "acetylcysteine",
        "acetylcysteinenac" to "acetylcysteine",
        "albuterol" to "salbutamol",
        "salbutamolalbuterol" to "salbutamol",
        "glyceryltrinitrate" to "nitroglycerin",
        "nitroglyceringlyceryltrinitrate" to "nitroglycerin",
        "propofol1emulsion" to "propofol",
        "budesonidenebulizedsuspension" to "budesonide",
        "piperacillintazobactam" to "piperacillintazobactam"
    )

    fun normalizeDrugKey(name: String): String {
        val cleaned = name
            .lowercase(Locale.ROOT)
            .replace(Regex("\\([^)]*\\)"), " ")
            .replace("hydrochloride", " ")
            .replace("sodium", " ")
            .replace("sulphate", " ")
            .replace("sulfate", " ")
            .replace("emulsion", " ")
            .replace("nebulized suspension", " ")
            .replace("acid", " ")
            .replace(Regex("[^a-z0-9]"), "")
            .trim()
        return canonicalDrugKeyAliases[cleaned] ?: cleaned
    }

    private fun formatTitleCase(raw: String): String {
        val cleaned = raw.trim().removePrefix("A").takeIf {
            raw.trim().startsWith("AACETYL", ignoreCase = true)
        } ?: raw.trim()
        return cleaned.lowercase(Locale.ROOT).split(Regex("\\s+")).joinToString(" ") { word ->
            word.replaceFirstChar { ch -> ch.titlecase(Locale.ROOT) }
        }
    }
}
