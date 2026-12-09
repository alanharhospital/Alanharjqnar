package com.example.ui.components

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.ui.graphics.Color
import com.example.core.storage.SearchSourceFilter
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.text.style.TextOverflow
import com.example.data.remote.LiveLiteratureSearch
import com.example.data.remote.LiveSearchState
import com.example.data.remote.LiveArticle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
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
import androidx.compose.material.icons.filled.MedicalServices
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.TextButton
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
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
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UniversalVaultSearchSection(
    result: UniversalVaultSearch,
    isArabic: Boolean,
    modifier: Modifier = Modifier,
    /**
     * Sprint 6 §1 — injected rather than constructed here so a preview or a test can pass null and
     * get the pre-Sprint-6 static behaviour with no network object at all.
     */
    liveSearch: LiveLiteratureSearch? = null,
    onOpenArticle: ((LiveArticle) -> Unit)? = null
) {
    // Declared outside the Column lambda: the synopsis sheet has to be hosted after it, and a
    // state hoisted inside a content lambda is not visible there.
    var selected by remember { mutableStateOf(SearchSourceFilter.ALL) }
    var sheetHits by remember { mutableStateOf<List<VaultSearchHit>?>(null) }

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

        // Sprint 5 §2.3 — filter chips. Live-network families (WHO/MSF, PubMed) carry no local
        // vault rows; selecting them states that honestly instead of showing a blank panel.
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.testTag("universal_search_chips")
        ) {
            SearchSourceFilter.entries.forEach { filter ->
                FilterChip(
                    selected = selected == filter,
                    onClick = { selected = filter },
                    label = { Text(if (isArabic) filter.labelAr else filter.labelEn, maxLines = 1) },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("universal_chip_${filter.name.lowercase()}")
                )
            }
        }

        // Sprint 6 §1 — the live chips now actually dispatch. State is per-selection: switching
        // chips cancels the previous request, so tapping PubMed then WHO/MSF cannot let a stale
        // PubMed response paint over the WHO/MSF panel.
        var liveState by remember(selected) { mutableStateOf<LiveSearchState>(LiveSearchState.Idle) }
        var liveReload by remember(selected) { mutableStateOf(0) }

        LaunchedEffect(selected, liveReload) {
            val fetcher = liveSearch
            if (!selected.isLiveNetwork || fetcher == null) {
                liveState = LiveSearchState.Idle
                return@LaunchedEffect
            }
            if (result.query.trim().length < 3) {
                liveState = LiveSearchState.Idle
                return@LaunchedEffect
            }
            liveState = LiveSearchState.Loaded(emptyList()) // clears any prior error silently
            val fetched = when (selected) {
                SearchSourceFilter.WHO_MSF -> fetcher.searchWhoMsf(result.query)
                else -> fetcher.searchPubMed(result.query)
            }
            liveState = fetched
        }

        if (selected.isLiveNetwork) {
            LiveNetworkPanel(
                filter = selected,
                query = result.query,
                state = liveState,
                isArabic = isArabic,
                onRetry = { liveReload += 1 },
                onOpenArticle = onOpenArticle,
                // No live result (offline, breaker open, or a hit with no citable id) still has to
                // produce something actionable: the cached local synopsis for the same query.
                onShowLocalSynopsis = { sheetHits = result.filtered(SearchSourceFilter.AUTHORITATIVE) }
            )
        }

        val pinned = result.pinnedClinicalReferences.filter { selected.allows(it.source) }
        if (pinned.isNotEmpty()) {
            PinnedClinicalReferenceBlock(hits = pinned, isArabic = isArabic)
        }

        if (selected.allows(VaultSource.HARRISON)) VaultDeckGroup(VaultSource.HARRISON, result.harrison, isArabic)
        if (selected.allows(VaultSource.MANDELL)) VaultDeckGroup(VaultSource.MANDELL, result.mandell, isArabic)
        if (selected.allows(VaultSource.CMDT)) VaultDeckGroup(VaultSource.CMDT, result.current, isArabic)
    }

    // Offline evidence synopsis (§2). A ModalBottomSheet rather than a dialog: the clinician can
    // keep the list visible underneath while reading the cached text.
    val hits = sheetHits
    if (hits != null) {
        LocalSynopsisSheet(
            query = result.query,
            hits = hits,
            isArabic = isArabic,
            onDismiss = { sheetHits = null }
        )
    }
}

/**
 * Sprint 6 §1 — the live panel behind the WHO/MSF and PubMed chips.
 *
 * Three states, all rendered without a dialog or a stack trace:
 *  - Unavailable → the offline notice PLUS the local vault cards underneath, so the clinician still
 *    gets a usable answer. This is the circuit-breaker path.
 *  - Loaded(empty) → "no hits for this query", with a retry.
 *  - Loaded(list) → real articles, tappable.
 *
 * The local cards are never removed from the screen while a live call is in flight: a slow network
 * must not blank a panel that was populated a second ago.
 */
@Composable
private fun LiveNetworkPanel(
    filter: SearchSourceFilter,
    query: String,
    state: LiveSearchState,
    isArabic: Boolean,
    onRetry: () -> Unit,
    onOpenArticle: ((LiveArticle) -> Unit)?,
    onShowLocalSynopsis: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth().testTag("universal_live_panel"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val header = when (filter) {
            SearchSourceFilter.WHO_MSF -> if (isArabic) "⛺ بروتوكولات WHO / MSF — بحث حي"
            else "⛺ WHO / MSF protocols — live search"
            else -> if (isArabic) "🔬 PubMed السريري — بحث حي"
            else "🔬 PubMed Clinical — live search"
        }
        Text(
            text = header,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = HospitalIndigo
        )

        when (state) {
            is LiveSearchState.Idle -> Text(
                text = if (isArabic) "اكتب استعلاماً من ٣ أحرف على الأقل للبحث الحي."
                else "Type at least 3 characters to run the live search.",
                style = MaterialTheme.typography.bodySmall,
                color = MedicalNavy.copy(alpha = 0.7f)
            )

            is LiveSearchState.Unavailable -> {
                LiveNetworkChipNotice(filter = filter, isArabic = isArabic)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onRetry,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("universal_live_retry")
                    ) { Text(if (isArabic) "أعد المحاولة" else "Retry") }
                    // Never a dead end: offline still opens the approved local synopsis.
                    Button(
                        onClick = onShowLocalSynopsis,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("universal_local_synopsis"),
                        colors = ButtonDefaults.buttonColors(containerColor = HospitalIndigo)
                    ) { Text(if (isArabic) "الملخص المحلي المعتمد" else "Approved local synopsis") }
                }
            }

            is LiveSearchState.Loaded -> {
                if (state.articles.isEmpty()) {
                    Text(
                        text = if (isArabic) "لا توجد نتائج حية لهذا الاستعلام — المراجع المحلية أدناه."
                        else "No live results for this query — local references below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MedicalNavy.copy(alpha = 0.7f)
                    )
                    OutlinedButton(
                        onClick = onShowLocalSynopsis,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("universal_local_synopsis_empty")
                    ) { Text(if (isArabic) "افتح الملخص المحلي" else "Open the local synopsis") }
                } else {
                    Text(
                        text = if (isArabic) "${state.articles.size} نتيجة من الشبكة"
                        else "${state.articles.size} results from the network",
                        style = MaterialTheme.typography.labelSmall,
                        color = MedicalNavy.copy(alpha = 0.6f)
                    )
                    state.articles.take(6).forEach { article ->
                        LiveArticleCard(article = article, isArabic = isArabic, onOpen = onOpenArticle)
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveArticleCard(
    article: LiveArticle,
    isArabic: Boolean,
    onOpen: ((LiveArticle) -> Unit)?
) {
    Card(
        modifier = Modifier.fillMaxWidth().testTag("universal_live_article_card"),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFF6F8FC)),
        border = BorderStroke(1.dp, HospitalIndigo.copy(alpha = 0.25f))
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = article.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = listOf(article.journal, article.date)
                    .filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = MedicalNavy.copy(alpha = 0.65f)
            )
            if (article.authors.isNotBlank()) {
                Text(
                    text = article.authors,
                    style = MaterialTheme.typography.labelSmall,
                    color = MedicalNavy.copy(alpha = 0.55f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            // §2 — the tap always does something. Prefer the caller's handler; otherwise resolve a
            // DOI/PMID/publisher URL ourselves; if there is no citable location at all, say so
            // instead of rendering a button that silently does nothing.
            val context = LocalContext.current
            val target = remember(article) {
                SafeIntents.articleUrl(article.doi, article.pmid, article.url)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        when {
                            onOpen != null -> onOpen(article)
                            target != null -> SafeIntents.openUrl(context, target)
                        }
                    },
                    enabled = onOpen != null || target != null,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("universal_live_open"),
                    contentPadding = PaddingValues(horizontal = 12.dp)
                ) {
                    Text(
                        if (target != null || onOpen != null) {
                            if (isArabic) "فتح المصدر" else "Open source"
                        } else {
                            if (isArabic) "لا يوجد رابط" else "No link available"
                        }
                    )
                }
                if (target != null) {
                    val shareTitle = if (isArabic) "مشاركة المرجع" else "Share reference"
                    TextButton(
                        onClick = {
                            SafeIntents.shareText(
                                context,
                                shareTitle,
                                "${article.title}\n${article.authors}\n${article.journal} ${article.date}\n$target"
                            )
                        },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("universal_live_share")
                    ) { Text(if (isArabic) "مشاركة" else "Share") }
                }
            }
        }
    }
}

/**
 * §2 offline evidence synopsis.
 *
 * Shown when a live chip cannot reach the network, or when a hit carries no citable identifier. It
 * renders the already-loaded authoritative vault rows for the same query, so the tap still produces
 * approved hospital content. `skipPartiallyExpanded` keeps it fully open — a half-open sheet looks
 * like a failed dialog.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LocalSynopsisSheet(
    query: String,
    hits: List<VaultSearchHit>,
    isArabic: Boolean,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.testTag("local_synopsis_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = if (isArabic) "الملخص المرجعي المعتمد — «$query»"
                else "Approved reference synopsis — \"$query\"",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = HospitalIndigo
            )
            Text(
                text = if (isArabic) "من المراجع المدمجة أوفلاين — بدون اتصال."
                else "From the embedded references — no connection required.",
                style = MaterialTheme.typography.labelSmall,
                color = MedicalNavy.copy(alpha = 0.7f)
            )
            if (hits.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFFFFF4E5),
                    border = BorderStroke(1.dp, Color(0xFFE0A458)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (isArabic) {
                            "لا يوجد مرجع محلي مطابق. جرّب مصطلحاً سريرياً آخر."
                        } else {
                            "No local reference matched. Try a different clinical term."
                        },
                        modifier = Modifier.padding(12.dp),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            } else {
                hits.take(6).forEach { hit ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF8E1)),
                        border = BorderStroke(1.dp, Color(0xFFD4AF37))
                    ) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = "${if (isArabic) hit.source.labelAr else hit.source.labelEn} · " +
                                    hit.title(isArabic),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = hit.snippet(isArabic),
                                style = MaterialTheme.typography.bodySmall,
                                color = MedicalNavy
                            )
                        }
                    }
                }
            }
            Button(
                onClick = { onDismiss() },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("local_synopsis_close")
            ) { Text(if (isArabic) "إغلاق" else "Close") }
        }
    }
}

/**
 * Gold-badged block pinning the authoritative monographs above everything else.
 *
 * Sprint 5 §2.2: a looser match from another deck must never push Mandell or Harrison off the top
 * of the card, because those two are the references the hospital is accredited against.
 */
@Composable
private fun PinnedClinicalReferenceBlock(hits: List<VaultSearchHit>, isArabic: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = if (isArabic) "🏆 المرجع السريري المعتمد" else "🏆 Approved clinical reference",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF8A6D1F),
            modifier = Modifier.testTag("pinned_reference_header")
        )
        hits.forEach { hit ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pinned_hit_${hit.syndromeId.lowercase()}"),
                shape = RoundedCornerShape(10.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF8E1)),
                border = BorderStroke(1.dp, Color(0xFFD4AF37))
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(shape = RoundedCornerShape(6.dp), color = Color(0xFFD4AF37)) {
                            Text(
                                text = if (isArabic) "🏆 المرجع السريري المعتمد" else "🏆 Approved clinical reference",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF2B2200),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (isArabic) hit.source.labelAr else hit.source.labelEn,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF6B5410)
                        )
                    }
                    Text(
                        text = hit.title(isArabic),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MedicalNavy
                    )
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
    }
}

/**
 * What a live-network chip shows. The chip is real — it selects a live family that the academic
 * clients fetch in Tab 2 — but the vault search itself is offline by design, so this panel says so
 * rather than pretending to have results it does not have.
 */
@Composable
private fun LiveNetworkChipNotice(filter: SearchSourceFilter, isArabic: Boolean) {
    val text = if (isArabic) {
        "عرض المحتوى المحلي المعتمد أوفلاين (المزامنة مع الإنترنت غير متاحة حالياً) — " +
            "${filter.labelAr} يُجلب مباشرة في تبويب الإرشادات عند توفر الشبكة."
    } else {
        "Showing approved local content offline (internet sync is currently unavailable) — " +
            "${filter.labelEn} is fetched live in the Guidelines tab when the network is available."
    }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = Color(0xFFFFF4E5),
        border = BorderStroke(1.dp, Color(0xFFE0A458)),
        modifier = Modifier.fillMaxWidth().testTag("universal_live_chip_notice")
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(10.dp),
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFF6B4A12)
        )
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
        VaultSource.NELSON -> Icons.Filled.ChildCare
        // Nursing pearls read as bedside procedure, not as a textbook chapter.
        VaultSource.BRUNNER -> Icons.Filled.MedicalServices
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
