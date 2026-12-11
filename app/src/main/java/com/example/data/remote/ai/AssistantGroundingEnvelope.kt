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

    /**
     * Per-row character budget.
     *
     * Cut from 1400 to 600. A full monograph is several pages of English prose; splicing three of
     * them into one prompt drowned the physician's question and pushed the answer toward English even
     * for an Arabic query. What the model needs is the clinical bottom line — dose, route, first-line
     * agent — not the chapter.
     */
    private const val MAX_MONOGRAPH_CHARS = 600

    /**
     * The old Arabic-only lock, kept as an alias so the mandated wording cannot drift.
     *
     * It is now a *mirror* rule rather than a lock: the answer language follows the question, in both
     * directions, and the instruction is placed before the contract and again after the evidence
     * because a large English monograph block between the two flips the answer back.
     */
    @Deprecated("Use LanguageMirror.ARABIC_REPLY_RULE_AR", ReplaceWith("LanguageMirror.ARABIC_REPLY_RULE_AR"))
    const val LANGUAGE_LOCK_AR: String = LanguageMirror.ARABIC_REPLY_RULE_AR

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
    /**
     * Builds the prompt, mirroring the language of [question].
     *
     * The `isArabic` overload is retained for callers that already know the language (tests, and the
     * two-tier formatter), but production paths should use the detecting overloads below so the answer
     * follows the physician's question rather than a device setting.
     */
    fun build(
        question: String,
        isArabic: Boolean,
        monographs: List<ClinicalVaultEntry>
    ): String = buildWithLanguage(question, ConsultLanguage.detect(question).let {
        // An explicitly-requested language wins; the detector is only a default.
        if (isArabic) ConsultLanguage.ARABIC else ConsultLanguage.ENGLISH
    }, monographs)

    /** Detecting overload: the language follows the question. */
    fun build(
        question: String,
        monographs: List<ClinicalVaultEntry>
    ): String = buildWithLanguage(question, ConsultLanguage.detect(question), monographs)

    private fun buildWithLanguage(
        question: String,
        language: ConsultLanguage,
        monographs: List<ClinicalVaultEntry>
    ): String = buildString {
        val isArabic = language.isArabic
        // Language rule first, and again after the evidence block: whoever speaks last wins.
        appendLine(LanguageMirror.directive(language))
        appendLine()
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
        // Restated after the evidence block: this is the instruction the model reads last, and the
        // last one wins when the body of the prompt is in the other language.
        appendLine(LanguageMirror.directive(language))
    }

    /**
     * Arabic and mixed-script clinical terms mapped to the English vocabulary the vault indexes on.
     *
     * The vault's monolingual matcher is English-keyed, so "الملاريا" matched nothing and the assistant
     * told the physician no local monograph applied — while an English monograph for the same disease
     * sat in the APK. This is a small, explicit bridge, not a translator: it covers the terms the
     * quick-prompt buttons and common ward questions actually use.
     *
     * Keys are matched as substrings after normalising Arabic orthography (see [normalizeArabic]),
     * so "الملاريا" and "ملاريا" both hit the same entry.
     */
    private val ARABIC_TERM_BRIDGE: Map<String, String> = linkedMapOf(
        "ملاريا" to "malaria",
        "الملاريا" to "malaria",
        "برداء" to "malaria",
        "ارتيسونات" to "artesunate",
        "أرتيسونات" to "artesunate",
        "باراسيتامول" to "paracetamol",
        "اسيتامينوفين" to "acetaminophen",
        "إنتان" to "sepsis",
        "التسمم" to "poisoning",
        "تسمم" to "poisoning",
        "صدمة" to "shock",
        "إنتانية" to "septic",
        "انتانية" to "septic",
        "التهاب رئوي" to "pneumonia",
        "التهاب سحايا" to "meningitis",
        "سحايا" to "meningitis",
        "سل" to "tuberculosis",
        "حمى" to "fever",
        "فانكومايسين" to "vancomycin",
        "جنتاميسين" to "gentamicin",
        "سيفترياكسون" to "ceftriaxone",
        "كليندامايسين" to "clindamycin",
        "ميروبينيم" to "meropenem",
        "قصور كلوي" to "renal",
        "كلى" to "renal",
        "فشل كلوي" to "renal failure",
        "حمل" to "pregnancy",
        "نفاس" to "postpartum",
        "تسمم حمل" to "preeclampsia",
        "ربو" to "asthma",
        "سكري" to "diabetes",
        "قلب" to "cardiac",
        "جلطة" to "thrombosis",
        "فشل تنفسي" to "respiratory failure",
        "طفال" to "pediatric",
        "أطفال" to "pediatric"
    )

    /** Strips Arabic diacritics and unifies alef/yaa/taa-marbuta variants before matching. */
    private fun normalizeArabic(text: String): String = text
        .replace('\u064B', ' ').replace('\u064C', ' ').replace('\u064D', ' ')
        .replace('\u064E', ' ').replace('\u064F', ' ').replace('\u0650', ' ')
        .replace('\u0651', ' ').replace('\u0652', ' ')
        .replace('\u0623', 'ا').replace('\u0625', 'ا').replace('\u0622', 'ا')
        .replace('\u0649', 'ي').replace('\u0629', 'ه')
        .lowercase()

    /**
     * Expands an Arabic query into the English terms the vault understands.
     *
     * Returns the original query unchanged when no Arabic term is recognised, so English queries and
     * unknown Arabic terms behave exactly as before.
     */
    fun englishTermsFor(question: String): String {
        val normalized = normalizeArabic(question)
        val hits = ARABIC_TERM_BRIDGE.entries
            .filter { (arabic, _) -> normalized.contains(normalizeArabic(arabic)) }
            .map { it.value }
            .distinct()
        if (hits.isEmpty()) return question
        return (hits + question).joinToString(" ")
    }

    /**
     * Retrieves candidate monographs for a question.
     *
     * Wrapped because the vault reads shipped JSON and a malformed asset must degrade to "no local
     * evidence" rather than take the consult tab down. `search` already applies the strict zero-noise
     * matcher, so an unrelated query legitimately returns nothing.
     */
    fun retrieve(question: String): List<ClinicalVaultEntry> = runCatching {
        // English first: an English query must not be degraded by the bridge.
        LocalClinicalVault.search(question, MAX_MONOGRAPHS).ifEmpty {
            val expanded = englishTermsFor(question)
            if (expanded == question) emptyList()
            else LocalClinicalVault.search(expanded, MAX_MONOGRAPHS)
        }
    }.getOrElse { emptyList() }
}
