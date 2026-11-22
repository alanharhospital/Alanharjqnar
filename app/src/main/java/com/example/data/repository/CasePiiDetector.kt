package com.example.data.repository

import com.example.domain.model.ClinicalCaseInput
import com.example.domain.model.PiiCategory

data class PiiDetectionOutcome(
    val hasPotentialPii: Boolean,
    val categories: List<PiiCategory>,
    val fieldLabels: List<String>
)

/**
 * Best-effort local heuristic check for accidental identifiers before external AI transmission.
 * Never alters user text, never logs matched text, and is explicitly NOT a guarantee of anonymity.
 */
object CasePiiDetector {

    private val EMAIL_REGEX = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
    private val ISO_DATE_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}$")
    private val PHONE_CANDIDATE_REGEX = Regex("(?<!\\d)(?:\\+?\\d[\\d\\s\\-().]{6,}\\d)(?!\\d)")
    private val LONG_DIGIT_REGEX = Regex("(?<!\\d)\\d{7,}(?!\\d)")
    private val NAME_LABEL_REGEX = Regex(
        "(?i)(?:\\b(?:patient\\s*name|full\\s*name|first\\s*name|last\\s*name|surname|name|mrn|file\\s*no|medical\\s*record)\\s*[:=]|(?:اسم\\s*المريض|الاسم\\s*الكامل|الاسم|رقم\\s*الملف|رقم\\s*الهوية)\\s*[:=])"
    )

    fun inspect(input: ClinicalCaseInput, isArabic: Boolean = false): PiiDetectionOutcome {
        val fields = listOf(
            (if (isArabic) "السياق السريري" else "Clinical Context") to input.demographicsNote,
            (if (isArabic) "الشكوى الرئيسية" else "Chief Complaint") to input.chiefComplaint,
            (if (isArabic) "التشخيص المبدئي" else "Preliminary Diagnosis") to input.preliminaryDiagnosis,
            (if (isArabic) "التاريخ المرضي" else "Medical History") to input.medicalHistory,
            (if (isArabic) "الأمراض المصاحبة" else "Comorbidities") to input.comorbidities,
            (if (isArabic) "الأدوية الحالية" else "Current Medications") to input.currentMedications,
            (if (isArabic) "ملاحظة الوعي" else "Consciousness Note") to input.consciousnessLevel,
            (if (isArabic) "الفحص السريري" else "Physical Exam") to input.physicalExamFindings,
            (if (isArabic) "نمط التنفس" else "Vent Mode") to input.ventilatorMode,
            (if (isArabic) "مجرى الهواء" else "Airway Status") to input.airwayStatus,
            (if (isArabic) "توصيل الأكسجين" else "Oxygen Delivery") to input.oxygenDeliveryMethod,
            "CBC Note" to input.cbc,
            "Electrolytes Note" to input.electrolytes,
            "Renal Note" to input.renalFunction,
            "Liver Note" to input.liverFunction,
            "Inflammatory Note" to input.inflammatoryMarkers,
            "Blood Culture" to input.labBloodCulture,
            "Sputum Culture" to input.labSputumCulture,
            "Urine Culture" to input.labUrineCulture,
            "Microbiology" to input.microbiology,
            "Other Labs" to input.otherLabs,
            "CXR" to input.chestXray,
            "CT" to input.ctFindings,
            "Ultrasound" to input.ultrasoundFindings,
            "Echo" to input.echoFindings,
            "Other Reports" to input.otherReports
        )

        val matchedCategories = linkedSetOf<PiiCategory>()
        val matchedFields = linkedSetOf<String>()

        for ((label, raw) in fields) {
            if (raw.isBlank()) continue
            var fieldMatched = false

            if (EMAIL_REGEX.containsMatchIn(raw)) {
                matchedCategories += PiiCategory.EMAIL_ADDRESS
                fieldMatched = true
            }
            if (LONG_DIGIT_REGEX.containsMatchIn(raw)) {
                matchedCategories += PiiCategory.LONG_NUMBER_SEQUENCE
                fieldMatched = true
            }
            val phoneMatch = PHONE_CANDIDATE_REGEX.findAll(raw).any { match ->
                val text = match.value.trim()
                if (ISO_DATE_REGEX.matches(text)) {
                    false
                } else {
                    val digitCount = text.count { it.isDigit() }
                    digitCount in 8..15
                }
            }
            if (phoneMatch) {
                matchedCategories += PiiCategory.PHONE_NUMBER
                fieldMatched = true
            }
            if (NAME_LABEL_REGEX.containsMatchIn(raw)) {
                matchedCategories += PiiCategory.NAME_LABEL
                fieldMatched = true
            }

            if (fieldMatched) {
                matchedFields += label
            }
        }

        return PiiDetectionOutcome(
            hasPotentialPii = matchedCategories.isNotEmpty(),
            categories = matchedCategories.toList(),
            fieldLabels = matchedFields.toList()
        )
    }
}
