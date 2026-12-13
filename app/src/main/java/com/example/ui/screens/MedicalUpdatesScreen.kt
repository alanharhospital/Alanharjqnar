package com.example.ui.screens

import android.content.Context
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import com.example.domain.model.ResearchArticle
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.i18n.LocalAppStrings
import com.example.data.local.MedicalUpdateEntity
import com.example.data.repository.MedicalUpdatesRepository
import com.example.domain.updates.FollowedTopic
import com.example.domain.updates.MedicalUpdateSource
import com.example.domain.updates.MedicalUpdateStudyType
import com.example.domain.updates.MedicalUpdatesConstants
import com.example.domain.updates.MedicalUpdatesSourceRegistry
import com.example.domain.updates.SourceFetchStatus
import com.example.domain.updates.SourceSyncResult
import com.example.ui.components.CopyrightFooter
import com.example.ui.components.StatusPill
import com.example.ui.components.openExternalUrl
import com.example.ui.theme.HospitalIndigo
import com.example.ui.theme.HospitalIndigoBg
import com.example.ui.theme.OpenAccessEmerald
import com.example.ui.theme.OpenAccessEmeraldBg
import com.example.ui.theme.PreprintAmber
import com.example.ui.theme.PreprintAmberBg
import com.example.ui.theme.UrgentCrimson
import com.example.ui.theme.UrgentCrimsonBg
import com.example.ui.updates.MedicalUpdatesCopy
import com.example.ui.updates.medicalUpdatesCopy
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private class MedicalUpdatesController(
    context: Context,
    private val scope: CoroutineScope
) {
    private val repository = MedicalUpdatesRepository(context.applicationContext)

    val uid: String
        get() = Firebase.auth.currentUser?.uid ?: "local"

    val allUpdates: StateFlow<List<MedicalUpdateEntity>> = repository.observeAllUpdates()
        .stateIn(scope, SharingStarted.WhileSubscribed(5000L), emptyList())
    val guidelines: StateFlow<List<MedicalUpdateEntity>> = repository.observeGuidelines()
        .stateIn(scope, SharingStarted.WhileSubscribed(5000L), emptyList())
    val evidence: StateFlow<List<MedicalUpdateEntity>> = repository.observeEvidence()
        .stateIn(scope, SharingStarted.WhileSubscribed(5000L), emptyList())
    val topics = repository.preferences.topicsState
    val lastSyncMillis = repository.preferences.lastSyncMillis
    val sourceStatuses = repository.preferences.sourceStatuses

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _syncProgress = MutableStateFlow<Pair<Int, Int>?>(null)
    val syncProgress: StateFlow<Pair<Int, Int>?> = _syncProgress.asStateFlow()

    private var activeSyncJob: kotlinx.coroutines.Job? = null

    private val _topicActionError = MutableStateFlow<String?>(null)
    val topicActionError: StateFlow<String?> = _topicActionError.asStateFlow()

    fun onOpened() {
        repository.preferences.refreshForUser(uid)
        repository.ensurePeriodicSyncScheduled()
        if (_isSyncing.value) return
        activeSyncJob = scope.launch {
            val shouldAutoSync = repository.shouldRunInitialForegroundSync(uid)
            if (!shouldAutoSync) {
                repository.ensureAll58DiseasesSeeded()
                return@launch
            }
            _isSyncing.value = true
            _syncProgress.value = 0 to MedicalUpdatesRepository.TOTAL_SPECIALTIES_COUNT
            try {
                repository.syncAllSpecialtiesIfNeededOnOpen(
                    uid = uid,
                    delayBetweenSpecialtiesMs = 340L
                ) { completed, total ->
                    _syncProgress.value = completed to total
                }
            } finally {
                _isSyncing.value = false
                _syncProgress.value = null
            }
        }
    }

    fun triggerSync() {
        if (_isSyncing.value) return
        activeSyncJob = scope.launch {
            _isSyncing.value = true
            _syncProgress.value = 0 to MedicalUpdatesRepository.TOTAL_SPECIALTIES_COUNT
            try {
                repository.syncAllSpecialties(uid) { completed, total ->
                    _syncProgress.value = completed to total
                }
            } finally {
                _isSyncing.value = false
                _syncProgress.value = null
            }
        }
    }

    fun cancelSync() {
        activeSyncJob?.cancel()
        activeSyncJob = null
        _isSyncing.value = false
        _syncProgress.value = null
    }

    fun markOpened(id: String) {
        scope.launch {
            repository.markOpened(id)
        }
    }

    fun addTopic(label: String, query: String, guidelinesOnly: Boolean, isFromTaxonomy: Boolean): Boolean {
        val result = repository.preferences.addTopic(
            uid = uid,
            label = label,
            rawQuery = query,
            guidelinesOnly = guidelinesOnly,
            isFromTaxonomy = isFromTaxonomy
        )
        return result.fold(
            onSuccess = {
                _topicActionError.value = null
                true
            },
            onFailure = { err ->
                _topicActionError.value = err.message
                false
            }
        )
    }

    fun toggleEnabled(topicId: String) {
        _topicActionError.value = null
        repository.preferences.toggleTopicEnabled(uid, topicId)
    }

    fun toggleGuidelinesOnly(topicId: String) {
        _topicActionError.value = null
        repository.preferences.toggleTopicGuidelinesOnly(uid, topicId)
    }

    fun removeTopic(topicId: String) {
        _topicActionError.value = null
        repository.preferences.removeTopic(uid, topicId)
    }

    fun clearTopicError() {
        _topicActionError.value = null
    }

    fun quickAddSuggestions(): List<Triple<String, String, String>> =
        repository.all58TaxonomyDiseases()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MedicalUpdatesScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val appStrings = LocalAppStrings.current
    val copy = remember(appStrings.isArabic) { medicalUpdatesCopy(appStrings.isArabic) }
    val scope = rememberCoroutineScope()
    val controller = remember(context) { MedicalUpdatesController(context.applicationContext, scope) }

    LaunchedEffect(controller) {
        controller.onOpened()
    }

    val allUpdates by controller.allUpdates.collectAsStateWithLifecycle()
    val guidelineUpdates by controller.guidelines.collectAsStateWithLifecycle()
    val evidenceUpdates by controller.evidence.collectAsStateWithLifecycle()
    val topics by controller.topics.collectAsStateWithLifecycle()
    val lastSyncMillis by controller.lastSyncMillis.collectAsStateWithLifecycle()
    val sourceStatuses by controller.sourceStatuses.collectAsStateWithLifecycle()
    val isSyncing by controller.isSyncing.collectAsStateWithLifecycle()
    val syncProgress by controller.syncProgress.collectAsStateWithLifecycle()
    val topicActionError by controller.topicActionError.collectAsStateWithLifecycle()

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var selectedTopicFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var diseaseSearchQuery by rememberSaveable { mutableStateOf("") }
    var discussionArticle by remember { mutableStateOf<ResearchArticle?>(null) }

    if (discussionArticle != null) {
        PaperDiscussionScreen(
            article = discussionArticle!!,
            onBack = { discussionArticle = null }
        )
        return
    }

    var customLabel by rememberSaveable { mutableStateOf("") }
    var customQuery by rememberSaveable { mutableStateOf("") }
    var customGuidelinesOnly by rememberSaveable { mutableStateOf(false) }
    var showSocietiesPanel by rememberSaveable { mutableStateOf(true) }

    val tabs = listOf(copy.tabLatest, copy.tabEvidence, copy.tabMyTopics)
    val safeTab = selectedTab.coerceIn(0, tabs.lastIndex)

    Column(modifier = Modifier.fillMaxSize().testTag("medical_updates_screen")) {
        // Header bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("medical_updates_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = copy.backContentDesc)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = copy.screenTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = copy.screenSubtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (isSyncing) {
                    val progressLabel = syncProgress?.let { (done, total) -> "$done/$total" } ?: "0/58"
                    OutlinedButton(
                        onClick = { controller.cancelSync() },
                        modifier = Modifier.testTag("medical_updates_cancel_sync_button")
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (appStrings.isArabic) "تحديث ($progressLabel) • إلغاء" else "Syncing ($progressLabel) • Cancel"
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = { controller.triggerSync() },
                        modifier = Modifier.testTag("medical_updates_refresh_button")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(copy.refresh)
                    }
                }
            }
        }

        ScrollableTabRow(
            selectedTabIndex = safeTab,
            edgePadding = 12.dp
        ) {
            tabs.forEachIndexed { idx, label ->
                Tab(
                    selected = safeTab == idx,
                    onClick = { selectedTab = idx },
                    text = { Text(label) },
                    modifier = Modifier.testTag("medical_updates_tab_$idx")
                )
            }
        }

        val failedSources = remember(sourceStatuses) {
            sourceStatuses.filter { it.status == SourceFetchStatus.FAILED }
        }
        // OFFLINE RESILIENCE: when every source failed (HTTP 503 / no connectivity) the screen must
        // switch to a calm offline notice plus the approved local deck instead of a red error block.
        val isFullyOffline = sourceStatuses.isNotEmpty() && failedSources.size == sourceStatuses.size

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Disclaimer banner
            item(key = "disclaimer_banner") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    modifier = Modifier.fillMaxWidth().testTag("medical_updates_disclaimer")
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = copy.disclaimer,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }

            // Sync metadata + Per-source status chips + failed-source warning banner
            item(key = "source_status_panel") {
                SourceStatusCard(
                    copy = copy,
                    lastSyncMillis = lastSyncMillis,
                    sourceStatuses = sourceStatuses,
                    failedSources = failedSources,
                    isFullyOffline = isFullyOffline
                )
            }

            // Instant search across all 58 diseases & medical updates
            item(key = "disease_instant_search_bar") {
                OutlinedTextField(
                    value = diseaseSearchQuery,
                    onValueChange = { diseaseSearchQuery = it },
                    label = {
                        Text(
                            if (appStrings.isArabic) "بحث فوري في 58 تخصصاً ومرضاً والتحديثات الطبية..."
                            else "Instant search across all 58 diseases, specialties & updates..."
                        )
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("medical_updates_disease_search_input")
                )
            }

            if (safeTab in 0..1 && topics.isNotEmpty()) {
                item(key = "topic_filter_row") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = selectedTopicFilter == null,
                                onClick = { selectedTopicFilter = null },
                                label = { Text(copy.allTopicsChip) }
                            )
                        }
                        items(topics, key = { "filter_${it.id}" }) { topic ->
                            FilterChip(
                                selected = selectedTopicFilter == topic.label,
                                onClick = {
                                    selectedTopicFilter =
                                        if (selectedTopicFilter == topic.label) null else topic.label
                                },
                                label = { Text(topic.label) }
                            )
                        }
                    }
                }
            }

            when (safeTab) {
                0 -> {
                    val filtered = filterByTopic(allUpdates, selectedTopicFilter, diseaseSearchQuery)
                    if (topics.isEmpty() && filtered.isEmpty()) {
                        item(key = "empty_no_topics") {
                            EmptyUpdatesCard(
                                title = copy.emptyNoTopicsTitle,
                                body = copy.emptyNoTopicsBody,
                                buttonText = copy.goToMyTopics,
                                onAction = { selectedTab = 2 }
                            )
                        }
                    } else if (filtered.isEmpty()) {
                        item(key = "empty_latest") {
                            EmptyUpdatesCard(
                                title = copy.emptyNoItemsTitle,
                                body = if (isFullyOffline) copy.offlineEmptyNotice else copy.emptyNoItemsBody,
                                buttonText = copy.refresh,
                                onAction = { controller.triggerSync() },
                                actionEnabled = !isSyncing
                            )
                        }
                    } else {
                        items(filtered, key = { "latest_${it.id}" }) { item ->
                            MedicalUpdateCard(
                                item = item,
                                copy = copy,
                                onOpen = {
                                    controller.markOpened(item.id)
                                    val url = resolveItemUrl(item)
                                    if (url.isNotBlank()) openExternalUrl(context, url)
                                },
                                onOpenDiscussion = { discussionArticle = it }
                            )
                        }
                    }
                }
                1 -> {
                    val filtered = filterByTopic(evidenceUpdates, selectedTopicFilter, diseaseSearchQuery)
                    if (topics.isEmpty() && filtered.isEmpty()) {
                        item(key = "empty_evidence_no_topics") {
                            EmptyUpdatesCard(
                                title = copy.emptyNoTopicsTitle,
                                body = copy.emptyNoTopicsBody,
                                buttonText = copy.goToMyTopics,
                                onAction = { selectedTab = 2 }
                            )
                        }
                    } else if (filtered.isEmpty()) {
                        item(key = "empty_evidence") {
                            EmptyUpdatesCard(
                                title = copy.emptyNoItemsTitle,
                                body = if (isFullyOffline) copy.offlineEmptyNotice else copy.emptyNoItemsBody,
                                buttonText = copy.refresh,
                                onAction = { controller.triggerSync() },
                                actionEnabled = !isSyncing
                            )
                        }
                    } else {
                        items(filtered, key = { "evid_${it.id}" }) { item ->
                            MedicalUpdateCard(
                                item = item,
                                copy = copy,
                                onOpen = {
                                    controller.markOpened(item.id)
                                    val url = resolveItemUrl(item)
                                    if (url.isNotBlank()) openExternalUrl(context, url)
                                },
                                onOpenDiscussion = { discussionArticle = it }
                            )
                        }
                    }
                }
                2 -> {
                    item(key = "topics_header_and_form") {
                        MyTopicsAddFormCard(
                            copy = copy,
                            topicsCount = topics.size,
                            labelValue = customLabel,
                            onLabelChange = { customLabel = it },
                            queryValue = customQuery,
                            onQueryChange = {
                                if (it.length <= MedicalUpdatesConstants.MAX_TOPIC_QUERY_LENGTH) {
                                    customQuery = it
                                    controller.clearTopicError()
                                }
                            },
                            guidelinesOnly = customGuidelinesOnly,
                            onGuidelinesOnlyChange = { customGuidelinesOnly = it },
                            errorText = topicActionError,
                            onAddTopic = {
                                val added = controller.addTopic(
                                    label = customLabel,
                                    query = customQuery,
                                    guidelinesOnly = customGuidelinesOnly,
                                    isFromTaxonomy = false
                                )
                                if (added) {
                                    customLabel = ""
                                    customQuery = ""
                                    customGuidelinesOnly = false
                                }
                            }
                        )
                    }

                    items(topics, key = { "topic_${it.id}" }) { topic ->
                        FollowedTopicRowCard(
                            topic = topic,
                            copy = copy,
                            onToggleEnabled = { controller.toggleEnabled(topic.id) },
                            onToggleGuidelinesOnly = { controller.toggleGuidelinesOnly(topic.id) },
                            onRemove = { controller.removeTopic(topic.id) }
                        )
                    }

                    item(key = "quick_add_specialties") {
                        QuickAddSpecialtiesCard(
                            copy = copy,
                            existingTopics = topics,
                            suggestions = controller.quickAddSuggestions(),
                            searchFilter = diseaseSearchQuery,
                            onQuickAdd = { label, query ->
                                controller.addTopic(
                                    label = label,
                                    query = query,
                                    guidelinesOnly = false,
                                    isFromTaxonomy = true
                                )
                            }
                        )
                    }
                }
            }

            item(key = "medical_updates_copyright_footer") {
                CopyrightFooter(testTag = "medical_updates_copyright_footer")
            }
        }
    }
}

private fun filterByTopic(
    items: List<MedicalUpdateEntity>,
    topicLabel: String?,
    searchQuery: String = ""
): List<MedicalUpdateEntity> {
    val byTopic = if (topicLabel.isNullOrBlank()) {
        items
    } else {
        items.filter { entity ->
            entity.topicKeys.split(",")
                .map { it.trim() }
                .any { it.equals(topicLabel, ignoreCase = true) }
        }
    }
    val q = searchQuery.trim()
    if (q.isEmpty()) return byTopic
    return byTopic.filter { entity ->
        entity.title.contains(q, ignoreCase = true) ||
            entity.topicKeys.contains(q, ignoreCase = true) ||
            entity.journalOrSource.contains(q, ignoreCase = true) ||
            entity.authors.contains(q, ignoreCase = true)
    }
}

private fun resolveItemUrl(item: MedicalUpdateEntity): String {
    return when {
        item.url.isNotBlank() -> item.url
        item.doi.isNotBlank() -> "https://doi.org/${item.doi}"
        item.pmid.isNotBlank() -> "https://pubmed.ncbi.nlm.nih.gov/${item.pmid}/"
        else -> ""
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SourceStatusCard(
    copy: MedicalUpdatesCopy,
    lastSyncMillis: Long,
    sourceStatuses: List<SourceSyncResult>,
    failedSources: List<SourceSyncResult>,
    isFullyOffline: Boolean = false
) {
    val formattedTime = remember(lastSyncMillis, copy.neverSynced) {
        if (lastSyncMillis <= 0L) copy.neverSynced
        else SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(lastSyncMillis))
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "${copy.lastUpdatedLabel} $formattedTime",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (sourceStatuses.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    sourceStatuses.forEach { src ->
                        val (bg, fg) = when (src.status) {
                            SourceFetchStatus.OK -> OpenAccessEmeraldBg to OpenAccessEmerald
                            SourceFetchStatus.EMPTY -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
                            SourceFetchStatus.FAILED -> UrgentCrimsonBg to UrgentCrimson
                        }
                        val labelStatus = if (src.status == SourceFetchStatus.EMPTY && src.reason.contains("NOT VERIFIED", ignoreCase = true)) {
                            copy.notVerifiedStatusLabel
                        } else {
                            src.status.name
                        }
                        val countSuffix = if (src.itemCount > 0) " (${src.itemCount})" else ""
                        StatusPill(
                            text = "${src.displayName}: $labelStatus$countSuffix",
                            containerColor = bg,
                            contentColor = fg
                        )
                    }
                }
            }

            if (isFullyOffline) {
                // Calm, actionable offline notice — no red "everything failed" wall.
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("medical_updates_offline_banner")
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CloudOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = copy.offlineBadge,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                        Text(
                            text = copy.offlineBanner,
                            style = MaterialTheme.typography.bodySmall.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Content),
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }
            } else if (failedSources.isNotEmpty()) {
                Surface(
                    color = UrgentCrimsonBg,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Warning,
                                contentDescription = null,
                                tint = UrgentCrimson,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = copy.failedSourcesBannerTitle,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = UrgentCrimson
                            )
                        }
                        failedSources.forEach { fail ->
                            Text(
                                text = "${fail.displayName}: ${fail.reason}",
                                style = MaterialTheme.typography.bodySmall,
                                color = UrgentCrimson
                            )
                        }
                        Text(
                            text = copy.partialSourceNote,
                            style = MaterialTheme.typography.labelSmall,
                            color = UrgentCrimson
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyUpdatesCard(
    title: String,
    body: String,
    buttonText: String,
    onAction: () -> Unit,
    actionEnabled: Boolean = true
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(text = body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = onAction, enabled = actionEnabled) {
                Text(buttonText)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MedicalUpdateCard(
    item: MedicalUpdateEntity,
    copy: MedicalUpdatesCopy,
    onOpen: () -> Unit,
    onOpenDiscussion: (ResearchArticle) -> Unit
) {
    val studyType = remember(item.studyType) { MedicalUpdateStudyType.fromStorage(item.studyType) }
    val resolvedUrl = remember(item) { resolveItemUrl(item) }
    val cachedArticle = remember(item) { com.example.core.i18n.HardenCacheStrings.toCachedResearchArticle(item) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .clickable(enabled = resolvedUrl.isNotBlank()) { onOpen() }
            .testTag("medical_update_card_${item.id.take(12)}"),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusPill(
                    text = if (copy.isArabic) com.example.core.i18n.HardenCacheStrings.CACHED_BADGE_AR else com.example.core.i18n.HardenCacheStrings.CACHED_BADGE_EN,
                    containerColor = PreprintAmberBg,
                    contentColor = PreprintAmber
                )
                if (item.isNew) {
                    StatusPill(
                        text = copy.newBadge,
                        containerColor = HospitalIndigoBg,
                        contentColor = HospitalIndigo
                    )
                }
                if (item.isRetractionFlag) {
                    StatusPill(
                        text = copy.retractedBadge,
                        containerColor = UrgentCrimsonBg,
                        contentColor = UrgentCrimson,
                        icon = Icons.Filled.Warning
                    )
                }
                val (typeBg, typeFg) = when (studyType) {
                    MedicalUpdateStudyType.GUIDELINE -> OpenAccessEmeraldBg to OpenAccessEmerald
                    MedicalUpdateStudyType.RCT, MedicalUpdateStudyType.EVIDENCE_SYNTHESIS ->
                        HospitalIndigoBg to HospitalIndigo
                    MedicalUpdateStudyType.REVIEW -> PreprintAmberBg to PreprintAmber
                    MedicalUpdateStudyType.OTHER ->
                        MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
                }
                StatusPill(
                    text = if (copy.isArabic) studyType.labelAr else studyType.labelEn,
                    containerColor = typeBg,
                    contentColor = typeFg
                )
            }

            Text(
                text = item.title,
                style = MaterialTheme.typography.titleSmall.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Content),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (item.authors.isNotBlank()) {
                Text(
                    text = item.authors,
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Content),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val dateSuffix = if (item.publishedDate.isNotBlank()) " • ${item.publishedDate}" else ""
                Text(
                    text = "${item.journalOrSource}$dateSuffix",
                    style = MaterialTheme.typography.labelMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Content),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(
                        onClick = { onOpenDiscussion(cachedArticle) },
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("medical_update_discuss_${item.id.take(8)}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = if (copy.isArabic) "مناقشة بالذكاء الاصطناعي" else "AI Discussion",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (resolvedUrl.isNotBlank()) {
                        IconButton(
                            onClick = onOpen,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = copy.openSourceAction,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            if (item.doi.isNotBlank()) {
                Text(
                    text = "${copy.doiLabel} ${item.doi}",
                    style = MaterialTheme.typography.labelSmall.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Content),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun LinkOnlyDirectoryCard(
    copy: MedicalUpdatesCopy,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onOpenLink: (MedicalUpdateSource) -> Unit
) {
    val portals = remember { MedicalUpdatesSourceRegistry.linkOnlySources.filter { it.isClinicalPortal } }
    val societies = remember { MedicalUpdatesSourceRegistry.linkOnlySources.filter { !it.isClinicalPortal } }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggleExpand() },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = copy.societiesHeader,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = copy.societiesSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onToggleExpand,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = null
                    )
                }
            }

            if (expanded) {
                HorizontalDivider()
                Text(
                    text = copy.clinicalPortalsSection,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                portals.forEach { portal ->
                    LinkOnlyRow(source = portal, copy = copy, onOpen = { onOpenLink(portal) })
                }

                HorizontalDivider()
                Text(
                    text = copy.societiesSection,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                societies.forEach { society ->
                    LinkOnlyRow(source = society, copy = copy, onOpen = { onOpenLink(society) })
                }
            }
        }
    }
}

@Composable
private fun LinkOnlyRow(
    source: MedicalUpdateSource,
    copy: MedicalUpdatesCopy,
    onOpen: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpen() }
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = source.displayName, style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = source.baseUrl,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                if (source.verifiedAtRuntime != true) {
                    StatusPill(
                        text = copy.notVerifiedBadge,
                        containerColor = PreprintAmberBg,
                        contentColor = PreprintAmber
                    )
                }
            }
        }
        IconButton(
            onClick = onOpen,
            modifier = Modifier.minimumInteractiveComponentSize()
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                contentDescription = copy.openSourceAction,
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun MyTopicsAddFormCard(
    copy: MedicalUpdatesCopy,
    topicsCount: Int,
    labelValue: String,
    onLabelChange: (String) -> Unit,
    queryValue: String,
    onQueryChange: (String) -> Unit,
    guidelinesOnly: Boolean,
    onGuidelinesOnlyChange: (Boolean) -> Unit,
    errorText: String?,
    onAddTopic: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = copy.addTopicHeader,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                StatusPill(
                    text = "${copy.topicsCountLabel} $topicsCount / ${MedicalUpdatesConstants.MAX_FOLLOWED_TOPICS}",
                    containerColor = HospitalIndigoBg,
                    contentColor = HospitalIndigo
                )
            }

            OutlinedTextField(
                value = labelValue,
                onValueChange = onLabelChange,
                label = { Text(copy.topicLabelHint) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("medical_updates_topic_label_input")
            )

            OutlinedTextField(
                value = queryValue,
                onValueChange = onQueryChange,
                label = { Text(copy.topicQueryHint) },
                supportingText = {
                    Text("${queryValue.length} / ${MedicalUpdatesConstants.MAX_TOPIC_QUERY_LENGTH}")
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("medical_updates_topic_query_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = copy.guidelinesOnlyLabel, style = MaterialTheme.typography.bodySmall)
                Switch(checked = guidelinesOnly, onCheckedChange = onGuidelinesOnlyChange)
            }

            if (!errorText.isNullOrBlank()) {
                Text(
                    text = errorText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Button(
                onClick = onAddTopic,
                enabled = queryValue.isNotBlank() && topicsCount < MedicalUpdatesConstants.MAX_FOLLOWED_TOPICS,
                modifier = Modifier.fillMaxWidth().testTag("medical_updates_add_topic_button")
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(copy.addTopicButton)
            }
        }
    }
}

@Composable
private fun FollowedTopicRowCard(
    topic: FollowedTopic,
    copy: MedicalUpdatesCopy,
    onToggleEnabled: () -> Unit,
    onToggleGuidelinesOnly: () -> Unit,
    onRemove: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = topic.label,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = topic.query,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = copy.deleteTopicDesc,
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = topic.guidelinesOnly,
                    onClick = onToggleGuidelinesOnly,
                    label = { Text(copy.guidelinesOnlyLabel) }
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(copy.enabledLabel, style = MaterialTheme.typography.labelMedium)
                    Switch(checked = topic.enabled, onCheckedChange = { onToggleEnabled() })
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickAddSpecialtiesCard(
    copy: MedicalUpdatesCopy,
    existingTopics: List<FollowedTopic>,
    suggestions: List<Triple<String, String, String>>,
    searchFilter: String = "",
    onQuickAdd: (String, String) -> Unit
) {
    val existingLabels = remember(existingTopics) {
        existingTopics.map { it.label.lowercase() }.toSet()
    }
    val filteredSuggestions = remember(suggestions, searchFilter) {
        val q = searchFilter.trim()
        if (q.isEmpty()) {
            suggestions
        } else {
            suggestions.filter { (enLabel, arLabel, query) ->
                enLabel.contains(q, ignoreCase = true) ||
                    arLabel.contains(q, ignoreCase = true) ||
                    query.contains(q, ignoreCase = true)
            }
        }
    }
    Card(
        modifier = Modifier.fillMaxWidth().testTag("all_58_diseases_card"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "${copy.quickAddHeader} (${filteredSuggestions.size} / ${suggestions.size})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = copy.quickAddSubtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                filteredSuggestions.forEach { (enLabel, arLabel, query) ->
                    val displayLabel = if (copy.isArabic) arLabel else enLabel
                    val alreadyAdded = enLabel.lowercase() in existingLabels || arLabel.lowercase() in existingLabels
                    FilterChip(
                        selected = alreadyAdded,
                        onClick = {
                            if (!alreadyAdded) {
                                onQuickAdd(displayLabel, query)
                            }
                        },
                        leadingIcon = if (alreadyAdded) {
                            { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else {
                            { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        },
                        label = { Text(displayLabel) }
                    )
                }
            }
        }
    }
}
