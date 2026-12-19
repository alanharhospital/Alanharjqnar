package com.example.domain.model

data class GuidelineRecord(
    val id: String = "",
    val title: String = "",
    val organization: String = "",
    val specialtyTrack: String = "RESPIRATORY_CARE",
    val topic: String = "",
    val publicationYear: Long = 2024L,
    val latestUpdateDate: String = "",
    val lastVerifiedDate: String = "",
    val recommendations: String = "",
    val evidenceCertainty: String = "",
    val previousVersionSummary: String = "",
    val changesSummary: String = "",
    val sourceUrl: String = "",
    val fullTextAvailable: Boolean = true,
    val protocolScope: String = "INTERNATIONAL_GUIDELINE",
    val doi: String = "",
    val createdAt: String? = null,
    val updatedAt: String? = null,
    val isCached: Boolean = false,
    val cachedAtLabel: String = ""
)

data class ResearchArticle(
    val articleKey: String,
    val title: String,
    val authors: String,
    val journal: String,
    val publicationDate: String,
    val abstractText: String,
    val keywords: List<String> = emptyList(),
    val sourceDatabase: String = "PubMed",
    val contributingSources: List<String> = listOf("PubMed"),
    val publicationType: String = "Journal Article",
    val openAccess: Boolean = false,
    val fullTextAvailable: Boolean = false,
    val specialtyTrack: String = "",
    val isCached: Boolean = false,
    val cachedAtLabel: String = ""
)

data class DifferentialDiagnosisItem(
    val conditionName: String,
    val definition: String,
    val supportingFeatures: List<String> = emptyList(),
    val featuresArguingAgainst: List<String> = emptyList(),
    val diagnosticCriteria: String = "",
    val evaluationInvestigations: List<String> = emptyList(),
    val supportingReferences: List<String> = emptyList()
)

/**
 * Minimal headless stand-in for the production `PatientSex`.
 *
 * Only the members [ClinicalReasoning] reads are required, but the full set is mirrored so a test that
 * asserts behaviour by sex reads the same as production code.
 */
enum class PatientSex {
    NOT_PROVIDED,
    MALE,
    FEMALE
}

enum class MissingPriority {
    ESSENTIAL,
    IMPORTANT,
    OPTIONAL
}

data class MissingInfoItem(
    val fieldName: String,
    val priority: MissingPriority,
    val whyItMatters: String
)

/**
 * Headless stand-in for the production `ClinicalCaseInput`.
 *
 * Only the fields [com.example.data.remote.ai.ClinicalReasoning] reads are declared, with the same names
 * and the same default (empty string / NOT_PROVIDED) as production, so "a field the clinician left blank"
 * tests exactly as it behaves on the device. The production record is 80 fields wide and lives in an
 * Android-coupled model file; pulling that in would mean stubbing Android and Room to test a resolver.
 */
data class ClinicalCaseInput(
    val chiefComplaint: String = "",
    val preliminaryDiagnosis: String = "",
    val medicalHistory: String = "",
    val demographicsNote: String = "",
    val physicalExamFindings: String = "",
    val consciousnessLevel: String = "",
    val sex: PatientSex = PatientSex.NOT_PROVIDED,
    val heartRateBpm: String = "",
    val respiratoryRateBpm: String = "",
    val bloodPressureMmHg: String = "",
    val temperatureCelsius: String = "",
    val spo2Percent: String = "",
    val gcsScore: String = "",
    val abgPh: String = "",
    val lactateMmolL: String = "",
    val labCreatinineMgDl: String = "",
    // PR-004 — the full laboratory block, mirrored so `LabScanBinding` is compiled and exercised
    // headlessly. The names and the empty-string defaults are production's; adding a lab field to
    // `ClinicalModels.kt` without adding it here breaks the LABSCAN suite's parity assertion.
    val labHbGdL: String = "",
    val labHematocritPct: String = "",
    val labWbcKUl: String = "",
    val labPlateletsKUl: String = "",
    val labSodiumMeqL: String = "",
    val labPotassiumMeqL: String = "",
    val labChlorideMeqL: String = "",
    val labCalciumMgDl: String = "",
    val labIonizedCalciumMmolL: String = "",
    val labMagnesiumMgDl: String = "",
    val labPhosphateMgDl: String = "",
    val labBunMgDl: String = "",
    val labAltUL: String = "",
    val labAstUL: String = "",
    val labAlpUL: String = "",
    val labBilirubinMgDl: String = "",
    val labAlbuminGDl: String = "",
    val labCrpMgL: String = "",
    val labProcalcitoninNgMl: String = "",
    val labEsrMmHr: String = "",
    val labFerritinNgMl: String = "",
    val labPtSec: String = "",
    val labInr: String = "",
    val labApttSec: String = "",
    val labDdimerMgL: String = "",
    val labTroponinNgL: String = "",
    val labBnpPgMl: String = "",
    val labGlucoseMgDl: String = "",
    val labHba1cPct: String = "",
    val paco2MmHg: String = "",
    val pao2MmHg: String = "",
    val hco3MeqL: String = "",
    val sao2Percent: String = "",
    // PR-018 — the narrative and imaging fields the cloud vision binder writes. Mirrored here for the
    // same reason as the lab block above: `VisionLabBinder` is compiled and exercised headlessly, so a
    // field it can write must exist in this record under the same name and the same empty default.
    val otherLabs: String = "",
    val otherReports: String = "",
    val chestXray: String = "",
    val ctFindings: String = "",
    val ultrasoundFindings: String = "",
    val echoFindings: String = ""
)
