package com.example.core.storage

import android.content.Context
import android.util.Log
import com.example.core.search.ClinicalSearchResilience
import com.example.core.clinical.ClinicalTopicScopeGuard
import com.example.domain.clinical.model.ClinicalCalculatorModel
import com.example.domain.clinical.model.ClinicalDecisionTree
import com.example.domain.clinical.model.BenchmarkSuite
import com.example.domain.clinical.model.firstString
import com.example.domain.clinical.model.firstStringList
import com.example.domain.clinical.model.CurrentCapsule
import com.example.domain.clinical.model.EmergencyPharmacopeiaItem
import com.example.domain.clinical.model.GraphTriageBridgeMapping
import com.example.domain.clinical.model.MandellCapsule
import com.example.domain.clinical.model.SupportiveProtocolStep
import com.example.domain.clinical.model.GlobalRegistrySource
import com.example.domain.clinical.model.BedsideScaleRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.util.Locale

/**
 * EXTENDED CLINICAL VAULTS — unified, 100% offline asset reader.
 *
 * Loads the four strategic vaults shipped in `app/src/main/assets/clinical_vaults/`:
 *  - `mandell_infectious_pearls_vault.json`
 *  - `current_medical_diagnosis_vault.json`
 *  - `clinical_calculators_engine_vault.json`
 *  - `clinical_decision_trees_vault.json`
 *
 * Design guarantees (architectural directive):
 *  - **Zero new dependencies** — Android's bundled `org.json` only.
 *  - **Zero UI hang** — parsing runs on [Dispatchers.IO] behind a [Mutex] + `withTimeoutOrNull`
 *    guard; every accessor is a plain O(1) map read once warm.
 *  - **Never throws** — a missing/corrupt asset degrades to an empty vault (the screens then render
 *    the explicit "no exact protocol mapped" notice) instead of crashing.
 *  - **Topic-scope aware** — every capsule keeps its clinical family so the guard added in
 *    `dd1a088` can refuse a cross-family deck.
 */
class ExtendedVaultLoader private constructor(
    private val context: Context? = null
) {

    /** True when this instance can read packaged assets (i.e. it was built with an app Context). */
    val hasContext: Boolean get() = context != null

    private val loadMutex = Mutex()

    @Volatile
    private var extracted: ExtractedVaults? = null

    /** Immutable snapshot of every parsed vault, indexed for O(1) lookup. */
    data class ExtractedVaults(
        val mandellById: Map<String, MandellCapsule>,
        val mandellList: List<MandellCapsule>,
        /** Brunner & Suddarth nursing pearls (BrunnerPearl). Empty when the asset is absent. */
        val brunnerList: List<com.example.domain.clinical.model.BrunnerPearl> = emptyList(),
        val currentById: Map<String, CurrentCapsule>,
        val currentList: List<CurrentCapsule>,
        val calculators: List<ClinicalCalculatorModel>,
        val calculatorsById: Map<String, ClinicalCalculatorModel>,
        val trees: Map<String, ClinicalDecisionTree>,
        val referenceLabels: List<String>,
        /** syndrome id -> curated alias list (clinical_acronyms_lexicon.json). */
        val acronymMappings: Map<String, List<String>> = emptyMap(),
        /** syndrome id -> English / Arabic display name (Harrison vault + id humanisation). */
        val syndromeNamesEn: Map<String, String> = emptyMap(),
        val syndromeNamesAr: Map<String, String> = emptyMap(),
        /** syndrome id -> diagnostic triad text (Harrison). */
        val syndromeTriads: Map<String, String> = emptyMap(),
        /** specialty -> syndrome ids (Harrison). */
        val specialtySyndromes: Map<String, List<String>> = emptyMap(),
        /** syndrome id -> curated first-line regimen lines. */
        val syndromeRegimens: Map<String, List<String>> = emptyMap(),
        /** syndrome id -> time-critical action. */
        val syndromeTimeCritical: Map<String, String> = emptyMap(),
        /** syndrome id -> strict contraindications. */
        val syndromeContraindications: Map<String, List<String>> = emptyMap()
    ) {
        val isEmpty: Boolean
            get() = mandellList.isEmpty() && currentList.isEmpty() &&
                calculators.isEmpty() && trees.isEmpty()
    }

    // ---------------------------------------------------------------------------------------
    // Warm-up
    // ---------------------------------------------------------------------------------------

    /**
     * Loads (once) and returns the vault snapshot. The first call parses on [Dispatchers.IO];
     * every later call is an O(1) field read.
     */
    suspend fun load(): ExtractedVaults {
        extracted?.let { return it }
        return loadMutex.withLock {
            extracted?.let { return@withLock it }
            val parsed = withTimeoutOrNull(LOAD_TIMEOUT_MS) {
                withContext(Dispatchers.IO) { parseAll() }
            } ?: emptyVaults()
            extracted = parsed
            parsed
        }
    }

    /** True once the vault has been parsed (used to skip a second spinner on re-entry). */
    val isWarm: Boolean get() = extracted != null

    // ---------------------------------------------------------------------------------------
    // Public accessors (directive Phase 3)
    // ---------------------------------------------------------------------------------------

    suspend fun getAllMandellCapsules(): List<MandellCapsule> = load().mandellList

    suspend fun getAllCurrentCapsules(): List<CurrentCapsule> = load().currentList

    suspend fun getMandellCapsule(syndromeId: String): MandellCapsule? {
        val vaults = load()
        val key = normalizeId(syndromeId)
        return vaults.mandellById[key]
            ?: vaults.mandellList.firstOrNull { normalizeId(it.syndromeId) == key }
    }

    suspend fun getCurrentCapsule(syndromeId: String): CurrentCapsule? {
        val vaults = load()
        val key = normalizeId(syndromeId)
        return vaults.currentById[key]
            ?: vaults.currentList.firstOrNull { normalizeId(it.syndromeId) == key }
    }

    suspend fun getAllCalculators(): List<ClinicalCalculatorModel> = load().calculators

    suspend fun getCalculator(calcId: String): ClinicalCalculatorModel? {
        val vaults = load()
        return vaults.calculatorsById[normalizeId(calcId)]
    }

    suspend fun getDecisionTree(treeId: String): ClinicalDecisionTree? = load().trees[normalizeId(treeId)]

    suspend fun getAllDecisionTrees(): List<ClinicalDecisionTree> = load().trees.values.toList()

    // ---------------------------------------------------------------------------------------
    // Topic-aware lookup used by the Discover / Guidelines screens
    // ---------------------------------------------------------------------------------------

    /**
     * Resolves the Mandell + CMDT capsules whose deck belongs to the *same clinical family* as
     * [topic]. "maycardi infraction" is canonicalised to myocardial infarction first, so a
     * misspelled query still finds its deck.
     */
    suspend fun capsulesForTopic(topic: String): TopicCapsules {
        val vaults = load()
        val resolved = ClinicalSearchResilience.resolve(topic)
        val canonical = resolved.canonical.ifBlank { topic.trim() }
        if (canonical.isBlank()) return TopicCapsules.EMPTY

        val profile = ClinicalTopicScopeGuard.resolveTopic(
            resolved.concept?.canonicalEn ?: canonical
        )

        // Matching is explicit-first: a capsule is eligible when
        //   1. its syndrome id literally appears in the query ("COMMUNITY_ACQUIRED_PNEUMONIA"), or
        //   2. the query contains one of its match keys ("Pneumonia", "DVT"), or
        //   3. it shares the resolved clinical family, or
        //   4. it is the single unambiguous capsule of a one-deck family (convenience, never a leak:
        //      the family itself already came from the guard).
        // A capsule with an UNKNOWN family is only reachable through rule 1 or 2.
        val needle = canonical.lowercase(Locale.ROOT)

        val mandell = vaults.mandellList.filter { capsule ->
            matchesTopic(capsule.syndromeId, capsule.family, capsule.matchKeys, needle, profile, vaults.mandellList.size) &&
                (profile.isResolved || capsule.matchKeys.any { needle.contains(it) })
        }

        val current = vaults.currentList.filter { capsule ->
            matchesTopic(capsule.syndromeId, capsule.family, capsule.matchKeys, needle, profile, vaults.currentList.size) &&
                (profile.isResolved || capsule.matchKeys.any { needle.contains(it) })
        }

        return TopicCapsules(
            mandell = mandell,
            current = current,
            resolvedTopic = profile.canonicalName.ifBlank { canonical }
        )
    }

    // ---------------------------------------------------------------------------------------
    // Universal multi-field vault search (BATCH 3)
    // ---------------------------------------------------------------------------------------

    /**
     * Multi-field token search across ALL integrated vaults (Harrison, Mandell, CMDT).
     *
     * The previous behaviour matched only `syndromeId`/display name, so "malaria" missed nothing
     * (Mandell has that id) but "steatosis", "pearl" or a chapter number matched nothing anywhere,
     * and Harrison rows were not searchable by content at all because their chapter/criteria/pearl
     * text was never indexed outside the resolver.
     *
     * A row matches when the query tokens hit ANY of: syndromeId, nameEn, nameAr, chapter,
     * diagnosticCriteria / essentialsOfDiagnosis, clinicalPearl, time-critical action,
     * contraindications, or first-line regimen. Scoring is field-weighted so a name hit always
     * outranks a body-text hit, and an exact id/name hit always comes first.
     *
     * Runs on Dispatchers.Default; the vault parse itself is cached by [load].
     */
    suspend fun searchVaultRecords(
        query: String,
        limitPerSource: Int = 5
    ): UniversalVaultSearch = withContext(Dispatchers.Default) {
        val raw = query.trim()
        if (raw.length < 2) return@withContext UniversalVaultSearch.EMPTY
        val vaults = load()

        // Normalise the query once, and expand acronyms/typos through the shared resilience layer
        // so "maycardi infraction" still finds the ACS deck.
        val resolved = runCatching { ClinicalSearchResilience.resolve(raw) }.getOrNull()
        val forms = buildList {
            add(raw)
            resolved?.canonical?.takeIf { it.isNotBlank() && !it.equals(raw, true) }?.let { add(it) }
            resolved?.concept?.canonicalEn?.takeIf { it.isNotBlank() }?.let { add(it) }
        }.distinct()

        // Sprint 5 §2.1 — clinical intent expansion. The *scored* tokens stay exactly as before
        // (so the verified relevance order is untouched); the expansion terms are a separate,
        // bounded bonus. That way "Malaria" still ranks by the proven kernel, but a monograph that
        // actually says "artesunate"/"treatment" outranks a looser fuzzy match.
        val intentTerms = com.example.core.storage.ClinicalQueryExpansion.expansionTerms(raw)
        val tokens = forms
            .flatMap { it.lowercase(Locale.ROOT).split(NON_ALNUM).filter { t -> t.length >= 3 } }
            .filter { it !in SEARCH_STOPWORDS }
            .distinct()
        if (tokens.isEmpty()) return@withContext UniversalVaultSearch.EMPTY

        /** How many distinct clinical intent terms a haystack actually contains (0..1). */
        fun intentScore(text: String): Double {
            if (intentTerms.isEmpty() || text.isBlank()) return 0.0
            val hay = text.lowercase(Locale.ROOT)
            val hit = intentTerms.count { hay.contains(it.lowercase(Locale.ROOT)) }
            return hit.toDouble() / intentTerms.size
        }

        fun score(fields: List<Pair<String, Double>>): Double {
            var best = 0.0
            for ((text, weight) in fields) {
                if (text.isBlank()) continue
                val hay = text.lowercase(Locale.ROOT)
                val hayTokens by lazy { hay.split(NON_ALNUM).filter { it.isNotEmpty() } }
                var hits = 0
                for (t in tokens) {
                    // Substring for normal hits, plus a bounded edit-distance test so a typo inside
                    // a single word ("infraction" vs "infarction") still matches. The fuzzy branch
                    // is skipped for short tokens to avoid noise.
                    val hit = hay.contains(t) ||
                        (t.length >= 6 && hayTokens.any { ht ->
                            kotlin.math.abs(ht.length - t.length) <= 2 && editDistance(t, ht) <= 1
                        })
                    if (hit) hits++
                }
                if (hits == 0) continue
                // Full token coverage in a high-weight field wins; partial body hits are absorbed.
                val coverage = hits.toDouble() / tokens.size
                val sc = weight * coverage
                if (sc > best) best = sc
            }
            return best
        }

        val mandellHits: List<VaultSearchHit> = vaults.mandellList.mapNotNull { c ->
            val sc = score(
                listOf(
                    c.syndromeId to 3.0, c.nameEn to 3.0, c.nameAr to 3.0, c.chapter to 2.0,
                    c.diagnosticCriteria to 1.4, c.empiricAntimicrobialRegimen.joinToString(" ") to 1.0,
                    c.antimicrobialStewardshipAlert to 0.9, c.treatmentDuration to 0.7
                )
            ) + INTENT_BONUS_WEIGHT * intentScore(listOf(c.nameEn, c.nameAr, c.chapter, c.diagnosticCriteria, c.empiricAntimicrobialRegimen.joinToString(" ")).joinToString(" "))
            if (sc <= 0.0) null else VaultSearchHit(
                source = VaultSource.MANDELL,
                syndromeId = c.syndromeId,
                titleEn = c.nameEn,
                titleAr = c.nameAr,
                chapter = c.chapter,
                snippetEn = c.diagnosticCriteria.ifBlank { c.empiricAntimicrobialRegimen.joinToString(" · ") },
                snippetAr = c.diagnosticCriteria,
                score = sc
            )
        }

        val currentHits: List<VaultSearchHit> = vaults.currentList.mapNotNull { c ->
            val sc = score(
                listOf(
                    c.syndromeId to 3.0, c.nameEn to 3.0, c.nameAr to 3.0, c.chapter to 2.0,
                    c.essentialsOfDiagnosis.joinToString(" ") to 1.4, c.firstLineTherapy.joinToString(" ") to 1.0, c.clinicalPearl to 0.9
                )
            ) + INTENT_BONUS_WEIGHT * intentScore(listOf(c.nameEn, c.chapter, c.firstLineTherapy.joinToString(" "), c.clinicalPearl).joinToString(" "))
            if (sc <= 0.0) null else VaultSearchHit(
                source = VaultSource.CMDT,
                syndromeId = c.syndromeId,
                titleEn = c.nameEn,
                titleAr = c.nameAr,
                chapter = c.chapter,
                snippetEn = c.essentialsOfDiagnosis.joinToString(" · "),
                snippetAr = c.essentialsOfDiagnosis.joinToString(" · "),
                score = sc
            )
        }

        // Harrison rows: chapter + triad + regimen + contraindications are all searchable here,
        // which they were not before (only the resolved-topic path could reach them).
        val harrisonHits: List<VaultSearchHit> = vaults.syndromeNamesEn.keys.mapNotNull { id ->
            val regimen = vaults.syndromeRegimens[id].orEmpty().joinToString(" ")
            val sc = score(
                listOf(
                    id to 3.0,
                    vaults.syndromeNamesEn[id].orEmpty() to 3.0,
                    vaults.syndromeNamesAr[id].orEmpty() to 3.0,
                    // Curated aliases from clinical_acronyms_lexicon.json ("maycardi", "infraction",
                    // "جلطة قلبية"). Without this an alias only helped the topic resolver, so typing
                    // the alias in a vault search returned nothing.
                    vaults.acronymMappings[id].orEmpty().joinToString(" ") to 2.6,
                    vaults.syndromeTriads[id].orEmpty() to 1.6,
                    regimen to 1.0,
                    vaults.syndromeTimeCritical[id].orEmpty() to 0.9,
                    vaults.syndromeContraindications[id].orEmpty().joinToString(" ") to 0.8
                )
            ) + INTENT_BONUS_WEIGHT * intentScore(
                listOf(id, vaults.syndromeNamesEn[id].orEmpty(), regimen, vaults.syndromeTriads[id].orEmpty()).joinToString(" ")
            )
            if (sc <= 0.0) null else VaultSearchHit(
                source = VaultSource.HARRISON,
                syndromeId = id,
                titleEn = vaults.syndromeNamesEn[id].orEmpty().ifBlank { id },
                titleAr = vaults.syndromeNamesAr[id].orEmpty(),
                chapter = "",
                snippetEn = vaults.syndromeTriads[id].orEmpty(),
                snippetAr = vaults.syndromeTriads[id].orEmpty(),
                score = sc
            )
        }

        // ---------------------------------------------------------------------------------
        // Brunner nursing deck.
        //
        // Unlike the three monograph decks, this one is gated by a strict entity-token
        // intersection: a pearl is only eligible if at least one *query* token (in a normalised
        // form) appears in its identity keys — id, names, chapter or curated aliases. Body text
        // alone is not enough, which is what stops a fuzzy body hit from attaching, say, a wound
        // dehiscence pearl to a malaria query. Once a pearl clears that gate, scoring is the same
        // field-weighted kernel the other decks use, so ordering stays consistent.
        // ---------------------------------------------------------------------------------
        val identityTokens: List<Set<String>> = vaults.brunnerList.map { pearl ->
            pearl.matchKeys
                .flatMap { key -> key.split(NON_ALNUM).filter { it.isNotEmpty() } }
                .toSet()
        }
        val brunnerHits: List<VaultSearchHit> = vaults.brunnerList.mapIndexedNotNull { index, pearl ->
            val identity = identityTokens[index]
            // Exact-token intersection only. A prefix/fuzzy test here would let "severe" or a shared
            // stem attach a nursing card to an unrelated disease, which is precisely the failure the
            // directive forbids. The medical search kernel is fuzzy; this identity gate is not.
            val intersects = tokens.any { token -> token in identity }
            if (!intersects) return@mapIndexedNotNull null

            val sc = score(
                listOf(
                    pearl.pearlId to 3.0,
                    pearl.nameEn to 3.0,
                    pearl.nameAr to 3.0,
                    pearl.aliases.joinToString(" ") to 2.8,
                    pearl.chapter to 2.0,
                    pearl.recognitionEn to 1.2,
                    pearl.actionEn to 1.0,
                    pearl.criticalThreshold to 0.9
                )
            ) + INTENT_BONUS_WEIGHT * intentScore(
                listOf(pearl.nameEn, pearl.chapter, pearl.recognitionEn, pearl.aliases.joinToString(" ")).joinToString(" ")
            )
            if (sc <= 0.0) return@mapIndexedNotNull null
            VaultSearchHit(
                source = VaultSource.BRUNNER,
                syndromeId = pearl.pearlId,
                titleEn = pearl.nameEn.ifBlank { pearl.pearlId },
                titleAr = pearl.nameAr,
                chapter = pearl.chapter,
                snippetEn = pearl.recognitionEn,
                snippetAr = pearl.recognitionAr,
                score = sc
            )
        }

        UniversalVaultSearch(
            query = raw,
            canonicalQuery = forms.lastOrNull() ?: raw,
            harrison = harrisonHits.sortedByDescending { it.score }.take(limitPerSource),
            mandell = mandellHits.sortedByDescending { it.score }.take(limitPerSource),
            current = currentHits.sortedByDescending { it.score }.take(limitPerSource),
            brunner = brunnerHits.sortedByDescending { it.score }.take(limitPerSource)
        )
    }

    /** Bounded Levenshtein distance, used only for >=6-char search tokens. */
    private fun editDistance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            val tmp = prev; prev = cur; cur = tmp
        }
        return prev[b.length]
    }

    private fun matchesTopic(
        syndromeId: String,
        family: com.example.core.clinical.ClinicalTopicFamily,
        matchKeys: List<String>,
        needle: String,
        profile: com.example.core.clinical.ClinicalTopicProfile,
        familySize: Int
    ): Boolean {
        val idKey = normalizeId(syndromeId).lowercase(Locale.ROOT)
        if (needle.isNotBlank() && (needle.contains(idKey) || idKey.contains(needle.replace(' ', '_')))) return true
        if (matchKeys.any { key -> key.length >= 4 && needle.contains(key) }) return true

        if (!profile.isResolved) return false
        // Never attach a deck of another identifiable family.
        if (family != com.example.core.clinical.ClinicalTopicFamily.UNKNOWN && family != profile.family) return false
        if (family == profile.family) {
            return if (familySize <= 1) true else familyHasUniqueTopic(matchKeys, needle)
        }
        return false
    }

    /**
     * Within a multi-deck family, prefer the capsule whose own topic words intersect the query
     * ("malaria" vs the five Mandell decks) instead of returning the whole family.
     */
    private fun familyHasUniqueTopic(matchKeys: List<String>, needle: String): Boolean =
        matchKeys.any { key -> key.length >= 4 && needle.contains(key) }

    data class TopicCapsules(
        val mandell: List<MandellCapsule>,
        val current: List<CurrentCapsule>,
        val resolvedTopic: String
    ) {
        val isEmpty: Boolean get() = mandell.isEmpty() && current.isEmpty()

        companion object {
            val EMPTY = TopicCapsules(emptyList(), emptyList(), "")
        }
    }

    // ---------------------------------------------------------------------------------------
    // Parsing
    // ---------------------------------------------------------------------------------------

    private fun parseAll(): ExtractedVaults {
        val labels = mutableListOf<String>()

        val mandellList = runCatching {
            val root = JSONObject(readAsset(MANDELL_ASSET))
            root.firstStringOrEmpty("reference").takeIf { it.isNotBlank() }?.let { labels += it }
            val capsules = root.optJSONArray("capsules") ?: return@runCatching emptyList()
            buildList {
                for (index in 0 until capsules.length()) {
                    val item = capsules.optJSONObject(index) ?: continue
                    runCatching { MandellCapsule.fromJson(item) }
                        .getOrNull()
                        ?.takeIf { it.syndromeId.isNotBlank() }
                        ?.let { add(it) }
                }
            }
        }.getOrElse {
            Log.w(TAG, "Mandell vault unavailable: ${it.message}")
            emptyList()
        }

        // Brunner & Suddarth nursing deck. Parsed with the same tolerate-and-skip policy: one bad
        // pearl must not cost the clinician the other six.
        val brunnerList = runCatching {
            val root = JSONObject(readAsset(BRUNNER_ASSET))
            root.firstStringOrEmpty("reference").takeIf { it.isNotBlank() }?.let { labels += it }
            val pearls = root.optJSONArray("pearls") ?: return@runCatching emptyList()
            buildList {
                for (index in 0 until pearls.length()) {
                    val item = pearls.optJSONObject(index) ?: continue
                    runCatching { com.example.domain.clinical.model.BrunnerPearl.fromJson(item) }
                        .getOrNull()
                        ?.takeIf { it.pearlId.isNotBlank() }
                        ?.let { add(it) }
                }
            }
        }.getOrElse {
            Log.w(TAG, "Brunner vault unavailable: ${it.message}")
            emptyList()
        }

        val currentList = runCatching {
            val root = JSONObject(readAsset(CURRENT_ASSET))
            root.firstStringOrEmpty("reference").takeIf { it.isNotBlank() }?.let { labels += it }
            val capsules = root.optJSONArray("capsules") ?: return@runCatching emptyList()
            buildList {
                for (index in 0 until capsules.length()) {
                    val item = capsules.optJSONObject(index) ?: continue
                    runCatching { CurrentCapsule.fromJson(item) }
                        .getOrNull()
                        ?.takeIf { it.syndromeId.isNotBlank() }
                        ?.let { add(it) }
                }
            }
        }.getOrElse {
            Log.w(TAG, "CMDT vault unavailable: ${it.message}")
            emptyList()
        }

        val calculators = runCatching {
            val root = JSONObject(readAsset(CALCULATORS_ASSET))
            val items = root.optJSONArray("calculators") ?: return@runCatching emptyList()
            buildList {
                for (index in 0 until items.length()) {
                    val item = items.optJSONObject(index) ?: continue
                    runCatching { ClinicalCalculatorModel.fromJson(item) }
                        .getOrNull()
                        ?.takeIf { it.calcId.isNotBlank() }
                        ?.let { add(it) }
                }
            }
        }.getOrElse {
            Log.w(TAG, "Calculator vault unavailable: ${it.message}")
            emptyList()
        }

        val trees = runCatching {
            val root = JSONObject(readAsset(TREES_ASSET))
            val items = root.optJSONArray("algorithms") ?: return@runCatching emptyMap()
            val map = LinkedHashMap<String, ClinicalDecisionTree>()
            for (index in 0 until items.length()) {
                val item = items.optJSONObject(index) ?: continue
                runCatching { ClinicalDecisionTree.fromJson(item) }
                    .getOrNull()
                    ?.takeIf { it.treeId.isNotBlank() && it.nodes.isNotEmpty() }
                    ?.let { map[normalizeId(it.treeId)] = it }
            }
            map
        }.getOrElse {
            Log.w(TAG, "Decision-tree vault unavailable: ${it.message}")
            emptyMap<String, ClinicalDecisionTree>()
        }

        // ---- Curated clinical registries (Batch 2) -------------------------------------------
        // clinical_acronyms_lexicon.json : syndrome -> alias list (typo-tolerant resolver source)
        val acronymMappings = runCatching {
            val root = JSONObject(readAsset(LEXICON_ASSET))
            val mappings = root.optJSONObject("mappings") ?: return@runCatching emptyMap()
            val map = LinkedHashMap<String, List<String>>()
            val keys = mappings.keys()
            while (keys.hasNext()) {
                val rawKey = keys.next()
                val syndromeId = normalizeId(rawKey)
                val array = mappings.optJSONArray(rawKey)
                val aliases = ArrayList<String>()
                if (array != null) {
                    for (i in 0 until array.length()) {
                        array.optString(i, "").trim().takeIf { it.isNotEmpty() }?.let { aliases += it }
                    }
                }
                if (aliases.isNotEmpty()) map[syndromeId] = aliases
            }
            map
        }.getOrElse {
            Log.w(TAG, "Acronym lexicon unavailable: ${it.message}")
            emptyMap()
        }

        // harrison_treatment_vault.json : names, triads, regimens, contraindications
        val harrison = runCatching {
            val root = JSONObject(readAsset(HARRISON_ASSET))
            root.firstStringOrEmpty("references").takeIf { it.isNotBlank() }?.let { labels += it }
            val items = root.optJSONArray("syndromes") ?: return@runCatching emptyList()
            buildList {
                for (index in 0 until items.length()) {
                    val item = items.optJSONObject(index) ?: continue
                    val id = normalizeId(item.firstString("syndromeId", "id"))
                    if (id.isBlank()) continue
                    add(
                        HarrisonEntry(
                            syndromeId = id,
                            nameEn = item.firstString("nameEn", "name"),
                            nameAr = item.firstString("nameAr"),
                            specialty = item.firstString("specialty"),
                            triad = item.firstString("diagnosticTriad", "triad"),
                            regimen = item.firstStringList("firstLineRegimen", "regimen"),
                            contraindications = item.firstStringList("strictContraindications", "contraindications"),
                            timeCritical = item.firstString("timeCriticalAction", "timeCritical")
                        )
                    )
                }
            }
        }.getOrElse {
            Log.w(TAG, "Harrison vault unavailable: ${it.message}")
            emptyList()
        }

        return ExtractedVaults(
            mandellById = mandellList.associateBy { normalizeId(it.syndromeId) },
            mandellList = mandellList,
            currentById = currentList.associateBy { normalizeId(it.syndromeId) },
            currentList = currentList,
            brunnerList = brunnerList,
            calculators = calculators,
            calculatorsById = calculators.associateBy { normalizeId(it.calcId) },
            trees = LinkedHashMap(trees),
            referenceLabels = labels.distinct(),
            acronymMappings = acronymMappings,
            syndromeNamesEn = harrison.associate { it.syndromeId to it.nameEn }.filterValues { it.isNotBlank() },
            syndromeNamesAr = harrison.associate { it.syndromeId to it.nameAr }.filterValues { it.isNotBlank() },
            syndromeTriads = harrison.associate { it.syndromeId to it.triad }.filterValues { it.isNotBlank() },
            specialtySyndromes = harrison.filter { it.specialty.isNotBlank() }
                .groupBy { it.specialty }
                .mapValues { (_, entries) -> entries.map { it.syndromeId } },
            syndromeRegimens = harrison.associate { it.syndromeId to it.regimen }.filterValues { it.isNotEmpty() },
            syndromeTimeCritical = harrison.associate { it.syndromeId to it.timeCritical }
                .filterValues { it.isNotBlank() },
            syndromeContraindications = harrison.associate { it.syndromeId to it.contraindications }
                .filterValues { it.isNotEmpty() }
        )
    }

    private fun emptyVaults(): ExtractedVaults = ExtractedVaults(
        mandellById = emptyMap(),
        mandellList = emptyList(),
        currentById = emptyMap(),
        currentList = emptyList(),
        calculators = emptyList(),
        calculatorsById = emptyMap(),
        trees = emptyMap(),
        referenceLabels = emptyList()
    )

    /** Reads an asset as UTF-8 text; falls back to the build-tree path when there is no Context. */
    private fun readAsset(assetPath: String): String {
        // Smart cast through a local so the nullable Context is only dereferenced when non-null.
        val appContext = context
        if (appContext != null) {
            runCatching {
                appContext.assets.open(assetPath).use { return readText(it) }
            }
        }
        val candidates = listOf(
            File("app/src/main/assets/$assetPath"),
            File("src/main/assets/$assetPath"),
            File("../app/src/main/assets/$assetPath")
        )
        for (file in candidates) {
            if (file.exists() && file.isFile) return file.readText(Charsets.UTF_8)
        }
        val stream = ExtendedVaultLoader::class.java.classLoader
            ?.getResourceAsStream("assets/$assetPath")
            ?: ExtendedVaultLoader::class.java.classLoader?.getResourceAsStream(assetPath)
        if (stream != null) return stream.use { readText(it) }
        throw IllegalStateException("Asset not found: $assetPath")
    }

    private fun readText(stream: InputStream): String =
        stream.bufferedReader(Charsets.UTF_8).use { it.readText() }

    private fun JSONObject.firstStringOrEmpty(key: String): String =
        if (has(key) && !isNull(key)) optString(key, "") else ""

    private data class HarrisonEntry(
        val syndromeId: String,
        val nameEn: String,
        val nameAr: String,
        val specialty: String,
        val triad: String,
        val regimen: List<String>,
        val contraindications: List<String>,
        val timeCritical: String
    )

    // ---------------------------------------------------------------------------------------
    // Batch-2 accessors (pharmacopeia / benchmark / optional graph documents)
    // ---------------------------------------------------------------------------------------

    suspend fun readPharmacopeia(): List<EmergencyPharmacopeiaItem> = withContext(Dispatchers.IO) {
        // BATCH 4: the merged master deck (alanhar_master_pharmacopeia.json) is authoritative when
        // present. It already contains a normalised copy of every curated + supplement row, so the
        // two legacy decks below are read only as a fallback for a partially-provisioned install.
        val master = runCatching {
            EmergencyPharmacopeiaItem.listFromJson(JSONObject(readAsset(MASTER_PHARMACOPEIA_ASSET)))
        }.getOrElse {
            Log.w(TAG, "Master pharmacopeia unavailable: ${it.message}")
            emptyList()
        }
        if (master.isNotEmpty()) {
            Log.i(TAG, "Master pharmacopeia: ${master.size} monographs")
            return@withContext master
        }
        val curated = runCatching {
            EmergencyPharmacopeiaItem.listFromJson(JSONObject(readAsset(PHARMACOPEIA_ASSET)))
        }.getOrElse {
            Log.w(TAG, "Pharmacopeia unavailable: ${it.message}")
            emptyList()
        }
        // Hospital supplement: drugs named by the clinical directive that the curated deck omitted.
        // Merged AFTER the curated deck so a curated row always wins on a duplicate drugId, and every
        // supplement row is tagged so the UI can label its provenance instead of implying curation.
        val supplement = runCatching {
            EmergencyPharmacopeiaItem.listFromJson(JSONObject(readAsset(PHARMACOPEIA_SUPPLEMENT_ASSET)))
        }.getOrElse {
            Log.w(TAG, "Pharmacopeia supplement unavailable: ${it.message}")
            emptyList()
        }
        val curatedIds = curated.map { normalizeId(it.drugId) }.toSet()
        curated + supplement.filter { normalizeId(it.drugId) !in curatedIds }
    }

    /**
     * Syndrome -> first-line emergency drug bindings (`syndrome_drug_bindings.json`).
     *
     * The pharmacopeia is a flat deck of 13 drugs and carries no indication column, so the Case
     * Analyzer cannot know which drugs belong to "Malaria" or "STEMI" without this map. A missing
     * or broken asset degrades to an empty map: the inline card then states that no formulary
     * binding exists rather than guessing a drug.
     */
    suspend fun readSyndromeDrugBindings(): Map<String, List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            val root = JSONObject(readAsset(SYNDROME_DRUG_BINDINGS_ASSET))
            val arr = root.optJSONArray("bindings") ?: return@runCatching emptyMap<String, List<String>>()
            val out = LinkedHashMap<String, List<String>>()
            for (i in 0 until arr.length()) {
                val row = arr.optJSONObject(i) ?: continue
                val id = normalizeId(row.optString("syndromeId"))
                if (id.isBlank()) continue
                val ids = row.optJSONArray("drugIds") ?: continue
                out[id] = (0 until ids.length()).mapNotNull { ids.optString(it)?.takeIf { v -> v.isNotBlank() } }
            }
            out
        }.getOrElse {
            Log.w(TAG, "Syndrome drug bindings unavailable: ${it.message}")
            emptyMap()
        }
    }

    /**
     * Non-pharmacologic protocol steps per syndrome (`supportiveProtocols` in the bindings file).
     *
     * ARDS and severe dengue have no first-line formulary drug: their treatment is a protocol, not
     * a prescription. Without this map the bedside card would say "no drug" and read as "no
     * treatment" — a clinically dangerous ambiguity. Keys are normalised syndrome ids.
     */
    suspend fun readSupportiveProtocols(): Map<String, List<SupportiveProtocolStep>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val root = JSONObject(readAsset(SYNDROME_DRUG_BINDINGS_ASSET))
                val arr = root.optJSONArray("bindings") ?: return@runCatching emptyMap()
                val out = LinkedHashMap<String, List<SupportiveProtocolStep>>()
                for (i in 0 until arr.length()) {
                    val row = arr.optJSONObject(i) ?: continue
                    val id = normalizeId(row.optString("syndromeId"))
                    if (id.isBlank()) continue
                    val steps = SupportiveProtocolStep.listFromJson(row.optJSONArray("supportiveProtocols"))
                    if (steps.isNotEmpty()) out[id] = steps
                }
                out
            }.getOrElse {
                Log.w(TAG, "Supportive protocols unavailable: ${it.message}")
                emptyMap()
            }
        }

    /** Bedside nursing & clinical scales reference index (59 curated external scales). */
    suspend fun readBedsideScalesIndex(): List<BedsideScaleRef> = withContext(Dispatchers.IO) {
        runCatching {
            BedsideScaleRef.listFromJson(JSONObject(readAsset(BEDSIDE_SCALES_ASSET)))
        }.getOrElse {
            Log.w(TAG, "Bedside scales index unavailable: ${it.message}")
            emptyList()
        }
    }

    /** 375 deduplicated clinical source links (offline-rendered, intent-opened). */
    suspend fun readGlobalRegistry(): List<GlobalRegistrySource> = withContext(Dispatchers.IO) {
        runCatching {
            GlobalRegistrySource.listFromJson(JSONObject(readAsset(GLOBAL_REGISTRY_ASSET)))
        }.getOrElse {
            Log.w(TAG, "Global registry unavailable: ${it.message}")
            emptyList()
        }
    }

    suspend fun readBenchmarkSuite(): BenchmarkSuite = withContext(Dispatchers.IO) {
        runCatching {
            BenchmarkSuite.fromJson(JSONObject(readAsset(BENCHMARK_ASSET)))
        }.getOrElse {
            Log.w(TAG, "Benchmark suite unavailable: ${it.message}")
            BenchmarkSuite("unavailable", "", emptyList())
        }
    }

    /** Returns null when the curated graph document was not supplied (the engine derives one). */
    suspend fun readGraphDocument(): com.example.domain.clinical.model.ClinicalGraphModel? =
        withContext(Dispatchers.IO) {
            runCatching {
                com.example.domain.clinical.model.ClinicalGraphModel.fromJson(JSONObject(readAsset(GRAPH_ASSET)))
                    .takeIf { it.nodes.isNotEmpty() }
            }.getOrNull()
        }

    suspend fun readTriageBridges(): List<GraphTriageBridgeMapping> = withContext(Dispatchers.IO) {
        runCatching {
            val root = JSONObject(readAsset(TRIAGE_BRIDGE_ASSET))
            val array = root.optJSONArray("bridges") ?: root.optJSONArray("mappings")
                ?: return@runCatching emptyList()
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    runCatching { GraphTriageBridgeMapping.fromJson(item) }
                        .getOrNull()
                        ?.takeIf { it.symptomClusterNode.isNotBlank() || it.mappingId.isNotBlank() }
                        ?.let { add(it) }
                }
            }
        }.getOrElse {
            Log.w(TAG, "Triage bridge unavailable: ${it.message}")
            emptyList()
        }
    }

    companion object {
        private const val TAG = "ExtendedVaultLoader"

/**
 * Maximum rank bonus a clinical intent match can add. Kept below one full field weight so the
 * expansion can only reorder near-ties, never promote an irrelevant row over a real keyword hit.
 */
private const val INTENT_BONUS_WEIGHT = 0.45

/** Split on anything that is not a letter/digit (keeps Arabic ranges intact via lowercase()). */
private val NON_ALNUM = Regex("[^\\p{L}\\p{N}]+")

/** Query words that carry no discriminating power in a textbook search. */
private val SEARCH_STOPWORDS = setOf(
    "the", "and", "for", "with", "from", "into", "that", "this", "was", "were", "has", "have",
    "acute", "chronic", "severe", "syndrome", "disease", "patient", "patients", "clinical"
)
        private const val LOAD_TIMEOUT_MS = 10_000L

        const val MANDELL_ASSET = "clinical_vaults/mandell_infectious_pearls_vault.json"
        const val BRUNNER_ASSET = "clinical_vaults/brunner_nursing_pearls_vault.json"
        const val CURRENT_ASSET = "clinical_vaults/current_medical_diagnosis_vault.json"
        const val CALCULATORS_ASSET = "clinical_vaults/clinical_calculators_engine_vault.json"
        const val TREES_ASSET = "clinical_vaults/clinical_decision_trees_vault.json"
        const val LEXICON_ASSET = "clinical_vaults/clinical_acronyms_lexicon.json"
        const val HARRISON_ASSET = "clinical_vaults/harrison_treatment_vault.json"
        const val PHARMACOPEIA_ASSET = "clinical_vaults/unified_emergency_pharmacopeia.json"
        const val PHARMACOPEIA_SUPPLEMENT_ASSET = "clinical_vaults/pharmacopeia_hospital_supplement.json"
        const val BENCHMARK_ASSET = "clinical_vaults/clinical_test_benchmark_50.json"
        const val GRAPH_ASSET = "clinical_vaults/clinical_knowledge_graph_engine.json"
        const val TRIAGE_BRIDGE_ASSET = "clinical_vaults/graph_clinical_triage_bridge.json"
        const val SYNDROME_DRUG_BINDINGS_ASSET = "clinical_vaults/syndrome_drug_bindings.json"

        /** BATCH 4 merged master formulary (28 monographs, adult + paediatric, real CrCl tiers). */
        const val MASTER_PHARMACOPEIA_ASSET = "alanhar_master_pharmacopeia.json"

        /** 376-source scientific registry (Section 11 reference cards). */
        const val GLOBAL_REGISTRY_ASSET = "clinical_vaults/global_376_medical_registry.json"

        /** Bedside nursing & clinical scales reference index (Sprint 5). */
        const val BEDSIDE_SCALES_ASSET = "clinical_vaults/bedside_nursing_scales_index.json"

        val ALL_ASSETS: List<String> = listOf(MANDELL_ASSET, CURRENT_ASSET, CALCULATORS_ASSET, TREES_ASSET)

        /** Batch-2 assets: curated registries + pharmacopeia + benchmark + (optional) graph docs. */
        val BATCH2_ASSETS: List<String> = listOf(
            LEXICON_ASSET, HARRISON_ASSET, PHARMACOPEIA_ASSET, BENCHMARK_ASSET
        )

        /** Documents that may legitimately be absent (the graph can be derived from the registries). */
        val OPTIONAL_ASSETS: List<String> = listOf(GRAPH_ASSET, TRIAGE_BRIDGE_ASSET)
        /** Shipped syndrome -> first-line drug bindings used by the inline bedside card. */
        val REQUIRED_ASSETS: List<String> = listOf(
            MANDELL_ASSET, CURRENT_ASSET, CALCULATORS_ASSET, TREES_ASSET, LEXICON_ASSET, HARRISON_ASSET,
            PHARMACOPEIA_ASSET, PHARMACOPEIA_SUPPLEMENT_ASSET, BENCHMARK_ASSET, SYNDROME_DRUG_BINDINGS_ASSET,
            MASTER_PHARMACOPEIA_ASSET, GLOBAL_REGISTRY_ASSET, BEDSIDE_SCALES_ASSET
        )

        @Volatile
        private var sharedInstance: ExtendedVaultLoader? = null

        /** Process-wide singleton (instant O(1) access after the first screen visit). */
        fun getInstance(context: Context? = null): ExtendedVaultLoader {
            val appContext = context?.applicationContext
            sharedInstance?.let { existing ->
                // The instance is created at most once. If it was born without a Context (an early
                // caller such as the AI orchestrator, or a headless probe) it can only reach the
                // build-tree asset paths, which do not exist on a device — so every asset read fails
                // and the vault looks empty. Upgrade in place the first time a real Context shows up.
                if (existing.hasContext || appContext == null) return existing
                return synchronized(this) {
                    sharedInstance?.takeIf { it.hasContext } ?: ExtendedVaultLoader(appContext).also {
                        sharedInstance = it
                    }
                }
            }
            return synchronized(this) {
                sharedInstance ?: ExtendedVaultLoader(appContext).also { sharedInstance = it }
            }
        }

        internal fun normalizeId(raw: String): String =
            raw.trim().uppercase(Locale.ROOT).replace('-', '_').replace(' ', '_')
    }
}
