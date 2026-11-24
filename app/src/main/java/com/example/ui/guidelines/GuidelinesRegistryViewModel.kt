package com.example.ui.guidelines

import androidx.lifecycle.ViewModel
import com.example.data.local.GuidelinesFollowStore
import com.example.data.remote.LiveGuidelineSearchOutcome
import com.example.domain.registry.AccessCode
import com.example.domain.registry.ClinicalProtocolItem
import com.example.domain.registry.CuratedClinicalTopicsCatalog
import com.example.domain.registry.LiveGuidelineResult
import com.example.domain.registry.ProtocolLibraryStore
import com.example.domain.registry.SourceRegistryLoadResult
import com.example.domain.registry.SourceRegistryNormalizer
import com.example.domain.registry.SourceRegistryRecord
import com.example.domain.registry.SourceRegistrySearch
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

enum class GuidelinesSectionMode {
    SOURCE_REGISTRY,
    TOPICS_LIVE,
    PROTOCOLS_LIBRARY
}

enum class RegistryFilter {
    ALL,
    FOLLOWED,
    OPEN_ACCESS,
    MIXED,
    SUBSCRIPTION,
    REPORTED_2026
}

data class GuidelinesRegistryUiState(
    val selectedMode: GuidelinesSectionMode = GuidelinesSectionMode.SOURCE_REGISTRY,
    val isLoading: Boolean = false,
    val allRecords: List<SourceRegistryRecord> = emptyList(),
    val filteredRecords: List<SourceRegistryRecord> = emptyList(),
    val query: String = "",
    val selectedFilter: RegistryFilter = RegistryFilter.ALL,
    val totalCount: Int = 0,
    val shownCount: Int = 0,
    val filterCounts: Map<RegistryFilter, Int> = emptyMap(),
    val rejectionCount: Int = 0,
    val errorMessage: String? = null,
    // Unlimited following (sources & topics)
    val followedSourceIds: Set<String> = emptySet(),
    val followedTopics: List<String> = emptyList(),
    // Topics & Live Guideline Search (GL-3)
    val selectedTopic: String = "",
    val matchingTopicRecords: List<SourceRegistryRecord> = emptyList(),
    val isLiveSearchLoading: Boolean = false,
    val liveGuidelineResults: List<LiveGuidelineResult> = emptyList(),
    val liveSearchError: String? = null,
    // Protocols Library (GL-4)
    val allProtocols: List<ClinicalProtocolItem> = emptyList(),
    val filteredProtocols: List<ClinicalProtocolItem> = emptyList(),
    val protocolQuery: String = "",
    val selectedProtocolSpecialty: String? = null,
    val protocolSpecialtyCounts: Map<String, Int> = emptyMap(),
    val protocolActionError: String? = null
)

class GuidelinesRegistryViewModel(
    private val loader: () -> SourceRegistryLoadResult,
    private val asyncDispatcher: CoroutineDispatcher? = null,
    private val userId: String = "local",
    private val followStore: GuidelinesFollowStore? = null,
    private val legacyTopicsProvider: (() -> List<String>)? = null,
    private val protocolStore: ProtocolLibraryStore? = null,
    private val bundledProtocolsLoader: (() -> List<ClinicalProtocolItem>)? = null,
    private val liveSearchRunner: (suspend (String) -> LiveGuidelineSearchOutcome)? = null
) : ViewModel() {

    private val backgroundScope: CoroutineScope? = asyncDispatcher?.let {
        CoroutineScope(SupervisorJob() + it)
    }

    private val liveSearchScope: CoroutineScope = CoroutineScope(
        SupervisorJob() + (asyncDispatcher ?: Dispatchers.Unconfined)
    )
    private var liveSearchJob: Job? = null

    private var cachedBundledProtocols: List<ClinicalProtocolItem> = emptyList()

    private val _uiState = MutableStateFlow(GuidelinesRegistryUiState(isLoading = asyncDispatcher != null))
    val uiState: StateFlow<GuidelinesRegistryUiState> = _uiState.asStateFlow()

    init {
        reload()
    }

    fun reload() {
        val scope = backgroundScope
        if (scope == null) {
            loadInitialDataSync()
        } else {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            scope.launch {
                loadInitialDataSync()
            }
        }
    }

    private fun loadInitialDataSync() {
        val followedSources = followStore?.getFollowedSourceIds(userId).orEmpty()
        val followedTopics = if (followStore != null) {
            val legacy = runCatching { legacyTopicsProvider?.invoke().orEmpty() }.getOrDefault(emptyList())
            if (legacy.isNotEmpty()) {
                followStore.importLegacyTopics(userId, legacy)
            } else {
                followStore.getFollowedTopics(userId)
            }
        } else {
            emptyList()
        }

        cachedBundledProtocols = runCatching { bundledProtocolsLoader?.invoke().orEmpty() }.getOrDefault(emptyList())
        val allProtocols = protocolStore?.getAllProtocols(userId, cachedBundledProtocols)
            ?: cachedBundledProtocols

        _uiState.update { current ->
            val filteredProtocols = filterProtocolsList(
                items = allProtocols,
                query = current.protocolQuery,
                specialty = current.selectedProtocolSpecialty
            )
            current.copy(
                followedSourceIds = followedSources,
                followedTopics = followedTopics,
                allProtocols = allProtocols,
                filteredProtocols = filteredProtocols,
                protocolSpecialtyCounts = computeProtocolCounts(allProtocols)
            )
        }

        runCatching(loader)
            .onSuccess(::applyLoadResult)
            .onFailure(::applyLoadError)
    }

    fun selectMode(mode: GuidelinesSectionMode) {
        _uiState.update { it.copy(selectedMode = mode) }
    }

    fun updateQuery(query: String) {
        _uiState.update { current ->
            val filtered = computeFiltered(
                records = current.allRecords,
                query = query,
                filter = current.selectedFilter,
                followedSourceIds = current.followedSourceIds
            )
            current.copy(
                query = query,
                filteredRecords = filtered,
                shownCount = filtered.size
            )
        }
    }

    fun selectFilter(filter: RegistryFilter) {
        _uiState.update { current ->
            val filtered = computeFiltered(
                records = current.allRecords,
                query = current.query,
                filter = filter,
                followedSourceIds = current.followedSourceIds
            )
            current.copy(
                selectedFilter = filter,
                filteredRecords = filtered,
                shownCount = filtered.size
            )
        }
    }

    fun clearFilters() {
        _uiState.update { current ->
            val filtered = computeFiltered(
                records = current.allRecords,
                query = "",
                filter = RegistryFilter.ALL,
                followedSourceIds = current.followedSourceIds
            )
            current.copy(
                query = "",
                selectedFilter = RegistryFilter.ALL,
                filteredRecords = filtered,
                shownCount = filtered.size
            )
        }
    }

    // --- Unlimited Following (Sources & Clinical Topics) ---

    fun toggleSourceFollow(sourceId: String) {
        val canonical = sourceId.trim().uppercase(Locale.ROOT)
        if (canonical.isEmpty()) return

        val updatedSet = followStore?.toggleSourceFollow(userId, canonical) ?: run {
            val mutable = _uiState.value.followedSourceIds.toMutableSet()
            if (!mutable.add(canonical)) mutable.remove(canonical)
            mutable
        }

        _uiState.update { current ->
            val filterCounts = computeFilterCounts(current.allRecords, updatedSet)
            val filtered = computeFiltered(
                records = current.allRecords,
                query = current.query,
                filter = current.selectedFilter,
                followedSourceIds = updatedSet
            )
            current.copy(
                followedSourceIds = updatedSet,
                filterCounts = filterCounts,
                filteredRecords = filtered,
                shownCount = filtered.size
            )
        }
    }

    fun followTopic(topic: String) {
        val clean = topic.trim().replace(Regex("\\s+"), " ")
        if (clean.isEmpty()) return

        val updated = followStore?.followTopic(userId, clean) ?: run {
            val current = _uiState.value.followedTopics
            if (current.any { it.equals(clean, ignoreCase = true) }) current else current + clean
        }
        _uiState.update { it.copy(followedTopics = updated) }
    }

    fun toggleTopicFollow(topic: String) {
        val clean = topic.trim().replace(Regex("\\s+"), " ")
        if (clean.isEmpty()) return

        val updated = followStore?.toggleTopicFollow(userId, clean) ?: run {
            val current = _uiState.value.followedTopics
            if (current.any { it.equals(clean, ignoreCase = true) }) {
                current.filterNot { it.equals(clean, ignoreCase = true) }
            } else {
                current + clean
            }
        }
        _uiState.update { it.copy(followedTopics = updated) }
    }

    // --- Topics Explorer & On-Demand Live Guideline Search (GL-3) ---

    fun selectAndSearchTopic(topic: String) {
        val clean = topic.trim().replace(Regex("\\s+"), " ")
        if (clean.isEmpty()) return

        val matchingOrgs = findMatchingOrganizations(_uiState.value.allRecords, clean)
        val liveQueryTerm = resolveLiveQueryTerm(clean)

        liveSearchJob?.cancel()
        val runner = liveSearchRunner
        if (runner == null) {
            _uiState.update {
                it.copy(
                    selectedTopic = clean,
                    matchingTopicRecords = matchingOrgs,
                    isLiveSearchLoading = false,
                    liveGuidelineResults = emptyList(),
                    liveSearchError = null
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                selectedTopic = clean,
                matchingTopicRecords = matchingOrgs,
                isLiveSearchLoading = true,
                liveGuidelineResults = emptyList(),
                liveSearchError = null
            )
        }

        liveSearchJob = liveSearchScope.launch {
            val outcome = runCatching { runner(liveQueryTerm) }
                .getOrElse { err ->
                    LiveGuidelineSearchOutcome(
                        results = emptyList(),
                        errorMessage = err.message ?: "Live guideline search failed"
                    )
                }
            _uiState.update { current ->
                if (current.selectedTopic != clean) current
                else current.copy(
                    isLiveSearchLoading = false,
                    liveGuidelineResults = outcome.results,
                    liveSearchError = outcome.errorMessage
                )
            }
        }
    }

    fun retryLiveTopicSearch() {
        val currentTopic = _uiState.value.selectedTopic
        if (currentTopic.isNotBlank()) {
            selectAndSearchTopic(currentTopic)
        }
    }

    // --- Protocols Library (GL-4) ---

    fun updateProtocolQuery(query: String) {
        _uiState.update { current ->
            current.copy(
                protocolQuery = query,
                filteredProtocols = filterProtocolsList(
                    items = current.allProtocols,
                    query = query,
                    specialty = current.selectedProtocolSpecialty
                )
            )
        }
    }

    fun selectProtocolSpecialty(specialty: String?) {
        _uiState.update { current ->
            current.copy(
                selectedProtocolSpecialty = specialty,
                filteredProtocols = filterProtocolsList(
                    items = current.allProtocols,
                    query = current.protocolQuery,
                    specialty = specialty
                )
            )
        }
    }

    fun addUserProtocol(
        titleEn: String,
        titleAr: String? = null,
        specialty: String,
        organizationName: String,
        sourceUrl: String,
        summaryNote: String = "",
        updatedYear: Int? = null
    ): Boolean {
        val store = protocolStore ?: return false
        val result = store.addUserProtocol(
            uid = userId,
            titleEn = titleEn,
            titleAr = titleAr,
            specialty = specialty,
            organizationName = organizationName,
            sourceUrl = sourceUrl,
            summaryNote = summaryNote,
            updatedYear = updatedYear
        )
        return result.fold(
            onSuccess = {
                val merged = store.getAllProtocols(userId, cachedBundledProtocols)
                _uiState.update { current ->
                    current.copy(
                        allProtocols = merged,
                        filteredProtocols = filterProtocolsList(
                            items = merged,
                            query = current.protocolQuery,
                            specialty = current.selectedProtocolSpecialty
                        ),
                        protocolSpecialtyCounts = computeProtocolCounts(merged),
                        protocolActionError = null
                    )
                }
                true
            },
            onFailure = { err ->
                _uiState.update { it.copy(protocolActionError = err.message ?: "Invalid protocol details") }
                false
            }
        )
    }

    fun deleteUserProtocol(protocolId: String) {
        val store = protocolStore ?: return
        store.deleteUserProtocol(userId, protocolId)
        val merged = store.getAllProtocols(userId, cachedBundledProtocols)
        _uiState.update { current ->
            val validSpecialty = current.selectedProtocolSpecialty?.takeIf { spec ->
                merged.any { it.specialty.equals(spec, ignoreCase = true) }
            }
            current.copy(
                allProtocols = merged,
                selectedProtocolSpecialty = validSpecialty,
                filteredProtocols = filterProtocolsList(
                    items = merged,
                    query = current.protocolQuery,
                    specialty = validSpecialty
                ),
                protocolSpecialtyCounts = computeProtocolCounts(merged),
                protocolActionError = null
            )
        }
    }

    fun clearProtocolActionError() {
        _uiState.update { it.copy(protocolActionError = null) }
    }

    // --- Internal Helpers ---

    private fun applyLoadResult(result: SourceRegistryLoadResult) {
        _uiState.update { current ->
            val filterCounts = computeFilterCounts(result.records, current.followedSourceIds)
            val filtered = computeFiltered(
                records = result.records,
                query = current.query,
                filter = current.selectedFilter,
                followedSourceIds = current.followedSourceIds
            )
            val topicMatches = if (current.selectedTopic.isNotBlank()) {
                findMatchingOrganizations(result.records, current.selectedTopic)
            } else {
                current.matchingTopicRecords
            }
            current.copy(
                isLoading = false,
                allRecords = result.records,
                filteredRecords = filtered,
                totalCount = result.records.size,
                shownCount = filtered.size,
                filterCounts = filterCounts,
                rejectionCount = result.rejections.size,
                matchingTopicRecords = topicMatches,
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
        followedSourceIds: Set<String>
    ): List<SourceRegistryRecord> {
        val chipFiltered = records.filter { matchesFilter(it, filter, followedSourceIds) }
        return if (query.isBlank()) {
            chipFiltered
        } else {
            SourceRegistrySearch.search(chipFiltered, query)
        }
    }

    private fun computeFilterCounts(
        records: List<SourceRegistryRecord>,
        followedSourceIds: Set<String>
    ): Map<RegistryFilter, Int> {
        return RegistryFilter.entries.associateWith { filter ->
            records.count { matchesFilter(it, filter, followedSourceIds) }
        }
    }

    private fun matchesFilter(
        record: SourceRegistryRecord,
        filter: RegistryFilter,
        followedSourceIds: Set<String>
    ): Boolean {
        return when (filter) {
            RegistryFilter.ALL -> true
            RegistryFilter.FOLLOWED ->
                record.id.uppercase(Locale.ROOT) in followedSourceIds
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

    private fun findMatchingOrganizations(
        records: List<SourceRegistryRecord>,
        topic: String
    ): List<SourceRegistryRecord> {
        if (records.isEmpty() || topic.isBlank()) return emptyList()
        val curated = CuratedClinicalTopicsCatalog.findByKeyOrLabel(topic)
        val terms = if (curated != null) {
            curated.registryKeywords
        } else {
            val direct = listOf(topic)
            val tokens = SourceRegistryNormalizer.tokenize(topic).filter { it.length >= 3 }
            (direct + tokens).distinct()
        }

        val seen = LinkedHashSet<String>()
        val matched = ArrayList<SourceRegistryRecord>()
        for (term in terms) {
            val hits = SourceRegistrySearch.search(records, term)
            for (record in hits) {
                if (seen.add(record.id)) {
                    matched += record
                }
            }
        }
        return matched.take(30)
    }

    private fun resolveLiveQueryTerm(topic: String): String {
        val curated = CuratedClinicalTopicsCatalog.findByKeyOrLabel(topic)
        if (curated != null) return curated.liveQueryTerm
        return topic.replace("&", " ").replace(Regex("\\s+"), " ").trim()
    }

    private fun filterProtocolsList(
        items: List<ClinicalProtocolItem>,
        query: String,
        specialty: String?
    ): List<ClinicalProtocolItem> {
        return protocolStore?.filterProtocols(items, query, specialty) ?: items
    }

    private fun computeProtocolCounts(items: List<ClinicalProtocolItem>): Map<String, Int> {
        return protocolStore?.computeSpecialtyCounts(items) ?: emptyMap()
    }

    override fun onCleared() {
        liveSearchJob?.cancel()
        liveSearchScope.cancel()
        backgroundScope?.cancel()
        super.onCleared()
    }
}
