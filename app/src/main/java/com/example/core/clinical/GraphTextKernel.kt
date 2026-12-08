package com.example.core.clinical

import java.util.Locale

/**
 * Deterministic, allocation-light text kernel for the clinical knowledge graph.
 *
 * Everything here is pure Kotlin (no dependency beyond the standard library) because the graph and
 * benchmark runtimes must stay available on [kotlinx.coroutines.Dispatchers.Default] offline.
 *
 * Design notes:
 *  - [normalize] lower-cases, folds Arabic diacritics and strips punctuation once per field; the
 *    result is cached by the caller, never recomputed per candidate.
 *  - [boundedLevenshtein] aborts as soon as the distance exceeds [maxDistance], so a typo-tolerant
 *    compare over ~60 candidate keys × ~8 aliases stays in the microsecond range.
 *  - [similarity] is expressed 0..1 so weighted field scores can be summed predictably.
 */
internal object GraphTextKernel {

    /** Tokens that carry no discriminative power on their own. */
    val STOP_TOKENS: Set<String> = setOf(
        "the", "and", "for", "with", "of", "disease", "infection", "positive", "acute",
        "severe", "massive", "status", "chronic", "complete", "symptomatic", "critical",
        "syndrome", "crisis", "shock", "mild", "major", "primary", "secondary", "attack",
        "arrest", "failure", "risk", "score", "pathway"
    )

    private val DIACRITICS = Regex("[\\u064B-\\u065F\\u0670\\u06D6-\\u06ED\\u0640]")
    private val NON_WORD = Regex("[^a-z0-9\\u0600-\\u06FF ]")
    private val SPACES = Regex("\\s+")

    fun normalize(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        var text = raw.lowercase(Locale.ROOT)
            .replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا')
            .replace('ى', 'ي').replace('ة', 'ه').replace('_', ' ')
        text = DIACRITICS.replace(text, "")
        text = NON_WORD.replace(text, " ")
        return SPACES.replace(text, " ").trim()
    }

    /** Tokens worth comparing (length >= 4 and not a stop token). */
    fun contentTokens(normalized: String): List<String> =
        normalized.split(' ').filter { it.length >= 4 && it !in STOP_TOKENS }

    fun boundedLevenshtein(a: String, b: String, maxDistance: Int): Int {
        if (a == b) return 0
        val la = a.length
        val lb = b.length
        if (la == 0) return lb
        if (lb == 0) return la
        if (kotlin.math.abs(la - lb) > maxDistance) return maxDistance + 1

        var previous = IntArray(lb + 1) { it }
        var current = IntArray(lb + 1)
        for (i in 1..la) {
            current[0] = i
            var rowMin = current[0]
            val charA = a[i - 1]
            for (j in 1..lb) {
                val cost = if (charA == b[j - 1]) 0 else 1
                var value = previous[j] + 1
                val insertion = current[j - 1] + 1
                if (insertion < value) value = insertion
                val substitution = previous[j - 1] + cost
                if (substitution < value) value = substitution
                current[j] = value
                if (value < rowMin) rowMin = value
            }
            if (rowMin > maxDistance) return maxDistance + 1
            val swap = previous
            previous = current
            current = swap
        }
        return previous[lb]
    }

    /**
     * Typo tolerance proportional to key length:
     *  - 4..5 chars → 0 typos (too short, a single edit would collide with another word)
     *  - 6..9 chars → 1 typo
     *  - 10+ chars  → 2 typos
     */
    fun toleranceFor(key: String): Int = when {
        key.length >= 10 -> 2
        key.length >= 6 -> 1
        else -> 0
    }

    /** 0..1 similarity between a key and a candidate window. */
    fun similarity(key: String, candidate: String): Double {
        if (key == candidate) return 1.0
        if (key.isEmpty() || candidate.isEmpty()) return 0.0
        val longest = maxOf(key.length, candidate.length)
        val tol = toleranceFor(key)
        if (tol == 0) return 0.0
        val distance = boundedLevenshtein(key, candidate, tol)
        if (distance > tol) return 0.0
        return 1.0 - distance.toDouble() / longest
    }

    /**
     * Best similarity of [key] (1..n words) inside an already-normalized [text].
     * Exact phrase hits score 1.0 + a small length bonus so longer, more specific phrases win.
     */
    fun scoreKeyInText(key: String, text: String): Double {
        if (key.isEmpty() || text.isEmpty()) return 0.0
        if (text == key) return 1.5
        if (text.length > key.length && text.contains(" $key ")) {
            return 1.0 + key.length * 0.01
        }
        if (key.length < 4) return 0.0
        val keyWords = key.split(' ')
        val words = text.split(' ')
        var best = 0.0
        val minWindow = (keyWords.size - 1).coerceAtLeast(1)
        val maxWindow = keyWords.size + 1
        for (window in minWindow..maxWindow) {
            if (window > words.size) continue
            val limit = words.size - window
            for (start in 0..limit) {
                val candidate = if (window == 1) words[start] else words.subList(start, start + window).joinToString(" ")
                if (kotlin.math.abs(candidate.length - key.length) > maxOf(2, (key.length * 0.35).toInt())) continue
                val similarity = similarity(key, candidate)
                if (similarity > best) best = similarity
            }
        }
        return best
    }
}
