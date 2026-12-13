package com.example.data.repository

import com.example.domain.model.fractionalAgeYears
import com.example.domain.model.ClinicalCaseInput
import com.example.domain.model.SafetyAlertLevel
import com.example.domain.model.SafetyFlag
import com.example.domain.model.SafetyScreenResult

object ClinicalSafetyScreener {

    private fun parseNumber(raw: String): Double? {
        val cleaned = raw.trim().replace(',', '.')
        if (cleaned.isEmpty()) return null
        return cleaned.toDoubleOrNull()
    }

    fun screen(input: ClinicalCaseInput, isArabic: Boolean = false): SafetyScreenResult {
        val flags = mutableListOf<SafetyFlag>()
        val plausibilityWarnings = mutableListOf<String>()

        fun warnRange(labelAr: String, labelEn: String, observed: String, noteAr: String, noteEn: String) {
            plausibilityWarnings.add(
                if (isArabic) "$labelAr ($observed): $noteAr" else "$labelEn ($observed): $noteEn"
            )
        }

        // 0. Non-blocking physiological plausibility checks (never invent lab reference ranges)
        // Age is entered with a unit (years / months / days): validate the *normalised* value, not
        // the raw number, so "400 days" is not flagged as a 400-year-old patient.
        input.fractionalAgeYears?.let { age ->
            if (age <= 0.0 || age > 130.0) {
                warnRange("العمر", "Age", input.ageYears.trim(), "قيمة غير معتادة (المتوقع 0–130 سنة)", "Unusual age value (expected 0–130 years)")
            }
        }
        parseNumber(input.heartRateBpm)?.let { hr ->
            if (hr < 15.0 || hr > 300.0) {
                warnRange("معدل النبض", "Heart Rate", "${input.heartRateBpm.trim()} bpm", "تحقق من القيمة المدخلة (خارج النطاق الفسيولوجي المعتاد 15–300)", "Check entered value (outside usual physiological range 15–300 bpm)")
            } else if (hr >= 130.0 || hr <= 40.0) {
                flags.add(SafetyFlag("Heart Rate", "$hr bpm", "Marked tachycardia or bradycardia", SafetyAlertLevel.URGENT))
            }
        }
        parseNumber(input.respiratoryRateBpm)?.let { rr ->
            if (rr < 1.0 || rr > 100.0) {
                warnRange("معدل التنفس", "Respiratory Rate", "${input.respiratoryRateBpm.trim()} /min", "تحقق من القيمة المدخلة (خارج النطاق الفسيولوجي المعتاد 1–100)", "Check entered value (outside usual physiological range 1–100 /min)")
            } else when {
                rr >= 32.0 || rr <= 8.0 -> flags.add(
                    SafetyFlag("Respiratory Rate", "$rr /min", "Severe respiratory distress or hypoventilation", SafetyAlertLevel.URGENT)
                )
                rr >= 24.0 -> flags.add(
                    SafetyFlag("Respiratory Rate", "$rr /min", "Tachypnea (RR >= 24 /min)", SafetyAlertLevel.CAUTION)
                )
            }
        }

        // 1. Oxygenation impairment (SpO2 & PaO2)
        parseNumber(input.spo2Percent)?.let { spo2 ->
            if (spo2 < 20.0 || spo2 > 100.0) {
                warnRange("تشبع الأكسجين SpO2", "SpO2", "${input.spo2Percent.trim()}%", "تحقق من النسبة (القيمة الفسيولوجية المعتادة 20–100%)", "Verify reading (valid SpO2 range is 20–100%)")
            } else when {
                spo2 < 88.0 -> flags.add(
                    SafetyFlag("SpO2", "$spo2%", "Marked hypoxemia (SpO2 < 88%)", SafetyAlertLevel.URGENT)
                )
                spo2 < 92.0 -> flags.add(
                    SafetyFlag("SpO2", "$spo2%", "Borderline oxygenation impairment (SpO2 < 92%)", SafetyAlertLevel.CAUTION)
                )
            }
        }
        parseNumber(input.pao2MmHg)?.let { pao2 ->
            if (pao2 < 10.0 || pao2 > 760.0) {
                warnRange("PaO2", "PaO2", "${input.pao2MmHg.trim()} mmHg", "تحقق من القيمة المدخلة (النطاق الممكن 10–760 mmHg)", "Verify reading (possible range 10–760 mmHg)")
            } else if (pao2 < 55.0) {
                flags.add(SafetyFlag("PaO2", "$pao2 mmHg", "Severe arterial hypoxemia (PaO2 < 55 mmHg)", SafetyAlertLevel.URGENT))
            } else if (pao2 < 65.0) {
                flags.add(SafetyFlag("PaO2", "$pao2 mmHg", "Hypoxemia (PaO2 < 65 mmHg)", SafetyAlertLevel.CAUTION))
            }
        }

        // 2. Acid-base thresholds
        parseNumber(input.abgPh)?.let { ph ->
            if (ph < 6.50 || ph > 7.85) {
                warnRange("pH الشرياني", "Arterial pH", input.abgPh.trim(), "تحقق من القيمة المدخلة (النطاق المتوافق مع الحياة 6.50–7.85)", "Verify value (physiological pH range 6.50–7.85)")
            } else when {
                ph < 7.20 -> flags.add(SafetyFlag("Arterial pH", "$ph", "Severe acidemia (pH < 7.20)", SafetyAlertLevel.URGENT))
                ph > 7.55 -> flags.add(SafetyFlag("Arterial pH", "$ph", "Severe alkalemia (pH > 7.55)", SafetyAlertLevel.URGENT))
                ph < 7.30 || ph > 7.50 -> flags.add(SafetyFlag("Arterial pH", "$ph", "Significant acid-base disturbance", SafetyAlertLevel.CAUTION))
            }
        }

        // 3. Blood Pressure, MAP, Temperature, GCS, FiO2, Lactate
        val bpRaw = input.bloodPressureMmHg.trim()
        if (bpRaw.isNotEmpty()) {
            val parts = bpRaw.split("/").mapNotNull { parseNumber(it) }
            val systolic = parts.getOrNull(0)
            val diastolic = parts.getOrNull(1)
            if (systolic != null) {
                if (systolic < 30.0 || systolic > 300.0) {
                    warnRange("ضغط الدم الانقباضي", "Systolic BP", bpRaw, "تحقق من القيمة المدخلة (المعتاد 30–300 mmHg)", "Verify value (usual range 30–300 mmHg)")
                } else if (systolic < 90.0) {
                    flags.add(SafetyFlag("Systolic BP", "${systolic.toInt()} mmHg", "Hemodynamic instability / hypotension (SBP < 90 mmHg)", SafetyAlertLevel.URGENT))
                } else if (systolic >= 180.0 || (diastolic != null && diastolic >= 120.0)) {
                    flags.add(SafetyFlag("Blood Pressure", bpRaw, "Hypertensive Crisis / Emergency (SBP >= 180 or DBP >= 120 mmHg)", SafetyAlertLevel.URGENT))
                }
            }
        }
        parseNumber(input.mapMmHg)?.let { mapVal ->
            if (mapVal < 15.0 || mapVal > 250.0) {
                warnRange("متوسط الضغط الشرياني MAP", "MAP", "${input.mapMmHg.trim()} mmHg", "تحقق من القيمة المدخلة (المعتاد 15–250 mmHg)", "Verify value (usual range 15–250 mmHg)")
            } else if (mapVal < 65.0) {
                flags.add(SafetyFlag("MAP", "${mapVal.toInt()} mmHg", "Low mean arterial pressure (MAP < 65 mmHg)", SafetyAlertLevel.URGENT))
            }
        }
        parseNumber(input.temperatureCelsius)?.let { temp ->
            if (temp < 24.0 || temp > 45.0) {
                warnRange("درجة الحرارة", "Temperature", "${input.temperatureCelsius.trim()} °C", "تحقق من القيمة المدخلة بالدرجة المئوية (24–45 °C)", "Verify temperature in °C (plausible range 24–45 °C)")
            } else when {
                temp >= 40.0 || temp <= 34.0 -> flags.add(
                    SafetyFlag("Temperature", "$temp °C", "Severe hyperthermia or hypothermia", SafetyAlertLevel.URGENT)
                )
                temp >= 38.5 || temp < 35.5 -> flags.add(
                    SafetyFlag("Temperature", "$temp °C", "Febrile or hypothermic trend", SafetyAlertLevel.CAUTION)
                )
            }
        }
        parseNumber(input.gcsScore)?.let { gcs ->
            if (gcs < 3.0 || gcs > 15.0) {
                warnRange("مقياس غلاسكو للغيبوبة GCS", "GCS", input.gcsScore.trim(), "تحقق من القيمة (نطاق GCS الصالح 3–15)", "Verify value (valid GCS scale is 3–15)")
            } else when {
                gcs <= 8.0 -> flags.add(SafetyFlag("GCS", "${gcs.toInt()}/15", "Severely depressed consciousness (GCS <= 8)", SafetyAlertLevel.URGENT))
                gcs <= 12.0 -> flags.add(SafetyFlag("GCS", "${gcs.toInt()}/15", "Moderately altered consciousness (GCS 9–12)", SafetyAlertLevel.CAUTION))
                gcs < 15.0 -> flags.add(SafetyFlag("GCS", "${gcs.toInt()}/15", "Altered consciousness (GCS < 15)", SafetyAlertLevel.CAUTION))
            }
        }
        parseNumber(input.fio2Fraction)?.let { fio2 ->
            if (fio2 < 0.21 || fio2 > 1.0) {
                warnRange("FiO2", "FiO2", input.fio2Fraction.trim(), "تحقق من الإدخال (النطاق الكسري لـ FiO2 هو 0.21–1.0)", "Verify value (FiO2 fraction range is 0.21–1.0)")
            }
        }
        parseNumber(input.lactateMmolL)?.let { lac ->
            if (lac < 0.0 || lac > 35.0) {
                warnRange("اللاكتات", "Lactate", "${input.lactateMmolL.trim()} mmol/L", "تحقق من القيمة المدخلة (المعتاد 0–35 mmol/L)", "Verify value (plausible range 0–35 mmol/L)")
            } else when {
                lac >= 4.0 -> flags.add(SafetyFlag("Lactate", "$lac mmol/L", "Severe hyperlactatemia / tissue hypoperfusion (>= 4.0 mmol/L)", SafetyAlertLevel.URGENT))
                lac >= 2.0 -> flags.add(SafetyFlag("Lactate", "$lac mmol/L", "Elevated serum lactate (>= 2.0 mmol/L)", SafetyAlertLevel.CAUTION))
            }
        }

        // 4. Consciousness text check (only when non-blank)
        val neuro = input.consciousnessLevel.trim().lowercase()
        if (neuro.isNotEmpty() && listOf("unresponsive", "coma", "obtunded", "stupor", "gcs <", "pain", "altered", "غيبوبة", "غير مستجيب").any { it in neuro }) {
            flags.add(SafetyFlag("Consciousness", input.consciousnessLevel.trim(), "Altered level of consciousness", SafetyAlertLevel.URGENT))
        }

        // 5. Critical Qualitative & Quantitative Labs (Troponin, K+, Creatinine, Platelets, D-dimer, Glucose)
        val directTroponin = parseNumber(input.labTroponinNgL)
        val regexTroponin = if (directTroponin == null) {
            val fullLabText = listOf(input.otherLabs, input.chiefComplaint, input.physicalExamFindings, input.otherReports).joinToString(" ")
            Regex("(?i)(?:troponin|hs-?ctn|تروبونين)[^0-9]{0,10}(\\d+(?:\\.\\d+)?)").find(fullLabText)?.groupValues?.get(1)?.toDoubleOrNull()
        } else null
        val troponinVal = directTroponin ?: regexTroponin
        val troponinElevated = troponinVal != null && troponinVal > 14.0

        parseNumber(input.labPotassiumMeqL)?.let { kVal ->
            when {
                kVal >= 6.0 -> flags.add(SafetyFlag("Potassium", "$kVal mEq/L", "Critical severe hyperkalemia (K+ >= 6.0 mEq/L) - High risk of fatal ventricular arrhythmia", SafetyAlertLevel.URGENT))
                kVal <= 2.8 -> flags.add(SafetyFlag("Potassium", "$kVal mEq/L", "Critical severe hypokalemia (K+ <= 2.8 mEq/L) - High risk of malignant cardiac arrhythmia", SafetyAlertLevel.URGENT))
                kVal >= 5.5 -> flags.add(SafetyFlag("Potassium", "$kVal mEq/L", "Hyperkalemia (K+ >= 5.5 mEq/L)", SafetyAlertLevel.CAUTION))
                kVal < 3.5 -> flags.add(SafetyFlag("Potassium", "$kVal mEq/L", "Hypokalemia (K+ < 3.5 mEq/L)", SafetyAlertLevel.CAUTION))
            }
        }

        parseNumber(input.labCreatinineMgDl)?.let { crVal ->
            when {
                crVal >= 3.0 -> flags.add(SafetyFlag("Creatinine", "$crVal mg/dL", "Severe acute renal impairment / marked azotemia (Creatinine >= 3.0 mg/dL)", SafetyAlertLevel.URGENT))
                crVal >= 1.5 -> flags.add(SafetyFlag("Creatinine", "$crVal mg/dL", "Elevated serum creatinine (>= 1.5 mg/dL)", SafetyAlertLevel.CAUTION))
            }
        }

        parseNumber(input.labPlateletsKUl)?.let { pltVal ->
            when {
                pltVal < 50.0 -> flags.add(SafetyFlag("Platelets", "$pltVal x10³/µL", "Critical severe thrombocytopenia (< 50 x10³/µL) - Severe spontaneous bleeding risk", SafetyAlertLevel.URGENT))
                pltVal < 100.0 -> flags.add(SafetyFlag("Platelets", "$pltVal x10³/µL", "Thrombocytopenia (< 100 x10³/µL)", SafetyAlertLevel.CAUTION))
            }
        }

        parseNumber(input.labDdimerMgL)?.let { dVal ->
            when {
                dVal >= 2.0 -> flags.add(SafetyFlag("D-dimer", "$dVal mg/L", "Marked D-dimer elevation (>= 2.0 mg/L) - High suspicion of massive PE / DIC / acute aortic syndrome", SafetyAlertLevel.URGENT))
                dVal >= 0.5 -> flags.add(SafetyFlag("D-dimer", "$dVal mg/L", "Elevated D-dimer (>= 0.5 mg/L)", SafetyAlertLevel.CAUTION))
            }
        }

        parseNumber(input.labGlucoseMgDl)?.let { gluVal ->
            when {
                gluVal < 60.0 -> flags.add(SafetyFlag("Glucose", "$gluVal mg/dL", "Critical hypoglycemia (< 60 mg/dL) - Immediate neuroglycopenic risk", SafetyAlertLevel.URGENT))
                gluVal >= 350.0 -> flags.add(SafetyFlag("Glucose", "$gluVal mg/dL", "Severe hyperglycemia (>= 350 mg/dL) - Risk of DKA/HHS", SafetyAlertLevel.URGENT))
            }
        }

        // 6. Multimodal Imaging / ECG / Findings Red-Flag Radar
        val combinedNarrative = listOf(
            input.otherReports,
            input.echoFindings,
            input.chestXray,
            input.ctFindings,
            input.ultrasoundFindings,
            input.physicalExamFindings,
            input.chiefComplaint,
            input.preliminaryDiagnosis,
            input.otherLabs
        ).joinToString(" ").lowercase()

        val stElevationDetected = listOf("st elevation", "st-elevation", "st_elevation", "stemi").any { combinedNarrative.contains(it) } ||
            (combinedNarrative.contains("elevation") && (
                combinedNarrative.contains("st") ||
                combinedNarrative.contains("ecg") ||
                combinedNarrative.contains("lead") ||
                combinedNarrative.contains("تخطيط")
            ))

        if (troponinElevated) {
            val displayTrop = input.labTroponinNgL.trim().ifBlank { troponinVal.toString() }
            flags.add(
                SafetyFlag(
                    parameter = "Troponin",
                    observedValue = "$displayTrop ng/L",
                    clinicalConcern = "Marked cardiac troponin elevation (> 14 ng/L) confirming acute myocardial injury / necrosis",
                    level = SafetyAlertLevel.URGENT
                )
            )
        }
        if (stElevationDetected) {
            flags.add(
                SafetyFlag(
                    parameter = "ECG / Imaging",
                    observedValue = "ST-Elevation",
                    clinicalConcern = "Acute ST-elevation pattern detected on ECG / imaging consistent with acute transmural myocardial infarction",
                    level = SafetyAlertLevel.URGENT
                )
            )
        }

        // 4. OBSTETRIC OVERRIDE (Sprint 6 §4). Runs last so it can overrule every numeric flag:
        // a convulsing pregnant patient is an eclampsia regardless of what the other fields say.
        val obstetric = com.example.domain.clinical.ObstetricEmergencyDetector.detect(
            chiefComplaint = input.chiefComplaint,
            history = input.medicalHistory,
            isFemale = input.sex == com.example.domain.model.PatientSex.FEMALE,
            pregnancyPositive = input.pregnancyStatus == com.example.domain.model.TriStateFinding.POSITIVE
        )
        if (obstetric != null) {
            flags.add(
                0,
                SafetyFlag(
                    "Obstetric emergency",
                    if (isArabic) {
                        com.example.domain.clinical.ObstetricEmergencyProtocol.STATUS_AR
                    } else {
                        com.example.domain.clinical.ObstetricEmergencyProtocol.STATUS_EN
                    },
                    if (isArabic) {
                        "يُشتبه في ${obstetric.name}: ابدأ بروتوكول كبريتات المغنيسيوم واتصل بأخصائي التوليد فوراً."
                    } else {
                        "Suspected ${obstetric.name}: start the magnesium sulfate protocol and call " +
                            "the senior obstetrician immediately."
                    },
                    SafetyAlertLevel.URGENT
                )
            )
        }

        if (listOf("pneumothorax", "tension pneumothorax", "استرواح").any { combinedNarrative.contains(it) }) {
            flags.add(SafetyFlag("Chest Findings", "Pneumothorax", "Acute pneumothorax / tension pneumothorax detected on imaging/exam", SafetyAlertLevel.URGENT))
        }
        if (listOf("free air", "pneumoperitoneum", "perforation", "انثقاب", "هواء حر").any { combinedNarrative.contains(it) }) {
            flags.add(SafetyFlag("Abdominal Imaging", "Free Air", "Pneumoperitoneum / gastrointestinal perforation detected", SafetyAlertLevel.URGENT))
        }
        if (listOf("tamponade", "pericardial effusion", "pulsus paradoxus", "اندحاس").any { combinedNarrative.contains(it) }) {
            flags.add(SafetyFlag("Echocardiogram", "Pericardial Tamponade", "Pericardial effusion with tamponade physiology", SafetyAlertLevel.URGENT))
        }
        if (listOf("aortic dissection", "dissection", "تسلخ أبهر").any { combinedNarrative.contains(it) }) {
            flags.add(SafetyFlag("Vascular Imaging", "Aortic Dissection", "Acute aortic dissection suspected or confirmed", SafetyAlertLevel.URGENT))
        }
        if (listOf("intracranial hemorrhage", "brain bleed", "subarachnoid", "نزف دماغي", "نزف داخل القحف").any { combinedNarrative.contains(it) }) {
            flags.add(SafetyFlag("Brain CT", "Intracranial Hemorrhage", "Acute intracranial / subarachnoid hemorrhage", SafetyAlertLevel.URGENT))
        }

        val hasCriticalCardiacEmergency = troponinElevated || stElevationDetected
        val urgentFlags = flags.filter { it.level == SafetyAlertLevel.URGENT }
        val cautionFlags = flags.filter { it.level == SafetyAlertLevel.CAUTION }

        val overall = when {
            obstetric != null -> SafetyAlertLevel.URGENT
            hasCriticalCardiacEmergency -> SafetyAlertLevel.URGENT
            flags.any { it.level == SafetyAlertLevel.URGENT } -> SafetyAlertLevel.URGENT
            flags.any { it.level == SafetyAlertLevel.CAUTION } -> SafetyAlertLevel.CAUTION
            else -> SafetyAlertLevel.NORMAL
        }

        val urgentSummaryEn = urgentFlags.map { it.parameter }.distinct().joinToString(", ")
        val urgentSummaryAr = urgentFlags.map { it.parameter }.distinct().joinToString("، ")

        val escalationMsg = if (obstetric != null) {
            val status = if (isArabic) {
                com.example.domain.clinical.ObstetricEmergencyProtocol.STATUS_AR
            } else {
                com.example.domain.clinical.ObstetricEmergencyProtocol.STATUS_EN
            }
            "$status — " + if (isArabic) {
                "4 غرام مغنيسيوم وريدياً خلال 15-20 دقيقة، ثم 1-2 غرام/ساعة، مع التحقق من انعكاس " +
                    "الرضفة ومعدل التنفس > 16 وإدرار البول > 30 مل/س. الترياق: غلوكونات الكالسيوم 10%. " +
                    "استدعِ أخصائي التوليد الآن."
            } else {
                "Magnesium sulfate 4 g IV over 15-20 min, then 1-2 g/hour, checking patellar reflex, " +
                    "respiratory rate > 16/min and urine output > 30 mL/hour. Antidote: calcium " +
                    "gluconate 10%. Call the senior obstetrician now."
            }
        } else when {
            hasCriticalCardiacEmergency -> if (isArabic) {
                "إنذار طوارئ حرج: تأكيد احتشاء عضلة القلب الحاد (CRITICAL EMERGENCY: Acute STEMI / Myocardial Infarction Confirmed by ECG/Troponin) — يلزم التفعيل الفوري لقسطرة القلب الإسعافية (Door-to-Balloon <= 90 دقيقة) والبدء بجرعات الإسعاف الأولية دون تأخير."
            } else {
                "CRITICAL EMERGENCY: Acute STEMI / Myocardial Infarction Confirmed by ECG/Troponin. Immediate catheterization lab activation (Door-to-Balloon <= 90 min) and emergency team response."
            }
            overall == SafetyAlertLevel.URGENT -> if (isArabic) {
                "إنذار طوارئ حرج ($urgentSummaryAr): رصد مؤشر خطورة حرج يستدعي تقييماً فورياً على رأس السرير من الفريق المختص وفق إجراءات الطوارئ بمستشفى الأنهار التخصصي دون تأخير."
            } else {
                "CRITICAL EMERGENCY ($urgentSummaryEn): High-acuity red flag detected. Immediate bedside evaluation by responsible clinical team according to Al-Anhar Specialized Hospital emergency procedures; do not delay urgent care."
            }
            overall == SafetyAlertLevel.CAUTION -> if (isArabic) {
                "تنبيه سريري: توجد قيم غير طبيعية تتطلب المتابعة والمطابقة السريرية المباشرة."
            } else {
                "CLINICAL CAUTION: Abnormal physiological, laboratory, imaging, or respiratory values detected. Correlate immediately at bedside."
            }
            else -> if (isArabic) {
                "لم يتم رصد مؤشر خطورة عاجل في القيم الرقمية المدخلة. الحقول الفارغة لا يتم فحصها تلقائياً."
            } else {
                "No immediate critical red-flag threshold detected among entered numeric fields. Always correlate clinically — missing fields are not screened."
            }
        }

        return SafetyScreenResult(overall, flags, escalationMsg, plausibilityWarnings)
    }
}
