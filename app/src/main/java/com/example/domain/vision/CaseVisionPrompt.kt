package com.example.domain.vision

/**
 * PR-021 — the question a photograph of a fracture, a lab sheet or a report is asked with.
 *
 * ## Why this lives in `domain` and takes a `String`
 *
 * It takes the case as the *de-identified summary text* the app already sends, not as
 * `ClinicalCaseInput`. That keeps it free of Firebase and `org.json`, so the prompt can be executed by the
 * headless verification suite — a prompt this load-bearing (it decides whether the model answers in the
 * four sections or in prose) should be asserted by a test, not by reading it.
 *
 * ## What it enforces
 *
 * 1. **The orthopaedic canon** — Campbell's Operative Orthopaedics (15th ed.) is named as the reference
 *    for fracture classification, fixation strategy and hardware, because a model asked about a fracture
 *    without a named canon will happily invent an AO/OTA class from a two-word complaint.
 * 2. **The four sections**, in the order the hospital's contract already uses, with the *radiological*
 *    assessment as Section 1 (classification, AO/OTA, stability) rather than the general differential the
 *    text-only prompt leads with. An image question is answered about the image first.
 * 3. **Image discipline** — the model is told to say which findings are on the image, which are on the
 *    case sheet, and which are absent, so a "fracture line not visible on this film" is never paraphrased
 *    into an invented one.
 * 4. **The JSON contract** — the app's case card, the differential tab, the investigations tab and the
 *    therapeutics card are all filled from the typed result, so the reply must remain parseable. The
 *    four sections are mapped into the JSON fields by name, which is what keeps the tab auto-fill honest.
 */
object CaseVisionPrompt {

    /** The canon the orthopaedic answer is anchored to, as ordered. */
    const val ORTHOPAEDIC_CANON: String = "Campbell's Operative Orthopaedics (15th Edition)"

    /** The size of the canon as the hospital states it, quoted in both prompts so the two agree. */
    const val ORTHOPAEDIC_PROTOCOLS: Int = 3986

    /** The hospital's upload budget: long edge, and the ladder's floor for a readable report. */
    const val MAX_IMAGE_EDGE: Int = 1024

    /** The quality the ladder starts at; the compressor may descend to [ClinicalImageCompressor.MIN_QUALITY]. */
    const val JPEG_QUALITY: Int = 80

    /** The four headings, in order. ASCII digits and Arabic ordinals are both matched by [splitSections]. */
    val SECTION_HEADINGS_AR: List<String> = listOf(
        "القسم الأول",
        "القسم الثاني",
        "القسم الثالث",
        "القسم الرابع"
    )

    val SECTION_HEADINGS_EN: List<String> = listOf(
        "Section 1",
        "Section 2",
        "Section 3",
        "Section 4"
    )

    /** The reference line the four-section labels should read as, for the UI and for the tests. */
    fun sectionTitles(isArabic: Boolean): List<String> = if (isArabic) {
        listOf(
            "التقييم السريري والشعاعي (التصنيف، AO/OTA، ثبات الكسر)",
            "الخطة الجراحية والسريرية (استراتيجية التثبيت، العتاد، الجرعات المحسوبة بالوزن)",
            "ترشيد الاستقصاءات (ALARA) والفحوصات الناقصة",
            "المراجع والاستشهادات الحيّة الموثوقة"
        )
    } else {
        listOf(
            "Clinical & radiological assessment (classification, AO/OTA, fracture stability)",
            "Surgical & bedside therapeutics (fixation strategy, hardware, weight-based doses)",
            "Investigation governance (ALARA) and the missing critical tests",
            "Verified live citations and references"
        )
    }

    /**
     * The whole question: the JSON contract the app parses, the canon, the four sections, the image
     * discipline, and the case itself.
     *
     * @param caseSummary the de-identified case text (`ClinicalCaseInput.buildDeidentifiedSummaryText`).
     * @param isArabic whether to answer in Arabic (the app mirrors the question's language).
     */
    fun buildQuestion(caseSummary: String, isArabic: Boolean): String {
        val language = if (isArabic) {
            "Answer in Arabic. Keep drug names, classifications (AO/OTA, Gustilo-Anderson) and eponyms in " +
                "their standard Latin form beside the Arabic."
        } else {
            "Answer in English."
        }
        val sections = sectionTitles(isArabic)
        return """
            You are AL-ANHAR CLINICAL INTELLIGENCE reading an ATTACHED CLINICAL IMAGE together with a
            de-identified case sheet. The image is one of: a plain radiograph, a CT/MRI image, a
            laboratory printout, a radiology report, or an ECG tracing.

            ORTHOPAEDIC CANON (mandatory when the image shows bone or a fracture):
            - $ORTHOPAEDIC_CANON — the hospital's $ORTHOPAEDIC_PROTOCOLS-protocol canon — is the
              reference for fracture classification, fixation strategy,
              implant choice and the surgical approach. Cite it by name and edition.
            - Classify every fracture twice in Section 1: the descriptive pattern (open/closed, articular
              vs extra-articular, displacement) and the AO/OTA code when the image supports it. If the
              image does not show enough to code it, write "AO/OTA not codable from this image" — never
              guess a class.
            - State fracture stability and what it implies (non-operative vs operative), and name the
              fixation construct the canon recommends for that pattern with its weight-based drug plan.

            IMAGE DISCIPLINE (this is the difference between a reading and an invention):
            - Separate, explicitly: findings visible ON THE IMAGE, findings from the CASE SHEET, and what
              is ABSENT from both. A line not visible on the film is never described as seen.
            - Read every legible number on a laboratory printout with its unit, and refuse a value whose
              unit you cannot read (say "unit illegible") instead of assuming one.
            - If the image is unreadable, say exactly that in Section 1 and continue with the case sheet.

            FOUR-SECTION CONTRACT (the JSON fields are filled from these sections):
            1. ${sections[0]}
            2. ${sections[1]} — reference doses only, per mg/kg or mg, with renal adjustment and monitoring.
            3. ${sections[2]} — every requested test names the finding that justifies it. ALARA: state the
               modality, the reason, and the alternative that would avoid ionising radiation. Blood gas and
               chest imaging only with a documented trigger.
            4. ${sections[3]} — only the canon and the verified studies provided. Never fabricate a DOI,
               PMID or guideline year.

            SAFETY RULES (unchanged from the text analyzer):
            - Educational knowledge support, not an autonomous diagnosis and not an order sheet.
            - Never invent a measurement, a vital sign or a lab value.
            - Mark the impression preliminary when the data are insufficient, and list the missing items as
              ESSENTIAL, IMPORTANT or OPTIONAL with why each matters.

            OUTPUT FORMAT: reply with ONE raw JSON object, no markdown fences and no commentary, with exactly
            these keys — the four-sections map is stated in the parentheses:
            {
              "identifiedTopic": "string (the leading diagnosis or fracture pattern)",
              "availableInformationSummary": "string (case sheet + what the image shows, kept separate)",
              "establishedMedicalEvidence": "string (SECTION 1: clinical & radiological assessment)",
              "publishedGuidelinesSummary": "string (SECTION 2: surgical & bedside therapeutics, reference doses)",
              "researchFindingsSummary": "string (SECTION 3: investigation governance, ALARA, missing tests)",
              "aiEducationalInterpretation": "string (ranking rationale; say plainly what would change it)",
              "missingInformation": [{"fieldName": "string", "priority": "ESSENTIAL|IMPORTANT|OPTIONAL", "whyItMatters": "string"}],
              "assessmentChecklist": ["string"],
              "differentialDiagnoses": [{
                "conditionName": "string",
                "definition": "string",
                "supportingFeatures": ["string"],
                "featuresArguingAgainst": ["string"],
                "diagnosticCriteria": "string",
                "evaluationInvestigations": ["string"],
                "supportingReferences": ["string"]
              }],
              "relevantInvestigations": ["string"],
              "traceableReferences": ["string (SECTION 4)"],
              "rankedDifferentialRationale": ["string"],
              "protocolDoses": [{
                "drug": "string", "indication": "string", "referenceDose": "string",
                "renalAdjustment": "string", "monitoring": "string", "source": "string"
              }]
            }

            $language

            DE-IDENTIFIED CASE SHEET:
            ${caseSummary.ifBlank { "(the clinician entered no text; read the image alone and say so)" }}
        """.trimIndent()
    }

    /** The four sections of a reply, split tolerantly. */
    data class Sections(val one: String, val two: String, val three: String, val four: String) {
        fun asList(): List<String> = listOf(one, two, three, four)
        fun joined(): String = asList().filter { it.isNotBlank() }.joinToString("\n\n")
    }

    /**
     * Splits a prose reply into the four sections.
     *
     * Tolerant by design: the model may write `[القسم الأول: …]`, `**القسم الأول**`, `القسم 1` or
     * `Section 1 —`. What matters is that the clinician's four blocks survive, so the splitter looks for
     * the ordinal anywhere in a line rather than for one exact rendering.
     */
    fun splitSections(reply: String): Sections {
        if (reply.isBlank()) return Sections("", "", "", "")
        val lines = reply.lines()
        val starts = IntArray(4) { -1 }
        lines.forEachIndexed { index, raw ->
            val line = raw.trim()
            if (line.isEmpty()) return@forEachIndexed
            for (slot in 0 until 4) {
                if (starts[slot] != -1) continue
                val heading = SECTION_HEADINGS_AR[slot]
                val english = SECTION_HEADINGS_EN[slot].lowercase()
                val arabicDigit = (slot + 1).toString()
                val matchesArabic = line.contains(heading) ||
                    // "القسم 1", "القسم ١" — the ordinal written as a digit instead of a word.
                    (line.contains("القسم") && line.contains(arabicDigit) && line.length <= 90)
                val matchesEnglish = line.lowercase().contains(english) && line.length <= 90
                if (matchesArabic || matchesEnglish) {
                    starts[slot] = index
                    return@forEachIndexed
                }
            }
        }
        if (starts[0] == -1) {
            // No headings at all: keep the whole text as Section 1 rather than losing it.
            return Sections(reply.trim(), "", "", "")
        }
        fun bodyFor(slot: Int): String {
            val from = starts[slot]
            if (from == -1) return ""
            val nextStart = (slot + 1 until 4).map { starts[it] }.firstOrNull { it > from } ?: lines.size
            return lines.subList(from, nextStart).joinToString("\n").trim()
        }
        return Sections(bodyFor(0), bodyFor(1), bodyFor(2), bodyFor(3))
    }
}
