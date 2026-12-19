package com.example.verification

import com.example.domain.updates.AppUpdateManifest
import java.io.File

/**
 * PR-011 — the in-app updater's decisions, executed.
 *
 * The parts that can be wrong here are not visual, they are consequential: *should this clinician be
 * interrupted*, and *may this URL be installed*. Both are answered in pure Kotlin precisely so they can
 * be answered here, on every build, without a phone, a network or a gateway.
 *
 * The checks that matter most are the refusals: a manifest that would downgrade the app, a URL that is
 * plaintext, and a URL on a foreign host. A false "update available" costs nothing but a tap; a false
 * "trusted URL" is how an unsigned package reaches a hospital device.
 */
fun main() {
    var failures = 0
    var checks = 0

    fun check(name: String, cond: Boolean, detail: String = "") {
        checks++
        if (!cond) {
            println("FAIL $name ${if (detail.isBlank()) "" else "($detail)"}")
            failures++
        }
    }

    val live = """
        {
          "latest_version_code": 2,
          "latest_version_name": "1.5.1",
          "release_notes": "إصلاح توجيه المساعد القحوي السريري، فصل سياق السحايا، وتفعيل التحديث التلقائي المباشر.",
          "apk_download_url": "https://github.com/alanharhospital/Alanharjqnar/releases/latest/download/Al-Anhar-Journal.apk",
          "is_critical": false
        }
    """.trimIndent()

    // ------------------------------------------------------------------ 1. the contract parses
    val manifest = AppUpdateManifest.parse(live)
    check("manifest.parses", manifest != null)
    if (manifest != null) {
        check("manifest.code", manifest.latestVersionCode == 2, "${manifest.latestVersionCode}")
        check("manifest.name", manifest.latestVersionName == "1.5.1")
        check("manifest.critical.default", !manifest.isCritical)
        // Verbatim, not summarised: the notes are the owner's words about what changed.
        check("manifest.notes.verbatim", manifest.releaseNotes.startsWith("إصلاح توجيه المساعد القحوي"))
        check("manifest.url.asset", manifest.apkDownloadUrl.endsWith("Al-Anhar-Journal.apk"))
    }

    // ------------------------------------------------------------------ 2. when to interrupt
    check("version.newer", manifest?.isNewerThan(1) == true)
    check("version.equal.is.not.an.update", manifest?.isNewerThan(2) == false)
    check("version.older.never.offered", manifest?.isNewerThan(3) == false, "a downgrade is refused by Android")

    // ------------------------------------------------------------------ 3. which URL may be installed
    check("url.github.trusted", manifest?.trustedDownloadUrl(AppUpdateManifest.GITHUB_HOST) != null)
    check("url.official.trusted.for.github", manifest?.trustedDownloadUrl(AppUpdateManifest.OFFICIAL_HOST) == null)
    check(
        "url.official.trusted.for.own.host",
        AppUpdateManifest.parse(live.replace("https://github.com", "https://ai.alanharhospital.com"))
            ?.trustedDownloadUrl() != null
    )
    check(
        "url.subdomain.trusted",
        AppUpdateManifest.parse(live.replace("https://github.com", "https://cdn.ai.alanharhospital.com"))
            ?.trustedDownloadUrl() != null
    )
    check(
        "url.plaintext.refused",
        AppUpdateManifest.parse(live.replace("https://github.com", "http://github.com"))
            ?.trustedDownloadUrl(AppUpdateManifest.GITHUB_HOST) == null
    )
    check(
        "url.foreign.host.refused",
        AppUpdateManifest.parse(live.replace("https://github.com", "https://github.com.evil.example"))
            ?.trustedDownloadUrl(AppUpdateManifest.GITHUB_HOST) == null
    )
    check(
        "url.lookalike.refused",
        AppUpdateManifest.parse(live.replace("https://github.com", "https://notgithub.com"))
            ?.trustedDownloadUrl(AppUpdateManifest.GITHUB_HOST) == null
    )

    // ------------------------------------------------------------------ 4. malformed input is silence
    // Every one of these is something the real endpoint can return: a Cloudflare challenge page, a proxy
    // error, a truncated body, or a document from an older gateway that lacks a field.
    check("bad.html", AppUpdateManifest.parse("<!DOCTYPE html><html>Just a moment...</html>") == null)
    check("bad.empty", AppUpdateManifest.parse("") == null)
    check("bad.truncated", AppUpdateManifest.parse("""{"latest_version_code": 2, "latest_version_""") == null)
    check("bad.no.code", AppUpdateManifest.parse("""{"latest_version_name":"1.5.1","apk_download_url":"https://github.com/x"}""") == null)
    check("bad.code.not.number", AppUpdateManifest.parse("""{"latest_version_code":"two","apk_download_url":"https://github.com/x"}""") == null)
    check("bad.no.url", AppUpdateManifest.parse("""{"latest_version_code": 2}""") == null)
    check("bad.blank.url", AppUpdateManifest.parse("""{"latest_version_code": 2, "apk_download_url":"  "}""") == null)
    check("bad.escaped.only", AppUpdateManifest.parse("""{"latest_version_code": 2, "apk_download_url":"https:\/\/github.com\/x"}""") != null)

    // ------------------------------------------------------------------ 5. tolerated shapes
    check(
        "tolerance.string.code",
        AppUpdateManifest.parse("""{"latest_version_code":"3","apk_download_url":"https://github.com/a"}""")
            ?.latestVersionCode == 3
    )
    check(
        "tolerance.missing.optional",
        AppUpdateManifest.parse("""{"latest_version_code":4,"apk_download_url":"https://github.com/a"}""").let {
            it != null && it.latestVersionName.isBlank() && it.releaseNotes.isBlank() && !it.isCritical
        }
    )
    check(
        "tolerance.unicode.escapes",
        AppUpdateManifest.parse("""{"latest_version_code":5,"apk_download_url":"https://github.com/a","release_notes":"a\u0628c"}""")
            ?.releaseNotes == "a\u0628c"
    )
    check(
        "tolerance.nested.unknown.fields",
        AppUpdateManifest.parse("""{"x":{"y":[1,2,{"z":true}]},"latest_version_code":6,"apk_download_url":"https://github.com/a"}""")
            ?.latestVersionCode == 6
    )
    check(
        "tolerance.critical.true",
        AppUpdateManifest.parse("""{"latest_version_code":7,"apk_download_url":"https://github.com/a","is_critical":true}""")
            ?.isCritical == true
    )

    // ------------------------------------------------------------------ 6. the app and the gateway agree
    val gradle = File("app/build.gradle.kts").readText()
    val worker = File("cloudflare-worker/src/gateway.js").readText()
    // PR-013 — the numbers are read from the two files instead of being hardcoded here, so a future bump
    // can never leave the app and the gateway disagreeing: the updater would then offer a build the
    // server does not describe (or keep quiet about one it does).
    val gradleCode = Regex("""versionCode\s*=\s*(\d+)""").find(gradle)?.groupValues?.get(1)?.toIntOrNull()
    val gradleName = Regex("""versionName\s*=\s*"([^"]+)"""").find(gradle)?.groupValues?.get(1)
    val gatewayCode = Regex("""latest_version_code:\s*(\d+)""").find(worker)?.groupValues?.get(1)?.toIntOrNull()
    val gatewayName = Regex("""latest_version_name:\s*"([^"]+)"""").find(worker)?.groupValues?.get(1)
    check("gradle.version.code.bumped", gradleCode != null && gradleCode >= 3, "PR-013 ships code 3 or later")
    check("gradle.version.name", gradleName == "1.6.0", "PR-018 ships 1.6.0 / code 4")
    check("gateway.route.present", worker.contains("/v1/app-version"))
    check("gateway.route.under.waf.prefix", worker.contains("\"/v1/app-version\" || path === \"/app-version\""))
    check("gateway.code.matches.build", gatewayCode == gradleCode, "gateway=$gatewayCode gradle=$gradleCode")
    check("gateway.name.matches.build", gatewayName == gradleName, "gateway=$gatewayName gradle=$gradleName")
    check("gateway.notes.present", Regex("""release_notes:\s*\n?\s*"[^"]{20,}"""").containsMatchIn(worker))
    check("gateway.asset.name.real", worker.contains("download/Al-Anhar-Journal.apk"), "the published asset name, not a guess")
    check("gateway.not.plaintext", !worker.contains("\"http://github.com"))

    // The manifest must be installed by the framework, not by a shell command or a rooted path.
    val installer = File("app/src/main/java/com/example/data/updates/ApkInstaller.kt").readText()
    check("installer.uses.view.intent", installer.contains("Intent.ACTION_VIEW"))
    check("installer.mime.type", installer.contains("application/vnd.android.package-archive"))
    check("installer.fileprovider", installer.contains("FileProvider.getUriForFile"))
    check("installer.grants.read", installer.contains("FLAG_GRANT_READ_URI_PERMISSION"))
    check("installer.permission.gate", installer.contains("canRequestPackageInstalls"))
    check("installer.no.root", !installer.contains("su ") && !installer.contains("Runtime.getRuntime"))
    check("installer.cache.dir", installer.contains("cacheDir"), "cache is where file_paths.xml already points")

    // Zero dependency growth: the feature must not add a single library.
    check("client.native.http", File("app/src/main/java/com/example/data/remote/AppUpdateClient.kt").readText()
        .contains("HttpURLConnection"))
    check("client.timeout.15s", File("app/src/main/java/com/example/data/remote/AppUpdateClient.kt").readText()
        .contains("TIMEOUT_MS: Int = 15_000"))
    val manifestXml = File("app/src/main/AndroidManifest.xml").readText()
    check("manifest.permission", manifestXml.contains("REQUEST_INSTALL_PACKAGES"))

    // Room is not this feature's business, and the version stays where it was.
    val database = File("app/src/main/java/com/example/data/local/JournalDatabase.kt").readText()
    check("room.version.3", database.contains("version = 3"))

    if (failures == 0) {
        println("UPDATE CHECKER CHECKS PASSED ($checks)")
    } else {
        println("UPDATE CHECKER FAILED ($failures of $checks)")
        kotlin.system.exitProcess(1)
    }
}
