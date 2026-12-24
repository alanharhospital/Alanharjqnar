package com.example.domain.clinical

import android.content.Context
import com.example.data.remote.MultiDatabaseSearchService
import com.example.data.repository.ClinicalKnowledgeRepository
import com.example.data.repository.RespiratoryKnowledgeRepository
import com.example.domain.dosage.ClinicalDosageEngine
import com.example.domain.drugs.DrugMonograph
import com.example.domain.drugs.MasterClinicalDrugsVaultLoader
import com.example.domain.model.ClinicalCaseInput
import com.example.domain.model.ClinicalKnowledgePearl
import com.example.domain.model.ClinicalVaultSource
import com.example.domain.model.MissingInfoItem
import com.example.domain.model.MissingPriority
import com.example.domain.model.PatientSex
import com.example.domain.model.SafetyAlertLevel
import com.example.domain.model.SafetyScreenResult
import com.example.core.search.ClinicalZeroNoiseSearchEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.util.Locale

data class VaultReferenceHighlight(
    val id: String,
    val bookTitle: String,
    val chapter: String,
    val pageReference: String,
    val topicTitle: String,
    val clinicalPearl: String,
    val investigations: List<String> = emptyList(),
    val management: List<String> = emptyList(),
    val redFlags: List<String> = emptyList()
)

data class MatchedClinicalDrugGuidance(
    val id: String,
    val genericName: String,
    val nameAr: String,
    val drugClass: String,
    val isHighAlert: Boolean,
    val standardDose: String,
    val infusionDilution: String,
    val patientSpecificRenalAdvice: String,
    val dialysisNote: String,
    val referenceSource: String,
    val patientCrClMlMin: Double? = null
)

data class PrimaryImpressionTrack(
    val enteredDiagnosis: String,
    val hasPrimaryDiagnosis: Boolean,
    val triageLevel: SafetyAlertLevel,
    val triageHeadlineEn: String,
    val triageHeadlineAr: String,
    val prioritiesEn: List<String>,
    val prioritiesAr: List<String>,
    val missingWorkup: List<MissingInfoItem>,
    val vaultReferences: List<VaultReferenceHighlight> = emptyList(),
    val matchedDrugs: List<MatchedClinicalDrugGuidance> = emptyList()
)

data class CandidateDifferentialOption(
    val id: String,
    val titleEn: String,
    val titleAr: String,
    val chipLabelEn: String,
    val chipLabelAr: String,
    val trackRoleEn: String,
    val trackRoleAr: String,
    val alignmentScore: Int,
    val urgencyLevel: SafetyAlertLevel,
    val clinicalRationaleEn: String,
    val clinicalRationaleAr: String,
    val patientClues: List<String>,
    val ruleInRuleOutPlanEn: List<String>,
    val ruleInRuleOutPlanAr: List<String>,
    val explorerQuery: String,
    val vaultSearchKeywords: List<String>,
    val drugSearchKeywords: List<String>,
    val vaultReferences: List<VaultReferenceHighlight> = emptyList(),
    val matchedDrugs: List<MatchedClinicalDrugGuidance> = emptyList()
)

data class DualTrackClinicalResult(
    val primaryTrack: PrimaryImpressionTrack,
    val candidateDifferentials: List<CandidateDifferentialOption>,
    val physiologicalInsights: List<String> = emptyList(),
    val patientCrClMlMin: Double? = null,
    val isVaultEnriched: Boolean = false
)

/**
 * Thread-safe navigation & query bridge linking Case Analyzer / Diagnosis Explorer
 * to the main Guidelines Registry (`ROUTE_GUIDELINES`) without altering protected routes.
 */
object ClinicalGuidelinesBridge {
    private val _pendingQuery = MutableStateFlow<String?>(null)
    val pendingQuery: StateFlow<String?> = _pendingQuery.asStateFlow()

    fun publishQuery(query: String) {
        val clean = query.trim()
        if (clean.isNotEmpty()) {
            _pendingQuery.value = clean
        }
    }

    fun consumeQuery(): String? {
        val current = _pendingQuery.value
        _pendingQuery.value = null
        return current
    }
}

private data class ParsedObjectiveSnapshot(
    val ageYears: Double?,
    val isFemale: Boolean,
    val hr: Double?,
    val rr: Double?,
    val sbp: Double?,
    val dbp: Double?,
    val map: Double?,
    val temp: Double?,
    val spo2: Double?,
    val gcs: Double?,
    val ph: Double?,
    val paco2: Double?,
    val pao2: Double?,
    val hco3: Double?,
    val lactate: Double?,
    val fio2: Double?,
    val pfRatio: Double?,
    val peep: Double?,
    val hb: Double?,
    val wbc: Double?,
    val platelets: Double?,
    val sodium: Double?,
    val potassium: Double?,
    val chloride: Double?,
    val anionGap: Double?,
    val creatinine: Double?,
    val bun: Double?,
    val crCl: Double?,
    val alt: Double?,
    val ast: Double?,
    val alp: Double?,
    val bilirubin: Double?,
    val albumin: Double?,
    val crp: Double?,
    val pct: Double?,
    val inr: Double?,
    val aptt: Double?,
    val ddimer: Double?,
    val troponin: Double?,
    val bnp: Double?,
    val glucose: Double?,
    val combinedObjectiveText: String,
    val combinedFullText: String
)

/**
 * Deterministic Dual-Track Clinical Reasoning Engine:
 * - Track 1: Respects and supports the clinician's `preliminaryDiagnosis` with triage, priorities,
 *   and targeted diagnostic workup.
 * - Track 2: Independently analyzes objective vitals, ABG, CBC, LFT, RFT, Electrolytes, Coagulation,
 *   Inflammatory, Cardiac, Metabolic, Microbiology, and Imaging data on `Dispatchers.Default` to
 *   generate interactive candidate differentials with explicit rationale, patient clues, and rule-in/rule-out plans.
 * - Enrichment: Lazily attaches verified excerpts from Davidson's, Harrison's, Mandell, Donn & Sinha,
 *   Springer, and `master_clinical_drugs_vault.json` on `Dispatchers.IO`.
 */
object DualTrackClinicalEngine {

    private fun parseNum(raw: String): Double? {
        val cleaned = raw.trim().replace(',', '.')
        if (cleaned.isEmpty()) return null
        return Regex("-?\\d+(?:\\.\\d+)?").find(cleaned)?.value?.toDoubleOrNull()
    }

    private fun parseBp(raw: String): Pair<Double?, Double?> {
        val clean = raw.trim().replace(',', '.')
        if (clean.isEmpty()) return null to null
        val nums = Regex("\\d+(?:\\.\\d+)?").findAll(clean).mapNotNull { it.value.toDoubleOrNull() }.toList()
        return when {
            nums.size >= 2 -> nums[0] to nums[1]
            nums.size == 1 -> nums[0] to null
            else -> null to null
        }
    }

    private fun containsAny(text: String, vararg needles: String): Boolean =
        needles.any { text.contains(it, ignoreCase = true) }

    /**
     * Universal Sepsis-3 Invariant:
     * True shock / Hour-1 resuscitation (30 mL/kg + Norepinephrine) is strictly restricted to
     * objective hypotension (MAP < 65 mmHg or SBP < 90 mmHg) or critical hyperlactatemia (Lactate >= 4.0 mmol/L).
     * Fever + tachycardia (SIRS) alone MUST NEVER trigger Septic Shock.
     */
    private fun hasTrueShockCriteria(snap: ParsedObjectiveSnapshot): Boolean =
        (snap.map != null && snap.map < 65.0) ||
            (snap.sbp != null && snap.sbp < 90.0) ||
            (snap.lactate != null && snap.lactate >= 4.0)

    private fun hasFebrileOrSirsSignals(snap: ParsedObjectiveSnapshot): Boolean {
        val obj = snap.combinedObjectiveText
        val sirsCriteriaCount = listOf(
            snap.temp != null && (snap.temp >= 38.0 || snap.temp < 36.0),
            snap.hr != null && snap.hr > 90.0,
            snap.rr != null && snap.rr > 20.0,
            snap.wbc != null && (snap.wbc > 12.0 || snap.wbc < 4.0)
        ).count { it }
        return sirsCriteriaCount >= 2 ||
            (snap.temp != null && (snap.temp >= 38.0 || snap.temp < 36.0)) ||
            (snap.crp != null && snap.crp >= 20.0) ||
            (snap.pct != null && snap.pct >= 0.5) ||
            containsAny(obj, "fever", "febrile", "chills", "rigors", "infection", "sepsis", "حمى", "سخونة", "عدوى", "إنتان")
    }

    /**
     * Decoupled Evidence Matching Gate:
     * Specialty textbook pearls/capsules may ONLY be surfaced when backed by:
     * 1) Actual objective laboratory/vital/imaging abnormalities in current patient data, OR
     * 2) Explicit, unambiguous match with the doctor's Preliminary Diagnosis.
     * Words appearing only in suggested/missing workup lists MUST NEVER pull specialty vaults.
     */
    private data class ObjectiveOrganEvidenceGate(
        val liver: Boolean,
        val renal: Boolean,
        val respiratory: Boolean,
        val cardiac: Boolean,
        val endocrine: Boolean,
        val neonatal: Boolean,
        val shock: Boolean
    ) {
        fun permitsHighlight(highlight: VaultReferenceHighlight): Boolean {
            val text = "${highlight.topicTitle} ${highlight.chapter} ${highlight.bookTitle} ${highlight.clinicalPearl.take(200)}"
                .lowercase(Locale.ROOT)
            val isHepatology = containsAny(
                text,
                "cirrhosis", "liver failure", "hepatic encephalopathy", "hepatorenal", "ascites",
                "spontaneous bacterial peritonitis", "acute hepatitis", "jaundice", "meld", "variceal",
                "تليف الكبد", "فشل كبدي", "اعتلال دماغي كبدي", "استسقاء"
            )
            if (isHepatology && !liver) return false

            val isNephrology = containsAny(
                text,
                "acute kidney injury", "chronic kidney disease", "hemodialysis", "renal replacement",
                "glomerulonephritis", "nephrotic", "hyperkalemia emergency", "قصور كلوي", "غسيل كلوي"
            )
            if (isNephrology && !renal) return false

            val isNeonatal = containsAny(
                text,
                "donn & sinha", "neonates & children", "neonatal", "preterm", "surfactant",
                "pphn", "nicu", "newborn", "خدج", "حديثي الولادة"
            )
            if (isNeonatal && !neonatal) return false

            val isSepticShockBundle = containsAny(
                text,
                "septic shock", "hour-1 bundle", "30 ml/kg", "norepinephrine infusion", "الصدمة الإنتانية"
            )
            if (isSepticShockBundle && !shock) return false

            return true
        }
    }

    private fun buildOrganEvidenceGate(
        input: ClinicalCaseInput,
        snap: ParsedObjectiveSnapshot
    ): ObjectiveOrganEvidenceGate {
        val obj = snap.combinedObjectiveText
        val prelimLower = "${input.preliminaryDiagnosis} ${MultiDatabaseSearchService.translateArabicToEnglishClinicalTerms(input.preliminaryDiagnosis)}"
            .lowercase(Locale.ROOT)

        val liver = (snap.alt != null && snap.alt >= 60.0) ||
            (snap.ast != null && snap.ast >= 60.0) ||
            (snap.alp != null && snap.alp >= 160.0) ||
            (snap.bilirubin != null && snap.bilirubin >= 1.5) ||
            (snap.albumin != null && snap.albumin < 3.0 && (snap.inr ?: 1.0) >= 1.4) ||
            containsAny(obj, "cirrhosis", "liver", "hepatic", "ascites", "jaundice", "varices", "hepatitis", "asterixis", "تليف", "كبد", "استسقاء", "يرقان") ||
            containsAny(prelimLower, "cirrhosis", "liver", "hepatic", "ascites", "jaundice", "hepatitis", "aclf", "sbp", "peritonitis", "تليف", "كبد", "استسقاء", "يرقان")

        val renal = (snap.creatinine != null && snap.creatinine >= 1.3) ||
            (snap.bun != null && snap.bun >= 25.0) ||
            (snap.potassium != null && snap.potassium >= 5.5) ||
            (snap.crCl != null && snap.crCl < 60.0) ||
            containsAny(obj, "aki", "renal", "kidney", "oliguria", "anuria", "dialysis", "كلوي", "كلى", "شح البول") ||
            containsAny(prelimLower, "aki", "renal", "kidney", "nephro", "hepatorenal", "hrs", "كلوي", "كلى")

        val respiratory = (snap.spo2 != null && snap.spo2 < 94.0) ||
            (snap.pfRatio != null && snap.pfRatio <= 300.0) ||
            (snap.paco2 != null && snap.paco2 > 45.0) ||
            (snap.rr != null && snap.rr >= 22.0) ||
            snap.peep != null ||
            input.ventilatorMode.isNotBlank() ||
            input.chestXray.isNotBlank() ||
            input.ctFindings.isNotBlank() ||
            containsAny(obj, "dyspnea", "cough", "sputum", "wheez", "pneumonia", "ards", "copd", "asthma", "hypox", "infiltrate", "consolidation", "ضيق تنفس", "سعال", "ربو", "ذات رئة", "انسداد رئوي") ||
            containsAny(prelimLower, "ards", "copd", "asthma", "pneumonia", "respiratory", "pulmonary", "ventilat", "تنفس", "رئة", "ربو")

        val cardiac = (snap.troponin != null && snap.troponin > 14.0) ||
            (snap.bnp != null && snap.bnp >= 300.0) ||
            input.echoFindings.isNotBlank() ||
            containsAny(obj, "chest pain", "stemi", "nstemi", "angina", "heart failure", "orthopnea", "jvd", "pulmonary edema", "arrhythmia", "ألم صدري", "فشل قلب", "احتشاء") ||
            containsAny(prelimLower, "heart", "cardiac", "acs", "stemi", "nstemi", "myocardial", "coronary", "قلب", "احتشاء")

        val endocrine = (snap.glucose != null && (snap.glucose >= 250.0 || snap.glucose < 70.0)) ||
            (snap.anionGap != null && snap.anionGap > 12.0 && (snap.ph ?: 7.4) < 7.35) ||
            containsAny(obj, "dka", "ketoacidosis", "diabetes", "thyroid", "adrenal", "سكري", "كيتوني") ||
            containsAny(prelimLower, "dka", "ketoacidosis", "diabetes", "endocrine", "سكري", "كيتوني")

        val neonatal = containsAny(snap.combinedFullText, "neonate", "neonatal", "newborn", "preterm", "nicu", "surfactant", "pphn", "خدج", "مولود", "حديث ولادة")

        val shock = hasTrueShockCriteria(snap) ||
            containsAny(prelimLower, "septic shock", "cardiogenic shock", "hemorrhagic shock", "صدمة إنتانية", "صدمة قلبية")

        return ObjectiveOrganEvidenceGate(
            liver = liver,
            renal = renal,
            respiratory = respiratory,
            cardiac = cardiac,
            endocrine = endocrine,
            neonatal = neonatal,
            shock = shock
        )
    }

    private const val STABLE_SIRS_PROTECTION_AR =
        "الدورة الدموية مستقرة؛ تجنب الإنعاش الاندفاعي المفرط بالسوائل والمقبضات الوعائية لمنع متلازمات التسرب البلازمي والوذمة الرئوية، واعتمد التروية المقننة ومراقبة علامات الصدمة المخفية ونواقص الفحوصات."

    private const val STABLE_SIRS_PROTECTION_EN =
        "Hemodynamics are stable; avoid aggressive/excessive fluid boluses and vasopressors to prevent plasma leakage syndromes and pulmonary edema—use controlled perfusion, monitor for occult shock signs, and complete missing diagnostic workup."

    private fun buildSnapshot(input: ClinicalCaseInput): ParsedObjectiveSnapshot {
        val age = parseNum(input.ageYears)
        val isFemale = input.sex == PatientSex.FEMALE
        val hr = parseNum(input.heartRateBpm)
        val rr = parseNum(input.respiratoryRateBpm)
        val (sbp, dbp) = parseBp(input.bloodPressureMmHg)
        val explicitMap = parseNum(input.mapMmHg)
        val map = explicitMap ?: if (sbp != null && dbp != null && sbp > dbp) {
            ((sbp + 2.0 * dbp) / 3.0)
        } else null
        val temp = parseNum(input.temperatureCelsius)
        val spo2 = parseNum(input.spo2Percent)
        val gcs = parseNum(input.gcsScore)
        val ph = parseNum(input.abgPh)
        val paco2 = parseNum(input.paco2MmHg)
        val pao2 = parseNum(input.pao2MmHg)
        val hco3 = parseNum(input.hco3MeqL)
        val lactate = parseNum(input.lactateMmolL)
        val fio2 = parseNum(input.fio2Fraction)
        val pfRatio = if (pao2 != null && fio2 != null && fio2 in 0.21..1.0) pao2 / fio2 else null
        val peep = parseNum(input.peepCmH2o)
        val hb = parseNum(input.labHbGdL)
        val wbc = parseNum(input.labWbcKUl)
        val platelets = parseNum(input.labPlateletsKUl)
        val sodium = parseNum(input.labSodiumMeqL)
        val potassium = parseNum(input.labPotassiumMeqL)
        val chloride = parseNum(input.labChlorideMeqL)
        val anionGap = if (sodium != null && chloride != null && hco3 != null) {
            sodium - (chloride + hco3)
        } else null
        val creatinine = parseNum(input.labCreatinineMgDl)
        val bun = parseNum(input.labBunMgDl)
        val crCl = if (creatinine != null && creatinine > 0.0) {
            val weight = if (isFemale) 65.0 else 72.0
            val ageInt = (age?.toInt() ?: 55).coerceIn(18, 110)
            ClinicalDosageEngine.calculateCockcroftGaultCrCl(
                ageYears = ageInt,
                weightKg = weight,
                serumCreatinineMgDl = creatinine,
                isFemale = isFemale
            ).takeIf { it.isValid }?.crClMlPerMin
        } else null
        val alt = parseNum(input.labAltUL)
        val ast = parseNum(input.labAstUL)
        val alp = parseNum(input.labAlpUL)
        val bilirubin = parseNum(input.labBilirubinMgDl)
        val albumin = parseNum(input.labAlbuminGDl)
        val crp = parseNum(input.labCrpMgL)
        val pct = parseNum(input.labProcalcitoninNgMl)
        val inr = parseNum(input.labInr)
        val aptt = parseNum(input.labApttSec)
        val ddimer = parseNum(input.labDdimerMgL)
        val troponin = parseNum(input.labTroponinNgL)
        val bnp = parseNum(input.labBnpPgMl)
        val glucose = parseNum(input.labGlucoseMgDl)

        val objectiveRaw = listOf(
            input.demographicsNote,
            input.chiefComplaint,
            input.medicalHistory,
            input.comorbidities,
            input.currentMedications,
            input.consciousnessLevel,
            input.physicalExamFindings,
            input.ventilatorMode,
            input.airwayStatus,
            input.oxygenDeliveryMethod,
            input.cbc,
            input.electrolytes,
            input.renalFunction,
            input.liverFunction,
            input.inflammatoryMarkers,
            input.labBloodCulture,
            input.labSputumCulture,
            input.labUrineCulture,
            input.microbiology,
            input.otherLabs,
            input.chestXray,
            input.ctFindings,
            input.ultrasoundFindings,
            input.echoFindings,
            input.otherReports
        ).filter { it.isNotBlank() }.joinToString(" ")
        val translatedObjective = MultiDatabaseSearchService.translateArabicToEnglishClinicalTerms(objectiveRaw)
        val combinedObjective = "$objectiveRaw $translatedObjective".lowercase(Locale.ROOT)

        val prelimRaw = input.preliminaryDiagnosis
        val resolvedPrelim = com.example.core.search.MedicalSearchAccelerator.normalizeMedicalAliases(prelimRaw)
        val translatedPrelim = MultiDatabaseSearchService.translateArabicToEnglishClinicalTerms(resolvedPrelim)
        val combinedFull = "$combinedObjective $resolvedPrelim $prelimRaw $translatedPrelim".lowercase(Locale.ROOT)

        return ParsedObjectiveSnapshot(
            ageYears = age,
            isFemale = isFemale,
            hr = hr,
            rr = rr,
            sbp = sbp,
            dbp = dbp,
            map = map,
            temp = temp,
            spo2 = spo2,
            gcs = gcs,
            ph = ph,
            paco2 = paco2,
            pao2 = pao2,
            hco3 = hco3,
            lactate = lactate,
            fio2 = fio2,
            pfRatio = pfRatio,
            peep = peep,
            hb = hb,
            wbc = wbc,
            platelets = platelets,
            sodium = sodium,
            potassium = potassium,
            chloride = chloride,
            anionGap = anionGap,
            creatinine = creatinine,
            bun = bun,
            crCl = crCl,
            alt = alt,
            ast = ast,
            alp = alp,
            bilirubin = bilirubin,
            albumin = albumin,
            crp = crp,
            pct = pct,
            inr = inr,
            aptt = aptt,
            ddimer = ddimer,
            troponin = troponin,
            bnp = bnp,
            glucose = glucose,
            combinedObjectiveText = combinedObjective,
            combinedFullText = combinedFull
        )
    }

    suspend fun analyzePureDeterministicOnDefault(
        input: ClinicalCaseInput,
        safety: SafetyScreenResult,
        isArabic: Boolean
    ): DualTrackClinicalResult = withContext(Dispatchers.Default) {
        analyzePureDeterministicSync(input, safety, isArabic)
    }

    fun analyzePureDeterministicSync(
        input: ClinicalCaseInput,
        safety: SafetyScreenResult,
        isArabic: Boolean
    ): DualTrackClinicalResult {
        val snap = buildSnapshot(input)
        val insights = computePhysiologicalInsights(snap, isArabic)
        val candidates = evaluateObjectiveCandidates(input, snap, isArabic)
        val primaryTrack = buildPrimaryImpressionTrack(input, snap, safety, candidates, isArabic)
        return DualTrackClinicalResult(
            primaryTrack = primaryTrack,
            candidateDifferentials = candidates,
            physiologicalInsights = insights,
            patientCrClMlMin = snap.crCl,
            isVaultEnriched = false
        )
    }

    suspend fun enrichDualTrackWithVaults(
        base: DualTrackClinicalResult,
        input: ClinicalCaseInput,
        context: Context?,
        isArabic: Boolean
    ): DualTrackClinicalResult = withContext(Dispatchers.IO) {
        val clinicalRepo = ClinicalKnowledgeRepository.getInstance(context?.applicationContext)
        // PR-023 — install the bundled capsule index BEFORE any reference is assembled for this case, so a
        // citation printed below can be resolved to its `capsule_id` instead of being labelled unverified by
        // default. Never throws: an absent or empty deck is a normal state, not an error.
        runCatching { clinicalRepo.installHospitalCapsules() }
        val respRepo = RespiratoryKnowledgeRepository.getInstance(context?.applicationContext)
        val masterDrugs = MasterClinicalDrugsVaultLoader.loadFromAssetsOnIo(context?.applicationContext)
        val snap = buildSnapshot(input)
        val evidenceGate = buildOrganEvidenceGate(input, snap)
        val vasopressorNames = setOf("norepinephrine", "epinephrine", "vasopressin", "dopamine", "phenylephrine")

        val primaryRefs = if (base.primaryTrack.hasPrimaryDiagnosis) {
            fetchVaultHighlightsForQuery(
                query = base.primaryTrack.enteredDiagnosis,
                clinicalRepo = clinicalRepo,
                respRepo = respRepo,
                evidenceGate = evidenceGate,
                limit = 3
            )
        } else {
            emptyList()
        }

        val primaryDrugs = if (base.primaryTrack.hasPrimaryDiagnosis) {
            matchDrugsForTopic(
                topicQuery = base.primaryTrack.enteredDiagnosis,
                extraKeywords = extractTopicDrugKeywords(base.primaryTrack.enteredDiagnosis),
                masterDrugs = masterDrugs,
                crCl = base.patientCrClMlMin,
                isArabic = isArabic,
                limit = 4
            ).filter { drug ->
                evidenceGate.shock || vasopressorNames.none { vp -> drug.genericName.contains(vp, ignoreCase = true) }
            }
        } else {
            emptyList()
        }

        val enrichedCandidates = base.candidateDifferentials.mapIndexed { idx, candidate ->
            if (idx < 6) {
                val refs = fetchVaultHighlightsForQuery(
                    query = candidate.explorerQuery,
                    fallbackKeywords = candidate.vaultSearchKeywords,
                    clinicalRepo = clinicalRepo,
                    respRepo = respRepo,
                    evidenceGate = evidenceGate,
                    limit = 3
                )
                val drugs = if (candidate.drugSearchKeywords.isEmpty() && candidate.id == "acute_febrile_sirs") {
                    emptyList()
                } else {
                    matchDrugsForTopic(
                        topicQuery = candidate.explorerQuery,
                        extraKeywords = candidate.drugSearchKeywords,
                        masterDrugs = masterDrugs,
                        crCl = base.patientCrClMlMin,
                        isArabic = isArabic,
                        limit = 4
                    ).filter { drug ->
                        evidenceGate.shock || candidate.id == "acute_asthma" ||
                            vasopressorNames.none { vp -> drug.genericName.contains(vp, ignoreCase = true) }
                    }
                }
                candidate.copy(
                    vaultReferences = refs,
                    matchedDrugs = drugs
                )
            } else {
                candidate
            }
        }

        base.copy(
            primaryTrack = base.primaryTrack.copy(
                vaultReferences = primaryRefs,
                matchedDrugs = primaryDrugs
            ),
            candidateDifferentials = enrichedCandidates,
            isVaultEnriched = true
        )
    }

    suspend fun lookupVaultAndDrugsForTopic(
        topicQuery: String,
        caseInput: ClinicalCaseInput,
        context: Context?,
        isArabic: Boolean
    ): Pair<List<VaultReferenceHighlight>, List<MatchedClinicalDrugGuidance>> = withContext(Dispatchers.IO) {
        val clean = topicQuery.trim()
        if (clean.isBlank()) return@withContext emptyList<VaultReferenceHighlight>() to emptyList()
        val snap = buildSnapshot(caseInput)
        val evidenceGate = buildOrganEvidenceGate(caseInput, snap)
        val clinicalRepo = ClinicalKnowledgeRepository.getInstance(context?.applicationContext)
        val respRepo = RespiratoryKnowledgeRepository.getInstance(context?.applicationContext)
        val masterDrugs = MasterClinicalDrugsVaultLoader.loadFromAssetsOnIo(context?.applicationContext)

        val refs = fetchVaultHighlightsForQuery(
            query = clean,
            clinicalRepo = clinicalRepo,
            respRepo = respRepo,
            evidenceGate = null, // explicit doctor-selected topic lookup
            limit = 4
        )
        val drugs = matchDrugsForTopic(
            topicQuery = clean,
            extraKeywords = extractTopicDrugKeywords(clean),
            masterDrugs = masterDrugs,
            crCl = snap.crCl,
            isArabic = isArabic,
            limit = 4
        ).filter { drug ->
            evidenceGate.shock || containsAny(clean, "shock", "anaphylax", "asthma", "صدمة") ||
                !drug.genericName.contains("norepinephrine", ignoreCase = true)
        }
        refs to drugs
    }

    private suspend fun fetchVaultHighlightsForQuery(
        query: String,
        fallbackKeywords: List<String> = emptyList(),
        clinicalRepo: ClinicalKnowledgeRepository,
        respRepo: RespiratoryKnowledgeRepository,
        evidenceGate: ObjectiveOrganEvidenceGate? = null,
        limit: Int = 3
    ): List<VaultReferenceHighlight> {
        val clean = query.trim()
        if (clean.isBlank()) return emptyList()
        var pearls = runCatching {
            clinicalRepo.searchPearls(query = clean, limit = limit + 4)
        }.getOrDefault(emptyList())

        if (pearls.isEmpty()) {
            for (kw in fallbackKeywords) {
                val found = runCatching { clinicalRepo.searchPearls(query = kw, limit = limit + 2) }.getOrDefault(emptyList())
                if (found.isNotEmpty()) {
                    pearls = found
                    break
                }
            }
        }

        val mappedPearls = pearls
            .map { pearl -> pearl.toHighlight() }
            .filter { hl -> evidenceGate == null || evidenceGate.permitsHighlight(hl) }
            .take(limit)
        if (mappedPearls.size >= limit) return mappedPearls

        val capsules = runCatching {
            respRepo.searchCapsules(query = clean, limit = (limit - mappedPearls.size) + 2)
        }.getOrDefault(emptyList())
        val mappedCapsules = capsules
            .filter { cap ->
                ClinicalZeroNoiseSearchEngine.isRelevantTextMatch(
                    query = clean,
                    primaryFields = listOf(cap.topics.joinToString(" "), cap.sourceBook),
                    secondaryFields = listOf(cap.summary)
                )
            }
            .map { cap ->
                VaultReferenceHighlight(
                    id = "resp_${cap.id}",
                    bookTitle = cap.sourceBook.ifBlank { "Respiratory & Critical Care Database" },
                    chapter = cap.topics.firstOrNull().orEmpty(),
                    pageReference = if (cap.page > 0) "p. ${cap.page}" else "",
                    topicTitle = cap.topics.joinToString(" • ").ifBlank { clean },
                    clinicalPearl = cap.summary.take(360)
                )
            }
            .filter { hl -> evidenceGate == null || evidenceGate.permitsHighlight(hl) }
        return (mappedPearls + mappedCapsules).distinctBy { "${it.bookTitle}_${it.pageReference}_${it.topicTitle}" }.take(limit)
    }

    private fun ClinicalKnowledgePearl.toHighlight(): VaultReferenceHighlight {
        val canonicalBook = when (sourceVault) {
            ClinicalVaultSource.DAVIDSON -> "Davidson's Principles & Practice of Medicine (24th Ed)"
            ClinicalVaultSource.HARRISON -> "Harrison's Principles of Internal Medicine (21st Ed)"
            ClinicalVaultSource.MANDELL -> "Mandell's Infectious Diseases (10th Ed)"
            ClinicalVaultSource.NEONATAL_DONN_SINHA -> "Donn & Sinha Neonatal Respiratory Care (5th Ed)"
            ClinicalVaultSource.VENTILATION_SPRINGER -> "Mechanical Ventilation in Neonates & Children (Springer 2022)"
            ClinicalVaultSource.BRUNNER_NURSING -> "Brunner & Suddarth's Nursing (15th Ed)"
            ClinicalVaultSource.MASTER_VAULT -> cleanBookTitle.ifBlank { book }
        }
        val pageLabel = when {
            pageReference.isNotBlank() && pageReference.contains("p", ignoreCase = true) -> pageReference
            pageReference.isNotBlank() -> "p. $pageReference"
            page > 0 -> "p. $page"
            else -> ""
        }
        return VaultReferenceHighlight(
            id = id,
            bookTitle = canonicalBook,
            chapter = chapter,
            pageReference = pageLabel,
            topicTitle = keyword,
            clinicalPearl = criticalPearls.ifBlank { summary.take(380) },
            investigations = diagnosticCriteria.take(4),
            management = pharmacotherapy.take(4),
            redFlags = redFlags.take(3)
        )
    }

    private fun extractTopicDrugKeywords(topic: String): List<String> {
        val lower = "${topic.lowercase(Locale.ROOT)} ${MultiDatabaseSearchService.translateArabicToEnglishClinicalTerms(topic).lowercase(Locale.ROOT)}"
        val list = mutableListOf<String>()
        if (containsAny(lower, "sepsis", "septic", "shock", "hypotension")) {
            list.addAll(listOf("norepinephrine", "meropenem", "vancomycin", "piperacillin", "epinephrine"))
        }
        if (containsAny(lower, "peritonitis", "sbp", "ascites", "cirrhosis", "liver", "hepatic")) {
            list.addAll(listOf("meropenem", "piperacillin", "cefepime", "acetylcysteine"))
        }
        if (containsAny(lower, "asthma", "bronchospasm", "copd")) {
            list.addAll(listOf("salbutamol", "ipratropium", "budesonide", "magnesium"))
        }
        if (containsAny(lower, "ards", "ventilation", "respiratory failure", "hypoxemia", "pneumonia", "vap")) {
            list.addAll(listOf("propofol", "dexmedetomidine", "midazolam", "vancomycin", "meropenem", "cefepime"))
        }
        if (containsAny(lower, "heart failure", "pulmonary edema")) {
            list.addAll(listOf("nitroglycerin", "dobutamine", "amiodarone", "adenosine", "atropine"))
        }
        if (containsAny(lower, "acs", "stemi", "nstemi", "myocardial", "infarct", "infraction", "maycardi", "angina", "coronary", "troponin", "احتشاء", "تاجية")) {
            list.addAll(listOf("aspirin", "ticagrelor", "clopidogrel", "heparin", "enoxaparin", "atorvastatin", "nitroglycerin"))
        }
        return list.distinct()
    }

    private fun matchDrugsForTopic(
        topicQuery: String,
        extraKeywords: List<String>,
        masterDrugs: List<DrugMonograph>,
        crCl: Double?,
        isArabic: Boolean,
        limit: Int
    ): List<MatchedClinicalDrugGuidance> {
        if (masterDrugs.isEmpty()) return emptyList()
        val tokens = (topicQuery.lowercase(Locale.ROOT).split(Regex("[^a-z0-9]+")).filter { it.length >= 3 } +
            extraKeywords.map { it.lowercase(Locale.ROOT) }).distinct()
        if (tokens.isEmpty()) return emptyList()

        val scored = masterDrugs.mapNotNull { drug ->
            val nameLower = drug.genericName.lowercase(Locale.ROOT)
            val indText = (drug.indications + drug.indicationsAr + listOf(drug.drugClass, drug.drugClassAr)).joinToString(" ").lowercase(Locale.ROOT)
            var score = 0
            extraKeywords.forEach { kw ->
                if (nameLower.contains(kw, ignoreCase = true)) score += 10
                else if (indText.contains(kw, ignoreCase = true)) score += 4
            }
            tokens.forEach { tok ->
                if (nameLower.contains(tok)) score += 6
                if (indText.contains(tok)) score += 3
            }
            if (score > 0) drug to score else null
        }.sortedByDescending { it.second }.take(limit).map { it.first }

        return scored.map { drug ->
            val stdDose = if (isArabic && drug.adultDosageAr.isNotBlank()) drug.adultDosageAr else drug.adultDosage
            val dilution = buildString {
                val dilLabel = if (isArabic && drug.dilutionLabelAr.isNotBlank()) drug.dilutionLabelAr else drug.dilutionLabelEn
                if (dilLabel.isNotBlank()) append(dilLabel)
                val spec = drug.infusionProtocolSpec
                if (spec != null && spec.minRate != null && spec.maxRate != null) {
                    if (isNotEmpty()) append(" • ")
                    append("${spec.minRate}–${spec.maxRate} ${drug.dosingCalculatorSpec?.doseUnit ?: "mcg/kg/min"}")
                }
            }.ifBlank {
                drug.sourceComparisons.firstOrNull()?.preparationAndDilution.orEmpty()
                    .ifBlank { if (isArabic) "تُعطى وفق بروتوكول الوريد القياسي" else "Administer per standard ICU IV protocol" }
            }

            val renalAdvice = resolvePatientSpecificRenalAdvice(drug, crCl, isArabic)
            val dialysis = if (isArabic && drug.dialysisNoteAr.isNotBlank()) drug.dialysisNoteAr else drug.dialysisNoteEn

            MatchedClinicalDrugGuidance(
                id = drug.id,
                genericName = drug.genericName,
                nameAr = drug.nameAr.ifBlank { drug.genericName },
                drugClass = if (isArabic && drug.drugClassAr.isNotBlank()) drug.drugClassAr else drug.drugClass,
                isHighAlert = drug.isHighAlertFlag || !drug.blackBoxWarning.isNullOrBlank(),
                standardDose = stdDose,
                infusionDilution = dilution,
                patientSpecificRenalAdvice = renalAdvice,
                dialysisNote = dialysis,
                referenceSource = drug.referenceSource,
                patientCrClMlMin = crCl
            )
        }
    }

    private fun resolvePatientSpecificRenalAdvice(
        drug: DrugMonograph,
        crCl: Double?,
        isArabic: Boolean
    ): String {
        val stages = drug.renalAdjustments
        if (stages.isNotEmpty() && crCl != null) {
            val matchedStage = stages.firstOrNull { st ->
                val raw = st.crclStage.lowercase(Locale.ROOT)
                val nums = Regex("(\\d+)").findAll(raw).mapNotNull { it.groupValues[1].toDoubleOrNull() }.toList()
                when {
                    raw.contains(">") && nums.isNotEmpty() -> crCl > nums.first()
                    raw.contains("<") && nums.isNotEmpty() -> crCl < nums.first()
                    nums.size >= 2 -> crCl in nums[0]..nums[1]
                    else -> false
                }
            }
            if (matchedStage != null) {
                val rec = if (isArabic && matchedStage.recommendationAr.isNotBlank()) {
                    matchedStage.recommendationAr
                } else {
                    matchedStage.recommendationEn.ifBlank { matchedStage.recommendationAr }
                }
                val crStr = String.format(Locale.US, "%.1f", crCl)
                return if (isArabic) {
                    "تصفية المريض ($crStr mL/min — ${matchedStage.crclStage}): $rec"
                } else {
                    "Patient CrCl $crStr mL/min (${matchedStage.crclStage}): $rec"
                }
            }
        }
        if (stages.isNotEmpty()) {
            val firstRec = stages.joinToString(" | ") { st ->
                val r = if (isArabic && st.recommendationAr.isNotBlank()) st.recommendationAr else st.recommendationEn.ifBlank { st.recommendationAr }
                "${st.crclStage}: $r"
            }
            return firstRec
        }
        return drug.renalAdjustment.ifBlank {
            if (isArabic) "لا يلزم تعديل كلوي روتيني أو يُراقب سريرياً." else "No routine CrCl dose reduction; monitor clinically."
        }
    }

    private fun computePhysiologicalInsights(snap: ParsedObjectiveSnapshot, isArabic: Boolean): List<String> {
        val list = mutableListOf<String>()
        snap.map?.let { m ->
            val mInt = m.toInt()
            list.add(
                if (isArabic) "متوسط الضغط الشرياني MAP = $mInt mmHg${if (m < 65) " (هبوط تروية < 65)" else ""}"
                else "MAP = $mInt mmHg${if (m < 65) " (Hypoperfusion < 65)" else ""}"
            )
        }
        snap.pfRatio?.let { pf ->
            val pfInt = pf.toInt()
            val sev = when {
                pf <= 100.0 -> if (isArabic) "نقص أكسجة حاد شديد <=100" else "Severe hypoxemia <=100"
                pf <= 200.0 -> if (isArabic) "نقص أكسجة متوسط 100–200" else "Moderate hypoxemia 100–200"
                pf <= 300.0 -> if (isArabic) "نقص أكسجة خفيف 200–300" else "Mild hypoxemia 200–300"
                else -> "Normal >300"
            }
            list.add("PaO2/FiO2 = $pfInt mmHg ($sev)")
        }
        if (snap.ph != null || snap.paco2 != null || snap.hco3 != null) {
            val agPart = snap.anionGap?.let { ag ->
                val agStr = String.format(Locale.US, "%.1f", ag)
                " | AG = $agStr mEq/L${if (ag > 12.0) " (High)" else ""}"
            }.orEmpty()
            val disorder = when {
                snap.ph != null && snap.ph < 7.35 && snap.paco2 != null && snap.paco2 > 45.0 ->
                    if (isArabic) "حماض تنفسي" else "Respiratory Acidosis"
                snap.ph != null && snap.ph < 7.35 && snap.hco3 != null && snap.hco3 < 22.0 ->
                    if (isArabic) "حماض استقلابي" else "Metabolic Acidosis"
                snap.ph != null && snap.ph > 7.45 && snap.paco2 != null && snap.paco2 < 35.0 ->
                    if (isArabic) "قلاء تنفسي" else "Respiratory Alkalosis"
                snap.ph != null && snap.ph > 7.45 && snap.hco3 != null && snap.hco3 > 26.0 ->
                    if (isArabic) "قلاء استقلابي" else "Metabolic Alkalosis"
                else -> if (isArabic) "توازن ABG مُسجَّل" else "ABG Recorded"
            }
            list.add("$disorder (pH ${snap.ph ?: "-"}, PaCO2 ${snap.paco2 ?: "-"}, HCO3 ${snap.hco3 ?: "-"})$agPart")
        }
        snap.crCl?.let { cc ->
            val ccStr = String.format(Locale.US, "%.1f", cc)
            list.add(
                if (isArabic) "تصفية الكرياتينين CrCl = $ccStr mL/min"
                else "Est. CrCl = $ccStr mL/min"
            )
        }
        return list
    }

    private fun buildPrimaryImpressionTrack(
        input: ClinicalCaseInput,
        snap: ParsedObjectiveSnapshot,
        safety: SafetyScreenResult,
        candidates: List<CandidateDifferentialOption>,
        isArabic: Boolean
    ): PrimaryImpressionTrack {
        val prelim = com.example.core.search.MedicalSearchAccelerator.normalizeMedicalAliases(input.preliminaryDiagnosis.trim())
        val hasPrimary = prelim.isNotEmpty()

        // Escalate triage level if critical lab abnormalities exist beyond vitals
        val criticalLabTriggers = buildList {
            if ((snap.troponin ?: 0.0) > 14.0) add(if (isArabic) "تروبونين قلبي مرتفع (${snap.troponin} ng/L)" else "Elevated Cardiac Troponin (${snap.troponin} ng/L)")
            if ((snap.lactate ?: 0.0) >= 4.0) add(if (isArabic) "لاكتات >= 4.0 mmol/L" else "Lactate >= 4.0 mmol/L")
            if ((snap.potassium ?: 0.0) >= 6.0) add(if (isArabic) "فرط بوتاسيوم >= 6.0 mEq/L" else "Hyperkalemia >= 6.0 mEq/L")
            if ((snap.sodium ?: 140.0) < 120.0) add(if (isArabic) "نقص صوديوم شديد < 120 mEq/L" else "Severe hyponatremia < 120 mEq/L")
            if ((snap.platelets ?: 200.0) < 50.0) add(if (isArabic) "نقص صفائح شديد < 50" else "Severe thrombocytopenia < 50k")
            if ((snap.inr ?: 1.0) >= 2.5) add("INR >= 2.5")
            if ((snap.creatinine ?: 1.0) >= 3.0) add(if (isArabic) "ارتفاع كرياتينين >= 3.0 mg/dL" else "Creatinine >= 3.0 mg/dL")
            if ((snap.bilirubin ?: 1.0) >= 5.0) add(if (isArabic) "فرط بيليروبين >= 5.0 mg/dL" else "Bilirubin >= 5.0 mg/dL")
            if ((snap.pfRatio ?: 400.0) <= 150.0) add(if (isArabic) "نقص أكسجة شديد P/F <= 150" else "Severe hypoxemia P/F <= 150")
        }

        val effectiveTriage = when {
            safety.overallLevel == SafetyAlertLevel.URGENT || criticalLabTriggers.isNotEmpty() -> SafetyAlertLevel.URGENT
            safety.overallLevel == SafetyAlertLevel.CAUTION || candidates.any { it.urgencyLevel == SafetyAlertLevel.URGENT } -> SafetyAlertLevel.CAUTION
            else -> SafetyAlertLevel.NORMAL
        }

        val triageHeadlineEn = when (effectiveTriage) {
            SafetyAlertLevel.URGENT -> "URGENT Triage Priority — Immediate bedside stabilization & rule-out of red-flag complications."
            SafetyAlertLevel.CAUTION -> "MODERATE / CAUTION Priority — Close serial monitoring and targeted diagnostic completion."
            SafetyAlertLevel.NORMAL -> "STANDARD Triage Priority — Proceed with structured diagnostic confirmation and baseline monitoring."
        }
        val triageHeadlineAr = when (effectiveTriage) {
            SafetyAlertLevel.URGENT -> "أولوية فرز عاجلة (URGENT) — استقرار فوري بجانب السرير واستبعاد المضاعفات المهددة للحياة."
            SafetyAlertLevel.CAUTION -> "أولوية متابعة وثيقة (CAUTION) — مراقبة متسلسلة واستكمال الفحوصات الموجهة."
            SafetyAlertLevel.NORMAL -> "أولوية فرز قياسية — استكمال التأكيد التشخيصي والمتابعة الدورية."
        }

        val hasTrueShock = hasTrueShockCriteria(snap)
        val hasStableFebrileSirs = hasFebrileOrSirsSignals(snap) && !hasTrueShock
        val isCardiacCase = com.example.core.search.MedicalSearchAccelerator.isAcsOrMyocardialInfarction(prelim) || (snap.troponin ?: 0.0) > 14.0

        val prioritiesEn = buildList {
            if (isCardiacCase) {
                add("Emergency Reperfusion Protocol (Harrison Ch. 275): Primary PCI within <= 90 min (Door-to-Balloon) + immediate DAPT (Aspirin 300 mg chewed + Ticagrelor 180 mg) + IV Heparin + Atorvastatin 80 mg stat.")
            }
            if (hasPrimary) {
                add("Anchor diagnostic confirmation & targeted therapy specifically for \"$prelim\".")
            } else {
                add("No preliminary diagnosis entered — prioritize physiological stabilization while reviewing Track 2 objective differentials.")
            }
            if (safety.flags.isNotEmpty()) {
                add("Address active physiological alerts first: ${safety.flags.take(3).joinToString("; ") { "${it.parameter} (${it.observedValue})" }}.")
            }
            if (criticalLabTriggers.isNotEmpty()) {
                add("Critical laboratory alarms requiring immediate action: ${criticalLabTriggers.joinToString(", ")}.")
            }
            if (hasTrueShock) {
                add("Hemodynamic resuscitation target (Sepsis-3 shock criteria met): restore MAP >= 65 mmHg, assess fluid responsiveness, and prepare norepinephrine if shock persists.")
            } else if (hasStableFebrileSirs) {
                add(STABLE_SIRS_PROTECTION_EN)
            }
            if (snap.pfRatio != null && snap.pfRatio <= 300.0) {
                add("Oxygenation & airway priority: titrate FiO2/PEEP/HFNC and monitor serial ABG & lung-protective targets.")
            }
            if (candidates.isNotEmpty()) {
                add("Evaluate overlapping Track 2 branches (${candidates.take(2).joinToString(", ") { it.chipLabelEn }}) so occult complications are not missed.")
            }
        }

        val prioritiesAr = buildList {
            if (isCardiacCase) {
                add("مسار إنقاذ الحياة الإسعافي (كبسولة هاريسون الفصل 275): قسطرة إسعافية عاجلة (Primary PCI خلال <= 90 دقيقة) + إسعاف دوائي فوري (أسبرين 300 ملغ مضغ + تيكاجريلور 180 ملغ + هيبارين + أتورفاستاتين 80 ملغ).")
            }
            if (hasPrimary) {
                add("ترسيخ خطة التأكيد والعلاج الموجهة لتشخيص الطبيب المبدئي: \"$prelim\".")
            } else {
                add("لم يُدخل تشخيص مبدئي — أعطِ الأولوية للاستقرار الفسيولوجي ومراجعة خيارات المسار الثاني المستنتجة من الفحوصات.")
            }
            if (safety.flags.isNotEmpty()) {
                add("التعامل الفوري مع إنذارات العلامات الحيوية: ${safety.flags.take(3).joinToString("؛ ") { "${it.parameter} (${it.observedValue})" }}.")
            }
            if (criticalLabTriggers.isNotEmpty()) {
                add("إنذارات مخبرية حرجة تتطلب تدخلاً عاجلاً: ${criticalLabTriggers.joinToString("، ")}.")
            }
            if (hasTrueShock) {
                add("أولوية الدورة الدموية (تحققت معايير الصدمة Sepsis-3): استعادة MAP >= 65 mmHg وتقييم الاستجابة للسوائل أو البدء بـ Norepinephrine عند استمرار الصدمة.")
            } else if (hasStableFebrileSirs) {
                add(STABLE_SIRS_PROTECTION_AR)
            }
            if (snap.pfRatio != null && snap.pfRatio <= 300.0) {
                add("أولوية الأكسجة والتهوية: معايرة الأكسجين/PEEP ومتابعة ABG واستراتيجيات حماية الرئة.")
            }
            if (candidates.isNotEmpty()) {
                add("فحص المضاعفات والتفريعات المقترحة في المسار الثاني (${candidates.take(2).joinToString("، ") { it.chipLabelAr }}) لتجنب إغفال مضاعفات متزامنة.")
            }
        }

        val missingWorkup = buildPrimaryMissingWorkup(input, snap, isArabic)

        return PrimaryImpressionTrack(
            enteredDiagnosis = prelim,
            hasPrimaryDiagnosis = hasPrimary,
            triageLevel = effectiveTriage,
            triageHeadlineEn = triageHeadlineEn,
            triageHeadlineAr = triageHeadlineAr,
            prioritiesEn = prioritiesEn,
            prioritiesAr = prioritiesAr,
            missingWorkup = missingWorkup
        )
    }

    private fun buildPrimaryMissingWorkup(
        input: ClinicalCaseInput,
        snap: ParsedObjectiveSnapshot,
        isArabic: Boolean
    ): List<MissingInfoItem> {
        val missing = mutableListOf<MissingInfoItem>()
        val pLower = snap.combinedFullText

        if (snap.creatinine == null) {
            missing.add(
                MissingInfoItem(
                    fieldName = if (isArabic) "كرياتينين المصل (Serum Creatinine)" else "Serum Creatinine",
                    priority = MissingPriority.IMPORTANT,
                    whyItMatters = if (isArabic) "ضروري لحساب تصفية الكرياتينين CrCl وكشف القصور الكلوي أو HRS-AKI وتعديل جرعات الأدوية."
                    else "Essential to calculate CrCl, detect AKI/HRS, and adjust antimicrobial/ICU drug dosing."
                )
            )
        }
        if (snap.lactate == null && (snap.sbp != null && snap.sbp < 100 || snap.map != null && snap.map < 70 || containsAny(pLower, "sepsis", "shock", "fever", "ascites", "cirrhosis", "hypox"))) {
            missing.add(
                MissingInfoItem(
                    fieldName = if (isArabic) "لاكتات المصل (Serum Lactate)" else "Serum Lactate",
                    priority = MissingPriority.ESSENTIAL,
                    whyItMatters = if (isArabic) "لرصد نقص التروية الخفي وتوجيه الإنعاش المبكر في الإنتان والصدمة."
                    else "Detects occult tissue hypoperfusion and guides early sepsis/shock resuscitation."
                )
            )
        }
        if ((snap.ph == null || snap.paco2 == null) && (snap.spo2 != null && snap.spo2 < 94 || snap.rr != null && snap.rr >= 22 || containsAny(pLower, "dyspnea", "respirat", "ards", "copd", "asthma", "pneumon", "dka", "acidosis"))) {
            missing.add(
                MissingInfoItem(
                    fieldName = if (isArabic) "غازات الدم الشرياني (ABG)" else "Arterial Blood Gas (ABG)",
                    priority = MissingPriority.ESSENTIAL,
                    whyItMatters = if (isArabic) "لتحديد الاضطراب الحمضي القاعدي، احتباس CO2، ونسبة PaO2/FiO2 بدقة."
                    else "Essential to classify acid-base status, hypercapnia, and exact PaO2/FiO2 ratio."
                )
            )
        }
        if (containsAny(pLower, "liver", "cirrhosis", "ascites", "jaundice", "hepatic", "كبد", "تليف", "استسقاء")) {
            if (snap.inr == null || snap.albumin == null || snap.bilirubin == null) {
                missing.add(
                    MissingInfoItem(
                        fieldName = if (isArabic) "لوحة الكبد والتخثر (INR, Albumin, Bilirubin)" else "Complete Hepatic & Coagulation Panel (INR, Albumin, Bilirubin)",
                        priority = MissingPriority.ESSENTIAL,
                        whyItMatters = if (isArabic) "مطلوبة لحساب درجات MELD-Na وChild-Pugh وتقييم خطورة الفشل الكبدي ACLF."
                        else "Required to compute MELD-Na / Child-Pugh severity and screen for ACLF."
                    )
                )
            }
            if (containsAny(pLower, "ascites", "استسقاء") && !containsAny(pLower, "paracentesis", "pmn", "saag", "بزل")) {
                missing.add(
                    MissingInfoItem(
                        fieldName = if (isArabic) "بزل الاستسقاء التشخيصي (PMN & SAAG & Culture)" else "Diagnostic Paracentesis (PMN count, SAAG, Ascitic Culture)",
                        priority = MissingPriority.ESSENTIAL,
                        whyItMatters = if (isArabic) "لاستبعاد التهاب الصفاق البكتيري العفوي (SBP: PMN >= 250) كأولوية عاجلة في مريض الاستسقاء."
                        else "Mandatory to rule in/out Spontaneous Bacterial Peritonitis (PMN >= 250 cells/mm³)."
                    )
                )
            }
        }
        if (containsAny(pLower, "sepsis", "fever", "infection", "pneumonia", "peritonitis", "حمى", "إنتان") &&
            input.labBloodCulture.isBlank() && input.labSputumCulture.isBlank() && input.labUrineCulture.isBlank()
        ) {
            missing.add(
                MissingInfoItem(
                    fieldName = if (isArabic) "مزارع الدم / السوائل قبل المضاد الحيوي" else "Blood & Source Cultures (Pre-Antibiotic)",
                    priority = MissingPriority.ESSENTIAL,
                    whyItMatters = if (isArabic) "لتحديد الميكروب المسبب وتضييق طيف المضادات الحيوية وفق Mandell & SSC."
                    else "Identifies causative pathogen and guides antimicrobial de-escalation per Mandell/SSC."
                )
            )
        }
        if (containsAny(pLower, "chest", "dyspnea", "cough", "hypox", "ards", "pneumon", "pulmonary edema", "صدر", "ضيق تنفس") &&
            input.chestXray.isBlank() && input.ctFindings.isBlank()
        ) {
            missing.add(
                MissingInfoItem(
                    fieldName = if (isArabic) "صورة الصدر الشعاعية (CXR / Lung US)" else "Chest Imaging (CXR / Lung Ultrasound)",
                    priority = MissingPriority.IMPORTANT,
                    whyItMatters = if (isArabic) "للتمييز بين ذات الرئة، الوذمة الرئوية، ARDS، أو الاسترواح الصدري."
                    else "Differentiates pneumonia, cardiogenic pulmonary edema, ARDS, and pneumothorax."
                )
            )
        }
        if (containsAny(pLower, "chest pain", "troponin", "heart failure", "shock", "dyspnea", "قلب") &&
            (snap.troponin == null || snap.bnp == null)
        ) {
            missing.add(
                MissingInfoItem(
                    fieldName = if (isArabic) "المؤشرات القلبية (Troponin & BNP/NT-proBNP)" else "Cardiac Biomarkers (Troponin & BNP)",
                    priority = MissingPriority.IMPORTANT,
                    whyItMatters = if (isArabic) "للتفريق السريع بين متلازمة الشريان التاجي، قصور القلب الحاد، والسبب غير القلبي."
                    else "Rapidly differentiates ACS, acute decompensated heart failure, and non-cardiogenic causes."
                )
            )
        }
        if (missing.isEmpty()) {
            missing.add(
                MissingInfoItem(
                    fieldName = if (isArabic) "مؤشرات المتابعة المتسلسلة (Serial Lactate / Cr / Electrolytes)" else "Serial Trend Reassessment (Lactate / Cr / Electrolytes)",
                    priority = MissingPriority.OPTIONAL,
                    whyItMatters = if (isArabic) "توثيق الاتجاه التطوري يؤكد الاستجابة العلاجية خلال الساعات الأولى."
                    else "Serial trend verification confirms trajectory and therapeutic response."
                )
            )
        }
        return missing.take(6)
    }

    private fun evaluateObjectiveCandidates(
        input: ClinicalCaseInput,
        snap: ParsedObjectiveSnapshot,
        isArabic: Boolean
    ): List<CandidateDifferentialOption> {
        val list = mutableListOf<CandidateDifferentialOption>()
        val obj = snap.combinedObjectiveText
        val prelimLower = "${input.preliminaryDiagnosis} ${MultiDatabaseSearchService.translateArabicToEnglishClinicalTerms(input.preliminaryDiagnosis)}".lowercase(Locale.ROOT)

        val hasLiverContext = containsAny(obj, "cirrhosis", "liver", "hepatic", "ascites", "jaundice", "varices", "asterixis", "encephalopathy", "تليف", "كبد", "استسقاء", "يرقان") ||
            (snap.bilirubin != null && snap.bilirubin >= 2.0) ||
            (snap.albumin != null && snap.albumin < 3.0 && (snap.inr ?: 1.0) >= 1.4) ||
            ((snap.alt ?: 0.0) >= 120.0 || (snap.ast ?: 0.0) >= 120.0)
        val hasAscitesClue = containsAny(obj, "ascites", "distension", "fluid wave", "paracentesis", "استسقاء", "حبن") ||
            containsAny(prelimLower, "ascites", "cirrhosis", "استسقاء", "تليف")
        val hasInfectionSignals = (snap.temp != null && (snap.temp >= 38.0 || snap.temp < 36.0)) ||
            (snap.wbc != null && (snap.wbc >= 11.0 || snap.wbc < 4.0)) ||
            (snap.crp != null && snap.crp >= 20.0) ||
            (snap.pct != null && snap.pct >= 0.5) ||
            containsAny(obj, "fever", "chills", "rigors", "infection", "sepsis", "حمى", "عدوى", "إنتان")
        val hasTrueShock = hasTrueShockCriteria(snap)
        val hasFebrileOrSirs = hasFebrileOrSirsSignals(snap)
        val hasHypotensionOrPerfusion = hasTrueShock || (snap.lactate != null && snap.lactate >= 2.0)

        fun roleFor(vararg primaryTerms: String): Pair<String, String> {
            return if (primaryTerms.any { prelimLower.contains(it) }) {
                "Primary Impression Alignment" to "متوافق مع الانطباع المبدئي"
            } else if (prelimLower.isNotBlank()) {
                "Branching / Alternative Differential" to "تشخيص متفرع / تفريقي إضافي"
            } else {
                "Objective Data Hypothesis" to "استنتاج موضوعي من الفحوصات"
            }
        }

        // 1. Spontaneous Bacterial Peritonitis (SBP)
        if ((hasLiverContext || hasAscitesClue) && (hasInfectionSignals || hasHypotensionOrPerfusion || containsAny(obj, "abdominal pain", "tenderness", "confused", "encephalopathy", "ألم بطني", "ألم بالبطن") || (snap.creatinine ?: 0.0) >= 1.5)) {
            val clues = buildList {
                if (hasAscitesClue) add(if (isArabic) "وجود استسقاء بالبطن / تليف كبدي" else "Ascites / Cirrhosis context present")
                snap.lactate?.takeIf { it >= 2.0 }?.let { add(if (isArabic) "ارتفاع اللاكتات $it mmol/L" else "Elevated Lactate $it mmol/L") }
                snap.wbc?.takeIf { it >= 11.0 || it < 4.0 }?.let { add("WBC $it x10³/µL") }
                snap.temp?.takeIf { it >= 38.0 || it < 36.0 }?.let { add(if (isArabic) "الحرارة $it °C" else "Temp $it °C") }
                snap.crp?.takeIf { it >= 20.0 }?.let { add("CRP $it mg/L") }
                snap.pct?.takeIf { it >= 0.5 }?.let { add("PCT $it ng/mL") }
                snap.map?.takeIf { it < 65.0 }?.let { add("MAP ${it.toInt()} mmHg") }
                snap.creatinine?.takeIf { it >= 1.5 }?.let { add("Creatinine $it mg/dL") }
            }.ifEmpty { listOf(if (isArabic) "خلفية مرض كبدي + علامات تدهور حاد" else "Chronic liver disease + acute decompensation signals") }

            val score = 6 + clues.size * 2
            val (roleEn, roleAr) = roleFor("sbp", "peritonitis", "التهاب الصفاق")
            list.add(
                CandidateDifferentialOption(
                    id = "sbp",
                    titleEn = "Spontaneous Bacterial Peritonitis (SBP)",
                    titleAr = "التهاب الصفاق البكتيري العفوي (SBP)",
                    chipLabelEn = "Spontaneous Bacterial Peritonitis (SBP)",
                    chipLabelAr = "التهاب الصفاق البكتيري (SBP)",
                    trackRoleEn = if (prelimLower.contains("cirrhosis") || prelimLower.contains("liver") || prelimLower.contains("تليف") || prelimLower.contains("كبد")) "Emergent Cirrhotic Complication" else roleEn,
                    trackRoleAr = if (prelimLower.contains("cirrhosis") || prelimLower.contains("liver") || prelimLower.contains("تليف") || prelimLower.contains("كبد")) "مضاعفة طارئة لتليف الكبد" else roleAr,
                    alignmentScore = score,
                    urgencyLevel = if (hasTrueShock || (snap.lactate ?: 0.0) >= 2.0) SafetyAlertLevel.URGENT else SafetyAlertLevel.CAUTION,
                    clinicalRationaleEn = "Ascitic fluid translocation of enteric Gram-negative bacteria (E. coli, Klebsiella) in portal hypertension triggers systemic inflammation, splanchnic vasodilation, hypotension, rising lactate, and acute kidney/encephalopathy decompensation.",
                    clinicalRationaleAr = "انتقال البكتيريا المعوية عبر جدار الأمعاء إلى سائل الاستسقاء في مرضى ارتفاع ضغط الوريد البابي يُطلق استجابة التهابية جهازية وتوسعاً وعائياً حشوياً، ما يفسر هبوط الضغط وارتفاع اللاكتات وتدهور الكلى أو الوعي.",
                    patientClues = clues,
                    ruleInRuleOutPlanEn = listOf(
                        "Perform immediate diagnostic paracentesis: Ascitic PMN >= 250 cells/mm³ confirms SBP.",
                        "Inoculate ascitic fluid directly into blood culture bottles at bedside before antibiotics.",
                        "Start empiric 3rd-gen cephalosporin (or Meropenem/Piperacillin-Tazobactam if nosocomial/septic) + IV Albumin 1.5 g/kg Day 1 & 1 g/kg Day 3 to prevent HRS."
                    ),
                    ruleInRuleOutPlanAr = listOf(
                        "إجراء بزل تشخيصي عاجل للسائل البريتوني: تعداد العدلات PMN >= 250 خلية/مم³ يحسم تشخيص SBP.",
                        "زرع سائل الاستسقاء مباشرة في قوارير مزرعة الدم بجانب السرير قبل المضاد الحيوي.",
                        "البدء بمضاد حيوي وريدي واسع الطيف (أو Meropenem/Piperacillin-Tazobactam إذا كان مكتسباً بالمستشفى/صدمة) مع ألبومين وريدي للوقاية من HRS."
                    ),
                    explorerQuery = "Spontaneous Bacterial Peritonitis",
                    vaultSearchKeywords = listOf("peritonitis", "ascites", "cirrhosis", "SBP"),
                    drugSearchKeywords = listOf("meropenem", "piperacillin", "cefepime") + if (hasTrueShock) listOf("norepinephrine") else emptyList()
                )
            )
        }

        // 2A. Septic Shock — Strictly gated by Universal Sepsis-3 Invariant (MAP < 65 OR SBP < 90 OR Lactate >= 4.0)
        if (hasTrueShock && (hasInfectionSignals || (snap.hr ?: 0.0) >= 100.0 || (snap.rr ?: 0.0) >= 22.0 || (snap.lactate ?: 0.0) >= 4.0)) {
            val clues = buildList {
                snap.lactate?.takeIf { it >= 2.0 }?.let { add(if (isArabic) "ارتفاع اللاكتات $it mmol/L" else "Lactate $it mmol/L") }
                if (snap.sbp != null || snap.map != null) {
                    add(if (isArabic) "ضغط الدم ${input.bloodPressureMmHg.ifBlank { "MAP ${snap.map?.toInt()}" }}" else "BP ${input.bloodPressureMmHg.ifBlank { "MAP ${snap.map?.toInt()}" }}")
                }
                snap.hr?.takeIf { it >= 100.0 }?.let { add("HR ${it.toInt()} bpm") }
                snap.rr?.takeIf { it >= 22.0 }?.let { add("RR ${it.toInt()} /min") }
                snap.temp?.takeIf { it >= 38.0 || it < 36.0 }?.let { add("Temp $it °C") }
                snap.wbc?.takeIf { it >= 11.0 || it < 4.0 }?.let { add("WBC $it x10³/µL") }
                snap.pct?.takeIf { it >= 0.5 }?.let { add("PCT $it ng/mL") }
            }
            if (clues.size >= 2) {
                val (roleEn, roleAr) = roleFor("sepsis", "septic shock", "إنتان", "صدمة")
                list.add(
                    CandidateDifferentialOption(
                        id = "septic_shock",
                        titleEn = "Septic Shock / Sepsis-Induced Hypoperfusion",
                        titleAr = "الصدمة الإنتانية / نقص التروية الإنتاني",
                        chipLabelEn = "Septic Shock",
                        chipLabelAr = "الصدمة الإنتانية (Septic Shock)",
                        trackRoleEn = roleEn,
                        trackRoleAr = roleAr,
                        alignmentScore = 7 + clues.size * 2,
                        urgencyLevel = SafetyAlertLevel.URGENT,
                        clinicalRationaleEn = "True Sepsis-3 shock criteria met (MAP < 65 mmHg, SBP < 90 mmHg, or Lactate >= 4.0 mmol/L): dysregulated host response to infection causes distributive vasodilation, capillary leak, and cellular hypoperfusion.",
                        clinicalRationaleAr = "تحققت معايير الصدمة الإنتانية وفق Sepsis-3 (هبوط MAP < 65 أو SBP < 90 أو لاكتات >= 4.0 mmol/L): استجابة مناعية غير منتظمة للعدوى تسبب توسعاً وعائياً محيطياً ونقص تروية خلوي.",
                        patientClues = clues,
                        ruleInRuleOutPlanEn = listOf(
                            "SSC Hour-1 Bundle: draw 2 blood culture sets + source cultures (sputum/urine/ascitic), repeat lactate within 2–4h.",
                            "Administer broad-spectrum IV antibiotics immediately + 30 mL/kg balanced crystalloids if fluid-responsive.",
                            "Start Norepinephrine infusion (0.05–0.5 mcg/kg/min) if MAP remains < 65 mmHg."
                        ),
                        ruleInRuleOutPlanAr = listOf(
                            "حزمة الساعة الأولى (SSC): سحب مزرعتَي دم + مزرعة المصدر وإعادة قياس اللاكتات خلال 2–4 ساعات.",
                            "إعطاء مضادات حيوية وريدية واسعة الطيف فوراً + 30 mL/kg سوائل بلورية متوازنة عند الاستجابة للسوائل.",
                            "بدء تسريب Norepinephrine وريدياً عند استمرار MAP < 65 mmHg."
                        ),
                        explorerQuery = "Septic Shock",
                        vaultSearchKeywords = listOf("septic shock", "sepsis", "lactate"),
                        drugSearchKeywords = listOf("norepinephrine", "meropenem", "vancomycin", "piperacillin", "epinephrine")
                    )
                )
            }
        } else if (hasFebrileOrSirs && !hasTrueShock) {
            // 2B. Universal Stable Acute Febrile Illness / SIRS (Hemodynamically Stable — NO Shock Bundle)
            val clues = buildList {
                snap.temp?.takeIf { it >= 38.0 || it < 36.0 }?.let { add("Temp $it °C") }
                snap.hr?.takeIf { it > 90.0 }?.let { add("HR ${it.toInt()} bpm") }
                snap.rr?.takeIf { it > 20.0 }?.let { add("RR ${it.toInt()} /min") }
                snap.wbc?.takeIf { it > 12.0 || it < 4.0 }?.let { add("WBC $it x10³/µL") }
                snap.crp?.takeIf { it >= 20.0 }?.let { add("CRP $it mg/L") }
                snap.pct?.takeIf { it >= 0.5 }?.let { add("PCT $it ng/mL") }
                if (snap.map != null) {
                    add(if (isArabic) "استقرار هيموديناميكي (MAP ${snap.map.toInt()} mmHg)" else "Hemodynamically stable (MAP ${snap.map.toInt()} mmHg)")
                } else if (snap.sbp != null) {
                    add(if (isArabic) "ضغط دم مستقر (SBP ${snap.sbp.toInt()} mmHg)" else "Stable BP (SBP ${snap.sbp.toInt()} mmHg)")
                }
            }.ifEmpty {
                listOf(if (isArabic) "متلازمة حمى / التهاب حاد مع استقرار الدورة الدموية" else "Acute febrile / inflammatory signs with stable hemodynamics")
            }
            val (roleEn, roleAr) = roleFor("fever", "febrile", "sirs", "infection", "viral", "dengue", "حمى", "عدوى")
            list.add(
                CandidateDifferentialOption(
                    id = "acute_febrile_sirs",
                    titleEn = "Acute Febrile Illness / Stable Systemic Inflammatory Response",
                    titleAr = "متلازمة حمى حادة / استجابة التهابية مستقرة هيموديناميكياً",
                    chipLabelEn = "Acute Febrile Illness / Stable SIRS",
                    chipLabelAr = "حمى حادة / استجابة التهابية مستقرة",
                    trackRoleEn = roleEn,
                    trackRoleAr = roleAr,
                    alignmentScore = 6 + clues.size * 2,
                    urgencyLevel = if ((snap.temp ?: 37.0) >= 39.5 || (snap.lactate ?: 0.0) >= 2.0) SafetyAlertLevel.CAUTION else SafetyAlertLevel.NORMAL,
                    clinicalRationaleEn = "Fever and tachycardia reflect an acute systemic inflammatory response (SIRS) WITHOUT true Sepsis-3 shock criteria (no MAP < 65 mmHg, SBP < 90 mmHg, or Lactate >= 4.0 mmol/L). $STABLE_SIRS_PROTECTION_EN",
                    clinicalRationaleAr = "وجود الحمى وتسرع النبض يعكس استجابة التهابية جهازية حادة (SIRS) دون تحقق معايير الصدمة الإنتانية (لا يوجد هبوط MAP < 65 أو SBP < 90 أو لاكتات >= 4.0). $STABLE_SIRS_PROTECTION_AR",
                    patientClues = clues,
                    ruleInRuleOutPlanEn = listOf(
                        STABLE_SIRS_PROTECTION_EN,
                        "Identify infectious vs non-infectious etiology (viral/arboviral, localized bacterial focus, inflammatory) using targeted cultures, CBC/platelets/hematocrit trend, and focused organ workup.",
                        "Reassess serial BP/MAP, capillary refill, urine output, and serum lactate to detect early occult hypoperfusion before escalating fluids or vasoactive therapy."
                    ),
                    ruleInRuleOutPlanAr = listOf(
                        STABLE_SIRS_PROTECTION_AR,
                        "تحديد السبب المعدي أو غير المعدي (عدوى فيروسية/بكتيرية بؤرية أو التهاب جهازي) عبر فحوصات موجهة ومتابعة CBC والصفائح والهيماتوكريت ومزارع المصدر.",
                        "متابعة متسلسلة لضغط الدم/MAP وامتلاء الشعيرات ونتاج البول واللاكتات لرصد أي تدهور خفي مبكراً قبل تصعيد السوائل أو الأدوية."
                    ),
                    explorerQuery = "Acute Febrile Illness",
                    vaultSearchKeywords = listOf("fever", "febrile", "infection"),
                    drugSearchKeywords = emptyList()
                )
            )
        }

        // 3. Hepatorenal Syndrome (HRS-AKI)
        if (hasLiverContext && ((snap.creatinine ?: 0.0) >= 1.5 || (snap.bun ?: 0.0) >= 28.0 || containsAny(obj, "oliguria", "anuria", "renal", "aki", "شح البول"))) {
            val clues = buildList {
                snap.creatinine?.takeIf { it >= 1.5 }?.let { add("Creatinine $it mg/dL") }
                snap.crCl?.let { add("CrCl ${String.format(Locale.US, "%.1f", it)} mL/min") }
                snap.bun?.takeIf { it >= 28.0 }?.let { add("BUN $it mg/dL") }
                snap.albumin?.takeIf { it < 3.5 }?.let { add("Albumin $it g/dL") }
                snap.bilirubin?.takeIf { it >= 2.0 }?.let { add("Bilirubin $it mg/dL") }
                if (hasAscitesClue) add(if (isArabic) "استسقاء / تليف كبدي" else "Cirrhosis / Ascites")
                snap.map?.takeIf { it < 70.0 }?.let { add("MAP ${it.toInt()} mmHg") }
            }
            val (roleEn, roleAr) = roleFor("hepatorenal", "hrs", "متلازمة كبدية كلوية")
            list.add(
                CandidateDifferentialOption(
                    id = "hepatorenal_syndrome",
                    titleEn = "Hepatorenal Syndrome (HRS-AKI)",
                    titleAr = "المتلازمة الكبدية الكلوية (HRS-AKI)",
                    chipLabelEn = "Hepatorenal Syndrome",
                    chipLabelAr = "المتلازمة الكبدية الكلوية (HRS)",
                    trackRoleEn = roleEn,
                    trackRoleAr = roleAr,
                    alignmentScore = 5 + clues.size * 2,
                    urgencyLevel = if ((snap.creatinine ?: 0.0) >= 2.5 || (snap.potassium ?: 0.0) >= 5.5) SafetyAlertLevel.URGENT else SafetyAlertLevel.CAUTION,
                    clinicalRationaleEn = "Extreme splanchnic arterial pooling in advanced cirrhosis reduces effective arterial blood volume, triggering maximal RAAS/sympathetic renal vasoconstriction and functional GFR collapse despite structurally intact kidneys.",
                    clinicalRationaleAr = "تجمّع الدم الشديد في الدوران الحشوي يقلل الحجم الشرياني الفعال، فيُفعّل انقباضاً وعائياً كلوياً أقصى عبر RAAS والجهاز الودي مما يسبب هبوطاً وظيفياً حاداً في الترشيح الكلوي.",
                    patientClues = clues,
                    ruleInRuleOutPlanEn = listOf(
                        "Exclude hypovolemic/prerenal AKI: discontinue diuretics/NSAIDs and perform 48h IV Albumin (1 g/kg/day) challenge.",
                        "Rule out SBP with diagnostic paracentesis and exclude parenchymal renal disease (urinalysis/FENa/renal ultrasound).",
                        "Initiate splanchnic vasoconstrictor (Terlipressin or Norepinephrine in ICU) + Albumin if HRS-AKI criteria met."
                    ),
                    ruleInRuleOutPlanAr = listOf(
                        "استبعاد القصور الكلوي قبل الكلوي: إيقاف المدرّات ومضادات الالتهاب وإجراء اختبار تحدي الألبومين الوريدي 48 ساعة.",
                        "استبعاد التهاب الصفاق العفوي بالبزل واستبعاد الأذية الكلوية البنيوية بتحليل البول وإيكو الكلى.",
                        "البدء بمضيق أوعية حشوي (Terlipressin أو Norepinephrine بالعناية المركزة) مع الألبومين عند تحقق معايير HRS-AKI."
                    ),
                    explorerQuery = "Hepatorenal Syndrome",
                    vaultSearchKeywords = listOf("hepatorenal", "cirrhosis", "ascites"),
                    drugSearchKeywords = listOf("norepinephrine", "dopamine", "vancomycin")
                )
            )
        }

        // 4. Acute-on-Chronic Liver Failure (ACLF) / Hepatic Encephalopathy
        if (hasLiverContext && ((snap.bilirubin ?: 0.0) >= 2.5 || (snap.inr ?: 1.0) >= 1.5 || (snap.gcs ?: 15.0) <= 14.0 || containsAny(obj, "asterixis", "confused", "lethargic", "ammonia", "encephalopathy", "تخليط", "ارتعاش", "غيبوبة"))) {
            val clues = buildList {
                snap.bilirubin?.takeIf { it >= 2.5 }?.let { add("Bilirubin $it mg/dL") }
                snap.inr?.takeIf { it >= 1.5 }?.let { add("INR $it") }
                snap.platelets?.takeIf { it < 150.0 }?.let { add("Platelets $it k/µL") }
                snap.gcs?.takeIf { it <= 14.0 }?.let { add("GCS ${it.toInt()}/15") }
                snap.creatinine?.takeIf { it >= 1.5 }?.let { add("Creatinine $it mg/dL") }
                if (containsAny(obj, "asterixis", "encephalopathy", "confused", "ammonia", "تخليط", "ارتعاش")) {
                    add(if (isArabic) "علامات اعتلال دماغي كبدي" else "Hepatic encephalopathy signs")
                }
            }
            if (clues.size >= 2) {
                val (roleEn, roleAr) = roleFor("aclf", "hepatic failure", "encephalopathy", "فشل كبدي")
                list.add(
                    CandidateDifferentialOption(
                        id = "aclf",
                        titleEn = "Acute-on-Chronic Liver Failure (ACLF) / Hepatic Encephalopathy",
                        titleAr = "الفشل الكبدي الحاد على المزمن (ACLF) والاعتلال الدماغي",
                        chipLabelEn = "Acute-on-Chronic Liver Failure",
                        chipLabelAr = "الفشل الكبدي الحاد على المزمن (ACLF)",
                        trackRoleEn = roleEn,
                        trackRoleAr = roleAr,
                        alignmentScore = 6 + clues.size * 2,
                        urgencyLevel = if ((snap.gcs ?: 15.0) <= 12.0 || (snap.inr ?: 1.0) >= 2.0) SafetyAlertLevel.URGENT else SafetyAlertLevel.CAUTION,
                        clinicalRationaleEn = "Acute hepatic/extrahepatic insult (infection, GI bleed, hepatotoxins) on cirrhosis precipitates systemic inflammation, hyperbilirubinemia, synthetic coagulopathy (INR >= 1.5), hyperammonemia, and multi-organ failure.",
                        clinicalRationaleAr = "محرض حاد (عدوى، نزف هضمي، سموم دوائية) فوق تليف كبدي مزمن يؤدي إلى فشل التصنيع الكبدي (ارتفاع INR واليرقان)، تراكم الأمونيا بالاعتلال الدماغي، وقصور أعضاء متعدد.",
                        patientClues = clues,
                        ruleInRuleOutPlanEn = listOf(
                            "Calculate MELD-Na & CLIF-C ACLF organ failure score (Liver, Kidney, Brain, Coagulation, Circulation, Lungs).",
                            "Screen all precipitants: diagnostic paracentesis, blood/urine cultures, drug/acetaminophen toxicology, GI bleed check.",
                            "Protect airway if GCS <= 8; start Lactulose + Rifaximin for HE and N-Acetylcysteine if toxin/ALF suspected."
                        ),
                        ruleInRuleOutPlanAr = listOf(
                            "حساب MELD-Na ومقياس CLIF-C ACLF لتحديد عدد الأعضاء المتأثرة (الكبد، الكلى، الدماغ، التخثر، الدورة الدموية، الرئة).",
                            "تحري كافة المحرضات: بزل الاستسقاء، مزارع الدم والبول، نفي السمية الدوائية/الباراسيتامول، ونفي النزف الهضمي.",
                            "حماية مجرى الهواء عند GCS <= 8؛ والبدء بـ Lactulose + Rifaximin للاعتلال الدماغي وN-Acetylcysteine عند الاشتباه بسمية كبدية."
                        ),
                        explorerQuery = "Acute-on-Chronic Liver Failure",
                        vaultSearchKeywords = listOf("liver failure", "hepatic encephalopathy", "cirrhosis", "ACLF"),
                        drugSearchKeywords = listOf("acetylcysteine", "norepinephrine", "meropenem")
                    )
                )
            }
        }

        // 5. ARDS / Severe Hypoxemic Respiratory Failure
        val hasBilateralInfiltrates = containsAny(obj, "bilateral", "infiltrate", "opacit", "edema", "ards", "ارتشاح", "ثنائي", "عتامة")
        if ((snap.pfRatio != null && snap.pfRatio <= 300.0) || ((snap.spo2 ?: 100.0) < 90.0 && hasBilateralInfiltrates) || (snap.peep != null && snap.peep >= 8.0 && (snap.pfRatio ?: 400.0) <= 300.0)) {
            val clues = buildList {
                snap.pfRatio?.let { add("PaO2/FiO2 ${it.toInt()} mmHg") }
                snap.pao2?.let { add("PaO2 $it mmHg") }
                snap.spo2?.takeIf { it < 92.0 }?.let { add("SpO2 $it%") }
                snap.peep?.let { add("PEEP $it cmH2O") }
                if (hasBilateralInfiltrates) add(if (isArabic) "ارتشاحات رئوية ثنائية بالتصوير" else "Bilateral pulmonary infiltrates on imaging")
            }
            val (roleEn, roleAr) = roleFor("ards", "hypoxemic", "ضائقة تنفسية")
            list.add(
                CandidateDifferentialOption(
                    id = "ards",
                    titleEn = "Acute Respiratory Distress Syndrome (ARDS)",
                    titleAr = "متلازمة الضائقة التنفسية الحادة (ARDS)",
                    chipLabelEn = "ARDS (Berlin Criteria)",
                    chipLabelAr = "متلازمة الضائقة التنفسية (ARDS)",
                    trackRoleEn = roleEn,
                    trackRoleAr = roleAr,
                    alignmentScore = 6 + clues.size * 2,
                    urgencyLevel = if ((snap.pfRatio ?: 300.0) <= 200.0 || (snap.spo2 ?: 100.0) < 88.0) SafetyAlertLevel.URGENT else SafetyAlertLevel.CAUTION,
                    clinicalRationaleEn = "Alveolar-capillary barrier injury produces protein-rich non-cardiogenic pulmonary edema, derecruitment/shunting, decreased compliance, and refractory hypoxemia (PaO2/FiO2 <= 300 mmHg).",
                    clinicalRationaleAr = "أذية الحاجز السنخي الشعري تسبب وذمة رئوية التهابية غير قلبية وانخماصاً سنخياً وتحويلة داخل رئوية، مما يخفض مطاوعة الرئة ونسبة PaO2/FiO2 <= 300 mmHg.",
                    patientClues = clues,
                    ruleInRuleOutPlanEn = listOf(
                        "Verify Berlin / ESICM 2024 criteria: acute <= 7 days, bilateral opacities, exclude pure hydrostatic heart failure via Echo/BNP.",
                        "Enforce lung-protective ventilation: Vt 4–6 mL/kg PBW, Pplat <= 30 cmH2O, Driving Pressure <= 15 cmH2O.",
                        "Initiate Prone Positioning >= 16h/day if PaO2/FiO2 < 150 mmHg."
                    ),
                    ruleInRuleOutPlanAr = listOf(
                        "تطبيق معايير Berlin / ESICM 2024: بداية حادة <= 7 أيام، ارتشاحات ثنائية، ونفي قصور القلب المعزول عبر Echo/BNP.",
                        "التهوية الحامية للرئة: Vt 4–6 mL/kg من الوزن المثالي، Pplat <= 30 cmH2O، وضغط الدفع <= 15 cmH2O.",
                        "وضعية الانبطاح >= 16 ساعة/يوم عند هبوط PaO2/FiO2 < 150 mmHg."
                    ),
                    explorerQuery = "ARDS",
                    vaultSearchKeywords = listOf("ards", "acute respiratory distress", "ventilation"),
                    drugSearchKeywords = listOf("propofol", "dexmedetomidine", "midazolam", "norepinephrine")
                )
            )
        }

        // 6. Acute Hypercapnic Respiratory Failure / COPD Exacerbation
        if ((snap.ph != null && snap.ph < 7.35 && snap.paco2 != null && snap.paco2 > 45.0) ||
            ((snap.paco2 ?: 40.0) >= 50.0 && containsAny(obj, "copd", "smoke", "smoking", "emphysema", "wheez", "hypercapn", "انسداد رئوي", "تدخين"))
        ) {
            val clues = buildList {
                snap.ph?.let { add("pH $it") }
                snap.paco2?.let { add("PaCO2 $it mmHg") }
                snap.hco3?.let { add("HCO3 $it mEq/L") }
                snap.spo2?.let { add("SpO2 $it%") }
                if (containsAny(obj, "copd", "emphysema", "wheez", "انسداد رئوي", "صفير")) add(if (isArabic) "علامات انسداد هوائي / COPD" else "Airflow obstruction / COPD history")
            }
            val (roleEn, roleAr) = roleFor("copd", "hypercapnic", "انسداد رئوي")
            list.add(
                CandidateDifferentialOption(
                    id = "hypercapnic_copd",
                    titleEn = "Acute Hypercapnic Respiratory Failure / COPD Exacerbation",
                    titleAr = "الفشل التنفسي مفرط ثاني أكسيد الكربون / تفاقم COPD",
                    chipLabelEn = "Hypercapnic Resp Failure / COPD",
                    chipLabelAr = "فشل تنفسي احتباسي / COPD",
                    trackRoleEn = roleEn,
                    trackRoleAr = roleAr,
                    alignmentScore = 6 + clues.size * 2,
                    urgencyLevel = if ((snap.ph ?: 7.4) < 7.25 || (snap.gcs ?: 15.0) <= 12.0) SafetyAlertLevel.URGENT else SafetyAlertLevel.CAUTION,
                    clinicalRationaleEn = "Expiratory airflow limitation and dynamic hyperinflation increase dead space and respiratory muscle fatigue, leading to CO2 retention (PaCO2 > 45 mmHg) and respiratory acidosis (pH < 7.35).",
                    clinicalRationaleAr = "تضيق المسالك الزفيري وفرط الانتفاخ الديناميكي يرفعان الحيز الميت ويُجهدان العضلات التنفسية، مما يسبب احتباس CO2 وحماضاً تنفسياً.",
                    patientClues = clues,
                    ruleInRuleOutPlanEn = listOf(
                        "Assess NIV (BiPAP) candidacy immediately if pH 7.25–7.35 without contraindication (mask tolerance, protected airway).",
                        "Target controlled SpO2 88–92% (avoid hyperoxia-induced hypercapnia) + inhaled SABA/SAMA + systemic steroid.",
                        "Obtain CXR/cultures to exclude pneumonia or pneumothorax as exacerbation trigger."
                    ),
                    ruleInRuleOutPlanAr = listOf(
                        "تقييم البدء الفوري بالتهوية غير الباضعة BiPAP عند pH بين 7.25–7.35 مع وعي مناسب.",
                        "استهداف أكسجة مضبوطة SpO2 88–92% مع موسعات القصبات المستنشقة والكورتيكوستيرويد.",
                        "إجراء CXR ومزارع لاستبعاد ذات الرئة أو استرواح الصدر كمحفّز للتفاقم."
                    ),
                    explorerQuery = "COPD Exacerbation",
                    vaultSearchKeywords = listOf("copd", "hypercapnic", "respiratory acidosis"),
                    drugSearchKeywords = listOf("salbutamol", "ipratropium", "budesonide", "magnesium")
                )
            )
        }

        // 7. Acute Severe Asthma / Status Asthmaticus
        if (containsAny(obj, "asthma", "wheez", "status asthmaticus", "bronchospasm", "ربو", "أزيز") &&
            ((snap.rr ?: 0.0) >= 24.0 || (snap.spo2 ?: 100.0) < 93.0 || (snap.paco2 ?: 0.0) >= 42.0 || (snap.hr ?: 0.0) >= 110.0)
        ) {
            val clues = buildList {
                if (containsAny(obj, "asthma", "wheez", "ربو", "أزيز")) add(if (isArabic) "تاريخ ربو / أزيز صدري" else "Asthma / bronchospasm signs")
                snap.rr?.takeIf { it >= 24.0 }?.let { add("RR ${it.toInt()} /min") }
                snap.hr?.takeIf { it >= 110.0 }?.let { add("HR ${it.toInt()} bpm") }
                snap.spo2?.takeIf { it < 94.0 }?.let { add("SpO2 $it%") }
                snap.paco2?.takeIf { it >= 42.0 }?.let { add("Normal/Rising PaCO2 $it mmHg (warning)") }
            }
            val (roleEn, roleAr) = roleFor("asthma", "status asthmaticus", "ربو")
            list.add(
                CandidateDifferentialOption(
                    id = "acute_asthma",
                    titleEn = "Acute Severe Asthma / Status Asthmaticus",
                    titleAr = "نوبة الربو الحادة الشديدة (Status Asthmaticus)",
                    chipLabelEn = "Status Asthmaticus",
                    chipLabelAr = "نوبة الربو الحادة الشديدة",
                    trackRoleEn = roleEn,
                    trackRoleAr = roleAr,
                    alignmentScore = 6 + clues.size * 2,
                    urgencyLevel = if ((snap.paco2 ?: 0.0) >= 45.0 || (snap.spo2 ?: 100.0) < 90.0) SafetyAlertLevel.URGENT else SafetyAlertLevel.CAUTION,
                    clinicalRationaleEn = "Acute eosinophilic/bronchospastic airway narrowing creates severe expiratory resistance and air-trapping; a normal or rising PaCO2 in a tachypneic asthmatic signals impending ventilatory fatigue.",
                    clinicalRationaleAr = "تشنج القصبات الحاد واحتباس الهواء يرفعان مقاومة الزفير؛ ويُعد ارتفاع أو حتى اعتدال PaCO2 لدى مريض متسرع التنفس إنذاراً وشيكاً للإرهاق التنفسي.",
                    patientClues = clues,
                    ruleInRuleOutPlanEn = listOf(
                        "Measure PEF/ABG, maintain SpO2 93–95%, give continuous/back-to-back Salbutamol + Ipratropium + IV steroid.",
                        "Give IV Magnesium Sulfate 2 g over 20 min for severe refractory bronchospasm.",
                        "Rule out pneumothorax or anaphylaxis; if intubated use low RR (10–14/min) and long expiratory time (I:E 1:4)."
                    ),
                    ruleInRuleOutPlanAr = listOf(
                        "قياس PEF وABG، استهداف SpO2 93–95%، وإعطاء Salbutamol + Ipratropium متكرر مع كورتيكوستيرويد وريدي.",
                        "إعطاء Magnesium Sulfate 2 g وريدياً خلال 20 دقيقة للنوبات الشديدة المعندة.",
                        "نفي الاسترواح الصدري أو التأق؛ وفي حال التنبيب استخدام معدل تنفس منخفض وزمن زفير طويل لتجنب Auto-PEEP."
                    ),
                    explorerQuery = "Asthma",
                    vaultSearchKeywords = listOf("asthma", "status asthmaticus", "bronchospasm"),
                    drugSearchKeywords = listOf("salbutamol", "ipratropium", "magnesium", "epinephrine", "budesonide")
                )
            )
        }

        // 8. Acute Decompensated Heart Failure / Cardiogenic Pulmonary Edema
        if ((snap.bnp != null && snap.bnp >= 300.0) ||
            containsAny(obj, "orthopnea", "jvd", "crackles", "pulmonary edema", "heart failure", "reduced ef", "ejection fraction", "وذمة رئوية", "فشل قلب", "خراخر")
        ) {
            val clues = buildList {
                snap.bnp?.takeIf { it >= 300.0 }?.let { add("BNP/NT-proBNP $it pg/mL") }
                if (containsAny(obj, "orthopnea", "jvd", "crackles", "pulmonary edema", "echo", "ef")) {
                    add(if (isArabic) "علامات احتقان رئوي / وذمة / إيكو" else "Pulmonary congestion / Echo findings")
                }
                snap.spo2?.takeIf { it < 92.0 }?.let { add("SpO2 $it%") }
                snap.creatinine?.takeIf { it >= 1.5 }?.let { add("Creatinine $it mg/dL (cardiorenal)") }
            }
            if (clues.isNotEmpty()) {
                val (roleEn, roleAr) = roleFor("heart failure", "pulmonary edema", "فشل القلب", "وذمة رئوية")
                list.add(
                    CandidateDifferentialOption(
                        id = "decompensated_hf",
                        titleEn = "Acute Decompensated Heart Failure / Cardiogenic Pulmonary Edema",
                        titleAr = "قصور القلب الحاد اللا معاوض / الوذمة الرئوية القلبية",
                        chipLabelEn = "Decompensated Heart Failure",
                        chipLabelAr = "قصور القلب الحاد / الوذمة الرئوية",
                        trackRoleEn = roleEn,
                        trackRoleAr = roleAr,
                        alignmentScore = 6 + clues.size * 2,
                        urgencyLevel = if ((snap.spo2 ?: 100.0) < 90.0 || (snap.sbp ?: 110.0) < 90.0) SafetyAlertLevel.URGENT else SafetyAlertLevel.CAUTION,
                        clinicalRationaleEn = "Elevated left ventricular filling pressure transmits backwards into pulmonary capillaries, causing hydrostatic alveolar flooding (high BNP, bilateral crackles/Kerley lines) and hypoxemia.",
                        clinicalRationaleAr = "ارتفاع ضغط امتلاء البطين الأيسر ينعكس على الشعيرات الرئوية محدثاً وذمة سنخية هيدروستاتيكية وارتفاع BNP ونقص أكسجة.",
                        patientClues = clues,
                        ruleInRuleOutPlanEn = listOf(
                            "Obtain bedside Echocardiogram (EF, valve function, IVC) + serial BNP/Troponin to rule out ACS trigger.",
                            "Differentiate wet-warm (IV Nitroglycerin + loop diuretic + CPAP/NIV) vs wet-cold cardiogenic shock (Dobutamine/Norepinephrine).",
                            "Monitor hourly urine output, serum K+/Mg2+, and renal trajectory."
                        ),
                        ruleInRuleOutPlanAr = listOf(
                            "إجراء إيكو قلب بجانب السرير (EF والصمامات) مع Troponin لاستبعاد احتشاء عضلة القلب كمحرّض.",
                            "تمييز النمط الرطب-الدافئ (Nitroglycerin + مدرات + CPAP) عن الصدمة القلبية (Dobutamine/Norepinephrine).",
                            "مراقبة نتاج البول بالساعة والشوارد والكرياتينين."
                        ),
                        explorerQuery = "Heart Failure",
                        vaultSearchKeywords = listOf("heart failure", "pulmonary edema", "cardiogenic"),
                        drugSearchKeywords = listOf("nitroglycerin", "dobutamine", "norepinephrine", "amiodarone")
                    )
                )
            }
        }

        // 9. Acute Coronary Syndrome (ACS) / ST-Elevation Myocardial Infarction (STEMI)
        val hasEcgElevation = containsAny(obj, "st elevation", "st-elevation", "st_elevation", "stemi") ||
            (containsAny(obj, "elevation") && containsAny(obj, "st", "ecg", "lead", "تخطيط"))
        val isAcs = (snap.troponin != null && snap.troponin > 14.0) ||
            hasEcgElevation ||
            com.example.core.search.MedicalSearchAccelerator.isAcsOrMyocardialInfarction(obj) ||
            com.example.core.search.MedicalSearchAccelerator.isAcsOrMyocardialInfarction(prelimLower) ||
            containsAny(obj, "chest pain", "angina", "ischemia", "ألم صدري", "ذبحة", "جلطة")

        if (isAcs) {
            val clues = buildList {
                snap.troponin?.takeIf { it > 14.0 }?.let { add("Troponin $it ng/L (critical elevation)") }
                if (hasEcgElevation) {
                    add(if (isArabic) "علامات تخطيط ST-elevation صريحة" else "ST-elevation on ECG confirmed")
                } else if (containsAny(obj, "chest pain", "angina", "stemi", "nstemi", "ألم صدري", "maycardi", "infraction")) {
                    add(if (isArabic) "ألم صدري إقفاري / اشتباه جلطة قلبية" else "Ischemic chest pain / myocardial necrosis signs")
                }
                snap.hr?.takeIf { it >= 100.0 || it <= 50.0 }?.let { add("HR ${it.toInt()} bpm") }
                snap.map?.takeIf { it < 65.0 }?.let { add("MAP ${it.toInt()} mmHg") }
            }
            val (roleEn, roleAr) = roleFor("acs", "myocardial infarction", "stemi", "nstemi", "احتشاء", "maycardi")
            list.add(
                CandidateDifferentialOption(
                    id = "acs",
                    titleEn = "Acute Coronary Syndrome (ACS) / ST-Elevation Myocardial Infarction (STEMI)",
                    titleAr = "متلازمة الشريان التاجي الحادة (ACS) واحتشاء صاعد ST (STEMI)",
                    chipLabelEn = "STEMI / Acute Coronary Syndrome",
                    chipLabelAr = "احتشاء عضلة القلب (STEMI / ACS)",
                    trackRoleEn = if (com.example.core.search.MedicalSearchAccelerator.isAcsOrMyocardialInfarction(prelimLower)) "Primary Impression Alignment" else roleEn,
                    trackRoleAr = if (com.example.core.search.MedicalSearchAccelerator.isAcsOrMyocardialInfarction(prelimLower)) "متوافق مع الانطباع المبدئي" else roleAr,
                    alignmentScore = 14 + clues.size * 2,
                    urgencyLevel = SafetyAlertLevel.URGENT,
                    clinicalRationaleEn = "Harrison Ch. 275 & ESC STEMI Protocol: Acute coronary plaque disruption and thrombotic occlusion produce transmural myocardial ischemia and necrosis, confirmed by ST-elevation and/or marked Troponin elevation (> 14 ng/L).",
                    clinicalRationaleAr = "كبسولة هاريسون (الفصل 275) وإرشادات ESC: تمزق عصيدة تاجية وتخثر كامل يحدث إقفاراً ونخراً عبر جدار العضلة القلبية مؤكداً بارتفاع وصلة ST و/أو التروبونين (> 14 ng/L).",
                    patientClues = clues,
                    ruleInRuleOutPlanEn = listOf(
                        "Immediate Emergency Pharmacotherapy (Harrison Ch. 275): Aspirin 300 mg chewed stat + Ticagrelor 180 mg (or Clopidogrel 600 mg) + IV Unfractionated Heparin or Enoxaparin + Atorvastatin 80 mg stat.",
                        "Sublingual Nitroglycerin 0.4 mg SL (CRITICAL WARNING: Contraindicated if SBP < 90 mmHg, HR < 50 bpm, or suspected RV infarction / inferior STEMI).",
                        "Life-Saving Reperfusion Timeline: Emergency Primary PCI within <= 90 minutes (Door-to-Balloon), or IV thrombolysis within <= 30 min if PCI unavailable.",
                        "Authoritative Citation: Harrison's Principles of Internal Medicine 21st Ed, Chapter 275 (ST-Segment Elevation Myocardial Infarction)."
                    ),
                    ruleInRuleOutPlanAr = listOf(
                        "الإسعاف الدوائي الفوري (هاريسون الفصل 275): أسبرين 300 ملغ مضغ فوراً + تيكاجريلور 180 ملغ (أو بلافيكس 600 ملغ) + هيبارين وريدي أو إنوكسابارين + أتورفاستاتين 80 ملغ فوراً.",
                        "نيتروغليسرين تحت اللسان (تحذير صارم: ممنوع إذا كان الضغط الانقباضي < 90 مم زئبق أو اشتباه احتشاء بطين أيمن أو استخدام مثبطات PDE5).",
                        "مسار إنقاذ الحياة الزمني: قسطرة إسعافية عاجلة (Primary PCI) خلال <= 90 دقيقة (Door-to-Balloon).",
                        "المرجع الموثق: Harrison's Principles of Internal Medicine 21st Ed, Chapter 275."
                    ),
                    explorerQuery = "ST-Elevation Myocardial Infarction",
                    vaultSearchKeywords = listOf("stemi", "myocardial infarction", "coronary", "troponin", "harrison"),
                    drugSearchKeywords = listOf("aspirin", "ticagrelor", "clopidogrel", "heparin", "enoxaparin", "atorvastatin", "nitroglycerin")
                )
            )
        }

        // 10. Pulmonary Embolism (PE)
        if ((snap.ddimer != null && snap.ddimer >= 0.5) ||
            containsAny(obj, "pulmonary embolism", "dvt", "pleuritic", "hemoptysis", "rv strain", "انصمام رئوي", "جلطة")
        ) {
            val clues = buildList {
                snap.ddimer?.takeIf { it >= 0.5 }?.let { add("D-dimer $it mg/L FEU") }
                snap.hr?.takeIf { it >= 100.0 }?.let { add("Tachycardia HR ${it.toInt()} bpm") }
                snap.spo2?.takeIf { it < 94.0 }?.let { add("Hypoxemia SpO2 $it%") }
                if (containsAny(obj, "pleuritic", "dvt", "hemoptysis", "rv strain", "انصمام")) {
                    add(if (isArabic) "ألم جنبي / علامات DVT أو إجهاد بطين أيمن" else "Pleuritic / DVT / RV strain signs")
                }
            }
            if (clues.size >= 2 || containsAny(obj, "pulmonary embolism", "انصمام رئوي")) {
                val (roleEn, roleAr) = roleFor("pulmonary embolism", "pe", "انصمام رئوي")
                list.add(
                    CandidateDifferentialOption(
                        id = "pulmonary_embolism",
                        titleEn = "Acute Pulmonary Embolism (PE)",
                        titleAr = "الانصمام الرئوي الحاد (Pulmonary Embolism)",
                        chipLabelEn = "Pulmonary Embolism (PE)",
                        chipLabelAr = "الانصمام الرئوي الحاد (PE)",
                        trackRoleEn = roleEn,
                        trackRoleAr = roleAr,
                        alignmentScore = 5 + clues.size * 2,
                        urgencyLevel = if ((snap.sbp ?: 110.0) < 90.0 || (snap.spo2 ?: 100.0) < 88.0) SafetyAlertLevel.URGENT else SafetyAlertLevel.CAUTION,
                        clinicalRationaleEn = "Thromboembolic occlusion of pulmonary arteries sharply raises pulmonary vascular resistance, causing dead-space hypoxemia, tachycardia, and potential acute RV failure.",
                        clinicalRationaleAr = "انسداد الشرايين الرئوية بالخثرة يرفع المقاومة الوعائية الرئوية فجأة ويُحدث تسرع قلب ونقص أكسجة مع خطر قصور البطين الأيمن الحاد.",
                        patientClues = clues,
                        ruleInRuleOutPlanEn = listOf(
                            "Apply Wells / Geneva pretest score; perform CT Pulmonary Angiography (CTPA) if hemodynamically stable.",
                            "Perform bedside Echo to check RV strain (McConnell sign / TAPSE) & Troponin/BNP risk stratification.",
                            "Assess anticoagulation safety (check platelets, INR, CrCl) or thrombolysis if massive PE with shock."
                        ),
                        ruleInRuleOutPlanAr = listOf(
                            "تطبيق مقياس Wells وإجراء تصوير شرايين الرئة المقطعي CTPA إذا كان الضغط مستقراً.",
                            "إيكو قلب بجانب السرير لتقييم إجهاد البطين الأيمن مع Troponin/BNP.",
                            "التحقق من سلامة التمييع (الصفائح، INR، تصفية الكرياتينين) أو حالّات الخثرة في الصدمة."
                        ),
                        explorerQuery = "Pulmonary Embolism",
                        vaultSearchKeywords = listOf("pulmonary embolism", "thromboembolism", "d-dimer"),
                        drugSearchKeywords = listOf("norepinephrine", "protamine", "dobutamine")
                    )
                )
            }
        }

        // 11. Diabetic Ketoacidosis (DKA) / High-Anion-Gap Metabolic Acidosis
        if (((snap.glucose ?: 0.0) >= 250.0 && ((snap.ph ?: 7.4) < 7.35 || (snap.hco3 ?: 24.0) < 18.0 || (snap.anionGap ?: 10.0) > 12.0)) ||
            ((snap.anionGap ?: 0.0) >= 14.0 && (snap.ph ?: 7.4) < 7.35)
        ) {
            val clues = buildList {
                snap.glucose?.takeIf { it >= 250.0 }?.let { add("Glucose $it mg/dL") }
                snap.ph?.takeIf { it < 7.35 }?.let { add("pH $it") }
                snap.hco3?.takeIf { it < 20.0 }?.let { add("HCO3 $it mEq/L") }
                snap.anionGap?.takeIf { it > 12.0 }?.let { add("Anion Gap ${String.format(Locale.US, "%.1f", it)} mEq/L") }
                snap.potassium?.let { add("K+ $it mEq/L") }
            }
            val isDka = (snap.glucose ?: 0.0) >= 250.0 || containsAny(obj, "dka", "ketoacidosis", "ketone", "حماض كيتوني")
            val (roleEn, roleAr) = roleFor("dka", "ketoacidosis", "metabolic acidosis", "حماض")
            list.add(
                CandidateDifferentialOption(
                    id = if (isDka) "dka" else "hagma",
                    titleEn = if (isDka) "Diabetic Ketoacidosis (DKA) / HAGMA" else "High-Anion-Gap Metabolic Acidosis (HAGMA)",
                    titleAr = if (isDka) "الحماض الكيتوني السكري (DKA)" else "الحماض الاستقلابي عالي الفجوة الأنيونية",
                    chipLabelEn = if (isDka) "DKA / Ketoacidosis" else "High-Anion-Gap Acidosis",
                    chipLabelAr = if (isDka) "الحماض الكيتوني السكري (DKA)" else "حماض عالي الفجوة الأنيونية",
                    trackRoleEn = roleEn,
                    trackRoleAr = roleAr,
                    alignmentScore = 6 + clues.size * 2,
                    urgencyLevel = if ((snap.ph ?: 7.4) < 7.20 || (snap.potassium ?: 4.0) < 3.3) SafetyAlertLevel.URGENT else SafetyAlertLevel.CAUTION,
                    clinicalRationaleEn = "Insulin deficiency / unbuffered organic acid accumulation (beta-hydroxybutyrate, lactate, renal anions) consumes serum HCO3- and expands the anion gap > 12 mEq/L.",
                    clinicalRationaleAr = "عوز الإنسولين أو تراكم الأحماض العضوية (الكيتونات أو اللاكتات أو سموم الكلى) يستهلك بيكربونات المصل ويرفع الفجوة الأنيونية فوق 12 mEq/L.",
                    patientClues = clues,
                    ruleInRuleOutPlanEn = listOf(
                        "Check serum beta-hydroxybutyrate, urine ketones, serum osmolality, and corrected Na+.",
                        "Verify K+ >= 3.3 mEq/L prior to IV regular insulin (0.1 units/kg/hr) + aggressive isotonic fluid resuscitation.",
                        "Monitor hourly glucose, q2–4h electrolytes & venous pH until Anion Gap <= 12 mEq/L."
                    ),
                    ruleInRuleOutPlanAr = listOf(
                        "فحص بيتا هيدروكسي بوتيرات المصل، كيتونات البول، الأسمولية، والصوديوم المصحح.",
                        "التأكد من K+ >= 3.3 mEq/L قبل تسريب الإنسولين الوريدي 0.1 U/kg/hr مع تعويض السوائل الوريدية.",
                        "مراقبة السكر كل ساعة والشوارد وpH كل 2–4 ساعات حتى انغلاق الفجوة الأنيونية <= 12."
                    ),
                    explorerQuery = if (isDka) "Diabetic Ketoacidosis" else "Metabolic Acidosis",
                    vaultSearchKeywords = listOf("ketoacidosis", "diabetes", "metabolic acidosis"),
                    drugSearchKeywords = listOf("epinephrine", "norepinephrine")
                )
            )
        }

        // 12. Severe Pneumonia / Lower Respiratory Infection (CAP / HAP / VAP)
        if ((hasInfectionSignals || containsAny(obj, "sputum", "cough", "consolidation", "infiltrate", "pneumonia", "vap", "سعال", "بلغم", "ذات رئة")) &&
            (containsAny(obj, "consolidation", "infiltrate", "pneumonia", "sputum", "vap", "ذات رئة", "تكثف", "بلغم") ||
                input.labSputumCulture.isNotBlank() ||
                ((snap.rr ?: 0.0) >= 22.0 && (snap.spo2 ?: 100.0) < 94.0))
        ) {
            val clues = buildList {
                snap.temp?.takeIf { it >= 38.0 || it < 36.0 }?.let { add("Temp $it °C") }
                snap.wbc?.takeIf { it >= 11.0 || it < 4.0 }?.let { add("WBC $it x10³/µL") }
                snap.pct?.takeIf { it >= 0.25 }?.let { add("PCT $it ng/mL") }
                snap.spo2?.takeIf { it < 94.0 }?.let { add("SpO2 $it%") }
                if (input.chestXray.isNotBlank() || input.ctFindings.isNotBlank()) add(if (isArabic) "موجودات شعاعية بالصدر" else "Chest imaging abnormality")
                if (input.labSputumCulture.isNotBlank()) add(if (isArabic) "زرع تنفسي مُسجَّل" else "Respiratory culture noted")
            }
            if (clues.size >= 2) {
                val (roleEn, roleAr) = roleFor("pneumonia", "vap", "ذات رئة")
                list.add(
                    CandidateDifferentialOption(
                        id = "pneumonia",
                        titleEn = "Severe Pneumonia / Ventilator-Associated Pneumonia",
                        titleAr = "ذات الرئة الشديدة (CAP / HAP / VAP)",
                        chipLabelEn = "Severe Pneumonia (CAP/VAP)",
                        chipLabelAr = "ذات الرئة الشديدة (Pneumonia)",
                        trackRoleEn = roleEn,
                        trackRoleAr = roleAr,
                        alignmentScore = 5 + clues.size * 2,
                        urgencyLevel = if ((snap.spo2 ?: 100.0) < 90.0 || (snap.map ?: 80.0) < 65.0) SafetyAlertLevel.URGENT else SafetyAlertLevel.CAUTION,
                        clinicalRationaleEn = "Alveolar infection triggers neutrophilic consolidation and V/Q mismatch, causing fever, leukocytosis/high PCT, focal imaging opacities, and hypoxemia.",
                        clinicalRationaleAr = "العدوى السنخية تسبب تكثفاً التهابياً واختلال التهوية/التروية V/Q، مما يفسر الحمى وارتفاع WBC/PCT والارتشاحات ونقص الأكسجة.",
                        patientClues = clues,
                        ruleInRuleOutPlanEn = listOf(
                            "Obtain portable CXR, blood cultures x2, and respiratory/sputum culture or endotracheal aspirate.",
                            "Score CURB-65 / ATS severe CAP criteria; initiate Mandell-guided empiric antibiotics tailored to CrCl.",
                            "De-escalate antimicrobials at 48–72h based on culture and serial procalcitonin."
                        ),
                        ruleInRuleOutPlanAr = listOf(
                            "إجراء صورة صدر CXR ومزرعتَي دم ومزرعة بلغم/رشف رغامي.",
                            "تقييم شدة الحالة (CURB-65 / ATS) والبدء بمضاد حيوي موجه حسب Mandell مع ضبط الجرعة لـ CrCl.",
                            "تقليص طيف المضادات عند 48–72 ساعة وفق نتيجة المزرعة وPCT."
                        ),
                        explorerQuery = "Pneumonia",
                        vaultSearchKeywords = listOf("pneumonia", "ventilator-associated", "mandell"),
                        drugSearchKeywords = listOf("piperacillin", "vancomycin", "meropenem", "cefepime")
                    )
                )
            }
        }

        // 13. Acute Kidney Injury (AKI) & Severe Hyperkalemia (independent of cirrhosis)
        if (!hasLiverContext && ((snap.creatinine ?: 0.0) >= 1.5 || (snap.potassium ?: 0.0) >= 5.5 || (snap.bun ?: 0.0) >= 30.0)) {
            val clues = buildList {
                snap.creatinine?.takeIf { it >= 1.5 }?.let { add("Creatinine $it mg/dL") }
                snap.crCl?.let { add("CrCl ${String.format(Locale.US, "%.1f", it)} mL/min") }
                snap.potassium?.takeIf { it >= 5.5 }?.let { add("K+ $it mEq/L") }
                snap.bun?.takeIf { it >= 30.0 }?.let { add("BUN $it mg/dL") }
            }
            val (roleEn, roleAr) = roleFor("aki", "kidney", "renal", "hyperkalemia", "كلوي")
            list.add(
                CandidateDifferentialOption(
                    id = "aki_hyperkalemia",
                    titleEn = "Acute Kidney Injury (AKI) / Electrolyte Emergency",
                    titleAr = "إصابة الكلى الحادة (AKI) واضطراب الشوارد",
                    chipLabelEn = "AKI / Hyperkalemia",
                    chipLabelAr = "قصور كلوي حاد / فرط بوتاسيوم",
                    trackRoleEn = roleEn,
                    trackRoleAr = roleAr,
                    alignmentScore = 5 + clues.size * 2,
                    urgencyLevel = if ((snap.potassium ?: 0.0) >= 6.0 || (snap.creatinine ?: 0.0) >= 3.0) SafetyAlertLevel.URGENT else SafetyAlertLevel.CAUTION,
                    clinicalRationaleEn = "Abrupt GFR drop impairs renal potassium, acid, and drug clearance, risking fatal ventricular arrhythmias (K+ >= 6.0) and antibiotic/ICU drug toxicity.",
                    clinicalRationaleAr = "الهبوط المفاجئ في الترشيح الكلوي يعطّل طرح البوتاسيوم والأحماض والأدوية، مما يرفع خطر اضطراب النظم القلبي والسمية الدوائية.",
                    patientClues = clues,
                    ruleInRuleOutPlanEn = listOf(
                        "Obtain immediate 12-lead ECG if K+ >= 5.5 mEq/L; give IV Calcium Gluconate if peaked T/QRS changes.",
                        "Perform renal ultrasound (rule out obstruction), urinalysis/microscopy, and review nephrotoxins.",
                        "Adjust ALL renally cleared drugs (Vancomycin, Meropenem, Cefepime, Gentamicin) to current CrCl."
                    ),
                    ruleInRuleOutPlanAr = listOf(
                        "تخطيط قلب عاجل عند K+ >= 5.5 وإعطاء غلوكونات الكالسيوم وريدياً عند أي تغير تخطيطي.",
                        "إيكو كلى لاستبعاد الانسداد + تحليل بول + مراجعة الأدوية السامة للكلية.",
                        "تعديل جرعات جميع الأدوية الكلوية (Vancomycin, Meropenem, Cefepime, Gentamicin) وفق CrCl."
                    ),
                    explorerQuery = "Acute Kidney Injury",
                    vaultSearchKeywords = listOf("acute kidney injury", "renal failure", "hyperkalemia"),
                    drugSearchKeywords = listOf("vancomycin", "meropenem", "cefepime", "gentamicin")
                )
            )
        }

        // 14. Sepsis-Induced Coagulopathy / DIC
        if (((snap.platelets ?: 200.0) < 100.0 && (snap.inr ?: 1.0) >= 1.4) ||
            ((snap.ddimer ?: 0.0) >= 2.0 && (snap.platelets ?: 200.0) < 120.0)
        ) {
            val clues = buildList {
                snap.platelets?.takeIf { it < 120.0 }?.let { add("Platelets $it k/µL") }
                snap.inr?.takeIf { it >= 1.4 }?.let { add("INR $it") }
                snap.aptt?.takeIf { it >= 40.0 }?.let { add("aPTT $it s") }
                snap.ddimer?.takeIf { it >= 1.5 }?.let { add("D-dimer $it mg/L") }
            }
            val (roleEn, roleAr) = roleFor("dic", "coagulopathy", "تخثر")
            list.add(
                CandidateDifferentialOption(
                    id = "dic_coagulopathy",
                    titleEn = "Disseminated Intravascular Coagulation (DIC) / Coagulopathy",
                    titleAr = "التخثر المنتثر داخل الأوعية (DIC) / اعتلال التخثر",
                    chipLabelEn = "DIC / Coagulopathy",
                    chipLabelAr = "اعتلال التخثر / DIC",
                    trackRoleEn = roleEn,
                    trackRoleAr = roleAr,
                    alignmentScore = 5 + clues.size * 2,
                    urgencyLevel = if ((snap.platelets ?: 100.0) < 50.0 || (snap.inr ?: 1.0) >= 2.0) SafetyAlertLevel.URGENT else SafetyAlertLevel.CAUTION,
                    clinicalRationaleEn = "Systemic microvascular thrombin activation consumes platelets and clotting factors while fibrinolysis elevates D-dimer, risking both thrombosis and severe hemorrhage.",
                    clinicalRationaleAr = "تنشيط التخثر المجهري المنتشر يستهلك الصفيحات وعوامل التخثر ويرفع D-dimer، مما يعرّض المريض للنزف والجلطات الدقيقة.",
                    patientClues = clues,
                    ruleInRuleOutPlanEn = listOf(
                        "Calculate ISTH DIC score (Platelets, D-dimer, PT/INR, Fibrinogen) + peripheral blood smear for schistocytes.",
                        "Treat underlying trigger (sepsis, liver failure, trauma) aggressively; avoid invasive lines without coag correction."
                    ),
                    ruleInRuleOutPlanAr = listOf(
                        "حساب نقاط ISTH DIC (الصفائح، D-dimer، INR، الفيبرينوجين) ولطاخة دم محيطية.",
                        "معالجة المسبب الأساسي فوراً وتصحيح التخثر قبل الإجراءات الباضعة."
                    ),
                    explorerQuery = "Disseminated Intravascular Coagulation",
                    vaultSearchKeywords = listOf("coagulopathy", "disseminated intravascular coagulation", "thrombocytopenia"),
                    drugSearchKeywords = listOf("meropenem", "protamine", "norepinephrine")
                )
            )
        }

        // 15. Neonatal Respiratory Distress / PPHN (when neonatal context entered)
        if (containsAny(obj, "neonate", "newborn", "preterm", "nicU", "surfactant", "pphn", "hfov", "خدج", "مولود", "حديث ولادة")) {
            val clues = buildList {
                add(if (isArabic) "سياق حديثي الولادة / الخدج" else "Neonatal / Preterm clinical context")
                snap.fio2?.let { add("FiO2 $it") }
                snap.peep?.let { add("PEEP/CPAP $it cmH2O") }
                snap.spo2?.let { add("SpO2 $it%") }
            }
            val (roleEn, roleAr) = roleFor("rds", "pphn", "neonatal", "خدج")
            list.add(
                CandidateDifferentialOption(
                    id = "neonatal_resp",
                    titleEn = "Neonatal Respiratory Distress Syndrome / PPHN",
                    titleAr = "الضائقة التنفسية لحديثي الولادة / فرط الضغط الرئوي PPHN",
                    chipLabelEn = "Neonatal RDS / PPHN",
                    chipLabelAr = "ضائقة الخدج / PPHN",
                    trackRoleEn = roleEn,
                    trackRoleAr = roleAr,
                    alignmentScore = 6 + clues.size * 2,
                    urgencyLevel = SafetyAlertLevel.URGENT,
                    clinicalRationaleEn = "Surfactant deficiency or elevated neonatal pulmonary vascular resistance impairs alveolar stability and right-to-left shunting across ductus/foramen ovale.",
                    clinicalRationaleAr = "عوز السورفاكتانت أو ارتفاع المقاومة الوعائية الرئوية عند المولود يُحدث انخماصاً سنخياً وتحويلة يمنى-يسرى ونقص أكسجة شديداً.",
                    patientClues = clues,
                    ruleInRuleOutPlanEn = listOf(
                        "Compare pre-ductal vs post-ductal SpO2 (> 5–10% gradient suggests PPHN) + neonatal Echo + CXR.",
                        "Evaluate LISA/INSURE surfactant therapy, gentle CPAP/NIPPV, and target pre-ductal SpO2 90–95%."
                    ),
                    ruleInRuleOutPlanAr = listOf(
                        "مقارنة تشبع الأكسجين قبل وبعد القناة الشريانية + إيكو قلب للوليد + صورة صدر.",
                        "تقييم إعطاء السورفاكتانت (LISA/INSURE) والتهوية اللطيفة CPAP واستهداف SpO2 90–95%."
                    ),
                    explorerQuery = "Neonatal Respiratory Distress",
                    vaultSearchKeywords = listOf("neonatal", "surfactant", "pphn", "lisa"),
                    drugSearchKeywords = listOf("gentamicin", "epinephrine", "dopamine")
                )
            )
        }

        return list.sortedWith(
            compareByDescending<CandidateDifferentialOption> { it.urgencyLevel == SafetyAlertLevel.URGENT }
                .thenByDescending { it.alignmentScore }
        ).take(6)
    }
}
