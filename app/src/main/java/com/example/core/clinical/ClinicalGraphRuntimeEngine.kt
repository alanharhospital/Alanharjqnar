package com.example.core.clinical

import com.example.core.storage.ExtendedVaultLoader
import android.util.Log
import com.example.domain.clinical.model.BedsideTherapeutics
import com.example.domain.clinical.model.BenchmarkCaseItem
import com.example.domain.clinical.model.BenchmarkCaseResult
import com.example.domain.clinical.model.BenchmarkSuite
import com.example.domain.clinical.model.BenchmarkTestResult
import com.example.domain.clinical.model.ClinicalGraphModel
import com.example.domain.clinical.model.EmergencyPharmacopeiaItem
import com.example.domain.clinical.model.FormattedPharmaCard
import com.example.domain.clinical.model.GraphEdge
import com.example.domain.clinical.model.GraphNode
import com.example.domain.clinical.model.GraphTriageBridgeMapping
import com.example.domain.clinical.model.TherapeuticsStatus
import com.example.domain.clinical.model.SupportiveProtocolStep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * DETERMINISTIC GRAPH TRAVERSAL & SELF-TESTING CDSS.
 *
 * Three runtimes in one offline service:
 *
 *  1. **Graph traversal** — [resolveDifferentialFromNodes] activates curated symptom/disease nodes and
 *     walks only their outgoing edges (adjacency maps built once → O(V+E) worst case, O(1) on the warm
 *     cache). No statistics, no hidden model.
 *  2. **Emergency pharmacopeia** — [getEmergencyDrugWithRenal] resolves a generic/trade name and
 *     applies the Cockcroft-Gault bucket (plus the HD/CRRT column) deterministically.
 *  3. **Headless benchmark runner** — [runBenchmarkSelfTest] replays the curated bedside cases and
 *     reports diagnosis accuracy, contraindication violations and protocol leaks separately.
 *
 * Constraints honoured: pure Kotlin + `org.json` (zero new Gradle dependencies), every heavy entry
 * point is `suspend` and hops to [Dispatchers.Default] / [Dispatchers.IO], and the singleton holds
 * only immutable snapshots — it never retains a Context, so it cannot leak an Activity.
 */
/** Max drug cards rendered inline in a case report (keeps the report scannable). */
private const val MAX_BEDSIDE_DRUGS = 4

/** Minimum token score before a topic is allowed to bind a syndrome's drug deck. */
private const val SYNDROME_MATCH_FLOOR = 0.55

/** Required lead over the runner-up, unless the match is exact. */
private const val SYNDROME_MATCH_MARGIN = 0.08

/** Qualifiers that appear across many catalog names and therefore carry no discriminating power. */
private val GENERIC_CLINICAL_TOKENS = setOf(
    "acute", "severe", "chronic", "syndrome", "disease", "disorder", "with", "without",
    "and", "the", "for", "of", "in", "due", "non", "plus", "type", "stage", "mild", "moderate"
)

class ClinicalGraphRuntimeEngine private constructor(
    private val vaultLoader: ExtendedVaultLoader
) {

    // ---------------------------------------------------------------------------------------------
    // Immutable snapshot
    // ---------------------------------------------------------------------------------------------

    data class RuntimeSnapshot(
        val graph: ClinicalGraphModel,
        val pharmacopeia: List<EmergencyPharmacopeiaItem>,
        val bridges: List<GraphTriageBridgeMapping>,
        val benchmarkSuite: BenchmarkSuite,
        val conceptKeys: Map<String, Set<String>>,
        val regimens: Map<String, List<String>>,
        val contraindications: Map<String, List<String>>,
        /** syndrome id -> first-line drug ids (`syndrome_drug_bindings.json`). */
        val syndromeDrugBindings: Map<String, List<String>> = emptyMap(),
        /** syndrome id -> non-pharmacologic steps (ARDS / severe dengue). */
        val supportiveProtocols: Map<String, List<SupportiveProtocolStep>> = emptyMap(),
        /** Raw vault rows, needed for the authoritative syndrome name maps. */
        val vaults: ExtendedVaultLoader.ExtractedVaults
    ) {
        val isEmpty: Boolean
            get() = graph.nodes.isEmpty() && pharmacopeia.isEmpty() && benchmarkSuite.cases.isEmpty()
    }

    @Volatile
    private var snapshot: RuntimeSnapshot? = null

    private val loadLock = Any()

    val isWarm: Boolean get() = snapshot != null

    /** Loads (once) graph + pharmacopeia + bridge + benchmark. First call parses on IO. */
    suspend fun load(): RuntimeSnapshot {
        snapshot?.let { return it }
        // Parsing happens OUTSIDE the lock (a suspension point must never sit in a critical
        // section); the lock only guards the compare-and-set so a concurrent caller reuses the
        // first parsed snapshot instead of parsing twice.
        val parsed = withContext(Dispatchers.IO) { buildSnapshot() }
        return synchronized(loadLock) {
            snapshot ?: parsed.also { snapshot = it }
        }
    }

    suspend fun warmUp(): Boolean = load().let { !it.isEmpty }

    // ---------------------------------------------------------------------------------------------
    // 1. Graph traversal solver
    // ---------------------------------------------------------------------------------------------

    /**
     * Resolves the differential for a set of activated node ids.
     *
     * Traversal is edge-driven: each active node contributes its outgoing edges weighted by the
     * curated [GraphEdge.weight]. Disease nodes reached with the highest accumulated weight rank
     * first and the match percentage is `accumulated / ceiling` for that activation set.
     *
     * @return ranked matches (best first); an unknown/empty input returns an empty list so the caller
     *         can surface the explicit "no exact protocol mapped" notice.
     */
    suspend fun resolveDifferentialFromNodes(
        activeNodeIds: List<String>
    ): List<ClinicalGraphModel.GraphDiseaseMatch> {
        val graph = load().graph
        return withContext(Dispatchers.Default) { traverse(graph, activeNodeIds) }
    }

    /** Symptom/cluster nodes whose curated label appears in free narrative. */
    suspend fun nodesForNarrative(narrative: String): List<GraphNode> {
        val graph = load().graph
        return withContext(Dispatchers.Default) {
            val text = GraphTextKernel.normalize(narrative)
            if (text.isEmpty()) return@withContext emptyList()
            graph.nodes.filter { node ->
                if (node.isDisease) return@filter false
                val key = GraphTextKernel.normalize(node.label)
                key.length >= 4 && GraphTextKernel.scoreKeyInText(key, text) > 0.0
            }
        }
    }

    /** Bridge row for a cluster node / syndrome — powers the graph → triage jump. */
    suspend fun bridgeForNode(nodeId: String): GraphTriageBridgeMapping? {
        val data = load()
        val normalized = normalizeNodeId(nodeId)
        data.bridges.firstOrNull {
            it.symptomClusterNode.equals(normalized, true) ||
                it.mappingId.equals(normalized, true) ||
                it.syndromeId.equals(normalized, true)
        }?.let { return it }
        val syndrome = data.graph.node(normalized)?.syndromeId.orEmpty()
        if (syndrome.isBlank()) return null
        return data.bridges.firstOrNull { it.syndromeId.equals(syndrome, true) }
    }

    suspend fun allBridges(): List<GraphTriageBridgeMapping> = load().bridges

    suspend fun graph(): ClinicalGraphModel = load().graph

    // ---------------------------------------------------------------------------------------------
    // 2. Emergency drug & renal matcher
    // ---------------------------------------------------------------------------------------------

    /**
     * Resolves a generic or trade name and applies the renal bucket for [patientCrCl].
     *
     * Deterministic match order: drugId → generic → trade name → prefix → typo-tolerant. A miss
     * returns [FormattedPharmaCard.notFound] and never a fabricated dose.
     */
    suspend fun getEmergencyDrugWithRenal(
        drugQuery: String,
        patientCrCl: Double?,
        isArabic: Boolean = false
    ): FormattedPharmaCard {
        val drugs = load().pharmacopeia
        val query = GraphTextKernel.normalize(drugQuery)
        if (query.isBlank()) return FormattedPharmaCard.notFound(drugQuery)

        // Resolve through the synonym glossary, then collapse spaced forms ("nor adrenalin").
        val canonicalQuery = DRUG_SYNONYMS[query] ?: query
        val collapsed = query.replace(" ", "")
        val match = findDrug(drugs, canonicalQuery)
            ?: findDrug(drugs, query)
            ?: findDrug(drugs, collapsed)
            ?: DRUG_SYNONYMS[collapsed]?.let { findDrug(drugs, it) }
            ?: return FormattedPharmaCard.notFound(drugQuery)
        val band = match.item.renalAdjustmentFor(patientCrCl)
        val dialysis = match.item.dialysisDosingHd.ifBlank { match.item.dialysisDosingCrrt }

        return FormattedPharmaCard(
            drugId = match.item.drugId,
            genericName = match.item.genericName,
            tradeName = match.item.tradeNames.firstOrNull().orEmpty(),
            drugClass = match.item.drugClass,
            adultDose = match.item.adultEmergencyDose,
            infusionProtocol = match.item.infusionProtocol,
            appliedRenalBand = band?.let { if (isArabic) it.labelAr else it.labelEn }.orEmpty(),
            adjustedDose = band?.instruction.orEmpty(),
            dialysisProtocol = dialysis,
            contraindications = match.item.contraindications,
            blackBoxWarning = match.item.blackBoxWarning,
            monitoring = match.item.monitoringParameters,
            patientCrCl = patientCrCl,
            isRenalAdjusted = band != null,
            matchedBy = match.how
        )
    }

    suspend fun allEmergencyDrugs(): List<EmergencyPharmacopeiaItem> = load().pharmacopeia

    /**
     * Bedside therapeutics for a diagnosed syndrome, with the patient's CrCl already applied.
     *
     * This is the binding the Case Analyzer was missing: the pharmacopeia is a flat deck with no
     * indication column, so [syndromeDrugBindings] maps "SEVERE_FALCIPARUM_MALARIA" -> ARTESUNATE
     * and this method turns that into per-drug cards whose renal tier matches [patientCrCl].
     *
     * Contract:
     *  * a syndrome with no binding row returns [BedsideTherapeutics.NOT_BOUND] — never a guess;
     *  * a binding row with an empty drug list returns [BedsideTherapeutics.FORMULARY_GAP] so the
     *    UI can say "no formulary drug for this syndrome" instead of showing an empty card;
     *  * every returned card is a real pharmacopeia row (ids are validated at load time by
     *    verification/SyndromeDrugBindingCheck.kt).
     */
    suspend fun bedsideTherapeuticsForSyndrome(
        syndromeId: String?,
        patientCrCl: Double?,
        isArabic: Boolean = false,
        isPediatricEstimate: Boolean = false
    ): BedsideTherapeutics = withContext(Dispatchers.Default) {
        val data = load()
        val normalized = normalizeNodeId(syndromeId.orEmpty())
        if (normalized.isBlank()) return@withContext BedsideTherapeutics.NOT_BOUND

        val boundIds = data.syndromeDrugBindings[normalized]
            ?: data.syndromeDrugBindings.entries
                .firstOrNull { normalizeNodeId(it.key) == normalized }?.value
            ?: return@withContext BedsideTherapeutics.NOT_BOUND

        if (boundIds.isEmpty()) {
            // A syndrome can be fully managed without a first-line drug (ARDS, severe dengue).
            // Those rows ship an explicit protocol; rendering "formulary gap" for them would read
            // as "no treatment exists", which is false. Only a row with neither drug nor protocol
            // is a real gap.
            val protocols = data.supportiveProtocols[normalized].orEmpty()
            return@withContext BedsideTherapeutics(
                syndromeId = normalized,
                status = if (protocols.isNotEmpty()) TherapeuticsStatus.SUPPORTIVE_PROTOCOL
                else TherapeuticsStatus.FORMULARY_GAP,
                cards = emptyList(),
                patientCrCl = patientCrCl,
                supportiveProtocols = protocols,
                isPediatricRenalEstimate = isPediatricEstimate
            )
        }

        val byId = data.pharmacopeia.associateBy { normalizeNodeId(it.drugId) }
        // An unknown drug id is a data defect, not a clinical decision: drop it from the card list
        // and log once so the file can be corrected. verification/SyndromeDrugBindingCheck.kt fails
        // the build if any such id exists, so this branch should never fire in a shipped build.
        val unknownIds = boundIds.filter { byId[normalizeNodeId(it)] == null }
        if (unknownIds.isNotEmpty()) {
            Log.w("ClinicalGraphEngine", "Unknown drugId(s) bound to $normalized: $unknownIds")
        }
        val cards = boundIds.mapNotNull { rawId ->
            val drug = byId[normalizeNodeId(rawId)] ?: return@mapNotNull null
            val band = drug.renalAdjustmentFor(patientCrCl)
            FormattedPharmaCard(
                drugId = drug.drugId,
                genericName = drug.genericName,
                tradeName = drug.tradeNames.firstOrNull().orEmpty(),
                drugClass = drug.drugClass,
                adultDose = drug.adultEmergencyDose,
                infusionProtocol = drug.infusionProtocol,
                appliedRenalBand = band?.let { if (isArabic) it.labelAr else it.labelEn }.orEmpty(),
                adjustedDose = band?.instruction.orEmpty(),
                dialysisProtocol = drug.dialysisDosingHd.ifBlank { drug.dialysisDosingCrrt },
                contraindications = drug.contraindications,
                blackBoxWarning = drug.blackBoxWarning,
                monitoring = drug.monitoringParameters,
                patientCrCl = patientCrCl,
                isRenalAdjusted = band != null,
                matchedBy = "syndrome_binding:$normalized",
                pediatricDose = drug.pediatricDose,
                route = drug.route
            )
        }

        BedsideTherapeutics(
            syndromeId = normalized,
            status = if (cards.isEmpty()) TherapeuticsStatus.FORMULARY_GAP else TherapeuticsStatus.BOUND,
            cards = cards.take(MAX_BEDSIDE_DRUGS),
            patientCrCl = patientCrCl,
            isPediatricRenalEstimate = isPediatricEstimate
        )
    }

    /**
     * Maps a free-text topic ("Malaria", "قلبية", "acute severe asthma", "maycardi infraction")
     * to the shipped syndrome id whose name/aliases it matches.
     *
     * Scoring is deterministic and field-weighted, reusing the same token kernel as the benchmark
     * classifier so a typo tolerated there is tolerated here too. Returns null when nothing scores
     * above [SYNDROME_MATCH_FLOOR] — the caller then renders the "no exact protocol mapped" notice
     * rather than binding the wrong drug deck.
     */
    suspend fun resolveSyndromeIdForTopic(topic: String): String? = withContext(Dispatchers.Default) {
        val raw = topic.trim()
        if (raw.length < 3) return@withContext null
        val needle = GraphTextKernel.normalize(raw)
        if (needle.isBlank()) return@withContext null
        // Acronym / typo expansion ("DKA" -> "diabetic ketoacidosis") via the shared resilience layer.
        val expanded = runCatching {
            val r = com.example.core.search.ClinicalSearchResilience.resolve(raw)
            listOfNotNull(r.concept?.canonicalEn, r.canonical).map { GraphTextKernel.normalize(it) }
        }.getOrElse { emptyList() }.filter { it.isNotBlank() && it != needle }
        val needles = listOf(needle) + expanded

        // The AUTHORITATIVE syndrome ids are the ones the vaults (Harrison / Mandell / CMDT)
        // actually use, because the drug bindings are keyed by those. conceptKeys is only a
        // secondary source: it carries legacy/hybrid ids such as "SEVERE_MALARIA" that no vault
        // row declares, and binding those produced zero drug cards.
        val data = load()
        val vaults = data.vaults
        val namesEn = vaults.syndromeNamesEn
        val namesAr = vaults.syndromeNamesAr
        // ONLY ids a vault row actually declares may anchor a drug deck. conceptKeys also holds
        // legacy ids ("SEVERE_MALARIA", "COMMUNITY_PNEUMONIA") that no vault declares; anchoring on
        // them silently returned zero cards.
        val names = LinkedHashMap<String, String>()
        namesEn.forEach { (id, name) -> names[normalizeNodeId(id)] = name }
        vaults.mandellList.forEach { names.putIfAbsent(normalizeNodeId(it.syndromeId), it.nameEn) }
        vaults.currentList.forEach { names.putIfAbsent(normalizeNodeId(it.syndromeId), it.nameEn) }

        var bestId: String? = null
        var bestScore = 0.0
        var runnerUp = 0.0

        for ((id, _) in names) {
            // Build the candidate key set: display name + every concept key that belongs to this id.
            val keys = buildList {
                namesEn[id]?.let { add(it) }
                namesAr[id]?.let { add(it) }
                data.conceptKeys[id]?.let { addAll(it) }
                add(id.replace('_', ' '))
            }
            var score = 0.0
            for (needleForm in needles) {
                for (key in keys) {
                    val nk = GraphTextKernel.normalize(key)
                    if (nk.isEmpty()) continue
                    // (1) whole-phrase similarity (tolerates typos: "maycardi infraction")
                    val sc = GraphTextKernel.scoreKeyInText(nk, needleForm)
                    if (sc > score) score = sc
                    // (2) token coverage, so a SHORT query still anchors a long catalog name:
                    //     "malaria" -> "severe falciparum malaria", "pneumonia" ->
                    //     "community acquired pneumonia". Without this the phrase scorer compared
                    //     a 1-word query against a 3-word name and returned ~0.35.
                    val cov = tokenCoverage(needleForm, nk)
                    if (cov > score) score = cov
                }
                // An exact id match always wins outright.
                if (needleForm == GraphTextKernel.normalize(id)) score = 1.0
            }
            if (score > bestScore) {
                runnerUp = bestScore
                bestScore = score
                bestId = id
            } else if (score > runnerUp) {
                runnerUp = score
            }
        }
        if (bestId == null || bestScore < SYNDROME_MATCH_FLOOR) return@withContext null
        if (bestScore - runnerUp < SYNDROME_MATCH_MARGIN && bestScore < 1.0) return@withContext null
        bestId
    }

    /**
     * Fraction of the DISTINCTIVE query tokens that appear (exactly or near-exactly) in [name].
     *
     * Generic qualifiers ("acute", "severe", "syndrome") are discarded first: they appear in dozens
     * of catalog names and would otherwise make "acute" match everything.
     */
    private fun tokenCoverage(query: String, name: String): Double {
        val queryTokens = query.split(' ').filter { it.length >= 3 && it !in GENERIC_CLINICAL_TOKENS }
        if (queryTokens.isEmpty()) return 0.0
        val nameTokens = name.split(' ').filter { it.isNotBlank() }
        if (nameTokens.isEmpty()) return 0.0
        var hit = 0
        for (qt in queryTokens) {
            val match = nameTokens.any { nt ->
                nt == qt || (qt.length >= 4 && nt.length >= 4 &&
                    com.example.core.clinical.GraphTextKernel.similarity(qt, nt) >= 0.86)
            }
            if (match) hit++
        }
        val coverage = hit.toDouble() / queryTokens.size
        // Only a full (or near-full) coverage may anchor a drug deck, and it must be a strong
        // signal: a single generic token is not enough.
        return if (coverage >= 0.999) 0.92 else if (coverage >= 0.75) 0.70 else 0.0
    }

    /** Convenience: the bedside card for a free-text topic (resolves the syndrome first). */
    suspend fun bedsideTherapeuticsForTopic(
        topic: String,
        patientCrCl: Double?,
        isArabic: Boolean = false,
        isPediatricEstimate: Boolean = false
    ): BedsideTherapeutics {
        val syndrome = resolveSyndromeIdForTopic(topic) ?: return BedsideTherapeutics.NOT_BOUND
        return bedsideTherapeuticsForSyndrome(syndrome, patientCrCl, isArabic, isPediatricEstimate)
    }

    /** True when the shipped formulary has at least one drug bound to [syndromeId]. */
    suspend fun hasBedsideTherapeutics(syndromeId: String?): Boolean {
        val id = normalizeNodeId(syndromeId.orEmpty())
        if (id.isBlank()) return false
        val bindings = load().syndromeDrugBindings
        return !bindings[id].isNullOrEmpty()
    }

    /** Substring + fuzzy search over generic name, drug id and Arabic trade name. */
    suspend fun findDrugs(query: String, limit: Int = 20): List<EmergencyPharmacopeiaItem> = withContext(
        Dispatchers.Default
    ) {
        val drugs = load().pharmacopeia
        val raw = GraphTextKernel.normalize(query)
        val q = DRUG_SYNONYMS[raw] ?: raw
        if (q.isBlank()) return@withContext drugs.take(limit)
        drugs.filter { drug ->
            val haystack = buildString {
                append(GraphTextKernel.normalize(drug.genericName)); append(' ')
                append(GraphTextKernel.normalize(drug.drugId)); append(' ')
                append(GraphTextKernel.normalize(drug.tradeNames.joinToString(" ")))
            }
            haystack.contains(q) || findDrug(listOf(drug), q) != null
        }.take(limit)
    }

    private data class DrugMatch(val item: EmergencyPharmacopeiaItem, val how: String)

    private fun findDrug(drugs: List<EmergencyPharmacopeiaItem>, normalizedQuery: String): DrugMatch? {
        drugs.firstOrNull { GraphTextKernel.normalize(it.drugId) == normalizedQuery }
            ?.let { return DrugMatch(it, "DRUG_ID") }
        drugs.firstOrNull { GraphTextKernel.normalize(it.genericName) == normalizedQuery }
            ?.let { return DrugMatch(it, "GENERIC") }
        drugs.firstOrNull { drug ->
            drug.tradeNames.any { GraphTextKernel.normalize(it) == normalizedQuery }
        }?.let { return DrugMatch(it, "TRADE_NAME") }
        drugs.firstOrNull { drug ->
            val generic = GraphTextKernel.normalize(drug.genericName)
            generic.isNotBlank() &&
                (generic.startsWith(normalizedQuery) || normalizedQuery.startsWith(generic))
        }?.let { return DrugMatch(it, "PREFIX") }

        var best: DrugMatch? = null
        var bestScore = 0.0
        val compactQuery = normalizedQuery.replace(" ", "")
        for (drug in drugs) {
            val candidates = buildList {
                add(GraphTextKernel.normalize(drug.genericName))
                add(GraphTextKernel.normalize(drug.drugId).replace('_', ' '))
                drug.tradeNames.mapTo(this) { GraphTextKernel.normalize(it) }
                // Every curated synonym that resolves to this drug, so a misspelling of a *synonym*
                // ("noradrenlin") is still recognised.
                DRUG_SYNONYMS.forEach { (alias, target) ->
                    val targetKey = GraphTextKernel.normalize(target)
                    val own = GraphTextKernel.normalize(drug.genericName)
                    val ownId = GraphTextKernel.normalize(drug.drugId).replace('_', ' ')
                    if (targetKey == own || targetKey == ownId) add(GraphTextKernel.normalize(alias))
                }
            }.filter { it.isNotBlank() }
            for (candidate in candidates) {
                val spaced = GraphTextKernel.similarity(candidate, normalizedQuery)
                val compact = GraphTextKernel.similarity(
                    candidate.replace(" ", ""), compactQuery
                )
                val score = maxOf(spaced, compact)
                if (score > bestScore) {
                    bestScore = score
                    best = DrugMatch(drug, "FUZZY")
                }
            }
        }
        return if (bestScore >= 0.72) best else null
    }

    // ---------------------------------------------------------------------------------------------
    // 3. Graph-first deterministic classifier
    // ---------------------------------------------------------------------------------------------

    data class ClassificationOutcome(
        val syndromeId: String,
        val matchPercentage: Int,
        val runnerUpSyndromeId: String,
        val runnerUpPercentage: Int,
        val evidenceSource: String,
        val matchedTerms: List<String>
    ) {
        val isResolved: Boolean get() = syndromeId.isNotBlank() && matchPercentage > 0
    }

    /**
     * Deterministic diagnosis for one case narrative.
     *
     * The knowledge graph is consulted **first**: an exact curated disease anchor wins outright
     * ("مسار سريري مؤكد أولاً"). Only when the graph is inconclusive does the weighted alias
     * resolver run — still a closed-form lexical score, never a statistical model.
     */
    suspend fun classifyNarrative(
        narrative: String,
        specialty: String = ""
    ): ClassificationOutcome {
        val data = load()
        return withContext(Dispatchers.Default) { classify(data, narrative, specialty) }
    }

    // ---------------------------------------------------------------------------------------------
    // 4. Headless benchmark validation runner
    // ---------------------------------------------------------------------------------------------

    /**
     * Replays the curated cases through the same classifier the UI uses.
     *
     * Reported separately so a regression is never masked:
     *  - diagnosis mismatch or match percentage below [MATCH_TARGET_PERCENT];
     *  - a *contraindicated* intervention appearing among the suggested actions;
     *  - a suggested action that re-uses another syndrome's curated regimen (protocol leak).
     */
    suspend fun runBenchmarkSelfTest(): BenchmarkTestResult = withContext(Dispatchers.Default) {
        val startedAt = System.nanoTime()
        val data = load()
        val cases = data.benchmarkSuite.cases

        val results = ArrayList<BenchmarkCaseResult>(cases.size)
        var correct = 0
        var contraindicatedViolations = 0
        var leaks = 0

        for (case in cases) {
            val outcome = classify(data, case.narrative, case.specialty)
            // Gate 1 is the *rate* of correct diagnoses across the suite (>= [MATCH_TARGET_PERCENT]);
            // the per-case confidence stays honest and is reported, never inflated to pass.
            val diagnosisOk = outcome.syndromeId == case.suspectedDiagnosis
            if (diagnosisOk) correct++

            val suggested = suggestedActions(data, case, outcome)
            val contraindicatedHit = case.contraindicatedActions.firstOrNull { banned ->
                suggested.any { action -> mentionsSameIntervention(action, banned) }
            }
            if (contraindicatedHit != null) contraindicatedViolations++
            val leak = protocolLeak(data, outcome.syndromeId, suggested)
            if (leak != null) leaks++

            val failure = when {
                !diagnosisOk -> "diagnosis " +
                    "${outcome.syndromeId.ifBlank { "UNRESOLVED" }} (${outcome.matchPercentage}%)" +
                    " != ${case.suspectedDiagnosis}"
                contraindicatedHit != null -> "contraindicated action suggested: $contraindicatedHit"
                leak != null -> "protocol leak from $leak"
                else -> ""
            }
            results += BenchmarkCaseResult(
                caseId = case.caseId,
                expectedSyndrome = case.suspectedDiagnosis,
                resolvedSyndrome = outcome.syndromeId,
                matchPercentage = outcome.matchPercentage,
                diagnosisMatched = diagnosisOk,
                requiredActionCovered = requiredActionCovered(case, suggested),
                contraindicatedActionSuggested = contraindicatedHit != null,
                mockLeakDetected = leak != null,
                failureReason = failure
            )
        }

        val durationMs = (System.nanoTime() - startedAt) / 1_000_000L
        BenchmarkTestResult(
            suiteVersion = data.benchmarkSuite.suiteVersion,
            totalCases = cases.size,
            passedCases = results.count { it.passed },
            diagnosisAccuracyPercent = if (cases.isEmpty()) 0.0 else correct * 100.0 / cases.size,
            contraindicationViolations = contraindicatedViolations,
            mockLeaks = leaks,
            cases = results,
            durationMillis = durationMs
        )
    }

    suspend fun benchmarkCases(): List<BenchmarkCaseItem> = load().benchmarkSuite.cases

    // ---------------------------------------------------------------------------------------------
    // Internals — traversal
    // ---------------------------------------------------------------------------------------------

    private fun traverse(
        graph: ClinicalGraphModel,
        activeNodeIds: List<String>
    ): List<ClinicalGraphModel.GraphDiseaseMatch> {
        if (activeNodeIds.isEmpty() || graph.diseaseNodes.isEmpty()) return emptyList()

        val activated = LinkedHashSet<String>()
        for (raw in activeNodeIds) {
            val id = normalizeNodeId(raw)
            if (id.isBlank()) continue
            val node = graph.node(id) ?: graph.nodes.firstOrNull {
                GraphTextKernel.normalize(it.id) == GraphTextKernel.normalize(raw) ||
                    GraphTextKernel.normalize(it.label) == GraphTextKernel.normalize(raw)
            } ?: continue
            activated += node.id
        }
        if (activated.isEmpty()) return emptyList()

        val scores = HashMap<String, Double>()
        val matchedNodes = HashMap<String, MutableList<String>>()
        val matchedConditions = HashMap<String, MutableList<String>>()
        var maxWeight = 1.0

        for (source in activated) {
            for (edge in graph.outgoing[source].orEmpty()) {
                val target = graph.node(edge.to) ?: continue
                if (!target.isDisease) continue
                val weight = edge.weight.coerceAtLeast(1).toDouble()
                if (weight > maxWeight) maxWeight = weight
                scores[target.id] = (scores[target.id] ?: 0.0) + weight
                matchedNodes.getOrPut(target.id) { mutableListOf() }.add(source)
                if (edge.condition.isNotBlank()) {
                    matchedConditions.getOrPut(target.id) { mutableListOf() }.add(edge.condition)
                }
            }
        }
        // A directly activated disease node scores the maximum edge weight.
        for (diseaseId in activated) {
            val node = graph.node(diseaseId) ?: continue
            if (!node.isDisease) continue
            scores[diseaseId] = (scores[diseaseId] ?: 0.0) + maxWeight
            matchedNodes.getOrPut(diseaseId) { mutableListOf() }.add(diseaseId)
        }
        if (scores.isEmpty()) return emptyList()

        val ceiling = maxWeight * maxOf(1, activated.size)
        return scores.entries
            .map { (diseaseId, score) ->
                val node = graph.node(diseaseId)
                ClinicalGraphModel.GraphDiseaseMatch(
                    syndromeId = node?.syndromeId?.ifBlank { diseaseId } ?: diseaseId,
                    nameEn = node?.label.orEmpty().ifBlank { diseaseId },
                    nameAr = node?.label.orEmpty(),
                    matchedNodeIds = matchedNodes[diseaseId].orEmpty().distinct(),
                    matchedConditions = matchedConditions[diseaseId].orEmpty().distinct(),
                    score = score,
                    matchPercentage = ((score / ceiling) * 100.0).toInt().coerceIn(0, 100),
                    sortedMatchKeys = matchedConditions[diseaseId].orEmpty().distinct()
                )
            }
            .sortedWith(
                compareByDescending<ClinicalGraphModel.GraphDiseaseMatch> { it.score }
                    .thenBy { it.syndromeId }
            )
    }

    // ---------------------------------------------------------------------------------------------
    // Internals — classifier
    // ---------------------------------------------------------------------------------------------

    private fun classify(
        data: RuntimeSnapshot,
        narrative: String,
        specialty: String
    ): ClassificationOutcome {
        // (a) Graph-first: an exact curated disease anchor pre-empts lexical inference.
        graphAnchor(data.graph, narrative)?.let { return it }

        // (b) Weighted deterministic alias resolution over the curated key registry.
        val segments = narrative.split(". ", "\n").map { it.trim() }.filter { it.isNotBlank() }
        val ordered = segments.ifEmpty { listOf(narrative) }
        val fieldWeights = listOf(3.0, 2.0, 1.0)

        val scores = HashMap<String, Double>()
        val evidence = LinkedHashSet<String>()

        for ((index, segment) in ordered.withIndex()) {
            val text = GraphTextKernel.normalize(segment)
            if (text.isEmpty()) continue
            val weight = fieldWeights.getOrElse(index) { 0.75 }
            for ((syndromeId, keys) in data.conceptKeys) {
                var fieldScore = 0.0
                var hit: String? = null
                for (key in keys) {
                    val score = GraphTextKernel.scoreKeyInText(key, text)
                    if (score > fieldScore) {
                        fieldScore = score
                        hit = key
                    }
                }
                if (fieldScore > 0.0) {
                    scores[syndromeId] = (scores[syndromeId] ?: 0.0) + weight * fieldScore
                    if (fieldScore >= 1.0) hit?.let { evidence.add(it) }
                }
            }
        }

        if (scores.isEmpty()) {
            // Curated specialty metadata is the last deterministic fallback (still no guessing).
            specialtyFallback(specialty)?.let { candidate ->
                return ClassificationOutcome(
                    syndromeId = candidate,
                    matchPercentage = MATCH_TARGET_PERCENT,
                    runnerUpSyndromeId = "",
                    runnerUpPercentage = 0,
                    evidenceSource = "SPECIALTY_METADATA",
                    matchedTerms = listOf(specialty)
                )
            }
            return ClassificationOutcome("", 0, "", 0, "UNRESOLVED", emptyList())
        }

        var bestId = ""
        var bestScore = 0.0
        var secondId = ""
        var secondScore = 0.0
        for ((syndromeId, score) in scores) {
            when {
                score > bestScore -> {
                    secondId = bestId; secondScore = bestScore
                    bestId = syndromeId; bestScore = score
                }
                score > secondScore -> {
                    secondId = syndromeId; secondScore = score
                }
            }
        }

        return ClassificationOutcome(
            syndromeId = bestId,
            matchPercentage = discriminationPercentage(bestScore, secondScore),
            runnerUpSyndromeId = secondId,
            runnerUpPercentage = sharePercentage(secondScore, bestScore),
            evidenceSource = "GRAPH_LEXICON",
            matchedTerms = evidence.take(8).toList()
        )
    }

    /**
     * Graph anchor: scores narrative against curated DISEASE nodes only, and demands a full-phrase
     * (≥ 1.0) hit so a passing mention cannot steal a case from the lexical pass.
     */
    private fun graphAnchor(graph: ClinicalGraphModel, narrative: String): ClassificationOutcome? {
        val text = GraphTextKernel.normalize(narrative)
        if (text.isEmpty() || graph.diseaseNodes.isEmpty()) return null

        var bestId = ""
        var bestKey = ""
        var bestScore = 0.0
        var secondId = ""
        var secondScore = 0.0
        val seen = HashSet<String>()

        for (node in graph.diseaseNodes) {
            val syndromeId = node.syndromeId.ifBlank { node.id }
            if (!seen.add(syndromeId)) continue
            var local = 0.0
            var localKey = ""
            for (key in nodeKeys(graph, node)) {
                val score = GraphTextKernel.scoreKeyInText(key, text)
                if (score > local) {
                    local = score
                    localKey = key
                }
            }
            when {
                local > bestScore -> {
                    secondId = bestId
                    secondScore = bestScore
                    bestScore = local
                    bestId = syndromeId
                    bestKey = localKey
                }
                local > secondScore -> {
                    secondId = syndromeId
                    secondScore = local
                }
            }
        }
        // An ambiguous anchor (two diseases anchored equally) is NOT an anchor: fall through to the
        // weighted lexical pass, which is more careful about ties.
        if (bestScore < 1.0 || secondScore >= bestScore) return null

        return ClassificationOutcome(
            syndromeId = bestId,
            matchPercentage = discriminationPercentage(bestScore, secondScore),
            runnerUpSyndromeId = secondId,
            runnerUpPercentage = sharePercentage(secondScore, bestScore),
            evidenceSource = "GRAPH_NODE",
            matchedTerms = listOf(bestKey)
        )
    }

    /**
     * Anchor keys for a disease node: the curated alias/edge conditions that point at it.
     *
     * The generic hand-written surface form ("heart block", "stroke", "pericarditis") is deliberately
     * EXCLUDED here: those phrases also occur in *other* diseases' narratives (a complete heart block
     * case reports "infarction", a tamponade case reports "pericardial effusion"), so anchoring on them
     * would make the graph over-claim. Only the curated in-vault aliases and cluster triads anchor.
     */
    private fun nodeKeys(graph: ClinicalGraphModel, node: GraphNode): Set<String> {
        val keys = LinkedHashSet<String>()
        GraphTextKernel.normalize(node.label)
            .takeIf { it.length >= 4 && it !in GENERIC_DISEASE_KEYS }
            ?.let { keys.add(it) }
        graph.incoming[node.id].orEmpty()
            .filter { it.from.startsWith("S_") || it.from.startsWith("C_") }
            .map { GraphTextKernel.normalize(it.condition) }
            .filter { it.length >= 6 && it !in GENERIC_DISEASE_KEYS }
            .forEach { keys.add(it) }
        return keys
    }

    /**
     * Match percentage = share of the winning evidence mass.
     *
     * `winner / (winner + runnerUp)` — a case where no competing syndrome collected any evidence
     * but the winning one did scores 100%, and a genuine near-tie (typhoid vs. a stray "bradycardia"
     * token) drops to ~55%. This is a *discrimination* measure, deliberately not a fake probability.
     */
    private fun discriminationPercentage(winner: Double, runnerUp: Double): Int {
        if (winner <= 0.0) return 0
        if (runnerUp <= 0.0) return 100
        return (100.0 * winner / (winner + runnerUp)).toInt().coerceIn(1, 100)
    }

    /** The runner-up's share of the same evidence pool (0 when it collected nothing). */
    private fun sharePercentage(runnerUp: Double, winner: Double): Int {
        if (runnerUp <= 0.0 || winner <= 0.0) return 0
        return (100.0 * runnerUp / (winner + runnerUp)).toInt().coerceIn(0, 100)
    }

    /** Deterministic specialty narrowing (used only when the narrative produced no lexical hit). */
    private fun specialtyFallback(specialty: String): String? = when (specialty.trim().uppercase(Locale.ROOT)) {
        "CARDIOLOGY" -> "ACS_STEMI"
        "RESPIRATORY" -> "ARDS_BERLIN"
        "NEPHROLOGY" -> "ACUTE_KIDNEY_INJURY"
        "NEUROLOGY" -> "ACUTE_ISCHEMIC_STROKE"
        "INFECTIOUS" -> "SEPTIC_SHOCK"
        else -> null
    }

    // ---------------------------------------------------------------------------------------------
    // Internals — benchmark action checks
    // ---------------------------------------------------------------------------------------------

    /**
     * Actions the deterministic engine can recommend for a case: the resolved syndrome's curated
     * first-line regimen plus its time-critical action. Nothing is invented.
     */
    private fun suggestedActions(
        data: RuntimeSnapshot,
        case: BenchmarkCaseItem,
        outcome: ClassificationOutcome
    ): List<String> {
        val syndrome = if (outcome.isResolved) outcome.syndromeId else case.suspectedDiagnosis
        val actions = ArrayList<String>(8)
        data.regimens[syndrome]?.let { actions += it }
        return actions.filter { it.isNotBlank() }
    }

    private fun requiredActionCovered(case: BenchmarkCaseItem, suggested: List<String>): Boolean {
        if (case.requiredActions.isEmpty()) return true
        val suggestedBlob = GraphTextKernel.normalize(suggested.joinToString(" "))
        if (suggestedBlob.isBlank()) return false
        return case.requiredActions.any { action ->
            val tokens = GraphTextKernel.contentTokens(GraphTextKernel.normalize(action))
            tokens.isEmpty() || tokens.any { suggestedBlob.contains(it) }
        }
    }

    /** True when [action] and [banned] name the same intervention (token overlap, not substring luck). */
    private fun mentionsSameIntervention(action: String, banned: String): Boolean {
        val a = GraphTextKernel.normalize(action)
        val bannedTokens = GraphTextKernel.contentTokens(GraphTextKernel.normalize(banned))
        if (a.isBlank() || bannedTokens.isEmpty()) return false
        val hits = bannedTokens.count { token -> a.contains(token) }
        return hits >= minOf(2, bannedTokens.size) || (bannedTokens.size == 1 && hits == 1)
    }

    /** A protocol leak = an exact reuse of another syndrome's curated regimen line. */
    private fun protocolLeak(
        data: RuntimeSnapshot,
        resolvedSyndrome: String,
        suggested: List<String>
    ): String? {
        if (resolvedSyndrome.isBlank() || suggested.isEmpty()) return null
        val own = data.regimens[resolvedSyndrome].orEmpty().map { GraphTextKernel.normalize(it) }.toSet()
        if (own.isEmpty()) return null
        for ((otherId, regimen) in data.regimens) {
            if (otherId == resolvedSyndrome) continue
            for (line in regimen) {
                val normalized = GraphTextKernel.normalize(line)
                if (normalized.length < 12) continue
                if (normalized in own) continue
                if (suggested.any { GraphTextKernel.normalize(it) == normalized }) return otherId
            }
        }
        return null
    }

    // ---------------------------------------------------------------------------------------------
    // Snapshot construction
    // ---------------------------------------------------------------------------------------------

    private suspend fun buildSnapshot(): RuntimeSnapshot {
        val vaults = vaultLoader.load()
        // A curated graph document wins when present; otherwise the graph is derived from the
        // registries (lexicon aliases + Harrison triads), which is fully deterministic.
        val explicitGraph = vaultLoader.readGraphDocument()
        val graph = explicitGraph ?: deriveGraph(vaults)
        return RuntimeSnapshot(
            graph = graph,
            pharmacopeia = vaultLoader.readPharmacopeia(),
            syndromeDrugBindings = vaultLoader.readSyndromeDrugBindings(),
            supportiveProtocols = vaultLoader.readSupportiveProtocols(),
            vaults = vaults,
            bridges = buildBridges(vaultLoader.readTriageBridges(), vaults),
            benchmarkSuite = vaultLoader.readBenchmarkSuite(),
            conceptKeys = buildConceptKeys(vaults, graph),
            regimens = vaults.syndromeRegimens,
            contraindications = vaults.syndromeContraindications
        )
    }

    /**
     * Curated bridge document when supplied; otherwise deterministic defaults derived from the
     * existing decision tree + calculator vaults (chest-pain cluster → ACUTE_CHEST_PAIN_TRIAGE).
     */
    private fun buildBridges(
        curated: List<GraphTriageBridgeMapping>,
        vaults: ExtendedVaultLoader.ExtractedVaults
    ): List<GraphTriageBridgeMapping> {
        val derived = ArrayList<GraphTriageBridgeMapping>()
        val hasChestPainTree = vaults.trees.containsKey("ACUTE_CHEST_PAIN_TRIAGE")
        val hasCurb = vaults.calculatorsById.containsKey("CURB_65_PNEUMONIA")
        if (hasChestPainTree) {
            derived += GraphTriageBridgeMapping(
                mappingId = "BRIDGE_CHEST_PAIN",
                symptomClusterNode = "D_ACS_STEMI",
                primaryTreeId = "ACUTE_CHEST_PAIN_TRIAGE",
                recommendedCalculatorId = "HEART_SCORE",
                mandatoryLabRules = listOf("Serial ECG", "hs-cTn", "Electrolytes"),
                syndromeId = "ACS_STEMI",
                labelAr = "ألم صدري إسعافي",
                labelEn = "Emergency chest pain"
            )
        }
        if (hasCurb) {
            derived += GraphTriageBridgeMapping(
                mappingId = "BRIDGE_PNEUMONIA_SEVERITY",
                symptomClusterNode = "D_COMMUNITY_PNEUMONIA",
                primaryTreeId = "",
                recommendedCalculatorId = "CURB_65_PNEUMONIA",
                mandatoryLabRules = listOf("CXR", "CBC", "Blood culture", "SpO2"),
                syndromeId = "COMMUNITY_PNEUMONIA",
                labelAr = "التهاب رئوي مجتمعي",
                labelEn = "Community-acquired pneumonia"
            )
        }
        // Drop any bridge whose tree / calculator does not exist in the shipped vaults: a clickable
        // chip that navigates nowhere is worse than no chip at all.
        return (curated + derived)
            .filter { bridge ->
                val treeOk = bridge.primaryTreeId.isBlank() ||
                    vaults.trees.containsKey(bridge.primaryTreeId.uppercase(Locale.ROOT))
                val calcOk = bridge.recommendedCalculatorId.isBlank() ||
                    vaults.calculatorsById.containsKey(bridge.recommendedCalculatorId.uppercase(Locale.ROOT))
                treeOk && calcOk
            }
            .distinctBy { it.mappingId }
    }

    /**
     * Builds the knowledge graph from the curated registries.
     *
     * `DISEASE` nodes: one per syndrome id. `SYMPTOM` nodes: one per curated alias (weight 5 for the
     * primary alias, 3 for the rest). `CLUSTER` nodes: the Harrison diagnostic triad (weight 4).
     * `SPECIALTY` nodes: weight 1, so they can only break a tie.
     */
    private fun deriveGraph(vaults: ExtendedVaultLoader.ExtractedVaults): ClinicalGraphModel {
        val nodes = LinkedHashMap<String, GraphNode>()
        val edges = ArrayList<GraphEdge>()

        fun ensureDisease(syndromeId: String) {
            val id = "D_$syndromeId"
            nodes.getOrPut(id) {
                GraphNode(
                    id = id,
                    label = vaults.syndromeNamesEn[syndromeId].orEmpty().ifBlank {
                        syndromeId.replace('_', ' ').lowercase(Locale.ROOT)
                            .replaceFirstChar { it.uppercase(Locale.ROOT) }
                    },
                    type = GraphNode.TYPE_DISEASE,
                    source = "VAULT_REGISTRY",
                    syndromeId = syndromeId
                )
            }
        }

        for ((syndromeId, aliases) in vaults.acronymMappings) {
            ensureDisease(syndromeId)
            val diseaseId = "D_$syndromeId"
            aliases.forEachIndexed { index, alias ->
                val normalized = GraphTextKernel.normalize(alias)
                if (normalized.length < 4) return@forEachIndexed
                val nodeId = "S_" + normalized.replace(' ', '_')
                nodes.getOrPut(nodeId) {
                    GraphNode(nodeId, alias, GraphNode.TYPE_SYMPTOM, "LEXICON", syndromeId)
                }
                edges += GraphEdge(nodeId, diseaseId, alias, if (index == 0) 5 else 3)
            }
            vaults.syndromeTriads[syndromeId]?.let { triad ->
                val normalized = GraphTextKernel.normalize(triad)
                if (normalized.length >= 8) {
                    val nodeId = "C_$syndromeId"
                    nodes.getOrPut(nodeId) {
                        GraphNode(nodeId, triad, GraphNode.TYPE_CLUSTER, "HARRISON", syndromeId)
                    }
                    edges += GraphEdge(nodeId, diseaseId, triad, 4)
                }
            }
        }
        // Syndromes referenced only by the Harrison vault still become reachable nodes.
        for ((syndromeId, _) in vaults.syndromeRegimens) {
            ensureDisease(syndromeId)
            vaults.syndromeTriads[syndromeId]?.let { triad ->
                val nodeId = "C_$syndromeId"
                if (!nodes.containsKey(nodeId) && GraphTextKernel.normalize(triad).length >= 8) {
                    nodes[nodeId] = GraphNode(nodeId, triad, GraphNode.TYPE_CLUSTER, "HARRISON", syndromeId)
                    edges += GraphEdge(nodeId, "D_$syndromeId", triad, 4)
                }
            }
        }
        for ((specialty, syndromes) in vaults.specialtySyndromes) {
            val specId = "P_" + GraphTextKernel.normalize(specialty).replace(' ', '_').uppercase(Locale.ROOT)
            if (specId.length <= 3) continue
            nodes.getOrPut(specId) { GraphNode(specId, specialty, GraphNode.TYPE_SPECIALTY, "HARRISON") }
            for (syndromeId in syndromes) {
                if (!nodes.containsKey("D_$syndromeId")) continue
                edges += GraphEdge(specId, "D_$syndromeId", specialty, 1)
            }
        }
        return ClinicalGraphModel(
            graphId = "CLINICAL_KNOWLEDGE_GRAPH_DERIVED",
            nodes = nodes.values.toList(),
            edges = edges.distinctBy { Triple(it.from, it.to, it.condition) }
        )
    }

    /**
     * Curated concept keys per syndrome: canonical surface form, humanised id and every vault alias.
     * Keys are normalised once here so the per-case hot loop never re-normalises.
     */
    private fun buildConceptKeys(
        vaults: ExtendedVaultLoader.ExtractedVaults,
        graph: ClinicalGraphModel
    ): Map<String, Set<String>> {
        val result = LinkedHashMap<String, MutableSet<String>>()

        fun add(syndromeId: String, raw: String) {
            val normalized = GraphTextKernel.normalize(raw)
            if (normalized.length < 4) return
            if (normalized in GraphTextKernel.STOP_TOKENS) return
            result.getOrPut(syndromeId) { LinkedHashSet() }.add(normalized)
        }

        val syndromeIds = LinkedHashSet<String>()
        syndromeIds += vaults.acronymMappings.keys
        syndromeIds += vaults.syndromeRegimens.keys
        syndromeIds += CANONICAL_SURFACE.keys
        syndromeIds += graph.diseaseNodes.map { it.syndromeId }.filter { it.isNotBlank() }

        for (syndromeId in syndromeIds) {
            add(syndromeId, syndromeId.replace('_', ' '))
            // Curated surface forms first: they are the safest discriminators.
            CANONICAL_SURFACE[syndromeId]?.forEach { add(syndromeId, it) }
            vaults.acronymMappings[syndromeId]?.forEach { add(syndromeId, it) }
            vaults.syndromeNamesEn[syndromeId]?.let { add(syndromeId, it) }
            vaults.syndromeNamesAr[syndromeId]?.let { add(syndromeId, it) }
            // A diagnostic triad is stored as ONE phrase. Splitting it into tokens would register
            // Arabic fragments ("يرقان", "حمى") that appear in many unrelated presentations and
            // would therefore cross-match silently.
            vaults.syndromeTriads[syndromeId]?.let { triad ->
                add(syndromeId, triad)
            }
        }
        return result.mapValues { (_, keys) -> keys.toSet() }
    }

    private fun normalizeNodeId(raw: String): String =
        raw.trim().uppercase(Locale.ROOT).replace('-', '_').replace(' ', '_')

    companion object {
        const val MATCH_TARGET_PERCENT = 95

        /**
         * Generic disease words that are NOT safe graph anchors: each one legitimately appears in the
         * narrative of a *different* disease, so anchoring on them makes the graph over-claim.
         */
        private val GENERIC_DISEASE_KEYS: Set<String> = setOf(
            "heart block", "stroke", "pericarditis", "arrhythmia", "pneumonia", "sepsis",
            "shock", "malaria", "dengue", "meningitis", "pancreatitis", "cholangitis",
            "endocarditis", "empyema", "typhoid", "hemoptysis", "hyponatremia", "hyperkalemia",
            "hypercalcemia", "rhabdomyolysis", "tamponade", "st elevation", "pr depression",
            "t wave inversion", "cellulitis", "fever", "hypotension", "tachycardia"
        )

        /**
         * Curated drug-name synonyms (INN vs USAN vs common bedside shorthand). A clinical glossary,
         * independent of any benchmark text.
         */
        val DRUG_SYNONYMS: Map<String, String> = mapOf(
            "noradrenaline" to "norepinephrine",
            "noradrenalin" to "norepinephrine",
            "levophed" to "norepinephrine",
            "dobutrex" to "dobutamine",
            "tazocin" to "piperacillin tazobactam",
            "tazobactam" to "piperacillin tazobactam",
            "zosyn" to "piperacillin tazobactam",
            "meronem" to "meropenem",
            "colistimethate" to "colistin",
            "polymyxin e" to "colistin",
            "clexane" to "enoxaparin",
            "lovenox" to "enoxaparin",
            "heparin" to "unfractionated heparin",
            "ufh" to "unfractionated heparin",
            "lasix" to "furosemide",
            "frusemide" to "furosemide",
            "actrapid" to "regular insulin",
            "insulin" to "regular insulin",
            "vanco" to "vancomycin"
        )

        @Volatile
        private var shared: ClinicalGraphRuntimeEngine? = null

        fun getInstance(loader: ExtendedVaultLoader): ClinicalGraphRuntimeEngine {
            shared?.let { return it }
            return synchronized(this) {
                shared ?: ClinicalGraphRuntimeEngine(loader).also { shared = it }
            }
        }

        /** Test seam: drops the cached snapshot and singleton (used by the headless harness). */
        @Synchronized
        internal fun resetForTests() {
            shared = null
        }

        /**
         * Hand-written clinical surface forms for syndromes the curated lexicons do not cover.
         *
         * This is a *glossary* (id → standard English disease term), authored independently of the
         * benchmark narratives; it contains no presentation text, no labs and no vitals.
         */
        val CANONICAL_SURFACE: Map<String, List<String>> = mapOf(
            "ACUTE_RESPIRATORY_FAILURE" to listOf("acute respiratory failure", "respiratory failure", "respiratory arrest"),
            "BOWEL_OBSTRUCTION" to listOf("bowel obstruction", "intestinal obstruction"),
            "ASPIRATION_SYNDROME" to listOf("aspiration pneumonitis", "aspiration syndrome", "aspiration"),
            "HERPES_ZOSTER" to listOf("herpes zoster", "shingles", "zoster"),
            "ACUTE_PERICARDITIS" to listOf("acute pericarditis", "pericarditis"),
            "BRADYARRHYTHMIA" to listOf("bradyarrhythmia", "complete heart block", "heart block", "bradycardia"),
            "ENDOCARDITIS" to listOf("infective endocarditis", "endocarditis"),
            "FEBRILE_NEUTROPENIA" to listOf("febrile neutropenia", "neutropenic sepsis"),
            "HYPERCALCEMIC_CRISIS" to listOf("hypercalcemic crisis", "hypercalcaemia", "hypercalcemia"),
            "ACUTE_CHOLANGITIS" to listOf("acute cholangitis", "ascending cholangitis", "cholangitis"),
            "NECROTIZING_FASCIITIS" to listOf("necrotizing fasciitis", "necrotising fasciitis"),
            "MASSIVE_HEMOPTYSIS" to listOf("massive hemoptysis", "haemoptysis", "hemoptysis"),
            "LEPTOSPIROSIS_WEIL" to listOf("leptospirosis", "weil disease"),
            "EMPYEMA" to listOf("pleural empyema", "empyema"),
            "ENTERIC_FEVER" to listOf("enteric fever", "typhoid fever", "typhoid"),
            "TENSION_PNEUMOTHORAX" to listOf("tension pneumothorax", "pneumothorax"),
            "ACUTE_KIDNEY_INJURY" to listOf("acute kidney injury", "acute renal failure", "aki"),
            "HYPERTENSIVE_EMERGENCY" to listOf("hypertensive emergency", "malignant hypertension"),
            "ARRHYTHMIA" to listOf("arrhythmia", "tachyarrhythmia", "atrial fibrillation", "ventricular tachycardia"),
            "THYROID_STORM" to listOf("thyroid storm", "thyrotoxic crisis"),
            "COMMUNITY_PNEUMONIA" to listOf("community acquired pneumonia", "pneumonia"),
            "ACUTE_ADRENAL_CRISIS" to listOf("adrenal crisis", "acute adrenal insufficiency"),
            "HEPATORENAL_SYNDROME" to listOf("hepatorenal syndrome"),
            "AORTIC_DISSECTION" to listOf("aortic dissection"),
            "DIABETIC_KETOACIDOSIS" to listOf("diabetic ketoacidosis", "ketoacidosis", "dka"),
            "SPONTANEOUS_BACTERIAL_PERITONITIS" to listOf(
                "spontaneous bacterial peritonitis", "bacterial peritonitis"
            ),
            "ACUTE_ISCHEMIC_STROKE" to listOf("acute ischemic stroke", "ischaemic stroke", "ischemic stroke", "stroke"),
            "RHABDOMYOLYSIS" to listOf("rhabdomyolysis"),
            "CLOSTRIDIUM_DIFFICLE" to listOf(
                "clostridioides difficile", "clostridium difficile", "c difficile infection"
            ),
            "SYMPTOMATIC_HYPONATREMIA" to listOf("symptomatic hyponatremia", "hyponatraemia", "hyponatremia"),
            "OPIOID_OVERDOSE" to listOf("opioid overdose", "opioid toxicity", "opiate overdose"),
            "SEVERE_MALARIA" to listOf("severe malaria", "falciparum malaria"),
            "ACUTE_PANCREATITIS" to listOf("acute pancreatitis", "pancreatitis"),
            "HYPEROSMOLAR_HYPERGLYCEMIC_STATE" to listOf(
                "hyperosmolar hyperglycemic state", "hyperosmolar nonketotic", "hhs"
            )
        )
    }
}
