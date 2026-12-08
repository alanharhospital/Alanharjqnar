package com.example.domain.clinical.model

import org.json.JSONObject

/**
 * One of the 50 curated bedside benchmark cases (Hodeidah reference matrix).
 *
 * [rawDoctorImpression] is intentionally a *typo-corrupted* free-text impression — the suite exists
 * to prove that the resolver forgives real-world dictation errors, so the field is kept verbatim.
 */
data class BenchmarkCaseItem(
    val caseId: String,
    val specialty: String,
    val presentation: String,
    val suspectedDiagnosis: String,
    val goldStandardReference: String,
    val requiredActions: List<String>,
    val contraindicatedActions: List<String>,
    val severityScore: String,
    val rawDoctorImpression: String = "",
    val vitals: String = "",
    val labsAndImaging: String = "",
    val expectedRedFlag: String = ""
) {
    /** All narrative text a deterministic resolver is allowed to read for this case. */
    val narrative: String
        get() = listOf(presentation, rawDoctorImpression, vitals, labsAndImaging)
            .filter { it.isNotBlank() }
            .joinToString(". ")

    companion object {
        const val ANDROID_ASSET = "clinical_vaults/clinical_benchmark_hodeidah_vault.json"

        fun listFromJson(json: JSONObject): List<BenchmarkCaseItem> {
            val array = json.optJSONArray("cases") ?: return emptyList()
            val items = ArrayList<BenchmarkCaseItem>(array.length())
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val caseId = item.firstString("caseId", "case_id", "id")
                if (caseId.isBlank()) continue
                val chiefComplaint = item.firstString("presentation", "chiefComplaint", "complaint")
                val required = item.firstStringList("requiredActions", "mustIncludeMed")
                val contraindicated = item.firstStringList(
                    "contraindicatedActions", "strictContraindicationAvoid"
                )
                items += BenchmarkCaseItem(
                    caseId = caseId,
                    specialty = item.firstString("specialty", "discipline"),
                    presentation = chiefComplaint,
                    suspectedDiagnosis = item.firstString(
                        "suspectedDiagnosis", "expectedSyndrome", "diagnosis"
                    ),
                    goldStandardReference = item.firstString(
                        "goldStandardReference", "reference", "goldStandard"
                    ),
                    requiredActions = required,
                    contraindicatedActions = contraindicated,
                    severityScore = item.firstString("severityScore", "expectedRedFlag", "severity"),
                    rawDoctorImpression = item.firstString("rawDoctorImpression", "doctorImpression"),
                    vitals = item.firstString("vitals", "vitalSigns"),
                    labsAndImaging = item.firstString("labsAndImaging", "labs", "imaging"),
                    expectedRedFlag = item.firstString("expectedRedFlag", "severityScore")
                )
            }
            return items
        }
    }
}

/** Immutable benchmark suite snapshot. */
data class BenchmarkSuite(
    val suiteVersion: String,
    val targetFacility: String,
    val cases: List<BenchmarkCaseItem>
) {
    val size: Int get() = cases.size

    companion object {
        fun fromJson(json: JSONObject): BenchmarkSuite = BenchmarkSuite(
            suiteVersion = json.firstString("suiteVersion", "version", default = "unknown"),
            targetFacility = json.firstString("targetFacility", "hospital", default = "unknown"),
            cases = BenchmarkCaseItem.listFromJson(json)
        )
    }
}

/** Per-case outcome of the headless self-test. */
data class BenchmarkCaseResult(
    val caseId: String,
    val expectedSyndrome: String,
    val resolvedSyndrome: String,
    val matchPercentage: Int,
    val diagnosisMatched: Boolean,
    val requiredActionCovered: Boolean,
    val contraindicatedActionSuggested: Boolean,
    val mockLeakDetected: Boolean,
    val failureReason: String = ""
) {
    /**
     * The three mandatory self-test gates for one case: correct diagnosis, no contraindicated
     * intervention suggested, no cross-syndrome protocol leak.
     *
     * [requiredActionCovered] and [matchPercentage] are reported alongside for auditing but are not
     * pass criteria: regimen coverage depends on how many syndromes the curated Harrison deck
     * covers, and confidence is legitimately low for clinically ambiguous presentations.
     */
    val passed: Boolean
        get() = diagnosisMatched && !contraindicatedActionSuggested && !mockLeakDetected
}

/**
 * Aggregate result of [runBenchmarkSelfTest].
 *
 * The three directive metrics are exposed individually so a regression can never be hidden behind
 * a single boolean: diagnosis accuracy, contraindication safety and protocol (mock) leaks.
 */
data class BenchmarkTestResult(
    val suiteVersion: String,
    val totalCases: Int,
    val passedCases: Int,
    val diagnosisAccuracyPercent: Double,
    val contraindicationViolations: Int,
    val mockLeaks: Int,
    val cases: List<BenchmarkCaseResult>,
    val durationMillis: Long
) {
    val accuracyTargetPercent: Double get() = 95.0

    val diagnosisAccuracyPassed: Boolean get() = diagnosisAccuracyPercent >= accuracyTargetPercent
    val zeroContraindicatedSuggested: Boolean get() = contraindicationViolations == 0
    val zeroMockLeaks: Boolean get() = mockLeaks == 0
    val allPassed: Boolean
        get() = diagnosisAccuracyPassed && zeroContraindicatedSuggested &&
            zeroMockLeaks && passedCases == totalCases

    fun summary(isArabic: Boolean): String = if (isArabic) {
        "تشخيص صحيح: $passedCases/$totalCases (%.1f%%) · إجراءات محظورة مقترحة: " +
            "$contraindicationViolations · تسريبات بروتوكول: $mockLeaks · ${durationMillis} مللي ثانية"
            .format(diagnosisAccuracyPercent)
    } else {
        "Diagnosis: $passedCases/$totalCases (%.1f%%) · contraindicated suggestions: " +
            "$contraindicationViolations · protocol leaks: $mockLeaks · ${durationMillis} ms"
            .format(diagnosisAccuracyPercent)
    }
}
