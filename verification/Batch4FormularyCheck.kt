// BATCH 4 verification probe — formulary merge, gap closure, paediatric renal dosing.
//
// Every claim the directive makes about the merged formulary is asserted here against the real
// shipped assets, so a regression in the JSON (a dropped drug, a typo'd syndrome id, a lost CrCl
// tier) fails the build instead of silently emptying a bedside card.

import com.example.core.clinical.ClinicalGraphRuntimeEngine
import com.example.core.storage.ExtendedVaultLoader
import com.example.domain.clinical.model.AgeUnit
import com.example.domain.clinical.model.PediatricRenalDosing
import com.example.domain.clinical.model.TherapeuticsStatus
import kotlinx.coroutines.runBlocking
import kotlin.math.abs

private var failures = 0
private fun check(name: String, ok: Boolean, detail: String = "") {
    if (ok) println("PASS  $name") else { failures++; println("FAIL  $name  $detail") }
}
private fun near(a: Double, b: Double, tol: Double = 0.05) = abs(a - b) <= tol

fun main() = runBlocking {
    val loader = ExtendedVaultLoader.getInstance()
    val engine = ClinicalGraphRuntimeEngine.getInstance(loader)
    val drugs = loader.readPharmacopeia()
    val byId = drugs.associateBy { it.drugId }

    // ---- 1. merged master deck --------------------------------------------------------------
    println("master formulary: ${drugs.size} monographs")
    check("master.count>=28", drugs.size >= 28, "${drugs.size}")
    val required = listOf(
        "TERLIPRESSIN", "OCTREOTIDE", "CEFTRIAXONE", "DEXAMETHASONE", "VANCOMYCIN_ORAL",
        "N_ACETYLCYSTEINE", "DIAZEPAM", "LEVETIRACETAM", "ALTEPLASE", "PREDNISOLONE",
        "SALBUTAMOL", "AMOXICILLIN", "CLARITHROMYCIN", "OMEPRAZOLE", "COLCHICINE"
    )
    required.forEach { id -> check("master.has.$id", byId.containsKey(id)) }
    // every monograph must carry real CrCl tiers, not a placeholder sentence
    val noTiers = drugs.filter { d -> d.renalBands.size < 4 }.map { "${it.drugId}:${it.renalBands.size}" }
    check("master.everyDrugHas4RenalTiers", noTiers.isEmpty(), noTiers.joinToString(", "))
    val placeholder = drugs.filter { it.renalAdjustmentMatrix.values.any { v -> v.contains("حسب البروتوكول السريري") } }
    check("master.noPlaceholderRenalText", placeholder.isEmpty(), placeholder.map { it.drugId }.joinToString(", "))

    // ---- 2. oral vs IV vancomycin are distinct and correctly routed --------------------------
    val oralV = byId["VANCOMYCIN_ORAL"]
    val ivV = byId["VANCOMYCIN"]
    check("vancomycin.oral.exists", oralV != null)
    check("vancomycin.oral.isOralOnly", oralV?.isOralOnly == true, oralV?.route.orEmpty())
    check("vancomycin.iv.notOralOnly", ivV?.isOralOnly == false, ivV?.route.orEmpty())

    // ---- 3. approval status lifts the pending-pharmacy banner --------------------------------
    listOf("ARTESUNATE", "AMIODARONE", "MAGNESIUM_SULFATE").forEach { id ->
        check("approval.$id", byId[id]?.isApprovedCriticalStock == true, byId[id]?.approvalStatus.orEmpty())
    }

    // ---- 4. the 11 original gaps must now resolve -------------------------------------------
    val gaps = listOf(
        "CLOSTRIDIOIDES_DIFFICILE", "COPD_EXACERBATION", "ARDS_BERLIN", "SEVERE_DENGUE",
        "ACUTE_LIVER_FAILURE", "VARICEAL_BLEEDING", "ISCHEMIC_STROKE", "STATUS_EPILEPTICUS",
        "ACETAMINOPHEN_TOXICITY", "ACUTE_GOUTY_ARTHRITIS", "HELICOBACTER_PYLORI_PUD"
    )
    var drugBound = 0
    var protocolBound = 0
    gaps.forEach { syn ->
        val r = engine.bedsideTherapeuticsForSyndrome(syn, 60.0, false)
        when (r.status) {
            TherapeuticsStatus.BOUND -> { drugBound++; println("BOUND      $syn -> ${r.cards.map { it.drugId }}") }
            TherapeuticsStatus.SUPPORTIVE_PROTOCOL -> {
                protocolBound++
                println("PROTOCOL   $syn -> ${r.supportiveProtocols.size} steps")
            }
            else -> println("STILL-GAP  $syn -> ${r.status}")
        }
        check("gap.$syn.resolves", r.status == TherapeuticsStatus.BOUND || r.status == TherapeuticsStatus.SUPPORTIVE_PROTOCOL,
            r.status.toString())
        check("gap.$syn.notEmpty", r.cards.isNotEmpty() || r.supportiveProtocols.isNotEmpty())
    }
    println("GAP CLOSURE: $drugBound drug-bound + $protocolBound protocol-bound = ${drugBound + protocolBound}/11")
    check("gap.all11Closed", drugBound + protocolBound == 11, "$drugBound+$protocolBound")

    // ---- 5. supportive protocols are real, bilingual content ---------------------------------
    val ards = engine.bedsideTherapeuticsForSyndrome("ARDS_BERLIN", 60.0, false)
    check("ards.noFabricatedDrug", ards.cards.isEmpty())
    check("ards.hasPronePositioning",
        ards.supportiveProtocols.any { it.labelEn.contains("Prone", ignoreCase = true) })
    val dengue = engine.bedsideTherapeuticsForSyndrome("SEVERE_DENGUE", 60.0, false)
    check("dengue.noFabricatedDrug", dengue.cards.isEmpty())
    check("dengue.crystalloidProtocol",
        dengue.supportiveProtocols.any { it.labelEn.contains("crystalloid", ignoreCase = true) })

    // ---- 6. paediatric age normalisation ----------------------------------------------------
    check("age.3days", near(PediatricRenalDosing.toYears(3.0, AgeUnit.DAYS), 0.0082, 0.001))
    check("age.9months", near(PediatricRenalDosing.toYears(9.0, AgeUnit.MONTHS), 0.739, 0.02))
    check("age.7years", near(PediatricRenalDosing.toYears(7.0, AgeUnit.YEARS), 7.0))

    // ---- 7. height estimation branches ------------------------------------------------------
    check("height.neonate", near(PediatricRenalDosing.estimatedHeightCm(0.25), 56.0, 0.5),
        PediatricRenalDosing.estimatedHeightCm(0.25).toString())
    check("height.infant12mo", near(PediatricRenalDosing.estimatedHeightCm(1.0), 83.0, 0.5),
        PediatricRenalDosing.estimatedHeightCm(1.0).toString())
    check("height.5years", near(PediatricRenalDosing.estimatedHeightCm(5.0), 107.0, 0.5),
        PediatricRenalDosing.estimatedHeightCm(5.0).toString())

    // ---- 8. bedside Schwartz (2009) ---------------------------------------------------------
    // 0.413 * 100 cm / 0.5 mg/dL = 82.6 mL/min/1.73m2
    check("schwartz.knownValue", near(PediatricRenalDosing.bedsideSchwartzEgfr(100.0, 0.5) ?: 0.0, 82.6, 0.1),
        PediatricRenalDosing.bedsideSchwartzEgfr(100.0, 0.5).toString())
    check("schwartz.rejectsZeroScr", PediatricRenalDosing.bedsideSchwartzEgfr(100.0, 0.0) == null)
    check("schwartz.rejectsZeroHeight", PediatricRenalDosing.bedsideSchwartzEgfr(0.0, 0.5) == null)

    // ---- 9. dispatch: paediatric vs adult ---------------------------------------------------
    val child = PediatricRenalDosing.resolveRenalClearance(
        ageYears = 4.0, heightCm = null, serumCreatinineMgDl = 0.4, isFemale = false, adultWeightKg = 16.0
    )
    check("dispatch.child.usesSchwartz",
        child.source == PediatricRenalDosing.ClearanceSource.BEDSIDE_SCHWARTZ && child.isPediatric)
    check("dispatch.child.heightEstimated", child.heightEstimated)
    check("dispatch.child.valid", child.isValid && child.crClMlPerMin > 20.0, child.crClMlPerMin.toString())

    val adult = PediatricRenalDosing.resolveRenalClearance(
        ageYears = 60.0, heightCm = 175.0, serumCreatinineMgDl = 1.0, isFemale = false, adultWeightKg = 70.0
    )
    check("dispatch.adult.usesCockcroftGault",
        adult.source == PediatricRenalDosing.ClearanceSource.COCKCROFT_GAULT && !adult.isPediatric)
    check("dispatch.adult.value", near(adult.crClMlPerMin, 77.8, 0.5), adult.crClMlPerMin.toString())

    // measured height must win over the estimate
    val measured = PediatricRenalDosing.resolveRenalClearance(
        ageYears = 4.0, heightCm = 110.0, serumCreatinineMgDl = 0.4, isFemale = false, adultWeightKg = 16.0
    )
    check("dispatch.child.measuredHeightWins", !measured.heightEstimated && near(measured.heightCm, 110.0))

    // ---- 10. paediatric flag reaches the bedside card ---------------------------------------
    val pedsCard = engine.bedsideTherapeuticsForSyndrome("SEVERE_FALCIPARUM_MALARIA", 45.0, false, isPediatricEstimate = true)
    check("bedside.pedsFlagPropagates", pedsCard.isPediatricRenalEstimate)
    check("bedside.pedsHasNelsonDose", pedsCard.cards.any { it.pediatricDose.isNotBlank() },
        pedsCard.cards.joinToString { "${it.drugId}='${it.pediatricDose}'" })

    // ---- 11. Section 11 registry ------------------------------------------------------------
    val registry = loader.readGlobalRegistry()
    println("global registry: ${registry.size} sources")
    check("registry.count>=370", registry.size >= 370, "${registry.size}")
    check("registry.noGithub", registry.none { it.url.contains("github.com") || it.url.contains("gitlab.com") })
    check("registry.allCategorised", registry.all { it.category.isNotBlank() })
    check("registry.allOpenable", registry.all { it.isOpenable })

    // ---- 12. tools must never leak into patient-facing assets -------------------------------
    val assetsDir = java.io.File("app/src/main/assets")
    val leaked = assetsDir.walkTopDown().filter { it.isFile }.filter { f ->
        runCatching { f.readText() }.getOrDefault("").contains("github.com/alanharhospital") ||
            runCatching { f.readText() }.getOrDefault("").contains("github.com/")
    }.map { it.name }.toList()
    check("leak.noGithubInAssets", leaked.isEmpty(), leaked.joinToString(", "))
    check("leak.toolboxStaysAtRoot", java.io.File("TOOLBOX.md").exists())

    // ---- report -----------------------------------------------------------------------------
    println()
    if (failures == 0) {
        println("BATCH-4 FORMULARY & PEDIATRIC CHECKS PASSED")
    } else {
        println("BATCH-4 FORMULARY & PEDIATRIC CHECKS FAILED ($failures)")
        throw IllegalStateException("batch-4 integrity broken")
    }
}
