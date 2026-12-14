package com.example.ui.capsule

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.capsule.ClinicalCapsules
import com.example.domain.capsule.CapsuleDose
import com.example.domain.capsule.CapsuleError
import com.example.domain.capsule.CapsuleLoad
import com.example.domain.capsule.CapsuleOrigin
import com.example.domain.capsule.CapsuleSeverity
import com.example.domain.capsule.CapsuleWarning
import com.example.domain.capsule.ClinicalCapsule
import com.example.domain.capsule.ClinicalCapsuleCatalog
import com.example.ui.theme.DeepSlateText
import com.example.ui.theme.HospitalIndigo
import com.example.ui.theme.HospitalIndigoBg
import com.example.ui.theme.MutedSlateText
import com.example.ui.theme.OpenAccessEmerald
import com.example.ui.theme.OpenAccessEmeraldBg
import com.example.ui.theme.PreprintAmber
import com.example.ui.theme.PreprintAmberBg
import com.example.ui.theme.SlateOutline
import com.example.ui.theme.SoftTealTint
import com.example.ui.theme.UrgentCrimson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The four-quadrant WHO capsule, inside the assistant: monograph, dosing, warnings, references.
 *
 * The screen's job is to be **honest about provenance**, because everything here is machine-extracted
 * WHO text rather than a signed hospital protocol:
 *
 * * an unreviewed capsule says so, in a banner, on every render — never a footnote;
 * * an empty dosing quadrant says "the source states no dose", not "loading failed";
 * * a cached copy says when it was fetched, and a stale one says the refresh failed and why;
 * * every dosing row can show its verbatim source quote on demand, so a reader can check the claim.
 *
 * Reading is offline-first: the cached copy is painted immediately and the network is a refresh in
 * the background. A phone with no signal still has the last capsules it saw.
 */
@Composable
fun ClinicalCapsuleSection(
    isArabic: Boolean,
    /** The question currently being asked; used only to pre-select a disease the reader named. */
    suggestedText: String = "",
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember(context) {
        runCatching { ClinicalCapsules.repository(context) }.getOrNull()
    }

    var selectedKey by remember { mutableStateOf<String?>(null) }
    var state by remember { mutableStateOf<CapsuleLoad?>(null) }
    var loading by remember { mutableStateOf(false) }
    var expandedQuadrant by remember { mutableStateOf<String?>(null) }

    // Pre-select the disease the clinician just asked about, when the question names one. A wrong
    // guess is cheap here (chips are visible and one tap away); `detect` is conservative on purpose.
    LaunchedEffect(suggestedText) {
        val guess = ClinicalCapsuleCatalog.detect(suggestedText)
        if (guess != null && guess != selectedKey) selectedKey = guess
    }

    LaunchedEffect(selectedKey) {
        val key = selectedKey ?: return@LaunchedEffect
        // Cache first, so an offline device paints immediately instead of showing a spinner.
        state = withContext(Dispatchers.IO) { runCatching { repository?.cached(key) }.getOrNull() } ?: state
        loading = true
        val fresh = withContext(Dispatchers.IO) { runCatching { repository?.load(key) }.getOrNull() }
        if (fresh != null) state = fresh
        loading = false
    }

    Card(
        modifier = modifier.fillMaxWidth().testTag("capsule_section"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = SoftTealTint)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.FactCheck, contentDescription = null, tint = HospitalIndigo)
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isArabic) "الصومعة السريرية الرباعية" else "Four-quadrant clinical capsule",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = DeepSlateText
                    )
                    Text(
                        text = if (isArabic) {
                            "من صفحات منظمة الصحة العالمية — مرجع غير مُراجَع"
                        } else {
                            "Built from WHO pages — unreviewed reference"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedSlateText
                    )
                }
                if (loading) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else if (selectedKey != null) {
                    IconButton(
                        onClick = {
                            val key = selectedKey ?: return@IconButton
                            scope.launch {
                                loading = true
                                val refreshed = withContext(Dispatchers.IO) {
                                    runCatching { repository?.load(key, forceRefresh = true) }.getOrNull()
                                }
                                if (refreshed != null) state = refreshed
                                loading = false
                            }
                        },
                        modifier = Modifier.testTag("capsule_refresh")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = if (isArabic) "تحديث" else "Refresh", tint = HospitalIndigo)
                    }
                }
            }

            // Disease chips. A scrolling row rather than FlowRow: no experimental layout API, and the
            // seven labels are short.
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ClinicalCapsuleCatalog.entries.forEach { entry ->
                    FilterChip(
                        selected = selectedKey == entry.key,
                        onClick = {
                            expandedQuadrant = null
                            selectedKey = if (selectedKey == entry.key) null else entry.key
                        },
                        label = {
                            Text(
                                text = if (isArabic) entry.labelAr else entry.labelEn,
                                style = MaterialTheme.typography.labelMedium
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = HospitalIndigoBg,
                            selectedLabelColor = HospitalIndigo
                        ),
                        modifier = Modifier.heightIn(min = 36.dp).testTag("capsule_chip_${entry.key}")
                    )
                }
            }

            val current = state
            when {
                selectedKey == null -> Text(
                    text = if (isArabic) {
                        "اختر مرضاً لعرض الصومعة. تُحفظ آخر نسخة على الجهاز وتُقرأ بلا إنترنت."
                    } else {
                        "Choose a disease to open its capsule. The last copy is kept on the device and reads offline."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedSlateText
                )

                current == null -> Unit

                current is CapsuleLoad.Unavailable -> CapsuleUnavailable(current, isArabic)

                current is CapsuleLoad.Ready -> {
                    CapsuleBadges(current, isArabic)
                    if (current.provisional) ProvisionalNotice(isArabic)
                    CapsuleBody(
                        load = current,
                        isArabic = isArabic,
                        expanded = expandedQuadrant,
                        onExpand = { key -> expandedQuadrant = if (expandedQuadrant == key) null else key }
                    )
                }
            }

            Text(
                text = if (isArabic) {
                    "مصدر آلي: يُستخرج من WHO ثم يُتحقّق من كل اقتباس. لا يُغني عن المراجعة الطبية."
                } else {
                    "Automated source: extracted from WHO with every quote verified. Not a substitute for clinical review."
                },
                style = MaterialTheme.typography.labelSmall,
                color = MutedSlateText
            )
        }
    }
}

@Composable
private fun CapsuleBadges(load: CapsuleLoad.Ready, isArabic: Boolean) {
    val capsule = load.capsule
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (capsule.review.isApproved) {
            CapsuleChip(
                text = if (isArabic) "مُعتمدة من ${capsule.review.approvedBy ?: "طبيب"}" else "Approved by ${capsule.review.approvedBy ?: "clinician"}",
                background = OpenAccessEmeraldBg,
                foreground = OpenAccessEmerald
            )
        } else {
            CapsuleChip(
                text = if (isArabic) "غير مُراجَعة" else "Unreviewed",
                background = PreprintAmberBg,
                foreground = PreprintAmber
            )
        }
        CapsuleChip(
            text = capsule.family.name.replace('_', ' '),
            background = HospitalIndigoBg,
            foreground = HospitalIndigo
        )
        if (load.origin == CapsuleOrigin.CACHE) {
            CapsuleChip(
                text = if (isArabic) "نسخة محفوظة" else "Saved copy",
                background = HospitalIndigoBg,
                foreground = HospitalIndigo
            )
        }
        val stamp = capsule.generatedAt.take(10)
        if (stamp.length == 10) {
            CapsuleChip(
                text = if (isArabic) "صدرت $stamp" else "Issued $stamp",
                background = HospitalIndigoBg,
                foreground = HospitalIndigo
            )
        }
    }

    if (load.stale) {
        Text(
            text = staleMessage(load, isArabic),
            style = MaterialTheme.typography.bodySmall,
            color = UrgentCrimson
        )
    }
    if (!capsule.review.isApproved && capsule.review.hint.isNotBlank()) {
        Text(
            text = capsule.review.hint,
            style = MaterialTheme.typography.labelSmall,
            color = PreprintAmber
        )
    }
}

@Composable
private fun CapsuleChip(text: String, background: androidx.compose.ui.graphics.Color, foreground: androidx.compose.ui.graphics.Color) {
    Surface(shape = RoundedCornerShape(6.dp), color = background) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = foreground,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun CapsuleBody(
    load: CapsuleLoad.Ready,
    isArabic: Boolean,
    expanded: String?,
    onExpand: (String) -> Unit
) {
    val capsule = load.capsule
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {

        QuadrantCard(
            key = "monograph",
            title = if (isArabic) "١ · المونوغراف" else "1 · Monograph",
            summary = capsule.monograph.definition.take(140),
            expanded = expanded == "monograph",
            onExpand = onExpand
        ) {
            MonographBody(capsule, isArabic)
        }

        QuadrantCard(
            key = "dosing",
            title = if (isArabic) "٢ · الجرعات" else "2 · Dosing",
            summary = if (capsule.dosing.items.isEmpty()) {
                if (isArabic) "لا جرعات في المصدر" else "No dosing in the source"
            } else {
                if (isArabic) "${capsule.dosing.items.size} صفّ" else "${capsule.dosing.items.size} row(s)"
            },
            expanded = expanded == "dosing",
            onExpand = onExpand,
            accent = if (capsule.dosing.items.isEmpty()) MutedSlateText else PreprintAmber
        ) {
            DosingBody(capsule, isArabic)
        }

        QuadrantCard(
            key = "warnings",
            title = if (isArabic) "٣ · التحذيرات" else "3 · Warnings",
            summary = if (capsule.warnings.items.isEmpty()) {
                if (isArabic) "لا تحذيرات في المصدر" else "No warnings in the source"
            } else {
                if (isArabic) "${capsule.warnings.items.size} تحذير" else "${capsule.warnings.items.size} warning(s)"
            },
            expanded = expanded == "warnings",
            onExpand = onExpand,
            accent = if (capsule.warnings.items.any { it.severity == CapsuleSeverity.CRITICAL }) UrgentCrimson else PreprintAmber
        ) {
            WarningsBody(capsule, isArabic)
        }

        QuadrantCard(
            key = "references",
            title = if (isArabic) "٤ · المراجع" else "4 · References",
            summary = if (isArabic) "${capsule.references.size} رابط مسحوب" else "${capsule.references.size} fetched link(s)",
            expanded = expanded == "references",
            onExpand = onExpand
        ) {
            ReferencesBody(capsule, isArabic)
        }
    }
}

@Composable
private fun QuadrantCard(
    key: String,
    title: String,
    summary: String,
    expanded: Boolean,
    onExpand: (String) -> Unit,
    accent: androidx.compose.ui.graphics.Color = HospitalIndigo,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth().testTag("capsule_quadrant_$key"),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = accent,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { onExpand(key) }, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = title,
                        tint = accent
                    )
                }
            }
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = DeepSlateText,
                maxLines = 3
            )
            if (expanded) {
                Spacer(Modifier.height(2.dp))
                content()
            }
        }
    }
}

@Composable
private fun MonographBody(capsule: ClinicalCapsule, isArabic: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (capsule.monograph.definition.isNotBlank()) {
            Text(capsule.monograph.definition, style = MaterialTheme.typography.bodyMedium, color = DeepSlateText)
        }
        if (capsule.monograph.burden.isNotBlank()) {
            LabelledList(if (isArabic) "العبء" else "Burden", listOf(capsule.monograph.burden))
        }
        LabelledList(if (isArabic) "التشخيص" else "Diagnosis", capsule.monograph.diagnosis)
        LabelledList(if (isArabic) "التدبير" else "Management", capsule.monograph.managementOutline)
        LabelledList(if (isArabic) "نقاط مفتاحية" else "Key points", capsule.monograph.keyPoints)
    }
}

@Composable
private fun LabelledList(label: String, items: List<String>) {
    if (items.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = HospitalIndigo)
        items.forEach { item ->
            Row(verticalAlignment = Alignment.Top) {
                Text("• ", style = MaterialTheme.typography.bodySmall, color = MutedSlateText)
                Text(item, style = MaterialTheme.typography.bodySmall, color = DeepSlateText)
            }
        }
    }
}

@Composable
private fun DosingBody(capsule: ClinicalCapsule, isArabic: Boolean) {
    if (capsule.dosing.items.isEmpty()) {
        // The important case. The bot publishes an empty quadrant when the WHO source states no dose,
        // and a clinician must read that as a statement about the source — not as a broken screen.
        Row(verticalAlignment = Alignment.Top) {
            Icon(Icons.Filled.Info, contentDescription = null, tint = MutedSlateText, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (isArabic) {
                    "لا تُدرج صفحة المصدر جرعات. لم تُملأ هذه الخانة تقديراً — أضِف مصدراً يحمل الجرعات " +
                        "(دليل علاجي من WHO) ليُملأ تلقائياً بنفس التحقّق."
                } else {
                    "The source page states no doses. This quadrant was left empty rather than filled from " +
                        "memory — add a dosing-bearing WHO guideline source and it fills itself, with the same quote check."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MutedSlateText
            )
        }
        if (capsule.dosing.note.isNotBlank()) {
            Text(capsule.dosing.note, style = MaterialTheme.typography.labelSmall, color = MutedSlateText)
        }
        return
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        capsule.dosing.items.forEach { CapsuleDoseRow(it, isArabic) }
    }
}

@Composable
private fun CapsuleDoseRow(dose: CapsuleDose, isArabic: Boolean) {
    var showQuote by remember(dose.drug) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(dose.drug, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = DeepSlateText)
        if (dose.adultDose.isNotBlank()) DoseLine(if (isArabic) "بالغ" else "Adult", dose.adultDose)
        if (dose.paediatricDose.isNotBlank()) DoseLine(if (isArabic) "طفل" else "Child", dose.paediatricDose)
        if (dose.route.isNotBlank()) DoseLine(if (isArabic) "الطريق" else "Route", dose.route)
        if (dose.duration.isNotBlank()) DoseLine(if (isArabic) "المدة" else "Duration", dose.duration)
        if (dose.sourceQuote.isNotBlank()) {
            TextButton(
                onClick = { showQuote = !showQuote },
                modifier = Modifier.heightIn(min = 36.dp)
            ) {
                Icon(Icons.Filled.FormatQuote, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (isArabic) "الاقتباس من المصدر" else "Source quote",
                    style = MaterialTheme.typography.labelSmall,
                    color = HospitalIndigo
                )
            }
            if (showQuote) {
                Surface(shape = RoundedCornerShape(6.dp), color = HospitalIndigoBg) {
                    Text(
                        text = "“${dose.sourceQuote}”",
                        style = MaterialTheme.typography.labelSmall,
                        color = DeepSlateText,
                        modifier = Modifier.padding(8.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun DoseLine(label: String, value: String) {
    Row(verticalAlignment = Alignment.Top) {
        Text(
            text = "$label: ",
            style = MaterialTheme.typography.bodySmall,
            color = MutedSlateText,
            modifier = Modifier.width(64.dp)
        )
        Text(value, style = MaterialTheme.typography.bodySmall, color = DeepSlateText)
    }
}

@Composable
private fun WarningsBody(capsule: ClinicalCapsule, isArabic: Boolean) {
    if (capsule.warnings.items.isEmpty()) {
        Text(
            text = if (isArabic) "لم تُذكر تحذيرات في هذه الصفحة." else "No warnings are stated on this page.",
            style = MaterialTheme.typography.bodySmall,
            color = MutedSlateText
        )
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        capsule.warnings.items.forEach { CapsuleWarningRow(it) }
    }
}

@Composable
private fun CapsuleWarningRow(warning: CapsuleWarning) {
    val colour = when (warning.severity) {
        CapsuleSeverity.CRITICAL -> UrgentCrimson
        CapsuleSeverity.MAJOR -> PreprintAmber
        CapsuleSeverity.MINOR -> MutedSlateText
        CapsuleSeverity.UNKNOWN -> MutedSlateText
    }
    Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surface) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(8.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                Icons.Filled.Warning,
                contentDescription = warning.severity.name,
                tint = colour,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(6.dp))
            Column {
                if (warning.topic.isNotBlank()) {
                    Text(
                        text = warning.topic,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = colour
                    )
                }
                Text(warning.text, style = MaterialTheme.typography.bodySmall, color = DeepSlateText)
            }
        }
    }
}

@Composable
private fun ReferencesBody(capsule: ClinicalCapsule, isArabic: Boolean) {
    val uriHandler = LocalUriHandler.current
    if (capsule.references.isEmpty()) {
        Text(
            text = if (isArabic) "لا مراجع مسحوبة." else "No fetched references.",
            style = MaterialTheme.typography.bodySmall,
            color = MutedSlateText
        )
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        capsule.references.forEach { reference ->
            TextButton(
                onClick = { runCatching { uriHandler.openUri(reference.url) } },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = reference.title,
                        style = MaterialTheme.typography.labelMedium,
                        color = HospitalIndigo,
                        maxLines = 2
                    )
                    Text(
                        text = reference.url,
                        style = MaterialTheme.typography.labelSmall,
                        color = MutedSlateText,
                        maxLines = 1
                    )
                    if (reference.sha256.isNotBlank()) {
                        Text(
                            text = if (isArabic) {
                                "بصمة المحتوى: ${reference.sha256.take(12)}…"
                            } else {
                                "content sha256: ${reference.sha256.take(12)}…"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = SlateOutline
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CapsuleUnavailable(unavailable: CapsuleLoad.Unavailable, isArabic: Boolean) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(PreprintAmberBg, RoundedCornerShape(8.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = errorMessage(unavailable.error, isArabic),
            style = MaterialTheme.typography.bodySmall,
            color = DeepSlateText
        )
        if (unavailable.detail.isNotBlank()) {
            Text(
                text = unavailable.detail,
                style = MaterialTheme.typography.labelSmall,
                color = MutedSlateText,
                maxLines = 2
            )
        }
    }
}

/**
 * The one thing the reader must know about a fallback: nothing here was published, and nothing here is
 * a dose.
 *
 * Styled as a warning rather than as part of the capsule, because the four quadrants below are real
 * components with a real layout; a reader who skims must not mistake navigation text for a monograph.
 */
@Composable
private fun ProvisionalNotice(isArabic: Boolean) {
    androidx.compose.foundation.layout.Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .background(PreprintAmberBg, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Text(
            text = if (isArabic) {
                "نسخة احتياطية مؤقتة: الكبسولة المنشورة غير متاحة الآن. لا تُؤخذ منها أي جرعة — " +
                    "الجرعات في القسم الأول من الإجابة والبروتوكول المعتمد."
            } else {
                "Provisional fallback: the published capsule is unavailable right now. Take no dose from " +
                    "this screen — doses live in Section 1 and the approved ward protocol."
            },
            style = MaterialTheme.typography.labelSmall,
            color = DeepSlateText
        )
    }
}

/** One sentence per failure, because "error" is not a diagnosis. */
private fun errorMessage(error: CapsuleError, isArabic: Boolean): String = when (error) {
    CapsuleError.OFFLINE -> if (isArabic) {
        "لا يوجد اتصال. لم تُحفظ نسخة بعد لهذا المرض."
    } else {
        "No connection, and no saved copy for this disease yet."
    }
    CapsuleError.CHALLENGE -> if (isArabic) {
        "الخادم ردّ بتحدٍّ أمني من Cloudflare بدل الصومعة — يحتاج مسار /capsules/ إلى استثناء WAF."
    } else {
        "Cloudflare answered with its challenge page instead of the capsule — /capsules/ needs the WAF exception."
    }
    CapsuleError.NOT_PUBLISHED -> if (isArabic) {
        "الخادم لا ينشر صومعة لهذا المرض بعد."
    } else {
        "The server does not publish a capsule for this disease yet."
    }
    CapsuleError.SERVER_ERROR -> if (isArabic) {
        "خطأ في الخادم. أعد المحاولة لاحقاً."
    } else {
        "Server error. Try again later."
    }
    CapsuleError.MALFORMED -> if (isArabic) "الردّ ليس JSON صالحاً." else "The response was not valid JSON."
    CapsuleError.UNSUPPORTED_SCHEMA -> if (isArabic) {
        "إصدار مخطط غير مدعوم — حدّث التطبيق لقراءة هذه الصومعة."
    } else {
        "Unsupported schema version — update the app to read this capsule."
    }
    CapsuleError.INCOMPLETE -> if (isArabic) "حمولة ناقصة من الخادم." else "The server returned an incomplete capsule."
    CapsuleError.INVALID_KEY -> if (isArabic) "مفتاح مرض غير صالح." else "Unknown disease key."
    CapsuleError.PROVISIONAL -> if (isArabic) {
        "نسخة احتياطية مؤقتة — لم تُنشر بعد صومعة لهذا المرض على الخادم."
    } else {
        "Provisional fallback — no capsule for this disease has been published by the server yet."
    }
}

private fun staleMessage(load: CapsuleLoad.Ready, isArabic: Boolean): String {
    val reason = when (load.warning) {
        CapsuleError.OFFLINE -> if (isArabic) "بلا اتصال" else "offline"
        CapsuleError.CHALLENGE -> if (isArabic) "تحدٍّ أمني" else "challenge"
        CapsuleError.NOT_PUBLISHED -> if (isArabic) "غير منشورة على الخادم" else "not published"
        CapsuleError.SERVER_ERROR -> if (isArabic) "خطأ خادم" else "server error"
        CapsuleError.MALFORMED, CapsuleError.INCOMPLETE -> if (isArabic) "ردّ غير صالح" else "invalid response"
        CapsuleError.UNSUPPORTED_SCHEMA -> if (isArabic) "إصدار غير مدعوم" else "unsupported schema"
        CapsuleError.PROVISIONAL -> if (isArabic) "نسخة احتياطية" else "provisional fallback"
        CapsuleError.INVALID_KEY, null -> ""
    }
    val stamp = formatAge(load.fetchedAtMillis)
    return if (isArabic) {
        "نسخة محفوظة منذ $stamp${if (reason.isBlank()) "" else " — تعذّر التحديث: $reason"}"
    } else {
        "Saved copy from $stamp${if (reason.isBlank()) "" else " — refresh failed: $reason"}"
    }
}

/** Deliberately coarse: minutes/hours/days. A stale capsule needs a sense of scale, not a timestamp. */
private fun formatAge(fetchedAtMillis: Long): String {
    if (fetchedAtMillis <= 0) return "—"
    val ageMillis = (System.currentTimeMillis() - fetchedAtMillis).coerceAtLeast(0)
    val minutes = ageMillis / 60_000
    val hours = minutes / 60
    val days = hours / 24
    return when {
        days >= 1 -> "$days d"
        hours >= 1 -> "$hours h"
        else -> "$minutes min"
    }
}
