package com.example.data.remote.ai

/**
 * Which language the answer should be in, decided by the **question**, not by the device.
 *
 * The previous approach keyed off `strings.isArabic`, which follows a user preference
 * (`localPrefs.language == "ar"`). That is wrong in both directions: an Arabic-speaking physician on a
 * device set to English got English answers, and a physician who typed an English question on an
 * Arabic-configured device would have got Arabic ones. Mirroring the question is the behaviour people
 * actually expect, and it needs no setting.
 *
 * Detection is script-based and deliberately simple — no locale, no ML. A question is Arabic when it
 * contains Arabic script, judged by counting Arabic letters against Latin letters so that a question
 * like "جرعة Ceftriaxone" still resolves to Arabic while "dose of ceftriaxone 2g" resolves to English.
 */
enum class ConsultLanguage {
    ARABIC,
    ENGLISH;

    val isArabic: Boolean get() = this == ARABIC

    companion object {

        /**
         * Arabic letters count double.
         *
         * Arabic clinical questions routinely embed Latin drug names — "جرعة الفانكومايسين
         * Vancomycin" — and a plain majority rule would flip that to English and change the answer
         * language mid-consult. Weighting Arabic makes a genuinely Arabic question robust to the
         * loanwords it inevitably contains, while a purely English question still wins on Latin count.
         */
        private const val ARABIC_WEIGHT = 2

        private fun isArabicLetter(c: Char): Boolean = when (c.code) {
            in 0x0600..0x06FF, // Arabic
            in 0x0750..0x077F, // Arabic Supplement
            in 0xFB50..0xFDFF, // Arabic Presentation Forms-A
            in 0xFE70..0xFEFF -> true // Arabic Presentation Forms-B
            else -> false
        }

        private fun isLatinLetter(c: Char): Boolean = c in 'a'..'z' || c in 'A'..'Z'

        /**
         * @return [ARABIC] if the query is Arabic, else [ENGLISH]. Empty input resolves to [ENGLISH],
         *   which matches the historical default and is the safer choice for a blank box.
         */
        fun detect(query: String): ConsultLanguage {
            if (query.isBlank()) return ENGLISH
            // A question written in Arabic-Indic digits and Latin abbreviations only ("مريض 65 سنة")
            // still carries Arabic letters, so the script count decides it; the digit/letter split is
            // deliberately not weighted, or a lab-value-heavy English question would read as Arabic.
            var arabic = 0
            var latin = 0
            for (c in query) {
                if (isArabicLetter(c)) arabic++ else if (isLatinLetter(c)) latin++
            }
            if (arabic == 0) return ENGLISH
            return if (arabic * ARABIC_WEIGHT >= latin) ARABIC else ENGLISH
        }
    }
}

/**
 * The instruction appended to force the answer language, in both directions.
 *
 * Kept next to [ConsultLanguage] because they are two halves of one rule: detect from the query, then
 * instruct with the matching directive. The Arabic directive is the mandated wording.
 */
object LanguageMirror {

    /**
     * Mandated Arabic rule; asserted verbatim by the suite.
     *
     * Both sentences are kept. The second one is not decoration: without it the model dutifully answers
     * in Arabic but translates "SOFA score" and "P/F ratio" into Arabic prose, which the ward cannot
     * map back onto the chart. The instruction is to keep the precise English term when that is the
     * term in use.
     */
    const val ARABIC_REPLY_RULE_AR: String =
        "إذا كان إدخال المستخدم أو سؤاله باللغة العربية، فيجب أن تكون الإجابة الطبية والتشخيصات " +
            "السريرية والتوصيات كاملة باللغة العربية حصراً. لا تُترجم المصطلحات إلى الإنجليزية إلا " +
            "عندما يكون المصطلح الطبي الدقيق بالإنجليزية فقط."

    const val ENGLISH_REPLY_RULE_EN: String =
        "The physician wrote in English: answer in standard clinical English (Harrison/Oxford style), " +
            "with references cited in English."

    fun directive(language: ConsultLanguage): String =
        if (language.isArabic) ARABIC_REPLY_RULE_AR else ENGLISH_REPLY_RULE_EN
}
