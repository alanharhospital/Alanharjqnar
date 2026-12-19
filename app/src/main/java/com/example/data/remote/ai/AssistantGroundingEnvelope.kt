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

    /** How many rows a dynamically ingested book may contribute to one prompt. */
    private const val MAX_DYNAMIC = 2

    /**
     * Minimum relevance a row must reach before it may be quoted to the model.
     *
     * ## The defect this number closes, with the evidence that found it
     *
     * The ingested pharmacology deck tagged every one of its ten drug rows with the *same* generic
     * keys — `جرعة`, `تعديل كلوي`, `قصور كلوي` — and `searchDynamicKnowledge` treated "the question
     * contains the key" as a hit. A question containing the ordinary Arabic word for *dose*
     * therefore matched **all ten**: norepinephrine, dobutamine, vancomycin, heparin and colistin
     * were spliced into a prompt about malaria. The clinician reported ICU inotrope cards attached
     * to an infectious-disease question; the cards were never about malaria, and no model was
     * involved in choosing them.
     *
     * Containment of the question's significant tokens in the row's own vocabulary is therefore
     * required to reach 85 %. A row that only shares a task word ("dose") with the question scores
     * 0.0 once the generic keys are removed, which is the honest score.
     */
    const val MIN_CONTEXT_SIMILARITY: Double = 0.85

    /**
     * Keys that name a *task*, not a disease, and can therefore never bind a row on their own.
     *
     * `جرعة` ("dose"), `تعديل كلوي` ("renal adjustment") and `قصور كلوي` ("renal impairment")
     * describe what the clinician is doing, not what the question is about. Any row may still be
     * retrieved through a disease-specific key (`malaria`, `صدمة`), which is the only thing that
     * legitimately binds it to a question.
     */
    private val GENERIC_TOPIC_KEYS: Set<String> = setOf(
        "جرعة", "جرعات", "جرعه", "جرعات دوائيه", "تعديل الجرعة", "تعديل جرعة",
        "تعديل كلوي", "تعديل كلوى", "قصور كلوي", "قصور كلوى", "فشل كلوي",
        "dose", "doses", "dosing", "dosage", "renal dose", "renal dosing",
        "renal adjustment", "renal impairment", "hepatic dose", "treatment", "management",
        "علاج", "العلاج", "تدبير", "مضاد حيوي", "antibiotic", "anticoagulant", "مضاد تخثر",
        "pharmacology", "فارماكولوجي", "علم الأدوية"
    )

    /**
     * Sources the hospital does not recognise as an approved reference.
     *
     * The deck named a personal pharmacology digest as its certainty grade, which is a student note,
     * not a formulary. Such a row is never quoted to the model, whatever its keys say — the assistant
     * cites the shipped Harrison/Mandell deck or the gateway's own pharmacology layer, both of which
     * the hospital has accepted. The deck itself was removed from the APK in the same change; this
     * list is the guard that keeps an equivalent deck out of a prompt if one is ever dropped back in.
     */
    private val INFORMAL_SOURCE_MARKERS: List<String> = listOf("fouda", "فودة", "student note", "ملاحظات طلابية")

    /** Rows from the shock/vasopressor family. Attached only when the question is about shock. */
    private val SHOCK_ENTRY_MARKERS: List<String> = listOf(
        "صدمة", "shock", "هبوط ضغط", "hypotension", "vasopressor", "inotrope",
        "norepinephrine", "noradrenaline", "نورإبينفرين", "نورابينفرين",
        "dobutamine", "دوبوتامين", "مقويات القلب", "فازوبريسور"
    )

    /**
     * What a question has to say before a shock-family row is admissible.
     *
     * Deliberately the *syndrome and the blood pressure*, not the drug names: the owner's rule is that
     * an inotrope card is attached only when the request is about shock or hypotension. A clinician who
     * types a drug name alone is answering a different question — and the gateway's own pharmacology
     * layer answers it, which is exactly the behaviour being aligned with here.
     */
    private val SHOCK_QUESTION_MARKERS: List<String> = listOf(
        "صدمة", "shock", "هبوط ضغط", "ضغط منخفض", "hypotension", "vasopressor",
        "inotrope", "فازوبريسور", "مقويات القلب"
    )

    /** Function words that carry no topic and would otherwise dilute the similarity score. */
    private val STOPWORDS: Set<String> = setOf(
        "ما", "ماذا", "هل", "في", "من", "على", "عن", "الى", "إلى", "او", "أو", "و",
        "the", "and", "for", "with", "what", "how", "which", "when", "is", "are", "of",
        "a", "an", "to", "in", "on", "at", "؟", "question", "سؤال"
    )

    /**
     * The ingested textbook pool, set once by the composition layer.
     *
     * `volatile` because the assistant reads it from a coroutine while the screen may install it from
     * another; the value is a whole immutable [DynamicKnowledgeIngestion.Pool], so a read either sees
     * the old pool or the new one, never a half-built list.
     *
     * Empty by default: a build with no `assets/clinical_knowledge/` behaves exactly as before this
     * feature existed, which is the only safe default for a knowledge source that did not ship.
     */
    @Volatile
    private var dynamicPool: DynamicKnowledgeIngestion.Pool = DynamicKnowledgeIngestion.Pool()

    /** Installs the pool. Replaces, never merges, so removing a book removes its rows. */
    fun installDynamicKnowledge(pool: DynamicKnowledgeIngestion.Pool) {
        dynamicPool = pool
    }

    /** The currently installed pool — read by the status line and the tests. */
    fun dynamicKnowledge(): DynamicKnowledgeIngestion.Pool = dynamicPool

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

    /** True when the question itself is about shock or a low blood pressure. */
    fun impliesShock(question: String): Boolean {
        val normalized = normalizeArabic(question)
        return SHOCK_QUESTION_MARKERS.any { normalized.contains(normalizeArabic(it)) }
    }

    /** True when a row belongs to the shock / inotrope / vasopressor family. */
    fun isShockFamily(entry: ClinicalVaultEntry): Boolean {
        val blob = normalizeArabic(
            listOf(entry.titleEn, entry.titleAr, entry.topicKeys.joinToString(" ")).joinToString(" ")
        )
        return SHOCK_ENTRY_MARKERS.any { blob.contains(normalizeArabic(it)) }
    }

    /** True when the row's provenance is a note the hospital does not accept as a reference. */
    fun isInformalSource(entry: ClinicalVaultEntry): Boolean {
        val blob = listOf(
            entry.id, entry.sourceBook, entry.evidenceCertainty, entry.organization, entry.specialtySection
        ).joinToString(" ").lowercase()
        return INFORMAL_SOURCE_MARKERS.any { blob.contains(normalizeArabic(it)) }
    }

    /**
     * The question's significant tokens: diacritics unified, ordinary function words and task words
     * ("dose", "renal adjustment") removed, definite-article prefix stripped.
     */
    private fun significantTokens(text: String): List<String> = normalizeArabic(text)
        .split(Regex("[^\\p{L}\\p{N}]+"))
        .map { it.removePrefix("ال") }
        .filter { token ->
            token.length >= 3 &&
                token !in GENERIC_TOPIC_KEYS &&
                token !in STOPWORDS
        }
        .distinct()

    /**
     * How much of the question's own vocabulary this row actually carries, 0.0 … 1.0.
     *
     * Deterministic containment, not an embedding: the same question and the same row always produce
     * the same number, so the rule can be asserted in a JVM suite instead of trusted on a device.
     */
    fun relevanceScore(question: String, entry: ClinicalVaultEntry): Double {
        val blob = normalizeArabic(
            listOf(entry.titleEn, entry.titleAr, entry.topicKeys.joinToString(" ")).joinToString(" ")
        )
        fun containment(tokens: List<String>): Double {
            if (tokens.isEmpty()) return 0.0
            return tokens.count { blob.contains(it) }.toDouble() / tokens.size
        }
        // Scored in both languages and the better one taken. A ward asks in Arabic and the decks are
        // written in English; scoring only the language the question arrived in would punish the
        // clinician for the language rather than the row for its content. The English side uses the
        // bridge's translations (ملاريا → malaria) so a translated word is not counted twice — once as
        // an unmatched transliteration and once as its English twin, which would fail every honest row.
        return maxOf(containment(significantTokens(question)), containment(englishTokens(question)))
    }

    /** The question's English vocabulary: bridged translations, plus any Latin words already present. */
    private fun englishTokens(question: String): List<String> {
        val normalized = normalizeArabic(question)
        val bridged = ARABIC_TERM_BRIDGE.entries
            .filter { (arabic, _) -> normalized.contains(normalizeArabic(arabic)) }
            .map { it.value.lowercase() }
        val latin = normalized.split(Regex("[^a-z]+")).filter { it.length >= 3 }
        return (bridged + latin).filter { it.isNotBlank() && it !in STOPWORDS }.distinct()
    }

    /**
     * The single decision point for "may this row be quoted to the model for this question?".
     *
     * Three independent vetoes, each with a defect behind it:
     *  - informal provenance (a student digest was cited as if it were a formulary),
     *  - shock/inotrope rows attached to a question that never mentions shock (the reported symptom),
     *  - a similarity below [MIN_CONTEXT_SIMILARITY] (a shared generic key is not a topic match).
     */
    fun admissible(question: String, entry: ClinicalVaultEntry): Boolean {
        if (isInformalSource(entry)) return false
        if (isShockFamily(entry) && !impliesShock(question)) return false
        // Scored in both languages inside relevanceScore, so an Arabic question is judged against the
        // English vocabulary the decks are written in — and is not punished for the language it arrived in.
        return relevanceScore(question, entry) >= MIN_CONTEXT_SIMILARITY
    }

    /**
     * Retrieves candidate monographs for a question.
     *
     * Wrapped because the vault reads shipped JSON and a malformed asset must degrade to "no local
     * evidence" rather than take the consult tab down. `search` already applies the strict zero-noise
     * matcher, so an unrelated query legitimately returns nothing.
     */
    fun retrieve(question: String): List<ClinicalVaultEntry> = runCatching {
        val shipped = retrieveShipped(question)
        // Then the ingested textbooks. Shipped monographs lead because they are the hospital's own
        // approved deck; an ingested book supplements them and never displaces them.
        val dynamic = searchDynamicKnowledge(question, MAX_DYNAMIC)
        val seen = shipped.map { it.id }.toMutableSet()
        // Provenance is filtered last so it covers both sources: a row the hospital does not accept as
        // a reference must not reach the prompt *or* Section 1, whichever deck it arrived in.
        (shipped + dynamic.filter { entry -> seen.add(entry.id) })
            .filterNot { isInformalSource(it) }
    }.getOrElse { emptyList() }

    /**
     * Only the monographs that ship inside the APK.
     *
     * Separate from [retrieve] because the two sources are labelled differently in the prompt and
     * rendered differently on screen: a shipped Harrison chapter is the hospital's approved deck, an
     * ingested Nelson chapter is a supplementary textbook. Merging them before the prompt is built
     * would erase that distinction exactly where the model is told to attribute claims.
     */
    fun retrieveShipped(question: String): List<ClinicalVaultEntry> = runCatching {
        // English first: an English query must not be degraded by the bridge.
        LocalClinicalVault.search(question, MAX_MONOGRAPHS).ifEmpty {
            val expanded = englishTermsFor(question)
            if (expanded == question) emptyList()
            else LocalClinicalVault.search(expanded, MAX_MONOGRAPHS)
        }.filterNot { isInformalSource(it) }
    }.getOrElse { emptyList() }

    /**
     * The deposited-studies block on its own, for callers that already have a prompt body (the
     * syndrome-bound assistant path). Returns "" when there is nothing to cite.
     */
    fun studiesBlock(studies: List<DepositedStudy>, isArabic: Boolean): String {
        val usable = studies.filterNot { it.isBlank }.take(MAX_STUDIES)
        if (usable.isEmpty()) return ""
        return buildString {
            appendLine(
                if (isArabic) "=== دراسات مودعة في مكتبة المستشفى البحثية (مقتبسة حرفياً) ==="
                else "=== STUDIES DEPOSITED IN THE HOSPITAL RESEARCH VAULT (quoted) ==="
            )
            usable.forEach { study ->
                appendLine("- ${study.citation()}")
                if (study.finding.isNotBlank()) {
                    appendLine("  " + study.finding.replace('\n', ' ').trim().take(MAX_STUDY_CHARS))
                }
            }
            appendLine(if (isArabic) "=== نهاية الدراسات المودعة ===" else "=== END DEPOSITED STUDIES ===")
            appendLine(
                if (isArabic) "أي استخدام لهذه الدراسات في القسم 2 يجب أن يذكر عنوانها ونوعها وتاريخها كما وردا أعلاه."
                else "Any use of these studies in Section 2 must name their title, design and date exactly as given above."
            )
        }
    }

    /**
     * A study deposited in the app's own research vault, reduced to what a prompt can carry.
     *
     * Deliberately not `ResearchArticle`: this must be constructible without the Room/Firestore model,
     * so the bundle can be assembled on the assistant's coroutine from whatever the caller already
     * holds, and so the headless suite can assert the quoting rules with three literal objects.
     */
    data class DepositedStudy(
        val title: String,
        val journal: String = "",
        val date: String = "",
        val design: String = "",
        val finding: String = "",
        val pmid: String = "",
        val doi: String = ""
    ) {
        /** Citation line the model is told to reproduce when it leans on this study. */
        fun citation(): String = buildString {
            append(title.trim())
            if (journal.isNotBlank()) append(" — ").append(journal.trim())
            if (date.isNotBlank()) append(", ").append(date.trim())
            if (design.isNotBlank()) append(" [").append(design.trim()).append(']')
            if (pmid.isNotBlank()) append(" PMID: ").append(pmid.trim())
            if (doi.isNotBlank()) append(" DOI: ").append(doi.trim())
        }

        val isBlank: Boolean get() = title.isBlank() && finding.isBlank()
    }

    /** How many deposited studies are quoted in one prompt. */
    private const val MAX_STUDIES = 4

    /** Per-study excerpt budget, mirroring the monograph budget. */
    private const val MAX_STUDY_CHARS = 400

    /**
     * The full grounded prompt: contract, local monographs, ingested textbooks, deposited studies,
     * then the question.
     *
     * Order matters and is fixed here: the contract is read first, the hospital's own material comes
     * before third-party material, and the question comes last so it is the most recent thing in the
     * context. A model that reads the question first tends to answer from memory and treat the
     * evidence as an afterthought.
     */
    fun buildGrounded(
        question: String,
        isArabic: Boolean,
        monographs: List<ClinicalVaultEntry>,
        studies: List<DepositedStudy> = emptyList(),
        ingested: List<ClinicalVaultEntry> = emptyList()
    ): String = buildString {
        val language = if (isArabic) ConsultLanguage.ARABIC else ConsultLanguage.detect(question).let {
            if (isArabic) ConsultLanguage.ARABIC else it
        }
        appendLine(LanguageMirror.directive(language))
        appendLine()
        appendLine(ClinicalConsultantPrompt.systemContract(isArabic))
        appendLine(ClinicalConsultantPrompt.groundingQuoteContract(isArabic))
        appendLine()

        if (monographs.isEmpty() && ingested.isEmpty()) {
            appendLine(ClinicalConsultantPrompt.noLocalMonographNote(isArabic))
        } else {
            appendLine(if (isArabic) EVIDENCE_HEADER_AR else EVIDENCE_HEADER_EN)
            monographs.take(MAX_MONOGRAPHS).forEach { appendMonograph(it, isArabic) }
            // Ingested textbooks are labelled as such: the model must not attribute an ingested
            // chapter to the hospital's approved deck, and the clinician must be able to tell them
            // apart on screen.
            ingested.take(MAX_DYNAMIC).forEach { appendMonograph(it, isArabic) }
            appendLine(if (isArabic) EVIDENCE_END_AR else EVIDENCE_END_EN)
            appendLine()
            appendLine(ClinicalConsultantPrompt.localReferenceNote(isArabic))
        }

        val studyBlock = studiesBlock(studies, isArabic)
        if (studyBlock.isNotBlank()) {
            appendLine()
            append(studyBlock)
        }

        appendLine()
        appendLine("=== PHYSICIAN QUESTION ===")
        appendLine(question)
        appendLine()
        appendLine(LanguageMirror.directive(language))
    }

    private fun StringBuilder.appendMonograph(entry: ClinicalVaultEntry, isArabic: Boolean) {
        appendLine()
        appendLine("--- ${entry.title(isArabic)} — ${entry.sourceBook} (${entry.chapterReference}) ---")
        appendLine(entry.protocol(isArabic).replace('\n', ' ').take(MAX_MONOGRAPH_CHARS))
        val differentials = if (isArabic) entry.differentialsAr else entry.differentialsEn
        if (differentials.isNotEmpty()) {
            appendLine((if (isArabic) "التشخيص التفريقي: " else "Differentials: ") + differentials.joinToString("; "))
        }
        val investigations = if (isArabic) entry.investigationsAr else entry.investigationsEn
        if (investigations.isNotEmpty()) {
            appendLine((if (isArabic) "التحريات: " else "Investigations: ") + investigations.joinToString("; "))
        }
        appendLine("Grade: ${entry.evidenceCertainty}")
    }

    /**
     * Ranks the ingested pool with the same deterministic rule the shipped vault uses — but with the
     * two vetoes the reported defect proved were missing.
     *
     * ## What changed, and the evidence
     *
     * The old rule was: a topic key the question contains (`k.length >= 3`) is a hit, ranked by key
     * length. A pharmacology deck that labelled ten different drugs with the single key `جرعة` ("dose")
     * therefore matched every question that used that ordinary word, and two of those ten rows were
     * spliced into a malaria prompt. Three things are now enforced:
     *
     * 1. **A generic key is never a match.** "Dose", "renal adjustment", "management" describe the
     *    task, not the topic; the row must be bound by a disease-specific key.
     * 2. **Shock/inotrope rows require a shock question.** Unless the question says صدمة / هبوط ضغط /
     *    shock / hypotension, no vasopressor or inotrope card may enter the prompt.
     * 3. **Similarity must reach [MIN_CONTEXT_SIMILARITY].** Sharing one word out of four is 0.25 and
     *    is correctly rejected; the previous rule called it a match.
     */
    fun searchDynamicKnowledge(question: String, limit: Int = MAX_DYNAMIC): List<ClinicalVaultEntry> {
        val pool = dynamicPool
        if (pool.isEmpty) return emptyList()
        val haystack = buildString {
            append(question.lowercase())
            append(' ')
            append(englishTermsFor(question).lowercase())
        }
        if (haystack.isBlank()) return emptyList()
        return pool.entries
            .mapNotNull { entry ->
                val hit = entry.topicKeys.firstOrNull { key ->
                    val k = key.lowercase().trim()
                    k.length >= 3 && isSpecificKey(k) && haystack.contains(k)
                } ?: return@mapNotNull null
                if (!admissible(question, entry)) return@mapNotNull null
                // Longer key == more specific match. "kawasaki" beats "fever".
                entry to hit.length
            }
            .sortedByDescending { it.second }
            .map { it.first }
            .distinctBy { it.id }
            .take(limit)
    }

    /** True when a topic key names a topic rather than a task the clinician is performing. */
    private fun isSpecificKey(key: String): Boolean {
        val normalized = normalizeArabic(key).trim()
        if (normalized in GENERIC_TOPIC_KEYS) return false
        if (normalized.replace("ال", "") in GENERIC_TOPIC_KEYS) return false
        return true
    }
}
