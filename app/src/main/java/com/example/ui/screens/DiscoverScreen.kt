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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.example.core.i18n.LocalAppStrings
import com.example.domain.model.LibraryItem
import com.example.domain.model.ResearchArticle
import com.example.domain.model.SearchFilters
import com.example.domain.model.SortOption
import com.example.domain.model.StudyTypeFilter
import com.example.domain.model.TimeFilter
import com.example.domain.model.UiState
import com.example.ui.components.CopyrightFooter
import com.example.ui.components.ResearchArticleCard
import com.example.ui.components.openExternalUrl
import com.example.ui.components.shareArticleText
import kotlinx.coroutines.Dispatchers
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
    onClearScholarMsg: () -> Unit
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val searchBringRequester = remember { BringIntoViewRequester() }
    val authorBringRequester = remember { BringIntoViewRequester() }
    val journalBringRequester = remember { BringIntoViewRequester() }
    val yearBringRequester = remember { BringIntoViewRequester() }
    val bookmarkedMap = remember(libraryItems) {
        buildMap {
            for (item in libraryItems) {
                put(item.articleKey, item)
                if (item.doi.isNotBlank()) {
                    put("doi:${com.example.data.remote.MultiDatabaseSearchService.normalizeDoi(item.doi)}", item)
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

    val respiratoryRepo = remember(context) {
        com.example.data.repository.RespiratoryKnowledgeRepository.getInstance(context.applicationContext)
    }
    var matchingRespiratoryCapsules by remember {
        mutableStateOf<List<com.example.domain.model.RespiratoryCapsule>>(emptyList())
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

    androidx.compose.runtime.LaunchedEffect(filters.query) {
        val q = filters.query.trim()
        matchingRespiratoryCapsules = respiratoryRepo.searchCapsules(
            query = q.ifBlank { "mechanical ventilation peep driving pressure" },
            limit = 6
        )
        trieTopicSuggestions = if (q.length >= 2) {
            respiratoryRepo.suggestTopics(q, limit = 8)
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

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "discover_search_header", contentType = "search_header") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = filters.query,
                    onValueChange = { q -> onUpdateFilters { it.copy(query = q) } },
                    label = { Text(strings.searchPlaceholder) },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                    singleLine = true,
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                    trailingIcon = {
                        IconButton(
                            onClick = onSearch,
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("discover_search_submit")
                        ) {
                            Icon(Icons.Filled.Search, contentDescription = "Search")
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        focusManager.clearFocus()
                        onSearch()
                    }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .bringIntoViewRequester(searchBringRequester)
                        .onFocusEvent { state ->
                            if (state.isFocused) {
                                scope.launch { searchBringRequester.bringIntoView() }
                            }
                        }
                        .testTag("discover_search_input")
                )

                if (trieTopicSuggestions.isNotEmpty()) {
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

                // External Google Scholar Integration + Email Alert Import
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

        // Quick Toggles (OA, Free Full Text, Free PDF)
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
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                keyboardActions = KeyboardActions(
                                    onNext = { focusManager.moveFocus(FocusDirection.Next) }
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .bringIntoViewRequester(authorBringRequester)
                                    .onFocusEvent { state ->
                                        if (state.isFocused) {
                                            scope.launch { authorBringRequester.bringIntoView() }
                                        }
                                    }
                            )
                            OutlinedTextField(
                                value = filters.journalFilter,
                                onValueChange = { v -> onUpdateFilters { it.copy(journalFilter = v) } },
                                label = { Text(if (strings.isArabic) "المجلة" else "Journal") },
                                textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                keyboardActions = KeyboardActions(
                                    onNext = { focusManager.moveFocus(FocusDirection.Next) }
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .bringIntoViewRequester(journalBringRequester)
                                    .onFocusEvent { state ->
                                        if (state.isFocused) {
                                            scope.launch { journalBringRequester.bringIntoView() }
                                        }
                                    }
                            )
                        }
                        OutlinedTextField(
                            value = filters.yearFilter,
                            onValueChange = { v -> onUpdateFilters { it.copy(yearFilter = v) } },
                            label = { Text(if (strings.isArabic) "سنة النشر (مثلاً 2025)" else "Publication Year (e.g. 2025)") },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(
                                onDone = { focusManager.clearFocus() }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .bringIntoViewRequester(yearBringRequester)
                                .onFocusEvent { state ->
                                    if (state.isFocused) {
                                        scope.launch { yearBringRequester.bringIntoView() }
                                    }
                                }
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

        // Smart Sub-Topic FilterChips (6 branches incl. Books & Global Reviews) + Top Latest Protocol Banner when a disease query is present
        if (filters.query.trim().isNotBlank()) {
            item(key = "discover_smart_subtopic_chips", contentType = "subtopic_chips") {
                val cleanDisease = filters.query.trim()
                val expandedBooleanPreview = remember(cleanDisease) {
                    com.example.data.remote.MultiDatabaseSearchService.expandAndBuildClinicalQuery(cleanDisease)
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

                    // One-click Top Protocol & Updates Card for the queried disease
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

        // Offline Respiratory Knowledge Engine Capsules (Zero-Latency)
        if (matchingRespiratoryCapsules.isNotEmpty()) {
            item(key = "discover_respiratory_capsules_header", contentType = "respiratory_capsules_header") {
                Text(
                    text = if (strings.isArabic)
                        "كبسولات محرك المعرفة التنفسية (دون اتصال • ${matchingRespiratoryCapsules.size} مراجع مطابقة)"
                    else
                        "Offline Respiratory Knowledge Engine Capsules (${matchingRespiratoryCapsules.size} matched)",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("discover_respiratory_capsules_header")
                )
            }
            items(
                items = matchingRespiratoryCapsules,
                key = { "resp_cap_disc_${it.id}" },
                contentType = { "respiratory_capsule_card" }
            ) { capsule ->
                com.example.ui.components.RespiratoryCapsuleCard(
                    capsule = capsule,
                    isArabic = strings.isArabic,
                    onOpenAsArticle = onOpenArticle
                )
            }
        }

        // Results
        when (resultsState) {
            is UiState.Loading -> {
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
                        com.example.ui.components.ShimmerClinicalCardSkeleton(testTag = "discover_shimmer_skeleton_1")
                        com.example.ui.components.ShimmerClinicalCardSkeleton(testTag = "discover_shimmer_skeleton_2")
                    }
                }
            }
            is UiState.Error -> {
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
            is UiState.Success -> {
                val rawList = resultsState.data
                val subFiltered = rawList.filter { matchesSubTopicFilter(it, selectedSubTopic) }
                val list = if (subFiltered.isNotEmpty() || selectedSubTopic == DiscoverSubTopicFilter.ALL_EVIDENCE) subFiltered else rawList
                item(key = "discover_result_count", contentType = "result_count") {
                    Text(
                        text = if (strings.isArabic) "تم العثور على ${list.size} بحث فريد (صفحة ${currentPage + 1})"
                        else "${list.size} deduplicated publications • Page ${currentPage + 1}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        softWrap = true
                    )
                }
                if (list.isEmpty()) {
                    item(key = "discover_empty", contentType = "empty") {
                        Card {
                            Text(
                                text = if (strings.isArabic) "لم يتم العثور على نتائج مطابقة. جرب توسيع الفلاتر أو البحث بالإنجليزية."
                                else "No matching publications found. Try broadening your date range or removing strict PDF/OA filters.",
                                modifier = Modifier.padding(16.dp),
                                style = MaterialTheme.typography.bodyMedium,
                                softWrap = true
                            )
                        }
                    }
                } else {
                    items(
                        items = list,
                        key = { "disc_${com.example.data.remote.MultiDatabaseSearchService.canonicalArticleKey(it)}" },
                        contentType = { "research_article_card" }
                    ) { article ->
                        val canonicalKey = com.example.data.remote.MultiDatabaseSearchService.canonicalArticleKey(article)
                        val lib = bookmarkedMap[article.articleKey] ?: bookmarkedMap[canonicalKey]
                        val evidenceBadge = remember(canonicalKey) {
                            com.example.data.remote.MultiDatabaseSearchService.classifyEvidenceBadge(article)
                        }
                        val bm25Score = remember(canonicalKey, filters.query) {
                            com.example.data.remote.MultiDatabaseSearchService.computeBm25fAndRecencyScore(article, filters.query)
                        }
                        val hasFullTextOrPdf = article.pdfUrl.isNotBlank() || article.openAccess || article.fullTextAvailable
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                val badgeColor = when (evidenceBadge) {
                                    com.example.data.remote.EvidenceBadgeType.PRACTICE_GUIDELINE ->
                                        MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
                                    com.example.data.remote.EvidenceBadgeType.MEDICAL_BOOK_CHAPTER ->
                                        MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
                                    com.example.data.remote.EvidenceBadgeType.SYSTEMATIC_REVIEW ->
                                        MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
                                    com.example.data.remote.EvidenceBadgeType.RCT_CLINICAL_TRIAL ->
                                        MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
                                    com.example.data.remote.EvidenceBadgeType.CLINICAL_STUDY ->
                                        MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
                                }
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = badgeColor.first)
                                ) {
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
                                onShare = { shareArticleText(context, article) }
                            )
                        }
                    }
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
        item(key = "discover_copyright_footer", contentType = "footer") {
            CopyrightFooter(testTag = "discover_copyright_footer")
        }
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
                        minLines = 5,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth()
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
