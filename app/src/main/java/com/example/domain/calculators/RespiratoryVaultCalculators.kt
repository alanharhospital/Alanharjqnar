package com.example.domain.calculators

import com.example.domain.calculators.UnitConverters.BREATHS_MIN
import com.example.domain.calculators.UnitConverters.BEATS_MIN
import com.example.domain.calculators.UnitConverters.CMH2O_UNIT
import com.example.domain.calculators.UnitConverters.ELECTROLYTE_MEQ_MMOL
import com.example.domain.calculators.UnitConverters.FIO2_FRACTION
import com.example.domain.calculators.UnitConverters.FLOW_LMIN_LS
import com.example.domain.calculators.UnitConverters.HB_GDL_GL
import com.example.domain.calculators.UnitConverters.L_PER_MIN_UNIT
import com.example.domain.calculators.UnitConverters.ML_PER_CMH2O_UNIT
import com.example.domain.calculators.UnitConverters.MM_UNIT
import com.example.domain.calculators.UnitConverters.OXYGEN_CONTENT_MLDL
import com.example.domain.calculators.UnitConverters.PERCENT_UNIT
import com.example.domain.calculators.UnitConverters.PRESSURE_MMHG_KPA
import com.example.domain.calculators.UnitConverters.SECONDS_UNIT
import com.example.domain.calculators.UnitConverters.VOLUME_L
import com.example.domain.calculators.UnitConverters.VOLUME_ML
import com.example.domain.calculators.UnitConverters.WEIGHT_KG
import com.example.domain.calculators.UnitConverters.YEARS_UNIT
import com.example.domain.calculators.UnitConverters.formatDecimalTrimmed
import com.example.domain.calculators.UnitConverters.formatNumber
import com.example.domain.calculators.UnitConverters.readRequired
import kotlin.math.abs
import kotlin.math.pow

/**
 * Deduplication mappings, normal ranges, definitions, and pure-Kotlin evaluator
 * for all 51 new calculators introduced by `respiratory_care_calculators_vault.json`,
 * plus enrichment metadata for the 37 overlapping formulas already present in
 * [MedicalCalculatorRegistry] (totaling 88 vault entries with zero duplicate cards).
 */
internal object RespiratoryVaultCalculators {

    /**
     * Maps vault JSON calculator IDs that overlap existing [MedicalCalculatorRegistry] tools
     * to their canonical existing ID so existing cards are enriched without duplication.
     */
    val vaultIdToExistingRegistryId: Map<String, String> = mapOf(
        // VENT_MECH
        "c_stat" to "static_compliance",
        "c_dyn" to "dynamic_compliance",
        "raw" to "airway_resistance",
        "driving_p" to "driving_pressure",
        "time_const" to "time_constant",
        "paw_map" to "mean_airway_pressure",
        "ie_ratio" to "ie_ratio",
        // OXYGENATION
        "pf_ratio" to "pf_ratio",
        "pao2_ideal" to "pao2_alveolar_gas",
        "aa_grad" to "aa_gradient",
        "oi_index" to "oxygenation_index",
        "shunt_classic" to "shunt_fraction",
        "pao2_age" to "pao2_by_age",
        "o2_er" to "o2_extraction_ratio",
        // ABG_VENT
        "ve_min" to "expired_alveolar_ventilation",
        "va_alv" to "expired_alveolar_ventilation",
        "desired_rr" to "desired_paco2_rate",
        "desired_fio2" to "fio2_for_desired_pao2_proportional",
        "anion_gap" to "anion_gap",
        "ag_corrected" to "anion_gap",
        "delta_delta" to "delta_delta",
        "winters_co2" to "winters_formula",
        // HEMODYNAMICS
        "cao2" to "cao2",
        "cvo2" to "cvo2_mixed_venous",
        "vo2_total" to "vo2_fick",
        "map_calc" to "map",
        // WEANING
        "rsbi_tobin" to "rsbi",
        "ibw_ardsnet_m" to "pbw",
        "ibw_ardsnet_f" to "pbw",
        // PFT
        "tlc_volume" to "lung_volumes_capacities",
        "frc_capacity" to "lung_volumes_capacities",
        "ic_capacity" to "lung_volumes_capacities",
        // NEO_PED
        "peds_ett_uncuff" to "pediatric_ett_internal_diameter",
        "peds_ett_cuff" to "pediatric_ett_internal_diameter",
        // O2_EQUIP
        "o2_tank_e" to "o2_cylinder_e",
        "o2_tank_h" to "o2_cylinder_hk",
        "air_entrain" to "o2_air_entrainment_ratio"
    )

    val existingIdToVaultCategory: Map<String, RespiratoryVaultCategory> = mapOf(
        "static_compliance" to RespiratoryVaultCategory.VENT_MECH,
        "dynamic_compliance" to RespiratoryVaultCategory.VENT_MECH,
        "compliance" to RespiratoryVaultCategory.VENT_MECH,
        "airway_resistance" to RespiratoryVaultCategory.VENT_MECH,
        "driving_pressure" to RespiratoryVaultCategory.VENT_MECH,
        "time_constant" to RespiratoryVaultCategory.VENT_MECH,
        "mean_airway_pressure" to RespiratoryVaultCategory.VENT_MECH,
        "ie_ratio" to RespiratoryVaultCategory.VENT_MECH,
        "corrected_tidal_volume" to RespiratoryVaultCategory.VENT_MECH,
        "inspiratory_flow" to RespiratoryVaultCategory.VENT_MECH,
        "total_compliance" to RespiratoryVaultCategory.VENT_MECH,
        "resistive_pressure_spontaneous_flow" to RespiratoryVaultCategory.VENT_MECH,

        "pf_ratio" to RespiratoryVaultCategory.OXYGENATION,
        "sf_ratio" to RespiratoryVaultCategory.OXYGENATION,
        "rox_index" to RespiratoryVaultCategory.OXYGENATION,
        "pao2_alveolar_gas" to RespiratoryVaultCategory.OXYGENATION,
        "aa_gradient" to RespiratoryVaultCategory.OXYGENATION,
        "oxygenation_index" to RespiratoryVaultCategory.OXYGENATION,
        "shunt_fraction" to RespiratoryVaultCategory.OXYGENATION,
        "pao2_by_age" to RespiratoryVaultCategory.OXYGENATION,
        "o2_extraction_ratio" to RespiratoryVaultCategory.OXYGENATION,
        "cco2_end_capillary" to RespiratoryVaultCategory.OXYGENATION,

        "expired_alveolar_ventilation" to RespiratoryVaultCategory.ABG_VENT,
        "imv_minute_ventilation" to RespiratoryVaultCategory.ABG_VENT,
        "desired_paco2_rate" to RespiratoryVaultCategory.ABG_VENT,
        "fio2_for_desired_pao2_proportional" to RespiratoryVaultCategory.ABG_VENT,
        "fio2_for_desired_pao2_copd_rule" to RespiratoryVaultCategory.ABG_VENT,
        "pco2_to_dissolved_co2" to RespiratoryVaultCategory.ABG_VENT,
        "anion_gap" to RespiratoryVaultCategory.ABG_VENT,
        "delta_delta" to RespiratoryVaultCategory.ABG_VENT,
        "winters_formula" to RespiratoryVaultCategory.ABG_VENT,
        "corrected_sodium" to RespiratoryVaultCategory.ABG_VENT,
        "corrected_calcium" to RespiratoryVaultCategory.ABG_VENT,
        "serum_osmolality" to RespiratoryVaultCategory.ABG_VENT,

        "cao2" to RespiratoryVaultCategory.HEMODYNAMICS,
        "cvo2_mixed_venous" to RespiratoryVaultCategory.HEMODYNAMICS,
        "vo2_fick" to RespiratoryVaultCategory.HEMODYNAMICS,
        "map" to RespiratoryVaultCategory.HEMODYNAMICS,

        "rsbi" to RespiratoryVaultCategory.WEANING,
        "pbw" to RespiratoryVaultCategory.WEANING,

        "lung_volumes_capacities" to RespiratoryVaultCategory.PFT,

        "pediatric_ett_internal_diameter" to RespiratoryVaultCategory.NEO_PED,
        "suction_catheter_outer_diameter" to RespiratoryVaultCategory.NEO_PED,

        "o2_cylinder_e" to RespiratoryVaultCategory.O2_EQUIP,
        "o2_cylinder_hk" to RespiratoryVaultCategory.O2_EQUIP,
        "o2_air_entrainment_ratio" to RespiratoryVaultCategory.O2_EQUIP,
        "fio2_two_sources" to RespiratoryVaultCategory.O2_EQUIP,
        "dry_gas_partial_pressure" to RespiratoryVaultCategory.O2_EQUIP
    )

    /**
     * Normal reference ranges (Arabic, English) shown in collapsed card headers.
     */
    val normalRangesById: Map<String, Pair<String, String>> = mapOf(
        "static_compliance" to ("الطبيعي 50–100 mL/cmH2O" to "Normal 50–100 mL/cmH2O"),
        "dynamic_compliance" to ("الطبيعي 30–50 mL/cmH2O" to "Normal 30–50 mL/cmH2O"),
        "compliance" to ("Cstat 50–100 • Cdyn 30–50" to "Cstat 50–100 • Cdyn 30–50"),
        "airway_resistance" to ("الطبيعي 1–5 (منفسة < 10)" to "Normal 1–5 (Intubated < 10)"),
        "driving_pressure" to ("الهدف الآمن < 15 cmH2O" to "Lung-protective < 15 cmH2O"),
        "time_constant" to ("الطبيعي 0.5–0.7 ث (تفريغ 3τ)" to "Normal 0.5–0.7 s (3τ emptying)"),
        "mean_airway_pressure" to ("نموذجياً 5–15 cmH2O" to "Typical 5–15 cmH2O"),
        "ie_ratio" to ("الطبيعي 1:2 إلى 1:3" to "Normal 1:2 to 1:3"),
        "auto_peep" to ("الطبيعي 0 cmH2O" to "Normal 0 cmH2O"),
        "transpulm" to ("نهاية الشهيق < 25 cmH2O" to "End-insp < 25 cmH2O"),
        "elastance" to ("الطبيعي 10–20 cmH2O/L" to "Normal 10–20 cmH2O/L"),
        "tubing_loss" to ("~1.5–3 mL/cmH2O عامل الدارة" to "~1.5–3 mL/cmH2O tubing factor"),
        "wob_mech" to ("الطبيعي 0.3–0.6 J/L" to "Normal 0.3–0.6 J/L"),
        "insp_time" to ("البالغون 0.8–1.2 ث" to "Adults 0.8–1.2 sec"),
        "peak_plat_diff" to ("الطبيعي < 5 cmH2O" to "Normal < 5 cmH2O"),

        "pf_ratio" to ("الطبيعي > 400 • ARDS ≤ 300" to "Normal > 400 • ARDS ≤ 300"),
        "pao2_alveolar_gas" to ("هواء الغرفة ~100 mmHg" to "Room air ~100 mmHg"),
        "aa_gradient" to ("الشباب < 10–15 mmHg" to "Young adult < 10–15 mmHg"),
        "a_a_ratio" to ("الطبيعي ≥ 0.75" to "Normal ≥ 0.75"),
        "oxygenation_index" to ("< 15 مقبول • > 25 شديد" to "< 15 mild • > 25 severe"),
        "osi_noninvasive" to ("< 5 طبيعي • > 12 شديد" to "< 5 normal • > 12 severe"),
        "shunt_fraction" to ("الطبيعي < 5% (0.05)" to "Normal < 5% (0.05)"),
        "shunt_estimated" to ("الطبيعي < 5%" to "Normal < 5%"),
        "pao2_by_age" to ("100.1 − (0.323 × العمر)" to "100.1 − (0.323 × Age)"),
        "spo2_pao2_est" to ("SpO2 90% ≈ 60 mmHg" to "SpO2 90% ≈ 60 mmHg"),
        "p50_affinity" to ("الطبيعي ~26.6 mmHg" to "Normal ~26.6 mmHg"),
        "o2_extraction_ratio" to ("الطبيعي 22–30%" to "Normal 22–30%"),

        "expired_alveolar_ventilation" to ("VE 5–8 L/min • VA ~4.2" to "VE 5–8 L/min • VA ~4.2"),
        "vd_vt" to ("الطبيعي 0.20–0.40" to "Normal 0.20–0.40"),
        "desired_ve" to ("الطبيعي 5–8 L/min" to "Normal 5–8 L/min"),
        "desired_paco2_rate" to ("الطبيعي 12–20 bpm" to "Normal 12–20 bpm"),
        "desired_vt" to ("6–8 mL/kg PBW" to "6–8 mL/kg PBW"),
        "fio2_for_desired_pao2_proportional" to ("0.21 – 1.00" to "0.21 – 1.00"),
        "anion_gap" to ("الطبيعي 8–12 mEq/L" to "Normal 8–12 mEq/L"),
        "delta_delta" to ("نقي 1.0–2.0" to "Pure HAGMA 1.0–2.0"),
        "winters_formula" to ("الطبيعي 35–45 mmHg" to "Normal 35–45 mmHg"),
        "acute_resp_comp" to ("+1 mEq/L لكل +10 PaCO2" to "+1 mEq/L per +10 PaCO2"),
        "chronic_resp_comp" to ("+3.5 mEq/L لكل +10 PaCO2" to "+3.5 mEq/L per +10 PaCO2"),
        "abg_temp_corr" to ("37°C مرجعي (0.015 pH/°C)" to "37°C ref (0.015 pH/°C)"),

        "cao2" to ("الطبيعي 16–22 mL/dL" to "Normal 16–22 mL/dL"),
        "cvo2_mixed_venous" to ("الطبيعي 12–15 mL/dL" to "Normal 12–15 mL/dL"),
        "cav_o2" to ("الطبيعي 3.5–5.5 vol%" to "Normal 3.5–5.5 vol%"),
        "do2_total" to ("الطبيعي 900–1100 mL/min" to "Normal 900–1100 mL/min"),
        "do2_index" to ("الطبيعي 500–650 mL/min/m²" to "Normal 500–650 mL/min/m²"),
        "vo2_fick" to ("الطبيعي 200–250 mL/min" to "Normal 200–250 mL/min"),
        "vo2_index" to ("الطبيعي 110–160 mL/min/m²" to "Normal 110–160 mL/min/m²"),
        "fick_co" to ("الطبيعي 4–8 L/min" to "Normal 4–8 L/min"),
        "map" to ("الطبيعي 70–100 mmHg" to "Normal 70–100 mmHg"),
        "svr_calc" to ("الطبيعي 800–1200 dynes·s·cm⁻⁵" to "Normal 800–1200 dynes·s·cm⁻⁵"),
        "pvr_calc" to ("الطبيعي 100–250 dynes·s·cm⁻⁵" to "Normal 100–250 dynes·s·cm⁻⁵"),
        "stroke_vol" to ("الطبيعي 60–100 mL/beat" to "Normal 60–100 mL/beat"),

        "rsbi" to ("النجاح المحتمل < 105" to "Weaning favorable < 105"),
        "pbw" to ("الحجم الواقي 6 mL/kg" to "Protective Vt 6 mL/kg"),
        "cuff_leak" to ("سليم > 110 mL (أو > 10–15%)" to "Pass > 110 mL (or > 10–15%)"),
        "mip_nif" to ("مقبول أكثر سلبية من -20" to "Pass stronger than -20 cmH2O"),
        "mep_cough" to ("مقبول > +40 cmH2O" to "Pass > +40 cmH2O"),
        "vital_cap_w" to ("مقبول > 10–15 mL/kg" to "Weaning pass > 10–15 mL/kg"),
        "p01_drive" to ("الطبيعي 0.5–1.5 cmH2O" to "Normal 0.5–1.5 cmH2O"),
        "crop_score" to ("نجاح الفطام > 13" to "Weaning pass > 13"),
        "burns_wean" to ("النجاح > 50% (≥ 13/26)" to "Favorable > 50% (≥ 13/26)"),
        "ett_depth_ad" to ("21–23 cm عند الشفاه" to "21–23 cm at incisors/lips"),

        "fev1_fvc" to ("الطبيعي ≥ 70–75%" to "Normal ≥ 70–75%"),
        "bd_reversibility" to ("إيجابي ≥ 12% و ≥ 200 mL" to "Positive ≥ 12% & ≥ 200 mL"),
        "lung_volumes_capacities" to ("TLC ~5.8 L • FRC ~2.3 L" to "TLC ~5.8 L • FRC ~2.3 L"),
        "rv_tlc_ratio" to ("الطبيعي 20–35%" to "Normal 20–35%"),
        "dlco_corr" to ("الطبيعي 80–120% متوقع" to "Normal 80–120% predicted"),

        "pediatric_ett_internal_diameter" to ("غير مبالن (العمر/4)+4" to "Uncuffed (Age/4)+4"),
        "peds_ett_depth" to ("(العمر ÷ 2) + 12 cm" to "(Age / 2) + 12 cm"),
        "neo_ett_depth" to ("الوزن (kg) + 6 cm" to "Weight (kg) + 6 cm"),
        "neo_vt_safe" to ("4–6 mL/kg" to "4–6 mL/kg"),
        "apgar_newborn" to ("طبيعي 7–10 نقاط" to "Normal 7–10 / 10"),
        "silverman_index" to ("طبيعي 0 • شديد > 7" to "Normal 0 • Severe > 7"),
        "hfov_dco2" to ("يتناسب مع Freq × Vt²" to "Proportional to Freq × Vt²"),

        "o2_cylinder_e" to ("عامل E = 0.28 L/psi" to "Factor E = 0.28 L/psi"),
        "o2_cylinder_hk" to ("عامل H/K = 3.14 L/psi" to "Factor H/K = 3.14 L/psi"),
        "liquid_o2_dur" to ("عامل السائل = 344 L/lb" to "Liquid factor = 344 L/lb"),
        "o2_air_entrainment_ratio" to ("فنتوري 24–50%" to "Venturi 24–50%"),
        "total_flow_vent" to ("يتجاوز ذروة الشهيق ≥ 30–40 L/min" to "Exceed peak demand ≥ 30–40 L/min"),
        "heliox_factor" to ("معامل 80/20 = 1.8 • 70/30 = 1.6" to "80/20 = 1.8 • 70/30 = 1.6"),
        "humidity_deficit" to ("الطبيعي عند 37°C = 43.8 mg/L" to "BTPS at 37°C = 43.8 mg/L"),
        "boyles_law" to ("P1 × V1 = P2 × V2" to "P1 × V1 = P2 × V2"),
        "charles_law" to ("V1 / T1(K) = V2 / T2(K)" to "V1 / T1(K) = V2 / T2(K)"),
        "poiseuille_law" to ("R ∝ 1 / r⁴ (نصف القطر → 16×)" to "R ∝ 1 / r⁴ (Half radius → 16×)")
    )

    val outputUnitsById: Map<String, String> = mapOf(
        "static_compliance" to "mL/cmH2O",
        "dynamic_compliance" to "mL/cmH2O",
        "compliance" to "mL/cmH2O",
        "airway_resistance" to "cmH2O/L/s",
        "driving_pressure" to "cmH2O",
        "time_constant" to "seconds",
        "mean_airway_pressure" to "cmH2O",
        "ie_ratio" to "Ratio",
        "corrected_tidal_volume" to "mL",
        "inspiratory_flow" to "L/min",
        "total_compliance" to "mL/cmH2O",
        "resistive_pressure_spontaneous_flow" to "cmH2O",
        "pf_ratio" to "mmHg",
        "sf_ratio" to "Index",
        "rox_index" to "Index",
        "pao2_alveolar_gas" to "mmHg",
        "aa_gradient" to "mmHg",
        "oxygenation_index" to "Index",
        "shunt_fraction" to "% / fraction",
        "pao2_by_age" to "mmHg",
        "o2_extraction_ratio" to "%",
        "cco2_end_capillary" to "mL/dL",
        "expired_alveolar_ventilation" to "L/min",
        "imv_minute_ventilation" to "L/min",
        "desired_paco2_rate" to "bpm",
        "fio2_for_desired_pao2_proportional" to "decimal",
        "fio2_for_desired_pao2_copd_rule" to "% FiO2",
        "pco2_to_dissolved_co2" to "mmol/L",
        "anion_gap" to "mEq/L",
        "delta_delta" to "Ratio",
        "winters_formula" to "mmHg",
        "corrected_sodium" to "mEq/L",
        "corrected_calcium" to "mg/dL",
        "serum_osmolality" to "mOsm/kg",
        "cao2" to "vol% (mL/dL)",
        "cvo2_mixed_venous" to "vol% (mL/dL)",
        "vo2_fick" to "mL/min",
        "map" to "mmHg",
        "rsbi" to "Index",
        "pbw" to "kg",
        "lung_volumes_capacities" to "mL",
        "pediatric_ett_internal_diameter" to "mm ID",
        "suction_catheter_outer_diameter" to "mm OD / Fr",
        "o2_cylinder_e" to "minutes",
        "o2_cylinder_hk" to "minutes",
        "o2_air_entrainment_ratio" to "Ratio / L/min",
        "fio2_two_sources" to "%",
        "dry_gas_partial_pressure" to "mmHg"
    )

    private val PFT_L_UNIT = UnitConversionSpec("L", "L")
    private val BODY_WEIGHT_LBS_UNIT = UnitConversionSpec("lbs", "lbs")
    private val HUMIDITY_MG_L_UNIT = UnitConversionSpec("mg/L", "mg/L")
    private val HERTZ_UNIT = UnitConversionSpec("Hz", "Hz")
    private val TEMP_CELSIUS_UNIT = UnitConversionSpec("°C", "°C")
    private val CO_L_MIN_UNIT = UnitConversionSpec("L/min", "L/min")
    private val CI_L_MIN_M2_UNIT = UnitConversionSpec("L/min/m²", "L/min/m²")
    private val DLCO_UNIT = UnitConversionSpec("mL/min/mmHg", "mL/min/mmHg")
    private val SCORE_POINTS_UNIT = UnitConversionSpec("points", "points")

    val newVaultCategoryById: Map<String, RespiratoryVaultCategory> = mapOf(
        // VENT_MECH (7)
        "auto_peep" to RespiratoryVaultCategory.VENT_MECH,
        "transpulm" to RespiratoryVaultCategory.VENT_MECH,
        "elastance" to RespiratoryVaultCategory.VENT_MECH,
        "tubing_loss" to RespiratoryVaultCategory.VENT_MECH,
        "wob_mech" to RespiratoryVaultCategory.VENT_MECH,
        "insp_time" to RespiratoryVaultCategory.VENT_MECH,
        "peak_plat_diff" to RespiratoryVaultCategory.VENT_MECH,
        // OXYGENATION (5)
        "a_a_ratio" to RespiratoryVaultCategory.OXYGENATION,
        "osi_noninvasive" to RespiratoryVaultCategory.OXYGENATION,
        "shunt_estimated" to RespiratoryVaultCategory.OXYGENATION,
        "spo2_pao2_est" to RespiratoryVaultCategory.OXYGENATION,
        "p50_affinity" to RespiratoryVaultCategory.OXYGENATION,
        // ABG_VENT (6)
        "vd_vt" to RespiratoryVaultCategory.ABG_VENT,
        "desired_ve" to RespiratoryVaultCategory.ABG_VENT,
        "desired_vt" to RespiratoryVaultCategory.ABG_VENT,
        "acute_resp_comp" to RespiratoryVaultCategory.ABG_VENT,
        "chronic_resp_comp" to RespiratoryVaultCategory.ABG_VENT,
        "abg_temp_corr" to RespiratoryVaultCategory.ABG_VENT,
        // HEMODYNAMICS (8)
        "cav_o2" to RespiratoryVaultCategory.HEMODYNAMICS,
        "do2_total" to RespiratoryVaultCategory.HEMODYNAMICS,
        "do2_index" to RespiratoryVaultCategory.HEMODYNAMICS,
        "vo2_index" to RespiratoryVaultCategory.HEMODYNAMICS,
        "fick_co" to RespiratoryVaultCategory.HEMODYNAMICS,
        "svr_calc" to RespiratoryVaultCategory.HEMODYNAMICS,
        "pvr_calc" to RespiratoryVaultCategory.HEMODYNAMICS,
        "stroke_vol" to RespiratoryVaultCategory.HEMODYNAMICS,
        // WEANING (8)
        "cuff_leak" to RespiratoryVaultCategory.WEANING,
        "mip_nif" to RespiratoryVaultCategory.WEANING,
        "mep_cough" to RespiratoryVaultCategory.WEANING,
        "vital_cap_w" to RespiratoryVaultCategory.WEANING,
        "p01_drive" to RespiratoryVaultCategory.WEANING,
        "crop_score" to RespiratoryVaultCategory.WEANING,
        "burns_wean" to RespiratoryVaultCategory.WEANING,
        "ett_depth_ad" to RespiratoryVaultCategory.WEANING,
        // PFT (4)
        "fev1_fvc" to RespiratoryVaultCategory.PFT,
        "bd_reversibility" to RespiratoryVaultCategory.PFT,
        "rv_tlc_ratio" to RespiratoryVaultCategory.PFT,
        "dlco_corr" to RespiratoryVaultCategory.PFT,
        // NEO_PED (6)
        "peds_ett_depth" to RespiratoryVaultCategory.NEO_PED,
        "neo_ett_depth" to RespiratoryVaultCategory.NEO_PED,
        "neo_vt_safe" to RespiratoryVaultCategory.NEO_PED,
        "apgar_newborn" to RespiratoryVaultCategory.NEO_PED,
        "silverman_index" to RespiratoryVaultCategory.NEO_PED,
        "hfov_dco2" to RespiratoryVaultCategory.NEO_PED,
        // O2_EQUIP (7)
        "liquid_o2_dur" to RespiratoryVaultCategory.O2_EQUIP,
        "total_flow_vent" to RespiratoryVaultCategory.O2_EQUIP,
        "heliox_factor" to RespiratoryVaultCategory.O2_EQUIP,
        "humidity_deficit" to RespiratoryVaultCategory.O2_EQUIP,
        "boyles_law" to RespiratoryVaultCategory.O2_EQUIP,
        "charles_law" to RespiratoryVaultCategory.O2_EQUIP,
        "poiseuille_law" to RespiratoryVaultCategory.O2_EQUIP
    )

    val newDefinitions: List<CalculatorDefinition> = listOf(
        // 58. Auto-PEEP
        CalculatorDefinition(
            id = "auto_peep",
            number = 58,
            abbreviation = "Auto-PEEP",
            nameEn = "Intrinsic / Auto-PEEP",
            nameAr = "الـ PEEP الداخلي Auto-PEEP",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.MECHANICAL_VENTILATION_MECHANICS,
            purposeEn = "Quantifies occult dynamic hyperinflation by subtracting set PEEP from total end-expiratory hold pressure.",
            purposeAr = "كشف الهواء المحبوس وخطر الرضح الضغطي عبر طرح PEEP المضبوط من إجمالي PEEP عند حبس الزفير.",
            formulaEn = "Auto-PEEP = Total PEEP - Set PEEP",
            formulaAr = "Auto-PEEP = Total PEEP - Set PEEP",
            workedExampleEn = "Total PEEP 14 - Set PEEP 5 = 9.0 cmH2O intrinsic PEEP.",
            workedExampleAr = "Total PEEP 14 - Set PEEP 5 = 9.0 cmH2O.",
            limitationsEn = "Requires passive end-expiratory hold maneuver without active expiratory muscle contraction.",
            limitationsAr = "يتطلب مناورة توقف زفيري سلبي دون انقباض عضلي زفيري نشط.",
            primaryReference = "Respiratory Care Calculations; Egan's Fundamentals of Respiratory Care.",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("total_peep", "Total PEEP (Expiratory Hold)", "إجمالي PEEP المقاس", unitSpec = CMH2O_UNIT, minConventional = 0.0, maxConventional = 60.0),
                CalculatorInputFieldSpec("set_peep", "Set External PEEP", "قيمة PEEP المضبوطة", unitSpec = CMH2O_UNIT, minConventional = 0.0, maxConventional = 50.0)
            )
        ),

        // 59. Transpulmonary Pressure (Ptp)
        CalculatorDefinition(
            id = "transpulm",
            number = 59,
            abbreviation = "Ptp",
            nameEn = "End-Inspiratory Transpulmonary Pressure (Ptp)",
            nameAr = "الضغط عبر الرئوي Ptp",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.MECHANICAL_VENTILATION_MECHANICS,
            purposeEn = "Isolates true alveolar distending pressure across the lung parenchyma from stiff chest wall effects.",
            purposeAr = "عزل تأثير جدار الصدر المتيبس والبدانة لحساب ضغط تمدد الرئة الحقيقي.",
            formulaEn = "Ptp = Pplat - Pesophageal",
            formulaAr = "Ptp = Pplat - Pesophageal",
            workedExampleEn = "Pplat 30 - Pesophageal 14 = 16.0 cmH2O.",
            workedExampleAr = "Pplat 30 - الضغط المريئي 14 = 16.0 cmH2O.",
            limitationsEn = "Requires properly positioned and calibrated esophageal balloon catheter.",
            limitationsAr = "يتطلب بالوناً مريئياً معايرًا وموضوعاً بدقة.",
            primaryReference = "Respiratory Care Calculations; Talmor D et al., NEJM 2008.",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("pplat", "Plateau Pressure (Pplat)", "ضغط الهضبة Pplat", unitSpec = CMH2O_UNIT, minConventional = 0.0, maxConventional = 100.0),
                CalculatorInputFieldSpec("pes", "Esophageal Pressure (Pes)", "الضغط المريئي Pesophageal", unitSpec = CMH2O_UNIT, minConventional = -20.0, maxConventional = 60.0)
            )
        ),

        // 60. Static Elastance (Estat)
        CalculatorDefinition(
            id = "elastance",
            number = 60,
            abbreviation = "Estat",
            nameEn = "Static Respiratory Elastance (Estat)",
            nameAr = "مرونة الارتداد السنخي Estat",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.MECHANICAL_VENTILATION_MECHANICS,
            purposeEn = "Measures lung stiffness (reciprocal of compliance) per liter of tidal inflation.",
            purposeAr = "قياس معاوقة الرئة للانتفاخ (عكس المطاوعة الساكنة).",
            formulaEn = "Estat = (Pplat - PEEP) / Vt(L)",
            formulaAr = "Estat = (Pplat - PEEP) ÷ الحجم الجاري (لتر)",
            workedExampleEn = "(24 - 10) / 0.42 L = 33.3 cmH2O/L.",
            workedExampleAr = "(24 - 10) ÷ 0.42 لتر = 33.3 cmH2O/L.",
            limitationsEn = "Requires passive end-inspiratory hold; elevated in ARDS, pulmonary edema, or chest wall restriction.",
            limitationsAr = "يتطلب توقفاً شهيقياً سلبياً؛ يرتفع في تيبس الرئة أو جدار الصدر.",
            primaryReference = "Respiratory Care Calculations; Hess DR, Respir Care 2014.",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("pplat", "Plateau Pressure (Pplat)", "ضغط الهضبة Pplat", unitSpec = CMH2O_UNIT, minConventional = 1.0, maxConventional = 100.0),
                CalculatorInputFieldSpec("peep", "Total PEEP", "إجمالي PEEP", unitSpec = CMH2O_UNIT, minConventional = 0.0, maxConventional = 50.0),
                CalculatorInputFieldSpec("vt_l", "Tidal Volume (Vt in L)", "الحجم الجاري (لتر)", unitSpec = VOLUME_L, minConventional = 0.05, maxConventional = 3.0)
            )
        ),

        // 61. Tubing Compressible Volume Loss
        CalculatorDefinition(
            id = "tubing_loss",
            number = 61,
            abbreviation = "Vloss",
            nameEn = "Circuit Tubing Compressible Volume Loss",
            nameAr = "الحجم الضائع في الوصلات",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.MECHANICAL_VENTILATION_MECHANICS,
            purposeEn = "Calculates gas volume compressed inside circuit tubing rather than delivered to patient alveoli.",
            purposeAr = "حساب الحجم المنضغط في أنابيب الدارة لتصحيح الحجم الفعلي الواصل للمريض.",
            formulaEn = "Volume Lost = Circuit Factor × (Ppeak - PEEP)",
            formulaAr = "الحجم الضائع = معامل الدارة × (Ppeak - PEEP)",
            workedExampleEn = "Factor 2.5 mL/cmH2O × (30 - 5) = 62.5 mL.",
            workedExampleAr = "معامل 2.5 × (30 - 5) = 62.5 مل.",
            limitationsEn = "Most modern ICU ventilators compensate automatically when circuit compliance is measured pre-use.",
            limitationsAr = "أجهزة العناية الحديثة تعوّضه آلياً بعد اختبار التسريب المسبق للدارة.",
            primaryReference = "Respiratory Care Calculations; Egan's Fundamentals.",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("circuit_factor", "Circuit Compliance Factor", "معامل مطاوعة الدارة", unitSpec = ML_PER_CMH2O_UNIT, minConventional = 0.1, maxConventional = 20.0),
                CalculatorInputFieldSpec("ppeak", "Peak Inspiratory Pressure (Ppeak)", "ضغط الذروة Ppeak", unitSpec = CMH2O_UNIT, minConventional = 1.0, maxConventional = 120.0),
                CalculatorInputFieldSpec("peep", "PEEP", "PEEP", unitSpec = CMH2O_UNIT, minConventional = 0.0, maxConventional = 50.0)
            )
        ),

        // 62. Mechanical Work of Breathing (WOB)
        CalculatorDefinition(
            id = "wob_mech",
            number = 62,
            abbreviation = "WOB",
            nameEn = "Mechanical Work of Breathing (WOB)",
            nameAr = "شغل ومجهود التنفس WOB",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.MECHANICAL_VENTILATION_MECHANICS,
            purposeEn = "Estimates mechanical work of inflation (Joules per breath and Joules per liter) from pressure change and tidal volume.",
            purposeAr = "قياس إجهاد عضلات التنفس واستهلاك الطاقة من فرق الضغط والحجم.",
            formulaEn = "WOB (J/L) = ΔP (cmH2O) × 0.098; Work/breath (J) = 0.098 × ΔP × ΔV (L)",
            formulaAr = "WOB (J/L) = ΔP × 0.098؛ وشغل النفس = 0.098 × ΔP × ΔV",
            workedExampleEn = "ΔP 10 cmH2O, ΔV 0.50 L -> 0.98 J/L (0.49 J/breath).",
            workedExampleAr = "ΔP 10، ΔV 0.50 لتر -> 0.98 J/L (0.49 جول/نفس).",
            limitationsEn = "1 cmH2O·L = 0.09807 J; Campbell diagram integration is required for total patient work.",
            limitationsAr = "يستخدم عامل التحويل 0.098 جول لكل cmH2O·L؛ القياس الدقيق يتطلب بالوناً مريئياً.",
            primaryReference = "Respiratory Care Calculations; Otis AB, Physiol Rev 1954.",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("delta_p", "Inflation Pressure Change (ΔP)", "تغير الضغط (ΔP)", unitSpec = CMH2O_UNIT, minConventional = 0.1, maxConventional = 100.0),
                CalculatorInputFieldSpec("delta_v_l", "Volume Change (ΔV in L)", "تغير الحجم (ΔV باللتر)", unitSpec = VOLUME_L, minConventional = 0.05, maxConventional = 3.0)
            )
        ),

        // 63. Inspiratory Time from Flow (Ti)
        CalculatorDefinition(
            id = "insp_time",
            number = 63,
            abbreviation = "Ti",
            nameEn = "Inspiratory Time from Constant Flow (Ti)",
            nameAr = "زمن الشهيق من التدفق Ti",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.VENTILATION_TIMING,
            purposeEn = "Calculates inspiratory time in seconds from delivered tidal volume and constant inspiratory flow.",
            purposeAr = "تحديد زمن الشهيق بدقة من الحجم الجاري ومعدل التدفق الثابت.",
            formulaEn = "Ti (sec) = Vt(L) / (Flow(L/min) / 60)",
            formulaAr = "Ti (ث) = Vt(L) ÷ (التدفق [لتر/د] ÷ 60)",
            workedExampleEn = "Vt 0.50 L, Flow 60 L/min (1 L/s) -> Ti = 0.50 sec.",
            workedExampleAr = "Vt 0.50 لتر، تدفق 60 لتر/د -> Ti = 0.50 ثانية.",
            limitationsEn = "Assumes square-wave (constant) flow with no end-inspiratory pause.",
            limitationsAr = "يفترض تدفقاً ثابتاً (موجة مربعة) دون وقفة شهيقية.",
            primaryReference = "Respiratory Care Calculations; Pilbeam's Mechanical Ventilation.",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("vt_l", "Tidal Volume (Vt in L)", "الحجم الجاري (لتر)", unitSpec = VOLUME_L, minConventional = 0.05, maxConventional = 3.0),
                CalculatorInputFieldSpec("flow_lmin", "Inspiratory Flow", "التدفق الشهيقي", unitSpec = L_PER_MIN_UNIT, minConventional = 1.0, maxConventional = 240.0)
            )
        ),

        // 64. Peak-Plateau Gradient
        CalculatorDefinition(
            id = "peak_plat_diff",
            number = 64,
            abbreviation = "PIP-Pplat",
            nameEn = "Peak-to-Plateau Pressure Gradient",
            nameAr = "ممال الضغط Peak-Pplat",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.MECHANICAL_VENTILATION_MECHANICS,
            purposeEn = "Rapid bedside indicator separating resistive airway pressure from alveolar plateau compliance.",
            purposeAr = "المؤشر الفوري لمقاومة الشعب الهوائية (التمييز بين التشنج/الإفرازات وتيبس الرئة).",
            formulaEn = "Gradient = Ppeak - Pplat",
            formulaAr = "الممال = Ppeak - Pplat",
            workedExampleEn = "Ppeak 34 - Pplat 22 = 12.0 cmH2O (elevated resistive gradient).",
            workedExampleAr = "Ppeak 34 - Pplat 22 = 12.0 cmH2O.",
            limitationsEn = "Requires constant-flow volume control ventilation; normally < 5 cmH2O.",
            limitationsAr = "يتطلب نمط الحجم المضبوط ثابت التدفق؛ القيمة الطبيعية أقل من 5 cmH2O.",
            primaryReference = "Respiratory Care Calculations; The Ventilator Book.",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("ppeak", "Peak Inspiratory Pressure (Ppeak)", "ضغط الذروة Ppeak", unitSpec = CMH2O_UNIT, minConventional = 1.0, maxConventional = 140.0),
                CalculatorInputFieldSpec("pplat", "Plateau Pressure (Pplat)", "ضغط الهضبة Pplat", unitSpec = CMH2O_UNIT, minConventional = 0.0, maxConventional = 120.0)
            )
        ),

        // 65. Arterial-Alveolar Oxygen Ratio (a/A)
        CalculatorDefinition(
            id = "a_a_ratio",
            number = 65,
            abbreviation = "a/A",
            nameEn = "Arterial-to-Alveolar Oxygen Ratio (a/A)",
            nameAr = "النسبة الشريانية السنخية a/A",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.OXYGENATION_AND_CONTENT,
            purposeEn = "Evaluates oxygen transfer stability across the alveolar-capillary membrane independently of FiO2 shifts.",
            purposeAr = "تقييم ثبات انتشار الأكسجين عبر الغشاء السنخي الشعيري عند تغير FiO2.",
            formulaEn = "a/A Ratio = PaO2 / PAO2",
            formulaAr = "a/A = PaO2 ÷ PAO2",
            workedExampleEn = "PaO2 85 / PAO2 100 = 0.85 (normal ≥ 0.75).",
            workedExampleAr = "PaO2 85 ÷ PAO2 100 = 0.85.",
            limitationsEn = "Less sensitive than A-a gradient to age-related shifts, though intrapulmonary shunt alters it.",
            limitationsAr = "تبقى مستقرة نسبياً عند تغيير FiO2 مقارنة بتدرج A-a.",
            primaryReference = "Respiratory Care Calculations; Gilbert R & Keighley JF, Am Rev Respir Dis 1974.",
            supportsUnitToggle = true,
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("pao2", "Arterial PaO2", "الضغط الشرياني PaO2", unitSpec = PRESSURE_MMHG_KPA, minConventional = 10.0, maxConventional = 700.0),
                CalculatorInputFieldSpec("cap_pao2", "Alveolar PAO2", "الضغط السنخي PAO2", unitSpec = PRESSURE_MMHG_KPA, minConventional = 20.0, maxConventional = 760.0)
            )
        ),

        // 66. Non-Invasive Oxygen Saturation Index (OSI)
        CalculatorDefinition(
            id = "osi_noninvasive",
            number = 66,
            abbreviation = "OSI",
            nameEn = "Oxygen Saturation Index (OSI)",
            nameAr = "مؤشر الأكسجة اللاباضع OSI",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.OXYGENATION_AND_CONTENT,
            purposeEn = "Non-invasive surrogate of Oxygenation Index substituting pulse oximetry SpO2 for arterial PaO2.",
            purposeAr = "تقييم الأكسجة غير الباضع في العناية عبر SpO2 بديلاً عن غازات الدم الشريانية.",
            formulaEn = "OSI = (MAP × FiO2 × 100) / SpO2",
            formulaAr = "OSI = (متوسط ضغط المجرى MAP × FiO2 × 100) ÷ SpO2",
            workedExampleEn = "MAP 14, FiO2 0.60, SpO2 94% -> (14 × 60) / 94 = 8.9.",
            workedExampleAr = "MAP 14، FiO2 0.60، SpO2 94% -> 8.9.",
            limitationsEn = "Valid only when SpO2 ≤ 97% on the steep portion of oxyhemoglobin dissociation curve.",
            limitationsAr = "أدق ما يكون عندما يكون SpO2 ≤ 97%؛ يتأثر بضعف التروية المحيطية.",
            primaryReference = "PALICC Pediatric ARDS Consensus; DesPrez K et al., Chest 2017.",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("mpaw", "Mean Airway Pressure (MAP)", "متوسط ضغط المجرى MAP", unitSpec = CMH2O_UNIT, minConventional = 1.0, maxConventional = 60.0),
                CalculatorInputFieldSpec("fio2", "FiO2 (decimal 0.21–1.0)", "FiO2 (كسر عشري 0.21–1.0)", unitSpec = FIO2_FRACTION, minConventional = 0.21, maxConventional = 1.0),
                CalculatorInputFieldSpec("spo2", "SpO2 (%)", "تشبع الأكسجين SpO2 (%)", unitSpec = PERCENT_UNIT, minConventional = 30.0, maxConventional = 100.0)
            )
        ),

        // 67. Estimated Shunt on 100% O2
        CalculatorDefinition(
            id = "shunt_estimated",
            number = 67,
            abbreviation = "Est Qs/Qt",
            nameEn = "Estimated Intrapulmonary Shunt (100% O2)",
            nameAr = "التحويلة التقريبية على 100% O2",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.OXYGENATION_AND_CONTENT,
            purposeEn = "Rapidly estimates venous admixture fraction without a pulmonary artery catheter assuming a-v O2 difference of 4 vol% (or user-entered).",
            purposeAr = "تقدير الشنت سريعاً دون قسطرة شريان رئوي عند تنفس أكسجين 100%.",
            formulaEn = "Qs/Qt (%) = [((PAO2 - PaO2) × 0.0031) / (4.0 + (PAO2 - PaO2) × 0.0031)] × 100",
            formulaAr = "Qs/Qt% = [((PAO2 - PaO2) × 0.0031) ÷ (4 + Diff × 0.0031)] × 100",
            workedExampleEn = "PAO2 673, PaO2 373 (Diff 300) -> (0.93) / (4 + 0.93) = 18.9%.",
            workedExampleAr = "PAO2 673، PaO2 373 (الفرق 300) -> 18.9%.",
            limitationsEn = "Assumes FiO2 = 1.00 (100% O2) so hemoglobin is fully saturated, and assumed C(a-v)O2 ≈ 4.0 vol%.",
            limitationsAr = "يفترض FiO2 = 100% وثبات فرق المحتوى الشرياني الوريدي عند 4 vol%.",
            primaryReference = "Respiratory Care Calculations; Chiang ST, J Appl Physiol 1968.",
            supportsUnitToggle = true,
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("cap_pao2", "Alveolar PAO2 (at 100% O2)", "الضغط السنخي PAO2", unitSpec = PRESSURE_MMHG_KPA, minConventional = 100.0, maxConventional = 760.0),
                CalculatorInputFieldSpec("pao2", "Arterial PaO2", "الضغط الشرياني PaO2", unitSpec = PRESSURE_MMHG_KPA, minConventional = 20.0, maxConventional = 760.0)
            )
        ),

        // 68. SpO2 to Estimated PaO2 (Severinghaus)
        CalculatorDefinition(
            id = "spo2_pao2_est",
            number = 68,
            abbreviation = "SpO2→PaO2",
            nameEn = "Estimated PaO2 from SpO2 (Severinghaus)",
            nameAr = "تقدير PaO2 من SpO2",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.OXYGENATION_AND_CONTENT,
            purposeEn = "Inverts Severinghaus oxygen-hemoglobin dissociation relation to approximate PaO2 from pulse oximetry.",
            purposeAr = "الاسترشاد السريع بمنحنى تفكك الأكسجين لتقدير PaO2 من قراءة SpO2.",
            formulaEn = "Severinghaus inverse relation (90% ≈ 60 mmHg; 95% ≈ 75–80 mmHg)",
            formulaAr = "قاعدة Severinghaus القياسية (90% ≈ 60 mmHg)",
            workedExampleEn = "SpO2 90% -> estimated PaO2 ≈ 58.6 mmHg (~60 mmHg).",
            workedExampleAr = "SpO2 90% -> PaO2 التقديري ≈ 58.6 mmHg.",
            limitationsEn = "Assumes normal pH (7.40), 37°C, normal 2,3-DPG; inaccurate when SpO2 ≥ 98%.",
            limitationsAr = "يفترض درجة حرارة 37°C وpH 7.40؛ تنخفض الدقة عند تشبع ≥ 98%.",
            primaryReference = "Severinghaus JW, J Appl Physiol 1979;46(3):599-602.",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("spo2", "SpO2 (%)", "تشبع الأكسجين SpO2 (%)", unitSpec = PERCENT_UNIT, minConventional = 40.0, maxConventional = 99.5)
            )
        ),

        // 69. Hemoglobin P50 Affinity
        CalculatorDefinition(
            id = "p50_affinity",
            number = 69,
            abbreviation = "P50",
            nameEn = "Hemoglobin-Oxygen Affinity (P50)",
            nameAr = "نقطة P50 لألفة الخضاب",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.OXYGENATION_AND_CONTENT,
            purposeEn = "Estimates PO2 at 50% hemoglobin saturation via Hill approximation to identify left or right curve shifts.",
            purposeAr = "تقييم انزياح منحنى تفكك الأكسجين لليمين (فقدان الألفة) أو اليسار (زيادة الألفة).",
            formulaEn = "P50 = PO2 × ((100 - SO2) / SO2)^(1 / 2.7)",
            formulaAr = "P50 = PO2 × ((100 - SO2) ÷ SO2)^(1/2.7) (الطبيعي 26.6 mmHg)",
            workedExampleEn = "PO2 40 mmHg, SO2 75% -> P50 = 26.6 mmHg (normal affinity).",
            workedExampleAr = "PO2 40، SO2 75% -> P50 = 26.6 mmHg.",
            limitationsEn = "Most reliable on venous/arterial samples with saturation between 20% and 85%.",
            limitationsAr = "أعلى دقة عند قياسه بعينة يتراوح تشبعها بين 20% و85%.",
            primaryReference = "Respiratory Care Calculations; Hill AV, J Physiol 1910.",
            supportsUnitToggle = true,
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("po2", "Measured PO2", "ضغط الأكسجين المقاس PO2", unitSpec = PRESSURE_MMHG_KPA, minConventional = 5.0, maxConventional = 200.0),
                CalculatorInputFieldSpec("so2", "Measured Saturation SO2 (%)", "التشبع المقاس SO2 (%)", unitSpec = PERCENT_UNIT, minConventional = 10.0, maxConventional = 97.0)
            )
        ),

        // 70. Dead Space Ratio (Vd/Vt)
        CalculatorDefinition(
            id = "vd_vt",
            number = 70,
            abbreviation = "Vd/Vt",
            nameEn = "Physiologic Dead Space Fraction (Bohr/Enghoff)",
            nameAr = "نسبة الحيز الميت Vd/Vt",
            category = CalculatorCategory.ABG_ACID_BASE_ELECTROLYTES,
            subGroup = CalculatorSubGroup.VENTILATION_TIMING,
            purposeEn = "Estimates wasted alveolar ventilation due to V/Q mismatch or overdistension using PaCO2 and PetCO2 (or PECO2).",
            purposeAr = "قياس حجم الرئة المهدور دون تروية دموية كافية.",
            formulaEn = "Vd/Vt = (PaCO2 - PetCO2) / PaCO2",
            formulaAr = "Vd/Vt = (PaCO2 - PetCO2) ÷ PaCO2",
            workedExampleEn = "PaCO2 48, PetCO2 32 -> (48 - 32) / 48 = 0.33 (33%).",
            workedExampleAr = "PaCO2 48، PetCO2 32 -> 0.33 (33%).",
            limitationsEn = "Enghoff modification uses PetCO2 or mixed expired PECO2; intrapulmonary shunt widens the gradient.",
            limitationsAr = "يتأثر بدرجة التروية الرئوية والتحويلة؛ القيمة الطبيعية 0.20–0.40.",
            primaryReference = "Respiratory Care Calculations; Kallet RH, Respir Care 2012.",
            supportsUnitToggle = true,
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("paco2", "Arterial PaCO2", "ضغط PaCO2 الشرياني", unitSpec = PRESSURE_MMHG_KPA, minConventional = 10.0, maxConventional = 200.0),
                CalculatorInputFieldSpec("petco2", "End-Tidal / Mixed Expired CO2 (PetCO2)", "ضغط CO2 الزفيري PetCO2", unitSpec = PRESSURE_MMHG_KPA, minConventional = 1.0, maxConventional = 180.0)
            )
        ),

        // 71. Desired Minute Ventilation (VE)
        CalculatorDefinition(
            id = "desired_ve",
            number = 71,
            abbreviation = "VE-PaCO2",
            nameEn = "Minute Ventilation for Desired PaCO2",
            nameAr = "التهوية المطلوبة لضبط CO2",
            category = CalculatorCategory.ABG_ACID_BASE_ELECTROLYTES,
            subGroup = CalculatorSubGroup.VENTILATION_TIMING,
            purposeEn = "Inverse-proportional arithmetic relation between total minute ventilation and PaCO2.",
            purposeAr = "الضبط العلمي الدقيق للتهوية الدقيقة بناءً على قيمة PaCO2 الحالية والمطلوبة.",
            formulaEn = "Desired VE = (Current VE × Current PaCO2) / Desired PaCO2",
            formulaAr = "التهوية المطلوبة = (VE الحالية × PaCO2 الحالي) ÷ PaCO2 المستهدف",
            workedExampleEn = "VE 6.0 L/min, Current PaCO2 60, Desired 40 -> 9.0 L/min.",
            workedExampleAr = "VE 6.0، PaCO2 60، المستهدف 40 -> 9.0 لتر/د.",
            limitationsEn = "Assumes constant dead space fraction and CO2 production; arithmetic relation only.",
            limitationsAr = "يفترض ثبات نسبة الحيز الميت وإنتاج CO2.",
            primaryReference = "Respiratory Care Calculations; Egan's Fundamentals.",
            supportsUnitToggle = true,
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("current_ve", "Current Minute Ventilation (VE)", "التهوية الدقيقة الحالية VE", unitSpec = L_PER_MIN_UNIT, minConventional = 0.5, maxConventional = 40.0),
                CalculatorInputFieldSpec("current_paco2", "Current PaCO2", "قيمة PaCO2 الحالية", unitSpec = PRESSURE_MMHG_KPA, minConventional = 10.0, maxConventional = 200.0),
                CalculatorInputFieldSpec("desired_paco2", "Desired PaCO2", "قيمة PaCO2 المطلوبة", unitSpec = PRESSURE_MMHG_KPA, minConventional = 10.0, maxConventional = 200.0)
            )
        ),

        // 72. Desired Tidal Volume (Vt)
        CalculatorDefinition(
            id = "desired_vt",
            number = 72,
            abbreviation = "Vt-PaCO2",
            nameEn = "Tidal Volume Relation for PaCO2",
            nameAr = "الحجم الجاري المطلوب Desired Vt",
            category = CalculatorCategory.ABG_ACID_BASE_ELECTROLYTES,
            subGroup = CalculatorSubGroup.VENTILATION_TIMING,
            purposeEn = "Arithmetic relation linking tidal volume change to PaCO2 while monitoring lung-protective ceiling.",
            purposeAr = "تعديل الحجم الجاري حسابياً بأمان دون تجاوز ضغوط الحماية الرئوية.",
            formulaEn = "Desired Vt = (Current Vt × Current PaCO2) / Desired PaCO2",
            formulaAr = "الحجم المطلوب = (Vt الحالي × PaCO2 الحالي) ÷ PaCO2 المستهدف",
            workedExampleEn = "Vt 400 mL, Current PaCO2 50, Desired 40 -> 500 mL.",
            workedExampleAr = "Vt 400 مل، PaCO2 50، المستهدف 40 -> 500 مل.",
            limitationsEn = "In ARDS, preserve 4–8 mL/kg PBW and Pplat ≤ 30 cmH2O before enlarging Vt.",
            limitationsAr = "في حالات ARDS يجب الحفاظ على 4–8 مل/كغ PBW وضغط هضبة ≤ 30 cmH2O.",
            primaryReference = "Respiratory Care Calculations; Pilbeam's Mechanical Ventilation.",
            supportsUnitToggle = true,
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("current_vt", "Current Tidal Volume (Vt)", "الحجم الجاري الحالي Vt", unitSpec = VOLUME_ML, minConventional = 20.0, maxConventional = 2500.0),
                CalculatorInputFieldSpec("current_paco2", "Current PaCO2", "قيمة PaCO2 الحالية", unitSpec = PRESSURE_MMHG_KPA, minConventional = 10.0, maxConventional = 200.0),
                CalculatorInputFieldSpec("desired_paco2", "Desired PaCO2", "قيمة PaCO2 المطلوبة", unitSpec = PRESSURE_MMHG_KPA, minConventional = 10.0, maxConventional = 200.0)
            )
        ),

        // 73. Acute Respiratory Acidosis Compensation
        CalculatorDefinition(
            id = "acute_resp_comp",
            number = 73,
            abbreviation = "Acute HCO3",
            nameEn = "Acute Respiratory Acidosis Compensation",
            nameAr = "تعويض الحماض التنفسي الحاد",
            category = CalculatorCategory.ABG_ACID_BASE_ELECTROLYTES,
            subGroup = CalculatorSubGroup.VENTILATION_TIMING,
            purposeEn = "Estimates expected acute metabolic buffering HCO3 rise (+1 mEq/L per 10 mmHg PaCO2 rise above 40).",
            purposeAr = "التفريق بين الفشل التنفسي الحاد والمزمن عبر حساب HCO3 المتوقع.",
            formulaEn = "Expected HCO3 = 24 + ((PaCO2 - 40) / 10) × 1",
            formulaAr = "HCO3 المتوقع = 24 + [((PaCO2 - 40) ÷ 10) × 1]",
            workedExampleEn = "Acute PaCO2 60 mmHg -> Expected HCO3 = 26.0 mEq/L.",
            workedExampleAr = "PaCO2 حاد = 60 -> HCO3 المتوقع = 26.0 mEq/L.",
            limitationsEn = "Applies to acute hypercapnia (< 24 hours); divergence suggests concurrent metabolic disorder.",
            limitationsAr = "ينطبق على ارتفاع CO2 الحاد (< 24 ساعة)؛ الانحراف يشير لاضطراب استقلابي مرافق.",
            primaryReference = "Respiratory Care Calculations; Marino's The ICU Book.",
            supportsUnitToggle = true,
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("paco2", "Measured PaCO2", "قيمة PaCO2 المقاسة", unitSpec = PRESSURE_MMHG_KPA, minConventional = 10.0, maxConventional = 200.0)
            )
        ),

        // 74. Chronic Respiratory Acidosis Compensation
        CalculatorDefinition(
            id = "chronic_resp_comp",
            number = 74,
            abbreviation = "Chronic HCO3",
            nameEn = "Chronic Respiratory Acidosis Compensation",
            nameAr = "تعويض الحماض التنفسي المزمن",
            category = CalculatorCategory.ABG_ACID_BASE_ELECTROLYTES,
            subGroup = CalculatorSubGroup.VENTILATION_TIMING,
            purposeEn = "Estimates expected renal HCO3 compensation (+3.5 mEq/L per 10 mmHg PaCO2 rise above 40) in chronic hypercapnia/COPD.",
            purposeAr = "معرفة خط الأساس الطبيعي لمرضى القصور المزمن COPD عبر حساب تعويض البيكربونات.",
            formulaEn = "Expected HCO3 = 24 + ((PaCO2 - 40) / 10) × 3.5",
            formulaAr = "HCO3 المتوقع = 24 + [((PaCO2 - 40) ÷ 10) × 3.5]",
            workedExampleEn = "Chronic PaCO2 60 mmHg -> Expected HCO3 = 31.0 mEq/L.",
            workedExampleAr = "PaCO2 مزمن = 60 -> HCO3 المتوقع = 31.0 mEq/L.",
            limitationsEn = "Maximal renal adaptation takes 3–5 days; post-hypercapnic alkalosis occurs with rapid over-ventilation.",
            limitationsAr = "يحتاج التعويض الكلوي الكامل إلى 3–5 أيام للثبات.",
            primaryReference = "Respiratory Care Calculations; Marino's The ICU Book.",
            supportsUnitToggle = true,
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("paco2", "Measured PaCO2", "قيمة PaCO2 المقاسة", unitSpec = PRESSURE_MMHG_KPA, minConventional = 10.0, maxConventional = 200.0)
            )
        ),

        // 75. ABG Temperature Correction (Rosenthal)
        CalculatorDefinition(
            id = "abg_temp_corr",
            number = 75,
            abbreviation = "ABG Temp",
            nameEn = "ABG Temperature Correction (Rosenthal)",
            nameAr = "تصحيح غازات الدم بحرارة المريض",
            category = CalculatorCategory.ABG_ACID_BASE_ELECTROLYTES,
            subGroup = CalculatorSubGroup.VENTILATION_TIMING,
            purposeEn = "Adjusts 37°C-measured arterial pH and PaCO2 to patient core temperature using Rosenthal shift (0.015 pH/°C).",
            purposeAr = "تصحيح الغازات في انخفاض أو ارتفاع الحرارة مقارنة بقياس المختبر القياسي (37°C).",
            formulaEn = "pH_corr = pH_37 + 0.015 × (37 - T); PaCO2_corr = PaCO2_37 × 10^(0.019 × (T - 37))",
            formulaAr = "pH المصحح = pH + 0.015 × (37 - T)؛ PaCO2 المصحح = PaCO2 × 10^(0.019 × (T - 37))",
            workedExampleEn = "Temp 32°C, pH 7.40, PaCO2 40 -> pH_corr = 7.475, PaCO2_corr = 32.1 mmHg.",
            workedExampleAr = "حرارة 32°C، pH 7.40، PaCO2 40 -> pH مصحح = 7.475، PaCO2 = 32.1 mmHg.",
            limitationsEn = "Alpha-stat vs pH-stat interpretation varies by institutional hypothermia protocol.",
            limitationsAr = "تختلف استراتيجية تفسير Alpha-stat عن pH-stat حسب بروتوكول انخفاض الحرارة.",
            primaryReference = "Rosenthal TB, J Biol Chem 1948; Ashwood ER et al., Clin Chem 1983.",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("ph_37", "Measured pH (at 37°C)", "قيمة pH المقاسة عند 37°C", unitSpec = null, minConventional = 6.5, maxConventional = 8.0),
                CalculatorInputFieldSpec("paco2_37", "Measured PaCO2 (at 37°C)", "قيمة PaCO2 المقاسة عند 37°C", unitSpec = PRESSURE_MMHG_KPA, minConventional = 5.0, maxConventional = 200.0),
                CalculatorInputFieldSpec("temp_c", "Patient Temperature (°C)", "حرارة المريض (°C)", unitSpec = TEMP_CELSIUS_UNIT, minConventional = 20.0, maxConventional = 44.0)
            )
        ),

        // 76. Arteriovenous O2 Content Difference C(a-v)O2
        CalculatorDefinition(
            id = "cav_o2",
            number = 76,
            abbreviation = "C(a-v)O2",
            nameEn = "Arteriovenous Oxygen Content Difference",
            nameAr = "الفرق الشرياني الوريدي C(a-v)O2",
            category = CalculatorCategory.GENERAL,
            subGroup = CalculatorSubGroup.OXYGENATION_AND_CONTENT,
            purposeEn = "Quantifies tissue oxygen extraction gradient per 100 mL blood; inversely proportional to cardiac output.",
            purposeAr = "قياس فرق الأكسجين بين الدم الشرياني والوريدي المختلط (يتناسب عكساً مع النتاج القلبي).",
            formulaEn = "C(a-v)O2 = CaO2 - CvO2",
            formulaAr = "C(a-v)O2 = CaO2 - CvO2",
            workedExampleEn = "CaO2 19.5 - CvO2 14.5 = 5.0 vol% (mL/dL).",
            workedExampleAr = "CaO2 19.5 - CvO2 14.5 = 5.0 vol%.",
            limitationsEn = "Requires true mixed venous (PA) or central venous sample alongside arterial sample.",
            limitationsAr = "يتطلب عينة دم وريدي مختلط وشرياني متزامنتين.",
            primaryReference = "Respiratory Care Calculations; Marino's The ICU Book.",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("cao2", "Arterial O2 Content (CaO2)", "المحتوى الأكسجيني الشرياني CaO2", unitSpec = OXYGEN_CONTENT_MLDL, minConventional = 1.0, maxConventional = 35.0),
                CalculatorInputFieldSpec("cvo2", "Mixed Venous O2 Content (CvO2)", "المحتوى الأكسجيني الوريدي CvO2", unitSpec = OXYGEN_CONTENT_MLDL, minConventional = 0.5, maxConventional = 30.0)
            )
        ),

        // 77. Total Oxygen Delivery (DO2)
        CalculatorDefinition(
            id = "do2_total",
            number = 77,
            abbreviation = "DO2",
            nameEn = "Total Oxygen Delivery (DO2)",
            nameAr = "إيصال الأكسجين الإجمالي DO2",
            category = CalculatorCategory.GENERAL,
            subGroup = CalculatorSubGroup.OXYGENATION_AND_CONTENT,
            purposeEn = "Computes total oxygen volume transported to systemic tissues per minute.",
            purposeAr = "حساب حجم الأكسجين المدفوع للأنسجة بالدقيقة الواحدة.",
            formulaEn = "DO2 = Cardiac Output (L/min) × CaO2 (mL/dL) × 10",
            formulaAr = "DO2 = النتاج القلبي × CaO2 × 10",
            workedExampleEn = "CO 5.0 L/min × CaO2 20 mL/dL × 10 = 1000.0 mL/min.",
            workedExampleAr = "CO 5.0 × CaO2 20 × 10 = 1000.0 mL/min.",
            limitationsEn = "Factor 10 converts mL/dL to mL/L.",
            limitationsAr = "المعامل 10 يحول الوحدة من mL/dL إلى mL/L.",
            primaryReference = "Respiratory Care Calculations; Marino's The ICU Book.",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("co", "Cardiac Output (CO)", "النتاج القلبي CO", unitSpec = CO_L_MIN_UNIT, minConventional = 0.5, maxConventional = 25.0),
                CalculatorInputFieldSpec("cao2", "Arterial O2 Content (CaO2)", "المحتوى الشرياني CaO2", unitSpec = OXYGEN_CONTENT_MLDL, minConventional = 1.0, maxConventional = 35.0)
            )
        ),

        // 78. Oxygen Delivery Index (DO2I)
        CalculatorDefinition(
            id = "do2_index",
            number = 78,
            abbreviation = "DO2I",
            nameEn = "Oxygen Delivery Index (DO2I)",
            nameAr = "مؤشر إيصال الأكسجين DO2I",
            category = CalculatorCategory.GENERAL,
            subGroup = CalculatorSubGroup.OXYGENATION_AND_CONTENT,
            purposeEn = "Body-surface-area-indexed systemic oxygen delivery.",
            purposeAr = "تصحيح إيصال الأكسجين بمساحة سطح الجسم (mL/min/m²).",
            formulaEn = "DO2I = Cardiac Index (L/min/m²) × CaO2 (mL/dL) × 10",
            formulaAr = "DO2I = معامل القلب CI × CaO2 × 10",
            workedExampleEn = "CI 3.0 × CaO2 20 × 10 = 600.0 mL/min/m².",
            workedExampleAr = "CI 3.0 × CaO2 20 × 10 = 600.0 mL/min/m².",
            limitationsEn = "Normal indexed DO2I ≈ 500–650 mL/min/m².",
            limitationsAr = "المدى الطبيعي المرجعي 500–650 mL/min/m².",
            primaryReference = "Respiratory Care Calculations; Shoemaker WC.",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("ci", "Cardiac Index (CI)", "معامل القلب CI", unitSpec = CI_L_MIN_M2_UNIT, minConventional = 0.3, maxConventional = 15.0),
                CalculatorInputFieldSpec("cao2", "Arterial O2 Content (CaO2)", "المحتوى الشرياني CaO2", unitSpec = OXYGEN_CONTENT_MLDL, minConventional = 1.0, maxConventional = 35.0)
            )
        ),

        // 79. Oxygen Consumption Index (VO2I)
        CalculatorDefinition(
            id = "vo2_index",
            number = 79,
            abbreviation = "VO2I",
            nameEn = "Oxygen Consumption Index (VO2I)",
            nameAr = "مؤشر استهلاك الأكسجين VO2I",
            category = CalculatorCategory.GENERAL,
            subGroup = CalculatorSubGroup.OXYGENATION_AND_CONTENT,
            purposeEn = "Body-surface-area-indexed cellular oxygen consumption rate.",
            purposeAr = "المعدل الأيضي الخلوي لاستهلاك الأكسجين مصححاً بمساحة سطح الجسم.",
            formulaEn = "VO2I = Cardiac Index × C(a-v)O2 × 10",
            formulaAr = "VO2I = معامل القلب CI × C(a-v)O2 × 10",
            workedExampleEn = "CI 3.0 × C(a-v)O2 4.5 × 10 = 135.0 mL/min/m².",
            workedExampleAr = "CI 3.0 × فرق 4.5 × 10 = 135.0 mL/min/m².",
            limitationsEn = "Normal indexed VO2I ≈ 110–160 mL/min/m².",
            limitationsAr = "المدى الطبيعي المرجعي 110–160 mL/min/m².",
            primaryReference = "Respiratory Care Calculations; Marino's The ICU Book.",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("ci", "Cardiac Index (CI)", "معامل القلب CI", unitSpec = CI_L_MIN_M2_UNIT, minConventional = 0.3, maxConventional = 15.0),
                CalculatorInputFieldSpec("cav_o2", "A-V O2 Content Difference C(a-v)O2", "الفرق الشرياني الوريدي C(a-v)O2", unitSpec = OXYGEN_CONTENT_MLDL, minConventional = 0.2, maxConventional = 20.0)
            )
        ),

        // 80. Fick Cardiac Output
        CalculatorDefinition(
            id = "fick_co",
            number = 80,
            abbreviation = "Fick CO",
            nameEn = "Cardiac Output (Fick Principle)",
            nameAr = "النتاج القلبي بطريقة فيك",
            category = CalculatorCategory.GENERAL,
            subGroup = CalculatorSubGroup.OXYGENATION_AND_CONTENT,
            purposeEn = "Computes cardiac output from total oxygen consumption and arteriovenous oxygen content difference.",
            purposeAr = "المعيار الذهبي الدقيق لحساب تدفق الدم القلبي من استهلاك الأكسجين وفرق المحتوى.",
            formulaEn = "CO (L/min) = VO2 (mL/min) / [(CaO2 - CvO2) × 10]",
            formulaAr = "CO = VO2 ÷ [(CaO2 - CvO2) × 10]",
            workedExampleEn = "VO2 250 mL/min, CaO2 20, CvO2 15 -> 250 / (5 × 10) = 5.0 L/min.",
            workedExampleAr = "VO2 250، CaO2 20، CvO2 15 -> 5.0 لتر/د.",
            limitationsEn = "Assumes steady-state metabolism and accurate measured VO2.",
            limitationsAr = "يفترض استقرار الاستقلاب ودقة قياس VO2.",
            primaryReference = "Respiratory Care Calculations; Fick A, 1870.",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("vo2", "Oxygen Consumption (VO2 mL/min)", "استهلاك الأكسجين VO2 (mL/min)", unitSpec = UnitConversionSpec("mL/min", "mL/min"), minConventional = 30.0, maxConventional = 2000.0),
                CalculatorInputFieldSpec("cao2", "Arterial O2 Content (CaO2)", "المحتوى الشرياني CaO2", unitSpec = OXYGEN_CONTENT_MLDL, minConventional = 1.0, maxConventional = 35.0),
                CalculatorInputFieldSpec("cvo2", "Mixed Venous O2 Content (CvO2)", "المحتوى الوريدي CvO2", unitSpec = OXYGEN_CONTENT_MLDL, minConventional = 0.5, maxConventional = 30.0)
            )
        ),

        // 81. Systemic Vascular Resistance (SVR)
        CalculatorDefinition(
            id = "svr_calc",
            number = 81,
            abbreviation = "SVR",
            nameEn = "Systemic Vascular Resistance (SVR)",
            nameAr = "المقاومة الوعائية الجهازية SVR",
            category = CalculatorCategory.GENERAL,
            subGroup = CalculatorSubGroup.OXYGENATION_AND_CONTENT,
            purposeEn = "Quantifies left ventricular afterload across the systemic arterial circulation.",
            purposeAr = "تقدير حمولة القلب اللاحقة (تنخفض بشدة في الصدمة الإنتانية وترتفع في تضيق الأوعية).",
            formulaEn = "SVR = [(MAP - CVP) / CO] × 80",
            formulaAr = "SVR = [(MAP - CVP) ÷ CO] × 80",
            workedExampleEn = "MAP 85, CVP 8, CO 5.0 -> ((85 - 8) / 5.0) × 80 = 1232 dynes·s·cm⁻⁵.",
            workedExampleAr = "MAP 85، CVP 8، CO 5.0 -> 1232 dynes·s·cm⁻⁵.",
            limitationsEn = "Normal range 800–1200 dynes·s·cm⁻⁵; requires valid CVP and CO.",
            limitationsAr = "الطبيعي 800–1200 dynes·s·cm⁻⁵.",
            primaryReference = "Respiratory Care Calculations; Marino's The ICU Book.",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("map", "Mean Arterial Pressure (MAP)", "متوسط الضغط الشرياني MAP", unitSpec = PRESSURE_MMHG_KPA, minConventional = 20.0, maxConventional = 220.0),
                CalculatorInputFieldSpec("cvp", "Central Venous Pressure (CVP mmHg)", "الضغط الوريدي المركزي CVP (mmHg)", unitSpec = PRESSURE_MMHG_KPA, minConventional = -5.0, maxConventional = 40.0),
                CalculatorInputFieldSpec("co", "Cardiac Output (CO L/min)", "النتاج القلبي CO (L/min)", unitSpec = CO_L_MIN_UNIT, minConventional = 0.5, maxConventional = 25.0)
            )
        ),

        // 82. Pulmonary Vascular Resistance (PVR)
        CalculatorDefinition(
            id = "pvr_calc",
            number = 82,
            abbreviation = "PVR",
            nameEn = "Pulmonary Vascular Resistance (PVR)",
            nameAr = "المقاومة الوعائية الرئوية PVR",
            category = CalculatorCategory.GENERAL,
            subGroup = CalculatorSubGroup.OXYGENATION_AND_CONTENT,
            purposeEn = "Quantifies right ventricular afterload across the pulmonary capillary bed.",
            purposeAr = "قياس حمولة البطين الأيمن (ترتفع في الانصمام الرئوي ونقص الأكسجة وارتفاع PEEP المفرط).",
            formulaEn = "PVR = [(MPAP - PCWP) / CO] × 80",
            formulaAr = "PVR = [(MPAP - PCWP) ÷ CO] × 80",
            workedExampleEn = "MPAP 22, PCWP 10, CO 5.0 -> ((22 - 10) / 5.0) × 80 = 192 dynes·s·cm⁻⁵.",
            workedExampleAr = "MPAP 22، PCWP 10، CO 5.0 -> 192 dynes·s·cm⁻⁵.",
            limitationsEn = "Normal 100–250 dynes·s·cm⁻⁵ (1.25–3.1 Wood units).",
            limitationsAr = "المدى الطبيعي 100–250 dynes·s·cm⁻⁵.",
            primaryReference = "Respiratory Care Calculations; Marino's The ICU Book.",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("mpap", "Mean Pulmonary Artery Pressure (MPAP)", "متوسط ضغط الشريان الرئوي MPAP", unitSpec = PRESSURE_MMHG_KPA, minConventional = 5.0, maxConventional = 120.0),
                CalculatorInputFieldSpec("pcwp", "Pulmonary Capillary Wedge Pressure (PCWP)", "الضغط الإسفيني PCWP", unitSpec = PRESSURE_MMHG_KPA, minConventional = 0.0, maxConventional = 60.0),
                CalculatorInputFieldSpec("co", "Cardiac Output (CO L/min)", "النتاج القلبي CO (L/min)", unitSpec = CO_L_MIN_UNIT, minConventional = 0.5, maxConventional = 25.0)
            )
        ),

        // 83. Stroke Volume (SV)
        CalculatorDefinition(
            id = "stroke_vol",
            number = 83,
            abbreviation = "SV",
            nameEn = "Ventricular Stroke Volume (SV)",
            nameAr = "حجم الضربة القلبي SV",
            category = CalculatorCategory.GENERAL,
            subGroup = CalculatorSubGroup.OXYGENATION_AND_CONTENT,
            purposeEn = "Computes blood volume ejected per cardiac contraction from cardiac output and heart rate.",
            purposeAr = "حساب كمية الدم المقذوفة من البطين في النبضة الواحدة.",
            formulaEn = "SV (mL/beat) = (CO (L/min) × 1000) / Heart Rate (bpm)",
            formulaAr = "SV = (النتاج القلبي × 1000) ÷ نبض القلب",
            workedExampleEn = "CO 5.6 L/min, HR 80 bpm -> (5600) / 80 = 70.0 mL/beat.",
            workedExampleAr = "CO 5.6، نبض 80 -> 70.0 mL/beat.",
            limitationsEn = "Normal adult range 60–100 mL/beat.",
            limitationsAr = "المدى الطبيعي للبالغين 60–100 mL/beat.",
            primaryReference = "Respiratory Care Calculations; Guyton & Hall.",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("co", "Cardiac Output (CO L/min)", "النتاج القلبي CO (L/min)", unitSpec = CO_L_MIN_UNIT, minConventional = 0.5, maxConventional = 25.0),
                CalculatorInputFieldSpec("hr", "Heart Rate (HR)", "معدل ضربات القلب HR", type = CalculatorInputType.INTEGER, unitSpec = BEATS_MIN, minConventional = 20.0, maxConventional = 260.0)
            )
        ),

        // 84. Cuff Leak Test
        CalculatorDefinition(
            id = "cuff_leak",
            number = 84,
            abbreviation = "Cuff Leak",
            nameEn = "Endotracheal Cuff Leak Volume",
            nameAr = "اختبار تسريب البالون Cuff Leak",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.MECHANICAL_VENTILATION_MECHANICS,
            purposeEn = "Assesses laryngeal edema / post-extubation stridor risk by comparing inspired vs expired tidal volume with cuff deflated.",
            purposeAr = "كشف وذمة الحنجرة وخطر الصرير التنفسي قبل نزع الأنبوب الرغامي.",
            formulaEn = "Cuff Leak (mL) = Inspiratory Vt - Deflated Expiratory Vt",
            formulaAr = "التسريب = الحجم الشهيقي - الحجم الزفيري بعد تفريغ البالون",
            workedExampleEn = "Insp Vt 500 mL - Exp Vt 320 mL = 180 mL leak (36% — low stridor risk).",
            workedExampleAr = "شهيقي 500 - زفيري 320 = 180 مل (36%).",
            limitationsEn = "Performed on volume-controlled mode after suctioning secretions and full cuff deflation.",
            limitationsAr = "يُجرى بنمط الحجم المضبوط بعد شفط المفرزات وتفريغ البالون بالكامل.",
            primaryReference = "Miller RL & Cole RP, Chest 1996; ATS/CHEST Extubation Guidelines.",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("insp_vt", "Inspiratory Tidal Volume (mL)", "الحجم الشهيقي Vt (mL)", unitSpec = VOLUME_ML, minConventional = 100.0, maxConventional = 2000.0),
                CalculatorInputFieldSpec("exp_vt", "Expiratory Vt (Cuff Deflated, mL)", "الحجم الزفيري عند التفريغ (mL)", unitSpec = VOLUME_ML, minConventional = 0.0, maxConventional = 2000.0)
            )
        ),

        // 85. NIF / MIP
        CalculatorDefinition(
            id = "mip_nif",
            number = 85,
            abbreviation = "NIF/MIP",
            nameEn = "Maximum Inspiratory Pressure (NIF / MIP)",
            nameAr = "أقصى ضغط شهيقي سلبي NIF/MIP",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.MECHANICAL_VENTILATION_MECHANICS,
            purposeEn = "Stratifes inspiratory diaphragmatic strength during a 20-second end-expiratory occlusion maneuver.",
            purposeAr = "تقييم قوة الحجاب الحاجز وعضلات الشهيق استعداداً للفطام (المقبول أكثر سلبية من -20).",
            formulaEn = "Measured maximal negative inspiratory pressure (cmH2O)",
            formulaAr = "أقصى ضغط شهيقي سلبي مُقاس خلال حبس 20 ثانية (cmH2O)",
            workedExampleEn = "-28 cmH2O -> sufficient inspiratory strength (threshold stronger than -20 cmH2O).",
            workedExampleAr = "-28 cmH2O -> قوة شهيقية مقبولة للفطام.",
            limitationsEn = "Enter negative or magnitude value (magnitude ≥ 20 cmH2O indicates adequate inspiratory effort).",
            limitationsAr = "كلما زادت القيمة السلبية عن -20 cmH2O كان مؤشر القوة العضلية أفضل.",
            primaryReference = "Respiratory Care Calculations; Egan's Fundamentals.",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("mip_val", "Measured NIF / MIP (e.g. -28 or 28)", "قيمة NIF/MIP المقاسة (مثلاً -28)", unitSpec = CMH2O_UNIT, minConventional = -150.0, maxConventional = 150.0)
            )
        ),

        // 86. MEP (Cough Strength)
        CalculatorDefinition(
            id = "mep_cough",
            number = 86,
            abbreviation = "MEP",
            nameEn = "Maximum Expiratory Pressure (MEP)",
            nameAr = "أقصى ضغط زفيري إيجابي MEP",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.MECHANICAL_VENTILATION_MECHANICS,
            purposeEn = "Evaluates expiratory muscle and cough clearance reserve prior to extubation.",
            purposeAr = "تقييم قوة السعال وقدرة المريض على تنظيف مجرى الهواء (المقبول > +40).",
            formulaEn = "Positive expiratory pressure against occlusion (cmH2O)",
            formulaAr = "أقصى ضغط زفيري إيجابي مُقاس عند السعال أو الزفير القسري (cmH2O)",
            workedExampleEn = "+55 cmH2O -> adequate airway clearance cough reserve (> +40 cmH2O).",
            workedExampleAr = "+55 cmH2O -> قوة سعال مقبولة (> +40).",
            limitationsEn = "Requires patient cooperation; < +40 cmH2O increases secretion retention risk.",
            limitationsAr = "يتطلب تعاون المريض؛ القيمة < +40 cmH2O تنذر بضعف السعال وتراكم المفرزات.",
            primaryReference = "Respiratory Care Calculations; Black LF & Hyatt RE.",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("mep_val", "Measured MEP (+cmH2O)", "قيمة MEP المقاسة (cmH2O)", unitSpec = CMH2O_UNIT, minConventional = 0.0, maxConventional = 250.0)
            )
        ),

        // 87. Weight-Normalized Vital Capacity
        CalculatorDefinition(
            id = "vital_cap_w",
            number = 87,
            abbreviation = "VC/kg",
            nameEn = "Weight-Normalized Vital Capacity (Weaning VC)",
            nameAr = "السعة الحيوية لمعايير الفطام VC",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.LUNG_VOLUMES,
            purposeEn = "Assesses deep-breath lung reserve normalized by body weight (> 10–15 mL/kg supports weaning).",
            purposeAr = "تقييم قدرة الرئة الاحتياطية على أخذ نفس عميق نسبةً للوزن (> 10–15 مل/كغ).",
            formulaEn = "VC (mL/kg) = Measured VC (mL) / Body Weight (kg)",
            formulaAr = "السعة الحيوية = VC المقاسة (مل) ÷ الوزن (كجم)",
            workedExampleEn = "VC 1050 mL, Weight 70 kg -> 15.0 mL/kg.",
            workedExampleAr = "VC 1050 مل، الوزن 70 كجم -> 15.0 mL/kg.",
            limitationsEn = "Ideal/predicted weight should be used in obese patients to avoid underestimating reserve.",
            limitationsAr = "يفضل استخدام الوزن المثالي لدى مرضى البدانة.",
            primaryReference = "Respiratory Care Calculations; MacIntyre NR, Chest 2001.",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("vc_ml", "Measured Vital Capacity (mL)", "السعة الحيوية المقاسة (mL)", unitSpec = VOLUME_ML, minConventional = 50.0, maxConventional = 8000.0),
                CalculatorInputFieldSpec("weight_kg", "Body Weight (kg)", "الوزن (kg)", unitSpec = WEIGHT_KG, minConventional = 1.0, maxConventional = 300.0)
            )
        ),

        // 88. Airway Occlusion Pressure (P0.1)
        CalculatorDefinition(
            id = "p01_drive",
            number = 88,
            abbreviation = "P0.1",
            nameEn = "Airway Occlusion Pressure (P0.1)",
            nameAr = "ضغط إطباق المجرى P0.1",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.MECHANICAL_VENTILATION_MECHANICS,
            purposeEn = "Stratifes central respiratory neural drive during the first 100 ms of occluded inspiratory effort.",
            purposeAr = "قياس الدافع العصبي المركزي للتنفس بالمخ خلال أول 100 ميلي ثانية.",
            formulaEn = "Airway pressure drop during initial 100 ms of inspiration (cmH2O)",
            formulaAr = "هبوط الضغط خلال أول 100 ms من بداية جهد الشهيق (cmH2O)",
            workedExampleEn = "2.2 cmH2O -> physiological drive (normal 0.5–3.5 cmH2O; > 3.5–4.0 signals high drive).",
            workedExampleAr = "2.2 cmH2O -> دافع تنفسي مقبول.",
            limitationsEn = "Elevated > 3.5–4.0 cmH2O associates with excessive respiratory effort and weaning failure.",
            limitationsAr = "الارتفاع > 3.5–4.0 cmH2O يشير لإجهاد تنفسي مرتفع وفشل متوقع بالفطام.",
            primaryReference = "Telias I et al., Intensive Care Med 2018; Whitelaw WA.",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("p01_val", "Measured P0.1 Magnitude (cmH2O)", "قيمة P0.1 المقاسة (cmH2O)", unitSpec = CMH2O_UNIT, minConventional = 0.0, maxConventional = 30.0)
            )
        ),

        // 89. CROP Composite Index
        CalculatorDefinition(
            id = "crop_score",
            number = 89,
            abbreviation = "CROP",
            nameEn = "CROP Weaning Index",
            nameAr = "مؤشر CROP المركب للفطام",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.MECHANICAL_VENTILATION_MECHANICS,
            purposeEn = "Integrates compliance, rate, oxygenation (PaO2/PAO2), and inspiratory pressure (> 13 predicts extubation success).",
            purposeAr = "مؤشر مركب يدمج المطاوعة والقوة العضلية والأكسجة ومعدل التنفس (> 13 نجاح).",
            formulaEn = "CROP = [(Cstat × |MIP|) × (PaO2 / PAO2)] / RR",
            formulaAr = "CROP = [(Cstat × |MIP|) × (PaO2 ÷ PAO2)] ÷ RR",
            workedExampleEn = "Cstat 40, |MIP| 30, PaO2 85, PAO2 100, RR 20 -> (1200 × 0.85) / 20 = 51.0.",
            workedExampleAr = "Cstat 40، MIP 30، PaO2 85، PAO2 100، RR 20 -> 51.0.",
            limitationsEn = "Requires accurate static compliance and alveolar PAO2 estimation.",
            limitationsAr = "يتطلب قياساً دقيقاً للمطاوعة الساكنة وقيمة PAO2.",
            primaryReference = "Yang KL & Tobin MJ, NEJM 1991;324:1445-1450.",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("cstat", "Static Compliance (Cstat)", "المطاوعة الساكنة Cstat", unitSpec = ML_PER_CMH2O_UNIT, minConventional = 1.0, maxConventional = 200.0),
                CalculatorInputFieldSpec("mip_mag", "|MIP / NIF| Magnitude (cmH2O)", "قيمة القوة الشهيقية |MIP| (cmH2O)", unitSpec = CMH2O_UNIT, minConventional = 1.0, maxConventional = 150.0),
                CalculatorInputFieldSpec("pao2", "Arterial PaO2 (mmHg)", "الضغط الشرياني PaO2", unitSpec = PRESSURE_MMHG_KPA, minConventional = 15.0, maxConventional = 700.0),
                CalculatorInputFieldSpec("cap_pao2", "Alveolar PAO2 (mmHg)", "الضغط السنخي PAO2", unitSpec = PRESSURE_MMHG_KPA, minConventional = 30.0, maxConventional = 760.0),
                CalculatorInputFieldSpec("rr", "Respiratory Rate (RR)", "معدل التنفس RR", unitSpec = BREATHS_MIN, minConventional = 4.0, maxConventional = 80.0)
            )
        ),

        // 90. Burns Wean Assessment Program (BWAP)
        CalculatorDefinition(
            id = "burns_wean",
            number = 90,
            abbreviation = "BWAP",
            nameEn = "Burns Wean Assessment Program (BWAP)",
            nameAr = "مقياس بيرنز لفطام المنفسة BWAP",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.MECHANICAL_VENTILATION_MECHANICS,
            purposeEn = "Converts 26-item systemic weaning readiness checklist count into percentage readiness score.",
            purposeAr = "قائمة تحقق شاملة من 26 معياراً تمنع إغفال أي مانع جهازي للفطام.",
            formulaEn = "BWAP (%) = (Met Clinical Criteria / 26) × 100",
            formulaAr = "BWAP (%) = (عدد المعايير المستوفاة ÷ 26) × 100",
            workedExampleEn = "18 / 26 criteria met -> 69.2% (threshold > 50% favorable).",
            workedExampleAr = "18 من 26 معياراً -> 69.2% (النجاح المتوقع > 50%).",
            limitationsEn = "Includes general physiological (12 items) and respiratory (14 items) readiness domains.",
            limitationsAr = "يجمع 12 معياراً عاماً و14 معياراً تنفسياً.",
            primaryReference = "Burns SM et al., Am J Crit Care 2010.",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("met_items", "Met Checklist Items (0–26)", "عدد المعايير المستوفاة (0–26)", type = CalculatorInputType.INTEGER, minConventional = 0.0, maxConventional = 26.0)
            )
        ),

        // 91. Adult ETT Depth at Lips
        CalculatorDefinition(
            id = "ett_depth_ad",
            number = 91,
            abbreviation = "ETT Depth",
            nameEn = "Adult ETT Insertion Depth Estimate",
            nameAr = "عمق إدخال الأنبوب للبالغين",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.AIRWAY_EQUIPMENT_SIZING,
            purposeEn = "Standard 3x internal diameter rule-of-thumb estimating adult endotracheal tube lip depth.",
            purposeAr = "تقدير ثبات الأنبوب الرغامي عند الشفاه وتجنب التنبيب القصبي المفرد.",
            formulaEn = "Depth (cm) = ETT Internal Diameter (mm) × 3",
            formulaAr = "العمق (سم) = القطر الداخلي للأنبوب (مم) × 3",
            workedExampleEn = "7.5 mm ETT × 3 = 22.5 cm at lips.",
            workedExampleAr = "أنبوب 7.5 مم × 3 = 22.5 سم.",
            limitationsEn = "Confirm tip 3–5 cm above carina via chest radiograph and bilateral auscultation.",
            limitationsAr = "يجب تأكيد الموضع بالسماعة وصورة الصدر (3–5 سم فوق الكارينا).",
            primaryReference = "Respiratory Care Calculations; ACLS Airway Management.",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("ett_id", "ETT Internal Diameter (mm)", "القطر الداخلي للأنبوب (mm)", unitSpec = MM_UNIT, minConventional = 4.5, maxConventional = 10.5)
            )
        ),

        // 92. FEV1/FVC (Tiffeneau)
        CalculatorDefinition(
            id = "fev1_fvc",
            number = 92,
            abbreviation = "FEV1/FVC",
            nameEn = "FEV1 / FVC Spirometry Ratio (Tiffeneau)",
            nameAr = "نسبة تيفنو لانسداد الشعب FEV1/FVC",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.LUNG_VOLUMES,
            purposeEn = "Distinguishes obstructive airflow limitation (< 70%) from restrictive or normal spirometry.",
            purposeAr = "التفريق القطعي بين الأمراض التنفسية الانسدادية والحاصرة.",
            formulaEn = "FEV1/FVC (%) = (FEV1 / FVC) × 100",
            formulaAr = "النسبة % = (FEV1 ÷ FVC) × 100",
            workedExampleEn = "FEV1 2.4 L, FVC 4.0 L -> 60.0% (obstructive pattern).",
            workedExampleAr = "FEV1 2.4 لتر، FVC 4.0 لتر -> 60.0%.",
            limitationsEn = "GOLD defines post-bronchodilator < 70% as airflow obstruction; ATS/ERS also references LLN.",
            limitationsAr = "أقل من 70% بعد الموسع يشخص الانسداد حسب GOLD؛ يراعى الحد الأدنى الطبيعي LLN.",
            primaryReference = "GOLD 2024; ATS/ERS Spirometry Standardization.",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("fev1", "FEV1 (Liters)", "حجم الزفير القسري في الثانية FEV1 (لتر)", unitSpec = PFT_L_UNIT, minConventional = 0.1, maxConventional = 10.0),
                CalculatorInputFieldSpec("fvc", "FVC (Liters)", "السعة الحيوية القسرية FVC (لتر)", unitSpec = PFT_L_UNIT, minConventional = 0.1, maxConventional = 12.0)
            )
        ),

        // 93. Bronchodilator Reversibility (Post-BD)
        CalculatorDefinition(
            id = "bd_reversibility",
            number = 93,
            abbreviation = "Post-BD",
            nameEn = "Bronchodilator Reversibility Response",
            nameAr = "استجابة الموسع القصبي Post-BD",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.LUNG_VOLUMES,
            purposeEn = "Calculates percentage and absolute mL change in FEV1 (or FVC) post-bronchodilator (significant if ≥ 12% AND ≥ 200 mL).",
            purposeAr = "تشخيص الربو الحساس للموسعات بحساب نسبة وحجم التحسن (إيجابي ≥ 12% و ≥ 200 مل).",
            formulaEn = "Change (%) = [(Post - Pre) / Pre] × 100; Abs Change (mL) = (Post - Pre) × 1000",
            formulaAr = "نسبة التحسن = [(بعد - قبل) ÷ قبل] × 100؛ الفرق الحجمي (مل)",
            workedExampleEn = "Pre 2.00 L, Post 2.30 L -> +15.0% and +300 mL (significant reversibility).",
            workedExampleAr = "قبل 2.00، بعد 2.30 -> +15.0% (+300 مل).",
            limitationsEn = "Standard ATS 2005 reversibility requires both ≥ 12% and ≥ 200 mL; ERS/ATS 2021 also cites > 10% of predicted.",
            limitationsAr = "تتحقق الاستجابة التقليدية بتجاوز ≥ 12% و ≥ 200 مل معاً.",
            primaryReference = "Pellegrino R et al., Eur Respir J 2005; Stanojevic S et al., ERJ 2022.",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("pre_l", "Pre-Bronchodilator Volume (L)", "القيمة قبل الموسع (لتر)", unitSpec = PFT_L_UNIT, minConventional = 0.1, maxConventional = 10.0),
                CalculatorInputFieldSpec("post_l", "Post-Bronchodilator Volume (L)", "القيمة بعد الموسع (لتر)", unitSpec = PFT_L_UNIT, minConventional = 0.1, maxConventional = 10.0)
            )
        ),

        // 94. RV / TLC Ratio (Air Trapping)
        CalculatorDefinition(
            id = "rv_tlc_ratio",
            number = 94,
            abbreviation = "RV/TLC",
            nameEn = "Residual Volume to Total Lung Capacity (RV/TLC)",
            nameAr = "نسبة احتباس الهواء RV/TLC",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.LUNG_VOLUMES,
            purposeEn = "Quantifies hyperinflation and pulmonary air trapping in emphysema and severe obstructive lung disease.",
            purposeAr = "التشخيص النوعي لاحتباس الهواء وانتفاخ الرئة المزمن.",
            formulaEn = "RV/TLC (%) = (Residual Volume / TLC) × 100",
            formulaAr = "النسبة % = (الحجم المتبقي RV ÷ السعة الكلية TLC) × 100",
            workedExampleEn = "RV 2.8 L, TLC 6.2 L -> 45.2% (elevated air trapping).",
            workedExampleAr = "RV 2.8 لتر، TLC 6.2 لتر -> 45.2%.",
            limitationsEn = "Normal adults ~20–35% (gradually increases slightly with age).",
            limitationsAr = "القيمة الطبيعية للبالغين ~20–35%.",
            primaryReference = "Wanger J et al. (ATS/ERS), Eur Respir J 2005.",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("rv_l", "Residual Volume (RV in L)", "الحجم المتبقي RV (لتر)", unitSpec = PFT_L_UNIT, minConventional = 0.1, maxConventional = 8.0),
                CalculatorInputFieldSpec("tlc_l", "Total Lung Capacity (TLC in L)", "السعة الرئوية الكلية TLC (لتر)", unitSpec = PFT_L_UNIT, minConventional = 0.5, maxConventional = 15.0)
            )
        ),

        // 95. Hemoglobin-Corrected DLCO
        CalculatorDefinition(
            id = "dlco_corr",
            number = 95,
            abbreviation = "DLCO corr",
            nameEn = "Hemoglobin-Corrected DLCO (Cotes)",
            nameAr = "عامل انتشار الغاز المصحح بالخضاب",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.LUNG_VOLUMES,
            purposeEn = "Adjusts diffusing capacity for anemia or polycythemia (adult male/standard Cotes equation).",
            purposeAr = "تقييم سلامة الغشاء السنخي الشعيري مع عزل أثر فقر الدم أو كثرة الحمر.",
            formulaEn = "DLCO_corr = Measured DLCO × [(10.22 + Hb) / (1.7 × Hb)]",
            formulaAr = "DLCO المصحح = DLCO المقاس × [(10.22 + Hb) ÷ (1.7 × Hb)]",
            workedExampleEn = "Measured DLCO 16, Hb 9.0 g/dL -> 16 × (19.22 / 15.3) = 20.1 mL/min/mmHg.",
            workedExampleAr = "DLCO مقاس 16، Hb 9.0 -> 20.1 mL/min/mmHg.",
            limitationsEn = "Standard ATS/ERS equation shown for Hb in g/dL (automatically converted from g/L in SI mode).",
            limitationsAr = "تستخدم معادلة Cotes القياسية المعتمدة من ATS/ERS.",
            primaryReference = "Graham BL et al. (ERS/ATS DLCO), Eur Respir J 2017.",
            supportsUnitToggle = true,
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("dlco", "Measured DLCO", "قيمة DLCO المقاسة", unitSpec = DLCO_UNIT, minConventional = 0.5, maxConventional = 80.0),
                CalculatorInputFieldSpec("hb", "Hemoglobin (Hb)", "الهيموغلوبين Hb", unitSpec = HB_GDL_GL, minConventional = 2.0, maxConventional = 25.0)
            )
        ),

        // 96. Pediatric ETT Depth by Age
        CalculatorDefinition(
            id = "peds_ett_depth",
            number = 96,
            abbreviation = "Ped Depth",
            nameEn = "Pediatric ETT Insertion Depth (Age)",
            nameAr = "عمق الأنبوب للأطفال بالسنوات",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.AIRWAY_EQUIPMENT_SIZING,
            purposeEn = "Estimates oral endotracheal tube depth at the teeth/lips in children aged 2–12 years.",
            purposeAr = "تقدير عمق تثبيت الأنبوب الرغامي لدى الأطفال لمنع التنبيب الأحادي بالرئة اليمنى.",
            formulaEn = "Depth (cm) = (Age / 2) + 12",
            formulaAr = "العمق (سم) = (العمر بالسنوات ÷ 2) + 12",
            workedExampleEn = "Age 6 years -> (6 / 2) + 12 = 15.0 cm.",
            workedExampleAr = "طفل عمره 6 سنوات -> 15.0 سم.",
            limitationsEn = "Oral ETT estimate for ages 2–12 years; always confirm position clinically and radiographically.",
            limitationsAr = "تقدير للتنبيب الفموي بعمر 2–12 سنة؛ يجب تأكيد الموضع سريرياً وشعاعياً.",
            primaryReference = "PALS Airway Guidelines; Respiratory Care Calculations.",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("age", "Child Age (years)", "العمر (سنوات)", unitSpec = YEARS_UNIT, minConventional = 1.0, maxConventional = 16.0)
            )
        ),

        // 97. Neonatal ETT Depth by Weight (NRP)
        CalculatorDefinition(
            id = "neo_ett_depth",
            number = 97,
            abbreviation = "NRP Depth",
            nameEn = "Neonatal ETT Depth by Weight (NRP Rule)",
            nameAr = "عمق الأنبوب للوليد بالوزن (NRP)",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.AIRWAY_EQUIPMENT_SIZING,
            purposeEn = "Classic NRP weight-plus-six rule for oral endotracheal tube lip depth in newborns.",
            purposeAr = "المعيار العالمي السريع لإنعاش المواليد والخدج لتحديد عمق الأنبوب.",
            formulaEn = "Depth (cm) = Weight (kg) + 6",
            formulaAr = "العمق (سم) = وزن الوليد (كجم) + 6",
            workedExampleEn = "2.5 kg newborn -> 2.5 + 6 = 8.5 cm at lips.",
            workedExampleAr = "مولود 2.5 كجم -> 8.5 سم.",
            limitationsEn = "Also cross-check gestational age / nasal-tragus length charts per NRP 8th Edition.",
            limitationsAr = "يُقارن أيضاً بجدول العمر الحملي وطول الأنف-الوتدة حسب NRP.",
            primaryReference = "AAP/AHA Neonatal Resuscitation Program (NRP).",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("weight_kg", "Neonatal Weight (kg)", "وزن الوليد (kg)", unitSpec = WEIGHT_KG, minConventional = 0.4, maxConventional = 7.0)
            )
        ),

        // 98. Safe Neonatal Tidal Volume
        CalculatorDefinition(
            id = "neo_vt_safe",
            number = 98,
            abbreviation = "Neo Vt",
            nameEn = "Neonatal Lung-Protective Vt Range (4–6 mL/kg)",
            nameAr = "الحجم الجاري الآمن للوليد",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.MECHANICAL_VENTILATION_MECHANICS,
            purposeEn = "Computes 4–6 mL/kg tidal volume span in neonates to avoid volutrauma and bronchopulmonary dysplasia.",
            purposeAr = "تحديد النطاق المرجعي للحجم الجاري (4–6 مل/كغ) للحد من أذية الرئة وBPD.",
            formulaEn = "Vt Range (mL) = Weight (kg) × (4 to 6 mL/kg)",
            formulaAr = "الحجم الجاري (مل) = الوزن (كجم) × (4 إلى 6 مل/كغ)",
            workedExampleEn = "1.5 kg neonate -> 6.0 to 9.0 mL (midpoint 7.5 mL).",
            workedExampleAr = "وليد 1.5 كجم -> 6.0 إلى 9.0 مل (متوسط 7.5 مل).",
            limitationsEn = "Educational arithmetic span only; confirm delivered Vt via proximal flow sensor.",
            limitationsAr = "نطاق حسابي مرجعي فقط؛ يعتمد الحجم الفعلي على حساس التدفق القريب.",
            primaryReference = "Sweet DG et al., European Consensus Guidelines on RDS.",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("weight_kg", "Neonatal Weight (kg)", "وزن الوليد (kg)", unitSpec = WEIGHT_KG, minConventional = 0.3, maxConventional = 8.0)
            )
        ),

        // 99. APGAR Score
        CalculatorDefinition(
            id = "apgar_newborn",
            number = 99,
            abbreviation = "APGAR",
            nameEn = "APGAR Newborn Score",
            nameAr = "حرز أبغار لصحة المولود APGAR",
            category = CalculatorCategory.ADDITIONAL_CLINICAL,
            subGroup = CalculatorSubGroup.AIRWAY_EQUIPMENT_SIZING,
            purposeEn = "Standard 5-domain 1-minute and 5-minute newborn vitality score (0–10).",
            purposeAr = "التقييم الفوري السريع لحالة المولود وتحديد مدى حاجته للإنعاش.",
            formulaEn = "APGAR = Appearance + Pulse + Grimace + Activity + Respiration (0–2 each)",
            formulaAr = "مجموع النقاط = اللون + النبض + الاستجابة + التوتر العضلي + التنفس (0–2 لكل بند)",
            workedExampleEn = "2 + 2 + 2 + 1 + 2 = 9 / 10 (reassuring newborn transition).",
            workedExampleAr = "2 + 2 + 2 + 1 + 2 = 9 / 10 (حالة مطمئنة).",
            limitationsEn = "Never delay initial resuscitation steps to wait for the 1-minute APGAR score.",
            limitationsAr = "لا يجوز تأخير بدء خطوات الإنعاش بانتظار احتساب علامة الدقيقة الأولى.",
            primaryReference = "Apgar V, Anesth Analg 1953; AAP/ACOG Committee Opinion.",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec(
                    id = "appearance",
                    labelEn = "Appearance (Skin Color)",
                    labelAr = "المظهر (لون الجلد)",
                    type = CalculatorInputType.CHOICE,
                    choices = listOf(
                        ChoiceOption("0", "0: Cyanotic / Pale all over", "0: ازرقاق أو شحوب عام"),
                        ChoiceOption("1", "1: Acrocyanosis (pink body)", "1: جسم وردي وأطراف زرقاء"),
                        ChoiceOption("2", "2: Completely pink", "2: وردي بالكامل")
                    )
                ),
                CalculatorInputFieldSpec(
                    id = "pulse",
                    labelEn = "Pulse (Heart Rate)",
                    labelAr = "النبض (معدل القلب)",
                    type = CalculatorInputType.CHOICE,
                    choices = listOf(
                        ChoiceOption("0", "0: Absent", "0: معدوم"),
                        ChoiceOption("1", "1: < 100 bpm", "1: أقل من 100 نبضة/د"),
                        ChoiceOption("2", "2: ≥ 100 bpm", "2: ≥ 100 نبضة/د")
                    )
                ),
                CalculatorInputFieldSpec(
                    id = "grimace",
                    labelEn = "Grimace (Reflex Irritability)",
                    labelAr = "المنعكسات (الاستجابة للمنبه)",
                    type = CalculatorInputType.CHOICE,
                    choices = listOf(
                        ChoiceOption("0", "0: No response", "0: لا استجابة"),
                        ChoiceOption("1", "1: Grimace", "1: تكشيرة خفيفة"),
                        ChoiceOption("2", "2: Cry / Cough / Sneeze", "2: بكاء قوي / عطاس")
                    )
                ),
                CalculatorInputFieldSpec(
                    id = "activity",
                    labelEn = "Activity (Muscle Tone)",
                    labelAr = "النشاط (التوتر العضلي)",
                    type = CalculatorInputType.CHOICE,
                    choices = listOf(
                        ChoiceOption("0", "0: Flaccid / Limp", "0: رخاوة تامة"),
                        ChoiceOption("1", "1: Some flexion", "1: انثناء خفيف بالأطراف"),
                        ChoiceOption("2", "2: Active motion", "2: حركة نشطة وتوتر جيد")
                    )
                ),
                CalculatorInputFieldSpec(
                    id = "respiration",
                    labelEn = "Respiration (Breathing Effort)",
                    labelAr = "التنفس",
                    type = CalculatorInputType.CHOICE,
                    choices = listOf(
                        ChoiceOption("0", "0: Absent", "0: منعدم"),
                        ChoiceOption("1", "1: Weak / Irregular", "1: بطيء أو غير منتظم"),
                        ChoiceOption("2", "2: Good / Strong cry", "2: جيد وبكاء قوي")
                    )
                )
            )
        ),

        // 100. Silverman-Anderson Score
        CalculatorDefinition(
            id = "silverman_index",
            number = 100,
            abbreviation = "Silverman",
            nameEn = "Silverman-Anderson Respiratory Distress Score",
            nameAr = "مقياس سيلفرمان لعسر تنفس الخدج",
            category = CalculatorCategory.ADDITIONAL_CLINICAL,
            subGroup = CalculatorSubGroup.AIRWAY_EQUIPMENT_SIZING,
            purposeEn = "Quantifies neonatal respiratory distress severity (0 = none, 10 = maximal severe distress).",
            purposeAr = "تقييم شدة الضائقة التنفسية لدى الخدج والمواليد (0 طبيعي — 10 شديد جداً).",
            formulaEn = "Total = Upper Chest + Lower Chest Retractions + Xiphoid + Nasal Flaring + Grunting (0–2 each)",
            formulaAr = "المجموع = حركات الصدر العلوي + انسحاب الأضلاع + القص + توسع المنخرين + الأنين (0–2 لكل بند)",
            workedExampleEn = "1 + 2 + 1 + 1 + 2 = 7 / 10 (significant respiratory distress).",
            workedExampleAr = "1 + 2 + 1 + 1 + 2 = 7 / 10 (ضائقة تنفسية شديدة).",
            limitationsEn = "Higher score denotes worse respiratory distress (inverse of APGAR).",
            limitationsAr = "ارتفاع النتيجة يعكس زيادة شدة الضائقة التنفسية (عكس أبغار).",
            primaryReference = "Silverman WA & Andersen DH, Pediatrics 1956.",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec(
                    id = "upper_chest",
                    labelEn = "Upper Chest Synchronization",
                    labelAr = "حركة الصدر العلوي",
                    type = CalculatorInputType.CHOICE,
                    choices = listOf(
                        ChoiceOption("0", "0: Synchronized", "0: متزامنة مع البطن"),
                        ChoiceOption("1", "1: Lag on inspiration", "1: تأخر بسيط بالشهيق"),
                        ChoiceOption("2", "2: See-saw respiration", "2: حركة متعاكسة (See-saw)")
                    )
                ),
                CalculatorInputFieldSpec(
                    id = "lower_chest",
                    labelEn = "Lower Chest / Intercostal Retraction",
                    labelAr = "انسحاب الأضلاع السفلية",
                    type = CalculatorInputType.CHOICE,
                    choices = listOf(
                        ChoiceOption("0", "0: None", "0: لا يوجد"),
                        ChoiceOption("1", "1: Just visible", "1: خفيف"),
                        ChoiceOption("2", "2: Marked", "2: شديد وواضح")
                    )
                ),
                CalculatorInputFieldSpec(
                    id = "xiphoid",
                    labelEn = "Xiphoid Retraction",
                    labelAr = "انسحاب أسفل القص (Xiphoid)",
                    type = CalculatorInputType.CHOICE,
                    choices = listOf(
                        ChoiceOption("0", "0: None", "0: لا يوجد"),
                        ChoiceOption("1", "1: Minimal", "1: خفيف"),
                        ChoiceOption("2", "2: Marked", "2: عميق وشديد")
                    )
                ),
                CalculatorInputFieldSpec(
                    id = "flaring",
                    labelEn = "Nasal Flaring",
                    labelAr = "توسع فتحتي الأنف",
                    type = CalculatorInputType.CHOICE,
                    choices = listOf(
                        ChoiceOption("0", "0: None", "0: لا يوجد"),
                        ChoiceOption("1", "1: Minimal", "1: خفيف"),
                        ChoiceOption("2", "2: Marked", "2: واضح جداً")
                    )
                ),
                CalculatorInputFieldSpec(
                    id = "grunting",
                    labelEn = "Expiratory Grunting",
                    labelAr = "الأنين الزفيري (Grunting)",
                    type = CalculatorInputType.CHOICE,
                    choices = listOf(
                        ChoiceOption("0", "0: None", "0: لا يوجد"),
                        ChoiceOption("1", "1: Audible with stethoscope", "1: يُسمع بالسماعة فقط"),
                        ChoiceOption("2", "2: Audible without stethoscope", "2: مسموع بدون سماعة")
                    )
                )
            )
        ),

        // 101. HFOV DCO2
        CalculatorDefinition(
            id = "hfov_dco2",
            number = 101,
            abbreviation = "DCO2",
            nameEn = "HFOV CO2 Diffusion Coefficient (DCO2)",
            nameAr = "معامل طرح CO2 في المنفسة الترددية",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.VENTILATION_TIMING,
            purposeEn = "Quantifies CO2 clearance power during High-Frequency Oscillatory Ventilation (proportional to Hz × Vt²).",
            purposeAr = "ضبط التخلص من CO2 أثناء التهوية الترددية عالية التردد عبر التردد وسعة الحجم.",
            formulaEn = "DCO2 = Frequency (Hz) × (Vt_hf [mL])²",
            formulaAr = "DCO2 = التردد (Hz) × (Vt_hf [mL])²",
            workedExampleEn = "Freq 10 Hz, Vt_hf 3.0 mL -> 10 × 9 = 90.0 mL²/sec.",
            workedExampleAr = "التردد 10 Hz، الحجم 3.0 مل -> 90.0 mL²/s.",
            limitationsEn = "Because Vt_hf is squared, small amplitude adjustments alter CO2 elimination strongly; decreasing Hz actually raises Vt_hf on fixed amplitude.",
            limitationsAr = "بسبب تربيع الحجم التذبذبي Vt² فإن تغييره يضاعف طرح CO2 بشكل أكبر من التردد.",
            primaryReference = "Pillow JJ, Pediatric Pulmonology; Egan's Fundamentals.",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("freq_hz", "Oscillation Frequency (Hz)", "تردد الذبذبة (Hz)", unitSpec = HERTZ_UNIT, minConventional = 1.0, maxConventional = 20.0),
                CalculatorInputFieldSpec("vt_hf_ml", "Oscillatory Tidal Volume (Vt_hf in mL)", "الحجم التذبذبي Vt_hf (مل)", unitSpec = VOLUME_ML, minConventional = 0.2, maxConventional = 250.0)
            )
        ),

        // 102. Liquid Oxygen Duration
        CalculatorDefinition(
            id = "liquid_o2_dur",
            number = 102,
            abbreviation = "LOX Dur",
            nameEn = "Liquid Oxygen System Duration",
            nameAr = "مدة بقاء الأكسجين السائل بالوزن",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.OXYGEN_SUPPLY,
            purposeEn = "Estimates remaining runtime of a liquid oxygen reservoir from net liquid weight in pounds (1 lb ≈ 344 gaseous L).",
            purposeAr = "حساب فترات التزويد بالأكسجين السائل اعتماداً على وزنه الصافي بالباوند (lbs).",
            formulaEn = "Duration (min) = (Liquid Weight [lbs] × 344 L/lb) / Flow (L/min)",
            formulaAr = "المدة (دقيقة) = (الوزن بالباوند × 344) ÷ التدفق (لتر/د)",
            workedExampleEn = "5 lbs liquid O2 at 2 L/min -> (5 × 344) / 2 = 860.0 min (~14.3 hours).",
            workedExampleAr = "5 باوند، تدفق 2 لتر/د -> 860.0 دقيقة (~14.3 ساعة).",
            limitationsEn = "1 lb liquid O2 = 0.454 kg ≈ 344 L gas (or ~860 L per 1 L liquid O2); subtract empty canister tare weight first.",
            limitationsAr = "اطرح وزن الخزان الفارغ أولاً للحصول على وزن الأكسجين السائل الصافي.",
            primaryReference = "Respiratory Care Calculations; Egan's Fundamentals.",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("weight_lbs", "Net Liquid O2 Weight (lbs)", "وزن الأكسجين السائل الصافي (lbs)", unitSpec = BODY_WEIGHT_LBS_UNIT, minConventional = 0.1, maxConventional = 500.0),
                CalculatorInputFieldSpec("flow", "Oxygen Flow Rate (L/min)", "معدل التدفق (L/min)", unitSpec = FLOW_LMIN_LS, minConventional = 0.25, maxConventional = 60.0)
            )
        ),

        // 103. Total Flow via Venturi Entrainment
        CalculatorDefinition(
            id = "total_flow_vent",
            number = 103,
            abbreviation = "Tot Flow",
            nameEn = "Total Delivered Flow (Air-Entrainment Mask)",
            nameAr = "التدفق الإجمالي الواصل للمريض",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.OXYGEN_SUPPLY,
            purposeEn = "Calculates total gas flow delivered to patient from oxygen flowmeter rate and air-to-O2 entrainment parts.",
            purposeAr = "ضمان تجاوز ذروة الشهيق للمريض لتثبيت FiO2 بقناع فنتوري.",
            formulaEn = "Total Flow (L/min) = O2 Flow × (Air Parts + 1)",
            formulaAr = "التدفق الكلي = تدفق الأكسجين × (أجزاء الهواء + 1)",
            workedExampleEn = "O2 Flow 8 L/min, 3:1 Air:O2 parts -> 8 × (3 + 1) = 32.0 L/min.",
            workedExampleAr = "تدفق 8 لتر/د مع نسبة 3:1 -> 32.0 لتر/د.",
            limitationsEn = "For fixed FiO2 delivery, total flow generally needs to meet or exceed patient peak inspiratory demand.",
            limitationsAr = "لتثبيت FiO2 يجب أن يفوق التدفق الكلي ذروة التدفق الشهيقي للمريض.",
            primaryReference = "Respiratory Care Calculations; Egan's Fundamentals.",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("o2_flow", "Oxygen Flowmeter Setting (L/min)", "تدفق الأكسجين المضبوط (L/min)", unitSpec = L_PER_MIN_UNIT, minConventional = 1.0, maxConventional = 30.0),
                CalculatorInputFieldSpec("air_parts", "Entrained Air Parts (per 1 part O2)", "أجزاء الهواء المسحوبة لكل جزء O2", minConventional = 0.0, maxConventional = 30.0)
            )
        ),

        // 104. Heliox Flow Correction Factor
        CalculatorDefinition(
            id = "heliox_factor",
            number = 104,
            abbreviation = "Heliox",
            nameEn = "Heliox True Flowmeter Correction",
            nameAr = "معامل تصحيح غاز الهيليوكس",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.OXYGEN_SUPPLY,
            purposeEn = "Corrects oxygen-calibrated Thorpe-tube flowmeter reading when delivering lower-density Heliox mixtures.",
            purposeAr = "تصحيح قراءة عداد التدفق المعاير للأكسجين عند إعطاء خليط الهيليوكس في تضيق المجرى الهوائي.",
            formulaEn = "True Heliox Flow = Indicated O2-Tube Flow × Factor (1.8 for 80/20; 1.6 for 70/30)",
            formulaAr = "التدفق الفعلي = قراءة العداد × المعامل (1.8 لخليط 80/20 أو 1.6 لـ 70/30)",
            workedExampleEn = "Indicated 10 L/min on 80/20 Heliox -> 10 × 1.8 = 18.0 L/min actual flow.",
            workedExampleAr = "قراءة 10 لتر/د على خليط 80/20 -> 18.0 لتر/د تدفق فعلي.",
            limitationsEn = "Apply only to standard oxygen-calibrated Thorpe-tube flowmeters.",
            limitationsAr = "يُطبق على عدادات التدفق المعايرة للأكسجين فقط.",
            primaryReference = "Respiratory Care Calculations; Kacmarek RM, Egan's Fundamentals.",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("indicated_flow", "Indicated Flowmeter Reading (L/min)", "قراءة عداد التدفق (L/min)", unitSpec = L_PER_MIN_UNIT, minConventional = 0.5, maxConventional = 50.0),
                CalculatorInputFieldSpec(
                    id = "mix",
                    labelEn = "Heliox Mixture",
                    labelAr = "نسبة خليط الهيليوكس",
                    type = CalculatorInputType.CHOICE,
                    choices = listOf(
                        ChoiceOption("1.8", "80% He / 20% O2 (Factor 1.8)", "80/20 (معامل 1.8)"),
                        ChoiceOption("1.6", "70% He / 30% O2 (Factor 1.6)", "70/30 (معامل 1.6)"),
                        ChoiceOption("1.4", "60% He / 40% O2 (Factor 1.4)", "60/40 (معامل 1.4)")
                    )
                )
            )
        ),

        // 105. Body Humidity Deficit
        CalculatorDefinition(
            id = "humidity_deficit",
            number = 105,
            abbreviation = "Humid Def",
            nameEn = "Body Humidity Deficit (at 37°C BTPS)",
            nameAr = "عجز الرطوبة الجسدي Deficit",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.OXYGEN_SUPPLY,
            purposeEn = "Calculates water vapor deficit the respiratory mucosa must supply relative to saturated body temperature gas (43.8 mg/L).",
            purposeAr = "حساب كمية الرطوبة المفقودة لمنع جفاف المخاطية وتكوّن سدادات القشع بالأنبوب.",
            formulaEn = "Humidity Deficit (mg/L) = 43.8 mg/L - Actual Inspired Absolute Humidity",
            formulaAr = "عجز الرطوبة = 43.8 mg/L - الرطوبة المطلقة الفعلية",
            workedExampleEn = "Dry gas (0 mg/L) -> 43.8 mg/L deficit; Room air 10 mg/L -> 33.8 mg/L deficit.",
            workedExampleAr = "غاز جاف (0) -> عجز 43.8 mg/L؛ هواء 10 -> عجز 33.8 mg/L.",
            limitationsEn = "Artificial airways bypass nasal humidification; heated humidifiers target ≥ 33 mg/L (HME ≥ 30 mg/L).",
            limitationsAr = "الأنابيب الرغامية تتجاوز الترطيب الأنفي الطبيعي مما يتطلب تعويضاً خارجياً.",
            primaryReference = "Respiratory Care Calculations; AARC Humidification Clinical Practice Guideline.",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("actual_ah", "Actual Inspired Absolute Humidity (mg/L)", "الرطوبة المطلقة الفعلية (mg/L)", unitSpec = HUMIDITY_MG_L_UNIT, minConventional = 0.0, maxConventional = 43.8)
            )
        ),

        // 106. Boyle's Law
        CalculatorDefinition(
            id = "boyles_law",
            number = 106,
            abbreviation = "Boyle's",
            nameEn = "Boyle's Law (Pressure-Volume Relation)",
            nameAr = "قانون بويل للضغط والحجم",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.OXYGEN_SUPPLY,
            purposeEn = "Calculates new gas volume V2 at constant temperature when barometric/ambient pressure changes (aeromedical altitude/pneumothorax).",
            purposeAr = "حساب تمدد الغازات عند تغير الضغط (المرتفعات والطيران الطبي والاسترواح الصدري).",
            formulaEn = "V2 = (P1 × V1) / P2",
            formulaAr = "V2 = (P1 × V1) ÷ P2",
            workedExampleEn = "P1 760 mmHg, V1 500 mL, P2 565 mmHg (8,000 ft cabin) -> V2 = 672.6 mL (+34.5%).",
            workedExampleAr = "P1 760، V1 500 مل، P2 565 -> V2 = 672.6 مل.",
            limitationsEn = "Assumes constant temperature and dry/corrected gas conditions.",
            limitationsAr = "يفترض ثبات درجة الحرارة.",
            primaryReference = "Respiratory Care Calculations; Egan's Fundamentals.",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("p1", "Initial Pressure P1 (any consistent unit)", "الضغط الابتدائي P1", minConventional = 1.0, maxConventional = 10000.0),
                CalculatorInputFieldSpec("v1", "Initial Volume V1 (mL)", "الحجم الابتدائي V1 (mL)", unitSpec = VOLUME_ML, minConventional = 1.0, maxConventional = 20000.0),
                CalculatorInputFieldSpec("p2", "New Pressure P2 (same unit as P1)", "الضغط الجديد P2 (بنفس الوحدة)", minConventional = 1.0, maxConventional = 10000.0)
            )
        ),

        // 107. Charles's Law
        CalculatorDefinition(
            id = "charles_law",
            number = 107,
            abbreviation = "Charles's",
            nameEn = "Charles's Law (Volume-Temperature Relation)",
            nameAr = "قانون شارل للحجم والحرارة",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.OXYGEN_SUPPLY,
            purposeEn = "Computes thermal gas volume expansion V2 using absolute Kelvin temperature (T_K = °C + 273.15).",
            purposeAr = "حساب تمدد الغاز المستنشق عند تسخينه من حرارة الغرفة إلى حرارة الجسم.",
            formulaEn = "V2 = V1 × (T2 [K] / T1 [K]), where K = °C + 273.15",
            formulaAr = "V2 = V1 × (T2 كلفن ÷ T1 كلفن)",
            workedExampleEn = "V1 500 mL at 20°C (293.15 K) warmed to 37°C (310.15 K) -> V2 = 529.0 mL.",
            workedExampleAr = "500 مل من 20°C إلى 37°C -> 529.0 مل.",
            limitationsEn = "Assumes constant ambient pressure.",
            limitationsAr = "يفترض ثبات الضغط المحيط.",
            primaryReference = "Respiratory Care Calculations; Egan's Fundamentals.",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("v1", "Initial Volume V1 (mL)", "الحجم الابتدائي V1 (mL)", unitSpec = VOLUME_ML, minConventional = 1.0, maxConventional = 20000.0),
                CalculatorInputFieldSpec("t1_c", "Initial Temperature T1 (°C)", "الحرارة الابتدائية T1 (°C)", unitSpec = TEMP_CELSIUS_UNIT, minConventional = -50.0, maxConventional = 100.0),
                CalculatorInputFieldSpec("t2_c", "Final Temperature T2 (°C)", "الحرارة النهائية T2 (°C)", unitSpec = TEMP_CELSIUS_UNIT, minConventional = -50.0, maxConventional = 100.0)
            )
        ),

        // 108. Poiseuille's Law
        CalculatorDefinition(
            id = "poiseuille_law",
            number = 108,
            abbreviation = "Poiseuille",
            nameEn = "Poiseuille's Airway Resistance Law (1/r⁴)",
            nameAr = "قانون بواسوي لمقاومة الشعب",
            category = CalculatorCategory.RESPIRATORY_VENTILATION,
            subGroup = CalculatorSubGroup.MECHANICAL_VENTILATION_MECHANICS,
            purposeEn = "Demonstrates the fourth-power effect of airway/ETT radius reduction on laminar flow resistance.",
            purposeAr = "يوضح أن نقصان نصف القطر للنصف يرفع المقاومة 16 ضعفاً (R ∝ 1/r⁴).",
            formulaEn = "Relative Resistance Ratio = (r1 / r2)⁴",
            formulaAr = "نسبة تضاعف المقاومة = (r1 ÷ r2)⁴",
            workedExampleEn = "r1 4.0 mm narrowed to r2 2.0 mm -> (4/2)⁴ = 16.0× resistance increase.",
            workedExampleAr = "تضيق نصف القطر من 4.0 إلى 2.0 مم -> ارتفاع المقاومة 16.0 ضعفاً.",
            limitationsEn = "Assumes laminar flow; turbulent flow increases resistance even further.",
            limitationsAr = "ينطبق على التدفق الطبقي؛ التدفق المضطرب يفاقم المقاومة أكثر.",
            primaryReference = "Respiratory Care Calculations; West JB.",
            isPureArithmeticRelation = true,
            inputs = listOf(
                CalculatorInputFieldSpec("r1", "Baseline Radius or ID (mm)", "نصف القطر أو القطر الأصلي (mm)", unitSpec = MM_UNIT, minConventional = 0.2, maxConventional = 30.0),
                CalculatorInputFieldSpec("r2", "Narrowed Radius or ID (mm)", "نصف القطر أو القطر المتضيق (mm)", unitSpec = MM_UNIT, minConventional = 0.1, maxConventional = 30.0)
            )
        )
    )

    fun getNewById(id: String): CalculatorDefinition? = newDefinitions.firstOrNull { it.id == id }

    fun evaluate(
        id: String,
        inputs: Map<String, String>,
        unitSystem: UnitSystem
    ): CalculatorEvaluation? {
        val def = getNewById(id) ?: return null
        val fieldMap = def.inputs.associateBy { it.id }
        val errorsEn = mutableListOf<String>()
        val errorsAr = mutableListOf<String>()

        fun req(key: String): Double? = readRequired(inputs, fieldMap.getValue(key), unitSystem, errorsEn, errorsAr)
        fun err(): CalculatorEvaluation.ValidationError =
            CalculatorEvaluation.ValidationError(errorsEn.joinToString("\n"), errorsAr.joinToString("\n"))

        return when (id) {
            "auto_peep" -> {
                val total = req("total_peep")
                val set = req("set_peep")
                if (errorsEn.isNotEmpty() || total == null || set == null) return err()
                if (total < set) {
                    return CalculatorEvaluation.ValidationError(
                        "Total PEEP cannot be lower than Set PEEP.",
                        "يجب أن يكون إجمالي PEEP مساوياً أو أكبر من PEEP المضبوط."
                    )
                }
                val autoPeep = total - set
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(autoPeep, 1),
                        primaryUnit = "cmH2O",
                        breakdownEn = listOf("Auto-PEEP = ${formatNumber(total, 1)} - ${formatNumber(set, 1)} = ${formatNumber(autoPeep, 1)} cmH2O"),
                        breakdownAr = listOf("Auto-PEEP = ${formatNumber(total, 1)} - ${formatNumber(set, 1)} = ${formatNumber(autoPeep, 1)} cmH2O"),
                        interpretationEn = if (autoPeep > 0.5) "Occult dynamic hyperinflation / air trapping detected." else "No significant Auto-PEEP detected.",
                        interpretationAr = if (autoPeep > 0.5) "يوجد احتباس هواء داخلي (Dynamic Hyperinflation) يرفع جهد الزفير وخطر الرضح الضغطي." else "لا يوجد احتباس هواء داخلي مهم."
                    )
                )
            }

            "transpulm" -> {
                val pplat = req("pplat")
                val pes = req("pes")
                if (errorsEn.isNotEmpty() || pplat == null || pes == null) return err()
                val ptp = pplat - pes
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(ptp, 1),
                        primaryUnit = "cmH2O",
                        breakdownEn = listOf("Ptp = ${formatNumber(pplat, 1)} - ${formatNumber(pes, 1)} = ${formatNumber(ptp, 1)} cmH2O"),
                        breakdownAr = listOf("Ptp = ${formatNumber(pplat, 1)} - ${formatNumber(pes, 1)} = ${formatNumber(ptp, 1)} cmH2O"),
                        interpretationEn = if (ptp > 25.0) "Elevated end-inspiratory alveolar distending stress (> 25 cmH2O)." else "Within typical end-inspiratory transpulmonary threshold (≤ 25 cmH2O).",
                        interpretationAr = if (ptp > 25.0) "ضغط تمدد سنخي مرتفع (> 25 cmH2O)." else "ضمن الحدود المرجعية لضغط التمدد عبر الرئوي (≤ 25 cmH2O)."
                    )
                )
            }

            "elastance" -> {
                val pplat = req("pplat")
                val peep = req("peep")
                val vtL = req("vt_l")
                if (errorsEn.isNotEmpty() || pplat == null || peep == null || vtL == null) return err()
                if (pplat <= peep) return CalculatorEvaluation.ValidationError("Pplat must exceed PEEP.", "يجب أن يتجاوز Pplat قيمة PEEP.")
                val estat = (pplat - peep) / vtL
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(estat, 1),
                        primaryUnit = "cmH2O/L",
                        breakdownEn = listOf("Estat = (${formatNumber(pplat, 1)} - ${formatNumber(peep, 1)}) / ${formatNumber(vtL, 2)} = ${formatNumber(estat, 1)} cmH2O/L"),
                        breakdownAr = listOf("Estat = (${formatNumber(pplat, 1)} - ${formatNumber(peep, 1)}) ÷ ${formatNumber(vtL, 2)} = ${formatNumber(estat, 1)} cmH2O/L"),
                        interpretationEn = if (estat > 25.0) "Increased lung/chest wall stiffness (reduced compliance)." else "Normal to mildly elevated respiratory elastance (normal ~10–20 cmH2O/L).",
                        interpretationAr = if (estat > 25.0) "زيادة تيبس الرئة ومعاوقة الانتفاخ (عكس المطاوعة)." else "مرونة ارتداد ضمن المدى المقبول (الطبيعي 10–20 cmH2O/L)."
                    )
                )
            }

            "tubing_loss" -> {
                val factor = req("circuit_factor")
                val ppeak = req("ppeak")
                val peep = req("peep")
                if (errorsEn.isNotEmpty() || factor == null || ppeak == null || peep == null) return err()
                if (ppeak < peep) return CalculatorEvaluation.ValidationError("Ppeak must be >= PEEP.", "يجب أن يكون Ppeak أكبر من أو يساوي PEEP.")
                val loss = factor * (ppeak - peep)
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(loss, 1),
                        primaryUnit = "mL",
                        breakdownEn = listOf("Volume lost = ${formatNumber(factor, 1)} × (${formatNumber(ppeak, 1)} - ${formatNumber(peep, 1)}) = ${formatNumber(loss, 1)} mL"),
                        breakdownAr = listOf("الحجم الضائع = ${formatNumber(factor, 1)} × (${formatNumber(ppeak, 1)} - ${formatNumber(peep, 1)}) = ${formatNumber(loss, 1)} مل"),
                        interpretationEn = "Gas volume compressed inside circuit tubing rather than entering alveoli.",
                        interpretationAr = "الحجم المضغوط داخل دارة الأنابيب والذي يُطرح عند احتساب الحجم الفعلي الواصل للمريض."
                    )
                )
            }

            "wob_mech" -> {
                val dp = req("delta_p")
                val dv = req("delta_v_l")
                if (errorsEn.isNotEmpty() || dp == null || dv == null) return err()
                val wobPerLiter = dp * 0.0980665
                val wobPerBreath = wobPerLiter * dv
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(wobPerLiter, 2),
                        primaryUnit = "J/L",
                        secondaryValueFormatted = formatNumber(wobPerBreath, 2),
                        secondaryUnit = "J/breath",
                        breakdownEn = listOf(
                            "WOB per liter = 0.098 × ${formatNumber(dp, 1)} = ${formatNumber(wobPerLiter, 2)} J/L",
                            "Work per breath = ${formatNumber(wobPerLiter, 2)} × ${formatNumber(dv, 2)} L = ${formatNumber(wobPerBreath, 2)} J"
                        ),
                        breakdownAr = listOf(
                            "الشغل لكل لتر = 0.098 × ${formatNumber(dp, 1)} = ${formatNumber(wobPerLiter, 2)} J/L",
                            "الشغل للنفس الواحد = ${formatNumber(wobPerBreath, 2)} جول"
                        ),
                        interpretationEn = if (wobPerLiter > 0.75) "Elevated mechanical work of breathing (normal ~0.3–0.6 J/L)." else "Within physiological resting WOB range (0.3–0.6 J/L).",
                        interpretationAr = if (wobPerLiter > 0.75) "ارتفاع مجهود التنفس واستهلاك الطاقة العضلية (الطبيعي 0.3–0.6 J/L)." else "ضمن المعدل الطبيعي لمجهود التنفس (0.3–0.6 J/L)."
                    )
                )
            }

            "insp_time" -> {
                val vtL = req("vt_l")
                val flowLMin = req("flow_lmin")
                if (errorsEn.isNotEmpty() || vtL == null || flowLMin == null) return err()
                val ti = vtL / (flowLMin / 60.0)
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(ti, 2),
                        primaryUnit = "sec",
                        breakdownEn = listOf("Flow = ${formatNumber(flowLMin / 60.0, 2)} L/s -> Ti = ${formatNumber(vtL, 2)} / ${formatNumber(flowLMin / 60.0, 2)} = ${formatNumber(ti, 2)} sec"),
                        breakdownAr = listOf("التدفق = ${formatNumber(flowLMin / 60.0, 2)} لتر/ث -> Ti = ${formatNumber(ti, 2)} ثانية"),
                        interpretationEn = "Typical adult constant-flow inspiratory time is 0.8–1.2 seconds.",
                        interpretationAr = "الزمن الشهيقي الاعتيادي للبالغين 0.8–1.2 ثانية."
                    )
                )
            }

            "peak_plat_diff" -> {
                val ppeak = req("ppeak")
                val pplat = req("pplat")
                if (errorsEn.isNotEmpty() || ppeak == null || pplat == null) return err()
                if (ppeak < pplat) return CalculatorEvaluation.ValidationError("Ppeak must be >= Pplat.", "يجب أن يكون Ppeak أكبر من أو يساوي Pplat.")
                val diff = ppeak - pplat
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(diff, 1),
                        primaryUnit = "cmH2O",
                        breakdownEn = listOf("Ppeak - Pplat = ${formatNumber(ppeak, 1)} - ${formatNumber(pplat, 1)} = ${formatNumber(diff, 1)} cmH2O"),
                        breakdownAr = listOf("الممال = ${formatNumber(ppeak, 1)} - ${formatNumber(pplat, 1)} = ${formatNumber(diff, 1)} cmH2O"),
                        interpretationEn = if (diff >= 5.0) "Widened resistive gradient (≥ 5 cmH2O): suggests bronchospasm, secretions, kinked ETT, or high flow." else "Normal resistive gradient (< 5 cmH2O).",
                        interpretationAr = if (diff >= 5.0) "ارتفاع ممال المقاومة (≥ 5 cmH2O): يشير لتشنج قصبي أو مفرزات أو ضيق بالأنبوب." else "ممال طبيعي لمقاومة المجرى الهوائي (< 5 cmH2O)."
                    )
                )
            }

            "a_a_ratio" -> {
                val pao2 = req("pao2")
                val capPao2 = req("cap_pao2")
                if (errorsEn.isNotEmpty() || pao2 == null || capPao2 == null) return err()
                val ratio = pao2 / capPao2
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(ratio, 2),
                        primaryUnit = "Ratio",
                        secondaryValueFormatted = formatNumber(ratio * 100.0, 1),
                        secondaryUnit = "%",
                        breakdownEn = listOf("a/A = ${formatNumber(pao2, 1)} / ${formatNumber(capPao2, 1)} = ${formatNumber(ratio, 2)}"),
                        breakdownAr = listOf("a/A = ${formatNumber(pao2, 1)} ÷ ${formatNumber(capPao2, 1)} = ${formatNumber(ratio, 2)}"),
                        interpretationEn = if (ratio < 0.75) "Impaired alveolar-arterial oxygen transfer (normal ≥ 0.75)." else "Preserved oxygen transfer efficiency (≥ 0.75).",
                        interpretationAr = if (ratio < 0.75) "انخفاض كفاءة انتشار الأكسجين عبر الغشاء السنخي (الطبيعي ≥ 0.75)." else "كفاءة انتشار طبيعية (≥ 0.75)."
                    )
                )
            }

            "osi_noninvasive" -> {
                val mpaw = req("mpaw")
                val fio2 = req("fio2")
                val spo2 = req("spo2")
                if (errorsEn.isNotEmpty() || mpaw == null || fio2 == null || spo2 == null) return err()
                val osi = (mpaw * fio2 * 100.0) / spo2
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(osi, 1),
                        primaryUnit = "Index",
                        breakdownEn = listOf("OSI = (${formatNumber(mpaw, 1)} × ${formatNumber(fio2 * 100.0, 0)}) / ${formatNumber(spo2, 1)} = ${formatNumber(osi, 1)}"),
                        breakdownAr = listOf("OSI = (${formatNumber(mpaw, 1)} × ${formatNumber(fio2 * 100.0, 0)}) ÷ ${formatNumber(spo2, 1)} = ${formatNumber(osi, 1)}"),
                        interpretationEn = when {
                            osi >= 12.0 -> "Severe hypoxemic respiratory burden (OSI ≥ 12)."
                            osi >= 5.0 -> "Moderate oxygenation impairment (OSI 5–11.9)."
                            else -> "Mild / preserved oxygenation index (OSI < 5)."
                        },
                        interpretationAr = when {
                            osi >= 12.0 -> "نقص أكسجة شديد (OSI ≥ 12)."
                            osi >= 5.0 -> "اضطراب أكسجة متوسط (OSI 5–11.9)."
                            else -> "مؤشر أكسجة خفيف/مستقر (OSI < 5)."
                        }
                    )
                )
            }

            "shunt_estimated" -> {
                val capPao2 = req("cap_pao2")
                val pao2 = req("pao2")
                if (errorsEn.isNotEmpty() || capPao2 == null || pao2 == null) return err()
                if (capPao2 < pao2) return CalculatorEvaluation.ValidationError("PAO2 must be >= PaO2.", "يجب أن يكون PAO2 أكبر من أو يساوي PaO2.")
                val diff = capPao2 - pao2
                val num = diff * 0.0031
                val shuntPct = (num / (4.0 + num)) * 100.0
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(shuntPct, 1),
                        primaryUnit = "%",
                        breakdownEn = listOf("PAO2 - PaO2 = ${formatNumber(diff, 1)} mmHg -> Qs/Qt = ${formatNumber(shuntPct, 1)}%"),
                        breakdownAr = listOf("فرق الأكسجين = ${formatNumber(diff, 1)} mmHg -> التحويلة التقديرية = ${formatNumber(shuntPct, 1)}%"),
                        interpretationEn = when {
                            shuntPct > 20.0 -> "Marked intrapulmonary shunt (> 20%)."
                            shuntPct > 10.0 -> "Moderate shunt elevation (10–20%)."
                            else -> "Normal to mild physiologic shunt (< 10%)."
                        },
                        interpretationAr = when {
                            shuntPct > 20.0 -> "تحويلة رئوية مرتفعة (> 20%)."
                            shuntPct > 10.0 -> "ارتفاع متوسط في التحويلة (10–20%)."
                            else -> "ضمن الحدود الفسيولوجية أو خفيفة (< 10%)."
                        }
                    )
                )
            }

            "spo2_pao2_est" -> {
                val spo2Pct = req("spo2")
                if (errorsEn.isNotEmpty() || spo2Pct == null) return err()
                val s = (spo2Pct / 100.0).coerceIn(0.05, 0.995)
                // Standard Severinghaus inversion approximation via Hill-Severinghaus cubic solution
                // Simplified validated Hill form at P50=26.6, n=2.7 matches 90% -> ~60 mmHg, 75% -> ~40 mmHg
                val estPao2 = 26.6 * (s / (1.0 - s)).pow(1.0 / 2.7)
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(estPao2, 1),
                        primaryUnit = "mmHg",
                        secondaryValueFormatted = formatNumber(estPao2 * 0.133322, 1),
                        secondaryUnit = "kPa",
                        breakdownEn = listOf("SpO2 ${formatNumber(spo2Pct, 1)}% -> Estimated PaO2 ≈ ${formatNumber(estPao2, 1)} mmHg"),
                        breakdownAr = listOf("SpO2 ${formatNumber(spo2Pct, 1)}% -> PaO2 التقديري ≈ ${formatNumber(estPao2, 1)} mmHg"),
                        interpretationEn = "Approximate oxygen-hemoglobin dissociation curve lookup (assumes pH 7.40, 37°C).",
                        interpretationAr = "تقدير سريع بناءً على منحنى تفكك الأكسجين القياسي (pH 7.40، حرارة 37°C)."
                    )
                )
            }

            "p50_affinity" -> {
                val po2 = req("po2")
                val so2 = req("so2")
                if (errorsEn.isNotEmpty() || po2 == null || so2 == null) return err()
                val p50 = po2 * ((100.0 - so2) / so2).pow(1.0 / 2.7)
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(p50, 1),
                        primaryUnit = "mmHg",
                        breakdownEn = listOf("P50 = ${formatNumber(po2, 1)} × ((100 - ${formatNumber(so2, 1)}) / ${formatNumber(so2, 1)})^(1/2.7) = ${formatNumber(p50, 1)} mmHg"),
                        breakdownAr = listOf("P50 = ${formatNumber(p50, 1)} mmHg (الطبيعي 26.6 mmHg)"),
                        interpretationEn = when {
                            p50 > 28.5 -> "Rightward shift (decreased O2 affinity — acidosis, fever, hypercapnia, ↑2,3-DPG)."
                            p50 < 24.5 -> "Leftward shift (increased O2 affinity — alkalosis, hypothermia, hypocapnia, ↓2,3-DPG)."
                            else -> "Normal hemoglobin-oxygen affinity (normal ~26.6 mmHg)."
                        },
                        interpretationAr = when {
                            p50 > 28.5 -> "انزياح لليمين (انخفاض الألفة وسهولة تحرر الأكسجين للأنسجة — حماض/حمى)."
                            p50 < 24.5 -> "انزياح لليسار (زيادة الألفة وصعوبة تحرر الأكسجين — قلاء/انخفاض حرارة)."
                            else -> "ألفة طبيعية للخضاب مع الأكسجين (~26.6 mmHg)."
                        }
                    )
                )
            }

            "vd_vt" -> {
                val paco2 = req("paco2")
                val petco2 = req("petco2")
                if (errorsEn.isNotEmpty() || paco2 == null || petco2 == null) return err()
                if (petco2 > paco2) return CalculatorEvaluation.ValidationError("PetCO2 normally cannot exceed PaCO2.", "غالباً لا يتجاوز PetCO2 قيمة PaCO2 الشريانية.")
                val vdvtf = (paco2 - petco2) / paco2
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(vdvtf, 2),
                        primaryUnit = "Fraction",
                        secondaryValueFormatted = formatNumber(vdvtf * 100.0, 1),
                        secondaryUnit = "%",
                        breakdownEn = listOf("Vd/Vt = (${formatNumber(paco2, 1)} - ${formatNumber(petco2, 1)}) / ${formatNumber(paco2, 1)} = ${formatNumber(vdvtf, 2)}"),
                        breakdownAr = listOf("Vd/Vt = (${formatNumber(paco2, 1)} - ${formatNumber(petco2, 1)}) ÷ ${formatNumber(paco2, 1)} = ${formatNumber(vdvtf, 2)}"),
                        interpretationEn = if (vdvtf > 0.40) "Elevated dead space ventilation (> 0.40): consider PE, low cardiac output, or alveolar overdistension." else "Normal dead space fraction (0.20–0.40).",
                        interpretationAr = if (vdvtf > 0.40) "ارتفاع نسبة الحيز الميت (> 0.40): قد يعكس انصماماً رئوياً أو فرط انتفاخ سنخي." else "نسبة حيز ميت طبيعية (0.20–0.40)."
                    )
                )
            }

            "desired_ve" -> {
                val curVe = req("current_ve")
                val curPaco2 = req("current_paco2")
                val desPaco2 = req("desired_paco2")
                if (errorsEn.isNotEmpty() || curVe == null || curPaco2 == null || desPaco2 == null) return err()
                val newVe = (curVe * curPaco2) / desPaco2
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(newVe, 2),
                        primaryUnit = "L/min",
                        breakdownEn = listOf("Desired VE = (${formatNumber(curVe, 2)} × ${formatNumber(curPaco2, 1)}) / ${formatNumber(desPaco2, 1)} = ${formatNumber(newVe, 2)} L/min"),
                        breakdownAr = listOf("VE المطلوبة = ${formatNumber(newVe, 2)} لتر/د"),
                        interpretationEn = "Arithmetic proportionality estimate assuming constant VD/Vt and VCO2.",
                        interpretationAr = "تقدير حسابي بافتراض ثبات الحيز الميت وإنتاج CO2."
                    )
                )
            }

            "desired_vt" -> {
                val curVt = req("current_vt")
                val curPaco2 = req("current_paco2")
                val desPaco2 = req("desired_paco2")
                if (errorsEn.isNotEmpty() || curVt == null || curPaco2 == null || desPaco2 == null) return err()
                val newVt = (curVt * curPaco2) / desPaco2
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(newVt, 0),
                        primaryUnit = "mL",
                        breakdownEn = listOf("Desired Vt = (${formatNumber(curVt, 0)} × ${formatNumber(curPaco2, 1)}) / ${formatNumber(desPaco2, 1)} = ${formatNumber(newVt, 0)} mL"),
                        breakdownAr = listOf("الحجم الجاري المطلوب = ${formatNumber(newVt, 0)} مل"),
                        interpretationEn = "Always verify resulting Vt remains within 4–8 mL/kg PBW and Pplat ≤ 30 cmH2O.",
                        interpretationAr = "تأكد من بقاء الحجم ضمن 4–8 مل/كغ PBW وضغط الهضبة ≤ 30 cmH2O."
                    )
                )
            }

            "acute_resp_comp" -> {
                val paco2 = req("paco2")
                if (errorsEn.isNotEmpty() || paco2 == null) return err()
                val expHco3 = 24.0 + ((paco2 - 40.0) / 10.0) * 1.0
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(expHco3, 1),
                        primaryUnit = "mEq/L",
                        breakdownEn = listOf("Expected HCO3 = 24 + ((${formatNumber(paco2, 1)} - 40)/10 × 1) = ${formatNumber(expHco3, 1)} mEq/L"),
                        breakdownAr = listOf("HCO3 المتوقع في الحماض الحاد = ${formatNumber(expHco3, 1)} mEq/L"),
                        interpretationEn = "Acute buffering shifts HCO3 by ~1 mEq/L per 10 mmHg PaCO2 change (±2 mEq/L).",
                        interpretationAr = "يرتفع HCO3 بنحو 1 mEq/L لكل ارتفاع 10 mmHg بـ PaCO2 حاداً (±2)."
                    )
                )
            }

            "chronic_resp_comp" -> {
                val paco2 = req("paco2")
                if (errorsEn.isNotEmpty() || paco2 == null) return err()
                val expHco3 = 24.0 + ((paco2 - 40.0) / 10.0) * 3.5
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(expHco3, 1),
                        primaryUnit = "mEq/L",
                        breakdownEn = listOf("Expected HCO3 = 24 + ((${formatNumber(paco2, 1)} - 40)/10 × 3.5) = ${formatNumber(expHco3, 1)} mEq/L"),
                        breakdownAr = listOf("HCO3 المتوقع في الحماض المزمن = ${formatNumber(expHco3, 1)} mEq/L"),
                        interpretationEn = "Chronic renal adaptation shifts HCO3 by ~3.5 mEq/L per 10 mmHg PaCO2 change.",
                        interpretationAr = "التعويض الكلوي المزمن يرفع HCO3 بنحو 3.5 mEq/L لكل 10 mmHg في PaCO2."
                    )
                )
            }

            "abg_temp_corr" -> {
                val ph37 = req("ph_37")
                val paco237 = req("paco2_37")
                val tempC = req("temp_c")
                if (errorsEn.isNotEmpty() || ph37 == null || paco237 == null || tempC == null) return err()
                val phCorr = ph37 + 0.015 * (37.0 - tempC)
                val paco2Corr = paco237 * 10.0.pow(0.019 * (tempC - 37.0))
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(phCorr, 3),
                        primaryUnit = "pH (at ${formatNumber(tempC, 1)}°C)",
                        secondaryValueFormatted = formatNumber(paco2Corr, 1),
                        secondaryUnit = "mmHg PaCO2",
                        breakdownEn = listOf(
                            "Rosenthal pH = ${formatNumber(ph37, 3)} + 0.015 × (37 - ${formatNumber(tempC, 1)}) = ${formatNumber(phCorr, 3)}",
                            "Temp-corrected PaCO2 = ${formatNumber(paco2Corr, 1)} mmHg"
                        ),
                        breakdownAr = listOf(
                            "pH المصحح = ${formatNumber(phCorr, 3)}",
                            "PaCO2 المصحح = ${formatNumber(paco2Corr, 1)} mmHg"
                        ),
                        interpretationEn = "Hypothermia raises true blood pH and lowers PaCO2; hyperthermia shifts in the opposite direction.",
                        interpretationAr = "انخفاض الحرارة يرفع الـ pH الحقيقي ويخفض PaCO2 الفعلي، والعكس في الحمى."
                    )
                )
            }

            "cav_o2" -> {
                val cao2 = req("cao2")
                val cvo2 = req("cvo2")
                if (errorsEn.isNotEmpty() || cao2 == null || cvo2 == null) return err()
                if (cao2 < cvo2) return CalculatorEvaluation.ValidationError("CaO2 must be >= CvO2.", "يجب أن يكون CaO2 أكبر من أو يساوي CvO2.")
                val diff = cao2 - cvo2
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(diff, 2),
                        primaryUnit = "vol% (mL/dL)",
                        breakdownEn = listOf("C(a-v)O2 = ${formatNumber(cao2, 2)} - ${formatNumber(cvo2, 2)} = ${formatNumber(diff, 2)} vol%"),
                        breakdownAr = listOf("C(a-v)O2 = ${formatNumber(diff, 2)} vol%"),
                        interpretationEn = when {
                            diff > 5.5 -> "Widened A-V O2 difference (> 5.5 vol%): increased tissue extraction / low cardiac output."
                            diff < 3.5 -> "Narrowed A-V O2 difference (< 3.5 vol%): hyperdynamic flow or impaired cellular extraction (sepsis)."
                            else -> "Normal arteriovenous O2 difference (3.5–5.5 vol%)."
                        },
                        interpretationAr = when {
                            diff > 5.5 -> "اتساع الفرق الشرياني الوريدي (> 5.5): يشير لانخفاض النتاج القلبي وزيادة استخلاص الأنسجة."
                            diff < 3.5 -> "ضيق الفرق (< 3.5): فرط ديناميكية أو ضعف استخلاص خلوي كما في الإنتان."
                            else -> "فرق شرياني وريدي طبيعي (3.5–5.5 vol%)."
                        }
                    )
                )
            }

            "do2_total" -> {
                val co = req("co")
                val cao2 = req("cao2")
                if (errorsEn.isNotEmpty() || co == null || cao2 == null) return err()
                val do2 = co * cao2 * 10.0
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(do2, 1),
                        primaryUnit = "mL/min",
                        breakdownEn = listOf("DO2 = ${formatNumber(co, 2)} × ${formatNumber(cao2, 2)} × 10 = ${formatNumber(do2, 1)} mL/min"),
                        breakdownAr = listOf("DO2 = ${formatNumber(do2, 1)} mL/min (الطبيعي 900–1100)"),
                        interpretationEn = if (do2 < 800.0) "Reduced systemic oxygen delivery (< 800 mL/min)." else "Normal resting oxygen delivery (900–1100 mL/min).",
                        interpretationAr = if (do2 < 800.0) "انخفاض إيصال الأكسجين الإجمالي للأنسجة." else "إيصال أكسجين طبيعي (900–1100 mL/min)."
                    )
                )
            }

            "do2_index" -> {
                val ci = req("ci")
                val cao2 = req("cao2")
                if (errorsEn.isNotEmpty() || ci == null || cao2 == null) return err()
                val do2i = ci * cao2 * 10.0
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(do2i, 1),
                        primaryUnit = "mL/min/m²",
                        breakdownEn = listOf("DO2I = ${formatNumber(ci, 2)} × ${formatNumber(cao2, 2)} × 10 = ${formatNumber(do2i, 1)} mL/min/m²"),
                        breakdownAr = listOf("DO2I = ${formatNumber(do2i, 1)} mL/min/m²"),
                        interpretationEn = if (do2i < 450.0) "Subnormal DO2I (< 450 mL/min/m²)." else "Adequate indexed oxygen delivery (normal 500–650 mL/min/m²).",
                        interpretationAr = if (do2i < 450.0) "انخفاض مؤشر إيصال الأكسجين المرجعي." else "ضمن المدى الطبيعي (500–650 mL/min/m²)."
                    )
                )
            }

            "vo2_index" -> {
                val ci = req("ci")
                val cav = req("cav_o2")
                if (errorsEn.isNotEmpty() || ci == null || cav == null) return err()
                val vo2i = ci * cav * 10.0
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(vo2i, 1),
                        primaryUnit = "mL/min/m²",
                        breakdownEn = listOf("VO2I = ${formatNumber(ci, 2)} × ${formatNumber(cav, 2)} × 10 = ${formatNumber(vo2i, 1)} mL/min/m²"),
                        breakdownAr = listOf("VO2I = ${formatNumber(vo2i, 1)} mL/min/m²"),
                        interpretationEn = "Normal resting indexed oxygen consumption is 110–160 mL/min/m².",
                        interpretationAr = "المدى الطبيعي لاستهلاك الأكسجين المصحح 110–160 mL/min/m²."
                    )
                )
            }

            "fick_co" -> {
                val vo2 = req("vo2")
                val cao2 = req("cao2")
                val cvo2 = req("cvo2")
                if (errorsEn.isNotEmpty() || vo2 == null || cao2 == null || cvo2 == null) return err()
                if (cao2 <= cvo2) return CalculatorEvaluation.ValidationError("CaO2 must exceed CvO2.", "يجب أن يكون CaO2 أكبر من CvO2.")
                val co = vo2 / ((cao2 - cvo2) * 10.0)
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(co, 2),
                        primaryUnit = "L/min",
                        breakdownEn = listOf("CO = ${formatNumber(vo2, 0)} / [(${formatNumber(cao2, 1)} - ${formatNumber(cvo2, 1)}) × 10] = ${formatNumber(co, 2)} L/min"),
                        breakdownAr = listOf("النتاج القلبي CO = ${formatNumber(co, 2)} L/min"),
                        interpretationEn = when {
                            co < 4.0 -> "Low cardiac output (< 4.0 L/min)."
                            co > 8.0 -> "High-output state (> 8.0 L/min)."
                            else -> "Normal adult cardiac output (4.0–8.0 L/min)."
                        },
                        interpretationAr = when {
                            co < 4.0 -> "انخفاض النتاج القلبي (< 4.0 L/min)."
                            co > 8.0 -> "ارتفاع النتاج القلبي (> 8.0 L/min)."
                            else -> "نتاج قلبي طبيعي (4.0–8.0 L/min)."
                        }
                    )
                )
            }

            "svr_calc" -> {
                val map = req("map")
                val cvp = req("cvp")
                val co = req("co")
                if (errorsEn.isNotEmpty() || map == null || cvp == null || co == null) return err()
                val svr = ((map - cvp) / co) * 80.0
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(svr, 0),
                        primaryUnit = "dynes·s·cm⁻⁵",
                        breakdownEn = listOf("SVR = ((${formatNumber(map, 1)} - ${formatNumber(cvp, 1)}) / ${formatNumber(co, 2)}) × 80 = ${formatNumber(svr, 0)}"),
                        breakdownAr = listOf("SVR = ${formatNumber(svr, 0)} dynes·s·cm⁻⁵ (الطبيعي 800–1200)"),
                        interpretationEn = when {
                            svr < 800.0 -> "Low SVR (< 800): vasodilatory physiology (e.g., sepsis, anaphylaxis, neurogenic)."
                            svr > 1200.0 -> "Elevated SVR (> 1200): vasoconstriction / cardiogenic or hypovolemic compensation."
                            else -> "Normal systemic vascular resistance (800–1200 dynes·s·cm⁻⁵)."
                        },
                        interpretationAr = when {
                            svr < 800.0 -> "انخفاض المقاومة الجهازية (< 800): توسع وعائي (مثل الصدمة الإنتانية)."
                            svr > 1200.0 -> "ارتفاع المقاومة الجهازية (> 1200): تقبض وعائي / حمولة لاحقة مرتفعة."
                            else -> "مقاومة وعائية جهازية طبيعية (800–1200)."
                        }
                    )
                )
            }

            "pvr_calc" -> {
                val mpap = req("mpap")
                val pcwp = req("pcwp")
                val co = req("co")
                if (errorsEn.isNotEmpty() || mpap == null || pcwp == null || co == null) return err()
                val pvr = ((mpap - pcwp) / co) * 80.0
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(pvr, 0),
                        primaryUnit = "dynes·s·cm⁻⁵",
                        secondaryValueFormatted = formatNumber(pvr / 80.0, 2),
                        secondaryUnit = "Wood units",
                        breakdownEn = listOf("PVR = ((${formatNumber(mpap, 1)} - ${formatNumber(pcwp, 1)}) / ${formatNumber(co, 2)}) × 80 = ${formatNumber(pvr, 0)} dynes·s·cm⁻⁵"),
                        breakdownAr = listOf("PVR = ${formatNumber(pvr, 0)} dynes·s·cm⁻⁵ (${formatNumber(pvr / 80.0, 2)} Wood units)"),
                        interpretationEn = if (pvr > 250.0) "Elevated PVR (> 250): increased right ventricular afterload (PE, hypoxia, pulmonary hypertension)." else "Normal pulmonary vascular resistance (100–250 dynes·s·cm⁻⁵).",
                        interpretationAr = if (pvr > 250.0) "ارتفاع المقاومة الرئوية وحمولة البطين الأيمن (> 250)." else "مقاومة وعائية رئوية طبيعية (100–250)."
                    )
                )
            }

            "stroke_vol" -> {
                val co = req("co")
                val hr = req("hr")
                if (errorsEn.isNotEmpty() || co == null || hr == null) return err()
                val sv = (co * 1000.0) / hr
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(sv, 1),
                        primaryUnit = "mL/beat",
                        breakdownEn = listOf("SV = (${formatNumber(co, 2)} × 1000) / ${formatNumber(hr, 0)} = ${formatNumber(sv, 1)} mL/beat"),
                        breakdownAr = listOf("SV = ${formatNumber(sv, 1)} mL/beat"),
                        interpretationEn = if (sv < 60.0) "Reduced stroke volume (< 60 mL/beat)." else "Normal adult stroke volume (60–100 mL/beat).",
                        interpretationAr = if (sv < 60.0) "انخفاض حجم الضربة (< 60 mL/beat)." else "حجم ضربة طبيعي (60–100 mL/beat)."
                    )
                )
            }

            "cuff_leak" -> {
                val insp = req("insp_vt")
                val exp = req("exp_vt")
                if (errorsEn.isNotEmpty() || insp == null || exp == null) return err()
                if (exp > insp) return CalculatorEvaluation.ValidationError("Deflated expiratory Vt cannot exceed inspiratory Vt.", "الحجم الزفيري لا يتجاوز الشهيقي في الوضع السلبي.")
                val leakMl = insp - exp
                val leakPct = (leakMl / insp) * 100.0
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(leakMl, 0),
                        primaryUnit = "mL",
                        secondaryValueFormatted = formatNumber(leakPct, 1),
                        secondaryUnit = "% leak",
                        breakdownEn = listOf("Leak = ${formatNumber(insp, 0)} - ${formatNumber(exp, 0)} = ${formatNumber(leakMl, 0)} mL (${formatNumber(leakPct, 1)}%)"),
                        breakdownAr = listOf("التسريب = ${formatNumber(leakMl, 0)} مل (${formatNumber(leakPct, 1)}%)"),
                        interpretationEn = if (leakMl < 110.0 && leakPct < 10.0) "Low cuff leak (< 110 mL and < 10%): elevated risk of post-extubation stridor / laryngeal edema." else "Reassuring cuff leak (> 110 mL or > 10%).",
                        interpretationAr = if (leakMl < 110.0 && leakPct < 10.0) "تسريب منخفض (< 110 مل): مؤشر لاحتمال وذمة الحنجرة والصرير بعد نزع الأنبوب." else "اختبار تسريب مطمئن."
                    )
                )
            }

            "mip_nif" -> {
                val mipRaw = req("mip_val")
                if (errorsEn.isNotEmpty() || mipRaw == null) return err()
                val mag = abs(mipRaw)
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = "-${formatNumber(mag, 0)}",
                        primaryUnit = "cmH2O",
                        breakdownEn = listOf("Measured inspiratory occlusion magnitude = -${formatNumber(mag, 0)} cmH2O"),
                        breakdownAr = listOf("القوة الشهيقية السلبية = -${formatNumber(mag, 0)} cmH2O"),
                        interpretationEn = if (mag >= 20.0) "Adequate diaphragmatic strength (stronger than -20 cmH2O) supporting weaning." else "Weak inspiratory strength (weaker than -20 cmH2O).",
                        interpretationAr = if (mag >= 20.0) "قوة الحجاب الحاجز مقبولة للفطام (أقوى من -20 cmH2O)." else "ضعف في عضلات الشهيق (أضعف من -20 cmH2O)."
                    )
                )
            }

            "mep_cough" -> {
                val mep = req("mep_val")
                if (errorsEn.isNotEmpty() || mep == null) return err()
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = "+${formatNumber(mep, 0)}",
                        primaryUnit = "cmH2O",
                        breakdownEn = listOf("Measured MEP = +${formatNumber(mep, 0)} cmH2O"),
                        breakdownAr = listOf("الضغط الزفيري الأقصى = +${formatNumber(mep, 0)} cmH2O"),
                        interpretationEn = if (mep >= 40.0) "Adequate cough strength for airway clearance (> +40 cmH2O)." else "Weak cough force (< +40 cmH2O): secretion clearance risk.",
                        interpretationAr = if (mep >= 40.0) "قوة سعال كافية لتنظيف مجرى الهواء (> +40 cmH2O)." else "ضعف قوة السعال (< +40 cmH2O)."
                    )
                )
            }

            "vital_cap_w" -> {
                val vcMl = req("vc_ml")
                val wt = req("weight_kg")
                if (errorsEn.isNotEmpty() || vcMl == null || wt == null) return err()
                val vcKg = vcMl / wt
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(vcKg, 1),
                        primaryUnit = "mL/kg",
                        breakdownEn = listOf("VC/kg = ${formatNumber(vcMl, 0)} / ${formatNumber(wt, 1)} = ${formatNumber(vcKg, 1)} mL/kg"),
                        breakdownAr = listOf("السعة الحيوية = ${formatNumber(vcKg, 1)} mL/kg"),
                        interpretationEn = if (vcKg >= 10.0) "Adequate vital capacity reserve for weaning (≥ 10–15 mL/kg)." else "Reduced vital capacity reserve (< 10 mL/kg).",
                        interpretationAr = if (vcKg >= 10.0) "سعة حيوية احتياطية مقبولة للفطام (≥ 10–15 mL/kg)." else "انخفاض السعة الحيوية الاحتياطية (< 10 mL/kg)."
                    )
                )
            }

            "p01_drive" -> {
                val p01 = req("p01_val")
                if (errorsEn.isNotEmpty() || p01 == null) return err()
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(p01, 1),
                        primaryUnit = "cmH2O",
                        breakdownEn = listOf("Measured P0.1 = ${formatNumber(p01, 1)} cmH2O"),
                        breakdownAr = listOf("ضغط الإطباق P0.1 = ${formatNumber(p01, 1)} cmH2O"),
                        interpretationEn = when {
                            p01 > 3.5 -> "Excessive central respiratory drive (> 3.5 cmH2O): high work of breathing / weaning risk."
                            p01 < 0.5 -> "Low respiratory drive (< 0.5 cmH2O): possible over-assistance or oversedation."
                            else -> "Normal central respiratory drive (0.5–3.5 cmH2O)."
                        },
                        interpretationAr = when {
                            p01 > 3.5 -> "فرط الدافع التنفسي المركزي (> 3.5 cmH2O): جهد عضلي عالٍ وخطر فشل الفطام."
                            p01 < 0.5 -> "انخفاض الدافع العصبي التنفسي (< 0.5 cmH2O)."
                            else -> "دافع تنفسي مركزي متوازن (0.5–3.5 cmH2O)."
                        }
                    )
                )
            }

            "crop_score" -> {
                val cstat = req("cstat")
                val mipMag = req("mip_mag")
                val pao2 = req("pao2")
                val capPao2 = req("cap_pao2")
                val rr = req("rr")
                if (errorsEn.isNotEmpty() || cstat == null || mipMag == null || pao2 == null || capPao2 == null || rr == null) return err()
                val crop = ((cstat * abs(mipMag)) * (pao2 / capPao2)) / rr
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(crop, 1),
                        primaryUnit = "Score",
                        breakdownEn = listOf("CROP = ((${formatNumber(cstat, 1)} × ${formatNumber(abs(mipMag), 0)}) × (${formatNumber(pao2, 1)} / ${formatNumber(capPao2, 1)})) / ${formatNumber(rr, 0)} = ${formatNumber(crop, 1)}"),
                        breakdownAr = listOf("مؤشر CROP = ${formatNumber(crop, 1)} (النجاح > 13)"),
                        interpretationEn = if (crop > 13.0) "Favorable composite weaning index (> 13)." else "Unfavorable composite weaning index (≤ 13).",
                        interpretationAr = if (crop > 13.0) "مؤشر CROP داعم لنجاح الفطام (> 13)." else "مؤشر CROP منخفض (≤ 13)."
                    )
                )
            }

            "burns_wean" -> {
                val met = req("met_items")
                if (errorsEn.isNotEmpty() || met == null) return err()
                val pct = (met / 26.0) * 100.0
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(pct, 1),
                        primaryUnit = "%",
                        secondaryValueFormatted = "${formatNumber(met, 0)} / 26",
                        secondaryUnit = "criteria",
                        breakdownEn = listOf("BWAP = (${formatNumber(met, 0)} / 26) × 100 = ${formatNumber(pct, 1)}%"),
                        breakdownAr = listOf("BWAP = ${formatNumber(pct, 1)}% (${formatNumber(met, 0)} من 26 معياراً)"),
                        interpretationEn = if (pct > 50.0) "Favorable systemic readiness for weaning (> 50%)." else "Address unmet systemic/respiratory factors (≤ 50%).",
                        interpretationAr = if (pct > 50.0) "جاهزية شاملة مشجعة للفطام (> 50%)." else "توجد عوائق جهازية أو تنفسية تحتاج مراجعة (≤ 50%)."
                    )
                )
            }

            "ett_depth_ad" -> {
                val idMm = req("ett_id")
                if (errorsEn.isNotEmpty() || idMm == null) return err()
                val depth = idMm * 3.0
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(depth, 1),
                        primaryUnit = "cm",
                        breakdownEn = listOf("Estimated Lip Depth = ${formatNumber(idMm, 1)} mm × 3 = ${formatNumber(depth, 1)} cm"),
                        breakdownAr = listOf("العمق التقديري عند الشفاه = ${formatNumber(depth, 1)} سم"),
                        interpretationEn = "Verify equal bilateral breath sounds and CXR tip 3–5 cm above carina.",
                        interpretationAr = "تحقق من تساوي الأصوات التنفسية بالجانبين وصورة الصدر."
                    )
                )
            }

            "fev1_fvc" -> {
                val fev1 = req("fev1")
                val fvc = req("fvc")
                if (errorsEn.isNotEmpty() || fev1 == null || fvc == null) return err()
                if (fev1 > fvc * 1.15) return CalculatorEvaluation.ValidationError("FEV1 cannot significantly exceed FVC.", "لا يمكن أن يتجاوز FEV1 قيمة FVC.")
                val pct = (fev1 / fvc) * 100.0
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(pct, 1),
                        primaryUnit = "%",
                        breakdownEn = listOf("FEV1/FVC = (${formatNumber(fev1, 2)} / ${formatNumber(fvc, 2)}) × 100 = ${formatNumber(pct, 1)}%"),
                        breakdownAr = listOf("نسبة تيفنو = ${formatNumber(pct, 1)}%"),
                        interpretationEn = if (pct < 70.0) "Obstructive ventilatory defect (< 70% fixed ratio; confirm vs LLN)." else "No fixed obstructive ratio (< 70%); evaluate FVC/TLC if restrictive pattern suspected.",
                        interpretationAr = if (pct < 70.0) "نمط انسدادي في مجرى الهواء (< 70%)." else "لا يوجد انسداد حسب النسبة الثابتة (< 70%)."
                    )
                )
            }

            "bd_reversibility" -> {
                val pre = req("pre_l")
                val post = req("post_l")
                if (errorsEn.isNotEmpty() || pre == null || post == null) return err()
                val pct = ((post - pre) / pre) * 100.0
                val diffMl = (post - pre) * 1000.0
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(pct, 1),
                        primaryUnit = "% change",
                        secondaryValueFormatted = formatNumber(diffMl, 0),
                        secondaryUnit = "mL change",
                        breakdownEn = listOf("Change = (${formatNumber(post, 2)} - ${formatNumber(pre, 2)}) / ${formatNumber(pre, 2)} = ${formatNumber(pct, 1)}% (${formatNumber(diffMl, 0)} mL)"),
                        breakdownAr = listOf("التغير = ${formatNumber(pct, 1)}% (${formatNumber(diffMl, 0)} مل)"),
                        interpretationEn = if (pct >= 12.0 && diffMl >= 200.0) "Significant positive bronchodilator response (≥ 12% and ≥ 200 mL)." else "Does not meet classic ≥ 12% and ≥ 200 mL threshold.",
                        interpretationAr = if (pct >= 12.0 && diffMl >= 200.0) "استجابة إيجابية واضحة للموسع القصبي (≥ 12% و ≥ 200 مل)." else "لم تستوفِ معيار الاستجابة الكلاسيكي (≥ 12% و ≥ 200 مل)."
                    )
                )
            }

            "rv_tlc_ratio" -> {
                val rv = req("rv_l")
                val tlc = req("tlc_l")
                if (errorsEn.isNotEmpty() || rv == null || tlc == null) return err()
                if (rv >= tlc) return CalculatorEvaluation.ValidationError("RV must be less than TLC.", "يجب أن يكون الحجم المتبقي RV أقل من TLC.")
                val pct = (rv / tlc) * 100.0
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(pct, 1),
                        primaryUnit = "%",
                        breakdownEn = listOf("RV/TLC = (${formatNumber(rv, 2)} / ${formatNumber(tlc, 2)}) × 100 = ${formatNumber(pct, 1)}%"),
                        breakdownAr = listOf("RV/TLC = ${formatNumber(pct, 1)}% (الطبيعي 20–35%)"),
                        interpretationEn = if (pct > 35.0) "Elevated RV/TLC (> 35%): consistent with pulmonary air trapping / hyperinflation." else "Normal RV/TLC ratio (20–35%).",
                        interpretationAr = if (pct > 35.0) "ارتفاع نسبة احتباس الهواء / النفاخ الرئوي (> 35%)." else "نسبة طبيعية (20–35%)."
                    )
                )
            }

            "dlco_corr" -> {
                val dlco = req("dlco")
                val hb = req("hb")
                if (errorsEn.isNotEmpty() || dlco == null || hb == null) return err()
                val corr = dlco * ((10.22 + hb) / (1.7 * hb))
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(corr, 1),
                        primaryUnit = "mL/min/mmHg",
                        breakdownEn = listOf("DLCO_corr = ${formatNumber(dlco, 1)} × [(10.22 + ${formatNumber(hb, 1)}) / (1.7 × ${formatNumber(hb, 1)})] = ${formatNumber(corr, 1)}"),
                        breakdownAr = listOf("DLCO المصحح بالخضاب = ${formatNumber(corr, 1)} mL/min/mmHg"),
                        interpretationEn = "Hemoglobin-adjusted diffusing capacity using standard Cotes equation.",
                        interpretationAr = "تم عزل تأثير الهيموغلوبين عن سعة الانتشار الحقيقية للغشاء السنخي الشعيري."
                    )
                )
            }

            "peds_ett_depth" -> {
                val age = req("age")
                if (errorsEn.isNotEmpty() || age == null) return err()
                val depth = (age / 2.0) + 12.0
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(depth, 1),
                        primaryUnit = "cm",
                        breakdownEn = listOf("Oral Depth = (${formatNumber(age, 1)} / 2) + 12 = ${formatNumber(depth, 1)} cm"),
                        breakdownAr = listOf("العمق الفموي التقديري = ${formatNumber(depth, 1)} سم"),
                        interpretationEn = "Approximate oral ETT depth at teeth/lips for pediatric patients.",
                        interpretationAr = "تقدير عمق الأنبوب عند الشفاه لمنع التنبيب الأحادي."
                    )
                )
            }

            "neo_ett_depth" -> {
                val wt = req("weight_kg")
                if (errorsEn.isNotEmpty() || wt == null) return err()
                val depth = wt + 6.0
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(depth, 1),
                        primaryUnit = "cm",
                        breakdownEn = listOf("NRP Oral Depth = ${formatNumber(wt, 2)} + 6 = ${formatNumber(depth, 1)} cm"),
                        breakdownAr = listOf("العمق التقديري (NRP) = ${formatNumber(depth, 1)} سم عند الشفاه"),
                        interpretationEn = "Weight + 6 cm NRP rule; confirm bilateral air entry and chest radiograph.",
                        interpretationAr = "قاعدة NRP القياسية (الوزن + 6 سم)؛ تأكد بالمعاينة السريرية وصورة الصدر."
                    )
                )
            }

            "neo_vt_safe" -> {
                val wt = req("weight_kg")
                if (errorsEn.isNotEmpty() || wt == null) return err()
                val minVt = wt * 4.0
                val maxVt = wt * 6.0
                val midVt = wt * 5.0
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = "${formatNumber(minVt, 1)}–${formatNumber(maxVt, 1)}",
                        primaryUnit = "mL",
                        secondaryValueFormatted = formatNumber(midVt, 1),
                        secondaryUnit = "mL (5 mL/kg midpoint)",
                        breakdownEn = listOf("4–6 mL/kg × ${formatNumber(wt, 2)} kg = ${formatNumber(minVt, 1)}–${formatNumber(maxVt, 1)} mL"),
                        breakdownAr = listOf("النطاق الآمن 4–6 مل/كغ = ${formatNumber(minVt, 1)} إلى ${formatNumber(maxVt, 1)} مل"),
                        interpretationEn = "Lung-protective neonatal tidal volume arithmetic reference span.",
                        interpretationAr = "النطاق الحسابي المرجعي لحماية رئة الوليد من الرضح الحجمي وBPD."
                    )
                )
            }

            "apgar_newborn" -> {
                val a = req("appearance")
                val p = req("pulse")
                val g = req("grimace")
                val act = req("activity")
                val r = req("respiration")
                if (errorsEn.isNotEmpty() || a == null || p == null || g == null || act == null || r == null) return err()
                val total = (a + p + g + act + r).toInt()
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = total.toString(),
                        primaryUnit = "/ 10",
                        breakdownEn = listOf("A(${a.toInt()}) + P(${p.toInt()}) + G(${g.toInt()}) + A(${act.toInt()}) + R(${r.toInt()}) = $total / 10"),
                        breakdownAr = listOf("المجموع = $total / 10"),
                        interpretationEn = when {
                            total >= 7 -> "Reassuring newborn transition (7–10)."
                            total >= 4 -> "Moderately depressed (4–6): close respiratory support assessment."
                            else -> "Severely depressed (0–3): immediate neonatal resuscitation priority."
                        },
                        interpretationAr = when {
                            total >= 7 -> "علامة مطمئنة (7–10 نقاط)."
                            total >= 4 -> "تثبيط متوسط (4–6): يحتاج تقييماً ودعماً تنفسياً دقيقاً."
                            else -> "حالة حرجة (0–3): أولوية فورية للإنعاش القلبي التنفسي للوليد."
                        }
                    )
                )
            }

            "silverman_index" -> {
                val uc = req("upper_chest")
                val lc = req("lower_chest")
                val xi = req("xiphoid")
                val fl = req("flaring")
                val gr = req("grunting")
                if (errorsEn.isNotEmpty() || uc == null || lc == null || xi == null || fl == null || gr == null) return err()
                val total = (uc + lc + xi + fl + gr).toInt()
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = total.toString(),
                        primaryUnit = "/ 10",
                        breakdownEn = listOf("Upper(${uc.toInt()}) + Lower(${lc.toInt()}) + Xiphoid(${xi.toInt()}) + Flaring(${fl.toInt()}) + Grunting(${gr.toInt()}) = $total / 10"),
                        breakdownAr = listOf("مجموع سيلفرمان = $total / 10"),
                        interpretationEn = when {
                            total == 0 -> "No clinical respiratory distress (0)."
                            total <= 3 -> "Mild respiratory distress (1–3)."
                            total <= 6 -> "Moderate respiratory distress (4–6)."
                            else -> "Severe neonatal respiratory distress (≥ 7)."
                        },
                        interpretationAr = when {
                            total == 0 -> "لا توجد ضائقة تنفسية (0)."
                            total <= 3 -> "ضائقة تنفسية خفيفة (1–3)."
                            total <= 6 -> "ضائقة تنفسية متوسطة (4–6)."
                            else -> "ضائقة تنفسية شديدة (≥ 7)."
                        }
                    )
                )
            }

            "hfov_dco2" -> {
                val hz = req("freq_hz")
                val vt = req("vt_hf_ml")
                if (errorsEn.isNotEmpty() || hz == null || vt == null) return err()
                val dco2 = hz * vt * vt
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(dco2, 1),
                        primaryUnit = "mL²/s",
                        breakdownEn = listOf("DCO2 = ${formatNumber(hz, 1)} Hz × (${formatNumber(vt, 1)} mL)² = ${formatNumber(dco2, 1)} mL²/s"),
                        breakdownAr = listOf("DCO2 = ${formatNumber(dco2, 1)} mL²/s"),
                        interpretationEn = "Higher DCO2 accelerates CO2 clearance; amplitude (Vt²) dominates the squared term.",
                        interpretationAr = "ارتفاع معامل DCO2 يزيد طرح CO2؛ تغير سعة التذبذب (Vt²) له التأثير الأكبر."
                    )
                )
            }

            "liquid_o2_dur" -> {
                val lbs = req("weight_lbs")
                val flow = req("flow")
                if (errorsEn.isNotEmpty() || lbs == null || flow == null) return err()
                val mins = (lbs * 344.0) / flow
                val hrs = mins / 60.0
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(mins, 0),
                        primaryUnit = "minutes",
                        secondaryValueFormatted = formatNumber(hrs, 1),
                        secondaryUnit = "hours",
                        breakdownEn = listOf("Duration = (${formatNumber(lbs, 1)} lbs × 344) / ${formatNumber(flow, 1)} = ${formatNumber(mins, 0)} min (${formatNumber(hrs, 1)} h)"),
                        breakdownAr = listOf("المدة = ${formatNumber(mins, 0)} دقيقة (${formatNumber(hrs, 1)} ساعة)"),
                        interpretationEn = "Estimated home/portable liquid oxygen supply duration.",
                        interpretationAr = "المدة التقديرية لبقاء الأكسجين السائل قبل إعادة التعبئة."
                    )
                )
            }

            "total_flow_vent" -> {
                val o2Flow = req("o2_flow")
                val airParts = req("air_parts")
                if (errorsEn.isNotEmpty() || o2Flow == null || airParts == null) return err()
                val totalFlow = o2Flow * (airParts + 1.0)
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(totalFlow, 1),
                        primaryUnit = "L/min",
                        breakdownEn = listOf("Total Flow = ${formatNumber(o2Flow, 1)} × (${formatNumber(airParts, 2)} + 1) = ${formatNumber(totalFlow, 1)} L/min"),
                        breakdownAr = listOf("التدفق الإجمالي = ${formatNumber(totalFlow, 1)} لتر/د"),
                        interpretationEn = if (totalFlow < 30.0) "Low total flow (< 30 L/min): may fall short of high inspiratory demand." else "High-flow delivery (≥ 30 L/min) suitable for stable FiO2.",
                        interpretationAr = if (totalFlow < 30.0) "تدفق إجمالي منخفض نسبياً (< 30 لتر/د) عند ارتفاع جهد الشهيق." else "تدفق عالٍ (≥ 30 لتر/د) يثبّت نسبة FiO2."
                    )
                )
            }

            "heliox_factor" -> {
                val indFlow = req("indicated_flow")
                val factor = req("mix")
                if (errorsEn.isNotEmpty() || indFlow == null || factor == null) return err()
                val actualFlow = indFlow * factor
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(actualFlow, 1),
                        primaryUnit = "L/min",
                        breakdownEn = listOf("Actual Heliox Flow = ${formatNumber(indFlow, 1)} × ${formatNumber(factor, 1)} = ${formatNumber(actualFlow, 1)} L/min"),
                        breakdownAr = listOf("التدفق الفعلي للهيليوكس = ${formatNumber(actualFlow, 1)} لتر/د"),
                        interpretationEn = "Oxygen-calibrated Thorpe flowmeters under-read actual Heliox flow by the density factor.",
                        interpretationAr = "عدادات الأكسجين تقرأ تدفقاً أقل من الفعلي عند تمرير الهيليوكس لذا يضرب بالمعامل."
                    )
                )
            }

            "humidity_deficit" -> {
                val ah = req("actual_ah")
                if (errorsEn.isNotEmpty() || ah == null) return err()
                val defVal = (43.8 - ah).coerceAtLeast(0.0)
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(defVal, 1),
                        primaryUnit = "mg H2O/L",
                        breakdownEn = listOf("Deficit = 43.8 mg/L (BTPS 37°C) - ${formatNumber(ah, 1)} = ${formatNumber(defVal, 1)} mg/L"),
                        breakdownAr = listOf("عجز الرطوبة = ${formatNumber(defVal, 1)} mg H2O/L"),
                        interpretationEn = if (ah < 30.0) "Significant humidity deficit when bypassing upper airway (< 30 mg/L)." else "Adequate absolute humidity (≥ 30 mg/L).",
                        interpretationAr = if (ah < 30.0) "عجز ترطيب عالٍ يرفع خطر جفاف المفرزات وانسداد الأنبوب." else "رطوبة مطلقة كافية لحماية المخاطية (≥ 30 mg/L)."
                    )
                )
            }

            "boyles_law" -> {
                val p1 = req("p1")
                val v1 = req("v1")
                val p2 = req("p2")
                if (errorsEn.isNotEmpty() || p1 == null || v1 == null || p2 == null) return err()
                val v2 = (p1 * v1) / p2
                val pctChange = ((v2 - v1) / v1) * 100.0
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(v2, 1),
                        primaryUnit = "mL",
                        secondaryValueFormatted = "${if (pctChange >= 0) "+" else ""}${formatNumber(pctChange, 1)}%",
                        secondaryUnit = "volume change",
                        breakdownEn = listOf("V2 = (${formatNumber(p1, 1)} × ${formatNumber(v1, 1)}) / ${formatNumber(p2, 1)} = ${formatNumber(v2, 1)} mL"),
                        breakdownAr = listOf("الحجم الجديد V2 = ${formatNumber(v2, 1)} مل (${formatNumber(pctChange, 1)}%)"),
                        interpretationEn = "Pressure and gas volume vary inversely at constant temperature.",
                        interpretationAr = "يتناسب الحجم عكسياً مع الضغط (انخفاض الضغط الجوي بالمرتفعات يمدد الغاز)."
                    )
                )
            }

            "charles_law" -> {
                val v1 = req("v1")
                val t1c = req("t1_c")
                val t2c = req("t2_c")
                if (errorsEn.isNotEmpty() || v1 == null || t1c == null || t2c == null) return err()
                val t1k = t1c + 273.15
                val t2k = t2c + 273.15
                if (t1k <= 0.0 || t2k <= 0.0) return CalculatorEvaluation.ValidationError("Kelvin temperature must be > 0.", "يجب أن تتجاوز الحرارة الصفر المطلق.")
                val v2 = v1 * (t2k / t1k)
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = formatNumber(v2, 1),
                        primaryUnit = "mL",
                        breakdownEn = listOf("V2 = ${formatNumber(v1, 1)} × (${formatNumber(t2k, 2)} K / ${formatNumber(t1k, 2)} K) = ${formatNumber(v2, 1)} mL"),
                        breakdownAr = listOf("الحجم بعد التغير الحراري V2 = ${formatNumber(v2, 1)} مل"),
                        interpretationEn = "Gas expands linearly with absolute Kelvin temperature.",
                        interpretationAr = "يتمدد الغاز طردياً مع الحرارة المطلقة بالكلفن عند تسخينه لحرارة الجسم."
                    )
                )
            }

            "poiseuille_law" -> {
                val r1 = req("r1")
                val r2 = req("r2")
                if (errorsEn.isNotEmpty() || r1 == null || r2 == null) return err()
                val ratio = (r1 / r2).pow(4.0)
                CalculatorEvaluation.Success(
                    CalculatorResult(
                        primaryValueFormatted = "${formatDecimalTrimmed(ratio, 2, 1)}×",
                        primaryUnit = "Resistance Ratio",
                        breakdownEn = listOf("Ratio = (${formatNumber(r1, 2)} / ${formatNumber(r2, 2)})⁴ = ${formatDecimalTrimmed(ratio, 2, 1)}×"),
                        breakdownAr = listOf("نسبة تغير المقاومة = ${formatDecimalTrimmed(ratio, 2, 1)} ضعفاً"),
                        interpretationEn = "Halving airway radius elevates laminar resistance 16-fold.",
                        interpretationAr = "أي تضيق طفيف في قطر المجرى أو الأنبوب يضاعف المقاومة أسّياً (أس 4)."
                    )
                )
            }

            else -> null
        }
    }
}
