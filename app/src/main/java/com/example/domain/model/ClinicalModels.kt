package com.example.domain.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class SafetyAlertLevel {
    NORMAL,
    CAUTION,
    URGENT
}

enum class TriStateFinding {
    NOT_PROVIDED,
    NOT_ASSESSED,
    NEGATIVE,
    /**
     * Sprint 6 §4 — a documented positive finding.
     *
     * Added because the obstetric override must distinguish "pregnancy confirmed" from "not
     * recorded". Without it, a convulsing patient whose pregnancy was already known could only be
     * described as NEGATIVE or unknown, and eclampsia detection would depend solely on free text.
     * Declared last so the ordinal order of the original three is unchanged for any stored data.
     */
    POSITIVE;

    fun label(isArabic: Boolean): String = when (this) {
        NOT_PROVIDED -> if (isArabic) "غير مذكور" else "Not provided"
        NOT_ASSESSED -> if (isArabic) "لم يُفحص" else "Not assessed"
        NEGATIVE -> if (isArabic) "سلبي" else "Negative"
        POSITIVE -> if (isArabic) "إيجابي" else "Positive"
    }
}

enum class PatientSex {
    NOT_PROVIDED,
    MALE,
    FEMALE;

    fun label(isArabic: Boolean): String = when (this) {
        NOT_PROVIDED -> if (isArabic) "غير مذكور" else "Not provided"
        MALE -> if (isArabic) "ذكر" else "Male"
        FEMALE -> if (isArabic) "أنثى" else "Female"
    }
}

enum class LabGroupKey {
    CBC,
    ELECTROLYTES,
    RENAL,
    LIVER,
    INFLAMMATORY,
    COAGULATION,
    CARDIAC,
    METABOLIC,
    MICROBIOLOGY
}

data class SafetyFlag(
    val parameter: String,
    val observedValue: String,
    val clinicalConcern: String,
    val level: SafetyAlertLevel
)

data class SafetyScreenResult(
    val overallLevel: SafetyAlertLevel,
    val flags: List<SafetyFlag>,
    val escalationMessage: String,
    val plausibilityWarnings: List<String> = emptyList()
)

data class ClinicalCaseInput(
    // A. Basic Patient Info (Zero PII - no name, MRN, or phone)
    /**
     * The number the clinician typed. Its unit is [ageUnit]: with the default YEARS this is the
     * age in years exactly as before, so every legacy reader keeps working unchanged. With
     * MONTHS/DAYS it is the age in that unit, and callers must use [fractionalAgeYears].
     */
    val ageYears: String = "",
    /** YEARS | MONTHS | DAYS — compound paediatric age selector. */
    val ageUnit: com.example.domain.clinical.model.AgeUnit = com.example.domain.clinical.model.AgeUnit.YEARS,
    /** Measured height in cm. Blank = use the age-based paediatric estimate. */
    val heightCm: String = "",
    val sex: PatientSex = PatientSex.NOT_PROVIDED,
    val demographicsNote: String = "",
    val chiefComplaint: String = "",
    val preliminaryDiagnosis: String = "",
    val medicalHistory: String = "",
    val comorbidities: String = "",
    val currentMedications: String = "",
    // Tri-state pertinent clinical background items (never default empty to "negative")
    val allergyStatus: TriStateFinding = TriStateFinding.NOT_PROVIDED,
    val smokingStatus: TriStateFinding = TriStateFinding.NOT_PROVIDED,
    val anticoagulationStatus: TriStateFinding = TriStateFinding.NOT_PROVIDED,
    val pregnancyStatus: TriStateFinding = TriStateFinding.NOT_PROVIDED,
    // B. Clinical Assessment
    val heartRateBpm: String = "",
    val respiratoryRateBpm: String = "",
    val bloodPressureMmHg: String = "",
    val mapMmHg: String = "",
    val temperatureCelsius: String = "",
    val spo2Percent: String = "",
    val gcsScore: String = "",
    val consciousnessLevel: String = "",
    val physicalExamFindings: String = "",
    // C. Respiratory & ABG Assessment
    val abgPh: String = "",
    val paco2MmHg: String = "",
    val pao2MmHg: String = "",
    val hco3MeqL: String = "",
    val sao2Percent: String = "",
    val lactateMmolL: String = "",
    val fio2Fraction: String = "",
    val peepCmH2o: String = "",
    val tidalVolumeMl: String = "",
    val ventilatorMode: String = "",
    val airwayStatus: String = "",
    val oxygenDeliveryMethod: String = "",
    // D. Laboratory Investigations (9 Structured Groups + Optional Narrative Notes)
    // 1. CBC
    val labHbGdL: String = "",
    val labHematocritPct: String = "",
    val labWbcKUl: String = "",
    val labPlateletsKUl: String = "",
    val cbc: String = "",
    // 2. Electrolytes
    val labSodiumMeqL: String = "",
    val labPotassiumMeqL: String = "",
    val labChlorideMeqL: String = "",
    val labCalciumMgDl: String = "",
    val labIonizedCalciumMmolL: String = "",
    val labMagnesiumMgDl: String = "",
    val labPhosphateMgDl: String = "",
    val electrolytes: String = "",
    // 3. Renal Function
    val labCreatinineMgDl: String = "",
    val labBunMgDl: String = "",
    val renalFunction: String = "",
    // 4. Liver Function
    val labAltUL: String = "",
    val labAstUL: String = "",
    val labAlpUL: String = "",
    val labBilirubinMgDl: String = "",
    val labAlbuminGDl: String = "",
    val liverFunction: String = "",
    // 5. Inflammatory / Infection
    val labCrpMgL: String = "",
    val labProcalcitoninNgMl: String = "",
    val labEsrMmHr: String = "",
    val labFerritinNgMl: String = "",
    val inflammatoryMarkers: String = "",
    // 6. Coagulation
    val labPtSec: String = "",
    val labInr: String = "",
    val labApttSec: String = "",
    val labDdimerMgL: String = "",
    // 7. Cardiac Biomarkers
    val labTroponinNgL: String = "",
    val labBnpPgMl: String = "",
    // 8. Metabolic / Glucose
    val labGlucoseMgDl: String = "",
    val labHba1cPct: String = "",
    // 9. Microbiology & Other
    val labBloodCulture: String = "",
    val labSputumCulture: String = "",
    val labUrineCulture: String = "",
    val microbiology: String = "",
    val otherLabs: String = "",
    // E. Imaging & Additional Reports
    val chestXray: String = "",
    val ctFindings: String = "",
    val ultrasoundFindings: String = "",
    val echoFindings: String = "",
    val otherReports: String = ""
) {
    fun labGroupFilledCounts(): Map<LabGroupKey, Int> = mapOf(
        LabGroupKey.CBC to listOf(labHbGdL, labHematocritPct, labWbcKUl, labPlateletsKUl, cbc).count { it.isNotBlank() },
        LabGroupKey.ELECTROLYTES to listOf(labSodiumMeqL, labPotassiumMeqL, labChlorideMeqL, labCalciumMgDl, labIonizedCalciumMmolL, labMagnesiumMgDl, labPhosphateMgDl, electrolytes).count { it.isNotBlank() },
        LabGroupKey.RENAL to listOf(labCreatinineMgDl, labBunMgDl, renalFunction).count { it.isNotBlank() },
        LabGroupKey.LIVER to listOf(labAltUL, labAstUL, labAlpUL, labBilirubinMgDl, labAlbuminGDl, liverFunction).count { it.isNotBlank() },
        LabGroupKey.INFLAMMATORY to listOf(labCrpMgL, labProcalcitoninNgMl, labEsrMmHr, labFerritinNgMl, inflammatoryMarkers).count { it.isNotBlank() },
        LabGroupKey.COAGULATION to listOf(labPtSec, labInr, labApttSec, labDdimerMgL).count { it.isNotBlank() },
        LabGroupKey.CARDIAC to listOf(labTroponinNgL, labBnpPgMl).count { it.isNotBlank() },
        LabGroupKey.METABOLIC to listOf(labGlucoseMgDl, labHba1cPct).count { it.isNotBlank() },
        LabGroupKey.MICROBIOLOGY to listOf(labBloodCulture, labSputumCulture, labUrineCulture, microbiology, otherLabs).count { it.isNotBlank() }
    )

    fun hasMeaningfulInput(): Boolean {
        val allTextFields = listOf(
            ageYears, demographicsNote, chiefComplaint, preliminaryDiagnosis, medicalHistory,
            comorbidities, currentMedications, heartRateBpm, respiratoryRateBpm,
            bloodPressureMmHg, mapMmHg, temperatureCelsius, spo2Percent, gcsScore,
            consciousnessLevel, physicalExamFindings, abgPh, paco2MmHg, pao2MmHg, hco3MeqL,
            sao2Percent, lactateMmolL, fio2Fraction, peepCmH2o, tidalVolumeMl,
            ventilatorMode, airwayStatus, oxygenDeliveryMethod,
            labHbGdL, labHematocritPct, labWbcKUl, labPlateletsKUl, cbc,
            labSodiumMeqL, labPotassiumMeqL, labChlorideMeqL, labCalciumMgDl,
            labIonizedCalciumMmolL, labMagnesiumMgDl, labPhosphateMgDl, electrolytes,
            labCreatinineMgDl, labBunMgDl, renalFunction,
            labAltUL, labAstUL, labAlpUL, labBilirubinMgDl, labAlbuminGDl, liverFunction,
            labCrpMgL, labProcalcitoninNgMl, labEsrMmHr, labFerritinNgMl, inflammatoryMarkers,
            labPtSec, labInr, labApttSec, labDdimerMgL,
            labTroponinNgL, labBnpPgMl, labGlucoseMgDl, labHba1cPct,
            labBloodCulture, labSputumCulture, labUrineCulture, microbiology, otherLabs,
            chestXray, ctFindings, ultrasoundFindings, echoFindings, otherReports
        )
        return allTextFields.any { it.isNotBlank() } ||
            sex != PatientSex.NOT_PROVIDED ||
            allergyStatus != TriStateFinding.NOT_PROVIDED ||
            smokingStatus != TriStateFinding.NOT_PROVIDED ||
            anticoagulationStatus != TriStateFinding.NOT_PROVIDED ||
            pregnancyStatus != TriStateFinding.NOT_PROVIDED
    }

    fun buildFilledLabsSummary(isArabic: Boolean = false): String {
        val items = listOfNotNull(
            labHbGdL.trim().takeIf { it.isNotBlank() }?.let { "Hb: $it g/dL" },
            labHematocritPct.trim().takeIf { it.isNotBlank() }?.let { "Hct: $it%" },
            labWbcKUl.trim().takeIf { it.isNotBlank() }?.let { "WBC: $it x10^3/uL" },
            labPlateletsKUl.trim().takeIf { it.isNotBlank() }?.let { "Platelets: $it x10^3/uL" },
            cbc.trim().takeIf { it.isNotBlank() }?.let { "CBC Note: $it" },
            labSodiumMeqL.trim().takeIf { it.isNotBlank() }?.let { "Na+: $it mEq/L" },
            labPotassiumMeqL.trim().takeIf { it.isNotBlank() }?.let { "K+: $it mEq/L" },
            labChlorideMeqL.trim().takeIf { it.isNotBlank() }?.let { "Cl-: $it mEq/L" },
            labCalciumMgDl.trim().takeIf { it.isNotBlank() }?.let { "Total Ca: $it mg/dL" },
            labIonizedCalciumMmolL.trim().takeIf { it.isNotBlank() }?.let { "iCa2+: $it mmol/L" },
            labMagnesiumMgDl.trim().takeIf { it.isNotBlank() }?.let { "Mg2+: $it mg/dL" },
            labPhosphateMgDl.trim().takeIf { it.isNotBlank() }?.let { "Phosphate: $it mg/dL" },
            electrolytes.trim().takeIf { it.isNotBlank() }?.let { "Electrolytes Note: $it" },
            labCreatinineMgDl.trim().takeIf { it.isNotBlank() }?.let { "Creatinine: $it mg/dL" },
            labBunMgDl.trim().takeIf { it.isNotBlank() }?.let { "BUN: $it mg/dL" },
            renalFunction.trim().takeIf { it.isNotBlank() }?.let { "Renal Note: $it" },
            labAltUL.trim().takeIf { it.isNotBlank() }?.let { "ALT: $it U/L" },
            labAstUL.trim().takeIf { it.isNotBlank() }?.let { "AST: $it U/L" },
            labAlpUL.trim().takeIf { it.isNotBlank() }?.let { "ALP: $it U/L" },
            labBilirubinMgDl.trim().takeIf { it.isNotBlank() }?.let { "Total Bilirubin: $it mg/dL" },
            labAlbuminGDl.trim().takeIf { it.isNotBlank() }?.let { "Albumin: $it g/dL" },
            liverFunction.trim().takeIf { it.isNotBlank() }?.let { "Liver Note: $it" },
            labCrpMgL.trim().takeIf { it.isNotBlank() }?.let { "CRP: $it mg/L" },
            labProcalcitoninNgMl.trim().takeIf { it.isNotBlank() }?.let { "PCT: $it ng/mL" },
            labEsrMmHr.trim().takeIf { it.isNotBlank() }?.let { "ESR: $it mm/hr" },
            labFerritinNgMl.trim().takeIf { it.isNotBlank() }?.let { "Ferritin: $it ng/mL" },
            inflammatoryMarkers.trim().takeIf { it.isNotBlank() }?.let { "Inflammatory Note: $it" },
            labPtSec.trim().takeIf { it.isNotBlank() }?.let { "PT: $it s" },
            labInr.trim().takeIf { it.isNotBlank() }?.let { "INR: $it" },
            labApttSec.trim().takeIf { it.isNotBlank() }?.let { "aPTT: $it s" },
            labDdimerMgL.trim().takeIf { it.isNotBlank() }?.let { "D-dimer: $it mg/L FEU" },
            labTroponinNgL.trim().takeIf { it.isNotBlank() }?.let { "Troponin: $it ng/L" },
            labBnpPgMl.trim().takeIf { it.isNotBlank() }?.let { "BNP/NT-proBNP: $it pg/mL" },
            labGlucoseMgDl.trim().takeIf { it.isNotBlank() }?.let { "Glucose: $it mg/dL" },
            labHba1cPct.trim().takeIf { it.isNotBlank() }?.let { "HbA1c: $it%" },
            labBloodCulture.trim().takeIf { it.isNotBlank() }?.let { "Blood Culture: $it" },
            labSputumCulture.trim().takeIf { it.isNotBlank() }?.let { "Respiratory/Sputum Culture: $it" },
            labUrineCulture.trim().takeIf { it.isNotBlank() }?.let { "Urine Culture: $it" },
            microbiology.trim().takeIf { it.isNotBlank() }?.let { "Microbiology Note: $it" },
            otherLabs.trim().takeIf { it.isNotBlank() }?.let { "Other Labs: $it" }
        )
        return if (items.isEmpty()) "" else if (isArabic) items.joinToString("؛ ") else items.joinToString("; ")
    }

    fun buildDeidentifiedSummaryText(isArabic: Boolean = false): String = buildString {
        val notProvidedLabel = if (isArabic) "غير مذكور" else "Not provided"
        if (ageYears.isNotBlank() || sex != PatientSex.NOT_PROVIDED || demographicsNote.isNotBlank()) {
            val ageText = ageYears.trim().ifBlank { notProvidedLabel }
            val sexText = sex.label(isArabic)
            val notePart = demographicsNote.trim().takeIf { it.isNotBlank() }?.let { ", Notes=$it" }.orEmpty()
            appendLine("Demographics (De-identified): Age=$ageText, Sex=$sexText$notePart")
        }
        if (chiefComplaint.isNotBlank()) appendLine("Chief Complaint: ${chiefComplaint.trim()}")
        if (preliminaryDiagnosis.isNotBlank()) appendLine("Preliminary Clinical Impression: ${preliminaryDiagnosis.trim()}")
        if (medicalHistory.isNotBlank()) appendLine("Medical History: ${medicalHistory.trim()}")
        if (comorbidities.isNotBlank()) appendLine("Comorbidities: ${comorbidities.trim()}")
        if (currentMedications.isNotBlank()) appendLine("Current Medications: ${currentMedications.trim()}")

        val triStates = listOfNotNull(
            allergyStatus.takeIf { it != TriStateFinding.NOT_PROVIDED }?.let { "Drug Allergies: ${it.label(isArabic)}" },
            smokingStatus.takeIf { it != TriStateFinding.NOT_PROVIDED }?.let { "Smoking/Exposure: ${it.label(isArabic)}" },
            anticoagulationStatus.takeIf { it != TriStateFinding.NOT_PROVIDED }?.let { "Anticoagulation: ${it.label(isArabic)}" },
            pregnancyStatus.takeIf { it != TriStateFinding.NOT_PROVIDED }?.let { "Pregnancy Status: ${it.label(isArabic)}" }
        )
        if (triStates.isNotEmpty()) appendLine("Pertinent Screening Status: ${triStates.joinToString(", ")}")

        val vitals = listOfNotNull(
            heartRateBpm.trim().takeIf { it.isNotBlank() }?.let { "HR $it bpm" },
            respiratoryRateBpm.trim().takeIf { it.isNotBlank() }?.let { "RR $it /min" },
            bloodPressureMmHg.trim().takeIf { it.isNotBlank() }?.let { "BP $it mmHg" },
            mapMmHg.trim().takeIf { it.isNotBlank() }?.let { "MAP $it mmHg" },
            temperatureCelsius.trim().takeIf { it.isNotBlank() }?.let { "Temp $it °C" },
            spo2Percent.trim().takeIf { it.isNotBlank() }?.let { "SpO2 $it%" },
            gcsScore.trim().takeIf { it.isNotBlank() }?.let { "GCS $it/15" },
            consciousnessLevel.trim().takeIf { it.isNotBlank() }?.let { "Consciousness: $it" }
        )
        if (vitals.isNotEmpty()) appendLine("Vitals & Consciousness: ${vitals.joinToString(", ")}")
        if (physicalExamFindings.isNotBlank()) appendLine("Physical Exam: ${physicalExamFindings.trim()}")

        val resp = listOfNotNull(
            abgPh.trim().takeIf { it.isNotBlank() }?.let { "pH $it" },
            paco2MmHg.trim().takeIf { it.isNotBlank() }?.let { "PaCO2 $it mmHg" },
            pao2MmHg.trim().takeIf { it.isNotBlank() }?.let { "PaO2 $it mmHg" },
            hco3MeqL.trim().takeIf { it.isNotBlank() }?.let { "HCO3 $it mEq/L" },
            sao2Percent.trim().takeIf { it.isNotBlank() }?.let { "SaO2 $it%" },
            lactateMmolL.trim().takeIf { it.isNotBlank() }?.let { "Lactate $it mmol/L" },
            fio2Fraction.trim().takeIf { it.isNotBlank() }?.let { "FiO2 $it" },
            peepCmH2o.trim().takeIf { it.isNotBlank() }?.let { "PEEP $it cmH2O" },
            tidalVolumeMl.trim().takeIf { it.isNotBlank() }?.let { "Vt $it mL" },
            ventilatorMode.trim().takeIf { it.isNotBlank() }?.let { "Vent Mode: $it" },
            airwayStatus.trim().takeIf { it.isNotBlank() }?.let { "Airway: $it" },
            oxygenDeliveryMethod.trim().takeIf { it.isNotBlank() }?.let { "O2 Delivery: $it" }
        )
        if (resp.isNotEmpty()) appendLine("Respiratory & ABG: ${resp.joinToString(", ")}")

        val labsSummaryText = buildFilledLabsSummary(isArabic)
        if (labsSummaryText.isNotEmpty()) appendLine("Labs: $labsSummaryText")

        val img = listOfNotNull(
            chestXray.trim().takeIf { it.isNotBlank() }?.let { "CXR: $it" },
            ctFindings.trim().takeIf { it.isNotBlank() }?.let { "CT: $it" },
            ultrasoundFindings.trim().takeIf { it.isNotBlank() }?.let { "US: $it" },
            echoFindings.trim().takeIf { it.isNotBlank() }?.let { "Echo: $it" },
            otherReports.trim().takeIf { it.isNotBlank() }?.let { "Other: $it" }
        )
        if (img.isNotEmpty()) appendLine("Imaging: ${img.joinToString("; ")}")
    }.trim()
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

data class DifferentialDiagnosisItem(
    val conditionName: String,
    val definition: String,
    val supportingFeatures: List<String>,
    val featuresArguingAgainst: List<String>,
    val diagnosticCriteria: String,
    val evaluationInvestigations: List<String>,
    val supportingReferences: List<String>
)

/**
 * One drug's hospital-approval **reference dose**.
 *
 * Worded as a reference, not an order, on purpose. The prompt is forbidden from prescribing for this
 * patient, and the physician needs the published dose *with its attribution and its renal caveat* to
 * prescribe safely themselves. The two fields that make it usable are [renalAdjustment] and
 * [monitoring]: a dose without them is where errors happen.
 */
data class ProtocolDoseReference(
    val drug: String,
    val indication: String,
    val referenceDose: String,
    val renalAdjustment: String,
    val monitoring: String,
    val source: String
) {
    fun render(isArabic: Boolean): String = if (isArabic) {
        "• $drug ($indication): $referenceDose — تعديل كلوي: $renalAdjustment — مراقبة: $monitoring — المصدر: $source"
    } else {
        "• $drug ($indication): $referenceDose — renal: $renalAdjustment — monitor: $monitoring — source: $source"
    }
}

data class ClinicalCaseAnalysisResult(
    val identifiedTopic: String,
    val availableInformationSummary: String,
    val establishedMedicalEvidence: String,
    val publishedGuidelinesSummary: String,
    val researchFindingsSummary: String,
    val aiEducationalInterpretation: String,
    val missingInformation: List<MissingInfoItem>,
    val assessmentChecklist: List<String>,
    val differentialDiagnoses: List<DifferentialDiagnosisItem>,
    val relevantInvestigations: List<String>,
    val traceableReferences: List<String>,
    /**
     * Why each differential sits where it does, one line each.
     *
     * Separate from [differentialDiagnoses] because ranking is the part a senior physician is judged on:
     * the list can be right and the order wrong, and only this field shows the reasoning.
     */
    val rankedDifferentialRationale: List<String> = emptyList(),
    /**
     * The reference-dose table. Defaulted to empty so every existing construction site and every stored
     * case stays source-compatible — this is an additive field, not a schema migration.
     */
    val protocolDoses: List<ProtocolDoseReference> = emptyList(),
    val providerLabel: String = "",
    /**
     * PR-022 — the live research links the evidence section can open.
     *
     * Defaulted to empty so every existing construction site, every stored session and every PDF path stays
     * source-compatible: this is an additive field, not a schema migration (Room stays at `version = 3`).
     */
    val liveResearchLinks: List<CaseResearchLink> = emptyList(),
    val isCached: Boolean = false,
    val cachedAtLabel: String = ""
)

data class DiagnosisKnowledgeReport(
    val topicTitle: String,
    val criteriaVsImpressionDistinction: String,
    val definition: String,
    val epidemiology: String,
    val pathophysiology: String,
    val riskFactors: String,
    val clinicalPresentation: String,
    val diagnosticCriteria: String,
    val diseaseClassification: String,
    val severityAssessment: String,
    val differentialDiagnoses: String,
    val relevantInvestigations: String,
    val clinicalAssessmentConsiderations: String,
    val potentialComplications: String,
    val evidenceBasedManagementPrinciples: String,
    val monitoringConsiderations: String,
    val prognosticIndicators: String,
    val latestGuidelinesSummary: String,
    val traceableReferences: List<String>,
    val isCached: Boolean = false,
    val cachedAtLabel: String = ""
)

data class PaperAiAnalysis(
    val researchObjective: String,
    val background: String,
    val studyDesign: String,
    val methodology: String,
    val studyPopulation: String,
    val mainFindings: String,
    val statisticalAnalysis: String,
    val clinicalImplications: String,
    val studyLimitations: String,
    val conclusions: String,
    val respiratoryParametersExtracted: List<String>,
    val publishedVsAiDistinction: String
)

data class EvidenceComparisonResult(
    val topic: String,
    val earlierGuidelineLabel: String,
    val newerGuidelineLabel: String,
    val verificationNote: String,
    val areasOfAgreement: List<String>,
    val areasOfDisagreement: List<String>,
    val updatedRecommendations: List<String>,
    val supportingEvidenceAndTrials: List<String>,
    val isCached: Boolean = false,
    val cachedAtLabel: String = ""
)

@Keep
@IgnoreExtraProperties
data class ClinicalCaseSession(
    @DocumentId val id: String = "",
    val userId: String = "",
    val caseTitle: String = "",
    val preliminaryDiagnosis: String = "",
    val specialtyTrack: String = "RESPIRATORY_CARE",
    val demographicsSummary: String = "",
    val vitalsSummary: String = "",
    val respiratoryAbgSummary: String = "",
    val labsSummary: String = "",
    val imagingSummary: String = "",
    val safetyAlertLevel: String = "NORMAL",
    val aiReportSummary: String = "",
    val missingChecklistSummary: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SavedClinicalTopic(
    @DocumentId val id: String = "",
    val userId: String = "",
    val topicName: String = "",
    val specialtyTrack: String = "RESPIRATORY_CARE",
    val bookmarked: Boolean = false,
    val lastViewedMillis: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)


/**
 * Compound-age helpers for [ClinicalCaseInput].
 *
 * The case form keeps one numeric field ([ClinicalCaseInput.ageYears]) and a unit selector, so a
 * clinician can enter "3 days" or "9 months" without converting by hand. Everything downstream
 * that needs a real age must call [fractionalAgeYears] rather than parsing the raw string.
 */
val ClinicalCaseInput.fractionalAgeYears: Double?
    get() = com.example.domain.clinical.model.PediatricRenalDosing
        .parseAgeYears(ageYears)
        ?.let { com.example.domain.clinical.model.PediatricRenalDosing.toYears(it, ageUnit) }

/** Measured height parsed from the form, or null when it was left blank. */
val ClinicalCaseInput.measuredHeightCm: Double?
    get() = heightCm.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it in 20.0..250.0 }

/** True while the patient is below the paediatric renal-dosing threshold (18 y). */
val ClinicalCaseInput.isPediatricPatient: Boolean
    get() = fractionalAgeYears?.let {
        it > 0.0 && it < com.example.domain.clinical.model.PediatricRenalDosing.PEDIATRIC_AGE_LIMIT_YEARS
    } ?: false
