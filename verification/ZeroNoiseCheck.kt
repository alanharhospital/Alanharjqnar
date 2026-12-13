package com.example.verification

import com.example.domain.clinical.LocalClinicalVault

/**
 * Zero-noise policy (§2 of the bug-fix directive).
 *
 * Reproduces the screenshot failure: a "Severe Malaria" query returned Status Asthmaticus, ARDS,
 * Stroke, Shock and Peptic Ulcer. The cause was substring matching over fields that are identical
 * across every vault entry, so the query matched the *book name* rather than the *disease*.
 */
fun main() {
    var failures = 0
    fun check(name: String, cond: Boolean, detail: String = "") {
        if (!cond) { println("FAIL $name ${if (detail.isBlank()) "" else "($detail)"}"); failures++ }
    }

    // --- the exact screenshot queries -------------------------------------------------------
    val malariaQueries = listOf(
        "Severe Malaria", "malaria", "falciparum malaria", "الملاريا", "ملاريا", "plasmodium"
    )
    val forbidden = listOf(
        "Asthmaticus", "ARDS", "Stroke", "Shock", "Peptic", "Gout", "Cirrhosis", "Dengue",
        "Tuberculosis", "Meningitis", "COPD", "Heart Failure", "Ketoacidosis"
    )

    malariaQueries.forEach { query ->
        val hits = LocalClinicalVault.search(query, limit = 8)
        val titles = hits.map { it.titleEn }
        check("malaria.not.empty[$query]", hits.isNotEmpty(), "returned ${hits.size}")
        forbidden.forEach { bad ->
            check(
                "malaria[$query].excludes.$bad",
                titles.none { it.contains(bad, ignoreCase = true) },
                "got $titles"
            )
        }
    }

    // Exactly one clear answer for the plain query — no "deck dump".
    val plain = LocalClinicalVault.search("Severe Malaria", limit = 8)
    check("malaria.single.card.or.few", plain.size <= 2, "returned ${plain.size}: ${plain.map { it.titleEn }}")
    check("malaria.includes.malaria", plain.any { it.titleEn.contains("Malaria", true) })

    // --- unrelated queries must not pull malaria in either -----------------------------------
    val cardiac = LocalClinicalVault.search("STEMI", limit = 8)
    check("stemi.excludes.malaria", cardiac.none { it.titleEn.contains("Malaria", true) })
    check("stemi.includes.cardiac", cardiac.isNotEmpty())

    val asthma = LocalClinicalVault.search("status asthmaticus", limit = 8)
    check("asthma.excludes.malaria", asthma.none { it.titleEn.contains("Malaria", true) })

    // --- an unknown query returns nothing rather than a default deck -------------------------
    val nonsense = LocalClinicalVault.search("zzzzunknownterm", limit = 8)
    check("unknown.returns.empty", nonsense.isEmpty(), "returned ${nonsense.map { it.titleEn }}")

    if (failures == 0) println("\nZERO-NOISE CHECKS PASSED") else {
        println("\nZERO-NOISE FAILED ($failures)")
        kotlin.system.exitProcess(1)
    }
}
