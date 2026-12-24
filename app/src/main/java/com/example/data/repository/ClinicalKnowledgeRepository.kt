package com.example.data.repository

import android.content.Context
import com.example.core.clinical.HospitalCapsuleIndex
import com.example.core.clinical.HospitalCapsuleRegistry
import com.example.core.search.MedicalPrefixTrie
import com.example.core.search.MedicalSearchAccelerator
import com.example.data.remote.MultiDatabaseSearchService
import com.example.domain.clinical.LocalClinicalVault
import com.example.domain.model.ClinicalCategoryTag
import com.example.domain.model.ClinicalFacetFilter
import com.example.domain.model.ClinicalKnowledgePearl
import com.example.domain.model.ClinicalKnowledgeScope
import com.example.domain.model.ClinicalSpecialtyFacet
import com.example.domain.model.ClinicalVaultSource
import com.example.domain.model.FacetedClinicalSearchResult
import com.squareup.moshi.JsonReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okio.buffer
import okio.source
import java.io.File
import java.io.InputStream

/**
 * Dedicated lazy, Zero-Hang repository for:
 * - `harrison_core_pearls.json` (Distilled Harrison's Internal Medicine 21st Edition)
 * - `davidsons_clinical_vault.json` (Davidson's Principles & Practice of Medicine 24th Edition)
 * - `master_nursing_care_vault.json` (Brunner & Suddarth's Medical-Surgical Nursing 15th Edition)
 * - `master_clinical_knowledge.json` (Unified Diagnostic, Drug, Protocol & Textbook Knowledge Base)
 *
 * Uses streaming Moshi [JsonReader] on [Dispatchers.IO] wrapped in [withTimeoutOrNull(10_000L)]
 * and indexes all datasets into an in-memory [MedicalPrefixTrie] with Arabic light-stemming
 * (`أ, إ, آ -> ا`, `ة -> ه`, diacritic stripping), bounded Levenshtein (`maxEdits = 2`),
 * and multi-dimensional Faceted Search ([searchPearlsFaceted]).
 */
class ClinicalKnowledgeRepository(
    private val context: Context? = null,
    private val harrisonAssetName: String = HARRISON_ASSET_NAME,
    private val davidsonAssetName: String = DAVIDSON_ASSET_NAME,
    private val brunnerAssetName: String = BRUNNER_NURSING_ASSET_NAME,
    private val masterAssetName: String = MASTER_ASSET_NAME,
    private val mandellAssetName: String = MANDELL_ASSET_NAME,
    private val neonatalDonnSinhaAssetName: String = NEONATAL_DONN_SINHA_ASSET_NAME,
    private val ventilationSpringerAssetName: String = VENTILATION_SPRINGER_ASSET_NAME
) {
    @Volatile
    private var cachedHarrisonPearls: List<ClinicalKnowledgePearl>? = null

    @Volatile
    private var cachedDavidsonPearls: List<ClinicalKnowledgePearl>? = null

    @Volatile
    private var cachedBrunnerPearls: List<ClinicalKnowledgePearl>? = null

    @Volatile
    private var cachedMandellPearls: List<ClinicalKnowledgePearl>? = null

    @Volatile
    private var cachedNeonatalDonnSinhaPearls: List<ClinicalKnowledgePearl>? = null

    @Volatile
    private var cachedVentilationSpringerPearls: List<ClinicalKnowledgePearl>? = null

    @Volatile
    private var cachedMasterPearls: List<ClinicalKnowledgePearl>? = null

    @Volatile
    private var cachedAllPearls: List<ClinicalKnowledgePearl>? = null

    @Volatile
    private var cachedById: Map<String, ClinicalKnowledgePearl> = emptyMap()

    @Volatile
    private var cachedTrie: MedicalPrefixTrie? = null

    private val loadMutex = Mutex()

    suspend fun getHarrisonPearls(): List<ClinicalKnowledgePearl> {
        cachedHarrisonPearls?.let { if (it.isNotEmpty()) return it }
        ensureLoaded()
        return cachedHarrisonPearls.orEmpty()
    }

    suspend fun getDavidsonPearls(): List<ClinicalKnowledgePearl> {
        cachedDavidsonPearls?.let { if (it.isNotEmpty()) return it }
        ensureLoaded()
        return cachedDavidsonPearls.orEmpty()
    }

    suspend fun getBrunnerNursingPearls(): List<ClinicalKnowledgePearl> {
        cachedBrunnerPearls?.let { if (it.isNotEmpty()) return it }
        ensureLoaded()
        return cachedBrunnerPearls.orEmpty()
    }

    suspend fun getMandellPearls(): List<ClinicalKnowledgePearl> {
        cachedMandellPearls?.let { if (it.isNotEmpty()) return it }
        ensureLoaded()
        return cachedMandellPearls.orEmpty()
    }

    suspend fun getNeonatalDonnSinhaPearls(): List<ClinicalKnowledgePearl> {
        cachedNeonatalDonnSinhaPearls?.let { if (it.isNotEmpty()) return it }
        ensureLoaded()
        return cachedNeonatalDonnSinhaPearls.orEmpty()
    }

    suspend fun getVentilationSpringerPearls(): List<ClinicalKnowledgePearl> {
        cachedVentilationSpringerPearls?.let { if (it.isNotEmpty()) return it }
        ensureLoaded()
        return cachedVentilationSpringerPearls.orEmpty()
    }

    suspend fun getMasterKnowledgePearls(): List<ClinicalKnowledgePearl> {
        cachedMasterPearls?.let { if (it.isNotEmpty()) return it }
        ensureLoaded()
        return cachedMasterPearls.orEmpty()
    }

    suspend fun getAllClinicalPearls(): List<ClinicalKnowledgePearl> {
        cachedAllPearls?.let { if (it.isNotEmpty()) return it }
        ensureLoaded()
        return cachedAllPearls.orEmpty()
    }

    private suspend fun ensureLoaded() {
        if (cachedAllPearls != null && cachedTrie != null) return
        loadMutex.withLock {
            if (cachedAllPearls != null && cachedTrie != null) return@withLock
            // PR-023 — the hospital capsules are indexed before any pearl is parsed: a citation printed by
            // the report or the fusion engine must be resolvable from the first screen, not from the first
            // search. This runs under its own timeout, so a 5 MB capsule deck can never starve the pearls.
            installHospitalCapsules()
            withContext(Dispatchers.IO) {
                withTimeoutOrNull(LOAD_TIMEOUT_MS) {
                    runCatching {
                        val harrisonParsed = openAssetOrFallbackStream(context, harrisonAssetName)
                            ?.use { stream -> parsePearlsFromStream(stream, forceHarrison = true, idPrefix = "harrison") }
                            .orEmpty()

                        val harrisonHepParsed = openAssetOrFallbackStream(context, HARRISON_HEPATOLOGY_ASSET_NAME)
                            ?.use { stream -> parsePearlsFromStream(stream, forceHarrison = true, idPrefix = "harrison_hep") }
                            .orEmpty()

                        val davidsonParsed = openAssetOrFallbackStream(context, davidsonAssetName)
                            ?.use { stream -> parseDavidsonVaultFromStream(stream) }
                            .orEmpty()

                        val brunnerParsed = openAssetOrFallbackStream(context, brunnerAssetName)
                            ?.use { stream ->
                                NursingCarePlanRepository.parseVaultFromStream(stream).plans.map { plan ->
                                    val firstPageNum = Regex("\\d+").find(plan.page)?.value?.toIntOrNull() ?: 0
                                    ClinicalKnowledgePearl(
                                        id = "brunner_${plan.id}",
                                        book = plan.referenceBook,
                                        cleanBookTitle = "Brunner & Suddarth's Nursing (15th Ed)",
                                        page = firstPageNum,
                                        rawCategory = "NANDA Nursing Care Plan",
                                        categoryTag = ClinicalCategoryTag.PROTOCOL,
                                        keyword = "${plan.diseaseEn} (${plan.diseaseAr})",
                                        summary = plan.buildSummaryForReader(),
                                        isHarrison = false,
                                        isCached = true,
                                        cachedAtLabel = plan.cachedAtLabel,
                                        sourceVault = ClinicalVaultSource.BRUNNER_NURSING,
                                        pageReference = plan.page,
                                        chapter = "Medical-Surgical Nursing (NANDA 5-Step)",
                                        diagnosticCriteria = plan.assessment + plan.diagnosis,
                                        pharmacotherapy = plan.interventions,
                                        criticalPearls = (plan.planning + plan.evaluation).joinToString(" • "),
                                        redFlags = plan.redFlags
                                    )
                                }
                            }
                            .orEmpty()

                        val mandellParsed = openAssetOrFallbackStream(context, mandellAssetName)
                            ?.use { stream ->
                                parseClinicalTopicVaultFromStream(
                                    inputStream = stream,
                                    sourceVault = ClinicalVaultSource.MANDELL,
                                    cleanBookTitle = "Mandell Infectious Diseases (10th Ed)",
                                    rawCategory = "Infectious Diseases & ICU Protocol",
                                    defaultCachedLabel = "Mandell, Douglas & Bennett's Infectious Diseases (9th/10th Ed)"
                                )
                            }
                            .orEmpty()

                        val donnSinhaParsed = openAssetOrFallbackStream(context, neonatalDonnSinhaAssetName)
                            ?.use { stream ->
                                parseClinicalTopicVaultFromStream(
                                    inputStream = stream,
                                    sourceVault = ClinicalVaultSource.NEONATAL_DONN_SINHA,
                                    cleanBookTitle = "Donn & Sinha Neonatal Respiratory (5th Ed)",
                                    rawCategory = "Neonatal Respiratory Care Protocol",
                                    defaultCachedLabel = "Manual of Neonatal Respiratory Care (5th Ed - 2022, Donn & Sinha)"
                                )
                            }
                            .orEmpty()

                        val springerParsed = openAssetOrFallbackStream(context, ventilationSpringerAssetName)
                            ?.use { stream ->
                                parseClinicalTopicVaultFromStream(
                                    inputStream = stream,
                                    sourceVault = ClinicalVaultSource.VENTILATION_SPRINGER,
                                    cleanBookTitle = "Mechanical Ventilation Neonates & Peds (2022)",
                                    rawCategory = "Neonatal & Pediatric Mechanical Ventilation Protocol",
                                    defaultCachedLabel = "Mechanical Ventilation in Neonates & Children (Springer 2022)"
                                )
                            }
                            .orEmpty()

                        val masterParsed = openAssetOrFallbackStream(context, masterAssetName)
                            ?.use { stream -> parsePearlsFromStream(stream, forceHarrison = false, idPrefix = "master") }
                            .orEmpty()

                        val totalCapacity = harrisonParsed.size + harrisonHepParsed.size +
                            davidsonParsed.size + brunnerParsed.size +
                            mandellParsed.size + donnSinhaParsed.size + springerParsed.size + masterParsed.size
                        val seenContentKeys = HashSet<String>(totalCapacity)
                        val merged = ArrayList<ClinicalKnowledgePearl>(totalCapacity)

                        val allOrdered = harrisonHepParsed + davidsonParsed + mandellParsed +
                            donnSinhaParsed + springerParsed + brunnerParsed + harrisonParsed + masterParsed
                        for (pearl in allOrdered) {
                            val dedupKey = "${pearl.sourceVault.name}_${dedupKeyFor(pearl)}"
                            if (seenContentKeys.add(dedupKey)) {
                                merged.add(pearl)
                            }
                        }

                        if (merged.isNotEmpty()) {
                            val trie = buildIndexTrie(merged)
                            cachedHarrisonPearls = harrisonParsed
                            cachedDavidsonPearls = davidsonParsed
                            cachedBrunnerPearls = brunnerParsed
                            cachedMandellPearls = mandellParsed
                            cachedNeonatalDonnSinhaPearls = donnSinhaParsed
                            cachedVentilationSpringerPearls = springerParsed
                            cachedMasterPearls = masterParsed
                            cachedById = merged.associateBy { it.id }
                            cachedTrie = trie
                            cachedAllPearls = merged
                        }
                    }
                }
            }
        }
    }

    /**
     * PR-023 — index the bundled hospital capsule documents once per process.
     *
     * Reads `clinical_knowledge/campbell_orthopaedics_15th.json` and
     * `clinical_knowledge/alanhar_drive_vault_merged.json` through the same
     * [openAssetOrFallbackStream] path as every other vault, so the same code runs on the device and in the
     * headless suite. A missing asset, an empty scaffold (`status: "AWAITING_CONTENT"`) and a corrupt file are
     * all non-fatal: the index simply holds what exists, [HospitalCapsuleRegistry.isInstalled] still becomes
     * true, and every citation is labelled unverified rather than invented.
     *
     * Returns the installed index so a caller can print `0/219` instead of guessing.
     */
    suspend fun installHospitalCapsules(): HospitalCapsuleIndex {
        if (HospitalCapsuleRegistry.isInstalled) return HospitalCapsuleRegistry.current()
        // `return` on the lock: `withLock` is inline, so the block's last expression is the function's value.
        return loadMutex.withLock {
            if (HospitalCapsuleRegistry.isInstalled) return@withLock HospitalCapsuleRegistry.current()
            val index = withContext(Dispatchers.IO) {
                withTimeoutOrNull(CAPSULE_LOAD_TIMEOUT_MS) {
                    runCatching {
                        val documents = HOSPITAL_CAPSULE_ASSETS.mapNotNull { assetName ->
                            openAssetOrFallbackStream(context, assetName)?.use { stream ->
                                HospitalCapsuleIndex.parse(
                                    text = stream.bufferedReader(Charsets.UTF_8).use { it.readText() },
                                    assetPath = assetName
                                )
                            }
                        }
                        val assetIndex = HospitalCapsuleIndex.merge(documents)
                        // The seventeen compiled decks ship in the APK too, so they are bound as well —
                        // otherwise a Harrison chapter printed on the page would be labelled unverified,
                        // which is the same lie in the opposite direction. Only the *asset* capsules become
                        // new vault entries; the compiled ones are already in the deck.
                        LocalClinicalVault.attachHospitalCapsules(assetIndex)
                        HospitalCapsuleIndex.merge(documents + LocalClinicalVault.compiledDeckDocument())
                    }.getOrDefault(
                        HospitalCapsuleIndex.merge(listOf(LocalClinicalVault.compiledDeckDocument()))
                    )
                } ?: HospitalCapsuleIndex.EMPTY
            }
            HospitalCapsuleRegistry.attach(index)
            index
        }
    }

    suspend fun searchPearls(
        query: String,
        scope: ClinicalKnowledgeScope = ClinicalKnowledgeScope.ALL,
        categoryFilter: ClinicalCategoryTag? = null,
        limit: Int = 24,
        maxEdits: Int = 2
    ): List<ClinicalKnowledgePearl> {
        return searchPearlsFaceted(
            query = query,
            facets = ClinicalFacetFilter(scope = scope, categoryTag = categoryFilter),
            limit = limit,
            maxEdits = maxEdits
        ).pearls
    }

    suspend fun searchPearlsFaceted(
        query: String,
        facets: ClinicalFacetFilter = ClinicalFacetFilter(),
        limit: Int = 24,
        maxEdits: Int = 2
    ): FacetedClinicalSearchResult {
        val all = getAllClinicalPearls()
        if (all.isEmpty()) return FacetedClinicalSearchResult()

        return withContext(Dispatchers.Default) {
            val trimmed = query.trim()

            // Step 1: Retrieve & score query-matched pool across ALL vaults so facet counts reflect actual query hits.
            val scoredMatches: List<Pair<ClinicalKnowledgePearl, Double>> = if (trimmed.isEmpty()) {
                all.sortedWith(
                    compareByDescending<ClinicalKnowledgePearl> {
                        when (it.sourceVault) {
                            ClinicalVaultSource.DAVIDSON -> 6
                            ClinicalVaultSource.MANDELL -> 5
                            ClinicalVaultSource.NEONATAL_DONN_SINHA -> 5
                            ClinicalVaultSource.VENTILATION_SPRINGER -> 5
                            ClinicalVaultSource.BRUNNER_NURSING -> 3
                            ClinicalVaultSource.HARRISON -> 2
                            ClinicalVaultSource.MASTER_VAULT -> 1
                        }
                    }.thenByDescending { it.summary.length.coerceAtMost(260) }
                ).map { it to 1.0 }
            } else {
                val expandedQuery = buildBilingualExpandedQuery(trimmed)
                val scored = ArrayList<Pair<ClinicalKnowledgePearl, Double>>(all.size)
                for (pearl in all) {
                    val leadHeading = pearl.summary.trim().substringBefore('\n').take(130)
                    val specificKeyword = pearl.keyword.takeUnless {
                        it.equals("Internal Medicine", ignoreCase = true) ||
                            it.equals("Clinical Protocol", ignoreCase = true)
                    }.orEmpty()
                    val primaryFields = buildList {
                        if (specificKeyword.isNotBlank()) add(specificKeyword)
                        if (pearl.chapter.isNotBlank()) add(pearl.chapter)
                        if (leadHeading.isNotBlank()) add(leadHeading)
                        if (pearl.rawCategory.isNotBlank()) add(pearl.rawCategory)
                        add(pearl.categoryTag.labelEn)
                        add(pearl.categoryTag.labelAr)
                    }

                    var score = com.example.core.search.ClinicalZeroNoiseSearchEngine.scorePrimaryText(
                        query = trimmed,
                        primaryFields = primaryFields,
                        maxEdits = maxEdits.coerceAtMost(1)
                    )
                    if (score <= 0.0 && !expandedQuery.equals(trimmed, ignoreCase = true)) {
                        score = com.example.core.search.ClinicalZeroNoiseSearchEngine.scorePrimaryText(
                            query = expandedQuery,
                            primaryFields = primaryFields,
                            maxEdits = maxEdits.coerceAtMost(1)
                        )
                    }
                    if (score > 0.0) {
                        score += when (pearl.sourceVault) {
                            ClinicalVaultSource.DAVIDSON -> 2.0
                            ClinicalVaultSource.MANDELL,
                            ClinicalVaultSource.NEONATAL_DONN_SINHA,
                            ClinicalVaultSource.VENTILATION_SPRINGER -> 2.2
                            ClinicalVaultSource.BRUNNER_NURSING -> 1.8
                            ClinicalVaultSource.HARRISON ->
                                if (facets.scope == ClinicalKnowledgeScope.HARRISON_VAULT || facets.scope == ClinicalKnowledgeScope.ALL) 1.5 else 0.0
                            ClinicalVaultSource.MASTER_VAULT -> 0.0
                        }
                        scored.add(pearl to score)
                    }
                }
                scored.sortedWith(
                    compareByDescending<Pair<ClinicalKnowledgePearl, Double>> { it.second }
                        .thenByDescending { it.first.sourceVault == ClinicalVaultSource.DAVIDSON }
                        .thenByDescending { it.first.isHarrison }
                        .thenBy { it.first.page }
                )
            }

            // Step 2: Compute facet counts across matched items
            val scopeCounts = HashMap<ClinicalKnowledgeScope, Int>()
            val categoryCounts = HashMap<ClinicalCategoryTag, Int>()
            val specialtyCounts = HashMap<ClinicalSpecialtyFacet, Int>()
            var redFlagsCount = 0

            for ((pearl, _) in scoredMatches) {
                for (s in ClinicalKnowledgeScope.entries) {
                    if (matchesScope(pearl, s)) {
                        scopeCounts[s] = (scopeCounts[s] ?: 0) + 1
                    }
                }
                categoryCounts[pearl.categoryTag] = (categoryCounts[pearl.categoryTag] ?: 0) + 1
                for (spec in ClinicalSpecialtyFacet.entries) {
                    if (matchesSpecialty(pearl, spec)) {
                        specialtyCounts[spec] = (specialtyCounts[spec] ?: 0) + 1
                    }
                }
                if (pearl.redFlags.isNotEmpty()) {
                    redFlagsCount++
                }
            }

            // Step 3: Filter by active facets
            val filtered = scoredMatches.asSequence()
                .map { it.first }
                .filter { pearl ->
                    matchesScope(pearl, facets.scope) &&
                        (facets.categoryTag == null || pearl.categoryTag == facets.categoryTag) &&
                        matchesSpecialty(pearl, facets.specialty) &&
                        (!facets.hasRedFlagsOnly || pearl.redFlags.isNotEmpty())
                }
                .toList()

            FacetedClinicalSearchResult(
                pearls = filtered.take(limit),
                totalMatches = filtered.size,
                countsByScope = scopeCounts,
                countsByCategory = categoryCounts,
                countsBySpecialty = specialtyCounts,
                redFlagsMatchCount = redFlagsCount
            )
        }
    }

    suspend fun suggestTopics(prefix: String, limit: Int = 8): List<String> {
        getAllClinicalPearls()
        val trie = cachedTrie ?: return emptyList()
        val clean = prefix.trim()
        if (clean.isEmpty()) return emptyList()
        val expanded = buildBilingualExpandedQuery(clean)
        val direct = trie.searchPrefix(clean, limit = limit)
        if (direct.size >= limit || expanded.equals(clean, ignoreCase = true)) {
            return direct
        }
        val extra = expanded.split(' ')
            .filter { it.length >= 3 }
            .flatMap { trie.searchPrefix(it, limit = limit) }
        return (direct + extra).distinct().take(limit)
    }

    companion object {
        const val HARRISON_ASSET_NAME = "harrison_core_pearls.json"
        const val HARRISON_HEPATOLOGY_ASSET_NAME = "harrison_hepatology_pearls.json"
        const val DAVIDSON_ASSET_NAME = "davidsons_clinical_vault.json"
        const val BRUNNER_NURSING_ASSET_NAME = "master_nursing_care_vault.json"
        const val MANDELL_ASSET_NAME = "mandell_infectious_diseases_vault.json"
        const val NEONATAL_DONN_SINHA_ASSET_NAME = "neonatal_respiratory_care_vault.json"
        const val VENTILATION_SPRINGER_ASSET_NAME = "mechanical_ventilation_neonates_vault.json"
        const val MASTER_ASSET_NAME = "master_clinical_knowledge.json"

        /** PR-023 — the two bundled capsule documents, indexed before any pearl. */
        val HOSPITAL_CAPSULE_ASSETS: List<String> = listOf(
            "clinical_knowledge/campbell_orthopaedics_15th.json",
            "clinical_knowledge/alanhar_drive_vault_merged.json"
        )

        /**
         * A 5 MB capsule deck on a cold device, with its own ceiling. Separate from [LOAD_TIMEOUT_MS] so the
         * pearls keep their 10 s budget even when the capsules are slow.
         */
        private const val CAPSULE_LOAD_TIMEOUT_MS = 6_000L
        private const val LOAD_TIMEOUT_MS = 10_000L
        private const val GENERIC_EN_FALLBACK = "respiratory critical care intensive care guideline"

        private val INTERNAL_MED_ARABIC_SYNONYMS: List<Pair<List<String>, String>> = listOf(
            listOf("كبد", "الكبد", "امراض الكبد", "تليف الكبد", "تشمع الكبد", "يرقان", "اليرقان", "استسقاء", "فشل كبدي", "اعتلال دماغي كبدي", "دوالي المريء", "التهاب الكبد") to "liver disease hepatic cirrhosis ascites jaundice encephalopathy varices hepatorenal hepatitis",
            listOf("كلوي", "الكلى", "فشل كلوي", "كلية", "كلى") to "kidney renal failure transplantation",
            listOf("سمنة", "بدانة", "السمنة") to "obesity",
            listOf("سكري", "السكري", "سكر", "حماض كيتوني", "كيتوني") to "diabetes mellitus hyperglycemia insulin dka ketoacidosis",
            listOf("فطريات", "فطرية", "فطري") to "fungal infections amphotericin",
            listOf("الم", "الالم", "وجع", "الم عصبي") to "pain neuropathic opioids analgesic",
            listOf("صداع", "الشقيقة", "شقيقة", "الصداع") to "headache migraine",
            listOf("اكتئاب", "الاكتئاب") to "depression",
            listOf("هذيان", "الهذيان") to "delirium haloperidol",
            listOf("التهاب رئوي", "ذات الرئة") to "pneumonia",
            listOf("قصور القلب", "فشل القلب", "قلب", "وذمة رئوية") to "heart failure congestive pulmonary edema fantastic four",
            listOf("ضغط", "ارتفاع الضغط") to "hypertension",
            listOf("سرطان", "ورم", "اورام") to "cancer oncology carcinoma",
            listOf("ربو", "الربو") to "asthma",
            listOf("انسداد رئوي", "فشل تنفسي", "ضائقة تنفسية") to "copd respiratory failure ards niv bipap rds",
            listOf("انتان", "إنتان", "صدمة إنتانية", "صدمة انتانية", "الصدمة الإنتانية", "تسمم دم") to "sepsis septic shock sepsis-3 norepinephrine lactate sofa",
            listOf("التهاب الشغاف", "التهاب شغاف القلب", "شغاف القلب", "شغاف") to "endocarditis infective endocarditis duke criteria tee",
            listOf("المطثية العسيرة", "التهاب القولون الغشائي") to "clostridioides difficile cdi fidaxomicin vancomycin",
            listOf("حمى قلة العدلات", "قلة العدلات", "عدلات") to "febrile neutropenia anc cefepime meropenem",
            listOf("التهاب اللفافة الناخر", "اللفافة الناخر", "آكلة اللحوم") to "necrotizing fasciitis nsti clindamycin lrinec",
            listOf("السورفاكتانت", "سورفاكتانت", "علاج السورفاكتانت") to "surfactant lisa mist rds poractant",
            listOf("أكسيد النيتريك", "اكسيد النيتريك", "ارتفاع الضغط الرئوي المستمر") to "ino nitric oxide pphn oxygenation index",
            listOf("خلل التنسج القصبي", "ديكساميثازون للخدج") to "bpd dart bronchopulmonary dysplasia dexamethasone",
            listOf("التهوية الترددية", "تهوية ترددية", "عالية التردد") to "hfov high-frequency oscillatory ventilation",
            listOf("صرير نزع الأنبوب", "صرير نزع الانبوب", "صرير", "نزع الأنبوب", "نزع الانبوب", "فطام المنفسة") to "extubation stridor cuff leak sbt weaning",
            listOf("ماندل") to "mandell",
            listOf("دون وسينها", "سبرينغر", "خدج", "مواليد") to "neonatal respiratory mechanical ventilation neonates children",
            listOf("تمريض", "رعاية تمريضية", "برونر", "ناندا") to "nursing care plan nanda assessment interventions",
            listOf("ديفيدسون") to "davidson",
            listOf("علاج", "معالجة", "دواء", "ادوية", "جرعة") to "treatment therapy dose first-line pharmacotherapy",
            listOf("تشخيص", "معايير", "فحص") to "diagnosis diagnostic criteria gold standard",
            listOf("تدبير", "بروتوكول") to "management protocol"
        )

        private val CLINICAL_ABBREVIATION_EXPANSIONS: List<Pair<Regex, String>> = listOf(
            Regex("\\bc\\.?\\s*diff(icile)?\\b", RegexOption.IGNORE_CASE) to "clostridioides difficile cdi",
            Regex("\\brds\\b", RegexOption.IGNORE_CASE) to "neonatal rds surfactant lisa mist",
            Regex("\\blisa\\b", RegexOption.IGNORE_CASE) to "lisa mist surfactant rds",
            Regex("\\bpphn\\b", RegexOption.IGNORE_CASE) to "persistent pulmonary hypertension newborn ino",
            Regex("\\bino\\b", RegexOption.IGNORE_CASE) to "ino nitric oxide pphn",
            Regex("\\bbpd\\b", RegexOption.IGNORE_CASE) to "bpd dart bronchopulmonary dysplasia",
            Regex("\\bdart\\b", RegexOption.IGNORE_CASE) to "dart bpd corticosteroids",
            Regex("\\bhfov\\b", RegexOption.IGNORE_CASE) to "hfov high-frequency oscillatory ventilation",
            Regex("\\bpards\\b", RegexOption.IGNORE_CASE) to "pards pediatric ards palicc-2",
            Regex("\\bpalicc(-?2)?\\b", RegexOption.IGNORE_CASE) to "palicc-2 pards pediatric ards",
            Regex("\\bneutropenia\\b", RegexOption.IGNORE_CASE) to "febrile neutropenia immunocompromised anc",
            Regex("\\bendocarditis\\b", RegexOption.IGNORE_CASE) to "infective endocarditis duke",
            Regex("\\bstridor\\b", RegexOption.IGNORE_CASE) to "post-extubation stridor extubation cuff leak",
            Regex("\\bextubation\\b", RegexOption.IGNORE_CASE) to "extubation readiness stridor sbt"
        )

        @Volatile
        private var sharedInstance: ClinicalKnowledgeRepository? = null

        fun getInstance(context: Context? = null): ClinicalKnowledgeRepository {
            sharedInstance?.let { return it }
            return synchronized(this) {
                sharedInstance ?: ClinicalKnowledgeRepository(context?.applicationContext).also {
                    sharedInstance = it
                }
            }
        }

        internal fun matchesScope(pearl: ClinicalKnowledgePearl, scope: ClinicalKnowledgeScope): Boolean =
            when (scope) {
                ClinicalKnowledgeScope.ALL -> true
                ClinicalKnowledgeScope.HARRISON_VAULT ->
                    pearl.sourceVault == ClinicalVaultSource.HARRISON || pearl.isHarrison
                ClinicalKnowledgeScope.DAVIDSON_VAULT ->
                    pearl.sourceVault == ClinicalVaultSource.DAVIDSON
                ClinicalKnowledgeScope.MANDELL_INFECTIOUS_VAULT ->
                    pearl.sourceVault == ClinicalVaultSource.MANDELL
                ClinicalKnowledgeScope.NEONATAL_VENTILATION_VAULT ->
                    pearl.sourceVault == ClinicalVaultSource.NEONATAL_DONN_SINHA ||
                        pearl.sourceVault == ClinicalVaultSource.VENTILATION_SPRINGER
                ClinicalKnowledgeScope.BRUNNER_NURSING_VAULT ->
                    pearl.sourceVault == ClinicalVaultSource.BRUNNER_NURSING
                ClinicalKnowledgeScope.DIAGNOSTIC_TREATMENT_PROTOCOLS ->
                    pearl.categoryTag == ClinicalCategoryTag.TREATMENT ||
                        pearl.categoryTag == ClinicalCategoryTag.DIAGNOSIS ||
                        pearl.categoryTag == ClinicalCategoryTag.MANAGEMENT ||
                        pearl.categoryTag == ClinicalCategoryTag.PROTOCOL ||
                        pearl.categoryTag == ClinicalCategoryTag.DRUG
            }

        internal fun matchesSpecialty(pearl: ClinicalKnowledgePearl, specialty: ClinicalSpecialtyFacet): Boolean {
            if (specialty == ClinicalSpecialtyFacet.ALL) return true
            if (specialty == ClinicalSpecialtyFacet.NURSING_NANDA) {
                return pearl.sourceVault == ClinicalVaultSource.BRUNNER_NURSING ||
                    pearl.rawCategory.contains("nanda", ignoreCase = true) ||
                    pearl.chapter.contains("nursing", ignoreCase = true)
            }
            val text = "${pearl.chapter} ${pearl.keyword} ${pearl.cleanBookTitle} ${pearl.summary.take(260)}".lowercase()
            return when (specialty) {
                ClinicalSpecialtyFacet.ALL -> true
                ClinicalSpecialtyFacet.INTERNAL_MEDICINE ->
                    pearl.isHarrison || pearl.sourceVault == ClinicalVaultSource.DAVIDSON ||
                        pearl.sourceVault == ClinicalVaultSource.MANDELL ||
                        text.contains("internal medicine") || text.contains("harrison") || text.contains("davidson")
                ClinicalSpecialtyFacet.CARDIOLOGY ->
                    text.contains("cardio") || text.contains("heart failure") || text.contains("hypertension") ||
                        text.contains("arrhythmia") || text.contains("acs") || text.contains("myocardial") ||
                        text.contains("endocarditis")
                ClinicalSpecialtyFacet.RESPIRATORY ->
                    pearl.sourceVault == ClinicalVaultSource.NEONATAL_DONN_SINHA ||
                        pearl.sourceVault == ClinicalVaultSource.VENTILATION_SPRINGER ||
                        text.contains("respirat") || text.contains("copd") || text.contains("ards") ||
                        text.contains("asthma") || text.contains("ventilation") || text.contains("pneumonia") ||
                        text.contains("egan") || text.contains("peep") || text.contains("hfov") ||
                        text.contains("pards") || text.contains("surfactant") || text.contains("pphn") ||
                        text.contains("bpd") || text.contains("extubation") || text.contains("stridor")
                ClinicalSpecialtyFacet.CRITICAL_CARE_SEPSIS ->
                    pearl.sourceVault == ClinicalVaultSource.MANDELL ||
                        pearl.sourceVault == ClinicalVaultSource.VENTILATION_SPRINGER ||
                        text.contains("critical care") || text.contains("icu") || text.contains("sepsis") ||
                        text.contains("shock") || text.contains("marino") || text.contains("lactate")
                ClinicalSpecialtyFacet.INFECTIOUS_DISEASES ->
                    pearl.sourceVault == ClinicalVaultSource.MANDELL ||
                        text.contains("infect") || text.contains("endocarditis") || text.contains("sepsis") ||
                        text.contains("difficile") || text.contains("neutropenia") || text.contains("fasciitis")
                ClinicalSpecialtyFacet.NEONATAL_PEDIATRICS ->
                    pearl.sourceVault == ClinicalVaultSource.NEONATAL_DONN_SINHA ||
                        pearl.sourceVault == ClinicalVaultSource.VENTILATION_SPRINGER ||
                        text.contains("neonat") || text.contains("pediatric") || text.contains("newborn") ||
                        text.contains("prematur") || text.contains("pards") || text.contains("palicc") ||
                        text.contains("pphn") || text.contains("lisa") || text.contains("bpd") || text.contains("hfov")
                ClinicalSpecialtyFacet.ENDOCRINE_RENAL ->
                    text.contains("diabet") || text.contains("dka") || text.contains("ketoacidosis") ||
                        text.contains("renal") || text.contains("kidney") || text.contains("electrolyte") ||
                        text.contains("insulin") || text.contains("creatinine")
                ClinicalSpecialtyFacet.NURSING_NANDA -> false
            }
        }

        internal fun buildBilingualExpandedQuery(rawQuery: String): String {
            val trimmed = rawQuery.trim()
            if (trimmed.isEmpty()) return ""
            val hasArabic = trimmed.any { it in '\u0600'..'\u06FF' }
            val normArabic = if (hasArabic) MedicalSearchAccelerator.normalizeClinicalText(trimmed) else ""
            val extraTerms = LinkedHashSet<String>()

            for ((pattern, expansion) in CLINICAL_ABBREVIATION_EXPANSIONS) {
                if (pattern.containsMatchIn(trimmed)) {
                    extraTerms.add(expansion)
                }
            }

            if (hasArabic) {
                val meshTranslation = MultiDatabaseSearchService.translateArabicToEnglishClinicalTerms(trimmed)
                if (meshTranslation.isNotBlank() &&
                    !meshTranslation.equals(GENERIC_EN_FALLBACK, ignoreCase = true) &&
                    !meshTranslation.equals(trimmed, ignoreCase = true)
                ) {
                    extraTerms.add(meshTranslation)
                }

                for ((triggers, enTerms) in INTERNAL_MED_ARABIC_SYNONYMS) {
                    val matched = triggers.any { trig ->
                        val normTrig = MedicalSearchAccelerator.normalizeClinicalText(trig)
                        normArabic.contains(normTrig)
                    }
                    if (matched) {
                        extraTerms.add(enTerms)
                    }
                }
            }

            return if (extraTerms.isEmpty()) {
                trimmed
            } else {
                "$trimmed ${extraTerms.joinToString(" ")}"
            }
        }

        private fun dedupKeyFor(pearl: ClinicalKnowledgePearl): String =
            "${pearl.page}_${pearl.summary.take(96).lowercase().trim()}"

        internal fun normalizeBookTitle(rawBook: String, forceHarrison: Boolean): Pair<String, Boolean> {
            val trimmed = rawBook.trim()
            val isHarrison = forceHarrison || trimmed.contains("harrison", ignoreCase = true)
            if (isHarrison) {
                return "Harrison's Internal Medicine" to true
            }
            val cleaned = trimmed
                .removeSuffix(".pdf")
                .replace('_', ' ')
                .replace(Regex("\\s+"), " ")
                .trim()
            return cleaned.ifEmpty { "Clinical Reference Textbook" } to false
        }

        internal fun classifyCategory(rawCategory: String, summary: String): ClinicalCategoryTag {
            val catLower = rawCategory.lowercase()
            val sumLower = summary.lowercase()
            return when {
                catLower.contains("treatment") || catLower.contains("معالجة") || catLower.contains("أدوية") ->
                    ClinicalCategoryTag.TREATMENT
                catLower.contains("diagnosis") || catLower.contains("تشخيص") || catLower.contains("معايير") ->
                    ClinicalCategoryTag.DIAGNOSIS
                catLower.contains("calculator") ->
                    ClinicalCategoryTag.CALCULATOR
                catLower.contains("drug") ->
                    ClinicalCategoryTag.DRUG
                catLower.contains("protocol") -> {
                    when {
                        sumLower.startsWith("management") -> ClinicalCategoryTag.MANAGEMENT
                        sumLower.contains("first-line") || sumLower.contains("treatment") -> ClinicalCategoryTag.TREATMENT
                        else -> ClinicalCategoryTag.PROTOCOL
                    }
                }
                sumLower.contains("first-line") || sumLower.startsWith("treatment") || sumLower.contains("treatment of") ->
                    ClinicalCategoryTag.TREATMENT
                sumLower.contains("diagnostic criteria") || sumLower.contains("gold standard") || sumLower.contains("diagnosis") ->
                    ClinicalCategoryTag.DIAGNOSIS
                sumLower.startsWith("management") || sumLower.contains("management of") ->
                    ClinicalCategoryTag.MANAGEMENT
                else -> ClinicalCategoryTag.PEARL
            }
        }

        internal fun openAssetOrFallbackStream(context: Context?, assetFileName: String): InputStream? {
            if (context != null) {
                runCatching {
                    return context.assets.open(assetFileName)
                }
            }
            val candidateFiles = listOf(
                File("app/src/main/assets/$assetFileName"),
                File("src/main/assets/$assetFileName"),
                File("../app/src/main/assets/$assetFileName")
            )
            for (file in candidateFiles) {
                if (file.exists() && file.isFile) {
                    return file.inputStream()
                }
            }
            return ClinicalKnowledgeRepository::class.java.classLoader
                ?.getResourceAsStream("assets/$assetFileName")
                ?: ClinicalKnowledgeRepository::class.java.classLoader
                    ?.getResourceAsStream(assetFileName)
        }

        fun parseDavidsonVaultFromStream(inputStream: InputStream): List<ClinicalKnowledgePearl> {
            return runCatching {
                inputStream.source().buffer().use { buffered ->
                    val reader = JsonReader.of(buffered)
                    if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) return emptyList()
                    var edition = "24th International Edition"
                    var vaultTitle = "Davidson's Principles and Practice of Medicine"
                    val results = mutableListOf<ClinicalKnowledgePearl>()

                    reader.beginObject()
                    while (reader.hasNext()) {
                        when (reader.nextName()) {
                            "vault_name" -> vaultTitle = reader.nextStringOrEmpty().ifBlank { vaultTitle }
                            "edition" -> edition = reader.nextStringOrEmpty().ifBlank { edition }
                            "clinical_modules" -> {
                                if (reader.peek() == JsonReader.Token.BEGIN_ARRAY) {
                                    reader.beginArray()
                                    while (reader.hasNext()) {
                                        parseDavidsonModule(reader, edition)?.let { results.add(it) }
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
                    results
                }
            }.getOrDefault(emptyList())
        }

        private fun parseDavidsonModule(reader: JsonReader, edition: String): ClinicalKnowledgePearl? {
            if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
                reader.skipValue()
                return null
            }
            var topicId = ""
            var diseaseAr = ""
            var diseaseEn = ""
            var chapter = ""
            var pageRef = ""
            var diagnostic = emptyList<String>()
            var pharmaco = emptyList<String>()
            var criticalPearls = ""
            var redFlags = emptyList<String>()

            reader.beginObject()
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "topic_id" -> topicId = reader.nextStringOrEmpty()
                    "disease_ar" -> diseaseAr = reader.nextStringOrEmpty()
                    "disease_en" -> diseaseEn = reader.nextStringOrEmpty()
                    "chapter" -> chapter = reader.nextStringOrEmpty()
                    "page_reference" -> pageRef = reader.nextStringOrEmpty()
                    "diagnostic_criteria" -> diagnostic = reader.nextStringList()
                    "pharmacotherapy" -> pharmaco = reader.nextStringList()
                    "critical_pearls" -> criticalPearls = reader.nextStringOrEmpty()
                    "red_flags" -> redFlags = reader.nextStringList()
                    else -> reader.skipValue()
                }
            }
            reader.endObject()

            if (diseaseEn.isBlank() && diseaseAr.isBlank()) return null
            val firstPage = Regex("\\d+").find(pageRef)?.value?.toIntOrNull() ?: 0
            val summary = buildString {
                if (chapter.isNotBlank()) appendLine("$chapter • $pageRef")
                if (diagnostic.isNotEmpty()) {
                    appendLine("Diagnostic Criteria (التشخيص):")
                    diagnostic.forEach { appendLine("• $it") }
                }
                if (pharmaco.isNotEmpty()) {
                    appendLine("Pharmacotherapy & Management (العلاج):")
                    pharmaco.forEach { appendLine("• $it") }
                }
                if (criticalPearls.isNotBlank()) {
                    appendLine("Clinical Pearl: $criticalPearls")
                }
                if (redFlags.isNotEmpty()) {
                    appendLine("Red Flags (علامات الخطر):")
                    redFlags.forEach { appendLine("⚠ $it") }
                }
            }.trim()

            return ClinicalKnowledgePearl(
                id = topicId.ifBlank { "dav_${resultsIdSafe(diseaseEn)}" },
                book = "Davidson's Principles and Practice of Medicine ($edition)",
                cleanBookTitle = "Davidson's Medicine (24th Ed)",
                page = firstPage,
                rawCategory = if (pharmaco.isNotEmpty()) "Treatment & Diagnostic Module" else "Diagnosis",
                categoryTag = if (pharmaco.isNotEmpty()) ClinicalCategoryTag.TREATMENT else ClinicalCategoryTag.DIAGNOSIS,
                keyword = "$diseaseEn ($diseaseAr)",
                summary = summary,
                isHarrison = false,
                isCached = true,
                cachedAtLabel = "Davidson's Principles & Practice ($edition)",
                sourceVault = ClinicalVaultSource.DAVIDSON,
                pageReference = pageRef,
                chapter = chapter,
                diagnosticCriteria = diagnostic,
                pharmacotherapy = pharmaco,
                criticalPearls = criticalPearls,
                redFlags = redFlags
            )
        }

        fun parseClinicalTopicVaultFromStream(
            inputStream: InputStream,
            sourceVault: ClinicalVaultSource,
            cleanBookTitle: String,
            rawCategory: String,
            defaultCachedLabel: String
        ): List<ClinicalKnowledgePearl> {
            return runCatching {
                inputStream.source().buffer().use { buffered ->
                    val reader = JsonReader.of(buffered)
                    if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) return emptyList()
                    var referenceTitle = defaultCachedLabel
                    val results = mutableListOf<ClinicalKnowledgePearl>()

                    reader.beginObject()
                    while (reader.hasNext()) {
                        when (reader.nextName()) {
                            "reference" -> referenceTitle = reader.nextStringOrEmpty().ifBlank { referenceTitle }
                            "topics" -> {
                                if (reader.peek() == JsonReader.Token.BEGIN_ARRAY) {
                                    reader.beginArray()
                                    while (reader.hasNext()) {
                                        parseTopicVaultItem(
                                            reader = reader,
                                            sourceVault = sourceVault,
                                            referenceBook = referenceTitle,
                                            cleanBookTitle = cleanBookTitle,
                                            rawCategory = rawCategory
                                        )?.let { results.add(it) }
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
                    results
                }
            }.getOrDefault(emptyList())
        }

        private fun parseTopicVaultItem(
            reader: JsonReader,
            sourceVault: ClinicalVaultSource,
            referenceBook: String,
            cleanBookTitle: String,
            rawCategory: String
        ): ClinicalKnowledgePearl? {
            if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
                reader.skipValue()
                return null
            }
            var topicId = ""
            var diseaseAr = ""
            var diseaseEn = ""
            var chapter = ""
            var pageRef = ""
            var clinicalPearls = ""
            var investigations = emptyList<String>()
            var management = emptyList<String>()
            var redFlags = emptyList<String>()

            reader.beginObject()
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "id", "topic_id" -> topicId = reader.nextStringOrEmpty()
                    "disease_ar" -> diseaseAr = reader.nextStringOrEmpty()
                    "disease_en" -> diseaseEn = reader.nextStringOrEmpty()
                    "chapter" -> chapter = reader.nextStringOrEmpty()
                    "page", "page_reference" -> pageRef = reader.nextStringOrEmpty()
                    "clinical_pearls", "critical_pearls" -> clinicalPearls = reader.nextStringOrEmpty()
                    "investigations", "diagnostic_criteria" -> investigations = reader.nextStringList()
                    "management", "pharmacotherapy" -> management = reader.nextStringList()
                    "red_flags" -> redFlags = reader.nextStringList()
                    else -> reader.skipValue()
                }
            }
            reader.endObject()

            if (diseaseEn.isBlank() && diseaseAr.isBlank()) return null
            val firstPage = Regex("\\d+").find(pageRef)?.value?.toIntOrNull() ?: 0
            val summary = buildString {
                if (chapter.isNotBlank() || pageRef.isNotBlank()) {
                    appendLine(listOf(chapter, pageRef).filter { it.isNotBlank() }.joinToString(" • "))
                }
                if (clinicalPearls.isNotBlank()) {
                    appendLine("Clinical Pearl: $clinicalPearls")
                }
                if (investigations.isNotEmpty()) {
                    appendLine("Investigations & Criteria (الفحوصات والمعايير):")
                    investigations.forEach { appendLine("• $it") }
                }
                if (management.isNotEmpty()) {
                    appendLine("Management & Protocols (التدبير والعلاج):")
                    management.forEach { appendLine("• $it") }
                }
                if (redFlags.isNotEmpty()) {
                    appendLine("Red Flags (علامات الخطر):")
                    redFlags.forEach { appendLine("⚠ $it") }
                }
            }.trim()

            return ClinicalKnowledgePearl(
                id = topicId.ifBlank { "${sourceVault.name.lowercase()}_${resultsIdSafe(diseaseEn)}" },
                book = referenceBook,
                cleanBookTitle = cleanBookTitle,
                page = firstPage,
                rawCategory = rawCategory,
                categoryTag = if (management.isNotEmpty()) ClinicalCategoryTag.PROTOCOL else ClinicalCategoryTag.DIAGNOSIS,
                keyword = listOf(diseaseEn, diseaseAr.takeIf { it.isNotBlank() }?.let { "($it)" })
                    .filterNotNull()
                    .joinToString(" "),
                summary = summary,
                isHarrison = false,
                isCached = true,
                cachedAtLabel = referenceBook,
                sourceVault = sourceVault,
                pageReference = pageRef,
                chapter = chapter,
                diagnosticCriteria = investigations,
                pharmacotherapy = management,
                criticalPearls = clinicalPearls,
                redFlags = redFlags
            )
        }

        private fun resultsIdSafe(value: String): String =
            value.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')

        fun parsePearlsFromStream(
            inputStream: InputStream,
            forceHarrison: Boolean = false,
            idPrefix: String = "ckv"
        ): List<ClinicalKnowledgePearl> {
            return runCatching {
                inputStream.source().buffer().use { bufferedSource ->
                    val reader = JsonReader.of(bufferedSource)
                    if (reader.peek() != JsonReader.Token.BEGIN_ARRAY) return emptyList()
                    val results = ArrayList<ClinicalKnowledgePearl>(2048)
                    var index = 0
                    reader.beginArray()
                    while (reader.hasNext()) {
                        var book = ""
                        var page = 0
                        var category = ""
                        var keyword = ""
                        var summary = ""

                        reader.beginObject()
                        while (reader.hasNext()) {
                            when (reader.nextName()) {
                                "book", "source_book", "sourceBook" -> book = reader.nextStringOrEmpty()
                                "page", "page_number" -> page = reader.nextIntOrZero()
                                "category", "specialty" -> category = reader.nextStringOrEmpty()
                                "keyword", "topic" -> keyword = reader.nextStringOrEmpty()
                                "summary", "clinical_summary", "clinical_pearl", "pearl" -> summary = reader.nextStringOrEmpty()
                                else -> reader.skipValue()
                            }
                        }
                        reader.endObject()

                        if (summary.isNotBlank() || book.isNotBlank()) {
                            val (cleanBook, isHarrison) = normalizeBookTitle(book, forceHarrison)
                            val tag = classifyCategory(category, summary)
                            val id = "${idPrefix}_${index}_p$page"
                            results.add(
                                ClinicalKnowledgePearl(
                                    id = id,
                                    book = book,
                                    cleanBookTitle = cleanBook,
                                    page = page,
                                    rawCategory = category,
                                    categoryTag = tag,
                                    keyword = keyword.ifBlank { if (isHarrison) "Internal Medicine" else "Clinical Protocol" },
                                    summary = summary.trim(),
                                    isHarrison = isHarrison,
                                    isCached = true,
                                    cachedAtLabel = if (isHarrison) {
                                        "Harrison's Internal Medicine (21st Ed)"
                                    } else {
                                        "Master Clinical Knowledge Vault"
                                    },
                                    sourceVault = if (isHarrison) ClinicalVaultSource.HARRISON else ClinicalVaultSource.MASTER_VAULT,
                                    pageReference = if (page > 0) "$page" else ""
                                )
                            )
                            index++
                        }
                    }
                    reader.endArray()
                    results
                }
            }.getOrDefault(emptyList())
        }

        private fun JsonReader.nextStringOrEmpty(): String {
            return if (peek() == JsonReader.Token.NULL) {
                nextNull<Unit>()
                ""
            } else {
                runCatching { nextString() }.getOrElse {
                    skipValue()
                    ""
                }
            }
        }

        private fun JsonReader.nextIntOrZero(): Int {
            return if (peek() == JsonReader.Token.NULL) {
                nextNull<Unit>()
                0
            } else {
                runCatching { nextInt() }.getOrElse {
                    skipValue()
                    0
                }
            }
        }

        private fun JsonReader.nextStringList(): List<String> {
            if (peek() != JsonReader.Token.BEGIN_ARRAY) {
                skipValue()
                return emptyList()
            }
            val list = mutableListOf<String>()
            beginArray()
            while (hasNext()) {
                val item = nextStringOrEmpty().trim()
                if (item.isNotEmpty()) list.add(item)
            }
            endArray()
            return list
        }

        internal fun buildIndexTrie(pearls: List<ClinicalKnowledgePearl>): MedicalPrefixTrie {
            val trie = MedicalPrefixTrie()
            for (pearl in pearls) {
                trie.insert(pearl.cleanBookTitle, pearl.id)
                if (pearl.keyword.isNotBlank()) {
                    trie.insert(pearl.keyword, pearl.id)
                }
                if (pearl.chapter.isNotBlank()) {
                    trie.insert(pearl.chapter, pearl.id)
                }
                if (pearl.rawCategory.isNotBlank()) {
                    trie.insert(pearl.rawCategory, pearl.id)
                }
                trie.insert(pearl.categoryTag.labelEn, pearl.id)
                trie.insert(pearl.categoryTag.labelAr, pearl.id)
                val combinedText = buildString {
                    append(pearl.summary.take(360))
                    if (pearl.criticalPearls.isNotBlank()) {
                        append(' ')
                        append(pearl.criticalPearls)
                    }
                    pearl.redFlags.forEach {
                        append(' ')
                        append(it)
                    }
                }
                val summaryTokens = MedicalSearchAccelerator.tokenizeNormalized(
                    text = combinedText,
                    includeLightStems = true
                )
                for (tok in summaryTokens) {
                    if (tok.length >= 3) {
                        trie.insert(tok, pearl.id)
                    }
                }
            }
            return trie
        }
    }
}
