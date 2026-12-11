package com.example.data.remote.ai

import com.example.domain.clinical.ClinicalVaultEntry
import com.example.domain.clinical.LocalClinicalVault

/**
 * Builds the single `prompt` field the Cloudflare gateway accepts: clinical instruction, then the
 * hospital's own evidence, then the physician's question.
 *
 * ## Why this exists separately from the system contract
 *
 * The gateway takes one string, so the three things the model needs must be merged in a fixed order.
 * Keeping that merge in one testable object means the order cannot drift, and it means the grounding
 * claim — "the answer is anchored to the hospital's monographs" — is verifiable in a JVM test rather
 * than only on a device.
 *
 * ## The evidence is retrieved, not invented
 *
 * Monographs come from [LocalClinicalVault], the same shipped data the offline tier and the two-tier
 * formatter read. Nothing here fabricates clinical content; it only selects and formats rows that are
 * already in the APK. That is what keeps the assistant's grounding honest when the network answer is
 * a third-party model's prose.
 *
 * Retrieval is deliberately narrow (a handful of rows, each truncated): the gateway's prompt budget is
 * finite, and dumping whole monographs crowds out the physician's actual question.
 */
object AssistantGroundingEnvelope {

    /** How many vault rows to supply. Enough to cover a topic, few enough to stay focused. */
    private const val MAX_MONOGRAPHS = 3

    /** Per-row character budget, so one long monograph cannot dominate the prompt. */
    private const val MAX_MONOGRAPH_CHARS = 1_400

    private const val EVIDENCE_HEADER_EN = "=== HOSPITAL-APPROVED MONOGRAPH EXTRACTS (authoritative) ==="
    private const val EVIDENCE_HEADER_AR = "=== مقتطفات المونوغراف المعتمد في المستشفى (مرجع معتمد) ==="
    private const val EVIDENCE_END_EN = "=== END MONOGRAPH EXTRACTS ==="
    private const val EVIDENCE_END_AR = "=== نهاية مقتطفات المونوغراف ==="

    /**
     * Assembles the full prompt.
     *
     * @param question the physician's question, unmodified.
     * @param isArabic selects the consultant contract and the mono graph language.
     * @param monographs pre-retrieved rows. Empty is normal and not an error — the consultant answers
     *   from its references, and the envelope says so instead of pretending evidence exists.
     */
    fun build(
        question: String,
        isArabic: Boolean,
        monographs: List<ClinicalVaultEntry>
    ): String = buildString {
        appendLine(ClinicalConsultantPrompt.systemContract(isArabic))
        appendLine()

        if (monographs.isEmpty()) {
            appendLine(ClinicalConsultantPrompt.noLocalMonographNote(isArabic))
        } else {
            appendLine(if (isArabic) EVIDENCE_HEADER_AR else EVIDENCE_HEADER_EN)
            monographs.take(MAX_MONOGRAPHS).forEach { entry ->
                appendLine()
                appendLine("--- ${entry.title(isArabic)} — ${entry.sourceBook} (${entry.chapterReference}) ---")
                appendLine(
                    entry.protocol(isArabic)
                        .replace('\n', ' ')
                        .take(MAX_MONOGRAPH_CHARS)
                )
                val differentials = if (isArabic) entry.differentialsAr else entry.differentialsEn
                if (differentials.isNotEmpty()) {
                    appendLine(
                        (if (isArabic) "التشخيص التفريقي: " else "Differentials: ") +
                            differentials.joinToString("; ")
                    )
                }
                val investigations = if (isArabic) entry.investigationsAr else entry.investigationsEn
                if (investigations.isNotEmpty()) {
                    appendLine(
                        (if (isArabic) "التحريات: " else "Investigations: ") +
                            investigations.joinToString("; ")
                    )
                }
                appendLine("Grade: ${entry.evidenceCertainty}")
            }
            appendLine(if (isArabic) EVIDENCE_END_AR else EVIDENCE_END_EN)
            appendLine()
            appendLine(ClinicalConsultantPrompt.localReferenceNote(isArabic))
        }

        appendLine()
        appendLine("=== PHYSICIAN QUESTION ===")
        appendLine(question)
        appendLine()
        appendLine(ClinicalConsultantPrompt.languageReminder(isArabic))
    }

    /**
     * Retrieves candidate monographs for a question.
     *
     * Wrapped because the vault reads shipped JSON and a malformed asset must degrade to "no local
     * evidence" rather than take the consult tab down. `search` already applies the strict zero-noise
     * matcher, so an unrelated query legitimately returns nothing.
     */
    fun retrieve(question: String): List<ClinicalVaultEntry> =
        runCatching { LocalClinicalVault.search(question, MAX_MONOGRAPHS) }.getOrElse { emptyList() }
}
