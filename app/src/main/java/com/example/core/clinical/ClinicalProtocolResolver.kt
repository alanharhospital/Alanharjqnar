package com.example.core.clinical

import com.example.domain.clinical.LocalClinicalVault
import com.example.domain.model.DifferentialDiagnosisItem
import com.example.domain.model.GuidelineRecord
import com.example.domain.model.ResearchArticle
import java.util.Locale

/**
 * Offline, family-scoped clinical knowledge resolver shared by every AI/case fallback engine.
 *
 * It is the ONLY sanctioned way for a fallback engine to attach guidelines, differentials or
 * references to a case: everything funnels through [ClinicalTopicScopeGuard], so an unidentified or
 * mismatched topic produces the explicit "no exact protocol mapped" notice instead of borrowing an
 * unrelated disease protocol (e.g. Cirrhosis/SBP for a Malaria case).
 */
object ClinicalProtocolResolver {

    data class ResolvedKnowledge(
        val profile: ClinicalTopicProfile,
        val vaultGuidelines: List<GuidelineRecord>,
        val filteredGuidelines: List<GuidelineRecord>,
        val differentials: List<DifferentialDiagnosisItem>,
        val references: List<String>,
        /** Human-readable notice when the topic is unresolved or has no exact protocol. */
        val notice: String,
        val hasExactProtocol: Boolean
    )

    /**
     * Resolves knowledge for a case/topic.
     *
     * @param topic primary topic (preliminary diagnosis, diagnosis explorer query, ...)
     * @param narrativeHints chief complaint / history used to infer the family when the topic is unnamed
     * @param candidateGuidelines guidelines from Firestore/taxonomy that must be family-filtered
     * @param evidenceRefs live studies (kept as-is; they are already topic-matched by the query)
     */
    fun resolve(
        topic: String,
        narrativeHints: String,
        candidateGuidelines: List<GuidelineRecord>,
        evidenceRefs: List<ResearchArticle> = emptyList(),
        isArabic: Boolean = false,
        differentialLimit: Int = 3
    ): ResolvedKnowledge {
        val profile = ClinicalTopicScopeGuard.resolveTopic(topic, narrativeHints)
        val vaultEntries = LocalClinicalVault.forTopic(profile)

        val vaultGuidelines = vaultEntries.map { it.toGuidelineRecord() }

        val allowedCandidates = candidateGuidelines.filter { guideline ->
            val haystack = "${guideline.title} ${guideline.topic} ${guideline.recommendations} ${guideline.organization}"
            !ClinicalTopicScopeGuard.textMentionsHepaticSyndrome(haystack) ||
                profile.family == ClinicalTopicFamily.HEPATIC_GI
        }.filter { guideline ->
            ClinicalTopicScopeGuard.isTextAllowedForTopic(
                profile,
                "${guideline.title} ${guideline.topic} ${guideline.recommendations}"
            )
        }

        val vaultFamilyMatches = vaultEntries.map { entry ->
            GuidelineRecord(
                id = entry.id,
                title = entry.titleEn,
                organization = entry.organization,
                topic = entry.titleEn,
                publicationYear = entry.publicationYear,
                recommendations = entry.therapeuticProtocolEn,
                evidenceCertainty = entry.evidenceCertainty,
                lastVerifiedDate = "2026-11-19",
                protocolScope = "INTERNATIONAL_GUIDELINE",
                isCached = true,
                cachedAtLabel = "2026-11-19"
            )
        }

        val filtered = (vaultFamilyMatches + allowedCandidates)
            .distinctBy { it.id.ifBlank { it.title } }

        val differentials = buildDifferentials(profile, vaultEntries, isArabic, differentialLimit)

        val references = buildReferences(profile, vaultEntries, filtered, evidenceRefs)

        val hasExact = vaultEntries.isNotEmpty() || allowedCandidates.isNotEmpty()
        val notice = when {
            !profile.isResolved -> ClinicalTopicScopeGuard.noExactProtocolNotice(isArabic)
            !hasExact -> ClinicalTopicScopeGuard.noExactProtocolNotice(isArabic)
            else -> ""
        }

        return ResolvedKnowledge(
            profile = profile,
            vaultGuidelines = vaultGuidelines,
            filteredGuidelines = filtered,
            differentials = differentials,
            references = references,
            notice = notice,
            hasExactProtocol = hasExact
        )
    }

    private fun buildDifferentials(
        profile: ClinicalTopicProfile,
        vaultEntries: List<com.example.domain.clinical.ClinicalVaultEntry>,
        isArabic: Boolean,
        limit: Int
    ): List<DifferentialDiagnosisItem> {
        if (!profile.isResolved) return emptyList()
        val fromVault = vaultEntries.flatMap { entry ->
            val namesEn = entry.differentialsEn
            val namesAr = entry.differentialsAr
            namesEn.mapIndexed { index, name ->
                DifferentialDiagnosisItem(
                    conditionName = if (isArabic) namesAr.getOrElse(index) { name } else name,
                    definition = if (isArabic) {
                        "تشخيص تفريقي مرجعي مرشح لحالة ${profile.canonicalNameAr} — يتطلب تأكيداً سريرياً ومخبرياً."
                    } else {
                        "Reference differential candidate for ${profile.canonicalName} — requires bedside and laboratory confirmation."
                    },
                    supportingFeatures = if (isArabic) {
                        listOf("فئة الموضوع: ${profile.canonicalNameAr}")
                    } else {
                        listOf("Topic family: ${profile.canonicalName}")
                    },
                    featuresArguingAgainst = emptyList(),
                    diagnosticCriteria = if (isArabic) {
                        "تُطبق معايير التشخيص المعتمدة لكل حالة على حدة بعد استكمال البيانات."
                    } else {
                        "Apply the published diagnostic criteria for this condition once data collection is complete."
                    },
                    evaluationInvestigations = if (isArabic) entry.investigationsAr.take(3) else entry.investigationsEn.take(3),
                    supportingReferences = listOf("${entry.sourceBook} — ${entry.chapterReference}")
                )
            }
        }
        return fromVault.distinctBy { it.conditionName }.take(limit)
    }

    private fun buildReferences(
        profile: ClinicalTopicProfile,
        vaultEntries: List<com.example.domain.clinical.ClinicalVaultEntry>,
        guidelines: List<GuidelineRecord>,
        evidenceRefs: List<ResearchArticle>
    ): List<String> {
        val vaultRefs = vaultEntries.map { "${it.sourceBook} — ${it.chapterReference} (${it.titleEn})" }
        val guidelineRefs = guidelines
            .filter { it.id.isBlank() || !it.id.startsWith("vault_") }
            .map { "${it.organization} (${it.publicationYear}): ${it.title}" }
        val studyRefs = evidenceRefs.take(4).map { "${it.title} (${it.journal}, ${it.publicationDate})" }
        return (vaultRefs + guidelineRefs + studyRefs).distinct()
    }

    /**
     * Deterministic guard used by tests and the PDF exporter: true when [text] leaks a hepatic
     * protocol into a non-hepatic topic report.
     */
    fun containsCrossFamilyLeak(topic: String, text: String): Boolean {
        val profile = ClinicalTopicScopeGuard.resolveTopic(topic)
        if (!profile.isResolved) return ClinicalTopicScopeGuard.textMentionsHepaticSyndrome(text)
        if (profile.family == ClinicalTopicFamily.HEPATIC_GI) return false
        return ClinicalTopicScopeGuard.textMentionsHepaticSyndrome(text)
    }

    /** Convenience: canonical clinical name used for "explore references" deep links. */
    fun canonicalTopicName(topic: String, narrativeHints: String = ""): String {
        val profile = ClinicalTopicScopeGuard.resolveTopic(topic, narrativeHints)
        return profile.canonicalName.ifBlank { topic.trim() }
    }

    /** Specialty section used to open the Guidelines screen filtered on the right deck. */
    fun specialtySectionFor(topic: String): String {
        val profile = ClinicalTopicScopeGuard.resolveTopic(topic)
        val entry = LocalClinicalVault.forTopic(profile, limit = 1).firstOrNull()
        return entry?.specialtySection ?: when (profile.family) {
            ClinicalTopicFamily.INFECTIOUS -> "Infectious Diseases"
            ClinicalTopicFamily.CARDIAC -> "Cardiology"
            ClinicalTopicFamily.RESPIRATORY -> "Respiratory & Critical Care"
            ClinicalTopicFamily.HEPATIC_GI -> "Gastroenterology & Hepatology"
            ClinicalTopicFamily.RENAL -> "Nephrology"
            ClinicalTopicFamily.ENDOCRINE_METABOLIC -> "Endocrinology"
            ClinicalTopicFamily.NEUROLOGICAL -> "Neurology"
            else -> "General Medicine"
        }
    }

    /** Lower-cased vault keywords for a topic, used to rank local capsules before network queries. */
    fun vaultKeywords(topic: String): List<String> {
        val profile = ClinicalTopicScopeGuard.resolveTopic(topic)
        val entries = LocalClinicalVault.forTopic(profile)
        val keys = entries.flatMap { it.topicKeys }.map { it.lowercase(Locale.ROOT) }
        return (keys + profile.matchedTerms.map { it.lowercase(Locale.ROOT) }).distinct()
    }
}
