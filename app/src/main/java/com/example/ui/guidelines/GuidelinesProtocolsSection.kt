package com.example.ui.guidelines

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.registry.ClinicalProtocolItem
import com.example.domain.registry.CuratedClinicalTopicsCatalog
import com.example.domain.registry.SourceRegistryNormalizer
import com.example.ui.theme.ClinicalMonoFamily
import com.example.ui.theme.HospitalIndigo
import com.example.ui.theme.HospitalIndigoBg
import com.example.ui.theme.PreprintAmber
import com.example.ui.theme.PreprintAmberBg

internal fun LazyGridScope.guidelinesProtocolsLibraryItems(
    columns: Int,
    copy: GuidelinesCopy,
    uiState: GuidelinesRegistryUiState,
    onQueryChange: (String) -> Unit,
    onSelectSpecialty: (String?) -> Unit,
    onOpenAddDialog: () -> Unit,
    onDeleteProtocol: (String) -> Unit,
    onOpenSource: (String) -> Unit
) {
    item(span = { GridItemSpan(columns) }, key = "protocols_controls") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = copy.protocolsSectionTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = copy.protocolsSectionSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Button(
                onClick = onOpenAddDialog,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("protocols_add_btn")
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(copy.addProtocolButton, fontWeight = FontWeight.SemiBold)
            }

            OutlinedTextField(
                value = uiState.protocolQuery,
                onValueChange = onQueryChange,
                label = {
                    Text(
                        text = copy.protocolsSearchLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (uiState.protocolQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { onQueryChange("") },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Filled.Clear, contentDescription = copy.clearSearchDesc)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("protocols_search_input")
            )

            if (uiState.protocolSpecialtyCounts.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = uiState.selectedProtocolSpecialty == null,
                        onClick = { onSelectSpecialty(null) },
                        label = { Text("${copy.allSpecialtiesChip} (${uiState.allProtocols.size})") },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("protocols_filter_all")
                    )
                    uiState.protocolSpecialtyCounts.forEach { (specialty, count) ->
                        FilterChip(
                            selected = uiState.selectedProtocolSpecialty.equals(specialty, ignoreCase = true),
                            onClick = {
                                val next = if (uiState.selectedProtocolSpecialty.equals(specialty, ignoreCase = true)) {
                                    null
                                } else {
                                    specialty
                                }
                                onSelectSpecialty(next)
                            },
                            label = { Text("$specialty ($count)") },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
            }
        }
    }

    if (uiState.filteredProtocols.isEmpty()) {
        item(span = { GridItemSpan(columns) }, key = "protocols_empty_state") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("protocols_empty_card"),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.MenuBook,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(32.dp)
                    )
                    Text(
                        text = copy.protocolsEmptyTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = copy.protocolsEmptyBody,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = onOpenAddDialog,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(copy.addProtocolButton)
                    }
                }
            }
        }
    } else {
        items(
            items = uiState.filteredProtocols,
            key = { "protocol_${it.id}" }
        ) { protocol ->
            ProtocolReferenceCard(
                item = protocol,
                copy = copy,
                onOpenSource = onOpenSource,
                onDelete = { onDeleteProtocol(protocol.id) }
            )
        }
    }

    item(span = { GridItemSpan(columns) }, key = "protocols_footer_note") {
        Surface(
            modifier = Modifier.fillMaxWidth(),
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
                        text = copy.showingProtocolsCountText(uiState.filteredProtocols.size, uiState.allProtocols.size),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = copy.protocolDisclaimerText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProtocolReferenceCard(
    item: ClinicalProtocolItem,
    copy: GuidelinesCopy,
    onOpenSource: (String) -> Unit,
    onDelete: () -> Unit
) {
    val host = remember(item.sourceUrl) { SourceRegistryNormalizer.extractHost(item.sourceUrl) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("protocol_card_${item.id}"),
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
                        text = item.titleEn,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (!item.titleAr.isNullOrBlank()) {
                        Text(
                            text = item.titleAr,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    val meta = listOfNotNull(
                        item.organizationName.takeIf { it.isNotBlank() },
                        host,
                        item.updatedYear?.toString()
                    ).joinToString("  •  ")
                    if (meta.isNotBlank()) {
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = ClinicalMonoFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (item.isUserAdded) {
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("delete_protocol_${item.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = copy.deleteProtocolDesc,
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusBadge(
                    text = item.specialty,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
                StatusBadge(
                    text = item.verificationStatus.name,
                    containerColor = PreprintAmberBg,
                    contentColor = PreprintAmber
                )
                if (item.isUserAdded) {
                    StatusBadge(
                        text = copy.userAddedBadge,
                        containerColor = HospitalIndigoBg,
                        contentColor = HospitalIndigo
                    )
                }
            }

            if (item.summaryNote.isNotBlank()) {
                Text(
                    text = item.summaryNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            FilledTonalButton(
                onClick = { onOpenSource(item.sourceUrl) },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("open_protocol_${item.id}")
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

@Composable
internal fun AddProtocolReferenceDialog(
    copy: GuidelinesCopy,
    errorText: String?,
    onDismiss: () -> Unit,
    onClearError: () -> Unit,
    onSave: (
        titleEn: String,
        titleAr: String?,
        specialty: String,
        organizationName: String,
        sourceUrl: String,
        summaryNote: String,
        updatedYear: Int?
    ) -> Boolean
) {
    var titleEn by rememberSaveable { mutableStateOf("") }
    var titleAr by rememberSaveable { mutableStateOf("") }
    var specialty by rememberSaveable { mutableStateOf("") }
    var organization by rememberSaveable { mutableStateOf("") }
    var sourceUrl by rememberSaveable { mutableStateOf("https://") }
    var yearText by rememberSaveable { mutableStateOf("") }
    var summaryNote by rememberSaveable { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = copy.protocolDialogTitle,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = copy.protocolSafetyNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = titleEn,
                    onValueChange = { titleEn = it; onClearError() },
                    label = { Text(copy.protocolTitleEnLabel) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("protocol_dialog_title_en")
                )

                OutlinedTextField(
                    value = titleAr,
                    onValueChange = { titleAr = it },
                    label = { Text(copy.protocolTitleArLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = specialty,
                    onValueChange = { specialty = it; onClearError() },
                    label = { Text(copy.protocolSpecialtyLabel) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("protocol_dialog_specialty")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CuratedClinicalTopicsCatalog.topics.take(6).forEach { suggestion ->
                        FilterChip(
                            selected = specialty.equals(suggestion.labelEn, ignoreCase = true),
                            onClick = { specialty = suggestion.labelEn; onClearError() },
                            label = { Text(if (copy.isArabic) suggestion.labelAr else suggestion.labelEn) }
                        )
                    }
                }

                OutlinedTextField(
                    value = organization,
                    onValueChange = { organization = it; onClearError() },
                    label = { Text(copy.protocolOrganizationLabel) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("protocol_dialog_organization")
                )

                OutlinedTextField(
                    value = sourceUrl,
                    onValueChange = { sourceUrl = it; onClearError() },
                    label = { Text(copy.protocolUrlLabel) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("protocol_dialog_url")
                )

                OutlinedTextField(
                    value = yearText,
                    onValueChange = { input ->
                        if (input.length <= 4 && input.all { it.isDigit() }) {
                            yearText = input
                        }
                    },
                    label = { Text(copy.protocolYearLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = summaryNote,
                    onValueChange = { summaryNote = it },
                    label = { Text(copy.protocolSummaryLabel) },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("protocol_dialog_summary")
                )

                if (!errorText.isNullOrBlank()) {
                    Text(
                        text = errorText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("protocol_dialog_error")
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val saved = onSave(
                        titleEn,
                        titleAr.takeIf { it.isNotBlank() },
                        specialty,
                        organization,
                        sourceUrl,
                        summaryNote,
                        yearText.toIntOrNull()
                    )
                    if (saved) {
                        onDismiss()
                    }
                },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("protocol_dialog_save_btn")
            ) {
                Text(copy.saveProtocolButton)
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text(copy.cancelButton)
            }
        }
    )
}
