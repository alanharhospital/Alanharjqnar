package com.example.ui.guidelines

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.registry.CuratedClinicalTopicsCatalog
import com.example.domain.registry.LiveGuidelineResult
import com.example.ui.theme.ClinicalMonoFamily
import com.example.ui.theme.OpenAccessEmerald
import com.example.ui.theme.OpenAccessEmeraldBg
import com.example.ui.theme.PreprintAmber
import com.example.ui.theme.PreprintAmberBg
import com.example.ui.theme.UrgentCrimson
import com.example.ui.theme.UrgentCrimsonBg
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyGridScope.guidelinesTopicsAndLiveItems(
    columns: Int,
    copy: GuidelinesCopy,
    uiState: GuidelinesRegistryUiState,
    customTopicInput: String,
    onCustomTopicInputChange: (String) -> Unit,
    onFollowTopic: (String) -> Unit,
    onToggleTopicFollow: (String) -> Unit,
    onSelectAndSearchTopic: (String) -> Unit,
    onRetryLiveSearch: () -> Unit,
    onToggleSourceFollow: (String) -> Unit,
    onOpenSource: (String) -> Unit
) {
    item(span = { GridItemSpan(columns) }, key = "topics_custom_input_card") {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("guidelines_topics_input_card"),
            shape = RoundedCornerShape(16.dp),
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
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = copy.topicsSectionTitle,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = copy.topicsSectionSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    StatusBadge(
                        text = copy.unlimitedBadge,
                        containerColor = OpenAccessEmeraldBg,
                        contentColor = OpenAccessEmerald
                    )
                }

                OutlinedTextField(
                    value = customTopicInput,
                    onValueChange = onCustomTopicInputChange,
                    label = {
                        Text(
                            text = copy.customTopicLabel,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (customTopicInput.isNotEmpty()) {
                            IconButton(
                                onClick = { onCustomTopicInputChange("") },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Filled.Clear, contentDescription = copy.clearSearchDesc)
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("guidelines_custom_topic_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            val clean = customTopicInput.trim()
                            if (clean.isNotEmpty()) {
                                onSelectAndSearchTopic(clean)
                            }
                        },
                        enabled = customTopicInput.isNotBlank(),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("guidelines_topic_search_live_btn")
                    ) {
                        Icon(Icons.Filled.Public, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(copy.searchLiveButton, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = {
                            val clean = customTopicInput.trim()
                            if (clean.isNotEmpty()) {
                                onFollowTopic(clean)
                                onCustomTopicInputChange("")
                            }
                        },
                        enabled = customTopicInput.isNotBlank(),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("guidelines_topic_follow_btn")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(copy.followTopicButton, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }

    // User's Unlimited Followed Clinical Topics
    item(span = { GridItemSpan(columns) }, key = "topics_followed_card") {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("guidelines_followed_topics_card"),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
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
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${copy.myFollowedTopicsTitle} (${uiState.followedTopics.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    StatusBadge(
                        text = copy.unlimitedBadge,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }

                if (uiState.followedTopics.isEmpty()) {
                    Text(
                        text = copy.noFollowedTopicsHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        uiState.followedTopics.forEach { topic ->
                            val curated = CuratedClinicalTopicsCatalog.findByKeyOrLabel(topic)
                            val displayLabel = if (curated != null) {
                                if (copy.isArabic) curated.labelAr else curated.labelEn
                            } else {
                                topic
                            }
                            TopicStarChip(
                                label = displayLabel,
                                selected = uiState.selectedTopic.equals(topic, ignoreCase = true),
                                followed = true,
                                copy = copy,
                                onSelect = { onSelectAndSearchTopic(topic) },
                                onToggleFollow = { onToggleTopicFollow(topic) },
                                testTag = "followed_topic_chip_${topic.lowercase(Locale.ROOT).take(16)}"
                            )
                        }
                    }
                }
            }
        }
    }

    // Curated Specialty / Topic Quick Chips
    item(span = { GridItemSpan(columns) }, key = "topics_curated_card") {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("guidelines_curated_topics_card"),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = copy.curatedTopicsTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CuratedClinicalTopicsCatalog.topics.forEach { curated ->
                        val isFollowed = uiState.followedTopics.any {
                            it.equals(curated.key, ignoreCase = true) ||
                                it.equals(curated.labelEn, ignoreCase = true) ||
                                it.equals(curated.labelAr, ignoreCase = true)
                        }
                        val isSelected = uiState.selectedTopic.equals(curated.key, ignoreCase = true) ||
                            uiState.selectedTopic.equals(curated.labelEn, ignoreCase = true)
                        TopicStarChip(
                            label = if (copy.isArabic) curated.labelAr else curated.labelEn,
                            selected = isSelected,
                            followed = isFollowed,
                            copy = copy,
                            onSelect = { onSelectAndSearchTopic(curated.key) },
                            onToggleFollow = { onToggleTopicFollow(curated.key) },
                            testTag = "curated_topic_${curated.key.lowercase(Locale.ROOT).replace(" ", "_")}"
                        )
                    }
                }
            }
        }
    }

    if (uiState.selectedTopic.isBlank()) {
        item(span = { GridItemSpan(columns) }, key = "topics_select_prompt") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                )
            ) {
                Text(
                    text = copy.liveSearchPromptHint,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(18.dp)
                )
            }
        }
    } else {
        // 1) Matching Organizations from the 228-source registry
        item(span = { GridItemSpan(columns) }, key = "topics_matching_orgs_header") {
            Text(
                text = "${copy.matchingOrgsTitle} (${uiState.matchingTopicRecords.size})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        if (uiState.matchingTopicRecords.isEmpty()) {
            item(span = { GridItemSpan(columns) }, key = "topics_matching_orgs_empty") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                    )
                ) {
                    Text(
                        text = copy.noMatchingOrgsHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        } else {
            items(
                items = uiState.matchingTopicRecords,
                key = { "topic_org_${it.id}" }
            ) { record ->
                val isFollowed = record.id.uppercase(Locale.ROOT) in uiState.followedSourceIds
                SourceRegistryCard(
                    record = record,
                    isFollowed = isFollowed,
                    copy = copy,
                    onToggleFollow = { onToggleSourceFollow(record.id) },
                    onOpenSource = onOpenSource
                )
            }
        }

        // 2) On-Demand Live Guidelines (PubMed / Europe PMC)
        item(span = { GridItemSpan(columns) }, key = "topics_live_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${copy.liveLiteratureTitle}: ${uiState.selectedTopic}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                IconButton(
                    onClick = onRetryLiveSearch,
                    enabled = !uiState.isLiveSearchLoading,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("guidelines_live_retry_btn")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = copy.retryLiveSearch
                    )
                }
            }
        }

        when {
            uiState.isLiveSearchLoading -> {
                item(span = { GridItemSpan(columns) }, key = "topics_live_loading") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator()
                        Text(
                            text = copy.liveSearchLoading,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            !uiState.liveSearchError.isNullOrBlank() -> {
                item(span = { GridItemSpan(columns) }, key = "topics_live_error") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("guidelines_live_error_card"),
                        colors = CardDefaults.cardColors(containerColor = UrgentCrimsonBg)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Filled.Warning, contentDescription = null, tint = UrgentCrimson)
                                Text(
                                    text = uiState.liveSearchError,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = UrgentCrimson
                                )
                            }
                            OutlinedButton(
                                onClick = onRetryLiveSearch,
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Text(copy.retryLiveSearch)
                            }
                        }
                    }
                }
            }
            uiState.liveGuidelineResults.isEmpty() -> {
                item(span = { GridItemSpan(columns) }, key = "topics_live_empty") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                        )
                    ) {
                        Text(
                            text = copy.liveSearchEmpty,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }
            else -> {
                items(
                    items = uiState.liveGuidelineResults,
                    key = { "live_${it.id}" }
                ) { result ->
                    LiveGuidelineCard(
                        result = result,
                        copy = copy,
                        onOpenSource = onOpenSource
                    )
                }
            }
        }
    }
}

@Composable
private fun TopicStarChip(
    label: String,
    selected: Boolean,
    followed: Boolean,
    copy: GuidelinesCopy,
    onSelect: () -> Unit,
    onToggleFollow: () -> Unit,
    testTag: String
) {
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    }
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val borderColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f)
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag(testTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 10.dp, end = 2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clickable(onClick = onSelect)
                    .padding(vertical = 10.dp, horizontal = 4.dp)
            )
            IconButton(
                onClick = onToggleFollow,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = if (followed) Icons.Filled.Star else Icons.Filled.StarBorder,
                    contentDescription = if (followed) copy.unfollowTopicDesc else copy.followTopicDesc,
                    tint = if (followed) PreprintAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LiveGuidelineCard(
    result: LiveGuidelineResult,
    copy: GuidelinesCopy,
    onOpenSource: (String) -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("live_guideline_card_${result.id.take(18)}"),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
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
                    text = copy.liveLiteratureBadge,
                    containerColor = PreprintAmberBg,
                    contentColor = PreprintAmber
                )
                if (result.sourceDatabase.isNotBlank()) {
                    StatusBadge(
                        text = result.sourceDatabase,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
                if (result.year.isNotBlank()) {
                    StatusBadge(
                        text = result.year,
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Text(
                text = result.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (result.journalOrSource.isNotBlank()) {
                Text(
                    text = result.journalOrSource,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            val idParts = buildList {
                if (result.pmid.isNotBlank()) add("${copy.pmidLabel}: ${result.pmid}")
                if (result.doi.isNotBlank()) add("${copy.doiLabel}: ${result.doi}")
            }
            if (idParts.isNotEmpty()) {
                Text(
                    text = idParts.joinToString("  •  "),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = ClinicalMonoFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            FilledTonalButton(
                onClick = { onOpenSource(result.url) },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("live_open_source_${result.id.take(14)}")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(copy.openSourceButton, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
