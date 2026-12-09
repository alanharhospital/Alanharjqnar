package com.example.core.registration

import java.net.URLEncoder

/**
 * Sprint 6 §2 — the pure half of clinician onboarding.
 *
 * Deliberately free of Android types so the gate rules, the validation and the WhatsApp link can be
 * executed by the headless verification probe. The SharedPreferences-backed half lives in
 * `ClinicianRegistrationStore.kt`. Everything a defect here would silently break (wrong gate, dead
 * deep link, rejected valid number) is therefore provable without a device.
 */
data class ClinicianProfile(
    val fullName: String = "",
    val department: String = "",
    val email: String = "",
    val whatsapp: String = ""
) {
    val isComplete: Boolean
        get() = fullName.isNotBlank() && department.isNotBlank() &&
            email.isNotBlank() && whatsapp.isNotBlank()

    fun fullNameOrDash(): String = fullName.ifBlank { "—" }
    fun departmentOrDash(): String = department.ifBlank { "—" }
}

enum class RegistrationError {
    NAME_TOO_SHORT,
    DEPARTMENT_REQUIRED,
    EMAIL_INVALID,
    WHATSAPP_INVALID
}

/**
 * Validation rules, shared by the form and the probe.
 *
 * The WhatsApp check is loose on purpose: Yemeni numbers arrive as `77…`, `+96777…`, `0096777…` and
 * `967 771 422 070`. Rejecting a valid clinician at the front door over a plus sign is a worse
 * failure than accepting a malformed one, so we only require 9–15 digits after stripping punctuation.
 */
object ClinicianValidation {

    private val EMAIL_REGEX = Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

    fun validate(candidate: ClinicianProfile): List<RegistrationError> {
        val errors = mutableListOf<RegistrationError>()
        if (candidate.fullName.trim().length < 3) errors += RegistrationError.NAME_TOO_SHORT
        if (candidate.department.isBlank()) errors += RegistrationError.DEPARTMENT_REQUIRED
        if (!EMAIL_REGEX.matches(candidate.email.trim())) errors += RegistrationError.EMAIL_INVALID
        val digits = candidate.whatsapp.filter { it.isDigit() }
        if (digits.length !in 9..15) errors += RegistrationError.WHATSAPP_INVALID
        return errors
    }
}

/**
 * Which parts of the app the registration gate may lock.
 *
 * The directive is absolute: **every** offline clinical tool stays open to an unregistered clinician
 * — Case Analyzer, formulary, the seven bedside scales, the vaults. Only the AI assistant is gated.
 * Encoding the decision as an enum means a future screen must make an explicit choice rather than
 * inheriting "locked" by accident during an emergency.
 */
enum class GatedFeature { AI_ASSISTANT, LIVE_PUBMED }

object RegistrationPolicy {
    fun isLocked(feature: GatedFeature, isRegistered: Boolean): Boolean = when (feature) {
        GatedFeature.AI_ASSISTANT -> !isRegistered
        // Live literature stays open: it is a reading tool, not a consultation. Blocking it on a
        // night shift to force a signup form is precisely the delay the emergency bypass exists for.
        GatedFeature.LIVE_PUBMED -> false
    }
}

/** Admin directory and the outward-facing constants (§4, §5). */
object HospitalContact {

    const val ADMIN_WHATSAPP_NUMBER: String = "967771422070"

    /** Official hospital org download location — `alanharhospital`, not the non-existent typo org. */
    const val APK_DOWNLOAD_URL: String =
        "https://github.com/alanharhospital/releases/latest/download/Al-Anhar-Journal.apk"

    /** `wa.me` wants digits only: no plus, no spaces, no leading zeros. */
    fun whatsappDeepLink(number: String, message: String): String {
        val digits = number.filter { it.isDigit() }.trimStart('0')
        return "https://wa.me/$digits?text=${URLEncoder.encode(message, "UTF-8")}"
    }

    /**
     * The message template from the directive with the clinician's identity filled in.
     * Falls back to an em dash rather than printing the string "null" to the hospital.
     */
    fun adminMessage(profile: ClinicianProfile, inquiry: String): String {
        val subject = inquiry.ifBlank { "استفسار عام" }
        return "السلام عليكم إدارة مستشفى الأنهار، أنا الزميل: ${profile.fullNameOrDash()} " +
            "- تخصص: ${profile.departmentOrDash()} - بخصوص تطبيق Al-Anhar Journal: $subject"
    }
}
