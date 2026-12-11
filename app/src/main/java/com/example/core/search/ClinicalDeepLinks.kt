package com.example.core.search

import java.net.URLEncoder

/**
 * Every external link the evidence screens open, built in one place.
 *
 * ## The failure this fixes
 *
 * The registry card's "WHO" action opened `who.int` — the newsroom homepage. A clinician who taps it
 * at 03:00 leaves the patient's topic and arrives at a press-release index. The same applied to the
 * fact-sheet paths that were dropped into the assets: they are not clinical guidance, and one of them
 * has already been retired by WHO, so the link rots silently.
 *
 * ## The rule now
 *
 *  - **WHO** links point at the clinical guidance surfaces: the guidelines programme, the
 *    institutional repository (IRIS), and the ICD-11 browser for the disorder itself. Never
 *    `/news-room/`, `/fact-sheets/`, or the bare homepage.
 *  - **PubMed** links are MeSH-aware queries restricted to the publication types a clinician actually
 *    wants (guideline, systematic review, RCT), not a free-text search of the topic word.
 *  - **Cochrane, NICE, Trip** are used where a guideline repository is the better destination than a
 *    literature index.
 *
 * ## Why the paths are asserted
 *
 * [forbiddenFragments] is checked by the headless suite against every link this object can emit. A
 * future edit that "simplifies" a URL back to a homepage fails the build rather than shipping.
 */
object ClinicalDeepLinks {

    /** Fragments that must never appear in a clinical deep link. */
    val forbiddenFragments: List<String> = listOf(
        "/news-room",
        "/fact-sheets",
        "/factsheet",
        "who.int/emergencies/disease-outbreak-news"
    )

    /** WHO's guideline programme — the entry point to normative clinical guidance. */
    const val WHO_GUIDELINES = "https://www.who.int/publications/who-guidelines"

    /** WHO IRIS — the institutional repository, where the full guideline documents live. */
    const val WHO_IRIS = "https://iris.who.int/"

    /** WHO's ICD-11 browser: the coded definition of the disorder, not a press page. */
    const val ICD11_BROWSER = "https://icd.who.int/browse11/l-m/en"

    /** PubMed's MeSH database, for resolving a term to its indexed descriptor. */
    const val PUBMED_MESH = "https://pubmed.ncbi.nlm.nih.gov/mesh/"

    /** Cochrane Library — systematic reviews, the highest evidence tier for a therapy question. */
    const val COCHRANE_LIBRARY = "https://www.cochranelibrary.com/"

    /** NICE guidance index. */
    const val NICE_GUIDANCE = "https://www.nice.org.uk/guidance"

    /** Trip database — a clinical search engine that surfaces guidelines and reviews first. */
    const val TRIP_DATABASE = "https://www.tripdatabase.com/"

    /**
     * The publication-type filter used for a guideline query.
     *
     * Kept identical to `GuidelinesRegistryViewModel.PUBMED_GUIDELINE_PT_FILTER` conceptually: a
     * guideline query that returns primary trials is not a guideline query.
     */
    private const val GUIDELINE_PT_FILTER =
        "(\"Practice Guideline\"[pt] OR \"Guideline\"[pt] OR \"Consensus Development Conference\"[pt] OR \"Systematic Review\"[pt])"

    /** Therapy evidence: reviews and trials, in that order of preference. */
    private const val THERAPY_PT_FILTER =
        "(\"Systematic Review\"[pt] OR \"Meta-Analysis\"[pt] OR \"Randomized Controlled Trial\"[pt])"

    /**
     * PubMed clinical query for guidelines on [topic].
     *
     * The topic is quoted so a two-word disease is not split into an AND of two generic words, and the
     * publication-type clause is appended outside the quotes.
     */
    fun pubmedGuidelines(topic: String): String =
        "https://pubmed.ncbi.nlm.nih.gov/?term=${encode("(\"$topic\") AND $GUIDELINE_PT_FILTER")}&sort=date"

    /** PubMed clinical query for therapy evidence on [topic]. */
    fun pubmedTherapy(topic: String): String =
        "https://pubmed.ncbi.nlm.nih.gov/?term=${encode("(\"$topic\") AND $THERAPY_PT_FILTER")}&sort=date"

    /**
     * PubMed query restricted to a MeSH descriptor.
     *
     * `"Topic"[MeSH Terms]` only returns records indexed under the descriptor, which is what makes this
     * a *MeSH query* rather than a text search — the distinction the directive asked for.
     */
    fun pubmedMesh(topic: String): String =
        "https://pubmed.ncbi.nlm.nih.gov/?term=${encode("\"$topic\"[MeSH Terms]")}&sort=date"

    /** A specific article by PMID; blank falls back to the MeSH query for the topic. */
    fun pubmedArticle(pmid: String, fallbackTopic: String = ""): String =
        pmid.trim().takeIf { it.isNotBlank() && it.all { ch -> ch.isDigit() } }
            ?.let { "https://pubmed.ncbi.nlm.nih.gov/$it/" }
            ?: pubmedMesh(fallbackTopic)

    /** DOI resolver; blank falls back to the MeSH query. */
    fun doi(doi: String, fallbackTopic: String = ""): String =
        doi.trim().removePrefix("https://doi.org/").removePrefix("http://doi.org/")
            .takeIf { it.isNotBlank() }
            ?.let { "https://doi.org/$it" }
            ?: pubmedMesh(fallbackTopic)

    /**
     * The clinical destination for a society or agency, chosen from its own name.
     *
     * Defaults to [WHO_GUIDELINES] rather than a homepage: an unknown organisation whose only offered
     * link is a front page is better served by the guidance index than by a landing page.
     */
    fun forOrganization(organization: String, topic: String): String {
        val org = organization.uppercase()
        return when {
            "WHO" in org || "WORLD HEALTH" in org -> WHO_GUIDELINES
            "NICE" in org -> NICE_GUIDANCE
            "COCHRANE" in org -> COCHRANE_LIBRARY
            "IDSA" in org || "ATS" in org || "ERS" in org || "ESC" in org || "AHA" in org ||
                "ACC" in org || "SCCM" in org || "ESICM" in org || "KDIGO" in org ||
                "GOLD" in org || "GINA" in org -> pubmedGuidelines("$topic $organization")
            else -> pubmedGuidelines(topic)
        }
    }

    /** MeSH-aware literature search for a disease, for the "open evidence" action. */
    fun evidenceFor(topic: String): String = pubmedMesh(topic)

    private fun encode(raw: String): String = URLEncoder.encode(raw, "UTF-8")
}
