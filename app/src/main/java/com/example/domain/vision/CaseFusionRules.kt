package com.example.domain.vision

import com.example.domain.model.CaseResearchLink
import com.example.domain.model.MissingPriority

/**
 * PR-022 — the merge rules behind the symbiotic fusion, as pure functions.
 *
 * ## Why these are separated from [CaseFusion]
 *
 * [CaseFusion.fuse] produces a `ClinicalCaseAnalysisResult`, and that model file imports Firebase and the
 * Android annotation library, so it cannot be compiled by the headless suite. The *decisions* it makes,
 * though — which link survives, which priority becomes ESSENTIAL, whether a remote diagnosis is new, whether
 * a block is appended twice — are exactly the decisions that must be executed rather than assumed. They live
 * here, take plain strings and lists, and are asserted by `ClinicalVisionCaseCheck`.
 *
 * Any rule that changes what a clinician sees after the external call belongs in this file. If a rule cannot
 * be expressed against plain lists, it usually means the rule belongs in the server.
 */
object CaseFusionRules {

    /** The hosts a research link may point at, mirrored from the gateway's allowlist. */
    val TRUSTED_RESEARCH_HOSTS: Set<String> = setOf(
        "pubmed.ncbi.nlm.nih.gov",
        "www.ncbi.nlm.nih.gov",
        "ncbi.nlm.nih.gov",
        "europepmc.org",
        "www.europepmc.org",
        "doi.org",
        "dx.doi.org",
        "www.cochranelibrary.com",
        "cochranelibrary.com",
        "www.who.int",
        "who.int",
        "www.nice.org.uk",
        "nice.org.uk",
        "www.nejm.org",
        "www.thelancet.com",
        "www.bmj.com",
        "jamanetwork.com",
        "www.orthobullets.com",
        "orthobullets.com",
        "www.aaos.org",
        "aaos.org"
    )

    /**
     * True only for an `https` URL on an allowlisted host.
     *
     * The server filters first; this filters again. Two checks of one rule look redundant until the day a
     * worker is deployed from a branch where the allowlist was edited — and this is the last place a
     * `javascript:` or a marketing URL can be stopped before it becomes a tappable button in a hospital app.
     */
    fun isTrustedResearchUrl(url: String): Boolean {
        val text = url.trim()
        if (!text.startsWith("https://", ignoreCase = true)) return false
        val host = text
            .removePrefix("https://").removePrefix("HTTPS://").removePrefix("Https://")
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
            .substringAfterLast('@')
            .substringBefore(':')
            .lowercase()
        return host in TRUSTED_RESEARCH_HOSTS
    }

    /** Keeps the trusted links, drops the rest, and removes duplicates by URL. */
    fun mergeLinks(links: List<CaseResearchLink>): List<CaseResearchLink> {
        val out = ArrayList<CaseResearchLink>(links.size)
        val seen = HashSet<String>()
        for (link in links) {
            val url = link.url.trim()
            if (!isTrustedResearchUrl(url)) continue
            val key = url.lowercase().trimEnd('/')
            if (!seen.add(key)) continue
            out.add(CaseResearchLink(title = link.title.trim().ifBlank { url }, url = url, source = link.source))
        }
        return out
    }

    /** `URGENT`/`ESSENTIAL` → ESSENTIAL; `IMPORTANT` → IMPORTANT; anything else → OPTIONAL. */
    fun priorityOf(raw: String): MissingPriority {
        val text = raw.trim()
        val upper = text.uppercase()
        return when {
            upper.contains("URGENT") || upper.contains("CRITICAL") || upper.contains("EMERG") ||
                text.contains("عاجل") || text.contains("حرج") -> MissingPriority.ESSENTIAL
            upper.contains("IMPORTANT") || upper.contains("ESSENTIAL") ||
                text.contains("مهم") || text.contains("أساسي") -> MissingPriority.IMPORTANT
            else -> MissingPriority.OPTIONAL
        }
    }

    /**
     * Appends a labelled block to a local field, or leaves the field untouched when there is nothing to add.
     *
     * The blank case matters: an empty remote field must not append a bare heading, because a heading with
     * nothing under it reads as "the model found nothing", which is a different claim from "the model said
     * nothing here". The `contains` case matters too — a model that repeats the local text verbatim would
     * otherwise be printed twice, which looks like agreement and doubles the reading.
     */
    fun appendBlock(local: String, block: String): String {
        val base = local.trim()
        val extra = block.trim()
        return when {
            extra.isBlank() -> base
            base.isBlank() -> extra
            base.contains(extra) -> base
            else -> "$base\n\n$extra"
        }
    }

    /** Unions two string lists, case-insensitively, local first. */
    fun mergeLines(local: List<String>, remote: List<String>): List<String> {
        val out = ArrayList<String>(local.size + remote.size)
        val seen = HashSet<String>()
        for (line in local + remote) {
            val text = line.trim()
            if (text.isBlank()) continue
            if (!seen.add(text.lowercase())) continue
            out.add(text)
        }
        return out
    }

    /** Bullet lines of a prose block, stripped of glyphs and markdown emphasis. */
    fun bulletLines(section: String): List<String> =
        section.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .filter {
                it.startsWith("-") || it.startsWith("*") || it.startsWith("•") || it.startsWith("–") ||
                    it.matches(Regex("^\\d+[.)]\\s+.*"))
            }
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

    /** The reference lines of the server's Section 4, without the ">" caution paragraph. */
    fun referenceLines(block: String): List<String> =
        block.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith(">") }
            .map { cleanLine(it) }
            .filter { it.isNotBlank() }
            .toList()

    /**
     * The local baseline, as the short text the server is asked to agree with.
     *
     * Plain inputs on purpose (not `ClinicalCaseAnalysisResult`): the same function is what the headless suite
     * executes, so the sentence a clinician's device sends to Cloudflare is reviewable in a test rather than
     * only in a log.
     */
    fun vaultLines(
        topic: String,
        differentials: List<String> = emptyList(),
        investigations: List<String> = emptyList(),
        doses: List<String> = emptyList(),
        references: List<String> = emptyList(),
        extras: List<String> = emptyList(),
        isArabic: Boolean = true,
        limit: Int = 3500
    ): String {
        val lines = ArrayList<String>()
        fun heading(text: String) = lines.add("[$text]")
        val cleanTopic = topic.trim()
        if (cleanTopic.isNotBlank()) {
            heading(if (isArabic) "التصنيف المحلي" else "Local classification")
            lines.add(cleanTopic)
        }
        if (differentials.isNotEmpty()) {
            heading(if (isArabic) "التشخيصات التفريقية المحلية" else "Local differentials")
            differentials.map { it.trim() }.filter { it.isNotBlank() }.take(8).forEach { lines.add("- $it") }
        }
        if (investigations.isNotEmpty()) {
            heading(if (isArabic) "الفحوصات المحلية" else "Local investigations")
            investigations.map { it.trim() }.filter { it.isNotBlank() }.take(8).forEach { lines.add("- $it") }
        }
        if (doses.isNotEmpty()) {
            heading(if (isArabic) "الجرعات المرجعية المحلية" else "Local reference doses")
            doses.map { it.trim() }.filter { it.isNotBlank() }.take(6).forEach { lines.add("- $it") }
        }
        if (references.isNotEmpty()) {
            heading(if (isArabic) "المراجع المحلية" else "Local references")
            references.map { it.trim() }.filter { it.isNotBlank() }.take(6).forEach { lines.add("- $it") }
        }
        if (extras.isNotEmpty()) {
            heading(if (isArabic) "قراءة المحرّك المحلي والسلامة" else "Local engine and safety reading")
            extras.map { it.trim() }.filter { it.isNotBlank() }.take(10).forEach { lines.add("- $it") }
        }
        return lines.joinToString("\n").take(limit)
    }

    /** The single line that tells the reader where the tappable links live. */
    fun linksLine(linkCount: Int, isArabic: Boolean): String = if (isArabic) {
        "روابط حيّة موثّقة ($linkCount) — تُفتح من قسم الأبحاث الحديثة أدناه."
    } else {
        "Live verified links ($linkCount) — open from the recent-research section below."
    }
}

/**
 * The typed record the case route returns, before fusion.
 *
 * Deliberately a plain data class with defaults: a worker that omits a field (an older deployment, a model
 * that skipped a key) yields an empty string, which the fusion treats as "nothing to add" rather than as a
 * claim.
 */
data class RemoteCaseReading(
    val radiologicalFindings: String = "",
    val clinicalAssessment: String = "",
    val treatmentPlan: String = "",
    val rationalizedInvestigations: String = "",
    val medicalReferences: String = "",
    val differentialDiagnoses: List<String> = emptyList(),
    val missingPriorityItems: List<PriorityItem> = emptyList(),
    val activeResearchLinks: List<CaseResearchLink> = emptyList(),
    val providerLabel: String = "",
    /** True when the engine answered in prose instead of the eight-key record. */
    val isProse: Boolean = false,
    /** The Campbell sections the server said it anchored to, for the record's own display. */
    val canonChapters: List<String> = emptyList()
) {
    data class PriorityItem(val item: String, val priority: String)
}
