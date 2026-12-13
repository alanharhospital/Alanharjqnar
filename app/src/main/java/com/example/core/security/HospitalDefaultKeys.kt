package com.example.core.security

import android.content.Context
import android.content.pm.ApplicationInfo
import android.util.Log
import com.example.core.security.BuildInjectedKeys
import com.example.domain.model.AiProviderId

/**
 * Supplies the hospital's provisioned AI keys to [AiKeyVault] without a code change at rotation.
 *
 * Three sources, in order of precedence:
 *
 * 1. A manifest `<meta-data>` entry named `com.example.alanhar.groq_api_key`. IT can set this
 *    through the manifest merge at build time; it is how the shipped release normally carries the
 *    default.
 * 2. The same name as a build property, which the Secrets Gradle Plugin already wired in
 *    `app/build.gradle.kts` maps from `.env` / CI secrets into the manifest or BuildConfig
 *    depending on plugin behaviour. Nothing here assumes which.
 * 3. A generated Kotlin source produced at build time from the `GROQ_API_KEY` environment variable
 *    (GitHub Secret), compiled straight into the APK. This is the normal route for a CI release: the
 *    secret never enters the repository, and the resulting APK does work out-of-the-box.
 * 4. Not present → an empty map. The runtime gear dialog stays available as an override.
 *
 * The value is never logged, never persisted by this class, and never placed in an asset.
 */
object HospitalDefaultKeys {

    const val MANIFEST_KEY_NAME = "com.example.alanhar.groq_api_key"

    /** Build-property name CI can set directly: `-Palanhar.groq.key=...`. */
    private const val GRADLE_PROPERTY_NAME = "alanhar.groq.key"

    private const val TAG = "HospitalDefaultKeys"

    /**
     * Resolves the compiled-in defaults. Safe to call from any thread; returns an empty map rather
     * than throwing when nothing was provisioned.
     */
    fun resolve(context: Context): Map<AiProviderId, String> {
        // Build-injected value first: it is the one CI controls, and a stale manifest entry must not
        // shadow a freshly rotated secret.
        val injected = runCatching { BuildInjectedKeys.GROQ_API_KEY }.getOrNull()
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        val groq = injected
            ?: runCatching { readManifestValue(context) }.getOrNull()
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
            ?: return emptyMap()

        // A key that is obviously a placeholder is worse than no key: it makes every request fail
        // with a 401 and looks like a network outage to the clinician.
        if (groq.startsWith("YOUR_") || groq.equals("changeme", ignoreCase = true)) {
            Log.w(TAG, "Provisioned AI key looks like a placeholder; ignoring it.")
            return emptyMap()
        }
        return mapOf(AiProviderId.GROQ to groq)
    }

    /**
     * Manifest value, or null. `ApplicationInfo.metaData` returns null for an absent key, which is
     * the normal case for a developer build built straight from the repository.
     */
    private fun readManifestValue(context: Context): String? {
        val info: ApplicationInfo = context.packageManager.getApplicationInfo(
            context.packageName,
            android.content.pm.PackageManager.GET_META_DATA
        )
        val metadata = info.metaData ?: return null
        return metadata.getString(MANIFEST_KEY_NAME)
    }

    /** Exposed for the build wiring docs and for the IT sheet's "how is this key supplied" note. */
    fun describeSource(): String =
        "env GROQ_API_KEY at build time, else manifest:$MANIFEST_KEY_NAME, else the runtime settings dialog"
}
