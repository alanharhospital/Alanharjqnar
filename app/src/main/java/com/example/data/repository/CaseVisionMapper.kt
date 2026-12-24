package com.example.data.repository

import com.example.domain.model.AiProviderId
import com.example.domain.model.ClinicalCaseAnalysisResult
import com.example.domain.model.MissingInfoItem
import com.example.domain.model.MissingPriority
import com.example.domain.vision.CaseVisionPrompt

/**
 * PR-021 — the reply from the vision pass, turned into the typed result the tabs read.
 *
 * ## Two paths, deliberately
 *
 * The prompt asks for one raw JSON object, and when the model obeys, [ClinicalCasePromptAndParser] already
 * knows how to parse every field — differentials, ranked rationale, the reference-dose table. That path is
 * preferred and used unchanged.
 *
 * But the model on the other side of the vision route is an 11-billion-parameter reader, not the case
 * analyzer's 70-billion writer, and it sometimes answers in the four sections as prose. Discarding that
 * reply would mean the clinician photographed a film, waited, and got an error. So the fallback keeps the
 * four sections in the fields the tabs already render, states plainly that the reply was prose, and leaves
 * the ranked differentials empty rather than inventing them — an empty list is honest; a fabricated one is
 * the failure this whole product exists to avoid.
 *
 * ## What it never does
 *
 * It never throws, never drops the reply, and never claims a citation the model did not write. The caller
 * uses `null` only to mean "there is nothing here at all".
 */
object CaseVisionMapper {

    /** The label the result carries in the UI, so the clinician knows the image pass answered. */
    const val VISION_PROVIDER_LABEL: String = "Cloudflare Vision (llama-3.2-11b-instruct)"

    /** Lines in the investigation section that describe something *missing* rather than requested. */
    private val MISSING_MARKERS = listOf(
        "ناقص", "غير متوفر", "لم يُجرَ", "لم يجر", "مفقود", "missing", "not available", "not performed"
    )

    /**
     * @param reply the raw text the gateway returned (already unwrapped from the envelope).
     * @param isArabic which section headings to expect in the fallback path.
     * @return the typed result, or null when the reply is blank.
     */
    fun map(reply: String, isArabic: Boolean): ClinicalCaseAnalysisResult? {
        val text = reply.trim()
        if (text.isEmpty()) return null

        // 1. The contract path: the model obeyed, and the parser knows every field.
        runCatching {
            return ClinicalCasePromptAndParser.parseCaseAnalysisJson(
                rawText = text,
                providerId = AiProviderId.CLOUDFLARE,
                providerLabel = VISION_PROVIDER_LABEL
            )
        }

        // 2. The prose path: keep the four sections where the tabs already look for them.
        val sections = CaseVisionPrompt.splitSections(text)
        val investigationLines = bulletLines(sections.three)
        val referenceLines = bulletLines(sections.four)
        val missing = investigationLines
            .filter { line -> MISSING_MARKERS.any { marker -> line.contains(marker, ignoreCase = true) } }
            .take(8)
            .map { line ->
                MissingInfoItem(
                    fieldName = line.take(90),
                    priority = MissingPriority.IMPORTANT,
                    whyItMatters = if (isArabic) {
                        "ذكره تقرير قراءة الصورة كعنصر ناقص في هذه الحالة."
                    } else {
                        "Named as missing for this case by the image reading."
                    }
                )
            }

        val topic = cleanLine(sections.one.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty())
            .take(120)
            .ifBlank { if (isArabic) "تقييم حالة سريرية" else "Clinical case evaluation" }

        return ClinicalCaseAnalysisResult(
            identifiedTopic = topic,
            availableInformationSummary = sections.one.ifBlank { text },
            establishedMedicalEvidence = sections.one,
            publishedGuidelinesSummary = sections.two,
            researchFindingsSummary = sections.three,
            aiEducationalInterpretation = buildString {
                append(sections.joined())
                if (sections.two.isBlank() || sections.four.isBlank()) {
                    append("\n\n")
                    append(
                        if (isArabic) {
                            "ملاحظة: عادت قراءة الصورة نصاً لا JSON، فبقيت الأقسام كما وردت ولم تُستخرج " +
                                "التشخيصات التفريقية المرتّبة أو جدول الجرعات آلياً."
                        } else {
                            "Note: the image pass answered in prose, not JSON, so the sections were kept as " +
                                "written and the ranked differentials and dose table were not extracted."
                        }
                    )
                }
            },
            missingInformation = missing,
            assessmentChecklist = emptyList(),
            differentialDiagnoses = emptyList(),
            relevantInvestigations = investigationLines.take(12),
            traceableReferences = referenceLines.take(12),
            rankedDifferentialRationale = emptyList(),
            protocolDoses = emptyList(),
            providerLabel = VISION_PROVIDER_LABEL
        )
    }

    /** Bullet lines of a section, stripped of the bullet glyph and any markdown emphasis. */
    fun bulletLines(section: String): List<String> =
        section.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .filter { it.startsWith("-") || it.startsWith("*") || it.startsWith("•") || it.startsWith("–") || it.matches(Regex("^\\d+[.)]\\s+.*")) }
            .map { cleanLine(it) }
            .filter { it.isNotBlank() }
            .toList()

    /** Removes list markers and emphasis from one line. */
    fun cleanLine(line: String): String =
        line.trim()
            .removePrefix("**")
            .removeSuffix("**")
            .trimStart('-', '*', '•', '–', ' ')
            .replace("**", "")
            .trim()
}
