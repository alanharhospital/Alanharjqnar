# Al-Anhar Clinical Medical Calculators Specification (Gates B & C)

Baseline before Gate B: **40 calculators** (`#1..#26` original verified calculators + `#27..#28` reused compliance cards + `#29..#40` Batch R1 calculators).
Do NOT modify the original 26 calculators (`#1..#26`).

---

## Mandatory Rules (Apply to Every New Calculator)
1. **Pure Arithmetic Relations**: Set `isPureArithmeticRelation = true`. Default result label: `"Calculated value (arithmetic relation)"` / `"القيمة المحسوبة (علاقة حسابية)"` unless explicitly overridden below.
2. **Zero Pre-Filled Defaults & Neutral Wording**: User enters every value (`defaultValue = ""`). Results are calculated values from a stated relation, never a size, setting, or dose to use. Do not contain the forbidden phrases listed in rule 2 in any code, metadata, or UI string.
3. **Practitioner Verification Disclaimer**: Fixed EN/AR disclaimer card rendered on each calculator workspace (same as Batch R1).
4. **Verification Badge**: `verified = false` with `"Pending owner verification / بانتظار تحقق المالك"` badge in the directory and workspace header.
5. **Strict Input & Result Validation**: Reject missing, negative, impossible inputs, and zero divisors. Reject physically impossible results with a short EN/AR message. Never clamp silently.
6. **Independent Implementation & Own Test Cases**: Implement published formulas only with independent code. All test values are original test cases.
7. **Citations**: Author, source, and title only. Do not invent years or editions. If unsure, write `"reference to be verified"`.
8. **Assumptions in Breakdown**: Display formula assumptions explicitly inside the result breakdown in both EN and AR.
9. **SI Unit Support**: Support SI units (`supportsUnitToggle = true`) only where an existing `UnitConverters` converter fits; do not add new conversion constants.
10. **Protected Files & Invariants**: Never modify `app/build.gradle.kts`, `app/google-services.json`, `firestore.rules`, `gradle/libs.versions.toml`, `settings.gradle.kts`, `gradle.properties`, `debug.keystore`, `debug.keystore.base64`, `AppStrings.kt`, `PreferencesManager.kt`, `MainActivity.kt`, `JournalDatabase.kt`, `AuthManager.kt`, `GeminiScientificAssistant.kt`, `MODEL_NAME`, `applicationId`, `namespace`, or the Room schema.
11. **Additive Shared-File Edits Only**: Only additive changes to `CalculatorModels.kt`, `MedicalCalculatorRegistry.kt`, `UnitConverters.kt`, `CalculatorsScreen.kt`, and test files.

---

## GATE B — 9 Calculators (`#41..#49`, in exact order)

### 41. `total_compliance`
- **Formula**: `1/CT = 1/CL + 1/Ccw`, so `CT = (CL * Ccw) / (CL + Ccw)`
- **Inputs**: `CL` and `Ccw` in `mL/cmH2O`, both `> 0`. Output `CT` in `mL/cmH2O`.
- **Test**: `CL = 200, Ccw = 200 -> 100.0`. Reject: `Ccw = 0`.
- **Sub-group**: `MECHANICAL_VENTILATION_MECHANICS`.

### 42. `resistive_pressure_spontaneous_flow`
- **Name EN**: `"Calculated resistive pressure at spontaneous flow"`
- **Name AR**: `"الضغط المقاوم المحسوب عند تدفق التنفس التلقائي"`
- **Formula**: `P = ((PIP - Pplat) / Vmach) * Vspon`
- **Inputs**: `PIP`, `Pplat` (`cmH2O`), `Vmach` and `Vspon` (`L/min`, same unit for both).
- **Test**: `PIP = 35, Pplat = 25, Vmach = 60, Vspon = 30 -> 5.0 cmH2O`. Reject: `PIP < Pplat`, `Vmach <= 0`, `Vspon <= 0`.
- **Sub-group**: `MECHANICAL_VENTILATION_MECHANICS`.

### 43. `pao2_alveolar_gas`
- **Formula**: `PAO2 = FiO2 * (Pb - PH2O) - PaCO2 / R`
- **Inputs**: `FiO2` (`0 < FiO2 <= 1`, decimal fraction per `aa_gradient`), `Pb`, `PH2O`, `PaCO2` (`mmHg`, SI `kPa`), `R` (`> 0`).
- **Test**: `FiO2 = 0.21, Pb = 760, PH2O = 47, PaCO2 = 40, R = 0.8 -> 99.73 mmHg`. SI test converts to `99.73 mmHg` within `0.05`.
- **Sub-group**: `OXYGENATION_AND_CONTENT`.

### 44. `fio2_two_sources`
- **Formula**: `FiO2 = (F1 * Q1 + F2 * Q2) / (Q1 + Q2)`
- **Test**: `F1 = 1.0, Q1 = 4, F2 = 0.21, Q2 = 6 -> 52.6 %`.
- **Sub-group**: `OXYGENATION_AND_CONTENT`.

### 45. `fio2_for_desired_pao2_proportional`
- **Formula**: `FiO2_new = FiO2_current * PaO2_desired / PaO2_current`
- **Test**: `0.40, 60, 90 -> 0.60 (60 %)`.
- **Sub-group**: `OXYGENATION_AND_CONTENT`.

### 46. `fio2_for_desired_pao2_copd_rule`
- **Formula**: `FiO2% = 21 + (PaO2_desired - PaO2_room_air) / 3`
- **Result & Breakdown Label**: `"Approximate clinical rule of thumb"` / `"قاعدة سريرية تقريبية"`.
- **Test**: `room air = 45, desired = 60 -> 26.0 %`.
- **Sub-group**: `OXYGENATION_AND_CONTENT`.

### 47. `pao2_by_age`
- **Formula**: Supine: `103.5 - 0.42 * age`; Sitting: `104.2 - 0.27 * age`.
- **Test**: `age = 60` supine -> `78.3`; sitting -> `88.0`.
- **Sub-group**: `OXYGENATION_AND_CONTENT`.

### 48. `cco2_end_capillary`
- **Formula**: `CcO2 = 1.34 * Hb * ScO2 + 0.003 * PAO2`
- **Test**: `Hb = 15, ScO2 = 100 %, PAO2 = 100 -> 20.4 mL/dL`.
- **Sub-group**: `OXYGENATION_AND_CONTENT`.

### 49. `cvo2_mixed_venous`
- **Formula**: `CvO2 = 1.34 * Hb * SvO2 + 0.003 * PvO2`
- **Test**: `Hb = 15, SvO2 = 75 %, PvO2 = 40 -> 15.195 (display 15.2) mL/dL`.
- **Sub-group**: `OXYGENATION_AND_CONTENT`.

---

## GATE C — 8 Calculators (`#50..#57`, in exact order)

### 50. `vo2_fick`
- **Formula**: `VO2 (mL/min) = CO * (CaO2 - CvO2) * 10`
- **Test**: `CO = 5, CaO2 = 20, CvO2 = 15 -> 250.0 mL/min`. Reject: `CO <= 0`, `CvO2 > CaO2`, negative content.
- **Sub-group**: `OXYGENATION_AND_CONTENT`.

### 51. `o2_extraction_ratio`
- **Formula**: `O2ER = ((CaO2 - CvO2) / CaO2) * 100` (`%`)
- **Test**: `20, 15 -> 25.0 %`. Reject: `CaO2 <= 0`, `CvO2 > CaO2`, negative `CvO2`.
- **Sub-group**: `OXYGENATION_AND_CONTENT`.

### 52. `o2_air_entrainment_ratio`
- **Formula**: `Air:O2 ratio = (100 - FiO2%) / (FiO2% - 21); total flow = O2_flow * (1 + ratio)`
- **Test**: `FiO2 = 40 %, O2 flow = 6 -> 3.16 : 1`, total flow `24.9 L/min`. Reject: `FiO2 <= 21`, `FiO2 > 100`, `flow <= 0`.
- **Sub-group**: `OXYGEN_SUPPLY`.

### 53. `dry_gas_partial_pressure`
- **Name EN**: `"Gas partial pressure from a dry gas fraction"`
- **Name AR**: `"الضغط الجزئي لغاز من كسره الجاف"`
- **Formula**: `PGas = F_dry * (Pb - PH2O)` (`mmHg`, SI `kPa` via `PRESSURE_MMHG_KPA`)
- **Test**: `F = 0.21, Pb = 760, PH2O = 47 -> 149.73 mmHg`. SI test: `Pb = 101.325 kPa, PH2O = 6.266 kPa -> 149.73 mmHg` within `0.05`. Reject: `PH2O >= Pb`, `PH2O < 0`, `F` outside `(0, 1]`.
- **Sub-group**: `OXYGENATION_AND_CONTENT`.

### 54. `pco2_to_dissolved_co2`
- **Formula**: `Dissolved CO2 (mmol/L) = 0.03 * PCO2_mmHg` (`mmHg`, SI `kPa`)
- **Test**: `PCO2 = 40 -> 1.2 mmol/L`. SI test: `5.333 kPa -> 1.2 mmol/L` within `0.01`. Reject: `PCO2 <= 0`.
- **Category**: `ABG_ACID_BASE_ELECTROLYTES`.

### 55. `shunt_fraction`
- **Formula**: `Qs/Qt = (CcO2 - CaO2) / (CcO2 - CvO2)`
- **Test**: `CcO2 = 20.4, CaO2 = 19.4, CvO2 = 15.4 -> 0.200 (20.0 %)`. Reject: `CcO2 - CvO2 <= 0`, `CaO2 > CcO2`, any result outside `0..1` without clamping.
- **Sub-group**: `OXYGENATION_AND_CONTENT`.

### 56. `pediatric_ett_internal_diameter`
- **Name EN**: `"Calculated tube internal diameter from a stated age relation"`
- **Name AR**: `"القطر الداخلي المحسوب للأنبوب من علاقة العمر المذكورة"`
- **Formula**: `Uncuffed = age / 4 + 4; Cuffed = age / 4 + 3.5` (`2 <= age <= 12` years, explicit choice, no default)
- **Test**: `age = 8 uncuffed -> 6.0 mm`; `cuffed -> 5.5 mm`. Reject: missing choice, `age = 1`, `age = 13`, `age <= 0`.
- **Citation**: `"reference to be verified"`.
- **Sub-group**: `AIRWAY_EQUIPMENT_SIZING`.

### 57. `suction_catheter_outer_diameter`
- **Formula**: `OD_mm = fraction * ETT_ID_mm; French = OD_mm * 3` (`2 <= ETT_ID_mm <= 10`, `0 < fraction <= 1`, no default)
- **Test**: `ID = 7.0, f = 0.5 -> OD 3.5 mm, 10.5 Fr`. Reject: `ID` outside range, `f <= 0`, `f > 1`.
- **Sub-group**: `AIRWAY_EQUIPMENT_SIZING`.

### Linked Cards (`A-a`, `CaO2`) — Skipped
- `MedicalCalculatorRegistry` and `CalculatorsScreen` map catalog cards 1:1 to counted `CalculatorDefinition` entries (`allCalculators`). Adding two uncounted linked alias cards would require a new card-link mechanism, so they are skipped and reported.

**Final Count**: **57 calculators**.
