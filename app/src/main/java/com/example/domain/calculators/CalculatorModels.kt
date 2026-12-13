package com.example.domain.calculators

enum class CalculatorCategory(
    val titleEn: String,
    val titleAr: String
) {
    RESPIRATORY_VENTILATION(
        titleEn = "A. Respiratory & Ventilation",
        titleAr = "أ. الرعاية التنفسية والتهوية"
    ),
    ABG_ACID_BASE_ELECTROLYTES(
        titleEn = "B. ABG, Acid-Base & Electrolytes",
        titleAr = "ب. غازات الدم والحموضة والشوارد"
    ),
    GENERAL(
        titleEn = "C. General Physiological Scores",
        titleAr = "ج. المؤشرات الفسيولوجية العامة"
    ),
    ADDITIONAL_CLINICAL(
        titleEn = "D. Severity, Renal & Cardiac",
        titleAr = "د. الشدة السريرية والكلى والقلب"
    ),
    /**
     * Sprint 5 — bedside nursing scales. A separate category rather than a filter inside
     * GENERAL because these are scored once per shift at the bedside, by a different user, with a
     * different action attached to the result (pressure-relief, falls precautions, handover).
     */
    BEDSIDE_NURSING(
        titleEn = "E. Clinical Scales & Nursing",
        titleAr = "هـ. المقاييس السريرية والتمريض"
    )
}

enum class CalculatorSubGroup(
    val titleEn: String,
    val titleAr: String
) {
    MECHANICAL_VENTILATION_MECHANICS(
        titleEn = "Mechanical ventilation mechanics",
        titleAr = "ميكانيكا التهوية الميكانيكية"
    ),
    VENTILATION_TIMING(
        titleEn = "Ventilation & timing",
        titleAr = "التهوية والتوقيت"
    ),
    LUNG_VOLUMES(
        titleEn = "Lung volumes",
        titleAr = "حجوم وسعات الرئة"
    ),
    OXYGEN_SUPPLY(
        titleEn = "Oxygen supply",
        titleAr = "إمدادات الأكسجين"
    ),
    OXYGENATION_AND_CONTENT(
        titleEn = "Oxygenation & oxygen content",
        titleAr = "الأكسجة ومحتوى الأكسجين"
    ),
    AIRWAY_EQUIPMENT_SIZING(
        titleEn = "Airway & suction sizing",
        titleAr = "مقاسات مجرى الهواء والشفط"
    )
}

enum class UnitSystem(val labelEn: String, val labelAr: String) {
    CONVENTIONAL("Conventional", "التقليدية"),
    SI("SI Units", "الوحدات الدولية SI")
}

enum class CalculatorInputType {
    DECIMAL,
    INTEGER,
    BOOLEAN,
    CHOICE
}

data class ChoiceOption(
    val value: String,
    val labelEn: String,
    val labelAr: String
)

data class UnitConversionSpec(
    val conventionalUnit: String,
    val siUnit: String,
    val toConventional: (Double) -> Double = { it },
    val toSi: (Double) -> Double = { it },
    val conversionNote: String = ""
) {
    fun unitFor(system: UnitSystem): String =
        if (system == UnitSystem.SI) siUnit else conventionalUnit
}

data class CalculatorInputFieldSpec(
    val id: String,
    val labelEn: String,
    val labelAr: String,
    val type: CalculatorInputType = CalculatorInputType.DECIMAL,
    val unitSpec: UnitConversionSpec? = null,
    val choices: List<ChoiceOption> = emptyList(),
    val required: Boolean = true,
    val minConventional: Double? = null,
    val maxConventional: Double? = null,
    val allowEqualityAtMin: Boolean = true,
    val allowEqualityAtMax: Boolean = true,
    val defaultValue: String = "",
    val visibleWhen: Pair<String, String>? = null
)

data class CalculatorDefinition(
    val id: String,
    val number: Int,
    val abbreviation: String,
    val nameEn: String,
    val nameAr: String,
    val category: CalculatorCategory,
    val subGroup: CalculatorSubGroup? = null,
    val purposeEn: String,
    val purposeAr: String,
    val formulaEn: String,
    val formulaAr: String,
    val workedExampleEn: String,
    val workedExampleAr: String,
    val limitationsEn: String,
    val limitationsAr: String,
    val primaryReference: String,
    val secondaryReference: String = "",
    val lastReviewedDate: String = "2026-11-22",
    val supportsUnitToggle: Boolean = false,
    val verified: Boolean = true,
    val isPureArithmeticRelation: Boolean = false,
    val customResultLabelEn: String = "",
    val customResultLabelAr: String = "",
    val inputs: List<CalculatorInputFieldSpec>
)

data class CalculatorResult(
    val primaryValueFormatted: String,
    val primaryUnit: String,
    val secondaryValueFormatted: String = "",
    val secondaryUnit: String = "",
    val breakdownEn: List<String> = emptyList(),
    val breakdownAr: List<String> = emptyList(),
    val interpretationEn: String,
    val interpretationAr: String
)

sealed interface CalculatorEvaluation {
    data class ValidationError(
        val messageEn: String,
        val messageAr: String
    ) : CalculatorEvaluation

    data class Success(
        val result: CalculatorResult
    ) : CalculatorEvaluation
}

data class CalculatorHistoryEntry(
    val calculatorId: String,
    val abbreviation: String,
    val nameEn: String,
    val nameAr: String,
    val resultSummary: String,
    val unitSystem: String,
    val timestampMillis: Long
)
