package com.example.domain.calculators

object MedicalCalculatorRegistry {

    val allCalculators: List<CalculatorDefinition> =
        (RespiratoryAbgCalculators.definitions +
            RespiratoryBatchR1Calculators.definitions +
            RespiratoryBatchBCalculators.definitions +
            RespiratoryBatchCCalculators.definitions +
            GeneralAndSeverityCalculators.definitions +
            BedsideNursingCalculators.definitions)
            .sortedBy { it.number }

    fun getById(id: String): CalculatorDefinition? = allCalculators.firstOrNull { it.id == id }

    fun byCategory(category: CalculatorCategory): List<CalculatorDefinition> =
        allCalculators.filter { it.category == category }

    fun evaluate(
        calculatorId: String,
        inputs: Map<String, String>,
        unitSystem: UnitSystem
    ): CalculatorEvaluation {
        return RespiratoryAbgCalculators.evaluate(calculatorId, inputs, unitSystem)
            ?: RespiratoryBatchR1Calculators.evaluate(calculatorId, inputs, unitSystem)
            ?: RespiratoryBatchBCalculators.evaluate(calculatorId, inputs, unitSystem)
            ?: RespiratoryBatchCCalculators.evaluate(calculatorId, inputs, unitSystem)
            ?: GeneralAndSeverityCalculators.evaluate(calculatorId, inputs, unitSystem)
            ?: BedsideNursingCalculators.evaluate(calculatorId, inputs, unitSystem)
            ?: CalculatorEvaluation.ValidationError(
                messageEn = "Unknown calculator: $calculatorId",
                messageAr = "حاسبة غير معروفة: $calculatorId"
            )
    }
}
