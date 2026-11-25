package com.example.core.security

/**
 * Pure Kotlin clinical security and resilience guard for offline drug search,
 * zero-crash execution, and de-identified clipboard export.
 */
object ClinicalSecurityGuard {

    private const val MAX_CLINICAL_INPUT_LENGTH = 512

    private val maliciousMarkupRegex = Regex(
        pattern = "(?i)<\\s*/?\\s*(script|iframe|object|embed|style|svg|math|form|input|meta|link)[^>]*>|javascript\\s*:|data\\s*:\\s*text/html|vbscript\\s*:",
    )

    private val htmlTagRegex = Regex("<[^>]{1,120}>")

    private val sqlOrShellTokenRegex = Regex(
        pattern = "(?i)(\\b(union\\s+select|drop\\s+table|insert\\s+into|delete\\s+from|xp_cmdshell)\\b|--|;\\s*(drop|delete|shutdown)|`)"
    )

    private val controlCharsRegex = Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F\\u007F]")

    private val mrnPattern = Regex(
        pattern = "(?i)\\b(MRN|Medical\\s*Record(?:\\s*Number)?|Patient\\s*ID|File\\s*No|National\\s*ID|Iqama)\\s*[:#-]?\\s*[A-Z0-9-]{4,20}\\b"
    )

    private val phonePattern = Regex(
        pattern = "(?:\\+?\\d{1,3}[\\s.-]?)?(?:\\(\\d{2,4}\\)[\\s.-]?|\\d{2,4}[\\s.-])\\d{3,4}[\\s.-]\\d{3,4}|\\b05\\d{8}\\b|\\b\\+9665\\d{8}\\b|\\b\\d{9,15}\\b"
    )

    private val fullNameLabelPattern = Regex(
        pattern = "(?i)\\b(Patient\\s*Name|Full\\s*Name|Name|اسم\\s*المريض|الاسم\\s*الكامل)\\s*[:=-]\\s*([^\\n,;]{2,50})"
    )

    /**
     * Strips injection tokens, control characters, and malicious markup while enforcing length limits.
     */
    fun sanitizeClinicalInput(input: String): String {
        if (input.isEmpty()) return ""
        return safeExecute(fallback = "") {
            var cleaned = input.take(MAX_CLINICAL_INPUT_LENGTH)
            cleaned = controlCharsRegex.replace(cleaned, "")
            cleaned = maliciousMarkupRegex.replace(cleaned, " ")
            cleaned = htmlTagRegex.replace(cleaned, " ")
            cleaned = sqlOrShellTokenRegex.replace(cleaned, " ")
            cleaned.replace(Regex("\\s+"), " ").trim()
        }
    }

    /**
     * Zero-crash execution wrapper that catches all runtime exceptions and returns [fallback].
     */
    inline fun <T> safeExecute(fallback: T, block: () -> T): T {
        return try {
            block()
        } catch (_: Throwable) {
            fallback
        }
    }

    /**
     * Masks MRNs, phone numbers, and labeled patient names in clinical text prior to clipboard export.
     */
    fun deIdentifyPatientText(text: String): String {
        if (text.isEmpty()) return ""
        return safeExecute(fallback = "[REDACTED CLINICAL TEXT]") {
            var scrubbed = text
            scrubbed = mrnPattern.replace(scrubbed, "[REDACTED-MRN]")
            scrubbed = fullNameLabelPattern.replace(scrubbed) { match ->
                val label = match.groupValues.getOrNull(1) ?: "Patient Name"
                "$label: [REDACTED-NAME]"
            }
            scrubbed = phonePattern.replace(scrubbed, "[REDACTED-PHONE]")
            scrubbed
        }
    }
}
