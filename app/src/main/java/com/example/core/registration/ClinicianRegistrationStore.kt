package com.example.core.registration

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject

/**
 * Sprint 6 §2 — the SharedPreferences half of clinician onboarding.
 *
 * Plain `MODE_PRIVATE` SharedPreferences, not EncryptedSharedPreferences. The fields are a name, a
 * department, an email and a WhatsApp number that the clinician is handing to their own hospital;
 * they are app-private on disk. Pulling in `androidx.security.crypto` would add roughly 1.5 MB of
 * Tink to a 35 MB APK, and a keystore invalidation would silently delete the record — for a form
 * whose only job is "did this person introduce themselves", that is a worse trade.
 *
 * Nothing here touches Room. JournalDatabase stays at schema v3.
 *
 * All writes use `apply()` rather than `commit()`: `commit()` blocks the calling thread on a disk
 * sync, and these calls happen from the UI (the register button and the emergency bypass). `apply()`
 * persists on a background thread, which is why it is safe to call from composition callbacks.
 */
class ClinicianRegistrationStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** A clinician who has submitted the form once stays registered permanently. */
    val isRegistered: Boolean
        get() = prefs.getBoolean(KEY_REGISTERED, false) && profile.isComplete

    val profile: ClinicianProfile
        get() = fromJson(prefs.getString(KEY_PROFILE, null))

    /** True once the red button has been used; stops the gate re-opening on every launch. */
    val emergencyBypassUsed: Boolean
        get() = prefs.getBoolean(KEY_BYPASS, false)

    fun markEmergencyBypass() {
        prefs.edit().putBoolean(KEY_BYPASS, true).apply()
    }

    fun save(profile: ClinicianProfile) {
        require(profile.isComplete) { "Registration is incomplete." }
        prefs.edit()
            .putString(KEY_PROFILE, toJson(profile))
            .putBoolean(KEY_REGISTERED, true)
            .putLong(KEY_REGISTERED_AT, System.currentTimeMillis())
            .apply()
    }

    fun validate(candidate: ClinicianProfile): List<RegistrationError> =
        ClinicianValidation.validate(candidate)

    fun clear() {
        prefs.edit().clear().apply()
    }

    private fun toJson(profile: ClinicianProfile): String = buildString {
        append("{")
        append("\"fullName\":\"").append(escape(profile.fullName)).append("\",")
        append("\"department\":\"").append(escape(profile.department)).append("\",")
        append("\"email\":\"").append(escape(profile.email)).append("\",")
        append("\"whatsapp\":\"").append(escape(profile.whatsapp)).append("\"")
        append("}")
    }

    /** Minimal JSON string escaping: quotes, backslashes and control characters. */
    private fun escape(value: String): String = buildString {
        value.forEach { ch ->
            when {
                ch == '"' -> append("\\\"")
                ch == '\\' -> append("\\\\")
                ch == '\n' -> append("\\n")
                ch == '\r' -> append("\\r")
                ch == '\t' -> append("\\t")
                ch.code < 0x20 -> append(" ")
                else -> append(ch)
            }
        }
    }

    private fun fromJson(raw: String?): ClinicianProfile {
        if (raw.isNullOrBlank()) return ClinicianProfile()
        return runCatching {
            val o = JSONObject(raw)
            ClinicianProfile(
                fullName = o.optString("fullName"),
                department = o.optString("department"),
                email = o.optString("email"),
                whatsapp = o.optString("whatsapp")
            )
        }.getOrDefault(ClinicianProfile())
    }

    companion object {
        private const val PREFS_NAME = "alanhar_clinician_registration"
        private const val KEY_PROFILE = "profile_json"
        private const val KEY_REGISTERED = "is_registered"
        private const val KEY_REGISTERED_AT = "registered_at"
        private const val KEY_BYPASS = "emergency_bypass_used"
    }
}

/**
 * Whether the gate should be shown on this launch.
 *
 * Registered clinicians never see it. A clinician who already took the bypass does not see it again
 * in the same installation — re-prompting someone who declined once turns a growth gate into an
 * obstacle, and the whole point is that they are already being useful with the app.
 */
fun shouldShowRegistrationGate(isRegistered: Boolean, emergencyBypassUsed: Boolean): Boolean =
    !isRegistered && !emergencyBypassUsed
