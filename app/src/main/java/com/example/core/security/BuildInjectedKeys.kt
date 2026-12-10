package com.example.core.security

/**
 * Build-time injected credentials.
 *
 * **This checked-in stub is intentionally blank.** The CI "Inject build-time AI key" step rewrites
 * this file before compilation, substituting the value of the `GROQ_API_KEY` environment variable
 * (a GitHub Secret) into [GROQ_API_KEY]. The file is restored to this stub afterwards, so a secret
 * never reaches a commit and the repository always compiles from a clean clone.
 *
 * Why a generated Kotlin source rather than `.env`: the Secrets Gradle Plugin folds `.env` contents
 * into generated *Java*, where a stray quote fails the build with an unlocatable syntax error. A
 * Kotlin constant has no such failure mode, and a blank constant simply means "not provisioned".
 *
 * Do not put a real key here by hand. If this file ever contains one, rotate it — anything in the
 * repository, and anything inside an APK, must be assumed public.
 */
object BuildInjectedKeys {
    const val GROQ_API_KEY: String = ""
}
