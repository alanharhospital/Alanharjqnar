package com.example.core.search

import kotlin.math.abs
import kotlin.math.min

/**
 * Pure Kotlin Search Accelerator providing:
 * 1. Arabic light-stemming & diacritic normalization (`أ, إ, آ -> ا`, `ة -> ه`, `ى -> ي`, tashkeel stripping, `ال` prefix stemming).
 * 2. In-memory Prefix Trie (`MedicalPrefixTrie`) for instant prefix lookups and auto-completion.
 * 3. Bounded Levenshtein Distance (`maxEdits = 2`) for typo-tolerant clinical and respiratory search.
 */
object MedicalSearchAccelerator {

    private val ARABIC_DIACRITICS_REGEX = Regex("[\\u064B-\\u065F\\u0670\\u06D6-\\u06ED\\u0640]")
    private val TOKEN_SPLIT_REGEX = Regex("[^a-zA-Z0-9\\u0600-\\u06FF]+")

    /**
     * Normalizes Arabic and Latin clinical text:
     * - Strips Arabic diacritics (tashkeel) and tatweel.
     * - Unifies `أ, إ, آ, ٱ` -> `ا`
     * - Unifies `ة` -> `ه`
     * - Unifies `ى` -> `ي`
     * - Unifies `ؤ` -> `و` and `ئ` -> `ي`
     * - Lowercases Latin characters.
     */
    fun normalizeClinicalText(input: String): String {
        if (input.isBlank()) return ""
        val withoutDiacritics = ARABIC_DIACRITICS_REGEX.replace(input, "")
        val sb = StringBuilder(withoutDiacritics.length)
        for (ch in withoutDiacritics) {
            val mapped = when (ch) {
                'أ', 'إ', 'آ', 'ٱ' -> 'ا'
                'ة' -> 'ه'
                'ى' -> 'ي'
                'ؤ' -> 'و'
                'ئ' -> 'ي'
                else -> ch.lowercaseChar()
            }
            sb.append(mapped)
        }
        return sb.toString().trim()
    }

    /**
     * Applies Arabic light-stemming to a single normalized token:
     * - Strips definite article `ال` (and common prefixes `وال`, `بال`, `كال`, `فال`) when the remaining stem is >= 2 chars.
     * - Strips common plural/feminine suffixes (`ات`, `ون`, `ين`, `يه`) when remaining stem is >= 3 chars.
     */
    fun lightStemArabicToken(rawToken: String): String {
        var token = normalizeClinicalText(rawToken)
        if (token.length < 3) return token

        when {
            (token.startsWith("وال") || token.startsWith("بال") || token.startsWith("كال") || token.startsWith("فال")) && token.length >= 5 -> {
                token = token.substring(3)
            }
            token.startsWith("ال") && token.length >= 4 -> {
                token = token.substring(2)
            }
        }

        when {
            (token.endsWith("ات") || token.endsWith("ون") || token.endsWith("ين") || token.endsWith("يه")) && token.length >= 5 -> {
                token = token.substring(0, token.length - 2)
            }
        }
        return token
    }

    /**
     * Tokenizes input text into normalized + light-stemmed tokens.
     */
    fun tokenizeNormalized(text: String, includeLightStems: Boolean = true): List<String> {
        if (text.isBlank()) return emptyList()
        val normalized = normalizeClinicalText(text)
        val rawTokens = normalized.split(TOKEN_SPLIT_REGEX).filter { it.length >= 2 }
        if (!includeLightStems) return rawTokens
        val result = LinkedHashSet<String>(rawTokens.size * 2)
        for (tok in rawTokens) {
            result.add(tok)
            val stemmed = lightStemArabicToken(tok)
            if (stemmed.length >= 2) {
                result.add(stemmed)
            }
        }
        return result.toList()
    }

    /**
     * Computes Levenshtein edit distance bounded by [maxEdits] (default = 2).
     * Returns a value > [maxEdits] (`maxEdits + 1`) immediately if the edit distance exceeds [maxEdits].
     */
    fun levenshteinDistance(source: String, target: String, maxEdits: Int = 2): Int {
        val s = normalizeClinicalText(source)
        val t = normalizeClinicalText(target)
        if (s == t) return 0
        val n = s.length
        val m = t.length
        if (abs(n - m) > maxEdits) return maxEdits + 1
        if (n == 0) return if (m <= maxEdits) m else maxEdits + 1
        if (m == 0) return if (n <= maxEdits) n else maxEdits + 1

        var prevRow = IntArray(m + 1) { it }
        var currRow = IntArray(m + 1)

        for (i in 1..n) {
            currRow[0] = i
            var rowMin = currRow[0]
            val sChar = s[i - 1]
            for (j in 1..m) {
                val cost = if (sChar == t[j - 1]) 0 else 1
                val deletion = prevRow[j] + 1
                val insertion = currRow[j - 1] + 1
                val substitution = prevRow[j - 1] + cost
                val cell = min(min(deletion, insertion), substitution)
                currRow[j] = cell
                if (cell < rowMin) rowMin = cell
            }
            if (rowMin > maxEdits) return maxEdits + 1
            val tmp = prevRow
            prevRow = currRow
            currRow = tmp
        }
        return if (prevRow[m] <= maxEdits) prevRow[m] else maxEdits + 1
    }

    /**
     * Checks whether [queryToken] matches [candidateToken] using:
     * 1. Exact normalized or Arabic light-stemmed match.
     * 2. Prefix match (when queryToken.length >= 3).
     * 3. Bounded Levenshtein Distance <= [maxEdits] (maxEdits = 1 for 4-char tokens, maxEdits = 2 for >= 5-char tokens).
     */
    fun isTypoTolerantMatch(
        queryToken: String,
        candidateToken: String,
        maxEdits: Int = 2
    ): Boolean {
        val qNorm = normalizeClinicalText(queryToken)
        val cNorm = normalizeClinicalText(candidateToken)
        if (qNorm.isEmpty() || cNorm.isEmpty()) return false
        if (qNorm == cNorm) return true

        val qStem = lightStemArabicToken(qNorm)
        val cStem = lightStemArabicToken(cNorm)
        if (qStem == cStem && qStem.length >= 2) return true

        if (qNorm.length >= 3 && (cNorm.startsWith(qNorm) || cStem.startsWith(qStem))) {
            return true
        }

        val effectiveMaxEdits = when {
            min(qStem.length, cStem.length) < 4 -> 0
            min(qStem.length, cStem.length) == 4 -> min(1, maxEdits)
            else -> maxEdits
        }
        if (effectiveMaxEdits <= 0) return false

        if (levenshteinDistance(qNorm, cNorm, effectiveMaxEdits) <= effectiveMaxEdits) return true
        if (qStem != qNorm || cStem != cNorm) {
            if (levenshteinDistance(qStem, cStem, effectiveMaxEdits) <= effectiveMaxEdits) return true
        }
        return false
    }

    /**
     * Scores a document against a user query combining exact phrase, prefix Trie match,
     * Arabic light-stemmed token match, and typo-tolerant Levenshtein match (maxEdits = 2).
     */
    fun scoreDocumentMatch(
        query: String,
        primaryFields: List<String>,
        secondaryFields: List<String> = emptyList(),
        maxEdits: Int = 2
    ): Double {
        val normQuery = normalizeClinicalText(query)
        if (normQuery.isBlank()) return 0.0
        val queryTokens = tokenizeNormalized(normQuery, includeLightStems = false)
        if (queryTokens.isEmpty()) return 0.0

        val normPrimary = primaryFields.map { normalizeClinicalText(it) }
        val normSecondary = secondaryFields.map { normalizeClinicalText(it) }
        val primaryTokens = primaryFields.flatMap { tokenizeNormalized(it, includeLightStems = true) }.toSet()
        val secondaryTokens = secondaryFields.flatMap { tokenizeNormalized(it, includeLightStems = true) }.toSet()

        var score = 0.0

        // Exact phrase bonus
        if (normPrimary.any { it.contains(normQuery) }) {
            score += 18.0
        } else if (normSecondary.any { it.contains(normQuery) }) {
            score += 9.0
        }

        for (qTok in queryTokens) {
            val qStem = lightStemArabicToken(qTok)
            when {
                qTok in primaryTokens || qStem in primaryTokens -> {
                    score += 8.0
                }
                primaryTokens.any { it.startsWith(qTok) || (qStem.length >= 3 && it.startsWith(qStem)) } -> {
                    score += 6.0
                }
                primaryTokens.any { isTypoTolerantMatch(qTok, it, maxEdits) } -> {
                    score += 4.5
                }
                qTok in secondaryTokens || qStem in secondaryTokens -> {
                    score += 3.5
                }
                secondaryTokens.any { it.startsWith(qTok) || (qStem.length >= 3 && it.startsWith(qStem)) } -> {
                    score += 2.5
                }
                secondaryTokens.any { isTypoTolerantMatch(qTok, it, maxEdits) } -> {
                    score += 1.8
                }
            }
        }

        return score
    }
}

/**
 * Pure Kotlin in-memory Prefix Trie for fast medical term prefix lookup,
 * Arabic light-stemmed indexing, and Levenshtein fuzzy candidate retrieval.
 */
class MedicalPrefixTrie {

    private class TrieNode {
        val children = HashMap<Char, TrieNode>(4)
        var isTerminal: Boolean = false
        val canonicalTerms = LinkedHashSet<String>(2)
        val payloadIds = LinkedHashSet<String>(2)
    }

    private val root = TrieNode()
    private val indexedVocabulary = LinkedHashMap<String, MutableSet<String>>()

    /**
     * Inserts [term] (and its Arabic light-stemmed tokens) into the Trie, associating optional [payloadId].
     */
    fun insert(term: String, payloadId: String = term) {
        val clean = term.trim()
        if (clean.isEmpty()) return
        val normalizedFull = MedicalSearchAccelerator.normalizeClinicalText(clean)
        if (normalizedFull.isEmpty()) return

        insertNormalizedKey(normalizedFull, clean, payloadId)

        val tokens = MedicalSearchAccelerator.tokenizeNormalized(clean, includeLightStems = true)
        for (token in tokens) {
            insertNormalizedKey(token, clean, payloadId)
            indexedVocabulary.getOrPut(token) { LinkedHashSet() }.add(payloadId)
        }
    }

    private fun insertNormalizedKey(key: String, canonicalTerm: String, payloadId: String) {
        var current = root
        for (ch in key) {
            current = current.children.getOrPut(ch) { TrieNode() }
        }
        current.isTerminal = true
        current.canonicalTerms.add(canonicalTerm)
        current.payloadIds.add(payloadId)
    }

    /**
     * Returns canonical terms matching [prefix] (after Arabic/Latin normalization and light-stemming).
     */
    fun searchPrefix(prefix: String, limit: Int = 15): List<String> {
        val normPrefix = MedicalSearchAccelerator.normalizeClinicalText(prefix)
        if (normPrefix.isEmpty()) return emptyList()

        val results = LinkedHashSet<String>()
        collectFromPrefixNode(normPrefix, results, limit)
        if (results.size < limit) {
            val stemmedPrefix = MedicalSearchAccelerator.lightStemArabicToken(normPrefix)
            if (stemmedPrefix != normPrefix && stemmedPrefix.isNotEmpty()) {
                collectFromPrefixNode(stemmedPrefix, results, limit)
            }
        }
        return results.take(limit)
    }

    /**
     * Returns payload IDs matching [query] via prefix Trie lookup OR typo-tolerant Levenshtein distance <= [maxEdits].
     */
    fun searchPayloadIdsWithTypoTolerance(
        query: String,
        maxEdits: Int = 2,
        limit: Int = 100
    ): Set<String> {
        val norm = MedicalSearchAccelerator.normalizeClinicalText(query)
        if (norm.isEmpty()) return emptySet()

        val matchedIds = LinkedHashSet<String>()
        val queryTokens = MedicalSearchAccelerator.tokenizeNormalized(norm, includeLightStems = true)

        // 1. Fast prefix Trie traversal
        for (tok in queryTokens) {
            val node = findNode(tok)
            if (node != null) {
                collectPayloadIdsDfs(node, matchedIds, limit)
            }
        }

        // 2. Typo-tolerant Levenshtein scan over indexed vocabulary tokens
        for (qTok in queryTokens) {
            if (qTok.length < 4) continue
            for ((vocabToken, ids) in indexedVocabulary) {
                if (MedicalSearchAccelerator.isTypoTolerantMatch(qTok, vocabToken, maxEdits)) {
                    for (id in ids) {
                        matchedIds.add(id)
                        if (matchedIds.size >= limit) break
                    }
                }
                if (matchedIds.size >= limit) break
            }
        }

        return matchedIds
    }

    private fun collectFromPrefixNode(prefix: String, out: MutableSet<String>, limit: Int) {
        val startNode = findNode(prefix) ?: return
        val queue = ArrayDeque<TrieNode>()
        queue.add(startNode)
        while (queue.isNotEmpty() && out.size < limit) {
            val node = queue.removeFirst()
            if (node.isTerminal) {
                for (term in node.canonicalTerms) {
                    out.add(term)
                    if (out.size >= limit) return
                }
            }
            for (child in node.children.values) {
                queue.add(child)
            }
        }
    }

    private fun collectPayloadIdsDfs(node: TrieNode, out: MutableSet<String>, limit: Int) {
        if (out.size >= limit) return
        if (node.isTerminal) {
            for (id in node.payloadIds) {
                out.add(id)
                if (out.size >= limit) return
            }
        }
        for (child in node.children.values) {
            collectPayloadIdsDfs(child, out, limit)
            if (out.size >= limit) return
        }
    }

    private fun findNode(prefix: String): TrieNode? {
        var current = root
        for (ch in prefix) {
            current = current.children[ch] ?: return null
        }
        return current
    }
}
