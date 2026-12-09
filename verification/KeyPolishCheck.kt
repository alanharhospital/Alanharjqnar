package com.example.verification

import com.example.core.security.HospitalKeyPolicy

/**
 * The hospital-default key rules. Pure: no AndroidKeyStore, no filesystem, no device needed.
 * These are the assertions that must hold for "the assistant works on first launch".
 */
fun main() {
    var failures = 0
    fun check(name: String, cond: Boolean) {
        if (!cond) { println("FAIL $name"); failures++ }
    }

    // --- sanitize: a bad key must never reach the network ---
    check("sanitize.blank", HospitalKeyPolicy.sanitize("   ") == null)
    check("sanitize.null", HospitalKeyPolicy.sanitize(null) == null)
    check("sanitize.trim", HospitalKeyPolicy.sanitize("  gsk_abc  ") == "gsk_abc")
    check("sanitize.placeholder.upper", HospitalKeyPolicy.sanitize("YOUR_GROQ_KEY") == null)
    check("sanitize.placeholder.lower", HospitalKeyPolicy.sanitize("changeme") == null)

    // --- effectiveKey: precedence order ---
    check("effective.provisioned.only",
        HospitalKeyPolicy.effectiveKey(stored = null, provisioned = "gsk_default", revoked = false) == "gsk_default")
    check("effective.stored.wins",
        HospitalKeyPolicy.effectiveKey(stored = "gsk_admin", provisioned = "gsk_default", revoked = false) == "gsk_admin")
    check("effective.revoked.suppresses.default",
        HospitalKeyPolicy.effectiveKey(stored = null, provisioned = "gsk_default", revoked = true) == null)
    check("effective.revoked.keeps.stored",
        HospitalKeyPolicy.effectiveKey(stored = "gsk_admin", provisioned = "gsk_default", revoked = true) == "gsk_admin")
    check("effective.nothing.provisioned",
        HospitalKeyPolicy.effectiveKey(stored = null, provisioned = null, revoked = false) == null)
    check("effective.blank.stored.falls.through",
        HospitalKeyPolicy.effectiveKey(stored = "  ", provisioned = "gsk_default", revoked = false) == "gsk_default")

    // --- honesty flags used by the IT sheet ---
    check("isDefault.true",
        HospitalKeyPolicy.isUsingProvisionedDefault(stored = null, provisioned = "gsk_default", revoked = false))
    check("isDefault.false.when.saved",
        !HospitalKeyPolicy.isUsingProvisionedDefault(stored = "gsk_admin", provisioned = "gsk_default", revoked = false))
    check("isDefault.false.when.revoked",
        !HospitalKeyPolicy.isUsingProvisionedDefault(stored = null, provisioned = "gsk_default", revoked = true))
    check("needsEntry.true",
        HospitalKeyPolicy.needsAdministratorEntry(stored = null, provisioned = null, revoked = false))
    check("needsEntry.false.with.default",
        !HospitalKeyPolicy.needsAdministratorEntry(stored = null, provisioned = "gsk_default", revoked = false))

    if (failures == 0) println("\nKEY-POLISH CHECKS PASSED (16)") else {
        println("\nKEY-POLISH FAILED ($failures)")
        kotlin.system.exitProcess(1)
    }
}
