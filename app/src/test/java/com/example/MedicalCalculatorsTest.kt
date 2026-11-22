package com.example

import com.example.domain.calculators.CalculatorCategory
import com.example.domain.calculators.CalculatorEvaluation
import com.example.domain.calculators.CalculatorInputType
import com.example.domain.calculators.CalculatorSubGroup
import com.example.domain.calculators.MedicalCalculatorRegistry
import com.example.domain.calculators.UnitConverters
import com.example.domain.calculators.UnitSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MedicalCalculatorsTest {

    private fun expectSuccess(
        id: String,
        inputs: Map<String, String>,
        unitSystem: UnitSystem = UnitSystem.CONVENTIONAL
    ): com.example.domain.calculators.CalculatorResult {
        val eval = MedicalCalculatorRegistry.evaluate(id, inputs, unitSystem)
        assertTrue("Expected success for $id ($unitSystem), got $eval", eval is CalculatorEvaluation.Success)
        return (eval as CalculatorEvaluation.Success).result
    }

    private fun expectError(
        id: String,
        inputs: Map<String, String>,
        unitSystem: UnitSystem = UnitSystem.CONVENTIONAL
    ): CalculatorEvaluation.ValidationError {
        val eval = MedicalCalculatorRegistry.evaluate(id, inputs, unitSystem)
        assertTrue("Expected ValidationError for $id, got $eval", eval is CalculatorEvaluation.ValidationError)
        return eval as CalculatorEvaluation.ValidationError
    }

    @Test
    fun registry_containsAll40CalculatorsAcrossAllFourCategoriesWithCompleteMetadata() {
        val all = MedicalCalculatorRegistry.allCalculators
        assertEquals(40, all.size)
        assertEquals((1..40).toList(), all.map { it.number })
        assertEquals(40, all.map { it.id }.distinct().size)

        assertEquals(24, MedicalCalculatorRegistry.byCategory(CalculatorCategory.RESPIRATORY_VENTILATION).size)
        assertEquals(6, MedicalCalculatorRegistry.byCategory(CalculatorCategory.ABG_ACID_BASE_ELECTROLYTES).size)
        assertEquals(3, MedicalCalculatorRegistry.byCategory(CalculatorCategory.GENERAL).size)
        assertEquals(7, MedicalCalculatorRegistry.byCategory(CalculatorCategory.ADDITIONAL_CLINICAL).size)

        // All 4 sub-groups populated in Respiratory & Ventilation
        CalculatorSubGroup.entries.forEach { sg ->
            assertTrue("SubGroup $sg must have >= 1 calculator", all.any { it.subGroup == sg })
        }

        // Batch R1 new calculators (numbers 29..40) carry verified = false and zero CHOICE/DECIMAL defaults
        val r1Ids = setOf(
            "airway_resistance", "corrected_tidal_volume", "inspiratory_flow", "mean_airway_pressure",
            "imv_minute_ventilation", "expired_alveolar_ventilation", "desired_paco2_rate", "ie_ratio",
            "time_constant", "lung_volumes_capacities", "o2_cylinder_e", "o2_cylinder_hk"
        )
        assertEquals(12, r1Ids.size)
        r1Ids.forEach { id ->
            val def = MedicalCalculatorRegistry.getById(id)!!
            assertFalse("Expected verified=false on $id", def.verified)
            assertTrue("Expected isPureArithmeticRelation=true on $id", def.isPureArithmeticRelation)
            def.inputs.forEach { field ->
                assertEquals("No default allowed on Batch R1 input ${def.id}.${field.id}", "", field.defaultValue)
            }
        }

        // Mean Airway Pressure must never use "MAP" abbreviation or title
        val mpawDef = MedicalCalculatorRegistry.getById("mean_airway_pressure")!!
        assertFalse(mpawDef.nameEn.contains("MAP"))
        assertFalse(mpawDef.abbreviation.contains("MAP"))

        all.forEach { calc ->
            assertTrue(calc.nameEn.isNotBlank() && calc.nameAr.isNotBlank())
            assertTrue(calc.abbreviation.isNotBlank())
            assertTrue(calc.purposeEn.isNotBlank() && calc.purposeAr.isNotBlank())
            assertTrue(calc.formulaEn.isNotBlank() && calc.formulaAr.isNotBlank())
            assertTrue(calc.workedExampleEn.isNotBlank() && calc.workedExampleAr.isNotBlank())
            assertTrue(calc.limitationsEn.isNotBlank() && calc.limitationsAr.isNotBlank())
            assertTrue(calc.primaryReference.isNotBlank())
            assertTrue(calc.lastReviewedDate.isNotBlank())
        }
    }

    @Test
    fun respiratoryCalculators_1to10_workedExamplesAndSiConversions() {
        // 1. P/F Ratio
        val pfConv = expectSuccess("pf_ratio", mapOf("pao2" to "60", "fio2" to "0.60"))
        assertEquals("100.0", pfConv.primaryValueFormatted)
        val pfSi = expectSuccess("pf_ratio", mapOf("pao2" to "7.99932", "fio2" to "0.60"), UnitSystem.SI)
        assertEquals("100.0", pfSi.primaryValueFormatted)

        // 2. S/F Ratio
        val sf = expectSuccess("sf_ratio", mapOf("spo2" to "92", "fio2" to "0.40"))
        assertEquals("230.0", sf.primaryValueFormatted)

        // 3. A-a Gradient
        val aa = expectSuccess(
            "aa_gradient",
            mapOf("fio2" to "0.21", "pao2" to "95", "paco2" to "40", "patm" to "760", "rq" to "0.8")
        )
        assertEquals("4.7", aa.primaryValueFormatted)
        val aaSi = expectSuccess(
            "aa_gradient",
            mapOf("fio2" to "0.21", "pao2" to "12.6656", "paco2" to "5.3329"),
            UnitSystem.SI
        )
        assertEquals("0.6", aaSi.primaryValueFormatted) // 4.73 * 0.133322 ≈ 0.6 kPa

        // 4. Oxygenation Index
        val oi = expectSuccess("oxygenation_index", mapOf("fio2" to "0.80", "mpaw" to "15", "pao2" to "60"))
        assertEquals("20.0", oi.primaryValueFormatted)

        // 5. ROX Index
        val rox = expectSuccess("rox_index", mapOf("spo2" to "92", "fio2" to "0.50", "rr" to "20"))
        assertEquals("9.20", rox.primaryValueFormatted)

        // 6. RSBI
        val rsbi = expectSuccess("rsbi", mapOf("rr" to "22", "vt_ml" to "450"))
        assertEquals("48.9", rsbi.primaryValueFormatted)

        // 7. Predicted Body Weight
        val pbwM = expectSuccess("pbw", mapOf("sex" to "M", "height_cm" to "175"))
        assertEquals("70.6", pbwM.primaryValueFormatted)
        val pbwF = expectSuccess("pbw", mapOf("sex" to "F", "height_cm" to "160"))
        assertEquals("52.4", pbwF.primaryValueFormatted)

        // 8. Driving Pressure
        val dp = expectSuccess("driving_pressure", mapOf("pplat" to "26", "peep" to "12"))
        assertEquals("14.0", dp.primaryValueFormatted)

        // 9. Static & Dynamic Compliance
        val comp = expectSuccess("compliance", mapOf("vt_ml" to "420", "pplat" to "24", "pip" to "30", "peep" to "10"))
        assertEquals("30.0", comp.primaryValueFormatted)
        assertEquals("21.0", comp.secondaryValueFormatted)

        // 10. CaO2
        val cao2 = expectSuccess("cao2", mapOf("hb" to "14", "sao2" to "98", "pao2" to "95"))
        assertEquals("18.67", cao2.primaryValueFormatted)
        val cao2Si = expectSuccess("cao2", mapOf("hb" to "140", "sao2" to "98", "pao2" to "12.6656"), UnitSystem.SI)
        assertEquals("18.67", cao2Si.primaryValueFormatted)
    }

    @Test
    fun abgElectrolytesCalculators_11to16_workedExamplesAndSiConversions() {
        // 11. Anion Gap & Corrected AG
        val ag = expectSuccess("anion_gap", mapOf("na" to "140", "cl" to "100", "hco3" to "16", "albumin" to "2.0"))
        assertEquals("29.0", ag.primaryValueFormatted)
        assertEquals("24.0", ag.secondaryValueFormatted)
        val agSi = expectSuccess("anion_gap", mapOf("na" to "140", "cl" to "100", "hco3" to "16", "albumin" to "20"), UnitSystem.SI)
        assertEquals("29.0", agSi.primaryValueFormatted)

        // 12. Delta-Delta Ratio
        val dd = expectSuccess("delta_delta", mapOf("na" to "140", "cl" to "102", "hco3" to "14"))
        assertEquals("1.20", dd.primaryValueFormatted)
        // HCO3 >= 24 edge case (no division by zero)
        val ddHighHco3 = expectSuccess("delta_delta", mapOf("na" to "142", "cl" to "98", "hco3" to "26"))
        assertTrue(ddHighHco3.primaryUnit.contains("Delta Gap"))

        // 13. Winter's Formula
        val winter = expectSuccess("winters_formula", mapOf("hco3" to "12"))
        assertEquals("26.0", winter.primaryValueFormatted)

        // 14. Corrected Sodium
        val cNa = expectSuccess("corrected_sodium", mapOf("na" to "130", "glucose" to "500"))
        assertEquals("136.4", cNa.primaryValueFormatted)
        assertEquals("139.6", cNa.secondaryValueFormatted)
        val cNaSi = expectSuccess("corrected_sodium", mapOf("na" to "130", "glucose" to "27.753"), UnitSystem.SI)
        assertEquals("136.4", cNaSi.primaryValueFormatted)

        // 15. Corrected Calcium
        val cCa = expectSuccess("corrected_calcium", mapOf("ca" to "7.6", "albumin" to "2.0"))
        assertEquals("9.20", cCa.primaryValueFormatted)

        // 16. Serum Osmolality & Gap
        val osm = expectSuccess("serum_osmolality", mapOf("na" to "140", "glucose" to "180", "bun" to "28", "measured_osm" to "315"))
        assertEquals("300.0", osm.primaryValueFormatted)
        assertEquals("15.0", osm.secondaryValueFormatted)
        val osmSi = expectSuccess("serum_osmolality", mapOf("na" to "140", "glucose" to "9.991", "bun" to "9.996"), UnitSystem.SI)
        assertEquals("300.0", osmSi.primaryValueFormatted)
    }

    @Test
    fun generalAndSeverityCalculators_17to26_workedExamplesAndBoundaries() {
        // 17. MAP
        val map = expectSuccess("map", mapOf("sbp" to "120", "dbp" to "75"))
        assertEquals("90.0", map.primaryValueFormatted)

        // 18. BMI & BSA
        val bmiBsa = expectSuccess("bmi_bsa", mapOf("weight_kg" to "70", "height_cm" to "175"))
        assertEquals("22.9", bmiBsa.primaryValueFormatted)
        assertEquals("1.84", bmiBsa.secondaryValueFormatted)

        // 19. GCS
        val gcs = expectSuccess("gcs", mapOf("eye" to "3", "verbal" to "4", "motor" to "6"))
        assertEquals("13", gcs.primaryValueFormatted)

        // 20. Cockcroft-Gault
        val cg = expectSuccess("cockcroft_gault", mapOf("sex" to "M", "age" to "60", "weight_kg" to "72", "scr" to "1.0"))
        assertEquals("80.0", cg.primaryValueFormatted)
        val cgSi = expectSuccess("cockcroft_gault", mapOf("sex" to "M", "age" to "60", "weight_kg" to "72", "scr" to "88.4"), UnitSystem.SI)
        assertEquals("80.0", cgSi.primaryValueFormatted)

        // 21. CKD-EPI 2021
        val egfr = expectSuccess("ckd_epi_2021", mapOf("sex" to "M", "age" to "50", "scr" to "1.0"))
        assertEquals("91.7", egfr.primaryValueFormatted)

        // 22. CURB-65
        val curb = expectSuccess(
            "curb65",
            mapOf("confusion" to "false", "bun" to "24", "rr" to "32", "sbp" to "115", "dbp" to "70", "age" to "70")
        )
        assertEquals("3", curb.primaryValueFormatted)
        val curbSi = expectSuccess(
            "curb65",
            mapOf("confusion" to "false", "bun" to "8.5", "rr" to "32", "sbp" to "115", "dbp" to "70", "age" to "70"),
            UnitSystem.SI
        )
        assertEquals("3", curbSi.primaryValueFormatted)

        // 23. qSOFA
        val qsofa = expectSuccess("qsofa", mapOf("rr" to "24", "sbp" to "96", "altered_mentation" to "false"))
        assertEquals("2", qsofa.primaryValueFormatted)

        // 24. QTc
        val qtc = expectSuccess("qtc", mapOf("qt_ms" to "360", "hr" to "100"))
        assertEquals("465", qtc.primaryValueFormatted)
        assertEquals("427", qtc.secondaryValueFormatted)

        // 25. APACHE II (Normal physiology + Age 68 +5 + Non-op chronic +5 = 10)
        val apacheBase = expectSuccess(
            "apache_ii",
            mapOf(
                "temp" to "37.0",
                "map" to "85",
                "hr" to "80",
                "rr" to "16",
                "fio2" to "0.21",
                "pao2" to "12.7",
                "ph" to "7.40",
                "na" to "140",
                "k" to "4.2",
                "scr" to "88.4",
                "arf" to "false",
                "hct" to "40",
                "wbc" to "8.0",
                "gcs" to "15",
                "age" to "68",
                "chronic" to "NONOP_OR_EMERG"
            ),
            UnitSystem.SI
        )
        assertEquals("10", apacheBase.primaryValueFormatted)

        // APACHE II severe with ARF doubling creatinine + FiO2 >= 0.50 A-aDO2
        val apacheSevere = expectSuccess(
            "apache_ii",
            mapOf(
                "temp" to "102.2", // 39 C (+3)
                "map" to "45", // +4
                "hr" to "150", // +3
                "rr" to "38", // +3
                "fio2" to "0.80",
                "pao2" to "55",
                "paco2" to "40", // A-a = 0.8*713 - 50 - 55 = 465 -> +3
                "ph" to "7.10", // +4
                "na" to "156", // +2
                "k" to "6.2", // +3
                "scr" to "3.8", // +4 doubled -> +8
                "arf" to "true",
                "hct" to "19", // +4
                "wbc" to "42", // +4
                "gcs" to "7", // +8
                "age" to "76", // +6
                "chronic" to "NONOP_OR_EMERG" // +5
            ),
            UnitSystem.CONVENTIONAL
        )
        // APS = 3+4+3+3+3+4+2+3+8+4+4+8 = 49, Age 6, Chronic 5 => Total 60
        assertEquals("60", apacheSevere.primaryValueFormatted)

        // 26. SOFA
        val sofaWorked = expectSuccess(
            "sofa",
            mapOf(
                "pao2" to "90",
                "fio2" to "0.50", // P/F = 180 + resp_support=true -> 3
                "resp_support" to "true",
                "platelets" to "90", // 2
                "bilirubin" to "1.5", // 1
                "cv_tier" to "1", // 1
                "gcs" to "14", // 1
                "scr" to "1.4" // 1
            )
        )
        assertEquals("9", sofaWorked.primaryValueFormatted)

        // SOFA P/F < 100 WITHOUT respiratory support caps resp subscore at 2; urine < 200 mL raises renal to 4
        val sofaCapAndUrine = expectSuccess(
            "sofa",
            mapOf(
                "pao2" to "50",
                "fio2" to "0.60", // P/F = 83
                "resp_support" to "false", // capped at 2
                "platelets" to "200", // 0
                "bilirubin" to "0.8", // 0
                "cv_tier" to "0", // 0
                "gcs" to "15", // 0
                "scr" to "0.9", // 0, overridden by urine 150 mL -> 4
                "urine_24h" to "150"
            )
        )
        assertEquals("6", sofaCapAndUrine.primaryValueFormatted)
    }

    @Test
    fun batchR1_reusedComplianceCards_andAll12Calculators_workedExamplesAndBoundaries() {
        // Reused Static & Dynamic Compliance cards (#27, #28)
        val cstat = expectSuccess("static_compliance", mapOf("vt_ml" to "420", "pplat" to "24", "peep" to "10"))
        assertEquals("30.0", cstat.primaryValueFormatted)
        val cdyn = expectSuccess("dynamic_compliance", mapOf("vt_ml" to "420", "pip" to "30", "peep" to "10"))
        assertEquals("21.0", cdyn.primaryValueFormatted)

        // 1. Airway Resistance (#29)
        val rawConv = expectSuccess("airway_resistance", mapOf("pip" to "35", "pplat" to "25", "flow" to "60"))
        assertEquals("10.0", rawConv.primaryValueFormatted)
        val rawSi = expectSuccess("airway_resistance", mapOf("pip" to "35", "pplat" to "25", "flow" to "1.0"), UnitSystem.SI)
        assertEquals("10.0", rawSi.primaryValueFormatted)
        expectError("airway_resistance", mapOf("pip" to "20", "pplat" to "25", "flow" to "60")) // pip < pplat

        // 2. Corrected Tidal Volume (#30)
        val vtCorr = expectSuccess(
            "corrected_tidal_volume",
            mapOf("vt_measured" to "500", "tubing_factor" to "3", "pressure_type" to "PIP", "pressure_val" to "30", "peep" to "5")
        )
        assertEquals("425.0", vtCorr.primaryValueFormatted)
        val vtCorrPplat = expectSuccess(
            "corrected_tidal_volume",
            mapOf("vt_measured" to "500", "tubing_factor" to "3", "pressure_type" to "PPLAT", "pressure_val" to "25", "peep" to "5")
        )
        assertEquals("440.0", vtCorrPplat.primaryValueFormatted)
        expectError("corrected_tidal_volume", mapOf("vt_measured" to "500", "tubing_factor" to "3", "pressure_val" to "30", "peep" to "5")) // missing choice
        expectError("corrected_tidal_volume", mapOf("vt_measured" to "500", "tubing_factor" to "3", "pressure_type" to "PIP", "pressure_val" to "5", "peep" to "10"))

        // 3. Inspiratory Flow (#31)
        val inspFlow = expectSuccess("inspiratory_flow", mapOf("vt_l" to "0.5", "rr" to "12", "ie_x" to "3"))
        assertEquals("24.0", inspFlow.primaryValueFormatted)
        assertEquals("1.25", inspFlow.secondaryValueFormatted)
        assertTrue(inspFlow.interpretationEn.contains("square-wave", ignoreCase = true))

        // 4. Mean Airway Pressure (#32)
        val mpawConst = expectSuccess(
            "mean_airway_pressure",
            mapOf("waveform" to "CONSTANT_FLOW", "pip" to "30", "peep" to "5", "ti_sec" to "1", "ttot_sec" to "4")
        )
        assertEquals("8.125", mpawConst.primaryValueFormatted)
        val mpawSq = expectSuccess(
            "mean_airway_pressure",
            mapOf("waveform" to "SQUARE_PRESSURE", "pip" to "30", "peep" to "5", "ti_sec" to "1", "ttot_sec" to "4")
        )
        assertEquals("11.25", mpawSq.primaryValueFormatted)
        expectError("mean_airway_pressure", mapOf("pip" to "30", "peep" to "5", "ti_sec" to "1", "ttot_sec" to "4")) // missing waveform
        expectError("mean_airway_pressure", mapOf("waveform" to "CONSTANT_FLOW", "pip" to "30", "peep" to "5", "ti_sec" to "5", "ttot_sec" to "4")) // ti > ttot

        // 5. Minute Ventilation during IMV (#33)
        val imv = expectSuccess(
            "imv_minute_ventilation",
            mapOf("set_rate" to "8", "set_vt_l" to "0.6", "spont_rate" to "6", "spont_vt_l" to "0.3")
        )
        assertEquals("6.6", imv.primaryValueFormatted)
        expectError("imv_minute_ventilation", mapOf("set_rate" to "8", "set_vt_l" to "0.6")) // empty spontaneous inputs not 0

        // 6. Expired & Alveolar Minute Ventilation (#34)
        val veVa = expectSuccess("expired_alveolar_ventilation", mapOf("vt_ml" to "500", "rr" to "12", "vd_ml" to "150"))
        assertEquals("6.0", veVa.primaryValueFormatted)
        assertEquals("4.2", veVa.secondaryValueFormatted)
        expectError("expired_alveolar_ventilation", mapOf("vt_ml" to "400", "rr" to "12", "vd_ml" to "400")) // vd >= vt

        // 7. Rate for Desired PaCO2 (#35)
        val dRate = expectSuccess("desired_paco2_rate", mapOf("current_rate" to "12", "current_paco2" to "60", "desired_paco2" to "40"))
        assertEquals("18", dRate.primaryValueFormatted)
        val dRateSi = expectSuccess("desired_paco2_rate", mapOf("current_rate" to "12", "current_paco2" to "7.99932", "desired_paco2" to "5.33288"), UnitSystem.SI)
        assertEquals("18", dRateSi.primaryValueFormatted)

        // 8. I:E Ratio (#36)
        val ieFromRr = expectSuccess("ie_ratio", mapOf("mode" to "RR_TI", "rr" to "12", "ti_sec" to "1"))
        assertEquals("1:4", ieFromRr.primaryValueFormatted)
        val ieFromTiTe = expectSuccess("ie_ratio", mapOf("mode" to "TI_TE", "ti_sec" to "1", "te_sec" to "4"))
        assertEquals("1:4", ieFromTiTe.primaryValueFormatted)
        val ieInverse = expectSuccess("ie_ratio", mapOf("mode" to "TI_TE", "ti_sec" to "2", "te_sec" to "1"))
        assertEquals("1:0.5", ieInverse.primaryValueFormatted)
        expectError("ie_ratio", mapOf("mode" to "RR_TI", "rr" to "20", "ti_sec" to "3")) // Te = 0 rejected
        expectError("ie_ratio", mapOf("mode" to "RR_TI", "rr" to "20", "ti_sec" to "4")) // Te = -1 rejected
        expectError("ie_ratio", mapOf("rr" to "12", "ti_sec" to "1")) // missing mode

        // 9. Time Constant (#37)
        val tc = expectSuccess("time_constant", mapOf("resistance" to "10", "compliance_l" to "0.05"))
        assertEquals("0.5", tc.primaryValueFormatted)
        val tcText = tc.breakdownEn.joinToString(" ")
        assertTrue(tcText.contains("63%") && tcText.contains("86%") && tcText.contains("95%") && tcText.contains("98%") && tcText.contains("99%"))

        // 10. Lung Volumes & Capacities (#38)
        val lvFull = expectSuccess(
            "lung_volumes_capacities",
            mapOf("vt_ml" to "500", "irv_ml" to "3000", "erv_ml" to "1100", "rv_ml" to "1200")
        )
        assertEquals("5800", lvFull.primaryValueFormatted) // TLC
        assertTrue(lvFull.breakdownEn.any { it.contains("IC") && it.contains("3500") })
        assertTrue(lvFull.breakdownEn.any { it.contains("FRC") && it.contains("2300") })
        assertTrue(lvFull.breakdownEn.any { it.contains("VC") && it.contains("4600") })
        assertTrue(lvFull.breakdownEn.any { it.contains("TLC") && it.contains("5800") })

        // Partial capacity: only VT and IRV entered -> computes IC only, does not invent 0 for missing volumes
        val lvPartial = expectSuccess("lung_volumes_capacities", mapOf("vt_ml" to "500", "irv_ml" to "3000"))
        assertEquals("3500", lvPartial.primaryValueFormatted)
        assertTrue(lvPartial.breakdownEn.any { it.contains("FRC: not computed") })
        assertTrue(lvPartial.breakdownEn.any { it.contains("VC: not computed") })
        assertTrue(lvPartial.breakdownEn.any { it.contains("TLC: not computed") })
        expectError("lung_volumes_capacities", mapOf("vt_ml" to "500")) // insufficient components

        // 11. O2 Cylinder E (#39)
        val cylE = expectSuccess("o2_cylinder_e", mapOf("pressure" to "2000", "flow" to "2"))
        assertEquals("280.0", cylE.primaryValueFormatted)
        val cylESi = expectSuccess("o2_cylinder_e", mapOf("pressure" to "13789.514", "flow" to "0.0333333"), UnitSystem.SI)
        assertEquals("280.0", cylESi.primaryValueFormatted)

        // 12. O2 Cylinder H/K (#40)
        val cylHk = expectSuccess("o2_cylinder_hk", mapOf("pressure" to "2200", "flow" to "10"))
        assertEquals("690.8", cylHk.primaryValueFormatted)
        val cylHkSi = expectSuccess("o2_cylinder_hk", mapOf("pressure" to "15168.4654", "flow" to "0.1666667"), UnitSystem.SI)
        assertEquals("690.8", cylHkSi.primaryValueFormatted)
    }

    @Test
    fun unitConverters_roundTrips_flowAndCylinderPressureAndBloodGas() {
        // L/min <-> L/s
        val flowLs = UnitConverters.FLOW_LMIN_LS.toSi(60.0)
        assertEquals(1.0, flowLs, 1e-6)
        assertEquals(60.0, UnitConverters.FLOW_LMIN_LS.toConventional(flowLs), 1e-6)

        // psi <-> kPa (1 psi = 6.894757 kPa)
        val kpa = UnitConverters.CYLINDER_PRESSURE_PSI_KPA.toSi(2000.0)
        assertEquals(13789.514, kpa, 1e-4)
        assertEquals(2000.0, UnitConverters.CYLINDER_PRESSURE_PSI_KPA.toConventional(kpa), 1e-4)

        // mmHg <-> kPa
        val gasKpa = UnitConverters.PRESSURE_MMHG_KPA.toSi(75.0)
        assertEquals(75.0, UnitConverters.PRESSURE_MMHG_KPA.toConventional(gasKpa), 1e-4)
    }

    @Test
    fun calculators_rejectMissingOrImpossibleInputsAndEmitZeroTreatmentOrders() {
        // Missing required fields
        expectError("pf_ratio", emptyMap())
        expectError("bmi_bsa", mapOf("weight_kg" to "", "height_cm" to "175"))
        expectError("airway_resistance", emptyMap())
        expectError("o2_cylinder_e", mapOf("pressure" to "2000"))
        expectError("o2_cylinder_hk", mapOf("pressure" to "-100", "flow" to "10"))
        expectError("static_compliance", mapOf("vt_ml" to "400", "pplat" to "10", "peep" to "10"))
        expectError("dynamic_compliance", mapOf("vt_ml" to "400", "pip" to "10", "peep" to "10"))

        // Impossible physiological relationships
        expectError("compliance", mapOf("vt_ml" to "400", "pplat" to "10", "pip" to "20", "peep" to "10")) // pplat == peep
        expectError("compliance", mapOf("vt_ml" to "400", "pplat" to "25", "pip" to "20", "peep" to "10")) // pip < pplat
        expectError("driving_pressure", mapOf("pplat" to "8", "peep" to "12")) // pplat < peep
        expectError("map", mapOf("sbp" to "80", "dbp" to "100")) // sbp < dbp
        expectError("pf_ratio", mapOf("pao2" to "80", "fio2" to "1.5")) // fio2 > 1.0
        expectError("sf_ratio", mapOf("spo2" to "105", "fio2" to "0.40")) // spo2 > 100
        expectError("time_constant", mapOf("resistance" to "0", "compliance_l" to "0.05"))
        expectError("desired_paco2_rate", mapOf("current_rate" to "12", "current_paco2" to "60", "desired_paco2" to "0"))

        // Ensure no calculator metadata prescribes individual drug doses or ventilator settings
        val forbiddenTerms = listOf("prescribe", "administer", "give dose", "infuse ", "mg/kg/day", "should set", "recommended setting")
        MedicalCalculatorRegistry.allCalculators.forEach { def ->
            val blob = "${def.purposeEn} ${def.limitationsEn}".lowercase()
            forbiddenTerms.forEach { term ->
                assertFalse("Unexpected prescriptive term '$term' in ${def.id}", blob.contains(term))
            }
        }
    }
}
