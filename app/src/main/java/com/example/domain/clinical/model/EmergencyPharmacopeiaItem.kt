package com.example.domain.clinical.model

import org.json.JSONObject

/**
 * One row of the unified emergency / ICU pharmacopeia.
 *
 * The curated vault stores the renal matrix as `crcl50_plus` .. `crcl_less_10` keys; the model keeps
 * the raw map *and* pre-computes the ordered breakpoints so the runtime can bucket a CrCl value in
 * O(1) without re-parsing strings.
 */
data class EmergencyPharmacopeiaItem(
    val drugId: String,
    val tradeNames: List<String>,
    val genericName: String,
    val drugClass: String,
    val adultEmergencyDose: String,
    val infusionProtocol: String,
    val renalAdjustmentMatrix: Map<String, String>,
    val contraindications: List<String>,
    val blackBoxWarning: String,
    val dialysisDosingHd: String = "",
    val dialysisDosingCrrt: String = "",
    val monitoringParameters: List<String> = emptyList(),
    /** "HOSPITAL_FORMULARY_SUPPLEMENT" when the row was added outside the curated deck. */
    val provenance: String = "CURATED",
    /** Weight-based paediatric dose (Nelson framework). Blank when the drug has no paediatric use. */
    val pediatricDose: String = "",
    /** Human-readable route; "Oral" is load-bearing for VANCOMYCIN_ORAL vs VANCOMYCIN. */
    val route: String = "",
    /** "APPROVED_CRITICAL_HOSPITAL_STOCK" clears the pending-pharmacy banner. */
    val approvalStatus: String = "",
    /** Filter chips: ADULT_MEDICINE / EMERGENCY_ICU / NELSON_PEDIATRICS. */
    val filterTags: List<String> = emptyList(),
    /** One-line indication used by the formulary filter cards. */
    val indicationEn: String = ""
) {
    /** True once the pharmacy committee approved the row — no pending banner is rendered. */
    val isApprovedCriticalStock: Boolean
        get() = approvalStatus.equals("APPROVED_CRITICAL_HOSPITAL_STOCK", ignoreCase = true)

    val hasPediatricDose: Boolean get() = pediatricDose.isNotBlank()

    /** Oral-only drugs must never be rendered as an IV line. */
    val isOralOnly: Boolean
        get() = route.contains("oral", ignoreCase = true) || route.contains("فموي")

    val isSupplement: Boolean get() = provenance.contains("SUPPLEMENT", ignoreCase = true)

    val displayName: String get() = genericName.ifBlank { drugId }

    /** Highest-to-lowest CrCl bands, so the first match wins. */
    val renalBands: List<RenalBand> by lazy {
        renalAdjustmentMatrix.entries
            .mapNotNull { (key, value) -> RenalBand.parse(key, value) }
            .sortedByDescending { it.lowerBound }
    }

    /**
     * Buckets a Cockcroft-Gault value and returns the matching adjustment row.
     * A null / non-positive CrCl returns the "no data" row instead of guessing.
     */
    fun renalAdjustmentFor(crCl: Double?): RenalBand? {
        if (crCl == null || crCl <= 0.0) return null
        return renalBands.firstOrNull { crCl >= it.lowerBound }
    }

    /** True when the dialysis column carries actionable text (HD / CRRT protocol). */
    val hasDialysisGuidance: Boolean
        get() = dialysisDosingHd.isNotBlank() || dialysisDosingCrrt.isNotBlank()

    data class RenalBand(
        val rawKey: String,
        val labelEn: String,
        val labelAr: String,
        val lowerBound: Double,
        val instruction: String
    ) {
        companion object {
            /** Parses `crcl50_plus`, `crcl30_50`, `crcl10_30`, `crcl_less_10` and free-form variants. */
            fun parse(key: String, instruction: String): RenalBand? {
                val k = key.trim().lowercase()
                val instructionText = instruction.trim()
                return when {
                    k.contains("crcl") || k.contains("gfr") -> {
                        val numbers = Regex("\\d+").findAll(k).map { it.value.toInt() }.toList()
                        when {
                            k.contains("less") || k.contains("under") || k.contains("lt") -> {
                                val bound = numbers.firstOrNull() ?: 10
                                RenalBand(key, "< $bound mL/min", "أقل من $bound مل/د", 0.0, instructionText)
                            }
                            k.contains("plus") || k.contains("above") || k.contains("gt") -> {
                                val bound = numbers.firstOrNull() ?: 50
                                RenalBand(key, ">= $bound mL/min", "≥ $bound مل/د", bound.toDouble(), instructionText)
                            }
                            numbers.size >= 2 -> RenalBand(
                                key,
                                "${numbers[0]}-${numbers[1]} mL/min",
                                "${numbers[0]}-${numbers[1]} مل/د",
                                numbers[0].toDouble(),
                                instructionText
                            )
                            numbers.size == 1 -> RenalBand(
                                key,
                                ">= ${numbers[0]} mL/min",
                                "≥ ${numbers[0]} مل/د",
                                numbers[0].toDouble(),
                                instructionText
                            )
                            else -> null
                        }
                    }
                    else -> null
                }
            }
        }
    }

    companion object {
        const val ANDROID_ASSET = "clinical_vaults/unified_emergency_pharmacopeia.json"

        fun listFromJson(json: JSONObject): List<EmergencyPharmacopeiaItem> {
            val array = json.optJSONArray("drugs") ?: return emptyList()
            val provenance = json.firstString("provenance", default = "CURATED")
            val items = ArrayList<EmergencyPharmacopeiaItem>(array.length())
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val drugId = item.firstString("drugId", "drug_id", "id")
                if (drugId.isBlank()) continue
                items += fromDrugObject(item, drugId, provenance)
            }
            return items
        }

        private fun fromDrugObject(
            item: JSONObject,
            drugId: String,
            provenance: String
        ): EmergencyPharmacopeiaItem {
            val tradeAr = item.firstString("tradeNameAr", "tradeName", "brandName")
            val renal = LinkedHashMap<String, String>()
            val renalJson = item.optJSONObject("renalAdjustment") ?: item.optJSONObject("renal_adjustment")
            if (renalJson != null) {
                val keys = renalJson.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val value = renalJson.optString(key, "").trim()
                    if (value.isNotEmpty()) renal[key] = value
                }
            }
            return EmergencyPharmacopeiaItem(
                drugId = drugId,
                tradeNames = listOfNotNull(tradeAr.takeIf { it.isNotBlank() }) +
                    item.firstStringList("tradeNames", "trade_names"),
                genericName = item.firstString("genericNameEn", "genericName", "generic_name"),
                drugClass = item.firstString("category", "drugClass", "class"),
                adultEmergencyDose = item.firstString("standardAdultDosing", "adultEmergencyDose", "dose"),
                infusionProtocol = item.firstString("infusionProtocol", "infusion_protocol", "dilution"),
                renalAdjustmentMatrix = renal,
                contraindications = item.firstStringList("contraindications", "strictContraindicationAvoid"),
                blackBoxWarning = item.firstString(
                    "criticalToxicityAlert", "blackBoxWarning", "black_box_warning"
                ),
                dialysisDosingHd = item.firstString("dialysisDosingHD", "hd", "hemodialysis"),
                dialysisDosingCrrt = item.firstString("dialysisDosingCRRT", "crrt", "dialysisDosing"),
                monitoringParameters = item.firstStringList("monitoringParameters", "monitoring"),
                // A row may carry its own provenance (the merged master deck mixes curated rows with
                // former supplement rows); the file-level value is only the fallback.
                provenance = item.firstString("provenance", default = provenance),
                pediatricDose = item.firstString("pediatricDose", "pediatric_dose", "paediatricDose"),
                route = item.firstString("route", "administrationRoute"),
                approvalStatus = item.firstString("approvalStatus", "approval_status"),
                filterTags = item.firstStringList("filterTags", "filter_tags"),
                indicationEn = item.firstString("indicationEn", "indication")
            )
        }
    }
}

/** Outcome of resolving a syndrome to formulary drugs. */
enum class TherapeuticsStatus {
    /** Syndrome has at least one first-line drug in the shipped formulary. */
    BOUND,

    /** Syndrome is shipped but no matching drug exists — the UI must say so, never substitute. */
    FORMULARY_GAP,

    /** Syndrome has no first-line drug but ships an explicit non-pharmacologic protocol. */
    SUPPORTIVE_PROTOCOL,

    /** No binding row at all for this syndrome id. */
    NOT_BOUND
}

/**
 * The inline "Bedside Therapeutics & Renal Adjustment" payload for one syndrome.
 *
 * [cards] are already banded against [patientCrCl], so the UI renders them without recomputing
 * anything and without touching IO.
 */
data class BedsideTherapeutics(
    val syndromeId: String,
    val status: TherapeuticsStatus,
    val cards: List<FormattedPharmaCard>,
    val patientCrCl: Double?,
    /**
     * Non-pharmacologic protocol for syndromes that have no first-line drug (ARDS, severe dengue).
     * When present the UI renders these steps instead of a drug card, so an empty formulary is
     * never mistaken for "no treatment exists".
     */
    val supportiveProtocols: List<SupportiveProtocolStep> = emptyList(),
    /** True when [patientCrCl] came from the bedside Schwartz equation (age < 18 y). */
    val isPediatricRenalEstimate: Boolean = false
) {
    val isBound: Boolean get() = status == TherapeuticsStatus.BOUND && cards.isNotEmpty()

    /** The syndrome is treatable by protocol even though no formulary drug exists. */
    val hasSupportiveProtocol: Boolean get() = supportiveProtocols.isNotEmpty()

    /** True when the renal tier shown is an actual adjusted dose rather than the standard dose. */
    val hasRenalAdjustment: Boolean get() = cards.any { it.isRenalAdjusted }

    /** Dialysis-relevant cards when the patient is below the threshold (CrCl < 15). */
    val dialysisRelevant: List<FormattedPharmaCard> get() = cards.filter { it.dialysisProtocol.isNotBlank() }

    companion object {
        val NOT_BOUND = BedsideTherapeutics("", TherapeuticsStatus.NOT_BOUND, emptyList(), null)
    }
}

/** Render-ready view of a drug after the renal bucket has been applied. */
data class FormattedPharmaCard(
    val drugId: String,
    val genericName: String,
    val tradeName: String,
    val drugClass: String,
    val adultDose: String,
    val infusionProtocol: String,
    val appliedRenalBand: String,
    val adjustedDose: String,
    val dialysisProtocol: String,
    val contraindications: List<String>,
    val blackBoxWarning: String,
    val monitoring: List<String>,
    val patientCrCl: Double?,
    val isRenalAdjusted: Boolean,
    val matchedBy: String,
    /** Nelson weight-based dose; blank when the drug has no paediatric indication. */
    val pediatricDose: String = "",
    val route: String = ""
) {
    fun headline(isArabic: Boolean): String = when {
        isArabic && tradeName.isNotBlank() -> "$genericName — $tradeName"
        isArabic -> genericName
        tradeName.isNotBlank() -> "$genericName ($tradeName)"
        else -> genericName
    }

    fun renalLine(isArabic: Boolean): String = when {
        patientCrCl == null -> if (isArabic) {
            "لم تُدخل قيمة تصفية الكرياتينين — تُعرض الجرعة القياسية فقط"
        } else {
            "No creatinine clearance supplied — standard dose shown only"
        }
        appliedRenalBand.isNotBlank() -> if (isArabic) {
            "CrCl ${formatCrCl(patientCrCl)} مل/د → $appliedRenalBand: $adjustedDose"
        } else {
            "CrCl ${formatCrCl(patientCrCl)} mL/min → $appliedRenalBand: $adjustedDose"
        }
        else -> if (isArabic) {
            "لا يوجد تعديل كلوي منشور لهذا الدواء (CrCl ${formatCrCl(patientCrCl)} مل/د)"
        } else {
            "No published renal adjustment for this drug (CrCl ${formatCrCl(patientCrCl)} mL/min)"
        }
    }

    private fun formatCrCl(value: Double): String =
        if (value >= 10) String.format(java.util.Locale.US, "%.0f", value)
        else String.format(java.util.Locale.US, "%.1f", value)

    companion object {
        /** Sentinel row used when the query matches nothing — never fabricates a dose. */
        fun notFound(query: String): FormattedPharmaCard = FormattedPharmaCard(
            drugId = "",
            genericName = query,
            tradeName = "",
            drugClass = "",
            adultDose = "",
            infusionProtocol = "",
            appliedRenalBand = "",
            adjustedDose = "",
            dialysisProtocol = "",
            contraindications = emptyList(),
            blackBoxWarning = "",
            monitoring = emptyList(),
            patientCrCl = null,
            isRenalAdjusted = false,
            matchedBy = "NONE"
        )
    }
}

/** One step of a non-pharmacologic management protocol (ARDS, severe dengue). */
data class SupportiveProtocolStep(
    val labelEn: String,
    val labelAr: String,
    val detailEn: String,
    val detailAr: String
) {
    fun label(isArabic: Boolean): String = if (isArabic) labelAr.ifBlank { labelEn } else labelEn
    fun detail(isArabic: Boolean): String = if (isArabic) detailAr.ifBlank { detailEn } else detailEn

    companion object {
        fun listFromJson(array: org.json.JSONArray?): List<SupportiveProtocolStep> {
            if (array == null) return emptyList()
            val out = ArrayList<SupportiveProtocolStep>(array.length())
            for (i in 0 until array.length()) {
                val o = array.optJSONObject(i) ?: continue
                val labelEn = o.optString("labelEn", "").trim()
                val labelAr = o.optString("labelAr", "").trim()
                if (labelEn.isBlank() && labelAr.isBlank()) continue
                out += SupportiveProtocolStep(
                    labelEn = labelEn,
                    labelAr = labelAr,
                    detailEn = o.optString("detailEn", "").trim(),
                    detailAr = o.optString("detailAr", "").trim()
                )
            }
            return out
        }
    }
}

/**
 * One external clinical source from `global_376_medical_registry.json`.
 *
 * The list renders entirely from the asset (offline-safe); tapping a row launches a non-blocking
 * external intent through `openExternalUrl`, never an in-app fetch. A dead link degrades to a
 * silent no-op instead of blocking the screen — the Circuit Breaker contract.
 */
data class GlobalRegistrySource(
    val id: String,
    val name: String,
    val scope: String,
    val url: String,
    val category: String
) {
    val isOpenable: Boolean get() = url.startsWith("http://") || url.startsWith("https://")

    companion object {
        fun listFromJson(root: org.json.JSONObject): List<GlobalRegistrySource> {
            val arr = root.optJSONArray("sources") ?: return emptyList()
            val out = ArrayList<GlobalRegistrySource>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val name = o.optString("name", "").trim()
                if (name.isBlank()) continue
                val url = o.optString("url", "").trim()
                // Developer repositories must never surface in the patient-facing registry.
                if (url.contains("github.com") || url.contains("gitlab.com")) continue
                out += GlobalRegistrySource(
                    id = o.opt("id")?.toString().orEmpty(),
                    name = name,
                    scope = o.optString("scope", "").trim(),
                    url = url,
                    category = o.optString("category", "SPECIALTY_REFERENCE").trim()
                )
            }
            return out
        }
    }
}

/**
 * One entry of the bedside nursing & clinical scales *index* (`bedside_nursing_scales_index.json`).
 *
 * These are curated external references, not a scoring engine: the source file supplied 79 link
 * stubs with `items_count = 0` and `rubric_items = []`. The scores the app actually computes live
 * in `BedsideNursingCalculators`; this type only powers the reference list.
 */
data class BedsideScaleRef(
    val id: String,
    val titleAr: String,
    val url: String
) {
    val isOpenable: Boolean get() = url.startsWith("https://") || url.startsWith("http://")

    companion object {
        fun listFromJson(root: org.json.JSONObject): List<BedsideScaleRef> {
            val arr = root.optJSONArray("scales") ?: return emptyList()
            val out = ArrayList<BedsideScaleRef>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id", "").trim()
                val title = o.optString("titleAr", "").trim()
                if (id.isBlank() && title.isBlank()) continue
                out += BedsideScaleRef(
                    id = id.ifBlank { title },
                    titleAr = title.ifBlank { id },
                    url = o.optString("url", "").trim()
                )
            }
            return out
        }
    }
}
