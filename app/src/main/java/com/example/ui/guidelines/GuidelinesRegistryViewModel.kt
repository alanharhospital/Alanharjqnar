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
                shownCount = filtered.size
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
                liveSearchError = null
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
            _uiState.update {
                it.copy(
                    liveGuidelines = emptyList(),
                    isSearchingLive = false,
                    liveSearchError = null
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

            try {
                val results = fetchLiveGuidelines(trimmed)
                if (_uiState.value.query.trim() != trimmed) return@launch
                _uiState.update {
                    it.copy(
                        liveGuidelines = results,
                        isSearchingLive = false,
                        liveSearchError = null
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (_uiState.value.query.trim() != trimmed) return@launch
                _uiState.update {
                    it.copy(
                        liveGuidelines = emptyList(),
                        isSearchingLive = false,
                        liveSearchError = e.message ?: "Unable to fetch live guidelines"
                    )
                }
            }
        }
    }

    private suspend fun fetchLiveGuidelines(trimmedQuery: String): List<ResearchArticle> {
        val expanded = com.example.data.remote.MultiDatabaseSearchService.expandAndBuildClinicalQuery(trimmedQuery)
        val englishQuery = com.example.data.remote.MultiDatabaseSearchService.translateArabicToEnglishClinicalTerms(trimmedQuery)
        val pubmedGuidelineFilters = SearchFilters(
            query = "($expanded) AND (\"Practice Guideline\"[pt] OR \"Guideline\"[pt] OR \"Consensus\"[Title] OR guideline[Title])",
            sortOption = SortOption.NEWEST,
            enabledDatabases = setOf("PubMed")
        )
        val pubmedTherapyFilters = SearchFilters(
            query = "($expanded) AND (\"Systematic Review\"[pt] OR \"drug therapy\"[Subheading] OR therapy[Title/Abstract])",
            sortOption = SortOption.NEWEST,
            enabledDatabases = setOf("PubMed")
        )
        var lastError: Throwable? = null

        val pubmedResults = kotlinx.coroutines.coroutineScope {
            val gDeferred = async {
                try {
                    withTimeoutOrNull(LIVE_SEARCH_TIMEOUT_MS) {
                        academicClients.searchPubMed(pubmedGuidelineFilters, page = 0, pageSize = LIVE_PAGE_SIZE)
                    } ?: emptyList()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    lastError = e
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
                } catch (e: Exception) {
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
        } catch (e: Exception) {
            lastError = e
            emptyList()
        }

        if (epmcResults.isEmpty() && lastError != null) {
            throw lastError!!
        }
        return epmcResults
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
        return if (query.isBlank()) {
            chipFiltered
        } else {
            SourceRegistrySearch.search(chipFiltered, query)
        }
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
        liveSearchJob?.cancel()
        liveSearchScope.cancel()
        followCollectJob?.cancel()
        followScope.cancel()
        backgroundScope?.cancel()
        super.onCleared()
    }

    private companion object {
        const val MIN_LIVE_QUERY_LENGTH = 2
        const val FEW_MATCHES_THRESHOLD = 5
        const val LIVE_PAGE_SIZE = 15
        const val LIVE_SEARCH_TIMEOUT_MS = 12_000L
    }
}
