package com.example.domain.calculators

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Sprint 5 — the six new bedside scales.
 *
 * Each test pins the arithmetic and at least one interpretation boundary, so a future edit to a
 * threshold cannot silently change the precaution a nurse is told to take.
 */
class BedsideNursingCalculatorsTest {

    private fun eval(id: String, inputs: Map<String, String>): CalculatorEvaluation =
        MedicalCalculatorRegistry.evaluate(id, inputs, UnitSystem.CONVENTIONAL)

    private fun value(id: String, inputs: Map<String, String>): String =
        (eval(id, inputs) as CalculatorEvaluation.Success).result.primaryValueFormatted

    private fun interpretation(id: String, inputs: Map<String, String>): String =
        (eval(id, inputs) as CalculatorEvaluation.Success).result.interpretationEn

    // ---- registration ----------------------------------------------------------------
    @Test
    fun bedsideCategoryIsRegisteredWithAllSevenScales() {
        val ids = MedicalCalculatorRegistry.byCategory(CalculatorCategory.BEDSIDE_NURSING).map { it.id }
        assertEquals(
            listOf("braden", "morse_falls", "downton_falls", "parkland", "aldrete", "mews", "sbar"),
            ids
        )
    }

    @Test
    fun gcsIsNotDuplicated() {
        assertEquals(1, MedicalCalculatorRegistry.allCalculators.count { it.id == "gcs" })
    }

    @Test
    fun calculatorIdsAreUnique() {
        val all = MedicalCalculatorRegistry.allCalculators.map { it.id }
        assertEquals(all.distinct().size, all.size)
    }

    // ---- Braden ----------------------------------------------------------------------
    @Test
    fun bradenSumsSixSubscalesAndStratifies() {
        assertEquals("10", value("braden", mapOf(
            "sensory" to "2", "moisture" to "2", "activity" to "1",
            "mobility" to "2", "nutrition" to "2", "friction" to "1"
        )))
        // 10 is <= 12 -> high risk
        assertTrue(interpretation("braden", mapOf(
            "sensory" to "2", "moisture" to "2", "activity" to "1",
            "mobility" to "2", "nutrition" to "2", "friction" to "1"
        )).contains("HIGH"))
        // all 1s = 6 -> very high risk
        assertTrue(interpretation("braden", mapOf(
            "sensory" to "1", "moisture" to "1", "activity" to "1",
            "mobility" to "1", "nutrition" to "1", "friction" to "1"
        )).contains("VERY HIGH"))
        // all 4/3 = 23 -> no elevated risk
        assertTrue(interpretation("braden", mapOf(
            "sensory" to "4", "moisture" to "4", "activity" to "4",
            "mobility" to "4", "nutrition" to "4", "friction" to "3"
        )).contains("No elevated risk"))
    }

    // ---- Morse -----------------------------------------------------------------------
    @Test
    fun morseUsesDocumentedWeights() {
        assertEquals("25", value("morse_falls", mapOf(
            "history" to "25", "secondary" to "0", "aid" to "0",
            "iv" to "0", "gait" to "0", "mental" to "0"
        )))
        assertEquals("125", value("morse_falls", mapOf(
            "history" to "25", "secondary" to "15", "aid" to "30",
            "iv" to "20", "gait" to "20", "mental" to "15"
        )))
        assertTrue(interpretation("morse_falls", mapOf(
            "history" to "25", "secondary" to "0", "aid" to "0",
            "iv" to "20", "gait" to "10", "mental" to "15"
        )).contains("HIGH"))
        assertTrue(interpretation("morse_falls", mapOf(
            "history" to "0", "secondary" to "0", "aid" to "0",
            "iv" to "0", "gait" to "0", "mental" to "0"
        )).contains("LOW"))
    }

    // ---- Downton ---------------------------------------------------------------------
    @Test
    fun downtonIsFiveEqualItems() {
        assertEquals("3", value("downton_falls", mapOf(
            "history" to "1", "medication" to "1", "sensory" to "1",
            "mental" to "0", "gait" to "0"
        )))
        assertTrue(interpretation("downton_falls", mapOf(
            "history" to "1", "medication" to "1", "sensory" to "1",
            "mental" to "0", "gait" to "0"
        )).contains("HIGH"))
        assertEquals("5", value("downton_falls", mapOf(
            "history" to "1", "medication" to "1", "sensory" to "1",
            "mental" to "1", "gait" to "1"
        )))
    }

    // ---- Parkland --------------------------------------------------------------------
    @Test
    fun parklandIsFourMlTimesKgTimesPercent() {
        assertEquals("8400", value("parkland", mapOf("weight_kg" to "70", "tbsa_percent" to "30")))
        assertEquals("5600", value("parkland", mapOf("weight_kg" to "70", "tbsa_percent" to "20")))
    }

    @Test
    fun parklandSplitsIntoEightAndSixteenHours() {
        val r = (eval("parkland", mapOf("weight_kg" to "70", "tbsa_percent" to "30"))
            as CalculatorEvaluation.Success).result
        assertEquals("4200 / 4200", r.secondaryValueFormatted)
        assertTrue(r.breakdownEn.any { it.contains("525 mL/h") })
    }

    @Test
    fun parklandRefusesImplausibleInputsInsteadOfClamping() {
        // 5 kg is below the adult minimum: a clamp would silently produce a dangerous volume.
        assertTrue(eval("parkland", mapOf("weight_kg" to "5", "tbsa_percent" to "30"))
            is CalculatorEvaluation.ValidationError)
        assertTrue(eval("parkland", mapOf("weight_kg" to "70", "tbsa_percent" to "0"))
            is CalculatorEvaluation.ValidationError)
        assertTrue(eval("parkland", mapOf("weight_kg" to "", "tbsa_percent" to "30"))
            is CalculatorEvaluation.ValidationError)
    }

    // ---- Aldrete ---------------------------------------------------------------------
    @Test
    fun aldreteThresholdIsNine() {
        assertEquals("9", value("aldrete", mapOf(
            "activity" to "2", "respiration" to "2", "circulation" to "2",
            "consciousness" to "2", "oxygen" to "1"
        )))
        assertTrue(interpretation("aldrete", mapOf(
            "activity" to "2", "respiration" to "2", "circulation" to "2",
            "consciousness" to "2", "oxygen" to "1"
        )).contains("meets the usual discharge threshold"))
        // 7/10 lands in the "not ready" stratum (5/10 is the residual-anaesthetic stratum).
        assertTrue(interpretation("aldrete", mapOf(
            "activity" to "2", "respiration" to "2", "circulation" to "1",
            "consciousness" to "1", "oxygen" to "1"
        )).contains("NOT ready"))
        // 5/10 is the deeper stratum and must read differently.
        assertTrue(interpretation("aldrete", mapOf(
            "activity" to "1", "respiration" to "1", "circulation" to "1",
            "consciousness" to "1", "oxygen" to "1"
        )).contains("significant residual anaesthetic effect"))
    }

    // ---- MEWS ------------------------------------------------------------------------
    @Test
    fun mewsAggregatesFiveObservations() {
        assertEquals("7", value("mews", mapOf(
            "sbp" to "2", "hr" to "2", "rr" to "2", "temp" to "0", "avpu" to "1"
        )))
        assertTrue(interpretation("mews", mapOf(
            "sbp" to "2", "hr" to "2", "rr" to "2", "temp" to "0", "avpu" to "1"
        )).contains("EMERGENCY"))
        assertEquals("0", value("mews", mapOf(
            "sbp" to "0", "hr" to "0", "rr" to "0", "temp" to "0", "avpu" to "0"
        )))
        // The scale must never override clinical concern.
        assertTrue(interpretation("mews", mapOf(
            "sbp" to "0", "hr" to "0", "rr" to "0", "temp" to "0", "avpu" to "0"
        )).contains("never overrides clinical concern"))
    }

    // ---- SBAR ------------------------------------------------------------------------
    @Test
    fun sbarComposesAllFourFields() {
        val r = (eval("sbar", mapOf(
            "situation" to "Bed 4 SpO2 86%", "background" to "CAP day 2",
            "assessment" to "tiring", "recommendation" to "review now"
        )) as CalculatorEvaluation.Success).result
        assertEquals("4 / 4", r.primaryValueFormatted)
        assertTrue(r.breakdownEn.first().contains("S: Bed 4 SpO2 86%"))
    }

    @Test
    fun sbarReportsMissingFieldsRatherThanInventingThem() {
        val r = (eval("sbar", mapOf("situation" to "Bed 4 SpO2 86%"))
            as CalculatorEvaluation.Success).result
        assertEquals("1 / 4", r.primaryValueFormatted)
        assertTrue(r.breakdownEn.any { it.startsWith("Missing:") })
        assertTrue(r.interpretationEn.contains("will not invent clinical content"))
    }

    @Test
    fun sbarEmptyFormIsAValidationError() {
        assertTrue(eval("sbar", emptyMap()) is CalculatorEvaluation.ValidationError)
    }
}
