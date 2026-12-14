package com.example.domain.capsule

/**
 * The diseases the weekly bot publishes, with the words a clinician actually types.
 *
 * The key list must match `scripts/autonomous_capsules_sync.py` (`WHO_TARGETS`); the verification
 * suite compares the two so a disease added on one side cannot become a capsule nobody can reach.
 * [detect] exists so the section can pick the capsule for the question the clinician just asked,
 * instead of making them find the same disease twice.
 */
object ClinicalCapsuleCatalog {

    data class Entry(
        val key: String,
        val labelEn: String,
        val labelAr: String,
        val aliases: List<String>
    )

    val entries: List<Entry> = listOf(
        Entry(
            key = "hypertension",
            labelEn = "Hypertension",
            labelAr = "ارتفاع ضغط الدم",
            aliases = listOf("hypertension", "high blood pressure", "blood pressure", "ضغط الدم", "ارتفاع الضغط", "الضغط")
        ),
        Entry(
            key = "diabetes",
            labelEn = "Diabetes",
            labelAr = "الداء السكري",
            aliases = listOf("diabetes", "diabetic", "hyperglyc", "السكري", "سكري", "الغائطي")
        ),
        Entry(
            key = "asthma",
            labelEn = "Asthma",
            labelAr = "الربو",
            aliases = listOf("asthma", "asthmatic", "wheez", "الربو", "ربو", "الأزمة الربوية")
        ),
        Entry(
            key = "pneumonia",
            labelEn = "Pneumonia",
            labelAr = "الالتهاب الرئوي",
            aliases = listOf("pneumonia", "الالتهاب الرئوي", "التهاب رئوي", "ذات الرئة")
        ),
        Entry(
            key = "tuberculosis",
            labelEn = "Tuberculosis",
            labelAr = "السل",
            aliases = listOf("tuberculosis", "tb", "mycobacterium", "السل", "سل", "الدرن")
        ),
        Entry(
            key = "malaria",
            labelEn = "Malaria",
            labelAr = "الملاريا",
            aliases = listOf("malaria", "plasmodium", "الملاريا", "ملاريا", "البرداء")
        ),
        Entry(
            key = "cholera",
            labelEn = "Cholera",
            labelAr = "الكوليرا",
            aliases = listOf("cholera", "vibrio", "الكوليرا", "كوليرا", "الإسهال المائي الحاد")
        )
    )

    val keys: List<String> = entries.map { it.key }

    fun entry(key: String): Entry? = entries.firstOrNull { it.key == key }

    fun label(key: String, isArabic: Boolean): String {
        val entry = entry(key) ?: return key
        return if (isArabic) entry.labelAr else entry.labelEn
    }

    /**
     * Best guess at the disease a free-text question is about, or `null`.
     *
     * Deliberately conservative: a wrong guess shows a clinician another disease's dosing table,
     * which is worse than showing none. Latin aliases shorter than four characters ("tb") must match
     * a whole word, and Arabic is matched after removing diacritics and tatweel so "السُّلّ" still fits.
     */
    fun detect(text: String): String? {
        if (text.isBlank()) return null
        val haystack = normalise(text)
        var best: Pair<String, Int>? = null

        for (entry in entries) {
            for (alias in entry.aliases) {
                val needle = normalise(alias)
                if (needle.isEmpty()) continue
                val hit = if (needle.length < 4 && needle.all { it.isLetter() && it.code < 128 }) {
                    Regex("(^|[^a-z0-9])${Regex.escape(needle)}([^a-z0-9]|$)").containsMatchIn(haystack)
                } else {
                    haystack.contains(needle)
                }
                if (hit && (best == null || needle.length > best!!.second)) {
                    best = entry.key to needle.length
                }
            }
        }
        return best?.first
    }

    /** Lowercase, strip Arabic diacritics/tatweel, and unify alef/ya/ta-marbuta variants. */
    private fun normalise(text: String): String {
        val out = StringBuilder(text.length)
        for (raw in text.lowercase()) {
            when (raw) {
                '\u064B', '\u064C', '\u064D', '\u064E', '\u064F', '\u0650', '\u0651', '\u0652', '\u0653', '\u0654', '\u0655', '\u0640' -> Unit
                '\u0622', '\u0623', '\u0625' -> out.append('\u0627') // آ أ إ → ا
                '\u0649' -> out.append('\u064A')                     // ى → ي
                '\u0629' -> out.append('\u0647')                     // ة → ه
                else -> out.append(raw)
            }
        }
        return out.toString()
    }
}
