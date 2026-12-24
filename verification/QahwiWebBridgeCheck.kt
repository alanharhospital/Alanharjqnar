package com.example.verification

import java.io.File

/**
 * PR-020 — the Al-Qahwi web bridge, audited where it is written.
 *
 * The screen this checks cannot be compiled headlessly (it is a Compose surface over `android.webkit`, and
 * the verification toolchain here has no Android framework), so the properties that matter are asserted on
 * the source: the four WebView capabilities, the file-chooser contract including its cancellation path, the
 * keyboard-inset decision, the clipboard bridge, and the wiring from the tab to the destination.
 *
 * The assertions are chosen to fail on the *specific* mistakes this kind of screen makes:
 *
 *   - a chooser whose callback is dropped on cancel (a dead attach button for the rest of the session);
 *   - a WebView whose page is loaded from a host the app does not otherwise trust;
 *   - a bridge that pads the system bars twice under a Scaffold that already applied them;
 *   - a button wired to a null lambda (a control that does nothing).
 *
 * Run from the repository root: `QahwiWebBridgeCheckKt`.
 */
private var failures = 0
private var checks = 0

private fun check(name: String, condition: Boolean, detail: String = "") {
    checks++
    if (!condition) {
        failures++
        println("FAIL $name${if (detail.isNotEmpty()) " — $detail" else ""}")
    }
}

private const val SCREEN = "app/src/main/java/com/example/ui/screens/QahwiWebBridgeScreen.kt"
private const val ASSISTANT = "app/src/main/java/com/example/ui/components/AlQahwiAssistantSection.kt"
private const val INTEL_SCREEN = "app/src/main/java/com/example/ui/screens/ClinicalIntelligenceScreen.kt"
private const val MAIN = "app/src/main/java/com/example/MainActivity.kt"
private const val MANIFEST = "app/src/main/AndroidManifest.xml"
private const val GRADLE = "app/build.gradle.kts"

private fun read(path: String): String {
    val file = File(path)
    if (!file.exists()) return ""
    return file.readText()
}

/** The source with comment lines removed, for the assertions that must not be satisfied by a comment. */
private fun code(path: String): String =
    read(path)
        .lineSequence()
        .filterNot { line ->
            val trimmed = line.trimStart()
            trimmed.startsWith("//") || trimmed.startsWith("*") || trimmed.startsWith("/*")
        }
        .joinToString("\n")

fun main() {
    val screen = read(SCREEN)
    val assistant = read(ASSISTANT)
    val intel = read(INTEL_SCREEN)
    val main = read(MAIN)
    val manifest = read(MANIFEST)
    val gradle = read(GRADLE)

    // ---------------------------------------------------------------- 1. the file exists and is a bridge
    check("PR-020: the bridge screen exists", screen.isNotEmpty(), SCREEN)
    check("PR-020: it hosts a real WebView, not an iframe in Compose", screen.contains("android.webkit.WebView") && screen.contains("AndroidView("))
    check("PR-020: JavaScript is enabled", screen.contains("javaScriptEnabled = true"))
    check("PR-020: DOM storage is enabled", screen.contains("domStorageEnabled = true"))
    check("PR-020: database storage is enabled", screen.contains("databaseEnabled = true"))
    check("PR-020: the page gets no file-system access", screen.contains("allowFileAccess = false"))
    check("PR-020: zoom does not fight the keyboard", screen.contains("setSupportZoom(false)") && screen.contains("textZoom = 100"))

    // ---------------------------------------------------------------- 2. the file chooser
    check("PR-020: onShowFileChooser is overridden", screen.contains("override fun onShowFileChooser("))
    check(
        "PR-020: it is wired to an ActivityResultLauncher",
        screen.contains("rememberLauncherForActivityResult") &&
            screen.contains("ActivityResultContracts.StartActivityForResult()")
    )
    check("PR-020: the camera is offered beside the gallery", screen.contains("MediaStore.ACTION_IMAGE_CAPTURE") &&
        screen.contains("EXTRA_INITIAL_INTENTS"))
    check("PR-020: multiple selection is allowed", screen.contains("EXTRA_ALLOW_MULTIPLE"))
    check("PR-020: the picker returns through FileProvider", screen.contains("FileProvider.getUriForFile") &&
        screen.contains("\".fileprovider\""))
    // The cancellation path: the callback must be answered with null on every exit, not merely dropped.
    val answeredWithNull = Regex("onReceiveValue\\(null\\)").findAll(screen).count()
    check("PR-020: a cancelled picker is answered, never abandoned", answeredWithNull >= 2, "found $answeredWithNull")
    // Every path that ends the interaction clears the slot: the result callback, the "second chooser"
    // orphan guard, and the failure branch. Two assignments plus the `?.onReceiveValue(null)` guard is the
    // floor; the assertion is on the assignments that a refactor could drop.
    check("PR-020: the pending callback is cleared on every path",
        Regex("pendingFileCallback = null").findAll(screen).count() >= 2)
    check("PR-020: the result callback always answers the page", screen.contains("callback?.onReceiveValue("))

    // ---------------------------------------------------------------- 3. keyboard & insets
    check("PR-020: the container tracks the keyboard", screen.contains(".imePadding()"))
    check(
        "PR-020: the manifest makes the IME an inset rather than a pan",
        manifest.contains("android:windowSoftInputMode=\"adjustResize\"")
    )
    val screenCode = code(SCREEN)
    check(
        "PR-020: the system bars are not applied twice under the host Scaffold",
        !screenCode.contains("statusBarsPadding()") && !screenCode.contains("navigationBarsPadding()")
    )
    check(
        "PR-020: the page keeps the focused field in view",
        screen.contains("scrollIntoView")
    )

    // ---------------------------------------------------------------- 4. clipboard
    check("PR-020: a JavaScript interface backs the copy button", screen.contains("@JavascriptInterface"))
    check("PR-020: it is registered under a named channel", screen.contains("addJavascriptInterface(") &&
        screen.contains("\"QahwiNative\""))
    check("PR-020: the native side owns the clipboard", screen.contains("ClipboardManager") &&
        screen.contains("setPrimaryClip(") && screen.contains("ClipData.newPlainText("))
    check("PR-020: the interface survives shrinking", screen.contains("@Keep"))
    check("PR-020: the page's copy controls are intercepted", screen.contains("نسخ") && screen.contains("copy"))
    check("PR-020: the attach control is given a real file input", screen.contains("createElement('input')") &&
        screen.contains("type = 'file'"))

    // ---------------------------------------------------------------- 5. the host
    check(
        "PR-020: it embeds the domain the app already calls",
        screen.contains("https://ai.alanharhospital.com") && screen.contains("loadUrl(QAHWI_WEB_ENGINE_URL)")
    )
    check(
        "PR-020: only the engine's hosts stay in-app",
        screen.contains("shouldOverrideUrlLoading") && screen.contains("Intent.ACTION_VIEW")
    )
    check("PR-020: no page navigation can reach file://", !screen.contains("file://") && !screen.contains("setAllowFileAccessFromFileURLs"))

    // ---------------------------------------------------------------- 6. the wiring
    check("PR-020: a route exists", main.contains("const val ROUTE_QAHWI_WEB"))
    check("PR-020: a destination renders the bridge", main.contains("composable(ROUTE_QAHWI_WEB)"))
    check("PR-020: the tab opens it", main.contains("onOpenWebEngine = {"))
    check("PR-020: the intelligence screen forwards the callback", intel.contains("onOpenWebEngine: (() -> Unit)? = null") &&
        intel.contains("onOpenWebEngine = onOpenWebEngine"))
    check("PR-020: the assistant draws the button only when it has a target",
        assistant.contains("onOpenWebEngine: (() -> Unit)? = null") &&
            assistant.contains("if (openEngine != null)"))
    check("PR-020: the button carries a test tag", assistant.contains("\"alqahwi_open_web_engine\""))

    // ---------------------------------------------------------------- 7. zero regression
    // The bridge must not reach into the Case Analyzer's data model, and the assistant's mandated copy must
    // still be present verbatim (ApiAudit also asserts it; this pins the two against the same edit).
    check("PR-020: the bridge does not couple to the case analyzer",
        !screen.contains("ClinicalCaseInput") && !screen.contains("SafetyScreenResult") &&
            !screen.contains("CaseAnalysis"))
    check("PR-020: the assistant's welcome copy survived",
        assistant.contains("أهلاً بك دكتور في مساعد القحوي للذكاء الاصطناعي") &&
            assistant.contains("alqahwi_provider_badge"))
    check("PR-020: no third-party WebView dependency was added",
        !gradle.contains("webview", ignoreCase = true) || gradle.contains("androidx.webkit"))

    println(
        if (failures == 0) {
            "  QAHWI-WEB      web bridge checks passed ($checks)"
        } else {
            "QAHWI-WEB CHECKS FAILED ($failures of $checks)"
        }
    )
    if (failures != 0) kotlin.system.exitProcess(1)
}
