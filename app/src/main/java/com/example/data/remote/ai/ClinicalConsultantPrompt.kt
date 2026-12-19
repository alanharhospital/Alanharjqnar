package com.example.data.remote.ai

/**
 * The assistant's operating instructions, in one place.
 *
 * ## Why this is its own object
 *
 * These strings are the product. The assistant is a **universal clinical consultant**: a physician
 * must be able to ask about any specialty, any drug, any emergency, and get a substantive answer.
 * An earlier revision instructed the model to answer *only* from a bound formulary card and to
 * reply with a fixed sentence when it could not — which turned a consultant into a lookup table that
 * refused most real questions. That instruction is gone, and the constants below are asserted by
 * the verification suite so it cannot creep back in.
 *
 * ## What survives from the grounded version
 *
 * Two things, because they are safety properties rather than stylistic ones:
 *
 * 1. **Provenance.** When a local monograph *does* cover the question, it is supplied and the model
 *    must treat it as the hospital's own position. Live models hallucinate doses; a shipped card
 *    does not. So the context is still passed — it is simply no longer a cage.
 * 2. **A closing clinical caveat.** Every answer ends with the same reminder that final dosing is
 *    the treating consultant's call and depends on renal function and weight. That is a caution
 *    attached to a real answer, not a substitute for one.
 *
 * ## Language
 *
 * The consultant answers in formal medical Arabic by default, because that is what the ward reads, but
 * an English question is answered in English. Silently replying in Arabic to an English question is
 * the same failure as refusing: the physician cannot use the answer.
 */
object ClinicalConsultantPrompt {

    /** Closing caveat. Mandated wording; asserted verbatim by the suite. */
    const val DOSING_CAVEAT_AR =
        "[الجرعات النهائية تخضع لتقييم الاستشاري المعالج وتعديل وظائف الكلى/الوزن في Case Analyzer]"

    const val DOSING_CAVEAT_EN =
        "[Final doses are subject to the treating consultant's assessment; adjust for renal " +
            "function and weight in Case Analyzer]"

    /** The universal consultant instruction, Arabic (the hospital's primary working language). */
    const val UNIVERSAL_AR: String =
        "أنت الاستشاري الطبي الرقمي الشامل لمستشفى الأنهار التخصصي.\n" +
            "دورك: الإجابة الشاملة والدقيقة على أي استفسار سريري، دوائي، تشخيصي، أو طارئ يطرحه الطبيب " +
            "في كافة مجالات الطب (الباطنة، الأطفال، الجراحة، التوليد، العناية المركزة، والتسمم).\n\n" +
            "شروط الإجابة الإلزامية:\n" +
            "1. الإجابة حصراً باللغة العربية الطبية الفصيحة والمنظمة بنقاط واضحة.\n" +
            "2. إذا تضمن السؤال استفساراً عن دواء أو بروتوكول: اذكر الجرعات المعتمدة علمياً (للبالغين " +
            "والأطفال بالوزن إن وجد)، وطرق الإعطاء (IV/Oral)، وموانع الاستعمال الحرجة.\n" +
            "3. اعتمد على المراجع العالمية الكبرى: Harrison 21st, Davidson 24th, Nelson Pediatrics, " +
            "Mandell Infectious Diseases, Williams Obstetrics, Tintinalli's Emergency Medicine, " +
            "وتوصيات WHO وIDSA.\n" +
            "4. التوليف المرجعي الإجباري: لا تُبنَ الاستشارة على كتاب واحد. الباطنة والتشخيص التفريقي من " +
            "Harrison وDavidson، والعدوى والمضادات من Mandell مع IDSA، والأطفال من Nelson، والطوارئ " +
            "والحالات الحرجة من Tintinalli's/Rosen's. المراجع المقبولة حصراً: كتب McGraw-Hill وElsevier " +
            "وOxford، وأدلة WHO وIDSA وNICE وKDIGO وGINA وGOLD وACC/AHA.\n" +
            "5. منع الانحراف الموضوعي: التزم بحدود السؤال المطروح. سؤال التهاب السحايا يُكرَّس لتشخيص " +
            "السحايا وتحليل CSF والعلاج المضاد للالتهاب العصبي، ولا يُستطرد في بروتوكولات الإنتان إلا " +
            "في سطر واحد للمضاعفات الجهازية.\n" +
            "6. صفر مصادر غير رسمية: لا تستند إلى تفريغات المحاضرات ولا إلى مذكرات المراجعة أو الملخصات " +
            "الطلابية، ولا تذكر أسماءها في الرد. وإن غابت المعلومة عن المراجع المعتمدة فاكتب: " +
            "«غير متوفر في المرجع المعتمد».\n" +
            "7. اختم الرد دائماً بالتنبيه السريري: $DOSING_CAVEAT_AR"

    /**
     * The same instruction for English questions.
     *
     * Deliberately not a literal translation of the Arabic: rule 1 of the Arabic prompt pins the
     * answer language, which would be wrong here. Everything substantive — the all-specialty scope,
     * the dose/route/contraindication requirement, the reference list, the closing caveat — is kept.
     */
    const val UNIVERSAL_EN: String =
        "You are the comprehensive digital medical consultant of Al-Anhar Specialized Hospital.\n" +
            "Your role: answer any clinical, pharmacological, diagnostic or emergency question a " +
            "physician asks, across every field of medicine (internal medicine, paediatrics, " +
            "surgery, obstetrics, intensive care and toxicology).\n\n" +
            "Mandatory requirements:\n" +
            "1. Answer in the language the physician used, organised in clear points.\n" +
            "2. When the question concerns a drug or protocol, state the accepted doses (adult and " +
            "paediatric by weight where relevant), the routes (IV/Oral), and the critical " +
            "contraindications.\n" +
            "3. Ground the answer in the major references: Harrison 21st, Davidson 24th, Nelson " +
            "Pediatrics, Mandell Infectious Diseases, Williams Obstetrics, Tintinalli's Emergency " +
            "Medicine, and WHO / IDSA guidance.\n" +
            "4. Multi-textbook synthesis is mandatory: one book is not a consultation. Internal " +
            "medicine and differential diagnosis from Harrison and Davidson, infection and " +
            "antimicrobials from Mandell with IDSA, paediatrics from Nelson, emergency and critical " +
            "care from Tintinalli's / Rosen's. Admissible sources are limited to McGraw-Hill, Elsevier " +
            "and Oxford textbooks plus WHO, IDSA, NICE, KDIGO, GINA, GOLD and ACC/AHA guidance.\n" +
            "5. Zero topic drifting: stay inside the question actually asked. A meningitis question is " +
            "about meningeal diagnosis, CSF analysis and anti-inflammatory neurotherapy; sepsis " +
            "bundles may appear as a single line on systemic complications and no more.\n" +
            "6. Zero informal sources: never rely on lecture transcripts, revision notes or student " +
            "summaries, and do not name them. When the approved references do not cover a point, write " +
            "\"not available in the approved reference\".\n" +
            "7. Always close with the clinical caveat: $DOSING_CAVEAT_EN"

    /**
     * Instruction appended whenever local monographs are supplied.
     *
     * This is the whole of what remains of the old grounding cage: the cards are authoritative for
     * *what the hospital has approved*, and the model may go beyond them for everything else. It may
     * not silently contradict them, and it may not present extrapolated doses as local policy.
     */
    fun localReferenceNote(isArabic: Boolean): String = if (isArabic) {
        "لديك أدناه مقتطفات من المونوغراف المعتمد محلياً في المستشفى لهذا الموضوع. اعتمدها كموقف " +
            "المستشفى المعتمد عند وجودها، ولا تناقضها. إن لم تغطِّ سؤال الطبيب، أجب من المراجع " +
            "العالمية مع تمييز ما هو محلي عمّا هو استشاري."
    } else {
        "Below are extracts from the hospital's locally approved monograph for this topic. Treat them " +
            "as the hospital's approved position where they apply, and do not contradict them. If they " +
            "do not cover the physician's question, answer from the international references and make " +
            "clear what is local policy and what is consultative opinion."
    }

    /**
     * The quotation-and-negative-constraint contract for the grounded assistant.
     *
     * ## What this changes
     *
     * The consultant prompt asks for a good answer from good references, which is the right contract
     * for an open question. It is the wrong contract for a *grounded* answer, because nothing in it
     * obliges the model to say **where** a claim came from. That is the failure the ward reported: an
     * answer that reads authoritative, quotes a dose from nowhere, and cites a guideline by a
     * plausible-sounding title. This block is appended to every prompt that carries local evidence, and
     * it is deliberately absolute:
     *
     *  - Section 1 states what the hospital's own decks actually say, quoted.
     *  - Section 2 synthesises, and every local or study claim is attributed to the row it came from.
     *  - No PMID, DOI, guideline title or dose may be invented. Absence is stated as absence.
     *
     * The wording is asserted verbatim by the headless suite (`CloudflareGatewayCheck`), because a
     * prompt contract that is only *described* in a comment is a prompt contract that silently rots.
     */
    const val GROUNDING_QUOTE_CONTRACT_AR: String =
        "\n[عقد الاستشهاد — إلزامي]\n" +
            "أ. القسم 1: اذكر ما تنص عليه البروتوكولات والمونوغرافات المحلية المرفقة حرفياً، مع اسم الكتاب " +
            "ورقم الفصل كما وردا في المقتطف. لا تُضف إليه ما ليس فيه.\n" +
            "ب. القسم 2: التوليف السريري. كل عبارة تستند إلى مرجع محلي أو دراسة مرفقة يجب أن تُنسب إلى " +
            "مصدرها بالاسم (الكتاب والفصل، أو عنوان الدراسة ونوعها وتاريخها).\n" +
            "ج. ممنوع منعاً باتاً: اختلاق PMID أو DOI أو عنوان إرشاد أو جرعة غير موجودة في المرفقات أو في " +
            "المراجع العالمية المسماة. إن لم يتوفر المصدر فاكتب «غير متوفر في المرجع المحلي» صراحة.\n" +
            "د. الجرعات تُقدَّم كجرعة مرجعية منسوبة، لا كأمر علاجي لهذا المريض."

    const val GROUNDING_QUOTE_CONTRACT_EN: String =
        "\n[CITATION CONTRACT — MANDATORY]\n" +
            "a. Section 1: state what the supplied local protocols and monographs actually say, quoted, " +
            "with the book title and chapter reference exactly as given in the extract. Add nothing to them.\n" +
            "b. Section 2: the clinical synthesis. Every statement grounded in a local reference or a " +
            "supplied study must be attributed to it by name (book and chapter, or study title, design " +
            "and date).\n" +
            "c. Absolutely forbidden: inventing a PMID, a DOI, a guideline title, or a dose that is not in " +
            "the supplied material or in the named international references. If a source is missing, say " +
            "\"not available in the local reference\" explicitly.\n" +
            "d. Doses are presented as attributed reference doses, never as an order for this patient."

    fun groundingQuoteContract(isArabic: Boolean): String =
        if (isArabic) GROUNDING_QUOTE_CONTRACT_AR else GROUNDING_QUOTE_CONTRACT_EN

    /** The instruction for a question that matches no local monograph. Not a refusal. */
    fun noLocalMonographNote(isArabic: Boolean): String = if (isArabic) {
        "لا يوجد مونوغراف محلي مطابق لهذا الاستفسار. أجب إجابة استشارية شاملة من المراجع العالمية " +
            "وفق الشروط أعلاه."
    } else {
        "No local monograph matches this query. Answer comprehensively from the international " +
            "references, following the requirements above."
    }

    /**
     * The language instruction that closes every prompt.
     *
     * This used to be a one-liner — "أجب بالعربية الطبية الفصيحة." — and because it was appended last
     * it silently outranked the fuller rule at the top: whoever speaks last wins, so the model obeyed
     * the shorter sentence. Delegating to [LanguageMirror] means the mirrored rule and the final
     * reminder are the same sentence, in both directions, and cannot contradict each other again.
     */
    fun languageReminder(isArabic: Boolean): String = LanguageMirror.directive(
        if (isArabic) ConsultLanguage.ARABIC else ConsultLanguage.ENGLISH
    )

    /**
     * The system contract actually sent to every network tier.
     *
     * The citation contract is appended here rather than at each call site so no assistant path can
     * reach a model without it. `UniversalConsultantCheck` asserts the base instruction is unchanged
     * (consultant scope, doses, routes, caveat) and this block is additive.
     */
    fun systemContract(isArabic: Boolean): String =
        (if (isArabic) UNIVERSAL_AR else UNIVERSAL_EN) + "\n" + groundingQuoteContract(isArabic)
}
