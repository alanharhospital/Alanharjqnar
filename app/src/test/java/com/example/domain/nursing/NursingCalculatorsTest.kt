package com.example.domain.nursing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NursingCalculatorsTest {

    // --- IV Fluid Rate ---
    @Test
    fun calculateIvFluidRate_handlesNormalZeroNegativeAndNaN() {
        assertEquals(125.0, NursingCalculators.calculateIvFluidRate(1000.0, 8.0), 0.001)
        assertEquals(0.0, NursingCalculators.calculateIvFluidRate(0.0, 8.0), 0.001)
        assertEquals(0.0, NursingCalculators.calculateIvFluidRate(1000.0, 0.0), 0.001)
        assertEquals(0.0, NursingCalculators.calculateIvFluidRate(-500.0, 4.0), 0.001)
        assertEquals(0.0, NursingCalculators.calculateIvFluidRate(500.0, -2.0), 0.001)
        assertEquals(0.0, NursingCalculators.calculateIvFluidRate(Double.NaN, 4.0), 0.001)
        assertEquals(0.0, NursingCalculators.calculateIvFluidRate(500.0, Double.POSITIVE_INFINITY), 0.001)
    }

    // --- IV Drip Rate ---
    @Test
    fun calculateIvDripRate_handlesNormalZeroNegativeAndOutOfBounds() {
        // 500 mL over 240 min with 20 gtt/mL = 41.667 gtt/min
        assertEquals(41.667, NursingCalculators.calculateIvDripRate(500.0, 240.0, 20), 0.01)
        assertEquals(0.0, NursingCalculators.calculateIvDripRate(0.0, 60.0, 15), 0.001)
        assertEquals(0.0, NursingCalculators.calculateIvDripRate(500.0, 0.0, 20), 0.001)
        assertEquals(0.0, NursingCalculators.calculateIvDripRate(500.0, 60.0, 0), 0.001)
        assertEquals(0.0, NursingCalculators.calculateIvDripRate(500.0, 60.0, -10), 0.001)
        assertEquals(0.0, NursingCalculators.calculateIvDripRate(-100.0, 60.0, 20), 0.001)
    }

    // --- Infusion Time ---
    @Test
    fun calculateInfusionTime_returnsHoursAndMinutesSafely() {
        assertEquals(2 to 30, NursingCalculators.calculateInfusionTime(250.0, 100.0))
        assertEquals(5 to 0, NursingCalculators.calculateInfusionTime(500.0, 100.0))
        assertEquals(0 to 0, NursingCalculators.calculateInfusionTime(500.0, 0.0))
        assertEquals(0 to 0, NursingCalculators.calculateInfusionTime(-100.0, 100.0))
        assertEquals(0 to 0, NursingCalculators.calculateInfusionTime(500.0, -50.0))
        assertEquals(0 to 0, NursingCalculators.calculateInfusionTime(Double.POSITIVE_INFINITY, 100.0))
    }

    // --- Urine Output ---
    @Test
    fun calculateUrineOutput_classifiesNormalOliguriaAnuriaAndInvalid() {
        val normal = NursingCalculators.calculateUrineOutput(600.0, 70.0, 8.0)
        assertTrue(normal.isValid)
        assertEquals(UrineOutputCategory.NORMAL, normal.category)
        assertEquals(1.071, normal.mlPerKgPerHour, 0.01)

        val oliguria = NursingCalculators.calculateUrineOutput(150.0, 70.0, 8.0)
        assertTrue(oliguria.isValid)
        assertEquals(UrineOutputCategory.OLIGURIA, oliguria.category)

        val anuria = NursingCalculators.calculateUrineOutput(20.0, 70.0, 8.0)
        assertTrue(anuria.isValid)
        assertEquals(UrineOutputCategory.ANURIA, anuria.category)

        val zeroOutputAnuria = NursingCalculators.calculateUrineOutput(0.0, 70.0, 4.0)
        assertTrue(zeroOutputAnuria.isValid)
        assertEquals(UrineOutputCategory.ANURIA, zeroOutputAnuria.category)

        val zeroWeight = NursingCalculators.calculateUrineOutput(200.0, 0.0, 4.0)
        assertFalse(zeroWeight.isValid)
        assertEquals(UrineOutputCategory.INVALID, zeroWeight.category)

        val negativeOutput = NursingCalculators.calculateUrineOutput(-10.0, 70.0, 4.0)
        assertFalse(negativeOutput.isValid)
        assertEquals(UrineOutputCategory.INVALID, negativeOutput.category)
    }

    // --- BMI ---
    @Test
    fun calculateBmi_classifiesWhoCategoriesAndRejectsInvalidBounds() {
        val underweight = NursingCalculators.calculateBmi(48.0, 170.0)
        assertTrue(underweight.isValid)
        assertEquals(WhoBmiCategory.UNDERWEIGHT, underweight.category)

        val normal = NursingCalculators.calculateBmi(70.0, 175.0)
        assertTrue(normal.isValid)
        assertEquals(WhoBmiCategory.NORMAL, normal.category)
        assertEquals(22.86, normal.bmi, 0.01)

        val overweight = NursingCalculators.calculateBmi(85.0, 175.0)
        assertTrue(overweight.isValid)
        assertEquals(WhoBmiCategory.OVERWEIGHT, overweight.category)

        val obeseI = NursingCalculators.calculateBmi(98.0, 175.0)
        assertEquals(WhoBmiCategory.OBESE_CLASS_I, obeseI.category)

        val obeseII = NursingCalculators.calculateBmi(112.0, 175.0)
        assertEquals(WhoBmiCategory.OBESE_CLASS_II, obeseII.category)

        val obeseIII = NursingCalculators.calculateBmi(130.0, 175.0)
        assertEquals(WhoBmiCategory.OBESE_CLASS_III, obeseIII.category)

        assertFalse(NursingCalculators.calculateBmi(70.0, 0.0).isValid)
        assertFalse(NursingCalculators.calculateBmi(-70.0, 175.0).isValid)
        assertFalse(NursingCalculators.calculateBmi(70.0, 500.0).isValid)
    }

    // --- Insulin Correction ---
    @Test
    fun calculateInsulinCorrection_clampsNegativeAndZeroIsf() {
        assertEquals(3.0, NursingCalculators.calculateInsulinCorrection(250.0, 100.0, 50.0), 0.001)
        assertEquals(0.0, NursingCalculators.calculateInsulinCorrection(90.0, 120.0, 50.0), 0.001)
        assertEquals(0.0, NursingCalculators.calculateInsulinCorrection(250.0, 100.0, 0.0), 0.001)
        assertEquals(0.0, NursingCalculators.calculateInsulinCorrection(-50.0, 100.0, 50.0), 0.001)
        assertEquals(0.0, NursingCalculators.calculateInsulinCorrection(250.0, 100.0, -25.0), 0.001)
    }

    // --- Braden Scale ---
    @Test
    fun evaluateBradenScale_clampsDomainsAndStratifiesRisk() {
        val veryHigh = NursingAssessmentScores.evaluateBradenScale(
            BradenScaleInput(1, 1, 1, 1, 1, 1)
        )
        assertEquals(6, veryHigh.totalScore)
        assertEquals(BradenRiskLevel.VERY_HIGH_RISK, veryHigh.riskLevel)

        val high = NursingAssessmentScores.evaluateBradenScale(
            BradenScaleInput(2, 2, 2, 2, 2, 2)
        )
        assertEquals(12, high.totalScore)
        assertEquals(BradenRiskLevel.HIGH_RISK, high.riskLevel)

        val outOfBoundsClampedMax = NursingAssessmentScores.evaluateBradenScale(
            BradenScaleInput(10, 10, 10, 10, 10, 10)
        )
        assertEquals(23, outOfBoundsClampedMax.totalScore)
        assertEquals(BradenRiskLevel.NO_RISK, outOfBoundsClampedMax.riskLevel)

        val outOfBoundsClampedMin = NursingAssessmentScores.evaluateBradenScale(
            BradenScaleInput(-3, 0, 0, -1, 0, 0)
        )
        assertEquals(6, outOfBoundsClampedMin.totalScore)
    }

    // --- Morse Fall Scale ---
    @Test
    fun evaluateMorseFallScale_stratifiesLowModerateHigh() {
        val low = NursingAssessmentScores.evaluateMorseFallScale(
            MorseFallInput(
                historyOfFalling = false,
                secondaryDiagnosis = false,
                ambulatoryAid = MorseAmbulatoryAid.NONE_OR_BEDREST,
                ivTherapyOrHeparinLock = false,
                gait = MorseGait.NORMAL_BEDREST_IMMOBILE,
                mentalStatus = MorseMentalStatus.ORIENTED
            )
        )
        assertEquals(0, low.totalScore)
        assertEquals(MorseRiskLevel.LOW_RISK, low.riskLevel)

        val mod = NursingAssessmentScores.evaluateMorseFallScale(
            MorseFallInput(
                historyOfFalling = true,
                secondaryDiagnosis = false,
                ambulatoryAid = MorseAmbulatoryAid.NONE_OR_BEDREST,
                ivTherapyOrHeparinLock = false,
                gait = MorseGait.WEAK,
                mentalStatus = MorseMentalStatus.ORIENTED
            )
        )
        assertEquals(35, mod.totalScore)
        assertEquals(MorseRiskLevel.MODERATE_RISK, mod.riskLevel)

        val high = NursingAssessmentScores.evaluateMorseFallScale(
            MorseFallInput(
                historyOfFalling = true,
                secondaryDiagnosis = true,
                ambulatoryAid = MorseAmbulatoryAid.FURNITURE,
                ivTherapyOrHeparinLock = true,
                gait = MorseGait.IMPAIRED,
                mentalStatus = MorseMentalStatus.FORGETS_LIMITATIONS
            )
        )
        assertEquals(125, high.totalScore)
        assertEquals(MorseRiskLevel.HIGH_RISK, high.riskLevel)
    }

    // --- Barthel Index ---
    @Test
    fun evaluateBarthelIndex_handlesRangeAndIndependenceLevels() {
        val independent = NursingAssessmentScores.evaluateBarthelIndex(
            BarthelIndexInput(10, 5, 5, 10, 10, 10, 10, 15, 15, 10)
        )
        assertEquals(100, independent.totalScore)
        assertEquals(BarthelDependenceLevel.INDEPENDENT, independent.dependenceLevel)

        val totalDep = NursingAssessmentScores.evaluateBarthelIndex(
            BarthelIndexInput(-5, 0, 0, 0, 0, 0, 0, 0, 0, 0)
        )
        assertEquals(0, totalDep.totalScore)
        assertEquals(BarthelDependenceLevel.TOTAL_DEPENDENCE, totalDep.dependenceLevel)
    }

    // --- Pain, Aldrete, APGAR ---
    @Test
    fun evaluatePainAldreteAndApgar_respectDomainBounds() {
        val flacc = NursingAssessmentScores.evaluateFlaccPain(FlaccPainInput(2, 2, 1, 2, 1))
        assertEquals(8, flacc.totalScore)
        assertEquals(PainSeverityLevel.SEVERE, flacc.severity)

        val bps = NursingAssessmentScores.evaluateBpsPain(BpsPainInput(3, 2, 2))
        assertEquals(7, bps.totalScore)
        assertEquals(PainSeverityLevel.MODERATE, bps.severity)
        assertTrue(bps.interpretation.contains("Significant pain"))

        val painad = NursingAssessmentScores.evaluatePainad(PainadInput(1, 0, 1, 0, 0))
        assertEquals(2, painad.totalScore)
        assertEquals(PainSeverityLevel.MILD, painad.severity)

        val aldreteReady = NursingAssessmentScores.evaluateAldreteScore(AldreteScoreInput(2, 2, 2, 2, 1))
        assertEquals(9, aldreteReady.totalScore)
        assertTrue(aldreteReady.dischargeReady)

        val aldreteHold = NursingAssessmentScores.evaluateAldreteScore(AldreteScoreInput(2, 1, 2, 1, 2))
        assertEquals(8, aldreteHold.totalScore)
        assertFalse(aldreteHold.dischargeReady)

        val apgarNormal = NursingAssessmentScores.evaluateApgarScore(ApgarScoreInput(1, 2, 2, 2, 2))
        assertEquals(9, apgarNormal.totalScore)
        assertEquals(ApgarCondition.REASSURING, apgarNormal.condition)

        val apgarLow = NursingAssessmentScores.evaluateApgarScore(ApgarScoreInput(0, 1, 0, 1, 0))
        assertEquals(2, apgarLow.totalScore)
        assertEquals(ApgarCondition.LOW_NEEDS_RESUSCITATION, apgarLow.condition)
    }

    // --- Respiratory & ICU Scores ---
    @Test
    fun evaluateRespiratoryScores_rsbiRoxRassCamIcuNeonatalAndSbt() {
        val rsbiGood = NursingAssessmentScores.calculateRsbi(respiratoryRate = 20.0, tidalVolumeLiters = 0.5)
        assertTrue(rsbiGood.isValid)
        assertEquals(40.0, rsbiGood.rsbi, 0.001)
        assertTrue(rsbiGood.weaningSuccessLikely)

        val rsbiPoor = NursingAssessmentScores.calculateRsbi(respiratoryRate = 36.0, tidalVolumeLiters = 0.25)
        assertTrue(rsbiPoor.isValid)
        assertEquals(144.0, rsbiPoor.rsbi, 0.001)
        assertFalse(rsbiPoor.weaningSuccessLikely)

        assertFalse(NursingAssessmentScores.calculateRsbi(20.0, 0.0).isValid)
        assertFalse(NursingAssessmentScores.calculateRsbi(-10.0, 0.5).isValid)

        val roxGood = NursingAssessmentScores.calculateRoxIndex(95.0, 0.40, 20.0)
        assertTrue(roxGood.isValid)
        assertEquals(11.875, roxGood.roxIndex, 0.001)
        assertEquals(RoxRiskCategory.HFNC_SUCCESS_LIKELY, roxGood.category)

        val roxFail = NursingAssessmentScores.calculateRoxIndex(88.0, 0.80, 34.0)
        assertTrue(roxFail.isValid)
        assertEquals(RoxRiskCategory.HIGH_RISK_OF_FAILURE, roxFail.category)

        assertFalse(NursingAssessmentScores.calculateRoxIndex(95.0, 1.5, 20.0).isValid)
        assertFalse(NursingAssessmentScores.calculateRoxIndex(95.0, 0.0, 20.0).isValid)
        assertFalse(NursingAssessmentScores.calculateRoxIndex(105.0, 0.5, 20.0).isValid)

        val rassCalm = NursingAssessmentScores.evaluateRass(0)
        assertEquals(0, rassCalm.score)
        assertFalse(rassCalm.wasClamped)
        assertTrue(rassCalm.label.contains("Alert and Calm"))

        val rassClamped = NursingAssessmentScores.evaluateRass(-9)
        assertEquals(-5, rassClamped.score)
        assertTrue(rassClamped.wasClamped)

        val camPositive = NursingAssessmentScores.evaluateCamIcu(
            acuteOnset = true,
            inattention = true,
            alteredLoc = false,
            disorganizedThinking = true
        )
        assertTrue(camPositive.deliriumPositive)

        val camNegative = NursingAssessmentScores.evaluateCamIcu(
            acuteOnset = true,
            inattention = false,
            alteredLoc = true,
            disorganizedThinking = true
        )
        assertFalse(camNegative.deliriumPositive)

        val silverman = SilvermanAndersonScore(1, 2, 1, 2, 1)
        assertEquals(7, silverman.totalScore)
        assertTrue(silverman.severityLabel.contains("Severe"))

        val woodDownes = WoodDownesScore(1, 1, 1, 1, 0)
        assertEquals(4, woodDownes.totalScore)
        assertTrue(woodDownes.severityLabel.contains("Moderate"))

        val sbtSuccess = SbtTrialEvaluation(
            fio2Fraction = 0.40,
            peepCmH2o = 5.0,
            hemodynamicallyStable = true,
            adequateMentationAndCough = true,
            respiratoryRateBpm = 22.0,
            spo2Percent = 96.0,
            heartRateBpm = 88.0,
            systolicBpMmHg = 124.0,
            signsOfDistressOrDiaphoresis = false
        )
        assertTrue(sbtSuccess.readinessMet)
        assertTrue(sbtSuccess.safetyStopReasons.isEmpty())
        assertEquals(SbtOutcome.READY_AND_TOLERATING, sbtSuccess.outcome)

        val sbtStopped = sbtSuccess.copy(respiratoryRateBpm = 39.0, spo2Percent = 87.0)
        assertEquals(SbtOutcome.STOP_TRIAL_SAFETY_CRITERIA_MET, sbtStopped.outcome)
        assertEquals(2, sbtStopped.safetyStopReasons.size)
    }

    // --- Fluid Input & Output (I/O) Balance ---
    @Test
    fun calculateFluidBalance_computesIntakeOutputNetUrineRateAndGuardsInvalid() {
        val positiveNormal = NursingCalculators.calculateFluidBalance(
            ivInfusionsMl = 1500.0,
            oralFluidsMl = 500.0,
            bloodOrOtherIntakeMl = 250.0,
            urineOutputMl = 1400.0,
            drainsOutputMl = 200.0,
            gastrointestinalLossMl = 100.0,
            weightKg = 70.0,
            hours = 24.0
        )
        assertEquals(2250.0, positiveNormal.totalIntakeMl, 0.001)
        assertEquals(1700.0, positiveNormal.totalOutputMl, 0.001)
        assertEquals(550.0, positiveNormal.netBalanceMl, 0.001)
        assertEquals(1400.0 / (70.0 * 24.0), positiveNormal.urineRateMlKgHr!!, 0.001)
        assertTrue(positiveNormal.clinicalFlag.contains("Normal urine output"))
        assertTrue(positiveNormal.clinicalFlag.contains("Positive fluid balance"))

        val oliguriaNegative = NursingCalculators.calculateFluidBalance(
            ivInfusionsMl = 800.0,
            oralFluidsMl = 0.0,
            bloodOrOtherIntakeMl = 0.0,
            urineOutputMl = 450.0,
            drainsOutputMl = 500.0,
            gastrointestinalLossMl = 200.0,
            weightKg = 70.0,
            hours = 24.0
        )
        assertEquals(-350.0, oliguriaNegative.netBalanceMl, 0.001)
        assertTrue(oliguriaNegative.clinicalFlag.contains("Oliguria"))
        assertTrue(oliguriaNegative.clinicalFlag.contains("Negative fluid balance"))

        val anuria = NursingCalculators.calculateFluidBalance(
            ivInfusionsMl = 1000.0,
            oralFluidsMl = 0.0,
            bloodOrOtherIntakeMl = 0.0,
            urineOutputMl = 80.0,
            drainsOutputMl = 0.0,
            gastrointestinalLossMl = 0.0,
            weightKg = 70.0,
            hours = 24.0
        )
        assertTrue(anuria.clinicalFlag.contains("Anuria"))

        val noWeight = NursingCalculators.calculateFluidBalance(
            ivInfusionsMl = 1000.0,
            oralFluidsMl = 500.0,
            bloodOrOtherIntakeMl = 0.0,
            urineOutputMl = 1500.0,
            drainsOutputMl = 0.0,
            gastrointestinalLossMl = 0.0,
            weightKg = null,
            hours = 24.0
        )
        assertEquals(0.0, noWeight.netBalanceMl, 0.001)
        assertEquals(null, noWeight.urineRateMlKgHr)
        assertTrue(noWeight.clinicalFlag.contains("Balanced"))

        val guardedInvalid = NursingCalculators.calculateFluidBalance(
            ivInfusionsMl = -500.0,
            oralFluidsMl = Double.NaN,
            bloodOrOtherIntakeMl = 200.0,
            urineOutputMl = 400.0,
            drainsOutputMl = 0.0,
            gastrointestinalLossMl = 0.0,
            weightKg = 0.0,
            hours = 0.0
        )
        assertEquals(200.0, guardedInvalid.totalIntakeMl, 0.001)
        assertEquals(400.0, guardedInvalid.totalOutputMl, 0.001)
        assertEquals(null, guardedInvalid.urineRateMlKgHr)
        assertTrue(guardedInvalid.clinicalFlag.contains("Invalid input guarded"))
    }

    @Test
    fun sbarHandoverItem_formatsClinicalReportCleanly() {
        val item = SbarPatientHandoverItem(
            id = "sbar-1",
            patientCodeOrBed = "ICU-Bed-04",
            unitName = "Adult ICU",
            acuityLevel = SbarAcuityLevel.URGENT,
            situation = "Post-extubation tachypnea on HFNC 50 L/min FiO2 0.45.",
            background = "CABG POD2, mild COPD.",
            assessment = "ROX 5.4, SpO2 94%, RR 24/min.",
            recommendation = "Repeat ABG in 1h; notify RT if RR > 30.",
            outgoingNurseName = "RN Tariq",
            incomingNurseName = "RN Layla",
            createdAtMillis = 1_700_000_000_000L,
            updatedAtMillis = 1_700_000_600_000L,
            acknowledgedAtMillis = 1_700_000_900_000L
        )
        val report = item.formatToClinicalReport()
        assertTrue(report.contains("ICU-Bed-04"))
        assertTrue(report.contains("S - SITUATION"))
        assertTrue(report.contains("B - BACKGROUND"))
        assertTrue(report.contains("A - ASSESSMENT"))
        assertTrue(report.contains("R - RECOMMENDATION"))
        assertTrue(report.contains("RN Tariq"))
        assertTrue(report.contains("RN Layla"))
    }
}
