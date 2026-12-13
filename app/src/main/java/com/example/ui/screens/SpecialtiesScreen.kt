package com.example.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.example.core.i18n.LocalAppStrings
import com.example.domain.model.ScientificCategory
import com.example.domain.model.UiState
import com.example.domain.taxonomy.MedicalTaxonomy
import com.example.ui.components.CopyrightFooter
import com.example.ui.components.consumeAncestorWindowInsets
import com.example.ui.components.noExtractKeyboardOptions
import com.example.ui.drugs.DrugCenterScreen
import com.example.ui.nursing.NursingHubScreen
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SpecialtiesScreen(
    categoriesState: UiState<List<ScientificCategory>>,
    subscribedTopics: List<String>,
    onSelectCategory: (ScientificCategory) -> Unit,
    onToggleSubscription: (String) -> Unit
) {
    val strings = LocalAppStrings.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val filterBringRequester = remember { BringIntoViewRequester() }
    var selectedTab by remember { mutableIntStateOf(0) }
    var filterText by remember { mutableStateOf("") }
    var showNursingHub by rememberSaveable { mutableStateOf(false) }
    var showDrugCenter by rememberSaveable { mutableStateOf(false) }

    if (showNursingHub) {
        NursingHubScreen(onBack = { showNursingHub = false })
        return
    }
    if (showDrugCenter) {
        DrugCenterScreen(onBack = { showDrugCenter = false })
        return
    }

    val allCats = (categoriesState as? UiState.Success)?.data ?: MedicalTaxonomy.allDefaultCategories
    val activeTrack = if (selectedTab == 0) "RESPIRATORY_CARE" else "CRITICAL_CARE"
    val filtered = remember(allCats, activeTrack, filterText) {
        allCats.filter { cat ->
            cat.active && cat.parentTrack == activeTrack &&
                (filterText.isBlank() ||
                    cat.nameEn.contains(filterText, ignoreCase = true) ||
                    cat.nameAr.contains(filterText, ignoreCase = true))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .consumeAncestorWindowInsets()
            .imePadding()
    ) {
        TabRow(selectedTabIndex = selectedTab) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("${strings.respiratoryCare} (34)") },
                icon = { Icon(Icons.Filled.Air, contentDescription = null) },
                modifier = Modifier.testTag("tab_respiratory_care")
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("${strings.criticalCare} (24)") },
                icon = { Icon(Icons.Filled.MonitorHeart, contentDescription = null) },
                modifier = Modifier.testTag("tab_critical_care")
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "specialties_filter_header", contentType = "filter_header") {
                OutlinedTextField(
                    value = filterText,
                    onValueChange = { filterText = it },
                    label = {
                        Text(if (strings.isArabic) "تصفية التخصصات العلمية..." else "Filter scientific disciplines...")
                    },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                    keyboardOptions = noExtractKeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = { focusManager.clearFocus() }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .bringIntoViewRequester(filterBringRequester)
                        .onFocusEvent { state ->
                            if (state.isFocused) {
                                scope.launch { filterBringRequester.bringIntoView() }
                            }
                        }
                        .testTag("specialties_filter_input")
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (strings.isArabic)
                        "اضغط على أي تخصص لاستكشاف أحدث الأبحاث، أو فعّل الجرس للاشتراك في التحديثات التلقائية."
                    else
                        "Tap any discipline to query indexed publications, or tap the bell to subscribe to automatic research updates.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    softWrap = true
                )
            }

            item(key = "specialties_nursing_hub_entry", contentType = "hub_banner") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("open_nursing_hub_from_specialties")
                        .clickable { showNursingHub = true },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MonitorHeart,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (strings.isArabic) "مركز التمريض والرعاية التنفسية" else "Nursing & Respiratory Care Hub",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                softWrap = true
                            )
                            Text(
                                text = if (strings.isArabic) "مناوبة SBAR، توازن السوائل I/O، حاسبة الجرعات والكلى، ومقاييس ICU دون اتصال" else "Offline SBAR Handover, Fluid I/O, Dosage/CrCl & Nursing/ICU Scales",
                                style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                softWrap = true
                            )
                        }
                    }
                }
            }

            item(key = "specialties_drug_center_entry", contentType = "hub_banner") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("open_drug_center_from_specialties")
                        .clickable { showDrugCenter = true },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Medication,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (strings.isArabic) "مركز الأدوية السريري (دون اتصال)" else "Offline Clinical Drug Center",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                softWrap = true
                            )
                            Text(
                                text = if (strings.isArabic) "بحث فوري في أدوية الطوارئ والعناية المركزة والمضادات الحيوية وتعديلات الكلى" else "Instant search across Emergency, ICU & Antibiotic monographs with CrCl warnings",
                                style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                softWrap = true
                            )
                        }
                    }
                }
            }

            item(key = "specialties_golden_hour_bundles", contentType = "golden_hour_bundles") {
                val bundles = remember(selectedTab, strings.isArabic) {
                    if (selectedTab == 0) {
                        listOf(
                            Triple(
                                if (strings.isArabic) "حزمة الساعة الأولى: الفشل التنفسي الحاد و ARDS" else "Golden Hour Bundle: Severe ARDS & Protective Ventilation",
                                "ESICM / ATS / SCCM",
                                if (strings.isArabic)
                                    "1. حجم جاري وقائي 4-6 مل/كغ من الوزن المثالي (PBW)\n2. ضغط الهضبة (Pplat) <= 30 سم ماء وضغط الدفع <= 14 سم ماء\n3. وضعية الانبطاح (Prone) >= 16 ساعة/يوم عند PaO2/FiO2 < 150"
                                else
                                    "1. Lung-protective Vt 4-6 mL/kg PBW\n2. Plateau pressure <= 30 cmH2O & Driving pressure <= 14 cmH2O\n3. Early Prone Positioning >= 16h/day if PaO2/FiO2 < 150 mmHg"
                            ),
                            Triple(
                                if (strings.isArabic) "حزمة الساعة الأولى: نوبة الربو الحادة المهددة للحياة" else "Golden Hour Bundle: Life-Threatening Acute Severe Asthma",
                                "GINA Track 1 & Emergency Protocol",
                                if (strings.isArabic)
                                    "1. أكسجين موجه لهدف SpO2 93-95% + سالبوتامول 5 ملغ وإبراتروبيوم 0.5 ملغ تبخير كل 20 دقيقة\n2. ميثيل بريدنيزولون وريدي 40-60 ملغ مبكراً خلال الساعة الأولى\n3. سلفات المغنيسيوم وريدياً 2 غرام خلال 20 دقيقة للحالات الشديدة"
                                else
                                    "1. Titrated O2 (SpO2 93-95%) + Salbutamol 5 mg & Ipratropium 0.5 mg nebulized q20min x3\n2. Early IV Methylprednisolone 40-60 mg (or Hydrocortisone 100 mg)\n3. IV Magnesium Sulfate 2 g over 20 min if FEV1/PEF < 40%"
                            )
                        )
                    } else {
                        listOf(
                            Triple(
                                if (strings.isArabic) "حزمة الساعة الأولى: الإنتان والصدمة الإنتانية (Hour-1 Bundle)" else "Golden Hour Bundle: Sepsis & Septic Shock (SSC Hour-1)",
                                "Surviving Sepsis Campaign / SCCM",
                                if (strings.isArabic)
                                    "1. قياس اللاكتات وسحب مزرعتين للدم قبل المضاد الحيوي\n2. إعطاء مضاد حيوي وريدي واسع الطيف خلال 60 دقيقة\n3. سوائل بلورية متوازنة 30 مل/كغ ونورإبينفرين لهدف MAP >= 65 مم زئبق"
                                else
                                    "1. Measure serum lactate & obtain 2 blood culture sets before antimicrobials\n2. Administer broad-spectrum IV empirical antibiotics within 60 min\n3. 30 mL/kg balanced crystalloid + Norepinephrine (0.05-0.5 mcg/kg/min) for MAP >= 65 mmHg"
                            ),
                            Triple(
                                if (strings.isArabic) "حزمة الساعة الأولى: الحماض الكيتوني السكري (DKA)" else "Golden Hour Bundle: Diabetic Ketoacidosis (DKA Hour-1)",
                                "ADA 2025/2026 ICU Protocol",
                                if (strings.isArabic)
                                    "1. إنعاش بالسوائل البلورية المتوازنة 15-20 مل/كغ في الساعة الأولى\n2. فحص البوتاسيوم (تأكد K+ >= 3.3 mEq/L قبل بدء الأنسولين)\n3. تسريب أنسولين منتظم وريدياً 0.1 وحدة/كغ/ساعة عبر المضخة"
                                else
                                    "1. Balanced crystalloid resuscitation 15-20 mL/kg in Hour 1\n2. Verify serum K+ >= 3.3 mEq/L prior to insulin initiation\n3. Regular insulin IV infusion 0.1 units/kg/hr with hourly BG & AG check"
                            )
                        )
                    }
                }
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("golden_hour_bundles_card"),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (strings.isArabic)
                                "حزمة الساعة الأولى للطوارئ والعناية (Golden Hour Bundles • دون اتصال)"
                            else
                                "Offline Golden Hour Emergency & ICU Bundles",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        bundles.forEach { (title, society, steps) ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "$title ($society)",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = steps,
                                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }

            items(
                items = filtered,
                key = { it.id.ifBlank { it.nameEn } },
                contentType = { "specialty_category_card" }
            ) { cat ->
                val isSubscribed = cat.nameEn in subscribedTopics
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("category_card_${cat.id}")
                        .clickable { onSelectCategory(cat) },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (strings.isArabic && cat.nameAr.isNotBlank()) cat.nameAr else cat.nameEn,
                                style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content),
                                softWrap = true
                            )
                            Text(
                                text = if (strings.isArabic) cat.nameEn else cat.nameAr,
                                style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                                color = MaterialTheme.colorScheme.primary,
                                softWrap = true
                            )
                            if (cat.description.isNotBlank()) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = cat.description,
                                    style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    softWrap = true,
                                    maxLines = 2
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        IconButton(
                            onClick = { onToggleSubscription(cat.nameEn) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("subscribe_category_${cat.id}")
                        ) {
                            Icon(
                                imageVector = if (isSubscribed) Icons.Filled.NotificationsActive else Icons.Filled.NotificationsNone,
                                contentDescription = if (isSubscribed) "Unsubscribe from topic" else "Subscribe to topic",
                                tint = if (isSubscribed) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            item(key = "specialties_copyright_footer", contentType = "footer") {
                CopyrightFooter(testTag = "specialties_copyright_footer")
            }
        }
    }
}
