package com.example.domain.vision

import com.example.domain.model.ClinicalCaseAnalysisResult
import com.example.domain.model.DifferentialDiagnosisItem
import com.example.domain.model.MissingInfoItem

/**
 * PR-022 — the symbiotic fusion: the server's surgical record merged into the app's own local analysis.
 *
 * ## The rule this file exists to enforce
 *
 * The Cloudflare record is a **booster**, never a replacement. Everything the local engine produced — the
 * vault-backed assessment, the citation list, the reviewable reference-dose table, the ranked rationale, the
 * safety screener's wording — survives verbatim. The remote record is *added* to it in labelled blocks, so a
 * reader can always tell which sentence came from the hospital's own vaults and which came from a model
 * looking at a film.
 *
 * Zero overwrite is therefore the shape of the code, not a promise: every field either keeps the local value
 * and appends to it, or is filled only because the local value was blank.
 *
 * ## Where the decisions live
 *
 * The merge decisions themselves — link policy, priority mapping, union semantics, the double-append guard —
 * are in [CaseFusionRules], because that file compiles headlessly and this one cannot (the result model
 * imports Firebase). What is left here is the wiring from those rules onto the result's fields, which is
 * asserted from source in `verification/ClinicalVisionCaseCheck.kt`.
 */
object CaseFusion {

    /** The prefix that marks a sentence as coming from the external reader, in the reader's language. */
    fun remoteLabel(isArabic: Boolean, heading: String): String =
        if (isArabic) "◈ من قراءة الصورة الخارجية — $heading:" else "◈ From the external image reading — $heading:"

    /**
     * The fused result.
     *
     * @param local the app's own analysis (Level-4 local engine, vaults, safety screener); `null` when the
     *   local engine produced nothing, in which case the remote record stands alone — an empty merge is
     *   better than an invented local one.
     * @param remote the typed record from `POST /v1/case/analyze`.
     */
    fun fuse(
        local: ClinicalCaseAnalysisResult?,
        remote: RemoteCaseReading,
        isArabic: Boolean
    ): ClinicalCaseAnalysisResult {
        val remoteFindings = remote.radiologicalFindings.trim()
        val remoteAssessment = remote.clinicalAssessment.trim()
        val remotePlan = remote.treatmentPlan.trim()
        val remoteTests = remote.rationalizedInvestigations.trim()

        val localTopic = local?.identifiedTopic?.trim().orEmpty()
        val remoteTopic = firstLine(remoteAssessment)
        val topic = when {
            localTopic.isNotBlank() -> localTopic
            remoteTopic.isNotBlank() -> remoteTopic
            else -> if (isArabic) "تقييم حالة سريرية" else "Clinical case evaluation"
        }

        val localDifferentials = local?.differentialDiagnoses.orEmpty()
        val localInvestigations = local?.relevantInvestigations.orEmpty()
        val localMissing = local?.missingInformation.orEmpty()
        val localReferences = local?.traceableReferences.orEmpty()

        val mergedDifferentials = mergeDifferentials(localDifferentials, remote.differentialDiagnoses, remote, isArabic)
        val mergedInvestigations = CaseFusionRules.mergeLines(
            localInvestigations,
            CaseFusionRules.bulletLines(remoteTests)
        )
        val mergedMissing = mergeMissing(localMissing, remote.missingPriorityItems, isArabic)
        // PR-023 — STRICT CITATION BINDING, the same rule as the PDF exporter: a reference either resolves
        // to a bundled `capsule_id` (printed as `… — [capsule_id]`) or carries «غير مُتحقَّق منه من أصول
        // المستشفى». The index dedupes by capsule id first, so one guideline formatted two ways is one line.
        val mergedReferences = com.example.core.clinical.HospitalCapsuleRegistry.current().annotateAll(
            CaseFusionRules.mergeLines(
                localReferences,
                CaseFusionRules.referenceLines(remote.medicalReferences)
            )
        )
        val mergedLinks = CaseFusionRules.mergeLinks(remote.activeResearchLinks)

        return ClinicalCaseAnalysisResult(
            identifiedTopic = topic,
            availableInformationSummary = CaseFusionRules.appendBlock(
                local?.availableInformationSummary.orEmpty(),
                if (remoteFindings.isBlank()) "" else remoteLabel(isArabic, "الموجودات") + "\n" + remoteFindings
            ),
            // The local assessment is quoted first, unchanged, and the image reading follows it. Neither is
            // rewritten: a clinician comparing the two is looking at exactly what each engine said.
            establishedMedicalEvidence = CaseFusionRules.appendBlock(
                local?.establishedMedicalEvidence.orEmpty(),
                listOf(remoteFindings, remoteAssessment)
                    .filter { it.isNotBlank() }
                    .joinToString("\n\n")
                    .let { if (it.isBlank()) "" else remoteLabel(isArabic, "التقييم") + "\n" + it }
            ),
            publishedGuidelinesSummary = CaseFusionRules.appendBlock(
                local?.publishedGuidelinesSummary.orEmpty(),
                if (remotePlan.isBlank()) "" else remoteLabel(isArabic, "الخطة الجراحية") + "\n" + remotePlan
            ),
            researchFindingsSummary = CaseFusionRules.appendBlock(
                local?.researchFindingsSummary.orEmpty(),
                if (remoteTests.isBlank()) "" else remoteLabel(isArabic, "ترشيد الاستقصاءات") + "\n" + remoteTests
            ),
            aiEducationalInterpretation = CaseFusionRules.appendBlock(
                local?.aiEducationalInterpretation.orEmpty(),
                if (remote.isProse) {
                    if (isArabic) {
                        "◈ عاد المحرّك الخارجي نصاً لا سجلاً منظماً؛ أُدرج النص كما ورد ولم تُستخرج التشخيصات " +
                            "التفريقية أو الأولويات آلياً."
                    } else {
                        "◈ The external engine answered in prose rather than a typed record; the text is kept " +
                            "as written and no differentials or priorities were extracted from it."
                    }
                } else {
                    ""
                }
            ),
            missingInformation = mergedMissing,
            assessmentChecklist = local?.assessmentChecklist.orEmpty(),
            differentialDiagnoses = mergedDifferentials,
            relevantInvestigations = mergedInvestigations,
            traceableReferences = appendLinksLine(mergedReferences, mergedLinks.size, isArabic),
            // Kept, not recomputed: these two are the local engine's own reasoning and its reviewable dose
            // table. A remote sentence cannot replace a dose that a pharmacist can diff.
            rankedDifferentialRationale = local?.rankedDifferentialRationale.orEmpty(),
            protocolDoses = local?.protocolDoses.orEmpty(),
            providerLabel = remote.providerLabel.ifBlank { local?.providerLabel.orEmpty() },
            isCached = false,
            liveResearchLinks = mergedLinks
        )
    }

    /**
     * Local diagnoses stay first and stay intact; the remote ones are appended only when they are new.
     *
     * A remote item carries the reading that supports it, because a name alone in a differential tab is a
     * guess with a heading. Its `evaluationInvestigations` are the investigation lines of the same record, so
     * the tab that opens from it is never empty.
     */
    fun mergeDifferentials(
        local: List<DifferentialDiagnosisItem>,
        remoteNames: List<String>,
        remote: RemoteCaseReading,
        isArabic: Boolean
    ): List<DifferentialDiagnosisItem> {
        val out = ArrayList<DifferentialDiagnosisItem>(local.size + remoteNames.size)
        val seen = HashSet<String>()
        fun keyOf(name: String) = name.trim().lowercase().replace(Regex("\\s+"), " ")
        for (item in local) {
            if (seen.add(keyOf(item.conditionName))) out.add(item)
        }
        for (name in remoteNames) {
            val clean = name.trim()
            if (clean.isBlank()) continue
            if (!seen.add(keyOf(clean))) continue
            out.add(
                DifferentialDiagnosisItem(
                    conditionName = clean,
                    definition = if (isArabic) {
                        "مرشّح من قراءة الصورة الخارجية؛ الاسم كما ورد ولم يُوسَّع."
                    } else {
                        "Candidate from the external image reading; the name is kept as written."
                    },
                    supportingFeatures = listOf(remote.radiologicalFindings.trim()).filter { it.isNotBlank() },
                    featuresArguingAgainst = emptyList(),
                    diagnosticCriteria = "",
                    evaluationInvestigations = CaseFusionRules.bulletLines(remote.rationalizedInvestigations).take(6),
                    supportingReferences = com.example.core.clinical.HospitalCapsuleRegistry.current()
                        .annotateAll(CaseFusionRules.referenceLines(remote.medicalReferences))
                        .take(4)
                )
            )
        }
        return out
    }

    /**
     * The missing-items merge.
     *
     * The local screener's items keep their own priorities — it is the part of the app that knows the drug and
     * dose rules — and the remote `URGENT` items are appended when they are genuinely new. `URGENT` becomes
     * `ESSENTIAL`: the app renders three levels, and a fourth would need a legend nobody has, while "urgent"
     * and "essential" mean the same thing to the clinician reading the card.
     */
    fun mergeMissing(
        local: List<MissingInfoItem>,
        remote: List<RemoteCaseReading.PriorityItem>,
        isArabic: Boolean
    ): List<MissingInfoItem> {
        val out = ArrayList<MissingInfoItem>(local.size + remote.size)
        val seen = HashSet<String>()
        for (item in local) {
            if (seen.add(item.fieldName.trim().lowercase())) out.add(item)
        }
        for (item in remote) {
            val name = item.item.trim()
            if (name.isBlank()) continue
            if (!seen.add(name.lowercase())) continue
            out.add(
                MissingInfoItem(
                    fieldName = name,
                    priority = CaseFusionRules.priorityOf(item.priority),
                    whyItMatters = if (isArabic) {
                        "طلبه المحرّك الخارجي بعد قراءة الصورة (${item.priority.ifBlank { "OPTIONAL" }})."
                    } else {
                        "Requested by the external engine after reading the image (${item.priority.ifBlank { "OPTIONAL" }})."
                    }
                )
            )
        }
        return out
    }

    /** Adds one line naming the tappable links, so the citation list is not silent about them. */
    fun appendLinksLine(references: List<String>, linkCount: Int, isArabic: Boolean): List<String> {
        if (linkCount <= 0) return references
        val line = CaseFusionRules.linksLine(linkCount, isArabic)
        return if (references.any { it == line }) references else references + line
    }

    /**
     * The local baseline as the server's context, read from the app's own result.
     *
     * A thin adapter over [CaseFusionRules.vaultLines]: this is the only place the two representations meet,
     * so the sentence the device sends is the one the headless suite executes.
     */
    fun vaultContext(
        local: ClinicalCaseAnalysisResult?,
        extras: List<String> = emptyList(),
        isArabic: Boolean = true,
        limit: Int = 3500
    ): String = CaseFusionRules.vaultLines(
        topic = local?.identifiedTopic.orEmpty(),
        differentials = local?.differentialDiagnoses.orEmpty().map { it.conditionName },
        investigations = local?.relevantInvestigations.orEmpty(),
        doses = local?.protocolDoses.orEmpty().map { "${it.drug}: ${it.referenceDose}" },
        references = local?.traceableReferences.orEmpty(),
        extras = extras,
        isArabic = isArabic,
        limit = limit
    )

    private fun firstLine(text: String): String =
        text.lineSequence().map { it.trim() }.firstOrNull { it.isNotBlank() }.orEmpty().take(120)
}
