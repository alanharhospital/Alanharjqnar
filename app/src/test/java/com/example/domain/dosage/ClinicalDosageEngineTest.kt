package com.example.domain.dosage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class ClinicalDosageEngineTest {

    @Test
    fun calculatePediatricDose_computesNormalAndEnforcesAdultMaxCap() {
        val normal = ClinicalDosageEngine.calculatePediatricDose(
            weightKg = 20.0,
            doseMgPerKg = 15.0,
            frequencyPerDay = 4,
            adultMaxDoseMg = 1000.0
        )
        assertTrue(normal.isValid)
        assertFalse(normal.isCappedToAdultMax)
        assertEquals(300.0, normal.singleDoseMg, 0.001)
        assertEquals(1200.0, normal.totalDailyDoseMg, 0.001)

        val capped = ClinicalDosageEngine.calculatePediatricDose(
            weightKg = 80.0,
            doseMgPerKg = 15.0,
            frequencyPerDay = 4,
            adultMaxDoseMg = 1000.0
        )
        assertTrue(capped.isValid)
        assertTrue(capped.isCappedToAdultMax)
        assertEquals(1000.0, capped.singleDoseMg, 0.001)
        assertEquals(4000.0, capped.totalDailyDoseMg, 0.001)
        assertTrue(capped.alertNote.contains("CRITICAL SAFETY INTERLOCK"))

        assertFalse(ClinicalDosageEngine.calculatePediatricDose(0.0, 15.0, 4).isValid)
        assertFalse(ClinicalDosageEngine.calculatePediatricDose(-10.0, 15.0, 4).isValid)
        assertFalse(ClinicalDosageEngine.calculatePediatricDose(20.0, 15.0, 0).isValid)
        assertFalse(ClinicalDosageEngine.calculatePediatricDose(Double.NaN, 15.0, 4).isValid)
    }

    @Test
    fun calculateCockcroftGaultCrCl_handlesMaleFemaleStagesAndDivisionByZero() {
        val male = ClinicalDosageEngine.calculateCockcroftGaultCrCl(
            ageYears = 40,
            weightKg = 72.0,
            serumCreatinineMgDl = 1.0,
            isFemale = false
        )
        assertTrue(male.isValid)
        assertEquals(100.0, male.crClMlPerMin, 0.001)
        assertEquals(CkdStage.STAGE_1_NORMAL_OR_HIGH, male.ckdStage)

        val female = ClinicalDosageEngine.calculateCockcroftGaultCrCl(
            ageYears = 40,
            weightKg = 72.0,
            serumCreatinineMgDl = 1.0,
            isFemale = true
        )
        assertTrue(female.isValid)
        assertEquals(85.0, female.crClMlPerMin, 0.001)
        assertEquals(CkdStage.STAGE_2_MILD_DECREASE, female.ckdStage)

        val severe = ClinicalDosageEngine.calculateCockcroftGaultCrCl(
            ageYears = 75,
            weightKg = 60.0,
            serumCreatinineMgDl = 4.0,
            isFemale = false
        )
        assertTrue(severe.isValid)
        assertEquals(CkdStage.STAGE_5_KIDNEY_FAILURE, severe.ckdStage)

        assertFalse(ClinicalDosageEngine.calculateCockcroftGaultCrCl(40, 70.0, 0.0, false).isValid)
        assertFalse(ClinicalDosageEngine.calculateCockcroftGaultCrCl(0, 70.0, 1.0, false).isValid)
        assertFalse(ClinicalDosageEngine.calculateCockcroftGaultCrCl(145, 70.0, 1.0, false).isValid)
        assertFalse(ClinicalDosageEngine.calculateCockcroftGaultCrCl(40, -70.0, 1.0, false).isValid)
    }

    @Test
    fun calculateBsaMosteller_computesCorrectlyAndRejectsInvalidBounds() {
        val expected = sqrt((70.0 * 170.0) / 3600.0)
        assertEquals(expected, ClinicalDosageEngine.calculateBsaMosteller(70.0, 170.0), 0.0001)

        assertEquals(0.0, ClinicalDosageEngine.calculateBsaMosteller(0.0, 170.0), 0.0001)
        assertEquals(0.0, ClinicalDosageEngine.calculateBsaMosteller(70.0, -170.0), 0.0001)
        assertEquals(0.0, ClinicalDosageEngine.calculateBsaMosteller(Double.NaN, 170.0), 0.0001)
        assertEquals(0.0, ClinicalDosageEngine.calculateBsaMosteller(70.0, 500.0), 0.0001)
    }

    @Test
    fun calculateVasoactiveInfusionRate_computesConcentrationPumpRateAndGuardsZeroDivisors() {
        // Norepinephrine 4 mg in 250 mL = 16 mcg/mL
        // Dose 0.1 mcg/kg/min * 80 kg = 8 mcg/min = 480 mcg/hr => 30 mL/hr
        val res = ClinicalDosageEngine.calculateVasoactiveInfusionRate(
            doseMcgPerKgPerMin = 0.1,
            weightKg = 80.0,
            drugAmountMg = 4.0,
            bagVolumeMl = 250.0
        )
        assertTrue(res.isValid)
        assertEquals(16.0, res.concentrationMcgPerMl, 0.001)
        assertEquals(8.0, res.totalDoseMcgPerMin, 0.001)
        assertEquals(480.0, res.totalDoseMcgPerHour, 0.001)
        assertEquals(30.0, res.pumpRateMlPerHour, 0.001)

        assertFalse(ClinicalDosageEngine.calculateVasoactiveInfusionRate(0.1, 80.0, 4.0, 0.0).isValid)
        assertFalse(ClinicalDosageEngine.calculateVasoactiveInfusionRate(0.1, 80.0, 0.0, 250.0).isValid)
        assertFalse(ClinicalDosageEngine.calculateVasoactiveInfusionRate(-0.1, 80.0, 4.0, 250.0).isValid)
        assertFalse(ClinicalDosageEngine.calculateVasoactiveInfusionRate(0.1, 0.0, 4.0, 250.0).isValid)
    }
}
