package com.example.core.pdf

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import com.example.core.security.ClinicalSecurityGuard
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ClinicalPdfSection(
    val sectionTitle: String,
    val lines: List<String>
)

data class ClinicalPdfReportPayload(
    val documentTitleAr: String,
    val documentTitleEn: String,
    val categoryBadge: String,
    val generatedTimestamp: String = ClinicalPdfExporter.currentTimestampString(),
    val sections: List<ClinicalPdfSection>,
    val warningBanner: String? = null
)

data class ClinicalPdfLineItem(
    val text: String,
    val isSectionHeader: Boolean = false,
    val isWarningBanner: Boolean = false
)

data class ClinicalPdfPagePlan(
    val pageNumber: Int,
    val totalPages: Int,
    val headerTitleEn: String,
    val headerTitleAr: String,
    val documentTitleAr: String,
    val documentTitleEn: String,
    val categoryBadge: String,
    val generatedTimestamp: String,
    val items: List<ClinicalPdfLineItem>,
    val footerEn: String,
    val footerAr: String
)

/**
 * Offline-First Official Clinical PDF Document Exporter (Filee Pattern).
 * Uses native Android [PdfDocument] and Storage Access Framework (SAF) with Zero-PII enforcement.
 */
object ClinicalPdfExporter {

    const val PAGE_WIDTH_PT = 595
    const val PAGE_HEIGHT_PT = 842
    const val DEFAULT_MAX_LINES_PER_PAGE = 32
    const val DEFAULT_MAX_CHARS_PER_LINE = 76

    const val OFFICIAL_HEADER_EN = "AL-ANHAR SCIENTIFIC JOURNAL - AL-ANHAR SPECIALIZED HOSPITAL"
    const val OFFICIAL_HEADER_AR = "مجلة الأنهار العلمية - مستشفى الأنهار التخصصي"

    const val OFFICIAL_FOOTER_AR =
        "تقرير مرجعي وتوثيقي رسمي — يجب مراجعته واعتماده سريرياً من الطبيب أو الممرض المختص قبل التنفيذ."
    const val OFFICIAL_FOOTER_EN =
        "Official Reference & Clinical Documentation Report — Must be verified and approved by the attending clinician."

    fun currentTimestampString(nowMillis: Long = System.currentTimeMillis()): String {
        return ClinicalSecurityGuard.safeExecute(fallback = "2026-11-25 00:00") {
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(nowMillis))
        }
    }

    /**
     * Generates a clean, formatted PDF file name for SAF CreateDocument("application/pdf").
     */
    fun buildSuggestedFileName(prefix: String, identifier: String = ""): String {
        return ClinicalSecurityGuard.safeExecute(fallback = "AlAnhar_Clinical_Report.pdf") {
            val cleanPrefix = prefix
                .replace(Regex("[^A-Za-z0-9_-]+"), "_")
                .trim('_')
                .ifBlank { "AlAnhar_Report" }
            val safeId = ClinicalSecurityGuard.deIdentifyPatientText(identifier)
                .replace(Regex("REDACTED-[A-Z]+"), "")
                .replace(Regex("[^A-Za-z0-9_-]+"), "_")
                .trim('_')
                .take(24)
            val base = if (safeId.isNotBlank()) "${cleanPrefix}_${safeId}" else cleanPrefix
            if (base.endsWith(".pdf", ignoreCase = true)) base else "$base.pdf"
        }
    }

    /**
     * Pure JVM-testable function that scrubs all fields in [payload] through [ClinicalSecurityGuard.deIdentifyPatientText].
     */
    fun prepareSanitizedPayload(payload: ClinicalPdfReportPayload): ClinicalPdfReportPayload {
        return ClinicalSecurityGuard.safeExecute(
            fallback = ClinicalPdfReportPayload(
                documentTitleAr = "تقرير سريري",
                documentTitleEn = "Clinical Report",
                categoryBadge = "CLINICAL REPORT",
                generatedTimestamp = currentTimestampString(),
                sections = emptyList(),
                warningBanner = null
            )
        ) {
            val cleanWarning = payload.warningBanner
                ?.takeIf { it.isNotBlank() }
                ?.let { ClinicalSecurityGuard.deIdentifyPatientText(it.trim()) }

            val cleanSections = payload.sections.mapNotNull { section ->
                val cleanTitle = ClinicalSecurityGuard.deIdentifyPatientText(section.sectionTitle.trim())
                val cleanLines = section.lines
                    .flatMap { raw -> raw.split("\n") }
                    .map { line -> ClinicalSecurityGuard.deIdentifyPatientText(line.trim()) }
                    .filter { it.isNotBlank() }
                if (cleanTitle.isBlank() && cleanLines.isEmpty()) {
                    null
                } else {
                    ClinicalPdfSection(
                        sectionTitle = cleanTitle.ifBlank { "Clinical Section" },
                        lines = if (cleanLines.isEmpty()) listOf("-") else cleanLines
                    )
                }
            }

            ClinicalPdfReportPayload(
                documentTitleAr = ClinicalSecurityGuard.deIdentifyPatientText(payload.documentTitleAr.trim())
                    .ifBlank { "تقرير سريري رسمي" },
                documentTitleEn = ClinicalSecurityGuard.deIdentifyPatientText(payload.documentTitleEn.trim())
                    .ifBlank { "Official Clinical Report" },
                categoryBadge = ClinicalSecurityGuard.deIdentifyPatientText(payload.categoryBadge.trim())
                    .ifBlank { "CLINICAL REPORT" },
                generatedTimestamp = ClinicalSecurityGuard.deIdentifyPatientText(payload.generatedTimestamp.trim())
                    .ifBlank { currentTimestampString() },
                sections = cleanSections,
                warningBanner = cleanWarning
            )
        }
    }

    /**
     * Pure word-wrapping helper ensuring long lines never get clipped horizontally on A4 pages.
     */
    fun wrapTextLine(line: String, maxCharsPerLine: Int = DEFAULT_MAX_CHARS_PER_LINE): List<String> {
        val safeMax = maxCharsPerLine.coerceAtLeast(20)
        val trimmed = line.trim()
        if (trimmed.isEmpty()) return emptyList()
        if (trimmed.length <= safeMax) return listOf(trimmed)

        val words = trimmed.split(Regex("\\s+"))
        val wrapped = mutableListOf<String>()
        var currentLine = StringBuilder()

        for (word in words) {
            if (word.length > safeMax) {
                if (currentLine.isNotEmpty()) {
                    wrapped.add(currentLine.toString())
                    currentLine = StringBuilder()
                }
                var idx = 0
                while (idx < word.length) {
                    val end = (idx + safeMax).coerceAtMost(word.length)
                    wrapped.add(word.substring(idx, end))
                    idx = end
                }
            } else if (currentLine.isEmpty()) {
                currentLine.append(word)
            } else if (currentLine.length + 1 + word.length <= safeMax) {
                currentLine.append(' ').append(word)
            } else {
                wrapped.add(currentLine.toString())
                currentLine = StringBuilder(word)
            }
        }
        if (currentLine.isNotEmpty()) {
            wrapped.add(currentLine.toString())
        }
        return wrapped
    }

    /**
     * Pure JVM-testable pagination engine that sanitizes [payload], wraps long lines, and splits
     * content across A4 pages (595 x 842 pt) with official headers and footers on every page.
     */
    fun paginateReportLines(
        payload: ClinicalPdfReportPayload,
        maxLinesPerPage: Int = DEFAULT_MAX_LINES_PER_PAGE,
        maxCharsPerLine: Int = DEFAULT_MAX_CHARS_PER_LINE
    ): List<ClinicalPdfPagePlan> {
        return ClinicalSecurityGuard.safeExecute(fallback = emptyList()) {
            val sanitized = prepareSanitizedPayload(payload)
            val safeLinesPerPage = maxLinesPerPage.coerceIn(8, 50)
            val safeCharsPerLine = maxCharsPerLine.coerceIn(24, 120)

            val allItems = mutableListOf<ClinicalPdfLineItem>()

            sanitized.warningBanner?.takeIf { it.isNotBlank() }?.let { banner ->
                wrapTextLine(banner, safeCharsPerLine).forEach { wrappedBannerLine ->
                    allItems.add(
                        ClinicalPdfLineItem(
                            text = wrappedBannerLine,
                            isSectionHeader = false,
                            isWarningBanner = true
                        )
                    )
                }
            }

            sanitized.sections.forEach { section ->
                wrapTextLine(section.sectionTitle, safeCharsPerLine).forEach { headerLine ->
                    allItems.add(
                        ClinicalPdfLineItem(
                            text = headerLine,
                            isSectionHeader = true,
                            isWarningBanner = false
                        )
                    )
                }
                section.lines.forEach { rawLine ->
                    wrapTextLine(rawLine, safeCharsPerLine).forEach { bodyLine ->
                        allItems.add(
                            ClinicalPdfLineItem(
                                text = bodyLine,
                                isSectionHeader = false,
                                isWarningBanner = false
                            )
                        )
                    }
                }
            }

            if (allItems.isEmpty()) {
                allItems.add(
                    ClinicalPdfLineItem(
                        text = "-",
                        isSectionHeader = false,
                        isWarningBanner = false
                    )
                )
            }

            val chunks = allItems.chunked(safeLinesPerPage)
            val totalPages = chunks.size.coerceAtLeast(1)

            chunks.mapIndexed { index, pageItems ->
                ClinicalPdfPagePlan(
                    pageNumber = index + 1,
                    totalPages = totalPages,
                    headerTitleEn = OFFICIAL_HEADER_EN,
                    headerTitleAr = OFFICIAL_HEADER_AR,
                    documentTitleAr = sanitized.documentTitleAr,
                    documentTitleEn = sanitized.documentTitleEn,
                    categoryBadge = sanitized.categoryBadge,
                    generatedTimestamp = sanitized.generatedTimestamp,
                    items = pageItems,
                    footerEn = OFFICIAL_FOOTER_EN,
                    footerAr = OFFICIAL_FOOTER_AR
                )
            }
        }
    }

    /**
     * Renders [payload] as an official multi-page A4 PDF document to [outputStream].
     */
    fun exportToOutputStream(
        payload: ClinicalPdfReportPayload,
        outputStream: OutputStream
    ): Boolean {
        return ClinicalSecurityGuard.safeExecute(fallback = false) {
            val pagePlans = paginateReportLines(payload)
            if (pagePlans.isEmpty()) return@safeExecute false

            val pdfDocument = PdfDocument()
            try {
                pagePlans.forEach { plan ->
                    val pageInfo = PdfDocument.PageInfo.Builder(
                        PAGE_WIDTH_PT,
                        PAGE_HEIGHT_PT,
                        plan.pageNumber
                    ).create()
                    val page = pdfDocument.startPage(pageInfo)
                    drawPageContent(page.canvas, plan)
                    pdfDocument.finishPage(page)
                }
                pdfDocument.writeTo(outputStream)
                outputStream.flush()
                true
            } finally {
                try {
                    pdfDocument.close()
                } catch (_: Throwable) {
                }
            }
        }
    }

    /**
     * Writes the official PDF document directly to a Storage Access Framework [uri].
     */
    fun exportToUri(
        context: Context,
        uri: Uri,
        payload: ClinicalPdfReportPayload
    ): Boolean {
        return ClinicalSecurityGuard.safeExecute(fallback = false) {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                exportToOutputStream(payload, out)
            } ?: false
        }
    }

    private fun drawPageContent(canvas: Canvas, plan: ClinicalPdfPagePlan) {
        val marginX = 36f
        val contentWidth = PAGE_WIDTH_PT - (marginX * 2f)

        val headerBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(18, 46, 89)
            style = Paint.Style.FILL
        }
        val headerWhiteBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val headerGoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(235, 203, 139)
            textSize = 10.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val titleBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(18, 46, 89)
            textSize = 12.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(90, 102, 120)
            textSize = 9.5f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(180, 192, 210)
            strokeWidth = 1.2f
        }
        val sectionBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(235, 241, 250)
            style = Paint.Style.FILL
        }
        val sectionTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(18, 46, 89)
            textSize = 10.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val warningBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(254, 236, 234)
            style = Paint.Style.FILL
        }
        val warningBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(185, 28, 28)
            style = Paint.Style.STROKE
            strokeWidth = 1.2f
        }
        val warningTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(153, 27, 27)
            textSize = 10f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(30, 41, 59)
            textSize = 10f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
        val footerTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(100, 116, 139)
            textSize = 8.2f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }

        // 1. Official Top Institutional Banner
        val headerRect = RectF(marginX, 24f, marginX + contentWidth, 74f)
        canvas.drawRoundRect(headerRect, 6f, 6f, headerBgPaint)
        canvas.drawText(plan.headerTitleEn, marginX + 12f, 44f, headerWhiteBoldPaint)
        canvas.drawText(plan.headerTitleAr, marginX + 12f, 62f, headerGoldPaint)

        // 2. Document Title, Category Badge, Timestamp & Page Counter
        canvas.drawText("${plan.documentTitleEn}  •  ${plan.documentTitleAr}", marginX, 94f, titleBoldPaint)
        val metaLine =
            "[${plan.categoryBadge}]   Generated: ${plan.generatedTimestamp}   Page ${plan.pageNumber} of ${plan.totalPages}"
        canvas.drawText(metaLine, marginX, 110f, metaPaint)
        canvas.drawLine(marginX, 118f, marginX + contentWidth, 118f, dividerPaint)

        // 3. Body Lines (Sections, Warning Banners, and Content Lines)
        var cursorY = 136f
        val maxBodyY = PAGE_HEIGHT_PT - 76f

        for (item in plan.items) {
            if (cursorY > maxBodyY) break
            when {
                item.isWarningBanner -> {
                    val boxRect = RectF(marginX, cursorY - 12f, marginX + contentWidth, cursorY + 7f)
                    canvas.drawRoundRect(boxRect, 4f, 4f, warningBgPaint)
                    canvas.drawRoundRect(boxRect, 4f, 4f, warningBorderPaint)
                    canvas.drawText("ALERT: ${item.text}", marginX + 8f, cursorY + 1f, warningTextPaint)
                    cursorY += 23f
                }

                item.isSectionHeader -> {
                    cursorY += 4f
                    val secRect = RectF(marginX, cursorY - 12f, marginX + contentWidth, cursorY + 6f)
                    canvas.drawRoundRect(secRect, 4f, 4f, sectionBgPaint)
                    canvas.drawText(item.text, marginX + 8f, cursorY, sectionTextPaint)
                    cursorY += 21f
                }

                else -> {
                    canvas.drawText(item.text, marginX + 6f, cursorY, bodyTextPaint)
                    cursorY += 17f
                }
            }
        }

        // 4. Persistent Official Medical Disclaimer Footer
        val footerTopY = PAGE_HEIGHT_PT - 56f
        canvas.drawLine(marginX, footerTopY, marginX + contentWidth, footerTopY, dividerPaint)
        canvas.drawText(plan.footerAr, marginX, footerTopY + 16f, footerTextPaint)
        canvas.drawText(plan.footerEn, marginX, footerTopY + 30f, footerTextPaint)
    }
}
