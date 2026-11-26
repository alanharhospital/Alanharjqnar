package com.example.core.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClinicalPdfExporterTest {

    @Test
    fun prepareSanitizedPayload_scrubsPatientNameMrnAndPhoneNumbersAcrossAllFields() {
        val rawPayload = ClinicalPdfReportPayload(
            documentTitleAr = "تقرير تسليم مناوبة — اسم المريض: أحمد محمد العلي",
            documentTitleEn = "SBAR Handover — Patient Name: John Smith",
            categoryBadge = "SBAR CLINICAL HANDOVER",
            generatedTimestamp = "2026-11-25 20:30",
            warningBanner = "Critical Alert for MRN: 99887766 — Contact 0501234567 immediately",
            sections = listOf(
                ClinicalPdfSection(
                    sectionTitle = "S - Situation (MRN: 12345678)",
                    lines = listOf(
                        "Patient Name: Khalid Al-Mansoor admitted to Adult ICU Bed 4.",
                        "Medical Record Number: AB-908172, family phone +966551122334.",
                        "Hemodynamically on Noradrenaline 0.15 mcg/kg/min (15.75 mL/hr)."
                    )
                )
            )
        )

        val sanitized = ClinicalPdfExporter.prepareSanitizedPayload(rawPayload)

        assertFalse(sanitized.documentTitleAr.contains("أحمد محمد العلي"))
        assertFalse(sanitized.documentTitleEn.contains("John Smith"))
        assertTrue(sanitized.documentTitleEn.contains("[REDACTED-NAME]"))

        val warning = sanitized.warningBanner.orEmpty()
        assertFalse(warning.contains("99887766"))
        assertFalse(warning.contains("0501234567"))
        assertTrue(warning.contains("[REDACTED-MRN]"))
        assertTrue(warning.contains("[REDACTED-PHONE]"))

        val firstSection = sanitized.sections.first()
        assertFalse(firstSection.sectionTitle.contains("12345678"))
        val joinedLines = firstSection.lines.joinToString("\n")
        assertFalse(joinedLines.contains("Khalid Al-Mansoor"))
        assertFalse(joinedLines.contains("AB-908172"))
        assertFalse(joinedLines.contains("966551122334"))
        assertTrue(joinedLines.contains("Noradrenaline 0.15 mcg/kg/min (15.75 mL/hr)"))
    }

    @Test
    fun paginateReportLines_splitsLongLinesAndMultiPageSectionsWithoutLosingContent() {
        val longClinicalLine =
            "Continuous intravenous infusion titration protocol for septic shock: start at 0.05 mcg/kg/min and titrate every 3 to 5 minutes to maintain MAP >= 65 mmHg while monitoring lactate clearance and urine output."

        val sections = (1..12).map { index ->
            ClinicalPdfSection(
                sectionTitle = "Clinical Section #$index",
                lines = listOf(
                    "Line A for section $index: $longClinicalLine",
                    "Line B for section $index: Standard dilution 4 mg in 50 mL D5W (80 mcg/mL).",
                    "Line C for section $index: Dual-source verification Ghourab 2016 and Hassan ICU."
                )
            )
        }

        val payload = ClinicalPdfReportPayload(
            documentTitleAr = "بطاقة الدواء السريرية وحساب التسريب",
            documentTitleEn = "Official ICU Monograph & Infusion Calculation Report",
            categoryBadge = "ICU INFUSION & DOSAGE REPORT",
            generatedTimestamp = "2026-11-25 20:40",
            sections = sections,
            warningBanner = "HIGH-ALERT MEDICATION: Infuse via central venous line whenever possible."
        )

        val pages = ClinicalPdfExporter.paginateReportLines(
            payload = payload,
            maxLinesPerPage = 16,
            maxCharsPerLine = 60
        )

        assertTrue("Expected multi-page pagination for 12 sections", pages.size >= 4)

        pages.forEachIndexed { idx, plan ->
            assertEquals(idx + 1, plan.pageNumber)
            assertEquals(pages.size, plan.totalPages)
            assertEquals(ClinicalPdfExporter.OFFICIAL_HEADER_EN, plan.headerTitleEn)
            assertEquals(ClinicalPdfExporter.OFFICIAL_HEADER_AR, plan.headerTitleAr)
            assertEquals(ClinicalPdfExporter.OFFICIAL_FOOTER_EN, plan.footerEn)
            assertEquals(ClinicalPdfExporter.OFFICIAL_FOOTER_AR, plan.footerAr)
            assertTrue(plan.items.size <= 16)
            plan.items.forEach { item ->
                assertTrue(
                    "Wrapped line exceeded maxCharsPerLine: ${item.text.length}",
                    item.text.length <= 60
                )
            }
        }

        val allRenderedText = pages.flatMap { it.items }.joinToString(" ") { it.text }
        for (i in 1..12) {
            assertTrue(
                "Missing Clinical Section #$i after pagination",
                allRenderedText.contains("Clinical Section #$i")
            )
        }
        assertTrue(allRenderedText.contains("Ghourab 2016"))
        assertTrue(allRenderedText.contains("Hassan ICU"))
    }

    @Test
    fun buildSuggestedFileName_formatsCleanPdfExtensionAndStripsPii() {
        val sbarFile = ClinicalPdfExporter.buildSuggestedFileName(
            prefix = "AlAnhar_SBAR_Report",
            identifier = "ICU-Bed-04 MRN: 998877"
        )
        assertTrue(sbarFile.startsWith("AlAnhar_SBAR_Report"))
        assertTrue(sbarFile.endsWith(".pdf"))
        assertFalse(sbarFile.contains("998877"))

        val drugFile = ClinicalPdfExporter.buildSuggestedFileName(
            prefix = "AlAnhar_Monograph_Infusion",
            identifier = "Noradrenaline (Norepinephrine)"
        )
        assertEquals("AlAnhar_Monograph_Infusion_Noradrenaline_Norepineph.pdf", drugFile)
    }
}
