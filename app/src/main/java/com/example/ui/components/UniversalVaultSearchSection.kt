package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.storage.UniversalVaultSearch
import com.example.core.storage.VaultSearchHit
import com.example.core.storage.VaultSource
import com.example.ui.theme.HospitalIndigo
import com.example.ui.theme.HospitalIndigoBg
import com.example.ui.theme.MedicalNavy
import com.example.ui.theme.PureWhite
import com.example.ui.theme.OpenAccessEmerald

/**
 * Triple-vault search results: Harrison, Mandell and CURRENT CMDT each rendered under their own
 * heading so the physician can see *which* textbook asserts what, rather than a merged blob.
 *
 * The decks are deliberately kept separate — merging would hide the fact that, for example,
 * malaria has a Mandell antimicrobial pearl but the Harrison regimen lives under a different id.
 */
@Composable
fun UniversalVaultSearchSection(
    result: UniversalVaultSearch,
    isArabic: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth().testTag("universal_vault_search"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = if (isArabic) {
                "🔎 بحث موحَّد في المراجع (هاريسون · مانديل · CMDT) — ${result.totalHits} نتيجة"
            } else {
                "🔎 Unified vault search (Harrison · Mandell · CMDT) — ${result.totalHits} results"
            },
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = HospitalIndigo,
            modifier = Modifier.testTag("universal_search_header")
        )
        if (result.canonicalQuery.isNotBlank() && !result.canonicalQuery.equals(result.query, true)) {
            Text(
                text = if (isArabic) "طُوبِق الاستعلام إلى: ${result.canonicalQuery}"
                else "Query canonicalised to: ${result.canonicalQuery}",
                style = MaterialTheme.typography.labelSmall,
                color = MedicalNavy.copy(alpha = 0.6f)
            )
        }

        VaultDeckGroup(VaultSource.HARRISON, result.harrison, isArabic)
        VaultDeckGroup(VaultSource.MANDELL, result.mandell, isArabic)
        VaultDeckGroup(VaultSource.CMDT, result.current, isArabic)
    }
}

@Composable
private fun VaultDeckGroup(
    source: VaultSource,
    hits: List<VaultSearchHit>,
    isArabic: Boolean
) {
    if (hits.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = if (isArabic) source.labelAr else source.labelEn,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = OpenAccessEmerald,
            modifier = Modifier.testTag("universal_source_${source.name.lowercase()}")
        )
        hits.forEach { hit ->
            VaultHitCard(hit = hit, isArabic = isArabic)
        }
    }
}

@Composable
private fun VaultHitCard(hit: VaultSearchHit, isArabic: Boolean) {
    val icon = when (hit.source) {
        VaultSource.HARRISON -> Icons.Filled.LocalHospital
        VaultSource.MANDELL -> Icons.Filled.Medication
        VaultSource.CMDT -> Icons.Filled.AutoStories
    }
    Card(
        modifier = Modifier.fillMaxWidth().testTag("universal_hit_${hit.syndromeId.lowercase()}"),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = PureWhite),
        border = BorderStroke(1.dp, HospitalIndigo.copy(alpha = 0.18f))
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = HospitalIndigo, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = hit.title(isArabic),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MedicalNavy
                )
            }
            if (hit.chapter.isNotBlank()) {
                Surface(shape = RoundedCornerShape(6.dp), color = HospitalIndigoBg) {
                    Text(
                        text = hit.chapter,
                        style = MaterialTheme.typography.labelSmall,
                        color = HospitalIndigo,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            val snippet = hit.snippet(isArabic)
            if (snippet.isNotBlank()) {
                Text(
                    text = snippet.take(240),
                    style = MaterialTheme.typography.bodySmall,
                    color = MedicalNavy.copy(alpha = 0.85f)
                )
            }
        }
    }
}
