package com.example.domain.clinical.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for the BATCH 4 paediatric renal layer.
 *
 * These run under `./gradlew test` (JVM, no Android), so the same numbers the bedside card shows
 * are pinned here: a change to the equation, the constant, or the age normalisation breaks a test
 * instead of quietly altering a paediatric dose.
 */
class PediatricRenalDosingTest {

    private val tol = 0.01

    @Test
    fun toYears_convertsEveryUnitToFractionalYears() {
        assertEquals(7.0, PediatricRenalDosing.toYears(7.0, AgeUnit.YEARS), tol)
        assertEquals(0.75, PediatricRenalDosing.toYears(9.0, AgeUnit.MONTHS), tol)
        assertEquals(12.0 / 12.0, PediatricRenalDosing.toYears(12.0, AgeUnit.MONTHS), tol)
        // 3 days = 3 / 365.25 = 0.008214 years
        assertEquals(0.0082, PediatricRenalDosing.toYears(3.0, AgeUnit.DAYS), 0.0005)
        assertEquals(0.0, PediatricRenalDosing.toYears(-5.0, AgeUnit.YEARS), tol)
    }

    @Test
    fun estimatedHeight_usesTheInfantBranchBelowOneYear() {
        // 6 months -> 50 + (0.5 * 12) * 2 = 62 cm
        assertEquals(62.0, PediatricRenalDosing.estimatedHeightCm(0.5), 0.5)
        // 1 year is the boundary and uses the child branch: (1 * 6) + 77 = 83 cm
        assertEquals(83.0, PediatricRenalDosing.estimatedHeightCm(1.0), 0.5)
        assertEquals(107.0, PediatricRenalDosing.estimatedHeightCm(5.0), 0.5)
        assertEquals(0.0, PediatricRenalDosing.estimatedHeightCm(-1.0), tol)
    }

    @Test
    fun bedsideSchwartz_matchesThe2009Formula() {
        // 0.413 * 100 / 0.5 = 82.6
        assertEquals(82.6, PediatricRenalDosing.bedsideSchwartzEgfr(100.0, 0.5) ?: -1.0, 0.1)
        // 0.413 * 83 / 0.4 = 85.7
        assertEquals(85.7, PediatricRenalDosing.bedsideSchwartzEgfr(83.0, 0.4) ?: -1.0, 0.1)
    }

    @Test
    fun bedsideSchwartz_rejectsImpossibleInputs() {
        assertNull(PediatricRenalDosing.bedsideSchwartzEgfr(100.0, 0.0))
        assertNull(PediatricRenalDosing.bedsideSchwartzEgfr(100.0, -1.0))
        assertNull(PediatricRenalDosing.bedsideSchwartzEgfr(0.0, 0.5))
        assertNull(PediatricRenalDosing.bedsideSchwartzEgfr(-100.0, 0.5))
        assertNull(PediatricRenalDosing.bedsideSchwartzEgfr(400.0, 0.5))
        assertNull(PediatricRenalDosing.bedsideSchwartzEgfr(Double.NaN, 0.5))
    }

    @Test
    fun resolveRenalClearance_switchesEquationAtEighteen() {
        val child = PediatricRenalDosing.resolveRenalClearance(
            ageYears = 17.9, heightCm = 170.0, serumCreatinineMgDl = 0.8,
            isFemale = false, adultWeightKg = 65.0
        )
        assertEquals(PediatricRenalDosing.ClearanceSource.BEDSIDE_SCHWARTZ, child.source)
        assertTrue(child.isPediatric)

        val adult = PediatricRenalDosing.resolveRenalClearance(
            ageYears = 18.0, heightCm = 170.0, serumCreatinineMgDl = 0.8,
            isFemale = false, adultWeightKg = 65.0
        )
        assertEquals(PediatricRenalDosing.ClearanceSource.COCKCROFT_GAULT, adult.source)
        assertFalse(adult.isPediatric)
    }

    @Test
    fun resolveRenalClearance_marksAnEstimatedHeightAsEstimated() {
        val estimated = PediatricRenalDosing.resolveRenalClearance(
            ageYears = 4.0, heightCm = null, serumCreatinineMgDl = 0.4,
            isFemale = false, adultWeightKg = 16.0
        )
        assertTrue(estimated.heightEstimated)
        assertEquals(101.0, estimated.heightCm, 0.5) // (4 * 6) + 77

        val measured = PediatricRenalDosing.resolveRenalClearance(
            ageYears = 4.0, heightCm = 108.0, serumCreatinineMgDl = 0.4,
            isFemale = false, adultWeightKg = 16.0
        )
        assertFalse(measured.heightEstimated)
        assertEquals(108.0, measured.heightCm, tol)
        // measured height must produce the larger clearance of the two
        assertTrue(measured.crClMlPerMin > estimated.crClMlPerMin)
    }

    @Test
    fun resolveRenalClearance_adultBranchMatchesCockcroftGault() {
        // ((140 - 60) * 70) / (72 * 1.0) = 77.78
        val adult = PediatricRenalDosing.resolveRenalClearance(
            ageYears = 60.0, heightCm = 175.0, serumCreatinineMgDl = 1.0,
            isFemale = false, adultWeightKg = 70.0
        )
        assertTrue(adult.isValid)
        assertEquals(77.78, adult.crClMlPerMin, 0.05)
    }

    @Test
    fun resolveRenalClearance_requiresWeightOnTheAdultBranch() {
        val noWeight = PediatricRenalDosing.resolveRenalClearance(
            ageYears = 60.0, heightCm = 175.0, serumCreatinineMgDl = 1.0,
            isFemale = false, adultWeightKg = 0.0
        )
        assertFalse(noWeight.isValid)
    }

    @Test
    fun parseAgeYears_toleratesCommaDecimalsAndRejectsNonsense() {
        assertEquals(7.0, PediatricRenalDosing.parseAgeYears("7")!!, tol)
        assertEquals(0.5, PediatricRenalDosing.parseAgeYears("0,5")!!, tol)
        assertNull(PediatricRenalDosing.parseAgeYears(""))
        assertNull(PediatricRenalDosing.parseAgeYears("abc"))
        assertNull(PediatricRenalDosing.parseAgeYears("500"))
    }
}
