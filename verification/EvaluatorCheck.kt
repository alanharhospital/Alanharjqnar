// Behavioural check for the CrCl `formulaEvaluator` that CalculatorsScreen passes to
// VaultCalculatorPanel. The lambda body is duplicated here verbatim (minus Compose) so the
// arithmetic and the strings it shows are verified headlessly.

import com.example.domain.dosage.ClinicalDosageEngine
import java.util.Locale

private var failures = 0
private fun check(name: String, cond: Boolean, detail: String = "") {
    if (cond) println("PASS  $name") else { failures++; println("FAIL  $name  $detail") }
}

private fun evaluate(inputs: Map<String, String>, isArabic: Boolean = false): String {
    fun num(key: String): Double? =
        inputs[key]
            ?.replace(',', '.')
            ?.replace('\u066B', '.')
            ?.trim()
            ?.toDoubleOrNull()

    val age = num("age")
    val weight = num("weight")
    val cr = num("serum_cr")
    val female = inputs["gender"]?.equals("F", true) == true
    if (age == null || weight == null || cr == null || cr <= 0.0) {
        return if (isArabic) "\u0623\u0643\u0645\u0644 \u0643\u0644 \u0627\u0644\u0645\u062f\u062e\u0644\u0627\u062a \u0628\u0642\u064a\u0645 \u0635\u062d\u064a\u062d\u0629"
        else "Complete all inputs with valid values"
    }
    val crCl = ClinicalDosageEngine.calculateCockcroftGaultCrCl(
        ageYears = age.toInt(),
        weightKg = weight,
        serumCreatinineMgDl = cr,
        isFemale = female
    )
    return if (crCl.isValid) {
        "${String.format(Locale.US, "%.1f", crCl.crClMlPerMin)} mL/min (${crCl.ckdStage.label})"
    } else if (isArabic) {
        "قيمة غير مقبولة سريرياً - تحقق من العمر والوزن والكرياتينين"
    } else {
        "Value outside the clinically valid range - check age, weight and creatinine"
    }
}

fun main() {
    // (140-65)*70 / (72*1.2) = 60.76 mL/min
    val male = evaluate(mapOf("age" to "65", "weight" to "70", "serum_cr" to "1.2", "gender" to "M"))
    println("  male 65y/70kg/1.2 : $male")
    check("crcl.male.value", male.startsWith("60.8"), male)
    check("crcl.male.unit", male.contains("mL/min"), male)

    // Female factor 0.85 -> 51.65 mL/min
    val female = evaluate(mapOf("age" to "65", "weight" to "70", "serum_cr" to "1.2", "gender" to "F"))
    println("  female            : $female")
    check("crcl.female.lower", female.startsWith("51.6"), female)

    // Comma decimal + Arabic decimal separator must parse.
    val comma = evaluate(mapOf("age" to "65", "weight" to "70", "serum_cr" to "1,2", "gender" to "m"))
    check("crcl.commaDecimal", comma.startsWith("60.8"), comma)
    val arabicDot = evaluate(mapOf("age" to "65", "weight" to "70", "serum_cr" to "1\u066B2", "gender" to "M"))
    check("crcl.arabicDecimal", arabicDot.startsWith("60.8"), arabicDot)

    // Missing / invalid inputs must produce a clinician-facing message, never "null".
    val missing = evaluate(mapOf("age" to "", "weight" to "70", "serum_cr" to "1.2"))
    check("crcl.missing.message", missing == "Complete all inputs with valid values", missing)
    check("crcl.missing.noNull", !missing.contains("null"), missing)
    val zeroCr = evaluate(mapOf("age" to "65", "weight" to "70", "serum_cr" to "0"))
    check("crcl.zeroCr.message", zeroCr == "Complete all inputs with valid values", zeroCr)
    val crazy = evaluate(mapOf("age" to "400", "weight" to "70", "serum_cr" to "1.2"))
    check("crcl.outOfRange.message", crazy.contains("outside the clinically valid range"), crazy)
    val arabicOutOfRange = evaluate(mapOf("age" to "400", "weight" to "70", "serum_cr" to "1.2"), isArabic = true)
    check("crcl.outOfRange.arabic", arabicOutOfRange.contains("غير مقبول"), arabicOutOfRange)

    println(if (failures == 0) "CRCL EVALUATOR CHECKS PASSED" else "CRCL EVALUATOR CHECKS FAILED ($failures)")
    if (failures != 0) kotlin.system.exitProcess(1)
}
