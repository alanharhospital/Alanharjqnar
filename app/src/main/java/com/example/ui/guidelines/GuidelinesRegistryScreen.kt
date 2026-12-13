package com.example.ui.guidelines

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.i18n.LocalAppStrings
import com.example.domain.model.ResearchArticle
import com.example.domain.registry.AccessCode
import com.example.domain.registry.SourceRegistryNormalizer
import com.example.domain.registry.SourceRegistryRecord
import com.example.core.storage.ExtendedVaultLoader
import com.example.ui.components.CopyrightFooter
import com.example.ui.components.consumeAncestorWindowInsets
import com.example.ui.components.noExtractKeyboardOptions
import com.example.ui.components.openExternalUrl
import com.example.ui.theme.ClinicalMonoFamily
import com.example.ui.theme.OpenAccessEmerald
import com.example.ui.theme.OpenAccessEmeraldBg
import com.example.ui.theme.PreprintAmber
import com.example.ui.theme.PreprintAmberBg
import com.example.ui.theme.UrgentCrimson
import com.example.ui.theme.UrgentCrimsonBg

@Composable
fun GuidelinesRegistryScreen(
    uiState: GuidelinesRegistryUiState,
    onQueryChange: (String) -> Unit,
    onFilterChange: (RegistryFilter) -> Unit,
    onResetFilters: () -> Unit,
    onToggleFollow: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val appStrings = LocalAppStrings.current
    val copy = remember(appStrings.isArabic) { guidelinesCopy(appStrings.isArabic) }
    val context = LocalContext.current
    // Sprint 6 §1 — one breaker per screen instance, so consecutive failures on this screen
    // short-circuit together instead of each chip retrying a dead endpoint.
    val liveLiterature = remember { com.example.data.remote.LiveSearchFactory.create() }
    val toggleFollow = onToggleFollow ?: uiState.onToggleFollowAction

    val clinicalKnowledgeRepo = remember(context) {
        com.example.data.repository.ClinicalKnowledgeRepository.getInstance(context.applicationContext)
    }
    val clinicalScopeState = androidx.compose.runtime.saveable.rememberSaveable {
        androidx.compose.runtime.mutableStateOf(com.example.domain.model.ClinicalKnowledgeScope.ALL.name)
    }
    val clinicalCategoryState = androidx.compose.runtime.saveable.rememberSaveable {
        androidx.compose.runtime.mutableStateOf<String?>(null)
    }
    val clinicalSpecialtyState = androidx.compose.runtime.saveable.rememberSaveable {
        androidx.compose.runtime.mutableStateOf(com.example.domain.model.ClinicalSpecialtyFacet.ALL.name)
    }
    val clinicalRedFlagsState = androidx.compose.runtime.saveable.rememberSaveable {
        androidx.compose.runtime.mutableStateOf(false)
    }
    val activeClinicalScope = com.example.domain.model.ClinicalKnowledgeScope.entries
        .firstOrNull { it.name == clinicalScopeState.value }
        ?: com.example.domain.model.ClinicalKnowledgeScope.ALL
    val activeCategoryTag = clinicalCategoryState.value?.let { name ->
        com.example.domain.model.ClinicalCategoryTag.entries.firstOrNull { it.name == name }
    }
    val activeSpecialty = com.example.domain.model.ClinicalSpecialtyFacet.entries
        .firstOrNull { it.name == clinicalSpecialtyState.value }
        ?: com.example.domain.model.ClinicalSpecialtyFacet.ALL
    val activeFacetFilter = com.example.domain.model.ClinicalFacetFilter(
        scope = activeClinicalScope,
        categoryTag = activeCategoryTag,
        specialty = activeSpecialty,
        hasRedFlagsOnly = clinicalRedFlagsState.value
    )
    val facetedResultState = remember {
        androidx.compose.runtime.mutableStateOf(com.example.domain.model.FacetedClinicalSearchResult())
    }
    val clinicalPearls = facetedResultState.value.pearls
    val refClinicalStrings = remember(appStrings.isArabic) {
        com.example.core.i18n.ReferenceClinicalStringsProvider.get(appStrings.isArabic)
    }

    val respiratoryRepo = remember(context) {
        com.example.data.repository.RespiratoryKnowledgeRepository.getInstance(context.applicationContext)
    }
    val respiratoryCapsulesState = remember {
        androidx.compose.runtime.mutableStateOf<List<com.example.domain.model.RespiratoryCapsule>>(emptyList())
    }
    val trieSuggestionsState = remember {
        androidx.compose.runtime.mutableStateOf<List<String>>(emptyList())
    }
    val discussionArticleState = remember {
        androidx.compose.runtime.mutableStateOf<ResearchArticle?>(null)
    }

    val bridgedQuery by com.example.domain.clinical.ClinicalGuidelinesBridge.pendingQuery.collectAsState()

    LaunchedEffect(context, uiState.onBindContextAction) {
        uiState.onBindContextAction(context)
    }

    // EMERGENCY INTEGRATION: apply a case hand-off (e.g. "Malaria" from the Case Analyzer) and
    // open the registry filtered on that real identified topic with its offline deck preloaded.
    LaunchedEffect(Unit) {
        com.example.core.clinical.ClinicalTopicHandoff.consumeAndApply()
    }

    // EXTENDED CLINICAL VAULTS (Mandell pearls + CURRENT CMDT summaries) for the searched topic.
    // Parsing happens on Dispatchers.IO inside the loader; the loader is a process singleton, so
    // re-searching the same topic costs ~1 µs (warm cache) and never blocks the main thread.
    val vaultLoader = remember(context) { ExtendedVaultLoader.getInstance(context.applicationContext) }
    val vaultCapsulesState = remember {
        androidx.compose.runtime.mutableStateOf<ExtendedVaultLoader.TopicCapsules?>(null)
    }

    LaunchedEffect(uiState.query, vaultLoader) {
        val q = uiState.query.trim()
        vaultCapsulesState.value = if (q.length >= 2) {
            vaultLoader.capsulesForTopic(q)
        } else {
            null
        }
    }

    // BATCH 3 — UNIVERSAL MULTI-FIELD SEARCH across Harrison + Mandell + CMDT.
    // The topic path above only reaches decks whose family the resolver already identified; this
    // one indexes chapter / diagnostic criteria / pearls / aliases, so a manual search such as
    // "malaria", "infraction" or "التهاب رئوي" always returns cards instead of 0 results.
    val universalSearchState = remember {
        androidx.compose.runtime.mutableStateOf<com.example.core.storage.UniversalVaultSearch?>(null)
    }
    LaunchedEffect(uiState.query, vaultLoader) {
        val q = uiState.query.trim()
        universalSearchState.value = if (q.length >= 3) vaultLoader.searchVaultRecords(q) else null
    }

    LaunchedEffect(bridgedQuery) {
        if (!bridgedQuery.isNullOrBlank()) {
            val consumed = com.example.domain.clinical.ClinicalGuidelinesBridge.consumeQuery()
            if (!consumed.isNullOrBlank() && consumed != uiState.query) {
                onQueryChange(consumed)
            }
        }
    }

    LaunchedEffect(
        uiState.query,
        clinicalScopeState.value,
        clinicalCategoryState.value,
        clinicalSpecialtyState.value,
        clinicalRedFlagsState.value
    ) {
        val q = uiState.query.trim()
        facetedResultState.value = com.example.domain.model.FacetedClinicalSearchResult()
        respiratoryCapsulesState.value = emptyList()
        trieSuggestionsState.value = emptyList()

        facetedResultState.value = clinicalKnowledgeRepo.searchPearlsFaceted(
            query = q,
            facets = activeFacetFilter,
            limit = 8
        )
        val allowRespiratoryCapsules = q.isNotBlank() && (
            activeClinicalScope == com.example.domain.model.ClinicalKnowledgeScope.ALL ||
                activeClinicalScope == com.example.domain.model.ClinicalKnowledgeScope.DIAGNOSTIC_TREATMENT_PROTOCOLS
            )
        respiratoryCapsulesState.value = if (allowRespiratoryCapsules) {
            respiratoryRepo.searchCapsules(
                query = q,
                limit = 6
            )
        } else {
            emptyList()
        }
        trieSuggestionsState.value = if (q.length >= 2) {
            (clinicalKnowledgeRepo.suggestTopics(q, limit = 4) +
                if (allowRespiratoryCapsules) respiratoryRepo.suggestTopics(q, limit = 6) else emptyList())
                .distinct()
                .take(8)
        } else {
            emptyList()
        }
    }

    // BATCH 4 — Section 11 reference deck: the 376-source scientific registry, rendered offline
    // and opened only through a non-blocking external intent (Circuit Breaker).
    val globalRegistryState = remember {
        androidx.compose.runtime.mutableStateOf<List<com.example.domain.clinical.model.GlobalRegistrySource>>(emptyList())
    }
    LaunchedEffect(vaultLoader) {
        globalRegistryState.value = vaultLoader.readGlobalRegistry()
    }
    // Book tabs for the reference deck: Harrison / Davidson / Mandell / Nelson.
    val referenceTabState = remember { androidx.compose.runtime.mutableStateOf("HARRISON") }
    // Nelson tab renders the real paediatric dosing deck, so the tab is functional rather than a label.
    val pediatricDeckState = remember {
        androidx.compose.runtime.mutableStateOf<List<com.example.domain.clinical.model.EmergencyPharmacopeiaItem>>(emptyList())
    }
    LaunchedEffect(vaultLoader) {
        pediatricDeckState.value = vaultLoader.readPharmacopeia().filter { it.hasPediatricDose }
    }

    val activeDiscussionArticle = discussionArticleState.value
    if (activeDiscussionArticle != null) {
        com.example.ui.screens.PaperDiscussionScreen(
            article = activeDiscussionArticle,
            onBack = { discussionArticleState.value = null }
        )
        return
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .consumeAncestorWindowInsets()
            .imePadding()
            .testTag("guidelines_registry_screen")
    ) {
        val columns = if (maxWidth >= 680.dp) 2 else 1

        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(span = { GridItemSpan(columns) }, key = "registry_header") {
                RegistryHeaderCard(copy = copy, uiState = uiState)
            }

            item(span = { GridItemSpan(columns) }, key = "registry_search_and_filters") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = uiState.query,
                        onValueChange = onQueryChange,
                        label = {
                            Text(
                                text = copy.searchDiseaseOrRegistryLabel,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        placeholder = {
                            Text(
                                text = copy.searchPlaceholder,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        trailingIcon = {
                            if (uiState.query.isNotEmpty()) {
                                IconButton(
                                    onClick = { onQueryChange("") },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("guidelines_search_clear")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Clear,
                                        contentDescription = copy.clearSearchDesc
                                    )
                                }
                            }
                        },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            textDirection = androidx.compose.ui.text.style.TextDirection.Content
                        ),
                        keyboardOptions = noExtractKeyboardOptions(
                            imeAction = androidx.compose.ui.text.input.ImeAction.Search
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("guidelines_search_input")
                    )

                    if (trieSuggestionsState.value.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .testTag("guidelines_trie_suggestions_row"),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            trieSuggestionsState.value.forEach { sug ->
                                FilterChip(
                                    selected = uiState.query.equals(sug, ignoreCase = true),
                                    onClick = { onQueryChange(sug) },
                                    label = { Text(sug, maxLines = 1) },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RegistryFilterChipItem(
                            label = refClinicalStrings.davidsonVaultChip,
                            selected = activeClinicalScope == com.example.domain.model.ClinicalKnowledgeScope.DAVIDSON_VAULT,
                            onClick = {
                                clinicalScopeState.value =
                                    if (activeClinicalScope == com.example.domain.model.ClinicalKnowledgeScope.DAVIDSON_VAULT) {
                                        com.example.domain.model.ClinicalKnowledgeScope.ALL.name
                                    } else {
                                        com.example.domain.model.ClinicalKnowledgeScope.DAVIDSON_VAULT.name
                                    }
                            },
                            testTag = "guidelines_filter_davidson_vault"
                        )
                        RegistryFilterChipItem(
                            label = refClinicalStrings.harrisonVaultChip,
                            selected = activeClinicalScope == com.example.domain.model.ClinicalKnowledgeScope.HARRISON_VAULT,
                            onClick = {
                                clinicalScopeState.value =
                                    if (activeClinicalScope == com.example.domain.model.ClinicalKnowledgeScope.HARRISON_VAULT) {
                                        com.example.domain.model.ClinicalKnowledgeScope.ALL.name
                                    } else {
                                        com.example.domain.model.ClinicalKnowledgeScope.HARRISON_VAULT.name
                                    }
                            },
                            testTag = "guidelines_filter_harrison_vault"
                        )
                        RegistryFilterChipItem(
                            label = refClinicalStrings.diagnosticTreatmentProtocolsChip,
                            selected = activeClinicalScope == com.example.domain.model.ClinicalKnowledgeScope.DIAGNOSTIC_TREATMENT_PROTOCOLS,
                            onClick = {
                                clinicalScopeState.value =
                                    if (activeClinicalScope == com.example.domain.model.ClinicalKnowledgeScope.DIAGNOSTIC_TREATMENT_PROTOCOLS) {
                                        com.example.domain.model.ClinicalKnowledgeScope.ALL.name
                                    } else {
                                        com.example.domain.model.ClinicalKnowledgeScope.DIAGNOSTIC_TREATMENT_PROTOCOLS.name
                                    }
                            },
                            testTag = "guidelines_filter_diagnostic_treatment"
                        )
                        RegistryFilterChipItem(
                            label = filterChipText(copy.filterAll, uiState.filterCounts[RegistryFilter.ALL]),
                            selected = uiState.selectedFilter == RegistryFilter.ALL,
                            onClick = { onFilterChange(RegistryFilter.ALL) },
                            testTag = "guidelines_filter_all"
                        )
                        RegistryFilterChipItem(
                            label = filterChipText(copy.filterFollowed, uiState.filterCounts[RegistryFilter.FOLLOWED]),
                            selected = uiState.selectedFilter == RegistryFilter.FOLLOWED,
                            onClick = { onFilterChange(RegistryFilter.FOLLOWED) },
                            testTag = "guidelines_filter_followed"
                        )
                        RegistryFilterChipItem(
                            label = filterChipText(copy.filterFullText, uiState.filterCounts[RegistryFilter.FULL_TEXT]),
                            selected = uiState.selectedFilter == RegistryFilter.FULL_TEXT,
                            onClick = { onFilterChange(RegistryFilter.FULL_TEXT) },
                            testTag = "guidelines_filter_ft"
                        )
                        RegistryFilterChipItem(
                            label = filterChipText(copy.filterOpenAccess, uiState.filterCounts[RegistryFilter.OPEN_ACCESS]),
                            selected = uiState.selectedFilter == RegistryFilter.OPEN_ACCESS,
                            onClick = { onFilterChange(RegistryFilter.OPEN_ACCESS) },
                            testTag = "guidelines_filter_oa"
                        )
                        RegistryFilterChipItem(
                            label = filterChipText(copy.filterMixed, uiState.filterCounts[RegistryFilter.MIXED]),
                            selected = uiState.selectedFilter == RegistryFilter.MIXED,
                            onClick = { onFilterChange(RegistryFilter.MIXED) },
                            testTag = "guidelines_filter_mix"
                        )
                        RegistryFilterChipItem(
                            label = filterChipText(copy.filterSubscription, uiState.filterCounts[RegistryFilter.SUBSCRIPTION]),
                            selected = uiState.selectedFilter == RegistryFilter.SUBSCRIPTION,
                            onClick = { onFilterChange(RegistryFilter.SUBSCRIPTION) },
                            testTag = "guidelines_filter_sub"
                        )
                        RegistryFilterChipItem(
                            label = filterChipText(copy.filterReported2026, uiState.filterCounts[RegistryFilter.REPORTED_2026]),
                            selected = uiState.selectedFilter == RegistryFilter.REPORTED_2026,
                            onClick = { onFilterChange(RegistryFilter.REPORTED_2026) },
                            testTag = "guidelines_filter_reported"
                        )
                    }
                }
            }

            val trimmedProtocolQuery = uiState.query.trim()
            val showProtocolSynthesis = trimmedProtocolQuery.length >= 2 && (
                activeClinicalScope == com.example.domain.model.ClinicalKnowledgeScope.ALL ||
                    activeClinicalScope == com.example.domain.model.ClinicalKnowledgeScope.DIAGNOSTIC_TREATMENT_PROTOCOLS
                )
            if (showProtocolSynthesis) {
                item(span = { GridItemSpan(columns) }, key = "synthesized_clinical_protocol_card") {
                    SynthesizedClinicalProtocolCard(
                        query = trimmedProtocolQuery,
                        allRecords = uiState.allRecords,
                        liveGuidelines = uiState.liveGuidelines,
                        isArabic = appStrings.isArabic,
                        onOpenSource = { url -> openExternalUrl(context, url) }
                    )
                }
            }

            // Universal multi-field results first: they are the answer to a manual search and must
            // appear above the topic-scoped decks so a search never looks empty.
            val universal = universalSearchState.value
            if (universal != null && !universal.isEmpty) {
                item(span = { GridItemSpan(columns) }, key = "guidelines_universal_search") {
                    com.example.ui.components.UniversalVaultSearchSection(
                        result = universal,
                        isArabic = appStrings.isArabic,
                        liveSearch = liveLiterature,
                        // §2 — previously null, which made every Open button a silent no-op. The
                        // card now resolves DOI/PMID itself and falls back to the local synopsis.
                        onOpenArticle = null
                    )
                }
            }

            item(span = { GridItemSpan(columns) }, key = "guidelines_reference_book_tabs") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (appStrings.isArabic) "المرجع الطبي المعتمد" else "Approved textbook reference",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .testTag("guidelines_book_tabs_row"),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            "HARRISON" to "Harrison",
                            "DAVIDSON" to "Davidson",
                            "MANDELL" to "Mandell",
                            "NELSON" to (if (appStrings.isArabic) "نيلسون للأطفال" else "Nelson Pediatrics")
                        ).forEach { (key, label) ->
                            FilterChip(
                                selected = referenceTabState.value == key,
                                onClick = { referenceTabState.value = key },
                                label = { Text(label, maxLines = 1) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("guidelines_book_tab_${key.lowercase()}")
                            )
                        }
                    }
                    Text(
                        text = when (referenceTabState.value) {
                            "DAVIDSON" -> if (appStrings.isArabic)
                                "ديفيدسون: فشل القلب الحاد، الفشل التنفسي وتفاقم COPD، الإنتان — بطاقات سريرية دون اتصال."
                            else
                                "Davidson: acute heart failure, respiratory failure & COPD exacerbation, sepsis — offline clinical modules."
                            "MANDELL" -> if (appStrings.isArabic)
                                "مانديل: كبسولات الأمراض المعدية والصدمة الإنتانية (10th Ed)."
                            else
                                "Mandell: infectious disease and septic shock capsules (10th Ed)."
                            "NELSON" -> if (appStrings.isArabic)
                                "نيلسون: الجرعات الوزنية للأطفال ومنحنيات الطول التقديرية — تُستدعى آلياً دون 18 سنة."
                            else
                                "Nelson: weight-based paediatric dosing and the height estimates used below 18 y."
                            else -> if (appStrings.isArabic)
                                "هاريسون: البروتوكولات العلاجية المعتمدة (21st Ed)."
                            else
                                "Harrison: approved therapeutic protocols (21st Ed)."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("guidelines_book_tab_caption")
                    )
                    if (referenceTabState.value == "NELSON" && pediatricDeckState.value.isNotEmpty()) {
                        com.example.ui.components.PediatricDosingDeck(
                            drugs = pediatricDeckState.value,
                            isArabic = appStrings.isArabic
                        )
                    }
                    if (globalRegistryState.value.isNotEmpty()) {
                        com.example.ui.components.GlobalRegistrySection(
                            sources = globalRegistryState.value,
                            isArabic = appStrings.isArabic
                        )
                    }
                }
            }

            val vaultTopicCapsules = vaultCapsulesState.value
            if (vaultTopicCapsules != null && !vaultTopicCapsules.isEmpty) {
                item(span = { GridItemSpan(columns) }, key = "guidelines_extended_vault_capsules") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = if (appStrings.isArabic)
                                "أرشيف كبسولات الصادات والتشخيص (Mandell · CURRENT CMDT، دون اتصال)"
                            else
                                "Antimicrobial & diagnostic capsules (Mandell · CURRENT CMDT, offline)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("guidelines_extended_vault_header")
                        )
                        com.example.ui.components.ExtendedVaultCapsuleSections(
                            mandellCapsules = vaultTopicCapsules.mandell,
                            currentCapsules = vaultTopicCapsules.current,
                            isArabic = appStrings.isArabic
                        )
                    }                }
            }

            item(span = { GridItemSpan(columns) }, key = "guidelines_clinical_vault_header") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "${refClinicalStrings.harrisonSectionHeader} (${facetedResultState.value.totalMatches})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("guidelines_clinical_vault_header")
                    )
                    com.example.ui.components.ClinicalFacetedFilterPanel(
                        facets = activeFacetFilter,
                        searchResult = facetedResultState.value,
                        isArabic = appStrings.isArabic,
                        onUpdateFacets = { next ->
                            clinicalScopeState.value = next.scope.name
                            clinicalCategoryState.value = next.categoryTag?.name
                            clinicalSpecialtyState.value = next.specialty.name
                            clinicalRedFlagsState.value = next.hasRedFlagsOnly
                        },
                        testTagPrefix = "guidelines_clinical_scope"
                    )
                }
            }

            if (clinicalPearls.isNotEmpty()) {
                items(
                    items = clinicalPearls,
                    key = { "guide_ckv_${it.id}" }
                ) { pearl ->
                    com.example.ui.components.ClinicalKnowledgePearlCard(
                        pearl = pearl,
                        isArabic = appStrings.isArabic,
                        onOpenAsArticle = { article -> discussionArticleState.value = article }
                    )
                }
            } else if (trimmedProtocolQuery.isNotEmpty()) {
                item(span = { GridItemSpan(columns) }, key = "guidelines_clinical_vault_empty") {
                    val scopeLabel = when (activeClinicalScope) {
                        com.example.domain.model.ClinicalKnowledgeScope.ALL -> if (appStrings.isArabic) "كل المراجع" else "All References"
                        com.example.domain.model.ClinicalKnowledgeScope.HARRISON_VAULT -> refClinicalStrings.harrisonVaultChip
                        com.example.domain.model.ClinicalKnowledgeScope.DAVIDSON_VAULT -> refClinicalStrings.davidsonVaultChip
                        com.example.domain.model.ClinicalKnowledgeScope.MANDELL_INFECTIOUS_VAULT -> refClinicalStrings.mandellVaultChip
                        com.example.domain.model.ClinicalKnowledgeScope.NEONATAL_VENTILATION_VAULT -> refClinicalStrings.neonatalVentilationVaultChip
                        com.example.domain.model.ClinicalKnowledgeScope.BRUNNER_NURSING_VAULT -> "Brunner"
                        com.example.domain.model.ClinicalKnowledgeScope.DIAGNOSTIC_TREATMENT_PROTOCOLS -> refClinicalStrings.diagnosticTreatmentProtocolsChip
                    }
                    Text(
                        text = if (appStrings.isArabic) {
                            "لا توجد نتائج مطابقة للاستعلام \"$trimmedProtocolQuery\" ضمن النطاق ($scopeLabel)."
                        } else {
                            "No matching clinical pearls for \"$trimmedProtocolQuery\" in scope ($scopeLabel)."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("guidelines_clinical_vault_empty")
                    )
                }
            }

            if (respiratoryCapsulesState.value.isNotEmpty()) {
                item(span = { GridItemSpan(columns) }, key = "guidelines_respiratory_capsules_header") {
                    Text(
                        text = if (appStrings.isArabic)
                            "كبسولات محرك المعرفة التنفسية والإرشادات المرجعية (دون اتصال • ${respiratoryCapsulesState.value.size})"
                        else
                            "Offline Respiratory Knowledge & Guideline Capsules (${respiratoryCapsulesState.value.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("guidelines_respiratory_capsules_header")
                    )
                }
                items(
                    items = respiratoryCapsulesState.value,
                    key = { "guide_resp_cap_${it.id}" }
                ) { capsule ->
                    com.example.ui.components.RespiratoryCapsuleCard(
                        capsule = capsule,
                        isArabic = appStrings.isArabic,
                        onOpenAsArticle = { article -> discussionArticleState.value = article }
                    )
                }
            }

            if (uiState.isLoading) {
                item(span = { GridItemSpan(columns) }, key = "registry_loading") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator()
                        Text(
                            text = copy.loadingLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else if (
                uiState.filteredRecords.isEmpty() &&
                !uiState.isSearchingLive &&
                uiState.liveGuidelines.isEmpty() &&
                clinicalPearls.isEmpty() &&
                respiratoryCapsulesState.value.isEmpty() &&
                trimmedProtocolQuery.length < 2 &&
                !uiState.noExactProtocol
            ) {
                item(span = { GridItemSpan(columns) }, key = "registry_empty") {
                    val isEmptyFollowed = uiState.selectedFilter == RegistryFilter.FOLLOWED &&
                        uiState.query.isBlank() &&
                        uiState.errorMessage == null
                    val scopeLabel = when (activeClinicalScope) {
                        com.example.domain.model.ClinicalKnowledgeScope.ALL -> if (appStrings.isArabic) "كل المراجع" else "All References"
                        com.example.domain.model.ClinicalKnowledgeScope.HARRISON_VAULT -> refClinicalStrings.harrisonVaultChip
                        com.example.domain.model.ClinicalKnowledgeScope.DAVIDSON_VAULT -> refClinicalStrings.davidsonVaultChip
                        com.example.domain.model.ClinicalKnowledgeScope.MANDELL_INFECTIOUS_VAULT -> refClinicalStrings.mandellVaultChip
                        com.example.domain.model.ClinicalKnowledgeScope.NEONATAL_VENTILATION_VAULT -> refClinicalStrings.neonatalVentilationVaultChip
                        com.example.domain.model.ClinicalKnowledgeScope.BRUNNER_NURSING_VAULT -> "Brunner"
                        com.example.domain.model.ClinicalKnowledgeScope.DIAGNOSTIC_TREATMENT_PROTOCOLS -> refClinicalStrings.diagnosticTreatmentProtocolsChip
                    }
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("guidelines_empty_state"),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        ),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = if (isEmptyFollowed) Icons.Filled.StarBorder else Icons.AutoMirrored.Filled.MenuBook,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(34.dp)
                            )
                            Text(
                                text = if (isEmptyFollowed) copy.filterFollowed else copy.emptyTitle,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = when {
                                    isEmptyFollowed -> copy.emptyFollowedMessage
                                    uiState.errorMessage != null -> uiState.errorMessage
                                    trimmedProtocolQuery.isNotEmpty() -> if (appStrings.isArabic) {
                                        "لم يتم العثور على إرشادات أو بروتوكولات مطابقة للاستعلام \"$trimmedProtocolQuery\" ضمن النطاق ($scopeLabel)."
                                    } else {
                                        "No guidelines or protocols matched \"$trimmedProtocolQuery\" in ($scopeLabel)."
                                    }
                                    else -> copy.emptyBody
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            OutlinedButton(
                                onClick = onResetFilters,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("guidelines_reset_filters_btn")
                            ) {
                                Text(copy.resetFiltersButton)
                            }
                        }
                    }
                }
            } else if (uiState.filteredRecords.isNotEmpty()) {
                items(
                    items = uiState.filteredRecords,
                    key = { it.id }
                ) { record ->
                    val isFollowed = record.id in uiState.followedIds
                    RegistrySourceCard(
                        record = record,
                        isFollowed = isFollowed,
                        copy = copy,
                        onToggleFollow = { toggleFollow(record.id) },
                        onOpenSource = { url -> openExternalUrl(context, url) }
                    )
                }
            }

            if (uiState.isOfflineFallback) {
                // OFFLINE RESILIENCE: visible, non-blocking notice — the screen keeps rendering
                // the approved local deck instead of an empty/red state.
                item(span = { GridItemSpan(columns) }, key = "guidelines_offline_banner") {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("guidelines_offline_banner"),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CloudOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = copy.offlineBadge,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                                Text(
                                    text = copy.offlineBanner,
                                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                        }
                    }
                }
            }

            if (uiState.noExactProtocol) {
                item(span = { GridItemSpan(columns) }, key = "guidelines_no_exact_protocol") {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("guidelines_no_exact_protocol"),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                    ) {
                        Text(
                            text = copy.noExactProtocolNotice,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            if (uiState.isSearchingLive) {
                item(span = { GridItemSpan(columns) }, key = "live_guidelines_loading") {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("guidelines_live_searching"),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Column {
                                Text(
                                    text = copy.liveGuidelinesShortTitle,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = copy.searchingLiveDatabasesLabel,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            if (uiState.liveGuidelines.isNotEmpty()) {
                item(span = { GridItemSpan(columns) }, key = "live_guidelines_header") {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("guidelines_live_section"),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.MenuBook,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = copy.liveGuidelinesSectionTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = copy.liveLiteratureBadge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusBadge(
                                text = "${uiState.liveGuidelines.size}",
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    }
                }

                itemsIndexed(
                    items = uiState.liveGuidelines,
                    key = { index, article -> "live_${index}_${article.articleKey}" }
                ) { _, article ->
                    LiveGuidelineCard(
                        article = article,
                        copy = copy,
                        onReadGuideline = { url -> openExternalUrl(context, url) }
                    )
                }
            }

            item(span = { GridItemSpan(columns) }, key = "registry_footer") {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("guidelines_footer_disclaimer"),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = copy.showingCountText(uiState.shownCount, uiState.totalCount),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = copy.disclaimerText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item(span = { GridItemSpan(columns) }, key = "guidelines_copyright_footer") {
                CopyrightFooter(showDisclaimer = false)
            }
        }
    }
}

@Composable
private fun RegistryHeaderCard(
    copy: GuidelinesCopy,
    uiState: GuidelinesRegistryUiState
) {
    val headerBrush = Brush.linearGradient(
        colors = listOf(
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
        )
    )
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("guidelines_header_card"),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(headerBrush)
                .padding(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.MenuBook,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .padding(8.dp)
                                .size(22.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = copy.screenTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = copy.screenSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)
                ) {
                    Text(
                        text = copy.showingCountText(uiState.shownCount, uiState.totalCount),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                            .testTag("guidelines_live_count")
                    )
                }

                Text(
                    text = copy.disclaimerText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun RegistryFilterChipItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                text = label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag(testTag)
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RegistrySourceCard(
    record: SourceRegistryRecord,
    isFollowed: Boolean,
    copy: GuidelinesCopy,
    onToggleFollow: () -> Unit,
    onOpenSource: (String) -> Unit
) {
    val host = remember(record.url) { SourceRegistryNormalizer.extractHost(record.url) }
    val metaLine = remember(host, record.specialtyRaw, record.sourceTypeRaw, record.integrationRaw) {
        listOfNotNull(
            host,
            record.specialtyRaw,
            record.sourceTypeRaw,
            record.integrationRaw
        ).distinct().joinToString("  •  ")
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .testTag("registry_card_${record.id}"),
        shape = RoundedCornerShape(14.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = record.nameEn,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!record.nameAr.isNullOrBlank()) {
                        Text(
                            text = record.nameAr,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (metaLine.isNotBlank()) {
                        Text(
                            text = metaLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    IconButton(
                        onClick = onToggleFollow,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("follow_source_${record.id}")
                    ) {
                        Icon(
                            imageVector = if (isFollowed) Icons.Filled.Star else Icons.Filled.StarBorder,
                            contentDescription = if (isFollowed) copy.unfollowAction else copy.followAction,
                            tint = if (isFollowed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                    ) {
                        Text(
                            text = record.id,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = ClinicalMonoFamily),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (record.accessCodes.isEmpty()) {
                    StatusBadge(
                        text = copy.unknownAccessBadge,
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    record.accessCodes.forEach { code ->
                        val (bg, fg) = accessCodeColors(code)
                        StatusBadge(
                            text = code.name,
                            containerColor = bg,
                            contentColor = fg
                        )
                    }
                }

                StatusBadge(
                    text = copy.unverifiedBadge,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (record.noContentUse) {
                NoticeBanner(
                    icon = Icons.Filled.Link,
                    text = copy.noContentUseNotice,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (record.reportedCandidate) {
                NoticeBanner(
                    icon = Icons.Filled.NewReleases,
                    text = copy.reportedCandidateNotice,
                    containerColor = PreprintAmberBg.copy(alpha = 0.75f),
                    contentColor = PreprintAmber
                )
            }

            if (!record.notes.isNullOrBlank() && record.notes == "license not checked") {
                Text(
                    text = record.notes,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            val safeUrl = record.url
            FilledTonalButton(
                onClick = { if (!safeUrl.isNullOrBlank()) onOpenSource(safeUrl) },
                enabled = !safeUrl.isNullOrBlank(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("open_source_${record.id}")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (!safeUrl.isNullOrBlank()) copy.openSourceButton else copy.urlPendingLabel,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun StatusBadge(
    text: String,
    containerColor: Color,
    contentColor: Color
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = containerColor
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun NoticeBanner(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    containerColor: Color,
    contentColor: Color
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = containerColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = contentColor
            )
        }
    }
}

@Composable
private fun accessCodeColors(code: AccessCode): Pair<Color, Color> {
    return when (code) {
        AccessCode.FT, AccessCode.OA -> OpenAccessEmeraldBg to OpenAccessEmerald
        AccessCode.MIX -> PreprintAmberBg to PreprintAmber
        AccessCode.SUB -> UrgentCrimsonBg to UrgentCrimson
        AccessCode.REG, AccessCode.MEM ->
            MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }
}

private fun filterChipText(label: String, count: Int?): String {
    return if (count == null) label else "$label ($count)"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LiveGuidelineCard(
    article: ResearchArticle,
    copy: GuidelinesCopy,
    onReadGuideline: (String) -> Unit
) {
    val yearLabel = remember(article.publicationDate) {
        Regex("\\b(19|20)\\d{2}\\b").find(article.publicationDate)?.value
            ?: article.publicationDate.take(10).ifBlank { "Recent" }
    }
    val targetUrl = remember(article.publisherUrl, article.pdfUrl, article.doi, article.pmid) {
        when {
            article.publisherUrl.isNotBlank() -> article.publisherUrl
            article.pdfUrl.isNotBlank() -> article.pdfUrl
            article.doi.isNotBlank() -> "https://doi.org/${article.doi}"
            article.pmid.isNotBlank() -> "https://pubmed.ncbi.nlm.nih.gov/${article.pmid}/"
            else -> ""
        }
    }

    val context = LocalContext.current
    val registryReady = remember {
        androidx.compose.runtime.mutableStateOf(
            com.alanhar.journal.data.repository.GlobalMedicalRegistryLoader.getCachedOrNull() != null
        )
    }
    LaunchedEffect(Unit) {
        if (!registryReady.value) {
            com.alanhar.journal.data.repository.GlobalMedicalRegistryLoader.loadFromAssetsOnIo(context.applicationContext)
            registryReady.value = true
        }
    }
    val matchedAuthority = remember(
        registryReady.value,
        targetUrl,
        article.journal,
        article.keywords,
        article.contributingSources
    ) {
        if (!registryReady.value) null else {
            com.alanhar.journal.data.repository.GlobalMedicalRegistryLoader.matchAuthorityForArticle(
                articleUrl = targetUrl,
                journalTitle = article.journal,
                meshKeywords = article.keywords + article.contributingSources,
                context = context
            )
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .testTag("live_guideline_card_${article.articleKey}"),
        shape = RoundedCornerShape(14.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (article.isCached) {
                com.example.core.i18n.CachedContentBanner(
                    isArabic = copy.isArabic,
                    lastUpdated = article.cachedAtLabel.ifBlank { yearLabel },
                    testTag = "live_guideline_cached_banner_${article.articleKey}"
                )
            }
            Text(
                text = article.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = listOfNotNull(
                    article.journal.takeIf { it.isNotBlank() },
                    yearLabel.takeIf { it.isNotBlank() }
                ).joinToString("  •  "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            if (matchedAuthority != null) {
                com.example.ui.components.AuthorityVerificationBadge(
                    authority = matchedAuthority,
                    isArabic = copy.isArabic,
                    onOpenUrl = onReadGuideline,
                    testTag = "guideline_authority_badge_${article.articleKey}"
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusBadge(
                    text = article.sourceDatabase.ifBlank { "PubMed" },
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
                if (article.openAccess || article.fullTextAvailable) {
                    StatusBadge(
                        text = "OA",
                        containerColor = OpenAccessEmeraldBg,
                        contentColor = OpenAccessEmerald
                    )
                }
                StatusBadge(
                    text = copy.unverifiedBadge,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            FilledTonalButton(
                onClick = { if (targetUrl.isNotBlank()) onReadGuideline(targetUrl) },
                enabled = targetUrl.isNotBlank(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("read_live_guideline_${article.articleKey}")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (targetUrl.isNotBlank()) copy.readGuidelineButton else copy.urlPendingLabel,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SynthesizedClinicalProtocolCard(
    query: String,
    allRecords: List<SourceRegistryRecord>,
    liveGuidelines: List<ResearchArticle>,
    isArabic: Boolean,
    onOpenSource: (String) -> Unit
) {
    val tokens = remember(query) {
        query.lowercase()
            .split(Regex("[^a-z0-9\\u0600-\\u06FF]+"))
            .filter { it.length >= 2 && it !in setOf("and", "or", "the", "for", "with", "in", "of") }
    }
    // TOPIC-SCOPED SYNTHESIS (anti cross-family leak): the query is canonicalised first
    // ("maycardi infraction" -> "myocardial infarction") and every deck is filtered by family.
    // No `.ifEmpty { take(3) }` filler is allowed here — an unmatched topic must state that no
    // exact protocol is mapped rather than borrowing another disease's protocol.
    val resolvedProfile = remember(query) {
        com.example.core.clinical.ClinicalTopicScopeGuard.resolveTopic(query)    }
    val vaultEntries = remember(resolvedProfile) {
        com.example.domain.clinical.LocalClinicalVault.forTopic(resolvedProfile, limit = 3)
    }
    val matchedGuidelines = remember(query, tokens, vaultEntries) {
        val fromVault = vaultEntries.map { it.toGuidelineRecord() }
        val refs = com.example.domain.taxonomy.MedicalTaxonomy.referenceGuidelinesAndProtocols.filter { g ->
            val haystack = "${g.title} ${g.topic} ${g.recommendations}"
            val textMatch = haystack.contains(query, ignoreCase = true) ||
                tokens.any { tok -> haystack.contains(tok, ignoreCase = true) }
            textMatch && com.example.core.clinical.ClinicalTopicScopeGuard.isTextAllowedForTopic(resolvedProfile, haystack)
        }
        (fromVault + refs).distinctBy { it.id.ifBlank { it.title } }
    }
    val matchedTaxonomyCategories = remember(query, tokens, resolvedProfile) {
        com.example.domain.taxonomy.MedicalTaxonomy.allDefaultCategories.filter { cat ->
            cat.nameEn.contains(query, ignoreCase = true) ||
                cat.nameAr.contains(query, ignoreCase = true) ||
                cat.searchQueryTerms.contains(query, ignoreCase = true) ||
                tokens.any { tok ->
                    cat.nameEn.contains(tok, ignoreCase = true) ||
                        cat.searchQueryTerms.contains(tok, ignoreCase = true)
                }
        }
    }
    if (matchedGuidelines.isEmpty() && matchedTaxonomyCategories.isEmpty() && liveGuidelines.isEmpty()) {
        return
    }
    val matchedSocieties = remember(allRecords, tokens, vaultEntries) {
        val vaultOrganizations = vaultEntries.map { it.organization }
        val core22 = allRecords.filter { rec ->
            rec.sourceTypeRaw?.contains("Society", ignoreCase = true) == true ||
                vaultOrganizations.any { org -> rec.nameEn.contains(org, ignoreCase = true) || org.contains(rec.nameEn, ignoreCase = true) }
        }
        val tokenMatched = core22.filter { rec ->
            tokens.any { tok ->
                rec.nameEn.contains(tok, ignoreCase = true) ||
                    (rec.specialtyRaw?.contains(tok, ignoreCase = true) == true)
            }
        }
        (tokenMatched + core22).distinctBy { it.id }.take(6)
    }
    val noExactProtocol = vaultEntries.isEmpty() && matchedGuidelines.isEmpty()
    // One builder for every external clinical link (see ClinicalDeepLinks): MeSH-aware PubMed queries
    // and WHO's guidance programme, never a newsroom or fact-sheet homepage.
    val pubmedPtUrl = remember(query) {
        com.example.core.search.ClinicalDeepLinks.pubmedGuidelines(query)
    }
    val pubmedMeshUrl = remember(query) {
        com.example.core.search.ClinicalDeepLinks.pubmedMesh(query)
    }
    val whoGuidelinesUrl = remember(query) {
        com.example.core.search.ClinicalDeepLinks.forOrganization("WHO", query)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .testTag("clinical_protocol_synthesis_card"),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.32f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusBadge(
                    text = if (isArabic) "بروتوكول سريري مبني على الدليل (Batch 10 & Batch 2)" else "Evidence-Based Clinical Protocol (PubMed PT + 22 Societies)",
                    containerColor = OpenAccessEmeraldBg,
                    contentColor = OpenAccessEmerald
                )
                matchedSocieties.take(4).forEach { soc ->
                    StatusBadge(
                        text = soc.id,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }

            Text(
                text = if (isArabic) "1. أحدث التحديثات والإرشادات العالمية: $query" else "1. Latest Global Guidelines & Updates: $query",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            matchedTaxonomyCategories.take(3).forEach { cat ->
                Text(
                    text = "• ${cat.nameEn} (${cat.nameAr})",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (noExactProtocol) {
                Text(
                    text = if (isArabic)
                        "لا يوجد بروتوكول مطابق للحالة — يُرجى الرجوع إلى البروتوكول الداعم العام"
                    else
                        "No exact protocol mapped - refer to general supportive protocol",
                    style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.error
                )
            }

            matchedGuidelines.take(3).forEach { g ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "[${g.organization} ${g.publicationYear}] ${g.title}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = g.recommendations,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (g.evidenceCertainty.isNotBlank()) {
                            Text(
                                text = "GRADE / Certainty: ${g.evidenceCertainty}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = ClinicalMonoFamily),
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                }
            }

            val actionableRegimenText = remember(query, matchedGuidelines) {
                val q = query.lowercase()
                when {
                    q.contains("asthma") || q.contains("ربو") ->
                        "• First-Line (GINA Track 1): Low-dose ICS-formoterol (budesonide/formoterol 160/4.5 mcg) as maintenance-and-reliever therapy (MART).\n• Emergency & ICU Regimen: Controlled O2 (SpO2 93-95%), Salbutamol 5 mg + Ipratropium 0.5 mg nebulized q20min x3, IV Methylprednisolone 40-60 mg, IV MgSO4 2 g over 20 min.\n• Targets: Peak Flow >= 80% personal best; if intubated, RR 10-14/min, Vt 6-8 mL/kg PBW, prolonged expiratory phase."
                    q.contains("diabetes") || q.contains("سكري") || q.contains("dka") ->
                        "• First-Line (ADA 2025/2026): Metformin + SGLT2 inhibitor (Empagliflozin/Dapagliflozin) and/or GLP-1 RA for cardiorenal risk reduction (target HbA1c < 7.0%).\n• Acute DKA / HHS ICU Pump Regimen: Hour-1 balanced crystalloid 15-20 mL/kg/hr; verify K+ >= 3.3 mEq/L then start regular insulin IV infusion at 0.1 units/kg/hr.\n• Targets: Add D5W when BG <= 200-250 mg/dL; transition to SC basal insulin with 2-hour IV overlap once anion gap <= 12 mEq/L."
                    q.contains("sepsis") || q.contains("septic") || q.contains("إنتان") || q.contains("انتان") ->
                        "• Hour-1 Bundle (Surviving Sepsis / SCCM): Serum lactate, 2 sets blood cultures, broad-spectrum IV empirical antimicrobials within 60 min.\n• ICU Hemodynamic Pump Regimen: 30 mL/kg balanced crystalloid; First-line vasopressor Norepinephrine 0.05-0.5 mcg/kg/min (target MAP >= 65 mmHg); Second-line Vasopressin 0.03 units/min.\n• Refractory Shock: IV Hydrocortisone 200 mg/day (50 mg q6h)."
                    q.contains("liver") || q.contains("hepatic") || q.contains("cirrhosis") || q.contains("jaundice") || q.contains("كبد") || q.contains("تليف") || q.contains("يرقان") || q.contains("استسقاء") ->
                        "• Cirrhosis & Ascites (EASL/AASLD): Diagnostic paracentesis (SAAG >= 1.1 g/dL, PMN >= 250/mm³ rules in SBP), sodium restriction (< 2 g/day), Spironolactone ± Furosemide, IV Albumin 20% for LVP > 5 L or SBP.\n• Hepatic Encephalopathy: Lactulose titrated to 2–3 soft stools/day + Rifaximin 550 mg BID; correct precipitants (bleed, infection, electrolyte shifts).\n• Variceal Hemorrhage: Terlipressin/Octreotide + Ceftriaxone 1 g IV daily + urgent endoscopy <= 12h."
                    q.contains("ards") || q.contains("ventil") || q.contains("hypoxem") || q.contains("تنفس صناعي") ->
                        "• First-Line Lung-Protective Strategy (ESICM/ATS/SCCM): Tidal volume 4-6 mL/kg PBW, Plateau pressure <= 30 cmH2O, Driving pressure <= 14 cmH2O.\n• Moderate-to-Severe Hypoxemia (PaO2/FiO2 < 150): Prone positioning >= 16 hours/day, higher PEEP titration, conservative fluid strategy.\n• ICU Pump Targets: Analgosedation targeting RASS 0 to -1; daily SBT readiness screening."
                    else -> matchedGuidelines.firstOrNull()?.recommendations
                        ?: if (isArabic) "راجع توصيات الجمعية العلمية المحددة أعلاه لـ \"$query\"." else "Review matched society guideline recommendations above for \"$query\"."
                }
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = OpenAccessEmeraldBg.copy(alpha = 0.72f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = if (isArabic)
                            "2. أنماط المعالجة الفعلية المتدرجة (Actionable Treatment Regimens)"
                        else
                            "2. Actionable Treatment Regimens (First-Line, Alternatives, Emergency & ICU Pump Dosing)",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = OpenAccessEmerald
                    )
                    Text(
                        text = actionableRegimenText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Text(
                text = if (isArabic)
                    "3. أحدث الدراسات المنشورة المرتبطة (Live Verified Studies • ${liveGuidelines.size}):"
                else
                    "3. Live Verified Studies & Practice Guidelines (${liveGuidelines.size}):",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            if (liveGuidelines.isNotEmpty()) {
                liveGuidelines.take(3).forEach { art ->
                    val idRef = buildString {
                        if (art.pmid.isNotBlank()) append("PMID: ${art.pmid} ")
                        if (art.doi.isNotBlank()) append("DOI: ${art.doi}")
                    }.trim().ifBlank { art.sourceDatabase }
                    Text(
                        text = "• ${art.title} (${art.journal}, ${art.publicationDate.take(4)}) [$idRef]",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            FilledTonalButton(
                onClick = { onOpenSource(pubmedPtUrl) },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("open_pubmed_guideline_pt_btn")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (isArabic) "فتح إرشادات PubMed المفلترة [Practice Guideline / Systematic Review]"
                    else "Open PubMed Guideline Filter [Practice Guideline / Systematic Review]",
                    fontWeight = FontWeight.SemiBold
                )
            }

            // Two more destinations, both clinical rather than a newsroom: the MeSH-indexed literature
            // for this disease, and WHO's normative guidance index.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { onOpenSource(pubmedMeshUrl) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("open_pubmed_mesh_btn"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = if (isArabic) "PubMed MeSH" else "PubMed MeSH",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                OutlinedButton(
                    onClick = { onOpenSource(whoGuidelinesUrl) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("open_who_guidelines_btn"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = if (isArabic) "إرشادات منظمة الصحة" else "WHO guidelines",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

