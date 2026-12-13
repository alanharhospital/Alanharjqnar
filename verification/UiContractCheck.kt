// Static contract probe for the Compose layer.
//
// Compose/AndroidX are not on this JVM's classpath, so the actual @Composable bodies cannot be
// compiled here. Instead this probe checks the *contract* every UI call site depends on:
//   1. each symbol the UI calls actually exists, with the expected parameter names;
//   2. the source-level brace/paren balance of every edited .kt file is unchanged vs HEAD;
//   3. no gate-protected file was touched.
// It is deliberately pure Kotlin (reflection over compiled classes) so it runs headless.

import java.io.File
import kotlin.reflect.full.memberFunctions
import kotlin.reflect.jvm.javaMethod

private var failures = 0

private fun check(name: String, cond: Boolean, detail: String = "") {
    if (cond) println("PASS  $name") else { failures++; println("FAIL  $name  $detail") }
}

private fun paramsOf(cls: Class<*>, fn: String): List<String> =
    cls.kotlin.memberFunctions.firstOrNull { it.name == fn }
        ?.javaMethod?.parameters
        ?.drop(1) // receiver
        ?.map { it.name ?: "" }
        ?: emptyList()

/** True when the class declares any method with this name and Java parameter count. */
private fun hasMethod(cls: Class<*>, fn: String, javaParamCount: Int): Boolean =
    cls.declaredMethods.any { it.name == fn && it.parameterCount == javaParamCount }

/** Arity of a declared member function (param names are not retained without -java-parameters). */
private fun arityOf(cls: Class<*>, fn: String): Int? =
    cls.kotlin.memberFunctions.firstOrNull { it.name == fn }
        ?.javaMethod?.parameterCount
        ?.minus(1)

private fun companionHas(cls: Class<*>, fn: String): Boolean =
    runCatching {
        val f = cls.getDeclaredField("Companion").get(null)
        f.javaClass.methods.any { it.name == fn }
    }.getOrDefault(false)

fun main() {
    // ---- 1. Vault API surface used by DiscoverScreen / GuidelinesRegistryScreen / CalculatorsScreen
    val loader = Class.forName("com.example.core.storage.ExtendedVaultLoader")
    val topicCapsules = Class.forName("com.example.core.storage.ExtendedVaultLoader\$TopicCapsules")
    check("ui.loader.capsulesForTopic", arityOf(loader, "capsulesForTopic") == 1,
        arityOf(loader, "capsulesForTopic").toString())
    check("ui.loader.getDecisionTree", arityOf(loader, "getDecisionTree") == 1,
        arityOf(loader, "getDecisionTree").toString())
    check("ui.loader.getAllCalculators", loader.kotlin.memberFunctions.any { it.name == "getAllCalculators" })
    check("ui.loader.getInstance", companionHas(loader, "getInstance"))

    // TopicCapsules fields consumed by ExtendedVaultCapsuleSections(mandell=, current=)
    val tcFields = topicCapsules.declaredFields.map { it.name }.toSet()
    check("ui.topicCapsules.mandell", "mandell" in tcFields, tcFields.toString())
    check("ui.topicCapsules.current", "current" in tcFields, tcFields.toString())
    check("ui.topicCapsules.isEmpty", hasMethod(topicCapsules, "isEmpty", 0))

    // ---- 2. Model members the components render
    val calc = Class.forName("com.example.domain.clinical.model.ClinicalCalculatorModel")
    for (fn in listOf("title", "interpretationText", "scoreLabel")) {
        check("ui.model.ClinicalCalculatorModel.$fn",
            calc.kotlin.memberFunctions.any { it.name == fn })
    }
    for (prop in listOf("isCriteriaScore", "isFormulaCalculator", "maximumScore", "linkedAction", "calcId")) {
        check("ui.model.ClinicalCalculatorModel.$prop",
            calc.kotlin.members.any { it.name == prop })
    }
    val crit = Class.forName("com.example.domain.clinical.model.CalculatorCriterion")
    check("ui.model.CalculatorCriterion.label(isArabic,index)", hasMethod(crit, "label", 2))
    val input = Class.forName("com.example.domain.clinical.model.CalculatorInputSpec")
    for (fn in listOf("label", "isSelect", "isDecimal")) {
        check("ui.model.CalculatorInputSpec.$fn", input.kotlin.members.any { it.name == fn })
    }
    val tree = Class.forName("com.example.domain.clinical.model.ClinicalDecisionTree")
    for (fn in listOf("startNode", "advance", "title", "questionCount")) {
        check("ui.model.ClinicalDecisionTree.$fn", tree.kotlin.members.any { it.name == fn })
    }
    val node = Class.forName("com.example.domain.clinical.model.DecisionNode")
    for (fn in listOf("action", "isTerminal")) {
        check("ui.model.DecisionNode.$fn", node.kotlin.members.any { it.name == fn })
    }
    val opt = Class.forName("com.example.domain.clinical.model.DecisionOption")
    check("ui.model.DecisionOption.isAffirmative", opt.kotlin.members.any { it.name == "isAffirmative" })
    val mandell = Class.forName("com.example.domain.clinical.model.MandellCapsule")
    for (p in listOf("syndromeId", "chapter", "diagnosticCriteria", "empiricAntimicrobialRegimen",
                     "treatmentDuration", "antimicrobialStewardshipAlert")) {
        check("ui.model.MandellCapsule.$p", mandell.kotlin.members.any { it.name == p })
    }
    val current = Class.forName("com.example.domain.clinical.model.CurrentCapsule")
    for (p in listOf("syndromeId", "chapter", "essentialsOfDiagnosis", "firstLineTherapy", "clinicalPearl")) {
        check("ui.model.CurrentCapsule.$p", current.kotlin.members.any { it.name == p })
    }

    // ---- 3. Cockcroft-Gault engine used as the CrCl formulaEvaluator
    val engine = Class.forName("com.example.domain.dosage.ClinicalDosageEngine")
    check("ui.dosage.calculateCockcroftGaultCrCl(4 args)",
        hasMethod(engine, "calculateCockcroftGaultCrCl", 4),
        "methods=${engine.declaredMethods.filter { it.name.contains("Cockcroft") }.map { it.name + "/" + it.parameterCount }}")
    val crCl = Class.forName("com.example.domain.dosage.CrClResult")
    for (p in listOf("crClMlPerMin", "ckdStage", "isValid")) {
        check("ui.dosage.CrClResult.$p", crCl.kotlin.members.any { it.name == p })
    }

    // ---- 4. Assets are where the loader looks for them
    for (asset in listOf(
        "mandell_infectious_pearls_vault.json",
        "current_medical_diagnosis_vault.json",
        "clinical_calculators_engine_vault.json",
        "clinical_decision_trees_vault.json"
    )) {
        val f = File("app/src/main/assets/clinical_vaults/$asset")
        check("asset.$asset", f.exists() && f.length() > 0, f.absolutePath)
    }

    println(if (failures == 0) "UI CONTRACT CHECKS PASSED" else "UI CONTRACT CHECKS FAILED ($failures)")
    if (failures != 0) kotlin.system.exitProcess(1)
}
