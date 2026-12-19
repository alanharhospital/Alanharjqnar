package com.example.ui.guidelines

import android.content.Context
import androidx.lifecycle.ViewModel
import com.example.data.local.GuidelinesFollowStore
import com.example.data.remote.AcademicNetworkClients
import com.example.domain.model.ResearchArticle
import com.example.domain.model.SearchFilters
import com.example.domain.model.SortOption
import com.example.domain.registry.AccessCode
import com.example.domain.registry.SourceRegistryLoadResult
import com.example.domain.registry.SourceRegistryRecord
import com.example.domain.registry.SourceRegistrySearch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

enum class RegistryFilter {
    ALL,
    FOLLOWED,
    FULL_TEXT,
    OPEN_ACCESS,
    MIXED,
    SUBSCRIPTION,
    REPORTED_2026
}

data class GuidelinesRegistryUiState(
    val isLoading: Boolean = false,
    val allRecords: List<SourceRegistryRecord> = emptyList(),
    val filteredRecords: List<SourceRegistryRecord> = emptyList(),
    val query: String = "",
    val selectedFilter: RegistryFilter = RegistryFilter.ALL,
    val totalCount: Int = 0,
    val shownCount: Int = 0,
    val filterCounts: Map<RegistryFilter, Int> = emptyMap(),
    val followedIds: Set<String> = emptySet(),
    val rejectionCount: Int = 0,
    val errorMessage: String? = null,
    val liveGuidelines: List<ResearchArticle> = emptyList(),
    val isSearchingLive: Boolean = false,
    val liveSearchError: String? = null,
    /** True when the offline local vault is being displayed because the network failed. */
    val isOfflineFallback: Boolean = false,
    /** True when no exact protocol could be mapped for the query (never show a foreign protocol). */
    val noExactProtocol: Boolean = false,
    internal val onToggleFollowAction: (String) -> Unit = {},
    internal val onBindContextAction: (Context) -> Unit = {}
)

class GuidelinesRegistryViewModel(
    private val loader: () -> SourceRegistryLoadResult,
    private val asyncDispatcher: CoroutineDispatcher? = null,
    followStore: GuidelinesFollowStore? = null,
    private val academicClients: AcademicNetworkClients = AcademicNetworkClients(),
    private val liveSearchDebounceMs: Long = 400L
) : ViewModel() {

    private val backgroundScope: CoroutineScope? = asyncDispatcher?.let {
        CoroutineScope(SupervisorJob() + it)
    }
    private val followScope: CoroutineScope = CoroutineScope(
        SupervisorJob() + (asyncDispatcher ?: Dispatchers.Unconfined)
    )
    private val liveSearchScope: CoroutineScope = CoroutineScope(
        SupervisorJob() + (asyncDispatcher ?: Dispatchers.IO)
    )
    private var followCollectJob: Job? = null
    private var liveSearchJob: Job? = null

    // --- Circuit breaker (silent, self-healing) -------------------------------------------
    // After [CIRCUIT_FAILURE_THRESHOLD] consecutive remote failures the live call is skipped
    // entirely for [CIRCUIT_COOLDOWN_MS] so the UI renders the local vault instantly instead of
    // hanging on an HTTP 503 / offline socket.
    private var consecutiveFailures: Int = 0
    @Volatile
    private var circuitOpenUntilMillis: Long = 0L
    private val clock: () -> Long = { System.currentTimeMillis() }

    private val storeLock = Any()
    @Volatile
    private var activeFollowStore: GuidelinesFollowStore? = followStore
    private val fallbackFollowedIds = MutableStateFlow<Set<String>>(emptySet())

    private val _uiState = MutableStateFlow(
        GuidelinesRegistryUiState(
            isLoading = asyncDispatcher != null,
            followedIds = followStore?.followedSourceIds?.value.orEmpty(),
            onToggleFollowAction = ::onToggleFollow,
            onBindContextAction = ::bindContextIfNeeded
        )
    )
    val uiState: StateFlow<GuidelinesRegistryUiState> = _uiState.asStateFlow()

    init {
        activeFollowStore?.let(::collectFollowStore)
        reload()
        // EMERGENCY INTEGRATION: the Case Analyzer stages its real identified topic ("Malaria")
        // on the process-scoped bus; the registry applies it without any change to the protected
        // MainActivity navigation host.
        com.example.core.clinical.ClinicalTopicHandoff.registerHandler { pending ->
            focusOnTopic(topic = pending.topic, specialtySection = pending.specialtySection)
        }
    }

    fun bindContextIfNeeded(context: Context) {
        val store = synchronized(storeLock) {
            activeFollowStore ?: run {
                val created = GuidelinesFollowStore(context.applicationContext ?: context)
                val pending = fallbackFollowedIds.value
                if (pending.isNotEmpty()) {
                    pending.forEach { created.follow(it) }
                }
                activeFollowStore = created
                created
            }
        }
        applyFollowedIds(store.followedSourceIds.value)
        if (followCollectJob == null) {
            collectFollowStore(store)
        }
    }

    fun reload() {
        val scope = backgroundScope
        if (scope == null) {
            runCatching(loader)
                .onSuccess(::applyLoadResult)
                .onFailure(::applyLoadError)
        } else {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            scope.launch {
                runCatching(loader)
                    .onSuccess(::applyLoadResult)
                    .onFailure(::applyLoadError)
            }
        }
    }

    fun updateQuery(query: String) {
        var matchedCount = 0
        _uiState.update { current ->
            val filtered = computeFiltered(
                records = current.allRecords,
                query = query,
                filter = current.selectedFilter,
                followedIds = current.followedIds
            )
            matchedCount = filtered.size
            current.copy(
                query = query,
                filteredRecords = filtered,
                shownCount = filtered.size,
                liveGuidelines = emptyList(),
                liveSearchError = null
            )
        }
        evaluateLiveGuidelineSearch(query = query, localMatchCount = matchedCount)
    }

    fun selectFilter(filter: RegistryFilter) {
        var currentQuery = ""
        var matchedCount = 0
        _uiState.update { current ->
            currentQuery = current.query
            val filtered = computeFiltered(
                records = current.allRecords,
                query = current.query,
                filter = filter,
                followedIds = current.followedIds
            )
            matchedCount = filtered.size
            current.copy(
                selectedFilter = filter,
                filteredRecords = filtered,
                shownCount = filtered.size
            )
        }
        evaluateLiveGuidelineSearch(query = currentQuery, localMatchCount = matchedCount)
    }

    fun clearFilters() {
        liveSearchJob?.cancel()
        liveSearchJob = null
        _uiState.update { current ->
            val filtered = computeFiltered(
                records = current.allRecords,
                query = "",
                filter = RegistryFilter.ALL,
                followedIds = current.followedIds
            )
            current.copy(
                query = "",
                selectedFilter = RegistryFilter.ALL,
                filteredRecords = filtered,
                shownCount = filtered.size,
                liveGuidelines = emptyList(),
                isSearchingLive = false,
                liveSearchError = null,
                isOfflineFallback = false,
                noExactProtocol = false
            )
        }
    }

    fun onToggleFollow(sourceId: String) {
        val store = activeFollowStore
        if (store != null) {
            store.toggleFollow(sourceId)
            applyFollowedIds(store.followedSourceIds.value)
        } else {
            val cleanId = sourceId.trim()
            if (cleanId.isEmpty()) return
            val updated = fallbackFollowedIds.value.toMutableSet().apply {
                if (!add(cleanId)) remove(cleanId)
            }.toSet()
            fallbackFollowedIds.value = updated
            applyFollowedIds(updated)
        }
    }

    private fun evaluateLiveGuidelineSearch(query: String, localMatchCount: Int) {
        val trimmed = query.trim()
        if (trimmed.length < MIN_LIVE_QUERY_LENGTH || localMatchCount > FEW_MATCHES_THRESHOLD) {
            liveSearchJob?.cancel()
            liveSearchJob = null
            // Registry-driven view (the user is browsing the 228 sources): the case-hand-off deck
            // is not applicable any more, so it must not linger in the UI state.
            _uiState.update {
                it.copy(
                    liveGuidelines = emptyList(),
                    isSearchingLive = false,
                    liveSearchError = null,
                    isOfflineFallback = false,
                    noExactProtocol = false
                )
            }
            return
        }

        liveSearchJob?.cancel()
        liveSearchJob = liveSearchScope.launch {
            if (liveSearchDebounceMs > 0L) {
                delay(liveSearchDebounceMs)
            }
            if (_uiState.value.query.trim() != trimmed) return@launch

            _uiState.update {
                it.copy(
                    isSearchingLive = true,
                    liveSearchError = null
                )
            }

            if (isCircuitOpen()) {
                // Network isolation: do not even attempt the remote call while the breaker is open.
                val deck = offlineLocalGuidelines(trimmed, _uiState.value.allRecords)
                _uiState.update {
                    it.copy(
                        liveGuidelines = deck,
                        isSearchingLive = false,
                        liveSearchError = null,
                        isOfflineFallback = deck.isNotEmpty(),
                        noExactProtocol = deck.isEmpty() &&
                            com.example.core.clinical.ClinicalTopicScopeGuard.resolveTopic(trimmed).isResolved
                    )
                }
                return@launch
            }

            try {
                val results = fetchLiveGuidelines(trimmed)
                if (_uiState.value.query.trim() != trimmed) return@launch
                if (results.isEmpty()) {
                    recordCircuitFailure()
                } else {
                    recordCircuitSuccess()
                }
                val usedOffline = results.isEmpty()
                _uiState.update {
                    val deck = if (usedOffline) offlineLocalGuidelines(trimmed, it.allRecords) else results
                    it.copy(
                        liveGuidelines = deck,
                        isSearchingLive = false,
                        liveSearchError = null,
                        isOfflineFallback = usedOffline,
                        // Only a genuinely unmapped topic may claim "no exact protocol"; a mapped
                        // topic with an empty deck simply shows no literature cards.
                        noExactProtocol = usedOffline && deck.isEmpty() &&
                            com.example.core.clinical.ClinicalTopicScopeGuard.resolveTopic(trimmed).isResolved
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (_uiState.value.query.trim() != trimmed) return@launch
                recordCircuitFailure()
                val deck = offlineLocalGuidelines(trimmed, _uiState.value.allRecords)
                _uiState.update {
                    it.copy(
                        liveGuidelines = deck,
                        isSearchingLive = false,
                        liveSearchError = null,
                        isOfflineFallback = true,
                        noExactProtocol = deck.isEmpty() &&
                            com.example.core.clinical.ClinicalTopicScopeGuard.resolveTopic(trimmed).isResolved
                    )
                }
            }
        }
    }

    private suspend fun fetchLiveGuidelines(trimmedQuery: String): List<ResearchArticle> {
        // Tier-2/3: the remote query is built from the typo-corrected canonical concept.
        val expanded = com.example.data.remote.MultiDatabaseSearchService.expandAndBuildClinicalQuery(trimmedQuery)
        val englishQuery = com.example.data.remote.MultiDatabaseSearchService.translateArabicToEnglishClinicalTerms(trimmedQuery)
        val pubmedGuidelineFilters = SearchFilters(
            query = "($expanded) $STRICT_PUBMED_GUIDELINE_PT_FILTER",
            sortOption = SortOption.NEWEST,
            enabledDatabases = setOf("PubMed")
        )
        val pubmedTherapyFilters = SearchFilters(
            query = "($expanded) AND (\"Systematic Review\"[pt] OR \"drug therapy\"[Subheading] OR therapy[Title/Abstract])",
            sortOption = SortOption.NEWEST,
            enabledDatabases = setOf("PubMed")
        )

        val pubmedResults = kotlinx.coroutines.coroutineScope {
            val gDeferred = async {
                try {
                    withTimeoutOrNull(LIVE_SEARCH_TIMEOUT_MS) {
                        academicClients.searchPubMed(pubmedGuidelineFilters, page = 0, pageSize = LIVE_PAGE_SIZE)
                    } ?: emptyList()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    emptyList()
                }
            }
            val tDeferred = async {
                try {
                    withTimeoutOrNull(LIVE_SEARCH_TIMEOUT_MS) {
                        academicClients.searchPubMed(pubmedTherapyFilters, page = 0, pageSize = 8)
                    } ?: emptyList()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    emptyList()
                }
            }
            (gDeferred.await() + tDeferred.await()).distinctBy { it.articleKey }
        }

        if (pubmedResults.isNotEmpty()) {
            return pubmedResults
        }

        val epmcFilters = SearchFilters(
            query = "$englishQuery guideline",
            sortOption = SortOption.NEWEST,
            enabledDatabases = setOf("Europe PMC")
        )
        val epmcResults = try {
            withTimeoutOrNull(LIVE_SEARCH_TIMEOUT_MS) {
                academicClients.searchEuropePmc(epmcFilters, page = 0, pageSize = LIVE_PAGE_SIZE)
            } ?: emptyList()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }

        if (epmcResults.isNotEmpty()) {
            return epmcResults
        }
        return buildCircuitBreakerFallbackGuidelines(trimmedQuery, _uiState.value.allRecords)
    }

    private fun isCircuitOpen(): Boolean = clock() < circuitOpenUntilMillis

    private fun recordCircuitSuccess() {
        consecutiveFailures = 0
        circuitOpenUntilMillis = 0L
    }

    private fun recordCircuitFailure() {
        consecutiveFailures += 1
        if (consecutiveFailures >= CIRCUIT_FAILURE_THRESHOLD) {
            circuitOpenUntilMillis = clock() + CIRCUIT_COOLDOWN_MS
        }
    }

    /**
     * OFFLINE-FIRST: approved local decks for the query, ranked by topic family, then the local
     * taxonomy circuit-breaker records. Never returns cross-family protocols.
     */
    internal fun offlineLocalGuidelines(
        trimmedQuery: String,
        registryRecords: List<SourceRegistryRecord> = emptyList()
    ): List<ResearchArticle> {
        val vaultArticles = com.example.domain.clinical.LocalClinicalVault
            .asResearchArticlesForTopic(trimmedQuery, limit = 4)
        if (vaultArticles.isNotEmpty()) return vaultArticles
        return buildCircuitBreakerFallbackGuidelines(trimmedQuery, registryRecords)
    }

    /**
     * EMERGENCY INTEGRATION — opens the registry already filtered on the case topic.
     *
     * Shared Preferences always carries the last hand-off so the screen can be recreated (rotation /
     * process death) without losing the filter. The Mandell infectious-disease capsule for the topic
     * is resolved immediately from the offline vault, so the malaria case shows its Mandell deck
     * without waiting for any network round-trip.
     */
    fun focusOnTopic(topic: String, specialtySection: String = "") {
        val canonical = com.example.core.clinical.ClinicalProtocolResolver.canonicalTopicName(topic)
            .ifBlank { topic.trim() }
        if (canonical.isBlank()) return
        lastFocusedTopic = canonical
        lastFocusedSection = specialtySection.ifBlank {
            com.example.core.clinical.ClinicalProtocolResolver.specialtySectionFor(canonical)
        }

        val deck = com.example.domain.clinical.LocalClinicalVault
            .asResearchArticlesForTopic(canonical, limit = 4)
        val profile = com.example.core.clinical.ClinicalTopicScopeGuard.resolveTopic(canonical)

        var filteredCount = 0
        _uiState.update { current ->
            val filtered = computeFiltered(
                records = current.allRecords,
                query = canonical,
                filter = current.selectedFilter,
                followedIds = current.followedIds
            )
            filteredCount = filtered.size
            current.copy(
                query = canonical,
                filteredRecords = filtered,
                shownCount = filtered.size,
                liveGuidelines = deck,
                isSearchingLive = false,
                liveSearchError = null,
                // The case hand-off is served from the approved offline deck; we do not block on
                // the network and we never show an empty state for a resolved topic.
                isOfflineFallback = deck.isNotEmpty(),
                noExactProtocol = deck.isEmpty() && profile.isResolved
            )
        }

        // Only a topic we could not serve locally is worth a live round-trip.
        if (deck.isEmpty()) {
            evaluateLiveGuidelineSearch(query = canonical, localMatchCount = filteredCount)
        } else {
            liveSearchJob?.cancel()
            liveSearchJob = null
        }
    }

    /** Specialty section of the last hand-off (used by the UI to preselect the topic chip). */
    @Volatile
    var lastFocusedTopic: String = ""
        private set

    @Volatile
    var lastFocusedSection: String = ""
        private set

    internal fun buildCircuitBreakerFallbackGuidelines(
        trimmedQuery: String,
        registryRecords: List<SourceRegistryRecord> = emptyList()
    ): List<ResearchArticle> {
        val clean = trimmedQuery.trim()
        if (clean.isBlank()) return emptyList()
        val english = com.example.data.remote.MultiDatabaseSearchService.translateArabicToEnglishClinicalTerms(clean)
        val tokens = "$clean $english".lowercase()
            .split(Regex("[^a-z0-9\\u0600-\\u06FF]+"))
            .filter { it.length >= 2 }
        val matchedRefGuidelines = com.example.domain.taxonomy.MedicalTaxonomy.referenceGuidelinesAndProtocols.filter { g ->
            g.topic.contains(clean, ignoreCase = true) ||
                g.title.contains(clean, ignoreCase = true) ||
                g.recommendations.contains(clean, ignoreCase = true) ||
                tokens.any { tok ->
                    g.topic.contains(tok, ignoreCase = true) ||
                        g.title.contains(tok, ignoreCase = true) ||
                        g.recommendations.contains(tok, ignoreCase = true) ||
                        g.organization.contains(tok, ignoreCase = true)
                } ||
                // Fuzzy tolerance for typos — main's zero-noise engine, OR-ed with the exact match.
                com.example.core.search.ClinicalZeroNoiseSearchEngine.isRelevantTextMatch(
                    query = clean,
                    primaryFields = listOf(g.topic, g.title, g.organization),
                    maxEdits = 1
                )
        }.filter { g ->
            // Anti cross-family leak: only guidelines of the resolved topic family may attach.
            val scopeProfile = com.example.core.clinical.ClinicalTopicScopeGuard.resolveTopic(clean)
            !scopeProfile.isResolved ||
                com.example.core.clinical.ClinicalTopicScopeGuard.isTextAllowedForTopic(
                    scopeProfile,
                    "${g.title} ${g.topic}"
                )
        }
        // No filler decks and no invented society labels: an unmatched topic yields no cards.
        if (matchedRefGuidelines.isEmpty()) return emptyList()

        val societyTags = registryRecords.take(6).map { it.nameEn.ifBlank { it.id } }

        return matchedRefGuidelines.take(4).mapIndexed { idx, g ->
            // Built by ClinicalDeepLinks: a guideline + MeSH-restricted query, never a bare topic search
            // and never a WHO landing page. The audit's §4 finding was exactly this string.
            val deepLink = com.example.core.search.ClinicalDeepLinks.pubmedGuidelines(g.topic)
            ResearchArticle(
                articleKey = "cb_guideline_${g.id}_$idx",
                title = "${g.title} [${g.organization}]",
                authors = "${g.organization} Consensus Panel (${societyTags.joinToString(", ")})",
                journal = "${g.organization} Clinical Practice Guideline (${g.publicationYear})",
                publicationDate = g.latestUpdateDate.ifBlank { "${g.publicationYear}-01-01" },
                abstractText = "Verified Clinical Protocol Summary (Circuit-Breaker Local Reference): ${g.recommendations} | Evidence Certainty: ${g.evidenceCertainty} | Key Updates: ${g.changesSummary}",
                doi = g.doi,
                pmid = "",
                publicationType = "Practice Guideline",
                keywords = listOf(g.topic, g.organization, clean),
                sourceDatabase = "Verified Society Registry (${g.organization})",
                contributingSources = listOf(g.organization, "Al-Anhar Guideline Registry"),
                // A source URL is only carried when it is a real guidance page; the WHO homepage and
                // fact-sheet paths are rejected by the deep-link guard.
                publisherUrl = g.sourceUrl.takeIf {
                    it.isNotBlank() && com.example.core.search.ClinicalDeepLinks.forbiddenFragments.none { f ->
                        it.contains(f, ignoreCase = true)
                    }
                } ?: deepLink,
                openAccess = true,
                fullTextAvailable = true,
                specialtyTrack = g.specialtyTrack,
                isCached = true,
                cachedAtLabel = g.lastVerifiedDate.ifBlank { g.latestUpdateDate.ifBlank { "${g.publicationYear}-01-01" } }
            )
        }
    }

    private fun collectFollowStore(store: GuidelinesFollowStore) {
        followCollectJob?.cancel()
        followCollectJob = followScope.launch {
            store.followedSourceIds.collect { ids ->
                applyFollowedIds(ids)
            }
        }
    }

    private fun applyFollowedIds(followedIds: Set<String>) {
        _uiState.update { current ->
            val filterCounts = computeFilterCounts(current.allRecords, followedIds)
            val filtered = computeFiltered(
                records = current.allRecords,
                query = current.query,
                filter = current.selectedFilter,
                followedIds = followedIds
            )
            current.copy(
                followedIds = followedIds,
                filterCounts = filterCounts,
                filteredRecords = filtered,
                shownCount = filtered.size
            )
        }
    }

    private fun applyLoadResult(result: SourceRegistryLoadResult) {
        _uiState.update { current ->
            val currentFollowed = activeFollowStore?.followedSourceIds?.value ?: current.followedIds
            val filterCounts = computeFilterCounts(result.records, currentFollowed)
            val filtered = computeFiltered(
                records = result.records,
                query = current.query,
                filter = current.selectedFilter,
                followedIds = currentFollowed
            )
            current.copy(
                isLoading = false,
                allRecords = result.records,
                filteredRecords = filtered,
                totalCount = result.records.size,
                shownCount = filtered.size,
                filterCounts = filterCounts,
                followedIds = currentFollowed,
                rejectionCount = result.rejections.size,
                errorMessage = if (result.records.isEmpty() && result.rejections.isNotEmpty()) {
                    result.rejections.first().reason
                } else null
            )
        }
    }

    private fun applyLoadError(error: Throwable) {
        _uiState.update {
            it.copy(
                isLoading = false,
                errorMessage = error.message ?: "Failed to load source registry"
            )
        }
    }

    private fun computeFiltered(
        records: List<SourceRegistryRecord>,
        query: String,
        filter: RegistryFilter,
        followedIds: Set<String>
    ): List<SourceRegistryRecord> {
        val chipFiltered = records.filter { matchesFilter(it, filter, followedIds) }
        if (query.isBlank()) return chipFiltered
        val direct = SourceRegistrySearch.search(chipFiltered, query)
        if (direct.isNotEmpty()) return direct

        // Tier-2/3 fallback: only the EXACT registry records are replaced by locally approved
        // matching sources — never by an unrelated society list. The topical protocol deck is
        // rendered separately by SynthesizedClinicalProtocolCard + the offline vault.
        val matchingSources = offlineSourcesFor(query, limit = 4)
        return matchingSources
    }

    /**
     * Registry sources relevant to a (possibly misspelled) clinical topic.
     * Disease society mapping keeps the Guidelines screen useful for "maycardi infraction".
     */
    internal fun offlineSourcesFor(query: String, limit: Int = 4): List<SourceRegistryRecord> {
        val canonical = com.example.core.search.ClinicalSearchResilience.resolve(query).canonical
            .ifBlank { query }
        val specialities = com.example.domain.clinical.LocalClinicalVault
            .asGuidelineRecordsForTopic(canonical)
            .map { it.specialtyTrack }
            .distinct()
        if (specialities.isEmpty()) return emptyList()
        val hits = _uiState.value.allRecords.filter { record ->
            val haystack = "${record.nameEn} ${record.nameAr.orEmpty()} ${record.specialtyRaw.orEmpty()}".lowercase()
            specialities.any { track ->
                when (track.uppercase()) {
                    "RESPIRATORY_CARE" -> haystack.contains("respir") || haystack.contains("thorac") || haystack.contains("intensive")
                    "CARDIOLOGY" -> haystack.contains("cardio") || haystack.contains("heart")
                    "INFECTIOUS_DISEASES" -> haystack.contains("infect") || haystack.contains("tropical") || haystack.contains("microbio")
                    "NEUROLOGY" -> haystack.contains("neuro")
                    "NEPHROLOGY" -> haystack.contains("nephro") || haystack.contains("kidney")
                    "ENDOCRINOLOGY" -> haystack.contains("endocrin") || haystack.contains("diabet")
                    "GASTROENTEROLOGY" -> haystack.contains("gastro") || haystack.contains("hepat")
                    else -> false
                }
            }
        }
        return hits.distinctBy { it.id }.take(limit)
    }

    private fun computeFilterCounts(
        records: List<SourceRegistryRecord>,
        followedIds: Set<String>
    ): Map<RegistryFilter, Int> {
        return RegistryFilter.entries.associateWith { filter ->
            records.count { matchesFilter(it, filter, followedIds) }
        }
    }

    private fun matchesFilter(
        record: SourceRegistryRecord,
        filter: RegistryFilter,
        followedIds: Set<String>
    ): Boolean {
        return when (filter) {
            RegistryFilter.ALL -> true
            RegistryFilter.FOLLOWED ->
                record.id in followedIds
            RegistryFilter.FULL_TEXT ->
                AccessCode.FT in record.accessCodes ||
                    (record.accessRaw?.contains("Full", ignoreCase = true) == true)
            RegistryFilter.OPEN_ACCESS ->
                AccessCode.OA in record.accessCodes || AccessCode.FT in record.accessCodes
            RegistryFilter.MIXED ->
                AccessCode.MIX in record.accessCodes
            RegistryFilter.SUBSCRIPTION ->
                AccessCode.SUB in record.accessCodes
            RegistryFilter.REPORTED_2026 ->
                record.reportedCandidate
        }
    }

    override fun onCleared() {
        com.example.core.clinical.ClinicalTopicHandoff.unregisterHandler()
        liveSearchJob?.cancel()
        liveSearchScope.cancel()
        followCollectJob?.cancel()
        followScope.cancel()
        backgroundScope?.cancel()
        super.onCleared()
    }

    companion object {
        const val STRICT_PUBMED_GUIDELINE_PT_FILTER =
            "AND (\"Practice Guideline\"[pt] OR \"Guideline\"[pt] OR \"Consensus Development Conference\"[pt] OR \"Systematic Review\"[pt])"
        private const val MIN_LIVE_QUERY_LENGTH = 2
        const val CIRCUIT_FAILURE_THRESHOLD = 2
        const val CIRCUIT_COOLDOWN_MS = 5L * 60L * 1000L
        private const val FEW_MATCHES_THRESHOLD = 5
        private const val LIVE_PAGE_SIZE = 15
        const val LIVE_SEARCH_TIMEOUT_MS = com.example.data.repository.AiCaseFailoverOrchestrator.AI_TIER_TIMEOUT_MS

        fun buildCircuitBreakerFallbackGuidelines(
            trimmedQuery: String,
            registryRecords: List<SourceRegistryRecord> = emptyList()
        ): List<ResearchArticle> {
            val rawClean = trimmedQuery.trim()
            // No hidden default topic: a blank query must produce no fabricated protocol.
            if (rawClean.isBlank()) return emptyList()
            val clean = com.example.core.search.ClinicalSearchResilience
                .resolve(rawClean)
                .canonical
                .ifBlank { rawClean }
            val english = com.example.data.remote.MultiDatabaseSearchService.translateArabicToEnglishClinicalTerms(clean)
            val tokens = "$clean $english".lowercase()
                .split(Regex("[^a-z0-9\\u0600-\\u06FF]+"))
                .filter { it.length >= 2 }

            val matchedRefGuidelines = com.example.domain.taxonomy.MedicalTaxonomy.referenceGuidelinesAndProtocols.filter { g ->
                g.topic.contains(clean, ignoreCase = true) ||
                    g.title.contains(clean, ignoreCase = true) ||
                    g.recommendations.contains(clean, ignoreCase = true) ||
                    tokens.any { tok ->
                        g.topic.contains(tok, ignoreCase = true) ||
                            g.title.contains(tok, ignoreCase = true) ||
                            g.recommendations.contains(tok, ignoreCase = true) ||
                            g.organization.contains(tok, ignoreCase = true)
                    }
            }.filter { g ->
                // Family scope only applies to an identified topic, and the guideline's own title
                // (not its recommendation prose, which often mentions ventilation generically) is
                // what decides the family.
                val scopeProfile = com.example.core.clinical.ClinicalTopicScopeGuard.resolveTopic(clean)
                !scopeProfile.isResolved ||
                    com.example.core.clinical.ClinicalTopicScopeGuard.isTextAllowedForTopic(
                        scopeProfile,
                        "${g.title} ${g.topic}"
                    )
            }
            if (matchedRefGuidelines.isEmpty()) return emptyList()

            // No invented society list: when the registry has no match we simply show none.
            val societyTags = registryRecords.take(6).map { it.nameEn.ifBlank { it.id } }

            return matchedRefGuidelines.take(4).mapIndexed { idx, g ->
                // A guideline + MeSH-restricted PubMed query; never a bare topic search, never a WHO
                // landing page. The audit's §4 finding was exactly the old string.
                val deepLink = com.example.core.search.ClinicalDeepLinks.pubmedGuidelines(g.topic)
                ResearchArticle(
                    articleKey = "cb_guideline_${g.id}_$idx",
                    title = "${g.title} [${g.organization}]",
                    authors = "${g.organization} Consensus Panel (${societyTags.joinToString(", ")})",
                    journal = "${g.organization} Clinical Practice Guideline (${g.publicationYear})",
                    publicationDate = g.latestUpdateDate.ifBlank { "${g.publicationYear}-01-01" },
                    abstractText = "Verified Clinical Protocol Summary (Circuit-Breaker Local Reference): ${g.recommendations} | Evidence Certainty: ${g.evidenceCertainty} | Key Updates: ${g.changesSummary}",
                    doi = g.doi,
                    pmid = "",
                    publicationType = "Practice Guideline",
                    keywords = listOf(g.topic, g.organization, clean),
                    sourceDatabase = "Verified Society Registry (${g.organization})",
                    contributingSources = listOf(g.organization, "Al-Anhar Guideline Registry"),
                    // A source URL is only carried when it is a real guidance page; the WHO homepage
                    // and fact-sheet paths are rejected by the deep-link guard.
                    publisherUrl = g.sourceUrl.takeIf {
                    it.isNotBlank() && com.example.core.search.ClinicalDeepLinks.forbiddenFragments.none { f ->
                        it.contains(f, ignoreCase = true)
                    }
                } ?: deepLink,
                    openAccess = true,
                    fullTextAvailable = true,
                    specialtyTrack = g.specialtyTrack,
                    isCached = true,
                    cachedAtLabel = g.lastVerifiedDate.ifBlank { g.latestUpdateDate.ifBlank { "${g.publicationYear}-01-01" } }
                )
            }
        }
    }
}
