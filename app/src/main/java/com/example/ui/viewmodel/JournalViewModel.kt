package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.i18n.toCachedResearchArticle
import com.example.data.local.CachedArticleDao
import com.example.data.local.CachedArticleEntity
import com.example.data.local.PreferencesManager
import com.example.data.remote.MultiDatabaseSearchOutcome
import com.example.data.remote.MultiDatabaseSearchService
import com.example.data.remote.PdfDownloadService
import com.example.data.remote.SourceFailureReason
import com.example.data.repository.ClinicalErrorMapper
import com.example.data.repository.FirestoreJournalRepository
import com.example.data.repository.GeminiScientificAssistant
import com.example.domain.model.EditorialPost
import com.example.domain.model.GuidelineRecord
import com.example.domain.model.MonitoredArticle
import com.example.domain.model.PaperAiAnalysis
import com.example.domain.model.PaperDiscussionMessage
import com.example.domain.model.ResearchArticle
import com.example.domain.model.ScientificCategory
import com.example.domain.model.SearchFilters
import com.example.domain.model.SortOption
import com.example.domain.model.SpecialtyTrack
import com.example.domain.model.StudyTypeFilter
import com.example.domain.model.TimeFilter
import com.example.domain.model.UiState
import com.example.domain.taxonomy.MedicalTaxonomy
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

private const val TAG = "JournalVM"

data class HomeJournalFeed(
    val latestPublications: List<ResearchArticle> = emptyList(),
    val mostRelevant: List<ResearchArticle> = emptyList(),
    val newRespiratory: List<ResearchArticle> = emptyList(),
    val newCriticalCare: List<ResearchArticle> = emptyList(),
    val openAccessList: List<ResearchArticle> = emptyList(),
    val systematicReviews: List<ResearchArticle> = emptyList(),
    val clinicalGuidelinesPapers: List<ResearchArticle> = emptyList(),
    val latestWindowDays: Int = 30,
    val latestSourcesQueried: Int = 3,
    val sectionSourcesQueried: Map<Int, Int> = emptyMap(),
    val sectionAnySourceFailed: Map<Int, Boolean> = emptyMap(),
    val sectionFailureReasonsEn: Map<Int, String> = emptyMap(),
    val sectionFailureReasonsAr: Map<Int, String> = emptyMap(),
    val latestAllSourcesHealthy: Boolean = false,
    val latestAnySourceFailed: Boolean = false,
    val latestAllSourcesFailed: Boolean = false,
    val showingOfflineCacheFallback: Boolean = false,
    val cacheNoticeEn: String = "",
    val cacheNoticeAr: String = "",
    val onSearchLast90Days: (() -> Unit)? = null
)

class JournalViewModel(
    private val firestoreRepo: FirestoreJournalRepository,
    private val searchService: MultiDatabaseSearchService,
    private val geminiAssistant: GeminiScientificAssistant,
    private val pdfService: PdfDownloadService,
    private val cachedArticleDao: CachedArticleDao,
    private val preferencesManager: PreferencesManager,
    private val currentUserId: String,
    autoLoad: Boolean = true
) : ViewModel() {

    val categoriesState: StateFlow<UiState<List<ScientificCategory>>> = firestoreRepo.observeCategories()
        .map<List<ScientificCategory>, UiState<List<ScientificCategory>>> { UiState.Success(it) }
        .catch { error -> emit(unwrapFirestoreError(error, MedicalTaxonomy.allDefaultCategories)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val editorialPostsState: StateFlow<UiState<List<EditorialPost>>> = firestoreRepo.observeEditorialPosts()
        .map<List<EditorialPost>, UiState<List<EditorialPost>>> { UiState.Success(it) }
        .catch { error -> emit(unwrapFirestoreError(error, emptyList())) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val monitoredArticlesState: StateFlow<UiState<List<MonitoredArticle>>> = firestoreRepo.observeMonitoredArticles()
        .map<List<MonitoredArticle>, UiState<List<MonitoredArticle>>> { UiState.Success(it) }
        .catch { error -> emit(unwrapFirestoreError(error, emptyList())) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val guidelineRecordsState: StateFlow<UiState<List<GuidelineRecord>>> = firestoreRepo.observeGuidelineRecords()
        .map<List<GuidelineRecord>, UiState<List<GuidelineRecord>>> { UiState.Success(it) }
        .catch { error -> emit(unwrapFirestoreError(error, MedicalTaxonomy.referenceGuidelinesAndProtocols)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val offlineCachedArticles: StateFlow<List<ResearchArticle>> = cachedArticleDao.observeCachedArticles()
        .map { list -> list.map { it.toCachedResearchArticle() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _homeFeedState = MutableStateFlow<UiState<HomeJournalFeed>>(UiState.Loading)
    val homeFeedState: StateFlow<UiState<HomeJournalFeed>> = _homeFeedState.asStateFlow()

    private val _searchFilters = MutableStateFlow(SearchFilters(query = ""))
    val searchFilters: StateFlow<SearchFilters> = _searchFilters.asStateFlow()

    private val _searchResultsState = MutableStateFlow<UiState<List<ResearchArticle>>>(UiState.Loading)
    val searchResultsState: StateFlow<UiState<List<ResearchArticle>>> = _searchResultsState.asStateFlow()

    private val _currentPage = MutableStateFlow(0)
    val currentPage: StateFlow<Int> = _currentPage.asStateFlow()

    private val _selectedArticle = MutableStateFlow<ResearchArticle?>(null)
    val selectedArticle: StateFlow<ResearchArticle?> = _selectedArticle.asStateFlow()

    private val _paperAiState = MutableStateFlow<UiState<PaperAiAnalysis>?>(null)
    val paperAiState: StateFlow<UiState<PaperAiAnalysis>?> = _paperAiState.asStateFlow()

    private val _paperDiscussionMessages = MutableStateFlow<List<PaperDiscussionMessage>>(emptyList())
    val paperDiscussionMessages: StateFlow<List<PaperDiscussionMessage>> = _paperDiscussionMessages.asStateFlow()

    private val _paperDiscussionLoading = MutableStateFlow(false)
    val paperDiscussionLoading: StateFlow<Boolean> = _paperDiscussionLoading.asStateFlow()

    private val _paperDiscussionError = MutableStateFlow<String?>(null)
    val paperDiscussionError: StateFlow<String?> = _paperDiscussionError.asStateFlow()

    private val _savedDiscussionStatus = MutableStateFlow<String?>(null)
    val savedDiscussionStatus: StateFlow<String?> = _savedDiscussionStatus.asStateFlow()

    private val _pdfDownloadStatus = MutableStateFlow<String?>(null)
    val pdfDownloadStatus: StateFlow<String?> = _pdfDownloadStatus.asStateFlow()

    private val _importedScholarMessage = MutableStateFlow<String?>(null)
    val importedScholarMessage: StateFlow<String?> = _importedScholarMessage.asStateFlow()

    private var searchJob: Job? = null
    private val activeSearchQueryId = AtomicLong(0L)

    init {
        if (autoLoad) {
            refreshHomeFeeds()
            executeSearch(resetPage = true)
        }
    }

    private fun formatFailureReasons(
        outcomes: List<MultiDatabaseSearchOutcome>,
        isArabic: Boolean
    ): String {
        val reasons = outcomes.flatMap { it.failedSources }.map { it.failureReason }.distinct()
        return reasons.mapNotNull { reason ->
            when (reason) {
                SourceFailureReason.NETWORK -> if (isArabic) "الشبكة" else "network"
                SourceFailureReason.RATE_LIMIT -> if (isArabic) "حد الطلبات" else "rate limit"
                SourceFailureReason.SERVER -> if (isArabic) "الخادم" else "server"
                SourceFailureReason.OTHER -> if (isArabic) "خطأ بالمصدر" else "source error"
                SourceFailureReason.NONE -> null
            }
        }.distinct().joinToString(if (isArabic) "، " else ", ")
    }

    @JvmOverloads
    fun refreshHomeFeeds(latestWindowDays: Int = 30) {
        val effectiveWindowDays = if (latestWindowDays >= 90) 90 else 30
        val latestTimeFilter = if (effectiveWindowDays >= 90) TimeFilter.LAST_3_MONTHS else TimeFilter.LAST_30_DAYS
        val activeUserQuery = _searchFilters.value.query.trim()
        viewModelScope.launch {
            _homeFeedState.value = UiState.Loading
            try {
                val (latestOutcome, respOutcome, critOutcome, reviewOutcome, guideOutcome) = coroutineScope {
                    val latestJob = async {
                        searchService.searchAcrossDatabasesWithStatus(
                            SearchFilters(
                                query = activeUserQuery,
                                timeFilter = latestTimeFilter,
                                sortOption = SortOption.NEWEST,
                                enabledDatabases = setOf("PubMed", "Europe PMC", "OpenAlex")
                            )
                        )
                    }
                    val respJob = async {
                        searchService.searchAcrossDatabasesWithStatus(
                            SearchFilters(
                                query = activeUserQuery,
                                specialtyTrack = SpecialtyTrack.RESPIRATORY_CARE,
                                enabledDatabases = setOf("PubMed", "Europe PMC")
                            )
                        )
                    }
                    val critJob = async {
                        searchService.searchAcrossDatabasesWithStatus(
                            SearchFilters(
                                query = activeUserQuery,
                                specialtyTrack = SpecialtyTrack.CRITICAL_CARE,
                                enabledDatabases = setOf("PubMed", "Europe PMC")
                            )
                        )
                    }
                    val reviewJob = async {
                        searchService.searchAcrossDatabasesWithStatus(
                            SearchFilters(
                                query = activeUserQuery,
                                studyTypeFilter = StudyTypeFilter.META_ANALYSIS,
                                enabledDatabases = setOf("PubMed")
                            )
                        )
                    }
                    val guideJob = async {
                        searchService.searchAcrossDatabasesWithStatus(
                            SearchFilters(
                                query = activeUserQuery,
                                studyTypeFilter = StudyTypeFilter.GUIDELINE,
                                enabledDatabases = setOf("PubMed")
                            )
                        )
                    }

                    listOf(
                        latestJob.await(),
                        respJob.await(),
                        critJob.await(),
                        reviewJob.await(),
                        guideJob.await()
                    )
                }.let { outcomes ->
                    FiveOutcomes(outcomes[0], outcomes[1], outcomes[2], outcomes[3], outcomes[4])
                }

                val allOutcomes = listOf(latestOutcome, respOutcome, critOutcome, reviewOutcome, guideOutcome)
                val combinedOutcomes = listOf(latestOutcome, respOutcome, critOutcome)
                val combinedDistinctSourceCount = combinedOutcomes
                    .flatMap { o -> o.sourceStatuses.map { it.sourceName } }
                    .distinct()
                    .size

                val sectionQueriedMap = mapOf(
                    0 to latestOutcome.totalSourcesQueried,
                    1 to combinedDistinctSourceCount,
                    2 to respOutcome.totalSourcesQueried,
                    3 to critOutcome.totalSourcesQueried,
                    4 to combinedDistinctSourceCount,
                    5 to guideOutcome.totalSourcesQueried,
                    6 to reviewOutcome.totalSourcesQueried
                )
                val sectionOutcomesMap = mapOf(
                    0 to listOf(latestOutcome),
                    1 to combinedOutcomes,
                    2 to listOf(respOutcome),
                    3 to listOf(critOutcome),
                    4 to combinedOutcomes,
                    5 to listOf(guideOutcome),
                    6 to listOf(reviewOutcome)
                )
                val sectionFailedMap = sectionOutcomesMap.mapValues { (_, list) -> list.any { it.anySourceFailed } }
                val sectionReasonEnMap = sectionOutcomesMap.mapValues { (_, list) -> formatFailureReasons(list, isArabic = false) }
                val sectionReasonArMap = sectionOutcomesMap.mapValues { (_, list) -> formatFailureReasons(list, isArabic = true) }

                val allCombined = searchService.deduplicateAndMerge(
                    latestOutcome.articles + respOutcome.articles + critOutcome.articles
                )
                val everySourceFailed = allOutcomes.all { it.allSourcesFailed }
                val latestEmptyWithFailure = latestOutcome.articles.isEmpty() && latestOutcome.anySourceFailed
                val wholeFeedEmptyWithFailure = allCombined.isEmpty() &&
                    reviewOutcome.articles.isEmpty() &&
                    guideOutcome.articles.isEmpty() &&
                    allOutcomes.any { it.anySourceFailed }

                val widenAction: (() -> Unit)? = if (
                    effectiveWindowDays == 30 &&
                    latestOutcome.articles.isEmpty() &&
                    latestOutcome.allSourcesHealthy
                ) {
                    { refreshHomeFeeds(latestWindowDays = 90) }
                } else {
                    null
                }

                if (everySourceFailed || latestEmptyWithFailure || wholeFeedEmptyWithFailure) {
                    val cached = cachedArticleDao.observeCachedArticles().first().map {
                        it.toCachedResearchArticle()
                    }
                    val failedOutcomes = if (everySourceFailed || wholeFeedEmptyWithFailure) allOutcomes else listOf(latestOutcome)
                    val reasonsEn = formatFailureReasons(failedOutcomes, isArabic = false).ifBlank { "source error" }
                    val reasonsAr = formatFailureReasons(failedOutcomes, isArabic = true).ifBlank { "خطأ بالمصدر" }

                    if (cached.isNotEmpty()) {
                        val cachedLatest = if (latestOutcome.articles.isNotEmpty()) {
                            latestOutcome.articles.take(12)
                        } else {
                            cached.take(12)
                        }
                        val cachedRelevant = if (allCombined.isNotEmpty()) {
                            allCombined.sortedByDescending { it.citationCount }.take(10)
                        } else {
                            cached.sortedByDescending { it.citationCount }.take(10)
                        }
                        val cachedOa = if (allCombined.isNotEmpty()) {
                            allCombined.filter { it.openAccess }.take(10)
                        } else {
                            cached.filter { it.openAccess }.take(10)
                        }
                        _homeFeedState.value = UiState.Success(
                            HomeJournalFeed(
                                latestPublications = cachedLatest,
                                mostRelevant = cachedRelevant,
                                newRespiratory = respOutcome.articles.take(10),
                                newCriticalCare = critOutcome.articles.take(10),
                                openAccessList = cachedOa,
                                systematicReviews = reviewOutcome.articles.take(10),
                                clinicalGuidelinesPapers = guideOutcome.articles.take(10),
                                latestWindowDays = effectiveWindowDays,
                                latestSourcesQueried = latestOutcome.totalSourcesQueried,
                                sectionSourcesQueried = sectionQueriedMap,
                                sectionAnySourceFailed = sectionFailedMap,
                                sectionFailureReasonsEn = sectionReasonEnMap,
                                sectionFailureReasonsAr = sectionReasonArMap,
                                latestAllSourcesHealthy = false,
                                latestAnySourceFailed = latestOutcome.anySourceFailed,
                                latestAllSourcesFailed = latestOutcome.allSourcesFailed,
                                showingOfflineCacheFallback = true,
                                cacheNoticeEn = "Source error ($reasonsEn). Showing ${cachedLatest.size} cached articles.",
                                cacheNoticeAr = "تعذر الاتصال بالمصادر ($reasonsAr). يتم عرض ${cachedLatest.size} أبحاث محفوظة.",
                                onSearchLast90Days = null
                            )
                        )
                        return@launch
                    } else if (everySourceFailed) {
                        _homeFeedState.value = UiState.Error(
                            "Sources failed ($reasonsEn) and no offline cached articles are available. Tap Refresh to try again."
                        )
                        return@launch
                    }
                }

                _homeFeedState.value = UiState.Success(
                    HomeJournalFeed(
                        latestPublications = latestOutcome.articles.take(12),
                        mostRelevant = allCombined.sortedByDescending { it.citationCount }.take(10),
                        newRespiratory = respOutcome.articles.take(10),
                        newCriticalCare = critOutcome.articles.take(10),
                        openAccessList = allCombined.filter { it.openAccess }.take(10),
                        systematicReviews = reviewOutcome.articles.take(10),
                        clinicalGuidelinesPapers = guideOutcome.articles.take(10),
                        latestWindowDays = effectiveWindowDays,
                        latestSourcesQueried = latestOutcome.totalSourcesQueried,
                        sectionSourcesQueried = sectionQueriedMap,
                        sectionAnySourceFailed = sectionFailedMap,
                        sectionFailureReasonsEn = sectionReasonEnMap,
                        sectionFailureReasonsAr = sectionReasonArMap,
                        latestAllSourcesHealthy = latestOutcome.allSourcesHealthy,
                        latestAnySourceFailed = latestOutcome.anySourceFailed,
                        latestAllSourcesFailed = latestOutcome.allSourcesFailed,
                        showingOfflineCacheFallback = false,
                        cacheNoticeEn = "",
                        cacheNoticeAr = "",
                        onSearchLast90Days = widenAction
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load journal home feeds", e)
                val cached = cachedArticleDao.observeCachedArticles().first().map {
                    it.toCachedResearchArticle()
                }
                if (cached.isNotEmpty()) {
                    _homeFeedState.value = UiState.Success(
                        HomeJournalFeed(
                            latestPublications = cached.take(12),
                            openAccessList = cached.filter { it.openAccess }.take(10),
                            latestWindowDays = effectiveWindowDays,
                            latestSourcesQueried = 3,
                            latestAllSourcesHealthy = false,
                            latestAnySourceFailed = true,
                            latestAllSourcesFailed = true,
                            showingOfflineCacheFallback = true,
                            cacheNoticeEn = "Source error (network). Showing ${cached.take(12).size} cached articles.",
                            cacheNoticeAr = "تعذر الاتصال بالمصادر (الشبكة). يتم عرض ${cached.take(12).size} أبحاث محفوظة."
                        )
                    )
                } else {
                    _homeFeedState.value = UiState.Error(e.localizedMessage ?: "Unable to connect to academic databases.")
                }
            }
        }
    }

    fun updateFilters(transform: (SearchFilters) -> SearchFilters) {
        _searchFilters.update(transform)
    }

    fun searchByCategory(category: ScientificCategory) {
        val track = if (category.parentTrack == "CRITICAL_CARE") SpecialtyTrack.CRITICAL_CARE else SpecialtyTrack.RESPIRATORY_CARE
        _searchFilters.value = SearchFilters(
            query = category.searchQueryTerms.ifBlank { category.nameEn },
            specialtyTrack = track,
            sortOption = SortOption.NEWEST
        )
        executeSearch(resetPage = true)
    }

    fun executeSearch(resetPage: Boolean = true) {
        searchJob?.cancel()
        if (resetPage) _currentPage.value = 0
        val queryId = activeSearchQueryId.incrementAndGet()
        val filtersSnapshot = _searchFilters.value
        val hasAnyCriterion = filtersSnapshot.query.isNotBlank() ||
            filtersSnapshot.authorFilter.isNotBlank() ||
            filtersSnapshot.journalFilter.isNotBlank() ||
            filtersSnapshot.yearFilter.isNotBlank()
        if (!hasAnyCriterion) {
            _searchResultsState.value = UiState.Success(emptyList())
            return
        }
        val pageSnapshot = _currentPage.value
        _searchResultsState.value = UiState.Loading

        searchJob = viewModelScope.launch {
            val result = searchService.searchAcrossDatabases(filtersSnapshot, page = pageSnapshot)
            if (activeSearchQueryId.get() != queryId) return@launch
            val live = result.getOrNull()
            val offlineDeck = if (live.isNullOrEmpty()) {
                // OFFLINE-FIRST RESILIENCE + Tier-3 concept expansion: never render a white
                // "no matching sources" screen while an approved local deck matches the topic.
                runCatching {
                    com.example.domain.clinical.LocalClinicalVault.asResearchArticlesForTopic(
                        rawQuery = filtersSnapshot.query,
                        limit = 6
                    )
                }.getOrDefault(emptyList())
            } else {
                emptyList()
            }
            _searchResultsState.value = when {
                !live.isNullOrEmpty() -> UiState.Success(live)
                offlineDeck.isNotEmpty() -> UiState.Success(offlineDeck)
                result.isFailure -> UiState.Error(result.exceptionOrNull()?.localizedMessage ?: "Search failed")
                else -> UiState.Success(emptyList())
            }
        }
    }

    fun nextPage() {
        _currentPage.update { it + 1 }
        executeSearch(resetPage = false)
    }

    fun previousPage() {
        if (_currentPage.value > 0) {
            _currentPage.update { it - 1 }
            executeSearch(resetPage = false)
        }
    }

    fun openArticleDetail(article: ResearchArticle) {
        _selectedArticle.value = article
        _paperAiState.value = null
        _paperDiscussionMessages.value = emptyList()
        _paperDiscussionLoading.value = false
        _paperDiscussionError.value = null
        _savedDiscussionStatus.value = null
        _pdfDownloadStatus.value = null
        viewModelScope.launch {
            // Track reading history in Firestore & cache locally
            firestoreRepo.saveOrUpdateLibraryItem(
                userId = currentUserId,
                article = article,
                markOpened = true
            )
            cachedArticleDao.upsertAll(listOf(CachedArticleEntity.fromArticle(article)))

            // Enrich with Unpaywall if DOI exists and legal PDF not yet resolved
            if (article.doi.isNotBlank() && article.pdfUrl.isBlank()) {
                val email = preferencesManager.preferencesFlow.first().unpaywallEmail
                val enriched = searchService.enrichArticleWithUnpaywall(article, email)
                if (_selectedArticle.value?.articleKey == article.articleKey) {
                    _selectedArticle.value = enriched
                }
            }
        }
    }

    fun analyzeSelectedArticleWithAi(isArabic: Boolean) {
        val article = _selectedArticle.value ?: return
        if (_paperAiState.value is UiState.Loading) return
        viewModelScope.launch {
            _paperAiState.value = UiState.Loading
            try {
                val result = geminiAssistant.analyzeResearchPaper(article, isArabic)
                _paperAiState.value = result.fold(
                    onSuccess = { UiState.Success(it) },
                    onFailure = { err -> UiState.Error(ClinicalErrorMapper.mapAiError(err, isArabic)) }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _paperAiState.value = UiState.Error(ClinicalErrorMapper.mapAiError(e, isArabic))
            } finally {
                if (_paperAiState.value is UiState.Loading) {
                    _paperAiState.value = UiState.Error(
                        if (isArabic) "انتهت مهلة التحليل؛ يرجى المحاولة مرة أخرى."
                        else "Analysis request concluded; please try again."
                    )
                }
            }
        }
    }

    fun sendPaperDiscussionQuestion(rawQuestion: String, isArabic: Boolean) {
        val question = rawQuestion.trim()
        val article = _selectedArticle.value ?: return
        if (question.isBlank() || _paperDiscussionLoading.value) return

        val effectiveArabic = isArabic || question.any { it in '\u0600'..'\u06FF' || it in '\u0750'..'\u077F' }
        val priorHistory = _paperDiscussionMessages.value
        val updatedWithUser = priorHistory + PaperDiscussionMessage(role = "user", text = question)
        _paperDiscussionMessages.value = updatedWithUser
        _paperDiscussionError.value = null
        _savedDiscussionStatus.value = null
        _paperDiscussionLoading.value = true

        viewModelScope.launch {
            try {
                val result = geminiAssistant.discussResearchPaper(
                    article = article,
                    history = priorHistory,
                    userQuestion = question,
                    isArabic = effectiveArabic
                )
                result.fold(
                    onSuccess = { answer ->
                        _paperDiscussionMessages.value = _paperDiscussionMessages.value +
                            PaperDiscussionMessage(role = "model", text = answer)
                    },
                    onFailure = { err ->
                        _paperDiscussionError.value = ClinicalErrorMapper.mapAiError(err, effectiveArabic)
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _paperDiscussionError.value = ClinicalErrorMapper.mapAiError(e, effectiveArabic)
            } finally {
                _paperDiscussionLoading.value = false
            }
        }
    }

    fun saveAiInsightsAndDiscussionToLibrary(existingNotes: String, isArabic: Boolean) {
        val article = _selectedArticle.value ?: return
        val aiSummary = (_paperAiState.value as? UiState.Success)?.data
        val discussion = _paperDiscussionMessages.value
        if (aiSummary == null && discussion.isEmpty()) return

        val sb = StringBuilder()
        if (existingNotes.isNotBlank()) {
            sb.appendLine(existingNotes.trim())
            sb.appendLine()
            sb.appendLine("────────────────────")
        }
        if (aiSummary != null) {
            sb.appendLine(if (isArabic) "[ملخص Gemini العلمي - 10 نقاط]" else "[Gemini 10-Point Summary]")
            if (aiSummary.researchObjective.isNotBlank()) sb.appendLine("• Objective: ${aiSummary.researchObjective}")
            if (aiSummary.mainFindings.isNotBlank()) sb.appendLine("• Findings: ${aiSummary.mainFindings}")
            if (aiSummary.clinicalImplications.isNotBlank()) sb.appendLine("• Clinical Implications: ${aiSummary.clinicalImplications}")
            if (aiSummary.conclusions.isNotBlank()) sb.appendLine("• Conclusions: ${aiSummary.conclusions}")
            sb.appendLine()
        }
        if (discussion.isNotEmpty()) {
            sb.appendLine(if (isArabic) "[مناقشة الدراسة مع Gemini]" else "[Gemini Study Discussion]")
            discussion.forEach { msg ->
                val prefix = if (msg.role == "user") {
                    if (isArabic) "سؤال:" else "Q:"
                } else {
                    if (isArabic) "Gemini:" else "Gemini:"
                }
                sb.appendLine("$prefix ${msg.text}")
            }
        }
        val mergedNotes = sb.toString().trim().take(3900)

        viewModelScope.launch {
            val res = firestoreRepo.saveOrUpdateLibraryItem(
                userId = currentUserId,
                article = article,
                saved = true,
                personalNotes = mergedNotes
            )
            _savedDiscussionStatus.value = res.fold(
                onSuccess = {
                    if (isArabic) "تم حفظ الدراسة والمناقشة في مكتبتك وملاحظاتك بنجاح."
                    else "Study & Gemini discussion saved to your library notes."
                },
                onFailure = { err ->
                    err.localizedMessage ?: "Save failed"
                }
            )
        }
    }

    fun downloadLegalPdfForSelectedArticle() {
        val article = _selectedArticle.value ?: return
        if (article.pdfUrl.isBlank()) {
            _pdfDownloadStatus.value = "No verified legal PDF available for this publication."
            return
        }
        viewModelScope.launch {
            _pdfDownloadStatus.value = "Downloading legal PDF..."
            val result = pdfService.downloadLegalPdf(article.articleKey, article.pdfUrl)
            result.fold(
                onSuccess = { localPath ->
                    cachedArticleDao.upsertAll(listOf(CachedArticleEntity.fromArticle(article, localPath)))
                    firestoreRepo.saveOrUpdateLibraryItem(
                        userId = currentUserId,
                        article = article,
                        saved = true,
                        localPdfPath = localPath
                    )
                    _pdfDownloadStatus.value = "Downloaded to device PDF library."
                },
                onFailure = { err ->
                    _pdfDownloadStatus.value = "Download failed: ${err.localizedMessage}"
                }
            )
        }
    }

    fun openLocalPdf(path: String) {
        pdfService.openLocalPdf(path).onFailure { err ->
            _pdfDownloadStatus.value = err.localizedMessage
        }
    }

    fun getGoogleScholarUrl(query: String): String = searchService.buildGoogleScholarSearchUrl(query)

    fun importGoogleScholarEmailAlert(rawEmailText: String) {
        viewModelScope.launch {
            val parsed = searchService.parseGoogleScholarAlertEmail(rawEmailText)
            if (parsed.isEmpty()) {
                _importedScholarMessage.value = "No citations detected in the pasted alert email."
            } else {
                searchJob?.cancel()
                activeSearchQueryId.incrementAndGet()
                _searchResultsState.value = UiState.Success(parsed)
                _importedScholarMessage.value = "Imported ${parsed.size} citations from Google Scholar Alert."
            }
        }
    }

    fun clearScholarImportMessage() {
        _importedScholarMessage.value = null
    }

    private fun <T> unwrapFirestoreError(error: Throwable, fallback: T): UiState<T> {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        Log.w(TAG, "Firestore stream warning: ${firestoreError?.message ?: error.message}")
        return UiState.Success(fallback)
    }
}

private data class FiveOutcomes(
    val latest: MultiDatabaseSearchOutcome,
    val resp: MultiDatabaseSearchOutcome,
    val crit: MultiDatabaseSearchOutcome,
    val review: MultiDatabaseSearchOutcome,
    val guide: MultiDatabaseSearchOutcome
)
