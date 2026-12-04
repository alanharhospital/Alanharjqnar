package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.MedicalServices
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.i18n.LocalAppStrings
import com.example.data.remote.MultiDatabaseSearchService
import com.example.domain.model.EditorialPost
import com.example.domain.model.HospitalConfig
import com.example.domain.model.LibraryItem
import com.example.domain.model.MonitoredArticle
import com.example.domain.model.ResearchArticle
import com.example.domain.model.UiState
import com.example.ui.components.CopyrightFooter
import com.example.ui.components.EditorialPostCard
import com.example.ui.components.HospitalLogoBadge
import com.example.ui.components.ResearchArticleCard
import com.example.ui.components.openExternalUrl
import com.example.ui.components.shareArticleText
import com.example.ui.drugs.DrugCenterScreen
import com.example.ui.nursing.NursingHubScreen
import com.example.ui.theme.MedicalNavy
import com.example.ui.theme.PureWhite
import com.example.ui.viewmodel.HomeJournalFeed

object HomeFeedCopy {
    fun discoverDatabasesCount(hospitalConfig: HospitalConfig): Int {
        val configured = hospitalConfig.enabledSources.filter { it.isNotBlank() }
        return if (configured.isNotEmpty()) configured.size else MultiDatabaseSearchService.ALL_SOURCE_NAMES.size
    }

    fun sectionQueriedCount(feed: HomeJournalFeed, sectionIndex: Int): Int =
        feed.sectionSourcesQueried[sectionIndex] ?: feed.latestSourcesQueried

    fun queriedAndWindowSummary(
        feed: HomeJournalFeed,
        sectionIndex: Int,
        totalDbCount: Int,
        isArabic: Boolean
    ): String {
        val queried = sectionQueriedCount(feed, sectionIndex)
        return if (sectionIndex == 0) {
            if (isArabic) {
                "النطاق الفعلي: آخر ${feed.latestWindowDays} يوماً • استعلمت الرئيسية من $queried مصادر ($totalDbCount متاحة بالاكتشاف)"
            } else {
                "Effective window: last ${feed.latestWindowDays} days • Home queried $queried sources ($totalDbCount total in Discover)"
            }
        } else {
            if (isArabic) {
                "استعلمت الرئيسية من $queried مصادر ($totalDbCount متاحة في الاكتشاف)"
            } else {
                "Home queried $queried sources ($totalDbCount total in Discover)"
            }
        }
    }

    fun emptyHealthySectionMessage(
        feed: HomeJournalFeed,
        sectionIndex: Int,
        totalDbCount: Int,
        isArabic: Boolean
    ): String {
        val queried = sectionQueriedCount(feed, sectionIndex)
        return if (sectionIndex == 0) {
            if (isArabic) {
                "لا توجد أبحاث مطابقة خلال آخر ${feed.latestWindowDays} يوماً عبر $queried مصادر استعلمت منها الرئيسية. اضغط تحديث أو ابحث في جميع المصادر ($totalDbCount) في الاكتشاف."
            } else {
                "No matches in the last ${feed.latestWindowDays} days across the $queried sources Home queried. Tap Refresh or search across all $totalDbCount databases in Discover."
            }
        } else {
            if (isArabic) {
                "لا توجد أبحاث مطابقة في هذا القسم عبر $queried مصادر استعلمت منها الرئيسية. ابحث في جميع المصادر ($totalDbCount) في الاكتشاف."
            } else {
                "No matches for this section across the $queried sources Home queried. Search across all $totalDbCount databases in Discover."
            }
        }
    }

    fun failedSectionMessage(
        feed: HomeJournalFeed,
        sectionIndex: Int,
        isArabic: Boolean
    ): String {
        val queried = sectionQueriedCount(feed, sectionIndex)
        val reason = if (isArabic) {
            feed.sectionFailureReasonsAr[sectionIndex].orEmpty()
        } else {
            feed.sectionFailureReasonsEn[sectionIndex].orEmpty()
        }
        val reasonText = if (reason.isNotBlank()) " ($reason)" else ""
        return if (isArabic) {
            "تعذر جلب النتائج من $queried مصادر استعلمت منها الرئيسية$reasonText. هذا فشل في المصدر وليس عدم تطابق. اضغط تحديث للمحاولة."
        } else {
            "Sources failed$reasonText across the $queried sources Home queried (not a no-match result). Tap Refresh to retry."
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    hospitalConfig: HospitalConfig,
    isAdmin: Boolean,
    userEmail: String,
    homeFeedState: UiState<HomeJournalFeed>,
    editorialState: UiState<List<EditorialPost>>,
    monitoredState: UiState<List<MonitoredArticle>>,
    libraryItems: List<LibraryItem>,
    onRefresh: () -> Unit,
    onOpenDiscover: () -> Unit,
    onOpenClinicalIntel: () -> Unit,
    onOpenCalculators: () -> Unit = {},
    onOpenLibrary: () -> Unit,
    onOpenAdminPanel: () -> Unit,
    onOpenArticle: (ResearchArticle) -> Unit,
    onToggleBookmark: (ResearchArticle, LibraryItem?) -> Unit,
    onSearchLast90Days: (() -> Unit)? = null,
    onOpenDrugCenter: (() -> Unit)? = null,
    onOpenNursingHub: (() -> Unit)? = null
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val bookmarkedMap = remember(libraryItems) { libraryItems.associateBy { it.articleKey } }

    var showDrugCenter by rememberSaveable { mutableStateOf(false) }
    var showNursingHub by rememberSaveable { mutableStateOf(false) }

    if (showDrugCenter) {
        DrugCenterScreen(onBack = { showDrugCenter = false })
        return
    }
    if (showNursingHub) {
        NursingHubScreen(onBack = { showNursingHub = false })
        return
    }

    val openDrugCenterAction = {
        if (onOpenDrugCenter != null) onOpenDrugCenter() else showDrugCenter = true
    }
    val openNursingHubAction = {
        if (onOpenNursingHub != null) onOpenNursingHub() else showNursingHub = true
    }

    var selectedSectionIndex by remember { mutableIntStateOf(0) }
    val sectionLabels = if (strings.isArabic) {
        listOf("أحدث المنشورات", "الأكثر صلة", "الرعاية التنفسية", "العناية المركزة", "وصول مفتوح", "إرشادات سريرية", "مراجعات منهجية")
    } else {
        listOf("Latest", "Most Relevant", "Respiratory", "Critical Care", "Open Access", "Guidelines", "Systematic Reviews")
    }

    val featuredFromAdmin = (monitoredState as? UiState.Success)?.data
        ?.filter { it.featured }
        ?.map { it.toResearchArticle() }
        .orEmpty()

    val editorialPosts = (editorialState as? UiState.Success)?.data.orEmpty()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("home_feed_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Journal Masthead Banner
        item(key = "home_masthead_banner", contentType = "masthead") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_hero_journal),
                    contentDescription = "Al-Anhar Scientific Journal Banner",
                    modifier = Modifier.matchParentSize(),
                    contentScale = ContentScale.Crop
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.horizontalGradient(
                                listOf(MedicalNavy.copy(alpha = 0.90f), MedicalNavy.copy(alpha = 0.72f))
                            )
                        )
                        .padding(18.dp)
                ) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            HospitalLogoBadge(config = hospitalConfig, size = 48.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (strings.isArabic) hospitalConfig.hospitalNameAr else hospitalConfig.hospitalNameEn,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = PureWhite.copy(alpha = 0.9f)
                                )
                                Text(
                                    text = strings.journalTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = PureWhite,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            IconButton(
                                onClick = onRefresh,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("home_refresh_button")
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = strings.refresh, tint = PureWhite)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = if (strings.isArabic) strings.tagline else hospitalConfig.tagline,
                            style = MaterialTheme.typography.bodySmall,
                            color = PureWhite.copy(alpha = 0.92f)
                        )
                        Spacer(Modifier.height(12.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onOpenDiscover,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = PureWhite,
                                    contentColor = MedicalNavy
                                ),
                                modifier = Modifier.testTag("home_discover_cta")
                            ) {
                                Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(strings.navDiscover)
                            }
                            OutlinedButton(
                                onClick = onOpenClinicalIntel,
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = PureWhite),
                                modifier = Modifier.testTag("home_clinical_cta")
                            ) {
                                Icon(Icons.Filled.MedicalServices, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(strings.navClinicalAi)
                            }
                            OutlinedButton(
                                onClick = onOpenCalculators,
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = PureWhite),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("home_calculators_cta")
                            ) {
                                Icon(Icons.Filled.Calculate, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (strings.isArabic) "الحاسبات" else "Calculators")
                            }
                            OutlinedButton(
                                onClick = openDrugCenterAction,
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = PureWhite),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("home_drug_center_cta")
                            ) {
                                Icon(Icons.Filled.Medication, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (strings.isArabic) "مركز الأدوية" else "Drug Center")
                            }
                            OutlinedButton(
                                onClick = openNursingHubAction,
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = PureWhite),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("home_nursing_hub_cta")
                            ) {
                                Icon(Icons.Filled.MonitorHeart, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (strings.isArabic) "مركز التمريض" else "Nursing Hub")
                            }
                        }
                    }
                }
            }
        }

        // 1a. Unified Quick-Access Omni-Search Bar (Diseases, Studies, Calculators, ICU Drugs, Protocols)
        item(key = "home_omni_search_bar", contentType = "omni_search") {
            var omniQuery by rememberSaveable { mutableStateOf("") }
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("home_omni_search_card"),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    androidx.compose.material3.OutlinedTextField(
                        value = omniQuery,
                        onValueChange = { omniQuery = it },
                        label = {
                            Text(
                                if (strings.isArabic)
                                    "البحث الموحد السريع (مرض، دراسة، دواء عناية، حاسبة، بروتوكول)..."
                                else
                                    "Unified Omni-Search (Disease, Study, ICU Drug, Calculator, Protocol)..."
                            )
                        },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_omni_search_input")
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = false,
                            onClick = onOpenDiscover,
                            label = { Text(if (strings.isArabic) "الأبحاث والدراسات" else "Studies & MeSH") }
                        )
                        FilterChip(
                            selected = false,
                            onClick = onOpenClinicalIntel,
                            label = { Text(if (strings.isArabic) "البروتوكولات العلاجية" else "Treatment Protocols") }
                        )
                        FilterChip(
                            selected = false,
                            onClick = onOpenCalculators,
                            label = { Text(if (strings.isArabic) "الحاسبات الـ 31" else "31 Calculators") }
                        )
                        FilterChip(
                            selected = false,
                            onClick = openDrugCenterAction,
                            label = { Text(if (strings.isArabic) "أدوية ومضخات ICU" else "ICU Drugs & Pumps") }
                        )
                        FilterChip(
                            selected = false,
                            onClick = openNursingHubAction,
                            label = { Text(if (strings.isArabic) "مناوبة SBAR" else "SBAR Handover") }
                        )
                    }
                }
            }
        }

        // 1b. Dedicated Home Portal Card: Owner Portal (for owner email) vs Reader Portal (for all app users)
        item(key = "home_portal_card", contentType = "portal_card") {
            val savedCount = libraryItems.count { it.saved || it.bookmarked }
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(if (isAdmin) "home_owner_portal_card" else "home_reader_portal_card"),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(
                    containerColor = if (isAdmin) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                    }
                )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (isAdmin) Icons.Filled.AdminPanelSettings else Icons.Filled.Bookmark,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isAdmin) {
                                    if (strings.isArabic) "الرئيسية — بوابة المالك وإدارة المستشفى" else "Owner Portal — Journal & Hospital Management"
                                } else {
                                    if (strings.isArabic) "بوابة القارئ — أحدث الدراسات والمكتبة" else "Reader Portal — Latest Studies & Saved Library"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (userEmail.isNotBlank()) {
                                Text(
                                    text = userEmail,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Text(
                        text = if (isAdmin) {
                            if (strings.isArabic)
                                "منشورات تحريرية: ${editorialPosts.size} • دراسات مميزة: ${featuredFromAdmin.size} • محفوظاتك: $savedCount"
                            else
                                "Editorials: ${editorialPosts.size} • Featured: ${featuredFromAdmin.size} • Saved: $savedCount"
                        } else {
                            if (strings.isArabic)
                                "افتح أي دراسة حديثة لقراءتها أو نسخها أو حفظها ومناقشتها وفهمها مع Gemini AI. محفوظاتك: $savedCount"
                            else
                                "Open any latest study to read, copy, save, and discuss with Gemini AI. Saved items: $savedCount"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (isAdmin) {
                            Button(
                                onClick = onOpenAdminPanel,
                                modifier = Modifier.testTag("home_open_owner_admin_btn")
                            ) {
                                Icon(Icons.Filled.AdminPanelSettings, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (strings.isArabic) "لوحة المالك والنشر" else "Owner Admin Panel")
                            }
                        } else {
                            Button(
                                onClick = onOpenDiscover,
                                modifier = Modifier.testTag("home_reader_latest_btn")
                            ) {
                                Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (strings.isArabic) "أحدث الدراسات" else "Latest Studies")
                            }
                        }
                        OutlinedButton(
                            onClick = onOpenLibrary,
                            modifier = Modifier.testTag("home_open_library_btn")
                        ) {
                            Icon(Icons.Filled.Bookmark, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (strings.isArabic) "مكتبتي ($savedCount)" else "My Library ($savedCount)")
                        }
                    }
                }
            }
        }

        // 2. AL-ANHAR CLINICAL INTELLIGENCE Quick Launch Card
        item(key = "home_clinical_intelligence_card", contentType = "quick_launch") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("home_clinical_intelligence_card")
                    .clickable(onClick = onOpenClinicalIntel),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondary,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondary,
                            modifier = Modifier.padding(10.dp).size(24.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.clinicalTitle,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            fontWeight = FontWeight.Bold,
                            softWrap = true
                        )
                        Text(
                            text = strings.clinicalSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                            softWrap = true
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = "Open Clinical Intelligence",
                        tint = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        }

        // 2b. Quick Access Cards: Drug Center & Nursing Hub (Flexible Row / Column with >= 48.dp touch targets)
        item(key = "home_clinical_quick_access_cards", contentType = "quick_access_cards") {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("home_drug_center_card")
                        .clickable(onClick = openDrugCenterAction),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.tertiary,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Medication,
                                contentDescription = if (strings.isArabic) "مركز الأدوية السريري" else "Clinical Drug Center",
                                tint = MaterialTheme.colorScheme.onTertiary,
                                modifier = Modifier.padding(10.dp).size(22.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = if (strings.isArabic) "مركز الأدوية السريري والعناية المركزة" else "Clinical & ICU Drug Center",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                fontWeight = FontWeight.Bold,
                                softWrap = true
                            )
                            Text(
                                text = if (strings.isArabic) {
                                    "بطاقات أدوية العناية المركزة والطوارئ وحاسبة مضخات التسريب الوريدي (mL/hr) والوزن المثالي دون اتصال"
                                } else {
                                    "Offline ICU & emergency drug monographs, interactive IV infusion pump calculator (mL/hr) & IBW/AdjBW dosing"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.88f),
                                softWrap = true
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = if (strings.isArabic) "فتح مركز الأدوية" else "Open Drug Center",
                            tint = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("home_nursing_hub_card")
                        .clickable(onClick = openNursingHubAction),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primary,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MonitorHeart,
                                contentDescription = if (strings.isArabic) "مركز التمريض والرعاية التنفسية" else "Nursing & Respiratory Care Hub",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.padding(10.dp).size(22.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = if (strings.isArabic) "مركز التمريض والرعاية التنفسية (SBAR • السوائل • الجرعات)" else "Nursing & Respiratory Care Hub (SBAR • Fluids • Dosing)",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.Bold,
                                softWrap = true
                            )
                            Text(
                                text = if (strings.isArabic) {
                                    "استلام وتسليم المناوبات SBAR مع تصدير PDF، توازن السوائل، جرعات الأطفال وتصفية الكرياتينين ومقاييس ICU"
                                } else {
                                    "SBAR shift handover with PDF export, fluid I/O balance, pediatric & renal CrCl dosing, and ICU nursing scales"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.88f),
                                softWrap = true
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = if (strings.isArabic) "فتح مركز التمريض" else "Open Nursing Hub",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
        }

        // 3. Featured Research / Editor's Selection (if admin featured any articles)
        if (featuredFromAdmin.isNotEmpty()) {
            item(key = "home_featured_header", contentType = "section_header") {
                Text(
                    text = strings.featuredResearch,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            items(
                items = featuredFromAdmin,
                key = { "feat_${it.articleKey}" },
                contentType = { "research_article" }
            ) { article ->
                val lib = bookmarkedMap[article.articleKey]
                ResearchArticleCard(
                    article = article,
                    isBookmarked = lib?.bookmarked == true,
                    onClick = { onOpenArticle(article) },
                    onToggleBookmark = { onToggleBookmark(article, lib) },
                    onShare = { shareArticleText(context, article) }
                )
            }
        }

        // 4. Hospital Editorial & Local Announcements Section (strictly distinguished from external research)
        if (editorialPosts.isNotEmpty()) {
            item(key = "home_editorial_header", contentType = "section_header") {
                Column {
                    Text(
                        text = strings.editorialSection,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = strings.editorialDisclaimer,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            items(
                items = editorialPosts.take(5),
                key = { "ed_${it.id}" },
                contentType = { "editorial_post" }
            ) { post ->
                EditorialPostCard(
                    post = post,
                    isArabic = strings.isArabic,
                    onOpenUrl = { openExternalUrl(context, it) }
                )
            }
        }

        // 5. Journal Section Selector Chips
        item(key = "home_section_selector", contentType = "section_selector") {
            Column {
                Text(
                    text = strings.latestPublications,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = strings.editorialDisclaimer,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(
                        count = sectionLabels.size,
                        key = { index -> "home_sec_chip_$index" },
                        contentType = { "filter_chip" }
                    ) { index ->
                        FilterChip(
                            selected = selectedSectionIndex == index,
                            onClick = { selectedSectionIndex = index },
                            label = { Text(sectionLabels[index]) },
                            modifier = Modifier.testTag("home_section_chip_$index")
                        )
                    }
                }
            }
        }

        // 6. Live Feed Results
        when (homeFeedState) {
            is UiState.Loading -> {
                item(key = "home_feed_loading", contentType = "loading") {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }
            is UiState.Error -> {
                item(key = "home_feed_error", contentType = "error") {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = homeFeedState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Spacer(Modifier.height(8.dp))
                            Button(onClick = onRefresh) {
                                Text(strings.refresh)
                            }
                        }
                    }
                }
            }
            is UiState.Success -> {
                val feed = homeFeedState.data
                val totalDbCount = HomeFeedCopy.discoverDatabasesCount(hospitalConfig)
                val articles = when (selectedSectionIndex) {
                    0 -> feed.latestPublications
                    1 -> feed.mostRelevant
                    2 -> feed.newRespiratory
                    3 -> feed.newCriticalCare
                    4 -> feed.openAccessList
                    5 -> feed.clinicalGuidelinesPapers
                    else -> feed.systematicReviews
                }

                item(key = "home_feed_window_summary", contentType = "feed_summary") {
                    Text(
                        text = HomeFeedCopy.queriedAndWindowSummary(
                            feed = feed,
                            sectionIndex = selectedSectionIndex,
                            totalDbCount = totalDbCount,
                            isArabic = strings.isArabic
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("home_feed_window_summary")
                    )
                }

                if (feed.showingOfflineCacheFallback) {
                    val notice = if (strings.isArabic) feed.cacheNoticeAr else feed.cacheNoticeEn
                    if (notice.isNotBlank()) {
                        item(key = "home_cache_fallback_banner", contentType = "cache_banner") {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                                modifier = Modifier.fillMaxWidth().testTag("home_cache_fallback_banner")
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = notice,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedButton(onClick = onRefresh) {
                                        Text(strings.refresh)
                                    }
                                }
                            }
                        }
                    }
                }

                if (articles.isEmpty()) {
                    val sectionFailed = feed.sectionAnySourceFailed[selectedSectionIndex]
                        ?: (selectedSectionIndex == 0 && feed.latestAnySourceFailed)
                    val widenAction = onSearchLast90Days ?: feed.onSearchLast90Days
                    item(key = "home_empty_or_failed_card", contentType = "empty_card") {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (sectionFailed) {
                                    MaterialTheme.colorScheme.errorContainer
                                } else {
                                    MaterialTheme.colorScheme.surface
                                }
                            ),
                            modifier = Modifier.fillMaxWidth().testTag("home_empty_or_failed_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = if (sectionFailed) {
                                        HomeFeedCopy.failedSectionMessage(
                                            feed = feed,
                                            sectionIndex = selectedSectionIndex,
                                            isArabic = strings.isArabic
                                        )
                                    } else {
                                        HomeFeedCopy.emptyHealthySectionMessage(
                                            feed = feed,
                                            sectionIndex = selectedSectionIndex,
                                            totalDbCount = totalDbCount,
                                            isArabic = strings.isArabic
                                        )
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (sectionFailed) {
                                        MaterialTheme.colorScheme.onErrorContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                                if (
                                    !sectionFailed &&
                                    selectedSectionIndex == 0 &&
                                    feed.latestAllSourcesHealthy &&
                                    feed.latestWindowDays == 30 &&
                                    widenAction != null
                                ) {
                                    OutlinedButton(
                                        onClick = widenAction,
                                        modifier = Modifier.testTag("home_search_90_days_btn")
                                    ) {
                                        Text(if (strings.isArabic) "البحث في آخر 90 يوماً" else "Search last 90 days")
                                    }
                                } else if (sectionFailed) {
                                    Button(onClick = onRefresh) {
                                        Text(strings.refresh)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    items(
                        items = articles,
                        key = { "feed_${selectedSectionIndex}_${it.articleKey}" },
                        contentType = { "research_article" }
                    ) { article ->
                        val lib = bookmarkedMap[article.articleKey]
                        ResearchArticleCard(
                            article = article,
                            isBookmarked = lib?.bookmarked == true,
                            onClick = { onOpenArticle(article) },
                            onToggleBookmark = { onToggleBookmark(article, lib) },
                            onShare = { shareArticleText(context, article) }
                        )
                    }
                }
            }
        }
        item(key = "home_copyright_footer", contentType = "footer") {
            CopyrightFooter(testTag = "home_copyright_footer")
        }
    }
}
