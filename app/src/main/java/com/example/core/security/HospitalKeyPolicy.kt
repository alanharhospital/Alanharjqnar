package com.example.core.security

/**
 * Pure resolution rules for the hospital-provisioned AI key.
 *
 * Lives outside [AiKeyVault] because the vault itself needs `AndroidKeyStore` and cannot be
 * exercised headlessly, while this decision — which of two keys wins, and whether a revocation
 * applies — is exactly the part that must never regress. No Android imports allowed here.
 */
object HospitalKeyPolicy {

    /** Rejected as "provisioned" because they make every request fail with a 401. */
    private val PLACEHOLDER_PREFIXES = listOf("YOUR_", "your_")
    private const val PLACEHOLDER_EXACT = "changeme"

    /**
     * Trim and reject blanks and obvious placeholders.
     *
     * A placeholder that reaches the network is worse than no key: the clinician sees a generic
     * failure and reads it as an outage rather than a provisioning mistake.
     */
    fun sanitize(raw: String?): String? {
        val trimmed = raw?.trim() ?: return null
        if (trimmed.isEmpty()) return null
        if (trimmed.equals(PLACEHOLDER_EXACT, ignoreCase = true)) return null
        if (PLACEHOLDER_PREFIXES.any { trimmed.startsWith(it) }) return null
        return trimmed
    }

    /**
     * The key to actually use.
     *
     * An administrator-saved key always beats the provisioned default, because the person in front
     * of the device is the one who knows whether the default still works. A revocation suppresses
     * the default but never the saved key — revocation is about the directory's key, not the
     * device's.
     */
    fun effectiveKey(stored: String?, provisioned: String?, revoked: Boolean): String? {
        sanitize(stored)?.let { return it }
        if (revoked) return null
        return sanitize(provisioned)
    }

    /** True when [effectiveKey] would return the provisioned default rather than a saved key. */
    fun isUsingProvisionedDefault(stored: String?, provisioned: String?, revoked: Boolean): Boolean =
        sanitize(stored) == null && !revoked && sanitize(provisioned) != null

    /** True when the settings sheet should show the key field at all. */
    fun needsAdministratorEntry(stored: String?, provisioned: String?, revoked: Boolean): Boolean =
        effectiveKey(stored, provisioned, revoked) == null
}
