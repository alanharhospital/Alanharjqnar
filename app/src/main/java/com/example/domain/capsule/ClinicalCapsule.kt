package com.example.domain.capsule

/**
 * The hospital's four-quadrant clinical capsule, as produced by `scripts/autonomous_capsules_sync.py`
 * and served at `GET /capsules/{disease_key}`.
 *
 * Four rules shape this model, and each exists because of a specific way clinical text goes wrong:
 *
 * 1. **Unreviewed is the default.** [CapsuleReview.isApproved] is true only for the literal status
 *    `CLINICIAN_APPROVED`. A missing, blank or unknown status reads as *not approved* — fail closed,
 *    because "the field was empty" must never render as "a doctor checked this".
 * 2. **An empty quadrant is information, not an error.** The bot publishes no dosing rows when the
 *    source states none. That is a deliberate refusal, and the UI must show it as such rather than
 *    as a loading failure.
 * 3. **Every dosing row and warning keeps its verbatim quote.** The quote is what the bot verified
 *    against the WHO page; keeping it in the model is what lets the reader check the claim.
 * 4. **Nothing here is invented to fill a gap.** A missing heading yields an empty string or an
 *    empty list, never synthetic text.
 */
data class ClinicalCapsule(
    val schemaVersion: String,
    val key: String,
    val titleEn: String,
    val titleAr: String,
    val family: CapsuleFamily,
    val generatedAt: String,
    val monograph: CapsuleMonograph,
    val dosing: CapsuleDosing,
    val warnings: CapsuleWarnings,
    val references: List<CapsuleReference>,
    val provenance: CapsuleProvenance,
    val review: CapsuleReview
) {
    fun title(isArabic: Boolean): String =
        if (isArabic) titleAr.ifBlank { titleEn } else titleEn.ifBlank { titleAr }

    /** True when this capsule carries nothing a reader can use — the honest "empty" state. */
    val isEmpty: Boolean
        get() = monograph.definition.isBlank() &&
            monograph.diagnosis.isEmpty() &&
            monograph.managementOutline.isEmpty() &&
            dosing.items.isEmpty() &&
            warnings.items.isEmpty()
}

data class CapsuleMonograph(
    val definition: String,
    val burden: String,
    val diagnosis: List<String>,
    val managementOutline: List<String>,
    val keyPoints: List<String>
)

data class CapsuleDosing(
    val items: List<CapsuleDose>,
    /** The bot's own claim about dosing provenance. False means "no source stated a dose". */
    val sourced: Boolean,
    val note: String
) {
    /** Shown when the quadrant is empty so a reader is never left guessing why. */
    val emptyReason: String
        get() = note.ifBlank { "لا توجد جرعات منصوص عليها في المصدر المنسوخ." }
}

data class CapsuleDose(
    val drug: String,
    val indication: String,
    val adultDose: String,
    val paediatricDose: String,
    val route: String,
    val duration: String,
    /** Verbatim from the WHO page; the bot dropped the row if this could not be found. */
    val sourceQuote: String,
    val sourceUrl: String
)

data class CapsuleWarnings(val items: List<CapsuleWarning>, val note: String)

data class CapsuleWarning(
    val topic: String,
    val text: String,
    val severity: CapsuleSeverity,
    val sourceQuote: String,
    val sourceUrl: String
)

enum class CapsuleSeverity {
    CRITICAL,
    MAJOR,
    MINOR,
    UNKNOWN;

    companion object {
        fun fromWire(raw: String?): CapsuleSeverity = when (raw?.trim()?.lowercase()) {
            "critical" -> CRITICAL
            "major" -> MAJOR
            "minor" -> MINOR
            else -> UNKNOWN
        }
    }
}

data class CapsuleReference(
    val title: String,
    val url: String,
    val retrievedAt: String,
    val sha256: String,
    val kind: String
)

data class CapsuleProvenance(
    val promptVersion: String,
    val model: String,
    val sources: List<CapsuleSource>,
    val sourceFingerprint: String
)

data class CapsuleSource(val url: String, val characters: Int, val sha256: String)

data class CapsuleReview(
    val status: String,
    val approvedBy: String?,
    val approvedAt: String?,
    val hint: String
) {
    /**
     * Only an explicit `CLINICIAN_APPROVED` counts. Everything else — including `UNKNOWN`, an empty
     * string, or a status this app has never heard of — is treated as unreviewed.
     */
    val isApproved: Boolean get() = status.trim().uppercase() == STATUS_APPROVED

    val isAutomated: Boolean get() = status.trim().uppercase() == STATUS_AUTOMATED

    /**
     * True for the Worker's fallback document (PR-009): the store was empty or unreachable, so this is
     * navigation text with no doses and no sources — not a capsule anybody published.
     *
     * It has to be a first-class state rather than an "unapproved capsule", because the two call for
     * different behaviour: an unapproved capsule is still *data* and may be cached, whereas a
     * provisional one must never overwrite the seven-day cache with text that was never published.
     */
    val isProvisional: Boolean get() = status.trim().uppercase() == STATUS_PROVISIONAL

    companion object {
        const val STATUS_APPROVED = "CLINICIAN_APPROVED"
        const val STATUS_AUTOMATED = "AUTOMATED_UNREVIEWED"
        const val STATUS_PROVISIONAL = "PROVISIONAL_OFFLINE"
    }
}

/**
 * The family names mirror `ClinicalTopicFamily` exactly (see
 * `app/src/main/java/com/example/core/clinical/ClinicalTopicScopeGuard.kt`), so a capsule and the
 * scope guard can never disagree about what a disease is. `UNKNOWN` is the parse failure value, not
 * a category.
 */
enum class CapsuleFamily {
    CARDIAC,
    RESPIRATORY,
    INFECTIOUS,
    HEPATIC_GI,
    RENAL,
    ENDOCRINE_METABOLIC,
    NEUROLOGICAL,
    HEMATOLOGIC,
    CRITICAL_GENERIC,
    NURSING,
    UNKNOWN;

    companion object {
        fun fromWire(raw: String?): CapsuleFamily? {
            val name = raw?.trim()?.uppercase() ?: return null
            return entries.firstOrNull { it.name == name && it != UNKNOWN }
        }
    }
}

/** Result of parsing a capsule. A failure carries a reason the UI can translate, never an exception. */
sealed interface CapsuleParse {
    data class Success(val capsule: ClinicalCapsule, val notes: List<String> = emptyList()) : CapsuleParse
    data class Failure(val reason: CapsuleParseFailure, val detail: String = "") : CapsuleParse
}

enum class CapsuleParseFailure {
    /** Not JSON at all (an HTML challenge page, a proxy error body). */
    MALFORMED,

    /** Valid JSON, but not a capsule — a different schema version than this app understands. */
    UNSUPPORTED_SCHEMA,

    /** A capsule, but one without the minimum identity (key/title). */
    INCOMPLETE
}

/**
 * Tree → model. Kept separate from [CapsuleJson.parse] so the cache can hand over an already-parsed
 * tree without parsing the document twice.
 */
object ClinicalCapsuleCodec {

    /** The only schema this app can render. An unknown version is refused rather than guessed at. */
    const val SUPPORTED_SCHEMA = "alanhar.clinical_capsule/1"

    private const val MAX_ITEMS = 400

    fun parse(json: String): CapsuleParse {
        val tree = try {
            CapsuleJson.parse(json)
        } catch (error: CapsuleJson.Malformed) {
            return CapsuleParse.Failure(CapsuleParseFailure.MALFORMED, error.message ?: "invalid JSON")
        }
        return fromTree(tree)
    }

    fun fromTree(tree: Any?): CapsuleParse {
        val root = CapsuleJson.asObject(tree)
            ?: return CapsuleParse.Failure(CapsuleParseFailure.MALFORMED, "root is not an object")

        val schema = CapsuleJson.asString(root["schema_version"])?.trim().orEmpty()
        if (schema != SUPPORTED_SCHEMA) {
            return CapsuleParse.Failure(
                CapsuleParseFailure.UNSUPPORTED_SCHEMA,
                "schema_version='${schema.ifBlank { "<missing>" }}', expected '$SUPPORTED_SCHEMA'"
            )
        }

        val notes = ArrayList<String>(2)
        val key = CapsuleJson.asString(root["key"])?.trim().orEmpty()
        val title = CapsuleJson.asObject(root["title"]) ?: emptyMap()
        val titleEn = CapsuleJson.asString(title["en"])?.trim().orEmpty()
        val titleAr = CapsuleJson.asString(title["ar"])?.trim().orEmpty()
        if (key.isBlank() && titleEn.isBlank() && titleAr.isBlank()) {
            return CapsuleParse.Failure(CapsuleParseFailure.INCOMPLETE, "no key and no title")
        }

        val family = CapsuleFamily.fromWire(CapsuleJson.asString(root["family"]))
        if (family == null) notes.add("family '${CapsuleJson.asString(root["family"])}' is not a known ClinicalTopicFamily")

        val monograph = CapsuleJson.asObject(root["quadrant_1_monograph"]) ?: emptyMap()
        val dosing = CapsuleJson.asObject(root["quadrant_2_dosing"]) ?: emptyMap()
        val warnings = CapsuleJson.asObject(root["quadrant_3_warnings"]) ?: emptyMap()
        val references = CapsuleJson.asArray(root["quadrant_4_references"]) ?: emptyList()
        val review = CapsuleJson.asObject(root["review"]) ?: emptyMap()
        val provenance = CapsuleJson.asObject(root["provenance"]) ?: emptyMap()

        for (quadrant in listOf("quadrant_1_monograph", "quadrant_2_dosing", "quadrant_3_warnings", "quadrant_4_references")) {
            if (root[quadrant] == null) notes.add("$quadrant missing from the payload")
        }

        val dosingItems = CapsuleJson.asArray(dosing["items"]).orEmpty()
        val warningItems = CapsuleJson.asArray(warnings["items"]).orEmpty()
        if (dosingItems.size > MAX_ITEMS || warningItems.size > MAX_ITEMS) {
            notes.add("item count above $MAX_ITEMS; rendering truncated")
        }

        val capsule = ClinicalCapsule(
            schemaVersion = schema,
            key = key,
            titleEn = titleEn,
            titleAr = titleAr,
            family = family ?: CapsuleFamily.UNKNOWN,
            generatedAt = CapsuleJson.asString(root["generated_at"])?.trim().orEmpty(),
            monograph = CapsuleMonograph(
                definition = text(monograph["definition"]),
                burden = text(monograph["burden"]),
                diagnosis = strings(monograph["diagnosis"]),
                managementOutline = strings(monograph["management_outline"]),
                keyPoints = strings(monograph["key_points"])
            ),
            dosing = CapsuleDosing(
                items = dosingItems.take(MAX_ITEMS).mapNotNull { item ->
                    val obj = CapsuleJson.asObject(item) ?: return@mapNotNull null
                    val drug = text(obj["drug"])
                    if (drug.isBlank()) return@mapNotNull null
                    CapsuleDose(
                        drug = drug,
                        indication = text(obj["indication"]),
                        adultDose = text(obj["adult_dose"]),
                        paediatricDose = text(obj["paediatric_dose"]),
                        route = text(obj["route"]),
                        duration = text(obj["duration"]),
                        sourceQuote = text(obj["source_quote"]),
                        sourceUrl = text(obj["source_url"])
                    )
                },
                sourced = CapsuleJson.asBoolean(dosing["sourced"]) ?: dosingItems.isNotEmpty(),
                note = text(dosing["note"])
            ),
            warnings = CapsuleWarnings(
                items = warningItems.take(MAX_ITEMS).mapNotNull { item ->
                    val obj = CapsuleJson.asObject(item) ?: return@mapNotNull null
                    val sentence = text(obj["text"])
                    if (sentence.isBlank()) return@mapNotNull null
                    CapsuleWarning(
                        topic = text(obj["topic"]),
                        text = sentence,
                        severity = CapsuleSeverity.fromWire(CapsuleJson.asString(obj["severity"])),
                        sourceQuote = text(obj["source_quote"]),
                        sourceUrl = text(obj["source_url"])
                    )
                },
                note = text(warnings["note"])
            ),
            references = references.take(MAX_ITEMS).mapNotNull { item ->
                val obj = CapsuleJson.asObject(item) ?: return@mapNotNull null
                val url = text(obj["url"])
                if (url.isBlank()) return@mapNotNull null
                CapsuleReference(
                    title = text(obj["title"]).ifBlank { url },
                    url = url,
                    retrievedAt = text(obj["retrieved_at"]),
                    sha256 = text(obj["sha256"]),
                    kind = text(obj["kind"])
                )
            },
            provenance = CapsuleProvenance(
                promptVersion = text(provenance["prompt_version"]),
                model = text(provenance["model"]),
                sources = CapsuleJson.asArray(provenance["sources"]).orEmpty().take(MAX_ITEMS).mapNotNull { item ->
                    val obj = CapsuleJson.asObject(item) ?: return@mapNotNull null
                    CapsuleSource(
                        url = text(obj["url"]),
                        characters = CapsuleJson.asInt(obj["characters"]) ?: 0,
                        sha256 = text(obj["sha256"])
                    )
                },
                sourceFingerprint = text(provenance["source_fingerprint"])
            ),
            review = CapsuleReview(
                status = text(review["status"]).ifBlank { "UNKNOWN" },
                approvedBy = text(review["approved_by"]).takeIf { it.isNotBlank() },
                approvedAt = text(review["approved_at"]).takeIf { it.isNotBlank() },
                hint = text(review["review_hint"])
            )
        )

        return CapsuleParse.Success(capsule, notes)
    }

    private fun text(value: Any?): String = CapsuleJson.asString(value)?.trim().orEmpty()

    private fun strings(value: Any?): List<String> =
        CapsuleJson.asArray(value).orEmpty()
            .mapNotNull { CapsuleJson.asString(it)?.trim() }
            .filter { it.isNotBlank() }
            .take(MAX_ITEMS)
}
