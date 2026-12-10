package com.example.core.firebase

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckInit"
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

/**
 * Installs the App Check provider.
 *
 * This runs on every debug install, including the APK that is published for clinicians, so its two
 * obligations are: never throw, and never leave Firebase in a state where a *later* Firebase AI call
 * fails for a reason this function could have reported. Both are achieved below by returning an
 * explicit [AppCheckOutcome] instead of silently swallowing problems.
 *
 * Note what this function cannot do: App Check is enforced per-call by the backend, not at init.
 * Installing a provider here cannot make an unregistered debug token pass enforcement, and refusing
 * to install one cannot cause a failure on a project where enforcement is off. The decision that
 * actually matters therefore lives at the AI call site — see `FirebaseGeminiProvider`.
 */
fun configureAppCheck(context: Context, intent: Intent?): AppCheckOutcome {
    return try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }

        if (BuildConfig.DEBUG) {
            configureDebugAppCheck(context, intent)
        } else {
            configureReleaseAppCheck(context)
        }
    } catch (e: Exception) {
        // A missing/malformed google-services.json, no FirebaseApp at all, or an App Check install
        // failure. None of these should be fatal: the assistant degrades to the next tier, and the
        // rest of the app does not depend on App Check.
        Log.e(TAG, "Failed to initialize Firebase App Check: ${e.javaClass.simpleName}: ${e.message}")
        AppCheckOutcome.SKIPPED_NO_FIREBASE
    }
}

/**
 * Debug builds present a debug App Check token. On a debug-signed APK it is *not* Google's well-known
 * debug secret, so it is a unique token that must be registered in the Firebase console before
 * enforcement will accept it.
 *
 * When the token is supplied by the caller (developer via adb extra) it is persisted so the SDK can
 * read it, which is the existing developer workflow and is preserved unchanged. When it is absent —
 * the clinician-install case — we still install the debug factory. The token is then generated on
 * demand and logged; that log line is the only way an operator can learn the token to register.
 * We deliberately do not synthesize or forge a token: a fabricated secret would fail enforcement
 * anyway, and writing one into the SDK's private preference key would be indistinguishable from a
 * real credential in later diagnostics.
 */
private fun configureDebugAppCheck(context: Context, intent: Intent?): AppCheckOutcome {
    val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
    if (!debugToken.isNullOrEmpty()) {
        val persistenceKey = FirebaseApp.getInstance().persistenceKey
        val prefs = context.getSharedPreferences(
            "$DEBUG_STORE_PREFIX$persistenceKey",
            Context.MODE_PRIVATE
        )
        // Synchronous commit() is required before DebugAppCheckProviderFactory initializes.
        prefs.edit()
            .putString(DEBUG_SECRET_KEY, debugToken)
            .commit()
        Log.d(TAG, "App Check debug secret configured successfully.")
    } else {
        // Expected on a clinician install. Not an error, and not actionable by the user — it means
        // "the debug token is generated, and must be registered to pass enforcement". Logged at d,
        // not w/e, so it does not read as a failure in field logs.
        Log.d(
            TAG,
            "No debug token extra supplied; using the generated debug token. " +
                "Register it in the Firebase console if App Check enforcement is enabled."
        )
    }

    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
        DebugAppCheckProviderFactory.getInstance()
    )
    Log.d(TAG, "DebugAppCheckProviderFactory installed.")
    return AppCheckOutcome.DEBUG_PROVIDER_INSTALLED
}

/**
 * Release builds use reCAPTCHA, whose site key is baked into resources at build time and therefore
 * needs no per-install registration. This is the configuration that reaches every installer without
 * any console step, which is why the release variant is the correct shipping artifact.
 */
private fun configureReleaseAppCheck(context: Context): AppCheckOutcome {
    val resId = context.resources.getIdentifier(
        RECAPTCHA_SITE_KEY_RES,
        "string",
        context.packageName
    )
    if (resId == 0) {
        Log.e(TAG, "recaptcha_site_key string resource not found in package.")
        return AppCheckOutcome.SKIPPED_NO_SITE_KEY
    }
    val siteKey = context.getString(resId)
    if (siteKey.isBlank()) {
        Log.e(TAG, "recaptcha_site_key resource string is blank.")
        return AppCheckOutcome.SKIPPED_NO_SITE_KEY
    }
    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
    )
    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
    return AppCheckOutcome.RECAPTCHA_PROVIDER_INSTALLED
}

/**
 * What [configureAppCheck] actually achieved.
 *
 * Returned rather than only logged because "App Check is not going to work" is a fact the assistant
 * needs in order to make a better decision than a blanket retry, and a bare `Unit` return forced
 * every caller to guess.
 */
enum class AppCheckOutcome {
    /** reCAPTCHA installed; needs no per-install registration. */
    RECAPTCHA_PROVIDER_INSTALLED,

    /** Debug factory installed; the token must be registered if enforcement is on. */
    DEBUG_PROVIDER_INSTALLED,

    /** Firebase itself is absent or unusable — AI tiers that need it will fail fast. */
    SKIPPED_NO_FIREBASE,

    /** Release build without a usable reCAPTCHA site key. */
    SKIPPED_NO_SITE_KEY
}
