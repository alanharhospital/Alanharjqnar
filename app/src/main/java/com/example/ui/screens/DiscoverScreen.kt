package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.example.core.i18n.HardenCacheStrings
import com.example.core.i18n.LocalAppStrings
import com.example.core.i18n.ReferenceClinicalStringsProvider
import com.example.core.search.ClinicalZeroNoiseSearchEngine
import com.example.core.search.DiscoverResultTab
import com.example.core.search.ZeroNoiseDiscoverSnapshot
import com.example.data.local.JournalDatabase
import com.example.data.remote.EvidenceBadgeType
import com.example.data.remote.MultiDatabaseSearchService
import com.example.data.repository.ClinicalInlineAiService
import com.example.data.repository.ClinicalKnowledgeRepository
import com.example.data.repository.InlineAiActionMode
import com.example.data.repository.InlineAiResponse
import com.example.data.repository.InlineAiTarget
import com.example.data.repository.NursingCarePlanRepository
import com.example.data.repository.RespiratoryKnowledgeRepository
import com.example.data.repository.RespiratoryVaultRepository
import com.example.domain.calculators.UnifiedCalculatorItem
import com.example.domain.model.ClinicalCategoryTag
import com.example.domain.model.ClinicalFacetFilter
import com.example.domain.model.ClinicalKnowledgePearl
import com.example.domain.model.ClinicalKnowledgeScope
import com.example.domain.model.ClinicalSpecialtyFacet
import com.example.domain.model.FacetedClinicalSearchResult
import com.example.domain.model.LibraryItem
import com.example.domain.model.ResearchArticle
import com.example.domain.model.RespiratoryCapsule
import com.example.domain.model.SearchFilters
import com.example.domain.model.SortOption
import com.example.domain.model.StudyTypeFilter
import com.example.domain.model.TimeFilter
import com.example.domain.model.UiState
import com.example.domain.nursing.NursingCarePlan
import com.example.ui.components.ClinicalFacetedFilterPanel
import com.example.ui.components.ClinicalKnowledgePearlCard
import com.example.ui.components.ClinicalPinnedSearchBar
import com.example.ui.components.CopyrightFooter
import com.example.ui.components.DiscoverCalculatorCard
import com.example.ui.components.DiscoverNursingPlanCard
import com.example.ui.components.InlineAiAssistantBottomSheet
import com.example.ui.components.NoExtractImeContainer
import com.example.ui.components.ResearchArticleCard
import com.example.ui.components.RespiratoryCapsuleCard
import com.example.ui.components.ShimmerClinicalCardSkeleton
import com.example.ui.components.StatusPill
import com.example.ui.components.bringIntoViewOnFocus
import com.example.ui.components.consumeAncestorWindowInsets
import com.example.ui.components.noExtractKeyboardOptions
import com.example.ui.components.openExternalUrl
import com.example.ui.components.shareArticleText
import com.example.ui.theme.HospitalIndigo
import com.example.ui.theme.HospitalIndigoBg
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class DiscoverSubTopicFilter(
    val labelEn: String,
    val labelAr: String
) {
    ALL_EVIDENCE("All Evidence", "الكل"),
    LATEST_GUIDELINES("Latest Guidelines", "أحدث الإرشادات"),
    TREATMENT_DOSING("Treatment & Dosing", "أنماط المعالجة والجرعات"),
    ACUTE_ICU("Acute & ICU", "الطوارئ والعناية المركزة"),
    TRIALS_REVIEWS("Trials & Reviews", "التجارب والمراجعات المنهجية"),
    BOOKS_GLOBAL_REVIEWS("Books & Global Reviews", "الكتب والمراجعات العالمية")
}

private fun matchesSubTopicFilter(article: ResearchArticle, subTopic: DiscoverSubTopicFilter): Boolean {
    if (subTopic == DiscoverSubTopicFilter.ALL_EVIDENCE) return true
    val text = "${article.title} ${article.abstractText} ${article.publicationType} ${article.journal} ${article.keywords.joinToString(" ")}".lowercase()
    return when (subTopic) {
        DiscoverSubTopicFilter.ALL_EVIDENCE -> true
        DiscoverSubTopicFilter.LATEST_GUIDELINES ->
            text.contains("guideline") || text.contains("consensus") || text.contains("practice") ||
                text.contains("recommendation") || text.contains("protocol")
        DiscoverSubTopicFilter.TREATMENT_DOSING ->
            text.contains("treatment") || text.contains("therapy") || text.contains("dosing") ||
                text.contains("dose") || text.contains("regimen") || text.contains("management") ||
                text.contains("infusion") || text.contains("pharmac")
        DiscoverSubTopicFilter.ACUTE_ICU ->
            text.contains("icu") || text.contains("intensive care") || text.contains("critical care") ||
                text.contains("acute") || text.contains("emergency") || text.contains("ventilation") ||
                text.contains("shock") || text.contains("resuscitation")
        DiscoverSubTopicFilter.TRIALS_REVIEWS ->
            text.contains("trial") || text.contains("randomized") || text.contains("randomised") ||
                text.contains("systematic review") || text.contains("meta-analysis") || text.contains("cohort")
        DiscoverSubTopicFilter.BOOKS_GLOBAL_REVIEWS ->
            text.contains("book") || text.contains("bookshelf") || text.contains("statpearls") ||
                text.contains("chapter") || text.contains("systematic review") || text.contains("review") ||
                text.contains("monograph") || article.openAccess || article.fullTextAvailable || article.pdfUrl.isNotBlank()
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun DiscoverScreen(
    filters: SearchFilters,
    resultsState: UiState<List<ResearchArticle>>,
    currentPage: Int,
    libraryItems: List<LibraryItem>,
    scholarImportMessage: String?,
    onUpdateFilters: ((SearchFilters) -> SearchFilters) -> Unit,
    onSearch: () -> Unit,
    onNextPage: () -> Unit,
    onPreviousPage: () -> Unit,
    onOpenArticle: (ResearchArticle) -> Unit,
    onToggleBookmark: (ResearchArticle, LibraryItem?) -> Unit,
    onBuildGoogleScholarUrl: (String) -> String,
    onImportScholarAlert: (String) -> Unit,
    onClearScholarMsg: () -> Unit,
    inlineAiService: ClinicalInlineAiService? = null
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val authorBringRequester = remember { BringIntoViewRequester() }
    val journalBringRequester = remember { BringIntoViewRequester() }
    val yearBringRequester = remember { BringIntoViewRequester() }
    val scholarBringRequester = remember { BringIntoViewRequester() }

    val bookmarkedMap = remember(libraryItems) {
        buildMap {
            for (item in libraryItems) {
                put(item.articleKey, item)
                if (item.doi.isNotBlank()) {
                    put("doi:${MultiDatabaseSearchService.normalizeDoi(item.doi)}", item)
                }
                if (item.pmid.isNotBlank()) {
                    put("pmid:${item.pmid.trim()}", item)
                }
            }
        }
    }

    var showAdvancedFilters by remember { mutableStateOf(false) }
    var showScholarImportDialog by remember { mutableStateOf(false) }
    var scholarEmailDraft by remember { mutableStateOf("") }
    var showMedicalUpdates by rememberSaveable { mutableStateOf(false) }
    var selectedSubTopicName by rememberSaveable { mutableStateOf(DiscoverSubTopicFilter.ALL_EVIDENCE.name) }
    val selectedSubTopic = DiscoverSubTopicFilter.entries.firstOrNull { it.name == selectedSubTopicName }
        ?: DiscoverSubTopicFilter.ALL_EVIDENCE

    var selectedTabName by rememberSaveable { mutableStateOf(DiscoverResultTab.RESEARCH_PUBMED.name) }
    val selectedTab = DiscoverResultTab.entries.firstOrNull { it.name == selectedTabName }
        ?: DiscoverResultTab.RESEARCH_PUBMED

    val clinicalKnowledgeRepo = remember(context) {
        ClinicalKnowledgeRepository.getInstance(context.applicationContext)
    }
    val respiratoryRepo = remember(context) {
        RespiratoryKnowledgeRepository.getInstance(context.applicationContext)
    }
    val nursingRepo = remember(context) {
        NursingCarePlanRepository.getInstance(context.applicationContext)
    }
    val resolvedAiService = remember(context, inlineAiService) {
        inlineAiService ?: ClinicalInlineAiService(context.applicationContext)
    }

    var clinicalKnowledgeScopeName by rememberSaveable {
        mutableStateOf(ClinicalKnowledgeScope.ALL.name)
    }
    var clinicalCategoryName by rememberSaveable { mutableStateOf<String?>(null) }
    var clinicalSpecialtyName by rememberSaveable {
        mutableStateOf(ClinicalSpecialtyFacet.ALL.name)
    }
    var clinicalRedFlagsOnly by rememberSaveable { mutableStateOf(false) }

    val clinicalKnowledgeScope = ClinicalKnowledgeScope.entries
        .firstOrNull { it.name == clinicalKnowledgeScopeName }
        ?: ClinicalKnowledgeScope.ALL
    val clinicalCategoryFilter = clinicalCategoryName?.let { name ->
        ClinicalCategoryTag.entries.firstOrNull { it.name == name }
    }
    val clinicalSpecialtyFacet = ClinicalSpecialtyFacet.entries
        .firstOrNull { it.name == clinicalSpecialtyName }
        ?: ClinicalSpecialtyFacet.ALL
    val clinicalFacetFilter = ClinicalFacetFilter(
        scope = clinicalKnowledgeScope,
        categoryTag = clinicalCategoryFilter,
        specialty = clinicalSpecialtyFacet,
        hasRedFlagsOnly = clinicalRedFlagsOnly
    )

    val refClinicalStrings = remember(strings.isArabic) {
        ReferenceClinicalStringsProvider.get(strings.isArabic)
    }

    var allNursingPlans by remember { mutableStateOf<List<NursingCarePlan>>(emptyList()) }
    var allClinicalPearls by remember { mutableStateOf<List<ClinicalKnowledgePearl>>(emptyList()) }
    var allRespiratoryCapsules by remember { mutableStateOf<List<RespiratoryCapsule>>(emptyList()) }
    var allCalculators by remember { mutableStateOf<List<UnifiedCalculatorItem>>(emptyList()) }
    var cachedRoomArticles by remember { mutableStateOf<List<ResearchArticle>>(emptyList()) }

    var facetedClinicalResult by remember {
        mutableStateOf(FacetedClinicalSearchResult())
    }
    var zeroNoiseSnapshot by remember {
        mutableStateOf(ZeroNoiseDiscoverSnapshot())
    }
    var trieTopicSuggestions by remember {
        mutableStateOf<List<String>>(emptyList())
    }

    // EXTENDED CLINICAL VAULTS: matched Mandell (antimicrobial protocol) + CURRENT CMDT
    // (rapid diagnostic essentials) capsules for the current query topic. Parsing/searching is
    // confined to Dispatchers.IO inside the singleton loader and cached in memory afterwards.
    val vaultLoader = remember(context) {
        com.example.core.storage.ExtendedVaultLoader.getInstance(context.applicationContext)
    }
    var matchedVaultCapsules by remember {
        mutableStateOf<com.example.core.storage.ExtendedVaultLoader.TopicCapsules?>(null)
    }
    androidx.compose.runtime.LaunchedEffect(filters.query, vaultLoader) {
        val q = filters.query.trim()
        matchedVaultCapsules = if (q.length >= 2) {
            withContext(Dispatchers.IO) { vaultLoader.capsulesForTopic(q) }
        } else {
            null
        }
    }

    var aiSheetTarget by remember { mutableStateOf<InlineAiTarget?>(null) }
    var aiSheetMode by remember { mutableStateOf(InlineAiActionMode.SIMPLIFY) }
    var aiSheetLoading by remember { mutableStateOf(false) }
    var aiSheetResponse by remember { mutableStateOf<InlineAiResponse?>(null) }
    var aiJob by remember { mutableStateOf<Job?>(null) }

    fun launchInlineAi(target: InlineAiTarget, mode: InlineAiActionMode) {
        aiJob?.cancel()
        aiSheetTarget = target
        aiSheetMode = mode
        aiSheetLoading = true
        aiSheetResponse = null
        aiJob = scope.launch {
            val response = runCatching {
                resolvedAiService.runAction(
                    target = target,
                    mode = mode,
                    isArabic = strings.isArabic
                )
            }.getOrElse {
                ClinicalInlineAiService.buildLevel4OfflineResponse(
                    target = target,
                    mode = mode,
                    isArabic = strings.isArabic
                )
            }
            aiSheetResponse = response
            aiSheetLoading = false
        }
    }

    // True Lazy / On-Demand Loading: never parse heavy textbook JSONs until user opens their tab or enters a query
    val hasActiveQuery = filters.query.trim().length >= 2

    LaunchedEffect(context, selectedTab, hasActiveQuery) {
        if ((selectedTab == DiscoverResultTab.NURSING_BRUNNER || hasActiveQuery) && allNursingPlans.isEmpty()) {
            launch { allNursingPlans = runCatching { nursingRepo.getAllPlans() }.getOrDefault(emptyList()) }
        }
        if ((selectedTab == DiscoverResultTab.CALCULATORS || hasActiveQuery) && allCalculators.isEmpty()) {
            launch { allCalculators = runCatching { RespiratoryVaultRepository.loadUnifiedCatalog(context.applicationContext) }.getOrDefault(emptyList()) }
        }
        if (selectedTab == DiscoverResultTab.REFERENCES_HARRISON_DAVIDSON || hasActiveQuery) {
            if (allClinicalPearls.isEmpty()) {
                launch { allClinicalPearls = runCatching { clinicalKnowledgeRepo.getAllClinicalPearls() }.getOrDefault(emptyList()) }
            }
            if (allRespiratoryCapsules.isEmpty()) {
                launch { allRespiratoryCapsules = runCatching { respiratoryRepo.getAllUnifiedKnowledgeCapsules() }.getOrDefault(emptyList()) }
            }
        }
    }

    // Observe Room cached studies cleanly in case of offline fallback or local cached search
    LaunchedEffect(context) {
        runCatching {
            JournalDatabase.getInstance(context.applicationContext)
                .cachedArticleDao()
                .observeCachedArticles()
                .catch { emit(emptyList()) }
                .collect { entities ->
                    cachedRoomArticles = withContext(Dispatchers.Default) {
                        entities.map { HardenCacheStrings.toCachedResearchArticle(it) }
                    }
                }
        }
    }

    var lastSearchKey by remember { mutableStateOf("") }

    // Recompute Zero-Noise search snapshot & Trie suggestions strictly on Dispatchers.Default
    LaunchedEffect(
        filters.query,
        resultsState,
        selectedTab,
        clinicalKnowledgeScopeName,
        clinicalCategoryName,
        clinicalSpecialtyName,
        clinicalRedFlagsOnly,
        allNursingPlans,
        allClinicalPearls,
        allRespiratoryCapsules,
        allCalculators,
        cachedRoomArticles
    ) {
        val q = filters.query.trim()
        val currentSearchKey = "$q|${clinicalFacetFilter.scope.name}|${clinicalFacetFilter.categoryTag?.name}|${clinicalFacetFilter.specialty.name}|${clinicalFacetFilter.hasRedFlagsOnly}"
        if (currentSearchKey != lastSearchKey) {
            lastSearchKey = currentSearchKey
            zeroNoiseSnapshot = ZeroNoiseDiscoverSnapshot(query = q)
            facetedClinicalResult = FacetedClinicalSearchResult()
            trieTopicSuggestions = emptyList()
            if (q.isNotEmpty()) {
                kotlinx.coroutines.delay(90L)
            }
        }
        val liveArticles = (resultsState as? UiState.Success)?.data.orEmpty()
        val combinedResearchPool = liveArticles

        zeroNoiseSnapshot = ClinicalZeroNoiseSearchEngine.searchDiscoverTabs(
            query = q,
            nursingPlans = allNursingPlans,
            clinicalPearls = allClinicalPearls,
            respiratoryCapsules = allRespiratoryCapsules,
            researchArticles = combinedResearchPool,
            calculators = allCalculators,
            clinicalFacets = clinicalFacetFilter
        )

        if (selectedTab == DiscoverResultTab.REFERENCES_HARRISON_DAVIDSON && allClinicalPearls.isNotEmpty()) {
            facetedClinicalResult = clinicalKnowledgeRepo.searchPearlsFaceted(
                query = q,
                facets = clinicalFacetFilter,
                limit = 8
            )
        }

        trieTopicSuggestions = if (q.length >= 2 && (allClinicalPearls.isNotEmpty() || allRespiratoryCapsules.isNotEmpty())) {
            withContext(Dispatchers.Default) {
                (clinicalKnowledgeRepo.suggestTopics(q, limit = 4) + respiratoryRepo.suggestTopics(q, limit = 6))
                    .distinct()
                    .take(8)
            }
        } else {
            emptyList()
        }
    }

    BackHandler(enabled = showMedicalUpdates) {
        showMedicalUpdates = false
    }

    if (showMedicalUpdates) {
        MedicalUpdatesScreen(onBack = { showMedicalUpdates = false })
        return
    }

    val allDatabases = listOf("PubMed", "Europe PMC", "OpenAlex", "Semantic Scholar", "Crossref", "DOAJ")

    NoExtractImeContainer {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .consumeAncestorWindowInsets()
                .imePadding()
        ) {
            ClinicalPinnedSearchBar(
                query = filters.query,
                onQueryChange = { q -> onUpdateFilters { it.copy(query = q) } },
                label = strings.searchPlaceholder,
                onSearch = onSearch,
                onClear = { onUpdateFilters { it.copy(query = "") } },
                inputTestTag = "discover_search_input",
                submitTestTag = "discover_search_submit",
                clearContentDescription = if (strings.isArabic) "مسح" else "Clear"
            )

            // 4 Clear Categorized Discover Tabs pinned right below the search bar
            val selectedTabIndex = DiscoverResultTab.entries.indexOf(selectedTab).coerceAtLeast(0)
            ScrollableTabRow(
                selectedTabIndex = selectedTabIndex,
                edgePadding = 12.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("discover_tabs_row")
            ) {
                DiscoverResultTab.entries.forEach { tab ->
                    val count = zeroNoiseSnapshot.countForTab(tab)
                    val baseLabel = when (tab) {
                        DiscoverResultTab.NURSING_BRUNNER -> refClinicalStrings.discoverTabNursing
                        DiscoverResultTab.REFERENCES_HARRISON_DAVIDSON -> refClinicalStrings.discoverTabReferences
                        DiscoverResultTab.RESEARCH_PUBMED -> refClinicalStrings.discoverTabResearch
                        DiscoverResultTab.CALCULATORS -> refClinicalStrings.discoverTabCalculators
                    }
                    Tab(
                        selected = selectedTab == tab,
                        onClick = { selectedTabName = tab.name },
                        text = {
                            Text(
                                text = "$baseLabel ($count)",
                                maxLines = 1,
                                fontWeight = if (selectedTab == tab) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("discover_tab_${tab.name}")
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (trieTopicSuggestions.isNotEmpty()) {
                    item(key = "discover_trie_suggestions", contentType = "trie_suggestions") {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.testTag("discover_trie_suggestions_row")
                        ) {
                            items(trieTopicSuggestions, key = { "trie_sug_$it" }) { suggestion ->
                                FilterChip(
                                    selected = filters.query.equals(suggestion, ignoreCase = true),
                                    onClick = {
                                        onUpdateFilters { it.copy(query = suggestion) }
                                        onSearch()
                                    },
                                    label = { Text(suggestion) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                )
                            }
                        }
                    }
                }

                item(key = "discover_search_header", contentType = "search_header") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onSearch,
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("discover_run_search_button")
                            ) {
                                Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (strings.isArabic) "بحث علمي" else "Search")
                            }
                            OutlinedButton(
                                onClick = { showAdvancedFilters = !showAdvancedFilters },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("discover_toggle_filters_button")
                            ) {
                                Icon(Icons.Filled.FilterList, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (strings.isArabic) "الفلاتر" else "Filters")
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { openExternalUrl(context, onBuildGoogleScholarUrl(filters.query)) },
                                modifier = Modifier.weight(1f).testTag("google_scholar_external_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Google Scholar", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { showScholarImportDialog = true },
                                modifier = Modifier.weight(1f).testTag("google_scholar_import_button")
                            ) {
                                Icon(Icons.Filled.Email, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (strings.isArabic) "استيراد تنبيه" else "Import Alert", maxLines = 1)
                            }
                        }

                        OutlinedButton(
                            onClick = { showMedicalUpdates = true },
                            modifier = Modifier.fillMaxWidth().testTag("open_medical_updates_button")
                        ) {
                            Icon(Icons.Filled.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (strings.isArabic) "التحديثات الطبية ومتابعة الإرشادات" else "Medical Updates & Followed Feeds",
                                maxLines = 1
                            )
                        }

                        if (scholarImportMessage != null) {
                            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(scholarImportMessage, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                    TextButton(onClick = onClearScholarMsg) { Text("OK") }
                                }
                            }
                        }
                    }
                }

                if (showAdvancedFilters) {
                    item(key = "discover_advanced_filters", contentType = "advanced_filters") {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = if (strings.isArabic) "فلاتر البحث المتقدم" else "Advanced Discovery Filters",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = filters.authorFilter,
                                        onValueChange = { v -> onUpdateFilters { it.copy(authorFilter = v) } },
                                        label = { Text(if (strings.isArabic) "المؤلف" else "Author") },
                                        textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                                        singleLine = true,
                                        keyboardOptions = noExtractKeyboardOptions(imeAction = ImeAction.Next),
                                        keyboardActions = KeyboardActions(
                                            onNext = { focusManager.moveFocus(FocusDirection.Next) }
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .bringIntoViewOnFocus(authorBringRequester, scope)
                                    )
                                    OutlinedTextField(
                                        value = filters.journalFilter,
                                        onValueChange = { v -> onUpdateFilters { it.copy(journalFilter = v) } },
                                        label = { Text(if (strings.isArabic) "المجلة" else "Journal") },
                                        textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                                        singleLine = true,
                                        keyboardOptions = noExtractKeyboardOptions(imeAction = ImeAction.Next),
                                        keyboardActions = KeyboardActions(
                                            onNext = { focusManager.moveFocus(FocusDirection.Next) }
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .bringIntoViewOnFocus(journalBringRequester, scope)
                                    )
                                }
                                OutlinedTextField(
                                    value = filters.yearFilter,
                                    onValueChange = { v -> onUpdateFilters { it.copy(yearFilter = v) } },
                                    label = { Text(if (strings.isArabic) "سنة النشر (مثلاً 2025)" else "Publication Year (e.g. 2025)") },
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                                    singleLine = true,
                                    keyboardOptions = noExtractKeyboardOptions(
                                        keyboardType = KeyboardType.Number,
                                        imeAction = ImeAction.Done
                                    ),
                                    keyboardActions = KeyboardActions(
                                        onDone = { focusManager.clearFocus() }
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .bringIntoViewOnFocus(yearBringRequester, scope)
                                )

                                Text(if (strings.isArabic) "النطاق الزمني" else "Publication Window", style = MaterialTheme.typography.labelLarge)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    TimeFilter.entries.forEach { tf ->
                                        FilterChip(
                                            selected = filters.timeFilter == tf,
                                            onClick = { onUpdateFilters { it.copy(timeFilter = tf) } },
                                            label = { Text(if (strings.isArabic) tf.labelAr else tf.labelEn) }
                                        )
                                    }
                                }

                                Text(if (strings.isArabic) "نوع الدراسة" else "Study Type", style = MaterialTheme.typography.labelLarge)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    StudyTypeFilter.entries.forEach { st ->
                                        FilterChip(
                                            selected = filters.studyTypeFilter == st,
                                            onClick = { onUpdateFilters { it.copy(studyTypeFilter = st) } },
                                            label = { Text(if (strings.isArabic) st.labelAr else st.labelEn) }
                                        )
                                    }
                                }

                                Text(if (strings.isArabic) "قواعد البيانات الأكاديمية" else "Connected Databases", style = MaterialTheme.typography.labelLarge)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    allDatabases.forEach { dbName ->
                                        val active = dbName in filters.enabledDatabases
                                        FilterChip(
                                            selected = active,
                                            onClick = {
                                                onUpdateFilters {
                                                    val next = it.enabledDatabases.toMutableSet()
                                                    if (active && next.size > 1) next.remove(dbName) else next.add(dbName)
                                                    it.copy(enabledDatabases = next)
                                                }
                                            },
                                            label = { Text(dbName) }
                                        )
                                    }
                                }

                                Button(
                                    onClick = {
                                        showAdvancedFilters = false
                                        onSearch()
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(if (strings.isArabic) "تطبيق الفلاتر والبحث" else "Apply Filters & Search")
                                }
                            }
                        }
                    }
                }

                if (filters.query.trim().isNotBlank()) {
                    item(key = "discover_zero_noise_badge", contentType = "zero_noise_badge") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("discover_zero_noise_badge"),
                            horizontalArrangement = Arrangement.Start
                        ) {
                            StatusPill(
                                text = refClinicalStrings.zeroNoiseActiveBadge,
                                containerColor = HospitalIndigoBg,
                                contentColor = HospitalIndigo,
                                icon = Icons.Filled.Verified
                            )
                        }
                    }
                }

                when (selectedTab) {
                    DiscoverResultTab.NURSING_BRUNNER -> {
                        val plans = zeroNoiseSnapshot.nursingPlans
                        if (plans.isEmpty()) {
                            item(key = "discover_nursing_empty", contentType = "nursing_empty") {
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("discover_nursing_empty_hint")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        val activeQuery = filters.query.trim()
                                        Text(
                                            text = if (activeQuery.isNotBlank()) {
                                                if (strings.isArabic) {
                                                    "لم يتم العثور على خطط تمريضية مطابقة لـ \"$activeQuery\" ضمن نطاق (${clinicalFacetFilter.scope.name})."
                                                } else {
                                                    "No Brunner nursing care plans matched \"$activeQuery\" in scope (${clinicalFacetFilter.scope.name})."
                                                }
                                            } else {
                                                refClinicalStrings.noNursingPlanFoundHint
                                            },
                                            style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content)
                                        )
                                        Button(
                                            onClick = { selectedTabName = DiscoverResultTab.RESEARCH_PUBMED.name },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .minimumInteractiveComponentSize()
                                                .testTag("discover_switch_to_pubmed_for_nursing_btn")
                                        ) {
                                            Text(refClinicalStrings.discoverTabResearch)
                                        }
                                    }
                                }
                            }
                        } else {
                            items(
                                items = plans,
                                key = { "disc_ncp_${it.id}" },
                                contentType = { "discover_nursing_plan_card" }
                            ) { plan ->
                                DiscoverNursingPlanCard(
                                    plan = plan,
                                    isArabic = strings.isArabic,
                                    onExplainWithAi = {
                                        launchInlineAi(
                                            target = InlineAiTarget.fromNursingPlan(plan),
                                            mode = InlineAiActionMode.SIMPLIFY
                                        )
                                    }
                                )
                            }
                        }
                    }

                    DiscoverResultTab.REFERENCES_HARRISON_DAVIDSON -> {
                        item(key = "discover_clinical_vault_header", contentType = "clinical_vault_header") {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "${refClinicalStrings.harrisonSectionHeader} (${zeroNoiseSnapshot.referencesTotalCount})",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.testTag("discover_clinical_vault_header")
                                )
                                ClinicalFacetedFilterPanel(
                                    facets = clinicalFacetFilter,
                                    searchResult = facetedClinicalResult,
                                    isArabic = strings.isArabic,
                                    onUpdateFacets = { next ->
                                        clinicalKnowledgeScopeName = next.scope.name
                                        clinicalCategoryName = next.categoryTag?.name
                                        clinicalSpecialtyName = next.specialty.name
                                        clinicalRedFlagsOnly = next.hasRedFlagsOnly
                                    },
                                    testTagPrefix = "discover_clinical_scope"
                                )
                            }
                        }

                        if (zeroNoiseSnapshot.referencePearls.isNotEmpty()) {
                            items(
                                items = zeroNoiseSnapshot.referencePearls,
                                key = { "ckv_disc_${it.id}" },
                                contentType = { "clinical_knowledge_card" }
                            ) { pearl ->
                                ClinicalKnowledgePearlCard(
                                    pearl = pearl,
                                    isArabic = strings.isArabic,
                                    onOpenAsArticle = onOpenArticle,
                                    onExplainWithAi = {
                                        launchInlineAi(
                                            target = InlineAiTarget.fromPearl(pearl),
                                            mode = InlineAiActionMode.SIMPLIFY
                                        )
                                    }
                                )
                            }
                        }

                        // EXTENDED CLINICAL VAULTS — two distinct sections: CURRENT CMDT (rapid diagnosis) and
                        // Mandell (antimicrobial protocol + stewardship alert).
                        val topicCapsules = matchedVaultCapsules
                        if (topicCapsules != null && !topicCapsules.isEmpty) {
                            item(key = "discover_extended_vault_capsules", contentType = "extended_vault_capsules") {
                                com.example.ui.components.ExtendedVaultCapsuleSections(
                                    mandellCapsules = topicCapsules.mandell,
                                    currentCapsules = topicCapsules.current,
                                    isArabic = strings.isArabic
                                )
                            }
                        }

                        if (zeroNoiseSnapshot.referenceCapsules.isNotEmpty()) {
                            item(key = "discover_respiratory_capsules_header", contentType = "respiratory_capsules_header") {
                                Text(
                                    text = if (strings.isArabic)
                                        "كبسولات محرك المعرفة التنفسية (دون اتصال • ${zeroNoiseSnapshot.referenceCapsules.size} مراجع مطابقة)"
                                    else
                                        "Offline Respiratory Knowledge Engine Capsules (${zeroNoiseSnapshot.referenceCapsules.size} matched)",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.testTag("discover_respiratory_capsules_header")
                                )
                            }
                            items(
                                items = zeroNoiseSnapshot.referenceCapsules,
                                key = { "resp_cap_disc_${it.id}" },
                                contentType = { "respiratory_capsule_card" }
                            ) { capsule ->
                                RespiratoryCapsuleCard(
                                    capsule = capsule,
                                    isArabic = strings.isArabic,
                                    onOpenAsArticle = onOpenArticle,
                                    onExplainWithAi = {
                                        launchInlineAi(
                                            target = InlineAiTarget.fromCapsule(capsule),
                                            mode = InlineAiActionMode.SIMPLIFY
                                        )
                                    }
                                )
                            }
                        }

                        if (zeroNoiseSnapshot.referencePearls.isEmpty() && zeroNoiseSnapshot.referenceCapsules.isEmpty()) {
                            item(key = "discover_clinical_vault_empty", contentType = "clinical_vault_empty") {
                                val activeQuery = filters.query.trim()
                                val scopeLabel = when (clinicalFacetFilter.scope) {
                                    ClinicalKnowledgeScope.ALL -> if (strings.isArabic) "كل المراجع" else "All References"
                                    ClinicalKnowledgeScope.HARRISON_VAULT -> refClinicalStrings.harrisonVaultChip
                                    ClinicalKnowledgeScope.DAVIDSON_VAULT -> refClinicalStrings.davidsonVaultChip
                                    ClinicalKnowledgeScope.MANDELL_INFECTIOUS_VAULT -> refClinicalStrings.mandellVaultChip
                                    ClinicalKnowledgeScope.NEONATAL_VENTILATION_VAULT -> refClinicalStrings.neonatalVentilationVaultChip
                                    ClinicalKnowledgeScope.BRUNNER_NURSING_VAULT -> "Brunner"
                                    ClinicalKnowledgeScope.DIAGNOSTIC_TREATMENT_PROTOCOLS -> refClinicalStrings.diagnosticTreatmentProtocolsChip
                                }
                                Text(
                                    text = if (activeQuery.isNotBlank()) {
                                        if (strings.isArabic) {
                                            "لم يتم العثور على نتائج مطابقة للاستعلام \"$activeQuery\" ضمن النطاق ($scopeLabel)."
                                        } else {
                                            "No clinical pearls or capsules matched \"$activeQuery\" in ($scopeLabel)."
                                        }
                                    } else {
                                        refClinicalStrings.noMatchingPearlsLabel
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.testTag("discover_clinical_vault_empty")
                                )
                            }
                        }
                    }

                    DiscoverResultTab.RESEARCH_PUBMED -> {
                        item(key = "discover_quick_toggles", contentType = "quick_toggles") {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                item(key = "toggle_books_reviews", contentType = "filter_chip") {
                                    val booksActive = filters.studyTypeFilter == StudyTypeFilter.BOOKS_AND_REVIEWS ||
                                        selectedSubTopic == DiscoverSubTopicFilter.BOOKS_GLOBAL_REVIEWS
                                    FilterChip(
                                        selected = booksActive,
                                        onClick = {
                                            val nextActive = !booksActive
                                            selectedSubTopicName = if (nextActive) {
                                                DiscoverSubTopicFilter.BOOKS_GLOBAL_REVIEWS.name
                                            } else {
                                                DiscoverSubTopicFilter.ALL_EVIDENCE.name
                                            }
                                            onUpdateFilters {
                                                it.copy(
                                                    studyTypeFilter = if (nextActive) StudyTypeFilter.BOOKS_AND_REVIEWS else StudyTypeFilter.ALL
                                                )
                                            }
                                            onSearch()
                                        },
                                        label = {
                                            Text(
                                                if (strings.isArabic) "الكتب والمراجعات العالمية (Books & Reviews)"
                                                else "Books & Global Reviews"
                                            )
                                        },
                                        modifier = Modifier.testTag("discover_toggle_books_global_reviews")
                                    )
                                }
                                item(key = "toggle_oa", contentType = "filter_chip") {
                                    FilterChip(
                                        selected = filters.openAccessOnly,
                                        onClick = {
                                            onUpdateFilters { it.copy(openAccessOnly = !it.openAccessOnly) }
                                            onSearch()
                                        },
                                        label = { Text(strings.openAccess) }
                                    )
                                }
                                item(key = "toggle_fft", contentType = "filter_chip") {
                                    FilterChip(
                                        selected = filters.freeFullTextOnly,
                                        onClick = {
                                            onUpdateFilters { it.copy(freeFullTextOnly = !it.freeFullTextOnly) }
                                            onSearch()
                                        },
                                        label = { Text(if (strings.isArabic) "نص كامل مجاني" else "Free Full Text") }
                                    )
                                }
                                item(key = "toggle_pdf", contentType = "filter_chip") {
                                    FilterChip(
                                        selected = filters.freePdfOnly,
                                        onClick = {
                                            onUpdateFilters { it.copy(freePdfOnly = !it.freePdfOnly) }
                                            onSearch()
                                        },
                                        label = { Text(if (strings.isArabic) "PDF متاح" else "Free PDF") }
                                    )
                                }
                                items(
                                    items = SortOption.entries,
                                    key = { "sort_${it.name}" },
                                    contentType = { "sort_chip" }
                                ) { sort ->
                                    FilterChip(
                                        selected = filters.sortOption == sort,
                                        onClick = {
                                            onUpdateFilters { it.copy(sortOption = sort) }
                                            onSearch()
                                        },
                                        label = { Text(if (strings.isArabic) sort.labelAr else sort.labelEn) }
                                    )
                                }
                            }
                        }

                        if (filters.query.trim().isNotBlank()) {
                            item(key = "discover_smart_subtopic_chips", contentType = "subtopic_chips") {
                                val cleanDisease = filters.query.trim()
                                val expandedBooleanPreview = remember(cleanDisease) {
                                    MultiDatabaseSearchService.expandAndBuildClinicalQuery(cleanDisease)
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = if (strings.isArabic) "تفرعات المرض والفلترة السريرية الذكية:" else "Smart Clinical Sub-Topic Branches:",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items(
                                            items = DiscoverSubTopicFilter.entries,
                                            key = { "subtopic_${it.name}" },
                                            contentType = { "subtopic_chip" }
                                        ) { subTopic ->
                                            FilterChip(
                                                selected = selectedSubTopic == subTopic,
                                                onClick = {
                                                    selectedSubTopicName = subTopic.name
                                                    if (subTopic == DiscoverSubTopicFilter.BOOKS_GLOBAL_REVIEWS &&
                                                        filters.studyTypeFilter != StudyTypeFilter.BOOKS_AND_REVIEWS
                                                    ) {
                                                        onUpdateFilters { it.copy(studyTypeFilter = StudyTypeFilter.BOOKS_AND_REVIEWS) }
                                                        onSearch()
                                                    } else if (subTopic != DiscoverSubTopicFilter.BOOKS_GLOBAL_REVIEWS &&
                                                        filters.studyTypeFilter == StudyTypeFilter.BOOKS_AND_REVIEWS
                                                    ) {
                                                        onUpdateFilters { it.copy(studyTypeFilter = StudyTypeFilter.ALL) }
                                                        onSearch()
                                                    }
                                                },
                                                label = {
                                                    Text(if (strings.isArabic) "${subTopic.labelAr} (${subTopic.labelEn})" else subTopic.labelEn)
                                                },
                                                modifier = Modifier.testTag("discover_subtopic_${subTopic.name}")
                                            )
                                        }
                                    }

                                    Card(
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("discover_latest_protocol_banner")
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = if (strings.isArabic) {
                                                    "أحدث بروتوكول علاجي وتحديثات لـ [$cleanDisease]"
                                                } else {
                                                    "Latest Treatment Protocol & Updates for [$cleanDisease]"
                                                },
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                            Text(
                                                text = if (strings.isArabic) {
                                                    "الموسّع الطبي الذكي (MeSH): $expandedBooleanPreview"
                                                } else {
                                                    "Smart MeSH Boolean Expansion: $expandedBooleanPreview"
                                                },
                                                style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                                                maxLines = 2
                                            )
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Button(
                                                    onClick = {
                                                        selectedSubTopicName = DiscoverSubTopicFilter.LATEST_GUIDELINES.name
                                                        onUpdateFilters {
                                                            it.copy(
                                                                studyTypeFilter = StudyTypeFilter.GUIDELINE,
                                                                sortOption = SortOption.NEWEST
                                                            )
                                                        }
                                                        onSearch()
                                                    },
                                                    modifier = Modifier.weight(1f).testTag("discover_jump_latest_protocol_btn")
                                                ) {
                                                    Text(
                                                        if (strings.isArabic) "عرض أحدث الإرشادات والبروتوكول"
                                                        else "View Latest Protocol & Guidelines",
                                                        maxLines = 1
                                                    )
                                                }
                                                OutlinedButton(
                                                    onClick = { showMedicalUpdates = true },
                                                    modifier = Modifier.testTag("discover_jump_updates_btn")
                                                ) {
                                                    Text(if (strings.isArabic) "التحديثات" else "Updates", maxLines = 1)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (resultsState is UiState.Loading) {
                            item(key = "discover_loading", contentType = "loading") {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            CircularProgressIndicator()
                                            Spacer(Modifier.height(8.dp))
                                            Text(
                                                text = if (strings.isArabic) "جاري البحث في قواعد البيانات الطبية..." else "Querying academic databases & deduplicating...",
                                                style = MaterialTheme.typography.bodySmall
                                            )
                                        }
                                    }
                                    ShimmerClinicalCardSkeleton(testTag = "discover_shimmer_skeleton_1")
                                    ShimmerClinicalCardSkeleton(testTag = "discover_shimmer_skeleton_2")
                                }
                            }
                        } else if (resultsState is UiState.Error) {
                            item(key = "discover_error", contentType = "error") {
                                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                                    Text(
                                        text = resultsState.message,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.padding(16.dp),
                                        softWrap = true
                                    )
                                }
                            }
                        }

                        val zeroNoiseList = zeroNoiseSnapshot.researchArticles
                        val subFiltered = zeroNoiseList.filter { matchesSubTopicFilter(it, selectedSubTopic) }
                        val list = if (selectedSubTopic == DiscoverSubTopicFilter.ALL_EVIDENCE) {
                            zeroNoiseList
                        } else {
                            subFiltered
                        }

                        if (resultsState is UiState.Success || list.isNotEmpty()) {
                            item(key = "discover_result_count", contentType = "result_count") {
                                Text(
                                    text = if (strings.isArabic) "تم العثور على ${list.size} بحث مطابق بدقة (صفحة ${currentPage + 1})"
                                    else "${list.size} high-precision publications • Page ${currentPage + 1}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    softWrap = true,
                                    modifier = Modifier.testTag("discover_result_count")
                                )
                            }
                            if (list.isEmpty() && resultsState is UiState.Success) {
                                item(key = "discover_empty", contentType = "empty") {
                                    val activeQuery = filters.query.trim()
                                    Card(modifier = Modifier.fillMaxWidth().testTag("discover_empty_results_card")) {
                                        Text(
                                            text = if (activeQuery.isNotBlank()) {
                                                if (strings.isArabic) {
                                                    "لا توجد أبحاث سريرية مطابقة بدقة لهذا الاستعلام: \"$activeQuery\""
                                                } else {
                                                    "No clinical research articles strictly matched \"$activeQuery\""
                                                }
                                            } else {
                                                if (strings.isArabic) {
                                                    "أدخل مصطلحاً سريرياً للبحث في قواعد البيانات الطبية."
                                                } else {
                                                    "Enter a clinical query to search across medical databases."
                                                }
                                            },
                                            modifier = Modifier.padding(16.dp),
                                            style = MaterialTheme.typography.bodyMedium,
                                            softWrap = true
                                        )
                                    }
                                }
                            } else if (list.isNotEmpty()) {
                                items(
                                    items = list,
                                    key = { "disc_${MultiDatabaseSearchService.canonicalArticleKey(it)}" },
                                    contentType = { "research_article_card" }
                                ) { article ->
                                    val canonicalKey = MultiDatabaseSearchService.canonicalArticleKey(article)
                                    val lib = bookmarkedMap[article.articleKey] ?: bookmarkedMap[canonicalKey]
                                    val evidenceBadge = remember(canonicalKey) {
                                        MultiDatabaseSearchService.classifyEvidenceBadge(article)
                                    }
                                    val bm25Score = remember(canonicalKey, filters.query) {
                                        MultiDatabaseSearchService.computeBm25fAndRecencyScore(article, filters.query)
                                    }
                                    val hasFullTextOrPdf = article.pdfUrl.isNotBlank() || article.openAccess || article.fullTextAvailable
                                    val hasBrunnerCoverage = article.articleKey in zeroNoiseSnapshot.brunnerCoveredArticleKeys ||
                                        canonicalKey in zeroNoiseSnapshot.brunnerCoveredArticleKeys

                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            val badgeColor = when (evidenceBadge) {
                                                EvidenceBadgeType.PRACTICE_GUIDELINE ->
                                                    MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
                                                EvidenceBadgeType.MEDICAL_BOOK_CHAPTER ->
                                                    MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
                                                EvidenceBadgeType.SYSTEMATIC_REVIEW ->
                                                    MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
                                                EvidenceBadgeType.RCT_CLINICAL_TRIAL ->
                                                    MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
                                                EvidenceBadgeType.CLINICAL_STUDY ->
                                                    MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                            Card(colors = CardDefaults.cardColors(containerColor = badgeColor.first)) {
                                                Text(
                                                    text = if (strings.isArabic) evidenceBadge.labelAr else evidenceBadge.labelEn,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = badgeColor.second,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                )
                                            }
                                            if (hasFullTextOrPdf) {
                                                Card(
                                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                                                ) {
                                                    Text(
                                                        text = if (strings.isArabic) "Open PDF / Full Text • نص كامل" else "Open PDF / Full Text",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                    )
                                                }
                                            }
                                            if (filters.query.isNotBlank()) {
                                                Card(
                                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                                                ) {
                                                    Text(
                                                        text = "BM25F: ${String.format(java.util.Locale.US, "%.1f", bm25Score)}",
                                                        style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                    )
                                                }
                                            }
                                        }
                                        ResearchArticleCard(
                                            article = article,
                                            isBookmarked = lib?.bookmarked == true,
                                            onClick = { onOpenArticle(article) },
                                            onToggleBookmark = { onToggleBookmark(article, lib) },
                                            onShare = { shareArticleText(context, article) },
                                            hasBrunnerCoverage = hasBrunnerCoverage,
                                            onExplainWithAi = {
                                                launchInlineAi(
                                                    target = InlineAiTarget.fromArticle(article),
                                                    mode = InlineAiActionMode.SIMPLIFY
                                                )
                                            },
                                            onGenerateArabicNursingPlan = if (!hasBrunnerCoverage) {
                                                {
                                                    launchInlineAi(
                                                        target = InlineAiTarget.fromArticle(article),
                                                        mode = InlineAiActionMode.ARABIC_NURSING_PLAN
                                                    )
                                                }
                                            } else {
                                                null
                                            }
                                        )
                                    }
                                }
                                if (resultsState is UiState.Success) {
                                    item(key = "discover_pagination", contentType = "pagination") {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            OutlinedButton(
                                                onClick = onPreviousPage,
                                                enabled = currentPage > 0,
                                                modifier = Modifier.testTag("discover_prev_page")
                                            ) {
                                                Text(if (strings.isArabic) "السابق" else "Previous Page")
                                            }
                                            Button(
                                                onClick = onNextPage,
                                                modifier = Modifier.testTag("discover_next_page")
                                            ) {
                                                Text(if (strings.isArabic) "الصفحة التالية" else "Next Page")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    DiscoverResultTab.CALCULATORS -> {
                        val calcs = zeroNoiseSnapshot.calculators
                        if (calcs.isEmpty()) {
                            item(key = "discover_calculators_empty", contentType = "calculators_empty") {
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("discover_calculators_empty_hint")
                                ) {
                                    val activeQuery = filters.query.trim()
                                    Text(
                                        text = if (activeQuery.isNotBlank()) {
                                            if (strings.isArabic) {
                                                "لا توجد حاسبات مطابقة لـ \"$activeQuery\"."
                                            } else {
                                                "No calculators matched \"$activeQuery\"."
                                            }
                                        } else {
                                            refClinicalStrings.noCalculatorsMatchedHint
                                        },
                                        style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                                        modifier = Modifier.padding(16.dp)
                                    )
                                }
                            }
                        } else {
                            items(
                                items = calcs,
                                key = { "disc_calc_${it.definition.id}" },
                                contentType = { "discover_calculator_card" }
                            ) { calc ->
                                DiscoverCalculatorCard(
                                    item = calc,
                                    isArabic = strings.isArabic,
                                    onExplainWithAi = {
                                        launchInlineAi(
                                            target = InlineAiTarget.fromCalculator(calc),
                                            mode = InlineAiActionMode.SIMPLIFY
                                        )
                                    }
                                )
                            }
                        }
                    }
                }

                item(key = "discover_copyright_footer", contentType = "footer") {
                    CopyrightFooter(testTag = "discover_copyright_footer")
                }
            }
        }

        val currentTarget = aiSheetTarget
        if (currentTarget != null) {
            InlineAiAssistantBottomSheet(
                target = currentTarget,
                selectedMode = aiSheetMode,
                isLoading = aiSheetLoading,
                response = aiSheetResponse,
                isArabic = strings.isArabic,
                onSelectMode = { mode -> launchInlineAi(currentTarget, mode) },
                onDismiss = {
                    aiJob?.cancel()
                    aiSheetTarget = null
                    aiSheetLoading = false
                }
            )
        }

        if (showScholarImportDialog) {
            AlertDialog(
                onDismissRequest = { showScholarImportDialog = false },
                title = { Text(if (strings.isArabic) "استيراد تنبيه بريد Google Scholar" else "Import Google Scholar Alert Email") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = if (strings.isArabic) "الصق نص رسالة تنبيه Google Scholar المصرح بها لاستيراد الأبحاث بشكل قانوني."
                            else "Paste the text of your user-authorized Google Scholar Alert email to parse citations into your research feed without scraping.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        OutlinedTextField(
                            value = scholarEmailDraft,
                            onValueChange = { scholarEmailDraft = it },
                            label = { Text(if (strings.isArabic) "محتوى التنبيه" else "Alert Email Content") },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                            keyboardOptions = noExtractKeyboardOptions(imeAction = ImeAction.Default),
                            minLines = 5,
                            maxLines = 8,
                            modifier = Modifier
                                .fillMaxWidth()
                                .bringIntoViewOnFocus(scholarBringRequester, scope)
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            onImportScholarAlert(scholarEmailDraft)
                            showScholarImportDialog = false
                        }
                    ) {
                        Text(if (strings.isArabic) "استيراد" else "Import")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showScholarImportDialog = false }) {
                        Text(if (strings.isArabic) "إلغاء" else "Cancel")
                    }
                }
            )
        }
    }
}
