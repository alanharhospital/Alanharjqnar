package com.example.data.remote.ai

/**
 * Turns the app's own evidence pools into the two blocks the grounding prompt quotes.
 *
 * ## Why a separate object
 *
 * The assistant has three evidence sources now: the shipped textbook deck
 * ([com.example.domain.clinical.LocalClinicalVault]), any ingested textbook
 * ([DynamicKnowledgeIngestion]) and the studies the clinician has actually deposited — the current
 * case's supporting literature plus the saved library. The first two already produce
 * [com.example.domain.clinical.ClinicalVaultEntry] rows. The third produces
 * [com.example.core.storage.VaultSearchHit] rows from the research-vault loader.
 *
 * Converting a hit into a [AssistantGroundingEnvelope.DepositedStudy] is a mechanical mapping, and
 * mechanical mappings that live inline in a Compose screen are the ones that quietly stop matching
 * what the prompt expects. It lives here so the headless suite can call it with a literal hit.
 *
 * Nothing here invents a citation: every field is copied from the hit that the loader returned, and a
 * hit with a blank title is dropped rather than rendered as an untitled quote.
 */
object ResearchVaultGrounding {

    /** How many deposited rows one question may quote. */
    const val MAX_DEPOSITED: Int = 4

    /**
     * @param hits rows from [com.example.core.storage.ExtendedVaultLoader.searchVaultRecords] for the
     *   same question the assistant is answering.
     * @param extraStudies additional studies the caller already holds (case evidence, saved library),
     *   in citation form. Appended after the vault rows, which are the more specific match.
     */
    fun depositedStudies(
        hits: List<com.example.core.storage.VaultSearchHit>,
        extraStudies: List<AssistantGroundingEnvelope.DepositedStudy> = emptyList()
    ): List<AssistantGroundingEnvelope.DepositedStudy> {
        val fromVault = hits.asSequence()
            .mapNotNull { hit ->
                val title = hit.titleEn.ifBlank { hit.titleAr }.trim()
                if (title.isBlank()) return@mapNotNull null
                AssistantGroundingEnvelope.DepositedStudy(
                    title = title,
                    journal = hit.source.labelEn,
                    date = "",
                    design = "Hospital research vault",
                    finding = hit.snippetEn.ifBlank { hit.snippetAr }.replace('\n', ' ').trim().take(400),
                    // A vault row is a monograph excerpt, not an indexed article: it carries no PMID or
                    // DOI, and both fields stay empty so the model cannot cite one that does not exist.
                    pmid = "",
                    doi = ""
                )
            }
            .toList()
        return (fromVault + extraStudies)
            .filterNot { it.isBlank }
            .distinctBy { it.title.lowercase() }
            .take(MAX_DEPOSITED)
    }

    /**
     * Maps a clinical study the caller already holds onto a quotable row.
     *
     * Deliberately takes the four fields that make a citation checkable — title, journal, date, design —
     * and the two identifiers, and nothing else. An abstract pasted whole would crowd the prompt; the
     * model is told to quote the row, and it can only quote what it is given.
     */
    fun study(
        title: String,
        journal: String = "",
        date: String = "",
        design: String = "",
        finding: String = "",
        pmid: String = "",
        doi: String = ""
    ): AssistantGroundingEnvelope.DepositedStudy = AssistantGroundingEnvelope.DepositedStudy(
        title = title.trim(),
        journal = journal.trim(),
        date = date.trim(),
        design = design.trim(),
        finding = finding.replace('\n', ' ').trim(),
        // Identifiers are only carried when the source actually had one. Truncating or formatting them
        // here would be the first step toward inventing them.
        pmid = pmid.trim(),
        doi = doi.trim().removePrefix("https://doi.org/").removePrefix("http://doi.org/")
    )
}
