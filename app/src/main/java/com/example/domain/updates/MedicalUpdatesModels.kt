package com.example.domain.updates

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale

enum class MedicalUpdateStudyType(
    val labelEn: String,
    val labelAr: String
) {
    GUIDELINE("Guideline", "إرشاد سريري"),
    RCT("RCT / Clinical Trial", "تجربة سريرية محكمة"),
    EVIDENCE_SYNTHESIS("Meta-Analysis / Systematic Review", "مراجعة منهجية / تحليل تلوي"),
    REVIEW("Review", "مراجعة علمية"),
    OTHER("Journal Article", "مقال علمي");

    companion object {
        fun fromStorage(raw: String): MedicalUpdateStudyType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: OTHER

        /**
         * Classifies strictly from structured publication type metadata tags
         * (e.g., PubMed <PublicationType> or Europe PMC pubTypeList.pubType).
         * Never infers study type from free-text titles.
         */
        fun fromPublicationTypeTags(tags: List<String>): MedicalUpdateStudyType {
            val normalized = tags.map { it.trim().lowercase(Locale.US) }.filter { it.isNotEmpty() }
            if (normalized.isEmpty()) return OTHER

            if (normalized.any {
                    it.contains("guideline") ||
                        it.contains("consensus development conference")
                }
            ) {
                return GUIDELINE
            }

            if (normalized.any {
                    it.contains("meta-analysis") ||
                        it.contains("systematic review") ||
                        it.contains("scoping review") ||
                        it.contains("umbrella review")
                }
            ) {
                return EVIDENCE_SYNTHESIS
            }

            if (normalized.any {
                    it.contains("randomized controlled trial") ||
                        it.contains("controlled clinical trial") ||
                        it.contains("clinical trial")
                }
            ) {
                return RCT
            }

            if (normalized.any { it == "review" || it.endsWith(" review") || it.contains("narrative review") }) {
                return REVIEW
            }

            return OTHER
        }

        fun isRetractionFromTags(tags: List<String>): Boolean {
            return tags.any { tag ->
                val lower = tag.trim().lowercase(Locale.US)
                lower == "retracted publication" ||
                    lower == "retraction of publication" ||
                    lower.contains("retracted publication") ||
                    lower.contains("retraction of publication")
            }
        }
    }
}

enum class MedicalSourceKind {
    PUBMED_QUERY,
    EUROPE_PMC_QUERY,
    JOURNAL_QUERY,
    LINK_ONLY
}

data class MedicalUpdateSource(
    val id: String,
    val displayName: String,
    val kind: MedicalSourceKind,
    val baseUrl: String,
    val journalQueryName: String = "",
    val isClinicalPortal: Boolean = false,
    val verifiedAtRuntime: Boolean? = null,
    val verificationNote: String = "not verified"
)

enum class SourceFetchStatus {
    OK,
    EMPTY,
    FAILED
}

data class SourceSyncResult(
    val sourceId: String,
    val displayName: String,
    val status: SourceFetchStatus,
    val reason: String = "",
    val itemCount: Int = 0
)

data class MedicalUpdatesSyncReport(
    val syncedAtMillis: Long,
    val sourceResults: List<SourceSyncResult>,
    val insertedOrUpdatedCount: Int,
    val newItemsDiscovered: Int
) {
    val failedSources: List<SourceSyncResult>
        get() = sourceResults.filter { it.status == SourceFetchStatus.FAILED }
}

data class FollowedTopic(
    val id: String,
    val label: String,
    val query: String,
    val enabled: Boolean = true,
    val guidelinesOnly: Boolean = false,
    val isFromTaxonomy: Boolean = false
)

object MedicalUpdatesConstants {
    const val MAX_FOLLOWED_TOPICS = 20
    const val MAX_TOPIC_QUERY_LENGTH = 100
    const val MAX_CACHED_UPDATES_ROWS = 1500
    const val PERIODIC_SYNC_INTERVAL_HOURS = 12L
    const val DISCLAIMER_EN =
        "Titles and metadata only; see the source for full text. Quality and clinical impact are not assessed by the app."
    const val DISCLAIMER_AR =
        "العناوين والبيانات الوصفية فقط؛ راجع المصدر للنص الكامل. التطبيق لا يقيّم الجودة أو الأثر السريري."
}

object TopicQueryValidator {
    fun sanitizeQuery(raw: String): String {
        val collapsed = raw.trim().replace(Regex("\\s+"), " ")
        return if (collapsed.length > MedicalUpdatesConstants.MAX_TOPIC_QUERY_LENGTH) {
            collapsed.take(MedicalUpdatesConstants.MAX_TOPIC_QUERY_LENGTH).trimEnd()
        } else {
            collapsed
        }
    }

    fun isValidQuery(raw: String): Boolean {
        val trimmed = raw.trim()
        return trimmed.isNotEmpty() && trimmed.length <= MedicalUpdatesConstants.MAX_TOPIC_QUERY_LENGTH
    }
}

object MedicalUpdatesSourceRegistry {

    const val SOURCE_PUBMED = "pubmed_query"
    const val SOURCE_EUROPE_PMC = "europe_pmc_query"
    const val SOURCE_EUROPE_PMC_GUIDELINES = "europe_pmc_guidelines_variant"
    const val SOURCE_CURATED_JOURNALS = "curated_journals_pubmed"

    val primaryFeedSources: List<MedicalUpdateSource> = listOf(
        MedicalUpdateSource(
            id = SOURCE_PUBMED,
            displayName = "PubMed E-utilities",
            kind = MedicalSourceKind.PUBMED_QUERY,
            baseUrl = "https://eutils.ncbi.nlm.nih.gov/entrez/eutils/",
            verifiedAtRuntime = true,
            verificationNote = "Active API endpoint"
        ),
        MedicalUpdateSource(
            id = SOURCE_EUROPE_PMC,
            displayName = "Europe PMC",
            kind = MedicalSourceKind.EUROPE_PMC_QUERY,
            baseUrl = "https://www.ebi.ac.uk/europepmc/webservices/rest/search",
            verifiedAtRuntime = true,
            verificationNote = "Active REST search endpoint"
        ),
        MedicalUpdateSource(
            id = SOURCE_EUROPE_PMC_GUIDELINES,
            displayName = "Europe PMC (Guideline Query Variant)",
            kind = MedicalSourceKind.EUROPE_PMC_QUERY,
            baseUrl = "https://www.ebi.ac.uk/europepmc/webservices/rest/search",
            verifiedAtRuntime = false,
            verificationNote = "not verified at compile time; requires runtime PUB_TYPE filter probe"
        )
    )

    /**
     * 14 unique high-impact critical care, neurocritical, respiratory, renal, and hepatology journals
     * ("Chest" deduplicated to a single entry). Queried by exact journal name via PubMed [Journal].
     */
    val curatedJournalNames: List<String> = listOf(
        "Neurosurgery",
        "Journal of Neurosurgery",
        "Neurocritical Care",
        "Journal of Neurotrauma",
        "Lancet Neurology",
        "Stroke",
        "Spine",
        "Critical Care Medicine",
        "Intensive Care Medicine",
        "Critical Care",
        "Chest",
        "American Journal of Respiratory and Critical Care Medicine",
        "Kidney International",
        "Journal of Hepatology"
    )

    val journalSources: List<MedicalUpdateSource> = curatedJournalNames.mapIndexed { idx, name ->
        MedicalUpdateSource(
            id = "journal_${idx + 1}_${name.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_")}",
            displayName = name,
            kind = MedicalSourceKind.JOURNAL_QUERY,
            baseUrl = "https://eutils.ncbi.nlm.nih.gov/entrez/eutils/",
            journalQueryName = name,
            verifiedAtRuntime = null,
            verificationNote = "Queried via PubMed [Journal] field"
        )
    }

    /**
     * 16 guideline societies/programs and 4 clinical reference portals configured as LINK_ONLY
     * using official homepage domain roots. All links are explicitly marked "not verified"
     * in code until checked on device/browser.
     */
    val linkOnlySources: List<MedicalUpdateSource> = listOf(
        // 16 Societies & Clinical Guideline Programs
        MedicalUpdateSource(
            id = "link_sccm",
            displayName = "Society of Critical Care Medicine (SCCM / Surviving Sepsis)",
            kind = MedicalSourceKind.LINK_ONLY,
            baseUrl = "https://www.sccm.org/",
            verifiedAtRuntime = false,
            verificationNote = "not verified"
        ),
        MedicalUpdateSource(
            id = "link_esicm",
            displayName = "European Society of Intensive Care Medicine (ESICM)",
            kind = MedicalSourceKind.LINK_ONLY,
            baseUrl = "https://www.esicm.org/",
            verifiedAtRuntime = false,
            verificationNote = "not verified"
        ),
        MedicalUpdateSource(
            id = "link_ats",
            displayName = "American Thoracic Society (ATS)",
            kind = MedicalSourceKind.LINK_ONLY,
            baseUrl = "https://www.thoracic.org/",
            verifiedAtRuntime = false,
            verificationNote = "not verified"
        ),
        MedicalUpdateSource(
            id = "link_ers",
            displayName = "European Respiratory Society (ERS)",
            kind = MedicalSourceKind.LINK_ONLY,
            baseUrl = "https://www.ersnet.org/",
            verifiedAtRuntime = false,
            verificationNote = "not verified"
        ),
        MedicalUpdateSource(
            id = "link_aarc",
            displayName = "American Association for Respiratory Care (AARC)",
            kind = MedicalSourceKind.LINK_ONLY,
            baseUrl = "https://www.aarc.org/",
            verifiedAtRuntime = false,
            verificationNote = "not verified"
        ),
        MedicalUpdateSource(
            id = "link_chest",
            displayName = "American College of Chest Physicians (CHEST)",
            kind = MedicalSourceKind.LINK_ONLY,
            baseUrl = "https://www.chestnet.org/",
            verifiedAtRuntime = false,
            verificationNote = "not verified"
        ),
        MedicalUpdateSource(
            id = "link_gold",
            displayName = "Global Initiative for Chronic Obstructive Lung Disease (GOLD)",
            kind = MedicalSourceKind.LINK_ONLY,
            baseUrl = "https://goldcopd.org/",
            verifiedAtRuntime = false,
            verificationNote = "not verified"
        ),
        MedicalUpdateSource(
            id = "link_gina",
            displayName = "Global Initiative for Asthma (GINA)",
            kind = MedicalSourceKind.LINK_ONLY,
            baseUrl = "https://ginasthma.org/",
            verifiedAtRuntime = false,
            verificationNote = "not verified"
        ),
        MedicalUpdateSource(
            id = "link_kdigo",
            displayName = "Kidney Disease: Improving Global Outcomes (KDIGO)",
            kind = MedicalSourceKind.LINK_ONLY,
            baseUrl = "https://kdigo.org/",
            verifiedAtRuntime = false,
            verificationNote = "not verified"
        ),
        MedicalUpdateSource(
            id = "link_ncs",
            displayName = "Neurocritical Care Society (NCS)",
            kind = MedicalSourceKind.LINK_ONLY,
            baseUrl = "https://www.neurocriticalcare.org/",
            verifiedAtRuntime = false,
            verificationNote = "not verified"
        ),
        MedicalUpdateSource(
            id = "link_btf",
            displayName = "Brain Trauma Foundation (BTF)",
            kind = MedicalSourceKind.LINK_ONLY,
            baseUrl = "https://www.braintrauma.org/",
            verifiedAtRuntime = false,
            verificationNote = "not verified"
        ),
        MedicalUpdateSource(
            id = "link_aans",
            displayName = "American Association of Neurological Surgeons (AANS)",
            kind = MedicalSourceKind.LINK_ONLY,
            baseUrl = "https://www.aans.org/",
            verifiedAtRuntime = false,
            verificationNote = "not verified"
        ),
        MedicalUpdateSource(
            id = "link_cns",
            displayName = "Congress of Neurological Surgeons (CNS)",
            kind = MedicalSourceKind.LINK_ONLY,
            baseUrl = "https://www.cns.org/",
            verifiedAtRuntime = false,
            verificationNote = "not verified"
        ),
        MedicalUpdateSource(
            id = "link_wfns",
            displayName = "World Federation of Neurosurgical Societies (WFNS)",
            kind = MedicalSourceKind.LINK_ONLY,
            baseUrl = "https://www.wfns.org/",
            verifiedAtRuntime = false,
            verificationNote = "not verified"
        ),
        MedicalUpdateSource(
            id = "link_aospine",
            displayName = "AO Foundation / AO Spine",
            kind = MedicalSourceKind.LINK_ONLY,
            baseUrl = "https://www.aofoundation.org/",
            verifiedAtRuntime = false,
            verificationNote = "not verified"
        ),
        MedicalUpdateSource(
            id = "link_nice",
            displayName = "National Institute for Health and Care Excellence (NICE)",
            kind = MedicalSourceKind.LINK_ONLY,
            baseUrl = "https://www.nice.org.uk/",
            verifiedAtRuntime = false,
            verificationNote = "not verified"
        ),
        // 4 Clinical Reference Portals
        MedicalUpdateSource(
            id = "portal_medscape",
            displayName = "Medscape",
            kind = MedicalSourceKind.LINK_ONLY,
            baseUrl = "https://www.medscape.com/",
            isClinicalPortal = true,
            verifiedAtRuntime = false,
            verificationNote = "not verified"
        ),
        MedicalUpdateSource(
            id = "portal_uptodate",
            displayName = "UpToDate",
            kind = MedicalSourceKind.LINK_ONLY,
            baseUrl = "https://www.uptodate.com/",
            isClinicalPortal = true,
            verifiedAtRuntime = false,
            verificationNote = "not verified"
        ),
        MedicalUpdateSource(
            id = "portal_bmj",
            displayName = "BMJ",
            kind = MedicalSourceKind.LINK_ONLY,
            baseUrl = "https://www.bmj.com/",
            isClinicalPortal = true,
            verifiedAtRuntime = false,
            verificationNote = "not verified"
        ),
        MedicalUpdateSource(
            id = "portal_dynamed",
            displayName = "DynaMed",
            kind = MedicalSourceKind.LINK_ONLY,
            baseUrl = "https://www.dynamed.com/",
            isClinicalPortal = true,
            verifiedAtRuntime = false,
            verificationNote = "not verified"
        )
    )
}

data class MedicalUpdateDraft(
    val title: String,
    val authors: String,
    val journalOrSource: String,
    val publishedDate: String,
    val doi: String,
    val pmid: String,
    val url: String,
    val sourceId: String,
    val studyType: MedicalUpdateStudyType,
    val isGuideline: Boolean,
    val isRetractionFlag: Boolean,
    val topicKeys: Set<String>,
    val fetchedAtMillis: Long
)

object MedicalUpdateDeduplicator {

    fun normalizeDoi(doi: String): String =
        doi.trim()
            .removePrefix("https://doi.org/")
            .removePrefix("http://doi.org/")
            .removePrefix("doi:")
            .trim()
            .lowercase(Locale.US)

    fun normalizeTitle(title: String): String =
        title.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9\\u0600-\\u06FF]+"), " ")
            .trim()

    fun extractYear(publishedDate: String): String {
        val match = Regex("(19|20)\\d{2}").find(publishedDate)
        return match?.value.orEmpty()
    }

    fun canonicalKey(doi: String, pmid: String, title: String, publishedDate: String): String {
        val cleanDoi = normalizeDoi(doi)
        if (cleanDoi.isNotEmpty()) return "doi:$cleanDoi"
        val cleanPmid = pmid.trim()
        if (cleanPmid.isNotEmpty()) return "pmid:$cleanPmid"
        val cleanTitle = normalizeTitle(title)
        val year = extractYear(publishedDate)
        return "ty:$cleanTitle|$year"
    }

    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun computeStableId(draft: MedicalUpdateDraft): String =
        sha256Hex(canonicalKey(draft.doi, draft.pmid, draft.title, draft.publishedDate))

    fun deduplicate(drafts: List<MedicalUpdateDraft>): List<MedicalUpdateDraft> {
        val merged = mutableListOf<MedicalUpdateDraft>()
        val byDoi = mutableMapOf<String, Int>()
        val byPmid = mutableMapOf<String, Int>()
        val byTitleYear = mutableMapOf<String, Int>()

        for (raw in drafts) {
            if (raw.title.isBlank()) continue
            val normDoi = normalizeDoi(raw.doi)
            val cleanPmid = raw.pmid.trim()
            val titleYearKey = "${normalizeTitle(raw.title)}|${extractYear(raw.publishedDate)}"

            val existingIdx = when {
                normDoi.isNotEmpty() && byDoi.containsKey(normDoi) -> byDoi[normDoi]
                cleanPmid.isNotEmpty() && byPmid.containsKey(cleanPmid) -> byPmid[cleanPmid]
                byTitleYear.containsKey(titleYearKey) -> byTitleYear[titleYearKey]
                else -> null
            }

            if (existingIdx == null) {
                val normalized = raw.copy(doi = normDoi, pmid = cleanPmid)
                val idx = merged.size
                merged.add(normalized)
                if (normDoi.isNotEmpty()) byDoi[normDoi] = idx
                if (cleanPmid.isNotEmpty()) byPmid[cleanPmid] = idx
                byTitleYear[titleYearKey] = idx
            } else {
                val prev = merged[existingIdx]
                val bestStudyType = when {
                    prev.studyType == MedicalUpdateStudyType.GUIDELINE || raw.studyType == MedicalUpdateStudyType.GUIDELINE ->
                        MedicalUpdateStudyType.GUIDELINE
                    prev.studyType == MedicalUpdateStudyType.EVIDENCE_SYNTHESIS || raw.studyType == MedicalUpdateStudyType.EVIDENCE_SYNTHESIS ->
                        MedicalUpdateStudyType.EVIDENCE_SYNTHESIS
                    prev.studyType == MedicalUpdateStudyType.RCT || raw.studyType == MedicalUpdateStudyType.RCT ->
                        MedicalUpdateStudyType.RCT
                    prev.studyType == MedicalUpdateStudyType.REVIEW || raw.studyType == MedicalUpdateStudyType.REVIEW ->
                        MedicalUpdateStudyType.REVIEW
                    else -> prev.studyType
                }
                val resolvedDoi = prev.doi.ifBlank { normDoi }
                val resolvedPmid = prev.pmid.ifBlank { cleanPmid }
                val combined = prev.copy(
                    title = if (prev.title.length >= raw.title.length) prev.title else raw.title,
                    authors = prev.authors.ifBlank { raw.authors },
                    journalOrSource = prev.journalOrSource.ifBlank { raw.journalOrSource },
                    publishedDate = if (prev.publishedDate.length >= raw.publishedDate.length) prev.publishedDate else raw.publishedDate,
                    doi = resolvedDoi,
                    pmid = resolvedPmid,
                    url = prev.url.ifBlank { raw.url },
                    studyType = bestStudyType,
                    isGuideline = prev.isGuideline || raw.isGuideline,
                    isRetractionFlag = prev.isRetractionFlag || raw.isRetractionFlag,
                    topicKeys = prev.topicKeys + raw.topicKeys,
                    fetchedAtMillis = maxOf(prev.fetchedAtMillis, raw.fetchedAtMillis)
                )
                merged[existingIdx] = combined
                if (resolvedDoi.isNotEmpty()) byDoi[resolvedDoi] = existingIdx
                if (resolvedPmid.isNotEmpty()) byPmid[resolvedPmid] = existingIdx
                byTitleYear[titleYearKey] = existingIdx
            }
        }
        return merged
    }
}
