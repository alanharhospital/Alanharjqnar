package com.example.ui.components

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.clinical.model.GlobalRegistrySource
import com.example.ui.theme.HospitalIndigo
import com.example.ui.theme.MedicalNavy

/**
 * Section 11 reference cards backed by `global_376_medical_registry.json`.
 *
 * Two hard contracts:
 *  1. **Offline-safe.** The whole list is built from the shipped asset; nothing is fetched here.
 *  2. **Circuit Breaker.** A tap goes through [openExternalUrl], which tries a Custom Tab and falls
 *     back to an ACTION_VIEW intent, swallowing failure. No network call is ever awaited inline, so
 *     a dead link or a missing browser can never hang or crash the screen.
 *
 * Developer tooling links (github/gitlab) are filtered out at parse time and again here.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GlobalRegistrySection(
    sources: List<GlobalRegistrySource>,
    isArabic: Boolean,
    modifier: Modifier = Modifier,
    initialCategory: String? = null
) {
    if (sources.isEmpty()) return
    val context = LocalContext.current
    val categories = remember(sources) { sources.map { it.category }.distinct().sorted() }
    var selected by remember(initialCategory) { mutableStateOf(initialCategory ?: "ALL") }
    var expanded by remember { mutableStateOf(false) }

    val visible = remember(sources, selected, expanded) {
        val filtered = if (selected == "ALL") sources else sources.filter { it.category == selected }
        if (expanded) filtered else filtered.take(PREVIEW_COUNT)
    }

    Card(
        modifier = modifier.fillMaxWidth().testTag("section11_global_registry"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, HospitalIndigo.copy(alpha = 0.25f))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Public,
                    contentDescription = null,
                    tint = HospitalIndigo,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(
                        text = if (isArabic) "المصادر السريرية العالمية المعتمدة" else "Approved global clinical sources",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MedicalNavy
                    )
                    Text(
                        text = if (isArabic) {
                            "عرض محلي دون اتصال • ${sources.size} مصدر • الفتح عبر المتصفح فقط"
                        } else {
                            "Offline list • ${sources.size} sources • browser hand-off only"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MedicalNavy.copy(alpha = 0.65f)
                    )
                }
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = selected == "ALL",
                    onClick = { selected = "ALL" },
                    label = { Text(if (isArabic) "الكل" else "All") },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("registry_cat_all")
                )
                categories.forEach { cat ->
                    FilterChip(
                        selected = selected == cat,
                        onClick = { selected = cat },
                        label = { Text(cat.replace('_', ' '), maxLines = 1) },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("registry_cat_${cat.lowercase()}")
                    )
                }
            }

            visible.forEach { source ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = HospitalIndigo.copy(alpha = 0.06f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("registry_source_${source.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = source.name,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MedicalNavy,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("registry_source_name_${source.id}")
                            )
                            if (source.scope.isNotBlank()) {
                                Text(
                                    text = source.scope,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MedicalNavy.copy(alpha = 0.6f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("registry_source_scope_${source.id}")
                                )
                            }
                        }
                        if (source.isOpenable) {
                            IconButton(
                                onClick = { openExternalUrl(context, source.url) },
                                modifier = Modifier.testTag("registry_open_${source.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                    contentDescription = if (isArabic) "فتح المصدر" else "Open source",
                                    tint = HospitalIndigo,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            Text(
                text = if (isArabic) {
                    "عرض المحتوى المحلي المعتمد أوفلاين (المزامنة مع الإنترنت غير متاحة حالياً)"
                } else {
                    "Showing approved local content offline (internet sync is currently unavailable)"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MedicalNavy.copy(alpha = 0.6f)
            )

            if (!expanded && sources.size > PREVIEW_COUNT) {
                androidx.compose.material3.TextButton(
                    onClick = { expanded = true },
                    modifier = Modifier.testTag("registry_show_all")
                ) {
                    Text(
                        if (isArabic) "إظهار كل المصادر (${sources.size})" else "Show all ${sources.size} sources"
                    )
                }
            }
        }
    }
}

private const val PREVIEW_COUNT = 8
