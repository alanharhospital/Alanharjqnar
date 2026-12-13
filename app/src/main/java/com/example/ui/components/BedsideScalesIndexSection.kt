package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import com.example.domain.clinical.model.BedsideScaleRef
import com.example.ui.theme.HospitalIndigo
import com.example.ui.theme.MedicalNavy

/**
 * Reference index shown under the new `E. Clinical Scales & Nursing` sub-tab.
 *
 * Two things are deliberately separated on screen:
 *  1. the scores the app **computes** (Braden, Morse, Downton, Parkland, Aldrete, MEWS, SBAR and
 *     the pre-existing GCS) — these are cards above, in the calculator list itself;
 *  2. this **index** of curated external scale references, which carry no scoring logic.
 *
 * Mixing the two without saying so is how a clinician ends up believing a link is a calculator.
 * Each row states that it opens externally, and a dead link is a silent no-op (Circuit Breaker).
 */
@Composable
fun BedsideScalesIndexSection(
    scales: List<BedsideScaleRef>,
    isArabic: Boolean,
    modifier: Modifier = Modifier,
    nativeScaleNames: List<String> = emptyList()
) {
    if (scales.isEmpty()) return
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    val visible = remember(scales, query) {
        val q = query.trim()
        if (q.isBlank()) scales else scales.filter {
            it.titleAr.contains(q, ignoreCase = true) || it.id.contains(q, ignoreCase = true)
        }
    }

    Card(
        modifier = modifier.fillMaxWidth().testTag("bedside_scales_index"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, HospitalIndigo.copy(alpha = 0.25f))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.MonitorHeart,
                    contentDescription = null,
                    tint = HospitalIndigo,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(
                        text = if (isArabic) "فهرس المقاييس السريرية والتمريضية" else "Bedside clinical scales index",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MedicalNavy
                    )
                    Text(
                        text = if (isArabic) {
                            "مراجع خارجية ${scales.size} — ليست حاسبات محلية"
                        } else {
                            "${scales.size} external references — not locally computed"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MedicalNavy.copy(alpha = 0.65f)
                    )
                }
            }

            if (nativeScaleNames.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFFE7F5EC),
                    modifier = Modifier.fillMaxWidth().testTag("bedside_scales_native_notice")
                ) {
                    Text(
                        text = if (isArabic) {
                            "تُحسب داخل التطبيق دون اتصال: ${nativeScaleNames.joinToString(" · ")}"
                        } else {
                            "Computed in-app offline: ${nativeScaleNames.joinToString(" · ")}"
                        },
                        modifier = Modifier.padding(10.dp),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = Color(0xFF1B6B3A)
                    )
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text(if (isArabic) "ابحث في المقاييس" else "Search scales") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("bedside_scales_search")
            )

            visible.forEach { scale ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = HospitalIndigo.copy(alpha = 0.05f),
                    modifier = Modifier.fillMaxWidth().testTag("bedside_scale_${scale.id.lowercase()}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = scale.titleAr,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MedicalNavy,
                            modifier = Modifier.weight(1f)
                        )
                        if (scale.isOpenable) {
                            IconButton(
                                onClick = { openExternalUrl(context, scale.url) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .width(48.dp)
                                    .testTag("bedside_scale_open_${scale.id.lowercase()}")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                    contentDescription = if (isArabic) "فتح المرجع" else "Open reference",
                                    tint = HospitalIndigo,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (visible.isEmpty()) {
                Text(
                    text = if (isArabic) "لا نتائج مطابقة في الفهرس." else "No matching entry in the index.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MedicalNavy.copy(alpha = 0.6f)
                )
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
        }
    }
}
