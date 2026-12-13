package com.example.verification

import com.example.data.remote.ai.ClinicalReasoning
import com.example.domain.model.ClinicalCaseInput
import com.example.domain.model.MissingPriority
import com.example.domain.model.PatientSex

/**
 * The Case Analyzer's clinical judgement, asserted rather than described.
 *
 * Every check below corresponds to a real complaint from the ward: "it always asks for an ABG", "it
 * always asks for a chest film", "the differential is empty or the same three lines", "malaria gets a
 * respiratory workup". A prompt alone cannot be trusted for this — the model can be bypassed by a
 * timeout — so the deterministic path that answers when the model is silent encodes the same rules and
 * is tested here.
 */
fun main() {
    var failures = 0
    fun check(name: String, cond: Boolean, detail: String = "") {
        if (!cond) { println("FAIL $name ${if (detail.isBlank()) "" else "($detail)"}"); failures++ }
    }

    // ---------------------------------------------------------------- malaria gets a malaria workup
    val malaria = ClinicalCaseInput(
        chiefComplaint = "Fever, chills and confusion for 3 days",
        preliminaryDiagnosis = "Severe falciparum malaria",
        temperatureCelsius = "39.2",
        spo2Percent = "97",
        respiratoryRateBpm = "20",
        gcsScore = "14",
        sex = PatientSex.MALE
    )
    check("malaria.detected", ClinicalReasoning.isMalaria(malaria))
    val malariaWorkup = ClinicalReasoning.investigationsFor(malaria, isArabic = false)
    val malariaText = malariaWorkup.joinToString(" ") { it.investigationEn }.lowercase()
    check("malaria.films", malariaText.contains("thick and thin blood films"))
    check("malaria.rdt", malariaText.contains("rapid diagnostic test"))
    check("malaria.platelets", malariaText.contains("platelet"))
    check("malaria.glucose", malariaText.contains("glucose"))

    // Normal saturations and normal respiratory rate: no gas, no chest film. This is the core complaint.
    check("malaria.no.abg.without.trigger",
        malariaWorkup.none { it.investigationEn.contains("Arterial blood gas") })
    check("malaria.no.cxr.without.trigger",
        malariaWorkup.none { it.investigationEn.contains("Chest radiograph") })
    // And no blood cultures on a malaria-only presentation: they would be a routine add-on.
    check("malaria.no.routine.cultures", !malariaText.contains("blood cultures"))

    // Every investigation must carry a stated reason — that is what makes it a recommendation, not an order.
    check("investigations.always.justified",
        malariaWorkup.all { it.rationaleEn.isNotBlank() && it.investigationEn.isNotBlank() })

    // ---------------------------------------------------------------- triggers fire when they should
    val hypoxic = malaria.copy(spo2Percent = "88", respiratoryRateBpm = "32")
    check("trigger.abg.on.hypoxia",
        ClinicalReasoning.needsAbg(hypoxic))
    check("trigger.cxr.on.hypoxia",
        ClinicalReasoning.needsChestImaging(hypoxic))
    val hypoxicWorkup = ClinicalReasoning.investigationsFor(hypoxic, isArabic = false)
    val abg = hypoxicWorkup.firstOrNull { it.investigationEn.contains("Arterial blood gas") }
    check("trigger.abg.carries.the.number", abg?.rationaleEn?.contains("88") == true)
    check("trigger.cxr.carries.the.number",
        hypoxicWorkup.firstOrNull { it.investigationEn.contains("Chest radiograph") }
            ?.rationaleEn?.contains("88") == true)

    // Lactate alone is enough for a gas; a focal chest finding alone is enough for imaging.
    check("trigger.abg.on.lactate",
        ClinicalReasoning.needsAbg(ClinicalCaseInput(lactateMmolL = "3.4")))
    check("trigger.cxr.on.focal.findings",
        ClinicalReasoning.needsChestImaging(
            ClinicalCaseInput(physicalExamFindings = "Right basal crackles and dullness")
        ))

    // A normal, non-respiratory case must not attract respiratory tests.
    val renalColic = ClinicalCaseInput(
        chiefComplaint = "Left flank pain radiating to the groin",
        spo2Percent = "98",
        respiratoryRateBpm = "16",
        temperatureCelsius = "36.9"
    )
    check("normal.case.no.abg", !ClinicalReasoning.needsAbg(renalColic))
    check("normal.case.no.cxr", !ClinicalReasoning.needsChestImaging(renalColic))

    // ---------------------------------------------------------------- differential is ranked and real
    val ddx = ClinicalReasoning.deterministicDifferential(malaria, isArabic = false)
    check("ddx.malaria.not.empty", ddx.isNotEmpty())
    check("ddx.malaria.first.is.malaria",
        ddx.firstOrNull()?.conditionName?.lowercase()?.contains("falciparum") == true)
    check("ddx.malaria.has.sepsis.alternative", ddx.any { it.conditionName.contains("Sepsis") })
    check("ddx.carries.positive.feature",
        ddx.first().supportingFeatures.any { it.contains("39.2") })
    check("ddx.carries.criteria", ddx.first().diagnosticCriteria.isNotBlank())
    check("ddx.carries.reference",
        ddx.first().supportingReferences.any { it.contains("Harrison") })
    // Each differential must name the investigations that would settle it.
    check("ddx.carries.investigations", ddx.first().evaluationInvestigations.isNotEmpty())

    // An empty case is not given an invented differential.
    check("ddx.empty.when.case.empty",
        ClinicalReasoning.deterministicDifferential(ClinicalCaseInput(), isArabic = false).isEmpty())

    // Arabic output stays Arabic — same object, no locale involved.
    val arabicDdx = ClinicalReasoning.deterministicDifferential(malaria, isArabic = true)
    check("ddx.arabic.first.is.arabic",
        arabicDdx.first().conditionName.contains("\u0645\u0644\u0627\u0631\u064a\u0627"))

    // ---------------------------------------------------------------- missing information is justified
    val gaps = ClinicalReasoning.decisionBlockingGaps(malaria, isArabic = false)
    check("gaps.no.abg.without.trigger",
        gaps.none { it.fieldName.contains("Arterial blood gas") })
    check("gaps.creatinine.when.absent", gaps.any { it.fieldName.contains("creatinine") })
    check("gaps.each.says.why", gaps.all { it.whyItMatters.length > 30 })

    // With a documented hypoxia trigger, an absent gas *is* essential.
    val hypoxicGaps = ClinicalReasoning.decisionBlockingGaps(hypoxic, isArabic = false)
    check("gaps.abg.essential.under.trigger",
        hypoxicGaps.any {
            it.fieldName.contains("Arterial blood gas") && it.priority == MissingPriority.ESSENTIAL
        })

    if (failures == 0) println("\nCLINICAL REASONING CHECKS PASSED") else {
        println("\nCLINICAL REASONING FAILED ($failures)")
        kotlin.system.exitProcess(1)
    }
}
