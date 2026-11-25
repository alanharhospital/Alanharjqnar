package com.example.domain.nursing

// 1. Braden Scale (6–23)
enum class BradenRiskLevel {
    VERY_HIGH_RISK,
    HIGH_RISK,
    MODERATE_RISK,
    MILD_RISK,
    NO_RISK
}

data class BradenScaleInput(
    val sensoryPerception: Int,
    val moisture: Int,
    val activity: Int,
    val mobility: Int,
    val nutrition: Int,
    val frictionAndShear: Int
)

data class BradenScaleResult(
    val totalScore: Int,
    val riskLevel: BradenRiskLevel,
    val interpretation: String
)

// 2. Morse Fall Scale (0–125)
enum class MorseAmbulatoryAid(val points: Int) {
    NONE_OR_BEDREST(0),
    CRUTCHES_CANE_WALKER(15),
    FURNITURE(30)
}

enum class MorseGait(val points: Int) {
    NORMAL_BEDREST_IMMOBILE(0),
    WEAK(10),
    IMPAIRED(20)
}

enum class MorseMentalStatus(val points: Int) {
    ORIENTED(0),
    FORGETS_LIMITATIONS(15)
}

enum class MorseRiskLevel {
    LOW_RISK,
    MODERATE_RISK,
    HIGH_RISK
}

data class MorseFallInput(
    val historyOfFalling: Boolean,
    val secondaryDiagnosis: Boolean,
    val ambulatoryAid: MorseAmbulatoryAid,
    val ivTherapyOrHeparinLock: Boolean,
    val gait: MorseGait,
    val mentalStatus: MorseMentalStatus
)

data class MorseFallResult(
    val totalScore: Int,
    val riskLevel: MorseRiskLevel,
    val interpretation: String
)

// 3. Barthel Index (0–100)
enum class BarthelDependenceLevel {
    TOTAL_DEPENDENCE,
    SEVERE_DEPENDENCE,
    MODERATE_DEPENDENCE,
    SLIGHT_DEPENDENCE,
    INDEPENDENT
}

data class BarthelIndexInput(
    val feeding: Int,
    val bathing: Int,
    val grooming: Int,
    val dressing: Int,
    val bowels: Int,
    val bladder: Int,
    val toiletUse: Int,
    val transfers: Int,
    val mobility: Int,
    val stairs: Int
)

data class BarthelIndexResult(
    val totalScore: Int,
    val dependenceLevel: BarthelDependenceLevel,
    val interpretation: String
)

// 4. Pain Scales (FLACC, BPS, PAINAD)
enum class PainSeverityLevel {
    NONE,
    MILD,
    MODERATE,
    SEVERE
}

data class FlaccPainInput(
    val face: Int,
    val legs: Int,
    val activity: Int,
    val cry: Int,
    val consolability: Int
)

data class PainScaleResult(
    val scaleName: String,
    val totalScore: Int,
    val severity: PainSeverityLevel,
    val interpretation: String
)

data class BpsPainInput(
    val facialExpression: Int,
    val upperLimbs: Int,
    val complianceWithVentilation: Int
)

data class PainadInput(
    val breathing: Int,
    val negativeVocalization: Int,
    val facialExpression: Int,
    val bodyLanguage: Int,
    val consolability: Int
)

// 5. Aldrete Score (0–10)
data class AldreteScoreInput(
    val activity: Int,
    val respiration: Int,
    val circulation: Int,
    val consciousness: Int,
    val oxygenation: Int
)

data class AldreteScoreResult(
    val totalScore: Int,
    val dischargeReady: Boolean,
    val interpretation: String
)

// 6. APGAR Score (0–10)
enum class ApgarCondition {
    REASSURING,
    MODERATELY_ABNORMAL,
    LOW_NEEDS_RESUSCITATION
}

data class ApgarScoreInput(
    val appearance: Int,
    val pulse: Int,
    val grimace: Int,
    val activity: Int,
    val respiration: Int
)

data class ApgarScoreResult(
    val totalScore: Int,
    val condition: ApgarCondition,
    val interpretation: String
)

// 7. Respiratory & ICU Assessment Scores
data class RsbiResult(
    val rsbi: Double,
    val weaningSuccessLikely: Boolean,
    val interpretation: String,
    val isValid: Boolean
)

enum class RoxRiskCategory {
    HFNC_SUCCESS_LIKELY,
    BORDERLINE_MONITOR_CLOSELY,
    HIGH_RISK_OF_FAILURE,
    INVALID
}

data class RoxResult(
    val roxIndex: Double,
    val category: RoxRiskCategory,
    val interpretation: String,
    val isValid: Boolean
)

data class RassResult(
    val score: Int,
    val label: String,
    val description: String,
    val wasClamped: Boolean
)

data class CamIcuResult(
    val deliriumPositive: Boolean,
    val label: String,
    val explanation: String
)

data class SilvermanAndersonScore(
    val upperChestMovement: Int,
    val lowerChestRetractions: Int,
    val xiphoidRetractions: Int,
    val nasalFlaring: Int,
    val expiratoryGrunt: Int
) {
    val totalScore: Int
        get() = upperChestMovement.coerceIn(0, 2) +
            lowerChestRetractions.coerceIn(0, 2) +
            xiphoidRetractions.coerceIn(0, 2) +
            nasalFlaring.coerceIn(0, 2) +
            expiratoryGrunt.coerceIn(0, 2)

    val severityLabel: String
        get() = when (totalScore) {
            0 -> "No respiratory distress (0)"
            in 1..3 -> "Mild respiratory distress (1-3)"
            in 4..6 -> "Moderate respiratory distress (4-6)"
            else -> "Severe respiratory distress (7-10)"
        }
}

data class WoodDownesScore(
    val cyanosis: Int,
    val inspiratoryBreathSounds: Int,
    val accessoryMuscleUse: Int,
    val expiratoryWheezing: Int,
    val cerebralFunction: Int
) {
    val totalScore: Int
        get() = cyanosis.coerceIn(0, 2) +
            inspiratoryBreathSounds.coerceIn(0, 2) +
            accessoryMuscleUse.coerceIn(0, 2) +
            expiratoryWheezing.coerceIn(0, 2) +
            cerebralFunction.coerceIn(0, 2)

    val severityLabel: String
        get() = when (totalScore) {
            0 -> "No distress (0)"
            in 1..3 -> "Mild distress (1-3)"
            in 4..7 -> "Moderate distress (4-7)"
            else -> "Severe distress (>= 8)"
        }
}

enum class SbtOutcome {
    READY_AND_TOLERATING,
    NOT_READY_FOR_TRIAL,
    STOP_TRIAL_SAFETY_CRITERIA_MET
}

data class SbtTrialEvaluation(
    val fio2Fraction: Double,
    val peepCmH2o: Double,
    val hemodynamicallyStable: Boolean,
    val adequateMentationAndCough: Boolean,
    val respiratoryRateBpm: Double,
    val spo2Percent: Double,
    val heartRateBpm: Double,
    val systolicBpMmHg: Double,
    val signsOfDistressOrDiaphoresis: Boolean
) {
    val readinessMet: Boolean
        get() = fio2Fraction.isFinite() && fio2Fraction in 0.21..0.50 &&
            peepCmH2o.isFinite() && peepCmH2o in 0.0..8.0 &&
            hemodynamicallyStable &&
            adequateMentationAndCough

    val safetyStopReasons: List<String>
        get() = buildList {
            if (!respiratoryRateBpm.isFinite() || respiratoryRateBpm > 35.0 || respiratoryRateBpm < 8.0) {
                add("Respiratory rate outside safe SBT window (8-35 /min)")
            }
            if (!spo2Percent.isFinite() || spo2Percent < 90.0) {
                add("Hypoxemia during SBT (SpO2 < 90%)")
            }
            if (!heartRateBpm.isFinite() || heartRateBpm > 140.0 || heartRateBpm < 45.0) {
                add("Heart rate instability (< 45 or > 140 bpm)")
            }
            if (!systolicBpMmHg.isFinite() || systolicBpMmHg < 90.0 || systolicBpMmHg > 180.0) {
                add("Systolic BP outside safe window (90-180 mmHg)")
            }
            if (signsOfDistressOrDiaphoresis) {
                add("Clinical distress, agitation, diaphoresis, or paradoxical breathing")
            }
        }

    val outcome: SbtOutcome
        get() = when {
            !readinessMet -> SbtOutcome.NOT_READY_FOR_TRIAL
            safetyStopReasons.isNotEmpty() -> SbtOutcome.STOP_TRIAL_SAFETY_CRITERIA_MET
            else -> SbtOutcome.READY_AND_TOLERATING
        }
}

object NursingAssessmentScores {

    fun evaluateBradenScale(input: BradenScaleInput): BradenScaleResult {
        val total = (
            input.sensoryPerception.coerceIn(1, 4) +
                input.moisture.coerceIn(1, 4) +
                input.activity.coerceIn(1, 4) +
                input.mobility.coerceIn(1, 4) +
                input.nutrition.coerceIn(1, 4) +
                input.frictionAndShear.coerceIn(1, 3)
            ).coerceIn(6, 23)

        val (level, label) = when {
            total <= 9 -> BradenRiskLevel.VERY_HIGH_RISK to "Very High Risk (<= 9)"
            total <= 12 -> BradenRiskLevel.HIGH_RISK to "High Risk (10-12)"
            total <= 14 -> BradenRiskLevel.MODERATE_RISK to "Moderate Risk (13-14)"
            total <= 18 -> BradenRiskLevel.MILD_RISK to "Mild Risk (15-18)"
            else -> BradenRiskLevel.NO_RISK to "No Risk (19-23)"
        }
        return BradenScaleResult(totalScore = total, riskLevel = level, interpretation = label)
    }

    fun evaluateMorseFallScale(input: MorseFallInput): MorseFallResult {
        val total = (
            (if (input.historyOfFalling) 25 else 0) +
                (if (input.secondaryDiagnosis) 15 else 0) +
                input.ambulatoryAid.points +
                (if (input.ivTherapyOrHeparinLock) 20 else 0) +
                input.gait.points +
                input.mentalStatus.points
            ).coerceIn(0, 125)

        val (level, label) = when {
            total < 25 -> MorseRiskLevel.LOW_RISK to "Low Fall Risk (0-24)"
            total < 45 -> MorseRiskLevel.MODERATE_RISK to "Moderate Fall Risk (25-44)"
            else -> MorseRiskLevel.HIGH_RISK to "High Fall Risk (>= 45)"
        }
        return MorseFallResult(totalScore = total, riskLevel = level, interpretation = label)
    }

    fun evaluateBarthelIndex(input: BarthelIndexInput): BarthelIndexResult {
        val total = (
            clampStep(input.feeding, 0, 10) +
                clampStep(input.bathing, 0, 5) +
                clampStep(input.grooming, 0, 5) +
                clampStep(input.dressing, 0, 10) +
                clampStep(input.bowels, 0, 10) +
                clampStep(input.bladder, 0, 10) +
                clampStep(input.toiletUse, 0, 10) +
                clampStep(input.transfers, 0, 15) +
                clampStep(input.mobility, 0, 15) +
                clampStep(input.stairs, 0, 10)
            ).coerceIn(0, 100)

        val (level, label) = when {
            total <= 20 -> BarthelDependenceLevel.TOTAL_DEPENDENCE to "Total Dependence (0-20)"
            total <= 60 -> BarthelDependenceLevel.SEVERE_DEPENDENCE to "Severe Dependence (21-60)"
            total <= 90 -> BarthelDependenceLevel.MODERATE_DEPENDENCE to "Moderate Dependence (61-90)"
            total <= 99 -> BarthelDependenceLevel.SLIGHT_DEPENDENCE to "Slight Dependence (91-99)"
            else -> BarthelDependenceLevel.INDEPENDENT to "Independent (100)"
        }
        return BarthelIndexResult(totalScore = total, dependenceLevel = level, interpretation = label)
    }

    fun evaluateFlaccPain(input: FlaccPainInput): PainScaleResult {
        val total = (
            input.face.coerceIn(0, 2) +
                input.legs.coerceIn(0, 2) +
                input.activity.coerceIn(0, 2) +
                input.cry.coerceIn(0, 2) +
                input.consolability.coerceIn(0, 2)
            ).coerceIn(0, 10)
        val severity = when (total) {
            0 -> PainSeverityLevel.NONE
            in 1..3 -> PainSeverityLevel.MILD
            in 4..6 -> PainSeverityLevel.MODERATE
            else -> PainSeverityLevel.SEVERE
        }
        return PainScaleResult(
            scaleName = "FLACC",
            totalScore = total,
            severity = severity,
            interpretation = "FLACC $total/10 (${severity.name})"
        )
    }

    fun evaluateBpsPain(input: BpsPainInput): PainScaleResult {
        val total = (
            input.facialExpression.coerceIn(1, 4) +
                input.upperLimbs.coerceIn(1, 4) +
                input.complianceWithVentilation.coerceIn(1, 4)
            ).coerceIn(3, 12)
        val severity = when (total) {
            3 -> PainSeverityLevel.NONE
            in 4..5 -> PainSeverityLevel.MILD
            in 6..8 -> PainSeverityLevel.MODERATE
            else -> PainSeverityLevel.SEVERE
        }
        val label = if (total >= 6) {
            "BPS $total/12 (Significant pain >= 6)"
        } else {
            "BPS $total/12 (${severity.name})"
        }
        return PainScaleResult(
            scaleName = "BPS",
            totalScore = total,
            severity = severity,
            interpretation = label
        )
    }

    fun evaluatePainad(input: PainadInput): PainScaleResult {
        val total = (
            input.breathing.coerceIn(0, 2) +
                input.negativeVocalization.coerceIn(0, 2) +
                input.facialExpression.coerceIn(0, 2) +
                input.bodyLanguage.coerceIn(0, 2) +
                input.consolability.coerceIn(0, 2)
            ).coerceIn(0, 10)
        val severity = when (total) {
            0 -> PainSeverityLevel.NONE
            in 1..3 -> PainSeverityLevel.MILD
            in 4..6 -> PainSeverityLevel.MODERATE
            else -> PainSeverityLevel.SEVERE
        }
        return PainScaleResult(
            scaleName = "PAINAD",
            totalScore = total,
            severity = severity,
            interpretation = "PAINAD $total/10 (${severity.name})"
        )
    }

    fun evaluateAldreteScore(input: AldreteScoreInput): AldreteScoreResult {
        val total = (
            input.activity.coerceIn(0, 2) +
                input.respiration.coerceIn(0, 2) +
                input.circulation.coerceIn(0, 2) +
                input.consciousness.coerceIn(0, 2) +
                input.oxygenation.coerceIn(0, 2)
            ).coerceIn(0, 10)
        val ready = total >= 9
        return AldreteScoreResult(
            totalScore = total,
            dischargeReady = ready,
            interpretation = if (ready) {
                "Aldrete $total/10 — Post-anesthesia discharge criteria met (>= 9)"
            } else {
                "Aldrete $total/10 — Continue PACU monitoring (< 9)"
            }
        )
    }

    fun evaluateApgarScore(input: ApgarScoreInput): ApgarScoreResult {
        val total = (
            input.appearance.coerceIn(0, 2) +
                input.pulse.coerceIn(0, 2) +
                input.grimace.coerceIn(0, 2) +
                input.activity.coerceIn(0, 2) +
                input.respiration.coerceIn(0, 2)
            ).coerceIn(0, 10)
        val (condition, desc) = when {
            total >= 7 -> ApgarCondition.REASSURING to "APGAR $total/10 — Reassuring (7-10)"
            total >= 4 -> ApgarCondition.MODERATELY_ABNORMAL to "APGAR $total/10 — Moderately depressed (4-6)"
            else -> ApgarCondition.LOW_NEEDS_RESUSCITATION to "APGAR $total/10 — Low; immediate resuscitation (0-3)"
        }
        return ApgarScoreResult(totalScore = total, condition = condition, interpretation = desc)
    }

    /**
     * Rapid Shallow Breathing Index (RSBI = f / Vt).
     * Values < 105 predict higher likelihood of successful ventilator weaning.
     */
    fun calculateRsbi(
        respiratoryRate: Double,
        tidalVolumeLiters: Double
    ): RsbiResult {
        if (!respiratoryRate.isFinitePositive() || !tidalVolumeLiters.isFinitePositive()) {
            return RsbiResult(
                rsbi = 0.0,
                weaningSuccessLikely = false,
                interpretation = "Invalid input: respiratory rate and tidal volume (L) must be > 0.",
                isValid = false
            )
        }
        val rsbi = respiratoryRate / tidalVolumeLiters
        if (!rsbi.isFinite() || rsbi < 0.0) {
            return RsbiResult(
                rsbi = 0.0,
                weaningSuccessLikely = false,
                interpretation = "RSBI calculation out of range.",
                isValid = false
            )
        }
        val likelySuccess = rsbi < 105.0
        val interpretation = if (likelySuccess) {
            "RSBI < 105 — Weaning success predictor met"
        } else {
            "RSBI >= 105 — High risk of weaning failure"
        }
        return RsbiResult(
            rsbi = rsbi,
            weaningSuccessLikely = likelySuccess,
            interpretation = interpretation,
            isValid = true
        )
    }

    /**
     * ROX Index = (SpO2 / FiO2) / Respiratory Rate.
     * Values > 4.88 predict high-flow nasal cannula (HFNC) success.
     */
    fun calculateRoxIndex(
        spo2Percent: Double,
        fio2Fraction: Double,
        respiratoryRate: Double
    ): RoxResult {
        if (!spo2Percent.isFinitePositive() || spo2Percent > 100.0 ||
            !fio2Fraction.isFinitePositive() || fio2Fraction > 1.0 ||
            !respiratoryRate.isFinitePositive()
        ) {
            return RoxResult(
                roxIndex = 0.0,
                category = RoxRiskCategory.INVALID,
                interpretation = "Invalid input: SpO2 (0-100%), FiO2 (0-1.0], and RR (> 0) required.",
                isValid = false
            )
        }
        val rox = (spo2Percent / fio2Fraction) / respiratoryRate
        if (!rox.isFinite() || rox < 0.0) {
            return RoxResult(
                roxIndex = 0.0,
                category = RoxRiskCategory.INVALID,
                interpretation = "ROX calculation out of range.",
                isValid = false
            )
        }
        val (category, interp) = when {
            rox > 4.88 -> RoxRiskCategory.HFNC_SUCCESS_LIKELY to "ROX > 4.88 — HFNC success likely"
            rox >= 3.85 -> RoxRiskCategory.BORDERLINE_MONITOR_CLOSELY to "ROX 3.85-4.88 — Indeterminate; reassess closely"
            else -> RoxRiskCategory.HIGH_RISK_OF_FAILURE to "ROX < 3.85 — High risk of HFNC failure"
        }
        return RoxResult(
            roxIndex = rox,
            category = category,
            interpretation = interp,
            isValid = true
        )
    }

    /**
     * Richmond Agitation-Sedation Scale (RASS: -5 unarousable to +4 combative).
     */
    fun evaluateRass(score: Int): RassResult {
        val clamped = score.coerceIn(-5, 4)
        val (label, desc) = when (clamped) {
            4 -> "Combative (+4)" to "Overtly combative or violent; immediate danger to staff"
            3 -> "Very Agitated (+3)" to "Pulls on or removes tube(s) or catheter(s); aggressive behavior"
            2 -> "Agitated (+2)" to "Frequent nonpurposeful movement or patient-ventilator dyssynchrony"
            1 -> "Restless (+1)" to "Anxious or apprehensive but movements not aggressive or vigorous"
            0 -> "Alert and Calm (0)" to "Spontaneously pays attention to caregiver"
            -1 -> "Drowsy (-1)" to "Not fully alert, but has sustained awakening (> 10s) with eye contact to voice"
            -2 -> "Light Sedation (-2)" to "Briefly awakens (< 10s) with eye contact to voice"
            -3 -> "Moderate Sedation (-3)" to "Any movement (no eye contact) to voice"
            -4 -> "Deep Sedation (-4)" to "No response to voice, but movement to physical stimulation"
            else -> "Unarousable (-5)" to "No response to voice or physical stimulation"
        }
        return RassResult(
            score = clamped,
            label = label,
            description = desc,
            wasClamped = clamped != score
        )
    }

    /**
     * Confusion Assessment Method for the ICU (CAM-ICU).
     * Positive if Feature 1 (Acute Onset) AND Feature 2 (Inattention) AND
     * (Feature 3 (Altered LOC) OR Feature 4 (Disorganized Thinking)).
     */
    fun evaluateCamIcu(
        acuteOnset: Boolean,
        inattention: Boolean,
        alteredLoc: Boolean,
        disorganizedThinking: Boolean
    ): CamIcuResult {
        val isPositive = acuteOnset && inattention && (alteredLoc || disorganizedThinking)
        return if (isPositive) {
            CamIcuResult(
                deliriumPositive = true,
                label = "CAM-ICU Positive (Delirium Present)",
                explanation = "Feature 1 (acute change) + Feature 2 (inattention) + Feature 3 or 4 present."
            )
        } else {
            CamIcuResult(
                deliriumPositive = false,
                label = "CAM-ICU Negative (No Delirium)",
                explanation = "Required CAM-ICU delirium criteria not met."
            )
        }
    }

    private fun clampStep(value: Int, minVal: Int, maxVal: Int): Int {
        val clamped = value.coerceIn(minVal, maxVal)
        return (clamped / 5) * 5
    }

    private fun Double.isFinitePositive(): Boolean = isFinite() && this > 0.0
}
