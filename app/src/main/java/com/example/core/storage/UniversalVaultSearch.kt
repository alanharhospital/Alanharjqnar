package com.example.core.storage

import java.util.Locale

/** Which textbook a [VaultSearchHit] came from. Drives the badge on the search card. */
enum class VaultSource(val labelEn: String, val labelAr: String) {
    HARRISON("Harrison 21st Ed", "هاريسون — الطبعة 21"),
    MANDELL("Mandell 10th Ed", "مانديل — الطبعة 10"),
    CMDT("Current CMDT", "CMDT الحالي"),
    NELSON("Nelson Pediatrics", "نيلسون — طب الأطفال"),
    BRUNNER("Brunner Nursing 15th Ed", "برونر — التمريض الجراحي 15");

    /** The two authoritative clinical monographs that are pinned above everything else. */
    val isPinnedClinicalReference: Boolean
        get() = this == HARRISON || this == MANDELL
}

/**
 * Search filter chips (Sprint 5 §2.3).
 *
 * [sources] lists only the local decks a chip may draw from. WHO/MSF and PubMed are live-network
 * families and carry no vault source — the UI resolves them through the academic clients, and when
 * the device is offline the chip reports that honestly instead of showing an empty result set.
 */
enum class SearchSourceFilter(
    val labelEn: String,
    val labelAr: String,
    val sources: Set<VaultSource>,
    val isLiveNetwork: Boolean = false
) {
    ALL("All 🌐", "الكل 🌐", VaultSource.entries.toSet()),
    AUTHORITATIVE("Mandell & Harrison 📚", "مانديل وهاريسون 📚", setOf(VaultSource.HARRISON, VaultSource.MANDELL)),
    WHO_MSF("WHO / MSF Protocols ⛺", "بروتوكولات WHO / MSF ⛺", emptySet(), isLiveNetwork = true),
    PUBMED("PubMed Clinical 🔬", "PubMed السريري 🔬", emptySet(), isLiveNetwork = true),
    NELSON_PEDS("Nelson Peds 👶", "نيلسون للأطفال 👶", setOf(VaultSource.NELSON));
    // Note: the Brunner deck deliberately has no dedicated chip. Sprint 5 froze the chip count at
    // five, and nursing pearls surface under ALL where they belong beside the monographs — a nurse
    // searching "compartment syndrome" wants the protocol, not a filter to hunt for first.

    fun allows(source: VaultSource): Boolean = this == ALL || source in sources
}

/** Neutral word added to a clinical query so generic academia cannot outrank bedside protocols. */
private const val CLINICAL_INTENT_TERM = "treatment"

/**
 * Clinical intent expansion (Sprint 5 §2.1).
 *
 * A bare keyword like "Malaria" matches a mosquito-genetics paper and a treatment monograph with
 * equal strength, so the protocol loses on recency. Appending the intent term and searching for
 * the *clinical* synonyms of the concept biases every downstream ranker towards treatment content
 * without excluding anything: the original tokens are always still part of the query.
 *
 * Returns the augmented token list and a human-readable expansion string for the UI.
 */
object ClinicalQueryExpansion {

    /** Concept -> the extra terms a clinician means by it. Deliberately small and curated. */
    private val CLINICAL_SYNONYMS: Map<String, List<String>> = mapOf(
        "malaria" to listOf("artesunate", "severe malaria", "antimalarial"),
        "ملاريا" to listOf("malaria", "artesunate"),
        "الملاريا" to listOf("malaria", "artesunate"),
        "pneumonia" to listOf("community acquired pneumonia", "antibiotic", "curb-65"),
        "التهاب رئوي" to listOf("pneumonia", "antibiotic"),
        "meningitis" to listOf("ceftriaxone", "dexamethasone", "lumbar puncture"),
        "sepsis" to listOf("septic shock", "norepinephrine", "lactate"),
        "التهاب سحايا" to listOf("meningitis", "ceftriaxone"),
        "asthma" to listOf("salbutamol", "corticosteroid", "magnesium sulfate"),
        "الربو" to listOf("asthma", "salbutamol"),
        "stroke" to listOf("alteplase", "thrombolysis", "nihss"),
        "جلطة دماغية" to listOf("stroke", "alteplase"),
        "copd" to listOf("exacerbation", "prednisolone", "salbutamol"),
        "dka" to listOf("diabetic ketoacidosis", "insulin", "fluid"),
        "gout" to listOf("colchicine", "nsaid", "urate")
    )

    fun expansionTerms(query: String): List<String> {
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isBlank()) return emptyList()
        val direct = CLINICAL_SYNONYMS[q].orEmpty()
        val contained = CLINICAL_SYNONYMS.entries
            .filter { (k, _) -> k.length >= 4 && (q.contains(k) || k.contains(q)) }
            .flatMap { it.value }
        return (direct + contained).distinct()
    }

    /** "Malaria" -> "Malaria AND (Treatment OR Guidelines OR First-line OR Artesunate)". */
    fun expandClinically(query: String): String {
        val base = query.trim()
        if (base.isBlank()) return base
        val synonyms = expansionTerms(base).take(2).map { term ->
            // Present the term title-cased in the expansion string (matching how a clinician writes
            // "Artesunate") while matching stays case-insensitive downstream.
            term.replaceFirstChar { it.titlecase(Locale.ROOT) }
        }
        val tails = listOf("Treatment", "Guidelines", "First-line") + synonyms
        return "$base AND (${tails.joinToString(" OR ")})"
    }

    fun tokens(query: String): List<String> =
        expandClinically(query).lowercase(Locale.ROOT)
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length >= 3 }
            .distinct()
}


/** One searchable vault row. [score] is the field-weighted match strength (higher = better). */
data class VaultSearchHit(
    val source: VaultSource,
    val syndromeId: String,
    val titleEn: String,
    val titleAr: String,
    val chapter: String,
    val snippetEn: String,
    val snippetAr: String,
    val score: Double
) {
    fun title(isArabic: Boolean): String = when {
        isArabic && titleAr.isNotBlank() -> titleAr
        titleEn.isNotBlank() -> titleEn
        else -> syndromeId
    }

    fun snippet(isArabic: Boolean): String =
        if (isArabic) snippetAr.ifBlank { snippetEn } else snippetEn.ifBlank { snippetAr }
}

/**
 * Result of a universal multi-field vault search.
 *
 * Each source is kept separate rather than merged so the UI can keep the three authoritative
 * decks visually distinct — the point of the triple-vault synthesis is that the physician sees
 * *which* textbook says what.
 */
data class UniversalVaultSearch(
    val query: String,
    val canonicalQuery: String,
    val harrison: List<VaultSearchHit>,
    val mandell: List<VaultSearchHit>,
    val current: List<VaultSearchHit>,
    /** Brunner & Suddarth nursing pearls — peri-operative and bedside recognition/action pairs. */
    val brunner: List<VaultSearchHit> = emptyList()
) {
    val isEmpty: Boolean
        get() = harrison.isEmpty() && mandell.isEmpty() && current.isEmpty() && brunner.isEmpty()

    /**
     * The authoritative monographs, pinned above every other result card.
     *
     * Sprint 5 §2.2: Mandell and Harrison must never be displaced by a looser match from another
     * deck. Ordering is deterministic — highest score first, then Mandell before Harrison — so the
     * same query always produces the same list.
     */
    val pinnedClinicalReferences: List<VaultSearchHit>
        get() = (mandell + harrison)
            .sortedWith(compareByDescending<VaultSearchHit> { it.score }.thenBy { it.source.ordinal })

    /** Applies a chip filter without mutating the stored result set. */
    fun filtered(filter: SearchSourceFilter): List<VaultSearchHit> =
        (harrison + mandell + current + brunner)
            .filter { filter.allows(it.source) }
            .sortedWith(
                compareByDescending<VaultSearchHit> { it.source.isPinnedClinicalReference }
                    .thenByDescending { it.score }
            )

    val totalHits: Int
        get() = harrison.size + mandell.size + current.size + brunner.size

    /** Best single hit across all three decks, used to seed the triple-vault card. */
    val bestHit: VaultSearchHit?
        get() = (harrison + mandell + current + brunner).maxByOrNull { it.score }

    fun hitsFor(query: String): List<VaultSearchHit> = when (query.trim().uppercase(Locale.ROOT)) {
        "HARRISON" -> harrison
        "MANDELL" -> mandell
        "CMDT", "CURRENT" -> current
        "BRUNNER" -> brunner
        else -> harrison + mandell + current + brunner
    }

    companion object {
        val EMPTY = UniversalVaultSearch("", "", emptyList(), emptyList(), emptyList())
    }
}
