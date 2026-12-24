package com.example.data.repository

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristic
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.domain.model.ClinicalCaseAnalysisResult
import com.example.domain.model.ClinicalCaseInput
import com.example.domain.model.ResearchArticle
import com.example.domain.model.SafetyScreenResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class PdfExportResult(
    val file: File,
    val pageCount: Int,
    val languageCode: String
)

class ClinicalReportPdfExporter(private val context: Context) {

    companion object {
        const val VERBATIM_COPYRIGHT = "«حقوق الطبع والتنسيق محفوظة لدى الدكتور عمار القحوي»"
        private const val DISCLAIMER_AR =
            "تنويه: الحقوق تخص إعداد وتنسيق التطبيق ومحتواه الأصلي فقط، ولا تعني ملكية الأبحاث أو الإرشادات الخارجية."
        private const val DISCLAIMER_EN =
            "Notice: Copyright covers the app's original content, preparation, and formatting only, not ownership of external articles, guidelines, or references."

        const val PAGE_WIDTH = 595
        const val PAGE_HEIGHT = 842
        private const val MARGIN_X = 38f
        private const val TOP_MARGIN = 42f
        private const val RUNNING_HEADER_TOP = 34f
        private const val FOOTER_LINE_Y = 784f
        private const val MAX_BODY_Y = 774f
    }

    private sealed interface ReportBlock {
        data class Banner(
            val titleLayout: StaticLayout,
            val subtitleLayout: StaticLayout,
            val disclaimerLayout: StaticLayout
        ) : ReportBlock

        data class Section(
            val headingLayout: StaticLayout,
            val bodyLayout: StaticLayout,
            val isAlert: Boolean
        ) : ReportBlock
    }

    private sealed interface PageDrawOp {
        data class BannerCard(
            val topY: Float,
            val height: Float,
            val titleLayout: StaticLayout,
            val subtitleLayout: StaticLayout,
            val disclaimerLayout: StaticLayout
        ) : PageDrawOp

        data class TextSlice(
            val layout: StaticLayout,
            val startLine: Int,
            val endLine: Int,
            val x: Float,
            val y: Float,
            val accentBarColor: Int? = null
        ) : PageDrawOp
    }

    private class PreparedReportDocument(
        val isArabic: Boolean,
        val pages: List<List<PageDrawOp>>,
        val contentWidthInt: Int,
        val primaryDirection: TextDirectionHeuristic,
        val activeRegular: Typeface,
        val activeBold: Typeface,
        val cairoBold: Typeface
    )

    suspend fun exportDeidentifiedReportPdf(
        caseInput: ClinicalCaseInput,
        safety: SafetyScreenResult,
        analysis: ClinicalCaseAnalysisResult,
        studies: List<ResearchArticle>,
        isArabic: Boolean = false
    ): Result<File> = exportDeidentifiedReportWithMetadata(
        caseInput = caseInput,
        safety = safety,
        analysis = analysis,
        studies = studies,
        isArabic = isArabic
    ).map { it.file }

    suspend fun exportDeidentifiedReportWithMetadata(
        caseInput: ClinicalCaseInput,
        safety: SafetyScreenResult,
        analysis: ClinicalCaseAnalysisResult,
        studies: List<ResearchArticle>,
        isArabic: Boolean = false
    ): Result<PdfExportResult> = withContext(Dispatchers.IO) {
        try {
            val reportsDir = File(context.filesDir, "reports")
            if (!reportsDir.exists()) reportsDir.mkdirs()
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
            val langSuffix = if (isArabic) "AR" else "EN"
            val outFile = File(reportsDir, "AlAnhar_Clinical_Report_${langSuffix}_$timestamp.pdf")
            exportToTargetFile(
                outFile = outFile,
                caseInput = caseInput,
                safety = safety,
                analysis = analysis,
                studies = studies,
                isArabic = isArabic,
                timestampLabel = timestamp
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun exportToTargetFile(
        outFile: File,
        caseInput: ClinicalCaseInput,
        safety: SafetyScreenResult,
        analysis: ClinicalCaseAnalysisResult,
        studies: List<ResearchArticle>,
        isArabic: Boolean,
        timestampLabel: String = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
    ): Result<PdfExportResult> {
        return try {
            outFile.parentFile?.let { if (!it.exists()) it.mkdirs() }
            val prepared = prepareReportDocument(
                caseInput = caseInput,
                safety = safety,
                analysis = analysis,
                studies = studies,
                isArabic = isArabic,
                timestampLabel = timestampLabel
            )

            val document = PdfDocument()
            for (idx in prepared.pages.indices) {
                val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, idx + 1).create()
                val page = document.startPage(pageInfo)
                drawPreparedPage(page.canvas, prepared, idx)
                document.finishPage(page)
            }

            outFile.outputStream().use { document.writeTo(it) }
            document.close()

            Result.success(
                PdfExportResult(
                    file = outFile,
                    pageCount = prepared.pages.size,
                    languageCode = if (isArabic) "ar" else "en"
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    internal fun renderPreviewBitmaps(
        caseInput: ClinicalCaseInput,
        safety: SafetyScreenResult,
        analysis: ClinicalCaseAnalysisResult,
        studies: List<ResearchArticle>,
        isArabic: Boolean,
        timestampLabel: String = "2026-11-20 19:00",
        scale: Float = 2f
    ): List<Bitmap> {
        val prepared = prepareReportDocument(
            caseInput = caseInput,
            safety = safety,
            analysis = analysis,
            studies = studies,
            isArabic = isArabic,
            timestampLabel = timestampLabel
        )
        val widthPx = (PAGE_WIDTH * scale).toInt()
        val heightPx = (PAGE_HEIGHT * scale).toInt()
        return prepared.pages.indices.map { idx ->
            val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            canvas.scale(scale, scale)
            drawPreparedPage(canvas, prepared, idx)
            bitmap
        }
    }

    private fun prepareReportDocument(
        caseInput: ClinicalCaseInput,
        safety: SafetyScreenResult,
        analysis: ClinicalCaseAnalysisResult,
        studies: List<ResearchArticle>,
        isArabic: Boolean,
        timestampLabel: String
    ): PreparedReportDocument {
        val cairoBase = runCatching { ResourcesCompat.getFont(context, R.font.cairo) }.getOrNull()
            ?: Typeface.SANS_SERIF
        val cairoBold = Typeface.create(cairoBase, Typeface.BOLD)
        val latinBase = runCatching { ResourcesCompat.getFont(context, R.font.plus_jakarta_sans) }.getOrNull()
            ?: Typeface.SANS_SERIF
        val latinBold = Typeface.create(latinBase, Typeface.BOLD)

        val activeRegular = if (isArabic) cairoBase else latinBase
        val activeBold = if (isArabic) cairoBold else latinBold
        val contentWidthInt = (PAGE_WIDTH - MARGIN_X * 2).toInt()
        val bannerInnerWidthInt = (contentWidthInt - 24).coerceAtLeast(200)

        val primaryDirection: TextDirectionHeuristic =
            if (isArabic) TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR

        val bannerTitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 14.5f
            typeface = activeBold
            color = Color.WHITE
        }
        val bannerSubPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 9.2f
            typeface = activeRegular
            color = Color.rgb(226, 232, 240)
        }
        val bannerWarnPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 8.8f
            typeface = activeBold
            color = Color.rgb(254, 240, 138)
        }
        val headingPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 11f
            typeface = activeBold
            color = Color.rgb(13, 148, 136)
        }
        val alertHeadingPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 11f
            typeface = activeBold
            color = Color.rgb(185, 28, 28)
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 9.5f
            typeface = activeRegular
            color = Color.rgb(30, 41, 59)
        }
        val alertBodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 9.5f
            typeface = activeBold
            color = Color.rgb(153, 27, 27)
        }

        fun makeBodyPaint(text: String, isAlert: Boolean): TextPaint {
            val hasAr = containsArabic(text)
            val base = if (isAlert) alertBodyPaint else bodyPaint
            if (hasAr && !isArabic) {
                return TextPaint(base).apply {
                    typeface = if (isAlert) cairoBold else cairoBase
                }
            }
            return base
        }

        fun buildLayout(
            text: String,
            paint: TextPaint,
            widthPx: Int,
            direction: TextDirectionHeuristic
        ): StaticLayout {
            val safeText = text.ifBlank { if (isArabic) "غير متوفر" else "Not reported / None" }
            return StaticLayout.Builder
                .obtain(safeText, 0, safeText.length, paint, widthPx)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setTextDirection(direction)
                .setLineSpacing(2.0f, 1.16f)
                .setIncludePad(true)
                .build()
        }

        fun isolateLatinRun(text: String): String {
            return if (isArabic && !containsArabic(text)) "\u2066$text\u2069" else text
        }

        fun isolateUrls(text: String): String {
            if (!isArabic) return text
            return text.split("\n").joinToString("\n") { line ->
                if (line.contains("http://") || line.contains("https://") || line.contains("DOI:")) {
                    line.replace(Regex("(https?://\\S+)")) { match ->
                        "\u2066${match.value}\u2069"
                    }
                } else line
            }
        }

        val notEntered = if (isArabic) "غير مدخل" else "Not entered"
        val notReported = if (isArabic) "غير متوفر / لا يوجد" else "Not reported / None"

        val titleText = if (isArabic) {
            "الذكاء السريري — مستشفى الأنهار التخصصي (تقرير تعليمي منزوع المعرفات)"
        } else {
            "AL-ANHAR CLINICAL INTELLIGENCE — EDUCATIONAL CASE REPORT"
        }
        val subtitleText = if (isArabic) {
            "المجلة العلمية الرقمية | دعم معرفي سريري بدون أي بيانات تعريف مريض | التاريخ: \u2066$timestampLabel\u2069"
        } else {
            "Al-Anhar Specialized Hospital | De-identified Knowledge-Support Report | Generated: $timestampLabel"
        }
        val disclaimerBannerText = if (isArabic) {
            "تنبيه طبي: أداة دعم معرفي تعليمي فقط وليست تشخيصاً تلقائياً أو أمراً علاجياً. لا يحتوي التقرير على أي بيانات شخصية للمريض."
        } else {
            "DISCLAIMER: Educational clinical knowledge-support only. Not an autonomous diagnosis or treatment order. Zero patient identifiers."
        }

        val blocks = mutableListOf<ReportBlock>()
        blocks += ReportBlock.Banner(
            titleLayout = buildLayout(titleText, bannerTitlePaint, bannerInnerWidthInt, primaryDirection),
            subtitleLayout = buildLayout(subtitleText, bannerSubPaint, bannerInnerWidthInt, primaryDirection),
            disclaimerLayout = buildLayout(disclaimerBannerText, bannerWarnPaint, bannerInnerWidthInt, primaryDirection)
        )

        fun addSection(titleAr: String, titleEn: String, rawBody: String, isAlert: Boolean = false) {
            val heading = if (isArabic) titleAr else titleEn
            val cleaned = isolateUrls(rawBody.ifBlank { notReported })
            val sectionDir = if (isArabic) TextDirectionHeuristics.RTL
            else if (containsArabic(cleaned)) TextDirectionHeuristics.FIRSTSTRONG_LTR
            else TextDirectionHeuristics.LTR
            val headingLayout = buildLayout(
                heading,
                if (isAlert) alertHeadingPaint else headingPaint,
                contentWidthInt,
                primaryDirection
            )
            val bodyLayout = buildLayout(
                cleaned,
                makeBodyPaint(cleaned, isAlert),
                contentWidthInt - 10,
                sectionDir
            )
            blocks += ReportBlock.Section(headingLayout, bodyLayout, isAlert)
        }

        addSection(
            "1. تعريف الحالة (منزوعة المعرفات)",
            "1. Case Identification (De-identified)",
            if (isArabic) "الموضوع المحدد: ${analysis.identifiedTopic.ifBlank { notEntered }}\nوقت التقرير: \u2066$timestampLabel\u2069"
            else "Topic Identified: ${analysis.identifiedTopic.ifBlank { notEntered }}\nReport Timestamp: $timestampLabel"
        )
        addSection(
            "2. الانطباع السريري والتشخيص المبدئي",
            "2. Preliminary Diagnosis / Impression",
            caseInput.preliminaryDiagnosis.ifBlank { notEntered }
        )
        addSection(
            "3. الملخص العلمي وتفسير الحالة التعليمي",
            "3. Clinical Summary & Educational Interpretation",
            analysis.aiEducationalInterpretation
        )
        addSection(
            "4. البيانات السريرية المتوفرة",
            "4. Available Patient Information",
            analysis.availableInformationSummary.ifBlank { caseInput.buildDeidentifiedSummaryText(isArabic) }
        )
        addSection(
            "5. البيانات السريرية المفقودة ذات الأولوية",
            "5. Missing Clinical Information",
            analysis.missingInformation.joinToString("\n") {
                "\u2066[${it.priority.name}]\u2069 ${it.fieldName}: ${it.whyItMatters}"
            }
        )
        addSection(
            "6. المعايير التشخيصية والدليل الطبي الراسخ",
            "6. Relevant Diagnostic Criteria & Established Evidence",
            analysis.establishedMedicalEvidence
        )
        val diffText = if (analysis.differentialDiagnoses.isNotEmpty()) {
            analysis.differentialDiagnoses.joinToString("\n\n") { d ->
                if (isArabic) {
                    "${d.conditionName}: ${d.definition}\nمؤيدات: ${d.supportingFeatures.joinToString("، ")}\nالمعايير: ${d.diagnosticCriteria}"
                } else {
                    "${d.conditionName}: ${d.definition}\nSupporting: ${d.supportingFeatures.joinToString(", ")}\nCriteria: ${d.diagnosticCriteria}"
                }
            }
        } else {
            val fallbackSyndrome = com.example.core.search.MedicalSearchAccelerator.resolveMajorClinicalSyndrome(analysis.identifiedTopic)
            if (fallbackSyndrome != null) {
                if (isArabic) "1. ${fallbackSyndrome.canonicalTitleAr} — المعايير: ${fallbackSyndrome.confirmatoryWorkupAr}\n2. متلازمات الطوارئ المتقاطعة ضمن تخصص ${fallbackSyndrome.specialty.titleAr}"
                else "1. ${fallbackSyndrome.canonicalTitleEn} — Criteria: ${fallbackSyndrome.confirmatoryWorkupEn}\n2. Acute Differential Syndromes within ${fallbackSyndrome.specialty.titleEn}"
            } else {
                if (isArabic) "تشخيص تفريقي بحسب المعايير السريرية المعتمدة" else "Clinical differential diagnosis guided by authoritative society standards."
            }
        }
        addSection(
            "7. التشخيص التفريقي (للتقييم المهني فقط)",
            "7. Differential Diagnosis (For Professional Evaluation Only)",
            diffText
        )

        val investigationsText = if (analysis.relevantInvestigations.isNotEmpty()) {
            analysis.relevantInvestigations.joinToString("\n") { "• $it" }
        } else {
            val fallbackSyndrome = com.example.core.search.MedicalSearchAccelerator.resolveMajorClinicalSyndrome(analysis.identifiedTopic)
            if (fallbackSyndrome != null) {
                if (isArabic) "• ${fallbackSyndrome.confirmatoryWorkupAr}" else "• ${fallbackSyndrome.confirmatoryWorkupEn}"
            } else {
                if (isArabic) "• تخطيط القلب 12 مسرى وفحوصات الدم الأساسية ووظائف الكلى والكبد والشوارد" else "• 12-lead ECG, comprehensive metabolic panel, and organ clearance tests"
            }
        }
        addSection(
            "8. الفحوصات الاستقصائية ذات الصلة",
            "8. Relevant Investigations",
            investigationsText
        )
        // The ranking rationale and the reference doses belong in the signed printout, not only on
        // screen: the report is what gets filed and reviewed, and a dose without its attribution is
        // the part a reviewer cannot check.
        if (analysis.rankedDifferentialRationale.isNotEmpty()) {
            addSection(
                "8أ. مبررات ترتيب التشخيص التفريقي",
                "8a. Differential Ranking Rationale",
                analysis.rankedDifferentialRationale.joinToString("\n") { "• $it" }
            )
        }
        if (analysis.protocolDoses.isNotEmpty()) {
            addSection(
                "8ب. الجرعات المرجعية المعتمدة (للمراجعة — ليست أمراً علاجياً)",
                "8b. Approved Reference Doses (for review, not an order)",
                analysis.protocolDoses.joinToString("\n") { it.render(isArabic) }
            )
        }
        addSection(
            "9. مؤشرات السلامة السريرية والتنبيهات",
            "9. Clinical Safety Considerations",
            buildString {
                append(isolateLatinRun(safety.escalationMessage))
                if (safety.flags.isNotEmpty()) {
                    append("\n")
                    append(
                        safety.flags.joinToString("\n") {
                            val line = "${it.parameter}: ${it.observedValue} (${it.clinicalConcern})"
                            "• ${isolateLatinRun(line)}"
                        }
                    )
                }
            },
            isAlert = safety.flags.isNotEmpty()
        )

        val guidelinesText = analysis.publishedGuidelinesSummary.ifBlank {
            val fallbackSyndrome = com.example.core.search.MedicalSearchAccelerator.resolveMajorClinicalSyndrome(analysis.identifiedTopic)
            if (fallbackSyndrome != null) {
                if (isArabic) "الإرشادات المعتمدة (${fallbackSyndrome.defaultGuidelines.joinToString(", ")} & ${fallbackSyndrome.authoritativeReference})"
                else "Authoritative Guidelines (${fallbackSyndrome.defaultGuidelines.joinToString(", ")} & ${fallbackSyndrome.authoritativeReference})"
            } else {
                if (isArabic) "الإرشادات السريرية المعتمدة الصادرة عن الجمعيات الطبية المتخصصة" else "Authoritative clinical practice guidelines from specialty societies."
            }
        }
        addSection(
            "10. الإرشادات السريرية المنشورة ذات الصلة",
            "10. Relevant Published Guidelines",
            guidelinesText
        )

        val studiesText = if (studies.isNotEmpty()) {
            studies.take(6).joinToString("\n") {
                val entry = "${it.title} (${it.journal}, ${it.publicationDate}) DOI: ${it.doi}"
                "• ${isolateLatinRun(entry)}"
            }
        } else {
            val fallbackSyndrome = com.example.core.search.MedicalSearchAccelerator.resolveMajorClinicalSyndrome(analysis.identifiedTopic)
            if (fallbackSyndrome != null) {
                if (isArabic) "• ${fallbackSyndrome.authoritativeReference}" else "• ${fallbackSyndrome.authoritativeReference}"
            } else {
                if (isArabic) "الأبحاث والدراسات المرجعية في مجلات الطب الباطني والعناية المركزة" else "Indexed clinical literature from internal medicine and critical care journals."
            }
        }
        addSection(
            "11. أحدث الأبحاث العلمية الداعمة",
            "11. Latest Scientific Research",
            studiesText
        )

        val researchSummaryText = analysis.researchFindingsSummary.ifBlank {
            val fallbackSyndrome = com.example.core.search.MedicalSearchAccelerator.resolveMajorClinicalSyndrome(analysis.identifiedTopic)
            if (fallbackSyndrome != null) {
                if (isArabic) "سياق الأدلة السريرية مستند إلى ${fallbackSyndrome.authoritativeReference} وإرشادات ${fallbackSyndrome.defaultGuidelines.joinToString(", ")}."
                else "Clinical evidence context synthesized from ${fallbackSyndrome.authoritativeReference} and ${fallbackSyndrome.defaultGuidelines.joinToString(", ")} guidelines."
            } else {
                if (isArabic) "مقارنة الأدلة السريرية بحسب الإرشادات الدولية المعتمدة" else "Evidence synthesis aligned with international clinical practice standards."
            }
        }
        addSection(
            "12. مقارنة الأدلة والسياق البحثي",
            "12. Evidence Comparison & Research Context",
            researchSummaryText
        )
        // PR-023 — STRICT CITATION BINDING. Every reference line is resolved against the bundled capsule
        // index: a line that carries an indexed `capsule_id` prints `… — [capsule_id]`, and a line that
        // resolves to no hospital artefact is labelled «غير مُتحقَّق منه من أصول المستشفى» instead of being
        // presented as traceable. Duplicates collapse by capsule id first, which is the only key that
        // survives the same guideline being formatted twice.
        val capsuleIndex = com.example.core.clinical.HospitalCapsuleRegistry.current()
        val allRefs = capsuleIndex.annotateAll(
            analysis.traceableReferences +
                studies.mapNotNull { s -> s.doi.takeIf { it.isNotBlank() }?.let { "https://doi.org/$it" } }
        )
        // Cirrhosis of the record: what the bundled assets hold right now, printed as a ratio rather than
        // implied. `0/219` is an honest answer; an empty section thirteen presented as complete is not.
        val capsuleProvenance = capsuleIndex.documents.joinToString(" · ") { doc ->
            "${doc.bookId} ${doc.completeness}" + if (doc.isPending) " (${doc.status})" else ""
        }
        val referencesText = buildString {
            append(allRefs.joinToString("\n") { "• $it" })
            if (capsuleProvenance.isNotBlank()) {
                if (isNotEmpty()) append("\n")
                append(if (isArabic) "◇ أصول الكبسولات المدمجة: $capsuleProvenance" else "◇ Bundled capsule sources: $capsuleProvenance")
            }
        }
        addSection(
            "13. المراجع العلمية الموثقة",
            "13. Traceable Scientific References",
            referencesText
        )

        val pages = mutableListOf<MutableList<PageDrawOp>>()
        var currentPageOps = mutableListOf<PageDrawOp>()
        pages += currentPageOps
        var currentY = TOP_MARGIN

        fun startNewPage() {
            currentPageOps = mutableListOf()
            pages += currentPageOps
            currentY = TOP_MARGIN + 18f
        }

        for (block in blocks) {
            when (block) {
                is ReportBlock.Banner -> {
                    val bannerHeight = 12f +
                        block.titleLayout.height + 4f +
                        block.subtitleLayout.height + 6f +
                        block.disclaimerLayout.height + 12f
                    currentPageOps += PageDrawOp.BannerCard(
                        topY = currentY,
                        height = bannerHeight,
                        titleLayout = block.titleLayout,
                        subtitleLayout = block.subtitleLayout,
                        disclaimerLayout = block.disclaimerLayout
                    )
                    currentY += bannerHeight + 14f
                }
                is ReportBlock.Section -> {
                    val headingH = block.headingLayout.height.toFloat()
                    val minFirstLinesH = if (block.bodyLayout.lineCount > 0) {
                        (block.bodyLayout.getLineBottom(0) - block.bodyLayout.getLineTop(0)).toFloat()
                    } else 14f

                    if (currentY + headingH + 4f + minFirstLinesH > MAX_BODY_Y) {
                        startNewPage()
                    }

                    currentPageOps += PageDrawOp.TextSlice(
                        layout = block.headingLayout,
                        startLine = 0,
                        endLine = block.headingLayout.lineCount,
                        x = MARGIN_X,
                        y = currentY
                    )
                    currentY += headingH + 4f

                    val bodyX = if (isArabic) MARGIN_X else MARGIN_X + 10f
                    val accentColor = if (block.isAlert) Color.rgb(185, 28, 28) else Color.rgb(13, 148, 136)

                    var lineIdx = 0
                    val totalLines = block.bodyLayout.lineCount
                    while (lineIdx < totalLines) {
                        var endLine = lineIdx
                        val baseTop = block.bodyLayout.getLineTop(lineIdx)
                        while (endLine < totalLines) {
                            val nextBottom = block.bodyLayout.getLineBottom(endLine)
                            if (currentY + (nextBottom - baseTop) <= MAX_BODY_Y) {
                                endLine++
                            } else {
                                break
                            }
                        }
                        if (endLine == lineIdx) {
                            startNewPage()
                            continue
                        }
                        currentPageOps += PageDrawOp.TextSlice(
                            layout = block.bodyLayout,
                            startLine = lineIdx,
                            endLine = endLine,
                            x = bodyX,
                            y = currentY,
                            accentBarColor = accentColor
                        )
                        val sliceH = (block.bodyLayout.getLineBottom(endLine - 1) - baseTop).toFloat()
                        currentY += sliceH
                        lineIdx = endLine
                        if (lineIdx < totalLines) {
                            startNewPage()
                        }
                    }
                    currentY += 10f
                }
            }
        }

        return PreparedReportDocument(
            isArabic = isArabic,
            pages = pages,
            contentWidthInt = contentWidthInt,
            primaryDirection = primaryDirection,
            activeRegular = activeRegular,
            activeBold = activeBold,
            cairoBold = cairoBold
        )
    }

    private fun drawPreparedPage(
        canvas: Canvas,
        prepared: PreparedReportDocument,
        pageIndex: Int
    ) {
        val isArabic = prepared.isArabic
        val totalPages = prepared.pages.size
        val pageNumber = pageIndex + 1
        val ops = prepared.pages[pageIndex]

        val bannerBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(11, 60, 93) }
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(203, 213, 225)
            strokeWidth = 0.8f
        }
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 2.5f }

        val runningHeaderPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 8.2f
            typeface = prepared.activeBold
            color = Color.rgb(100, 116, 139)
        }
        val footerCopyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 8.2f
            typeface = prepared.cairoBold
            color = Color.rgb(15, 23, 42)
        }
        val footerDisclaimerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 7.4f
            typeface = prepared.activeRegular
            color = Color.rgb(71, 85, 105)
        }
        val footerPagePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 8.2f
            typeface = prepared.activeBold
            color = Color.rgb(11, 60, 93)
        }

        if (pageNumber > 1) {
            val runningTitle = if (isArabic) {
                "المجلة العلمية الرقمية – مستشفى الأنهار التخصصي | تابع التقرير السريري"
            } else {
                "AL-ANHAR CLINICAL INTELLIGENCE | DE-IDENTIFIED CASE REPORT (CONTINUED)"
            }
            val rhLayout = StaticLayout.Builder
                .obtain(runningTitle, 0, runningTitle.length, runningHeaderPaint, prepared.contentWidthInt)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setTextDirection(prepared.primaryDirection)
                .build()
            drawTextLayout(canvas, rhLayout, MARGIN_X, RUNNING_HEADER_TOP - 14f)
            canvas.drawLine(MARGIN_X, RUNNING_HEADER_TOP + 4f, PAGE_WIDTH - MARGIN_X, RUNNING_HEADER_TOP + 4f, dividerPaint)
        }

        for (op in ops) {
            when (op) {
                is PageDrawOp.BannerCard -> {
                    val rect = RectF(MARGIN_X, op.topY, PAGE_WIDTH - MARGIN_X, op.topY + op.height)
                    canvas.drawRoundRect(rect, 8f, 8f, bannerBgPaint)
                    var dy = op.topY + 12f
                    val textX = MARGIN_X + 12f
                    drawTextLayout(canvas, op.titleLayout, textX, dy)
                    dy += op.titleLayout.height + 4f
                    drawTextLayout(canvas, op.subtitleLayout, textX, dy)
                    dy += op.subtitleLayout.height + 6f
                    drawTextLayout(canvas, op.disclaimerLayout, textX, dy)
                }
                is PageDrawOp.TextSlice -> {
                    val sliceTop = op.layout.getLineTop(op.startLine)
                    val sliceBottom = op.layout.getLineBottom(op.endLine - 1)
                    val sliceHeight = (sliceBottom - sliceTop).toFloat()

                    op.accentBarColor?.let { barColor ->
                        accentPaint.color = barColor
                        val barX = if (isArabic) PAGE_WIDTH - MARGIN_X - 2f else MARGIN_X + 2f
                        canvas.drawLine(barX, op.y + 2f, barX, op.y + sliceHeight - 2f, accentPaint)
                    }

                    canvas.save()
                    canvas.translate(op.x, op.y - sliceTop)
                    canvas.clipRect(0, sliceTop, op.layout.width, sliceBottom)
                    op.layout.draw(canvas)
                    canvas.restore()
                }
            }
        }

        canvas.drawLine(MARGIN_X, FOOTER_LINE_Y, PAGE_WIDTH - MARGIN_X, FOOTER_LINE_Y, dividerPaint)

        val pageNumStr = if (isArabic) {
            "صفحة $pageNumber من $totalPages"
        } else {
            "Page $pageNumber of $totalPages"
        }
        val pageNumLayout = StaticLayout.Builder
            .obtain(pageNumStr, 0, pageNumStr.length, footerPagePaint, 110)
            .setAlignment(if (isArabic) Layout.Alignment.ALIGN_NORMAL else Layout.Alignment.ALIGN_OPPOSITE)
            .setTextDirection(prepared.primaryDirection)
            .build()

        val footerTextWidth = (prepared.contentWidthInt - 116).coerceAtLeast(200)
        val copyLayout = StaticLayout.Builder
            .obtain(VERBATIM_COPYRIGHT, 0, VERBATIM_COPYRIGHT.length, footerCopyPaint, footerTextWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setTextDirection(prepared.primaryDirection)
            .build()
        val discText = if (isArabic) DISCLAIMER_AR else DISCLAIMER_EN
        val discLayout = StaticLayout.Builder
            .obtain(discText, 0, discText.length, footerDisclaimerPaint, footerTextWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setTextDirection(prepared.primaryDirection)
            .build()

        val copyX = if (isArabic) PAGE_WIDTH - MARGIN_X - footerTextWidth else MARGIN_X
        val pageX = if (isArabic) MARGIN_X else PAGE_WIDTH - MARGIN_X - 110f

        drawTextLayout(canvas, copyLayout, copyX, FOOTER_LINE_Y + 5f)
        drawTextLayout(canvas, discLayout, copyX, FOOTER_LINE_Y + 18f)
        drawTextLayout(canvas, pageNumLayout, pageX, FOOTER_LINE_Y + 10f)
    }

    private fun drawTextLayout(canvas: Canvas, layout: StaticLayout, x: Float, y: Float) {
        canvas.save()
        canvas.translate(x, y)
        layout.draw(canvas)
        canvas.restore()
    }

    private fun containsArabic(text: String): Boolean =
        text.any { ch -> ch in '\u0600'..'\u06FF' || ch in '\u0750'..'\u077F' || ch in '\u08A0'..'\u08FF' }

    fun sharePdf(file: File): Result<Unit> {
        return try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(intent, "Share De-identified Clinical Report PDF").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun printPdf(activityContext: Context, file: File, jobName: String = file.nameWithoutExtension): Result<Unit> {
        return try {
            val printManager = activityContext.getSystemService(Context.PRINT_SERVICE) as? PrintManager
                ?: return Result.failure(IllegalStateException("Android Print service unavailable"))
            if (!file.exists()) {
                return Result.failure(IllegalStateException("PDF file does not exist: ${file.name}"))
            }

            val adapter = object : PrintDocumentAdapter() {
                override fun onLayout(
                    oldAttributes: PrintAttributes?,
                    newAttributes: PrintAttributes?,
                    cancellationSignal: CancellationSignal?,
                    callback: LayoutResultCallback?,
                    extras: Bundle?
                ) {
                    if (cancellationSignal?.isCanceled == true) {
                        callback?.onLayoutCancelled()
                        return
                    }
                    val info = PrintDocumentInfo.Builder(file.name)
                        .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                        .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                        .build()
                    callback?.onLayoutFinished(info, true)
                }

                override fun onWrite(
                    pages: Array<out PageRange>?,
                    destination: ParcelFileDescriptor?,
                    cancellationSignal: CancellationSignal?,
                    callback: WriteResultCallback?
                ) {
                    if (destination == null) {
                        callback?.onWriteFailed("Missing output descriptor")
                        return
                    }
                    try {
                        FileInputStream(file).use { input ->
                            FileOutputStream(destination.fileDescriptor).use { output ->
                                val buffer = ByteArray(8192)
                                while (true) {
                                    if (cancellationSignal?.isCanceled == true) {
                                        callback?.onWriteCancelled()
                                        return
                                    }
                                    val bytes = input.read(buffer)
                                    if (bytes < 0) break
                                    output.write(buffer, 0, bytes)
                                }
                            }
                        }
                        callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                    } catch (e: Exception) {
                        callback?.onWriteFailed(e.message ?: "Print write error")
                    }
                }
            }

            val attributes = PrintAttributes.Builder()
                .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                .build()

            printManager.print(jobName, adapter, attributes)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
