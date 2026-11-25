package com.example.ui.guidelines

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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.i18n.LocalAppStrings
import com.example.domain.model.ResearchArticle
import com.example.domain.registry.AccessCode
import com.example.domain.registry.SourceRegistryNormalizer
import com.example.domain.registry.SourceRegistryRecord
import com.example.ui.components.CopyrightFooter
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
    val toggleFollow = onToggleFollow ?: uiState.onToggleFollowAction

    LaunchedEffect(context, uiState.onBindContextAction) {
        uiState.onBindContextAction(context)
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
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
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("guidelines_search_input")
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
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
            } else if (uiState.filteredRecords.isEmpty() && !uiState.isSearchingLive && uiState.liveGuidelines.isEmpty()) {
                item(span = { GridItemSpan(columns) }, key = "registry_empty") {
                    val isEmptyFollowed = uiState.selectedFilter == RegistryFilter.FOLLOWED &&
                        uiState.query.isBlank() &&
                        uiState.errorMessage == null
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
            } else if (!uiState.isSearchingLive && uiState.liveSearchError != null && uiState.query.trim().length >= 2) {
                item(span = { GridItemSpan(columns) }, key = "live_guidelines_error") {
                    NoticeBanner(
                        icon = Icons.Filled.Info,
                        text = "${copy.liveSearchErrorPrefix} ${uiState.liveSearchError}",
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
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
            .testTag("registry_card_${record.id}"),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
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

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("live_guideline_card_${article.articleKey}"),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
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

