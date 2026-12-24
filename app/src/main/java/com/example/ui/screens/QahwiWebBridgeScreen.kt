package com.example.ui.screens

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.Keep
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import java.io.File

/**
 * PR-020 — the hybrid bridge to the production engine.
 *
 * ## What this screen is
 *
 * The Al-Qahwi tab already answers natively: the app's own provider chain, the four-section contract, the
 * offline monographs. This screen is the *same engine* rendered as the hospital's web console — the page
 * the gateway serves at its own root — inside a WebView, so a clinician who wants the web console's
 * attachments, tables and copy affordances does not have to leave the app or open a browser.
 *
 * The two surfaces are not a fork: both call one gateway, and the native path stays the default. That is
 * deliberate. A second assistant *implementation* would drift within a release; a second *view* of the
 * same service cannot.
 *
 * ## The four things this bridge has to get right
 *
 * 1. **The file chooser.** `WebChromeClient.onShowFileChooser` is wired to an `ActivityResultLauncher`
 *    that returns *either* a gallery selection or a camera capture, and every exit path — success,
 *    cancellation, a chooser that will not open — calls `onReceiveValue` exactly once. A dangling
 *    callback is not a slow picker, it is a dead "📸 أرفق فحوصات/أشعة" button for the rest of the
 *    session, and this is the bug this file exists to not have.
 * 2. **The keyboard.** The container is `imePadding()`, and `MainActivity` declares
 *    `windowSoftInputMode="adjustResize"`, so the textarea moves above the IME instead of being clipped.
 *    The system bars are already applied by the host `Scaffold` (this destination is inside its content
 *    padding); adding `statusBarsPadding()`/`navigationBarsPadding()` here would pad them twice and is
 *    why those two modifiers are absent by design, not by omission.
 * 3. **Copy.** WebView clipboard writes are unreliable across Chromium versions, so a `@JavascriptInterface`
 *    bridge owns the clipboard and an injected listener routes every "نسخ"/"Copy" control to it, with the
 *    page's own `execCommand` path left intact underneath.
 * 4. **Back.** The hardware back button walks the page history first and only then leaves the screen; a
 *    bridge that swallows back is a bridge that traps the user in a web page.
 *
 * ## What it deliberately does not do
 *
 * No third-party WebView dependency (the platform view only), no JavaScript bridge surface beyond one
 * `copy(String)` method, no file access from the page (`allowFileAccess = false`), and no navigation
 * outside the engine's own host: any other URL opens in the system browser, so a link in an answer can
 * never disguise the page the clinician thinks they are reading.
 */

/** The production engine. The same worker the app's native provider calls; the www host is the one the APK bakes in. */
const val QAHWI_WEB_ENGINE_URL: String = "https://ai.alanharhospital.com/"

/** Host used for the in-app/external navigation split. */
const val QAHWI_WEB_ENGINE_HOST: String = "ai.alanharhospital.com"

/** Host the worker is also reachable on; kept in-app because it is the same deployment. */
private const val QAHWI_WEB_ENGINE_ALIAS: String = "alanhar-ai-gatewaya.ammaralqhwi20.workers.dev"

/**
 * The page-side half of the bridge.
 *
 * Kept as one injected script rather than as changes to the page: the page is served by the gateway and
 * is shared with browsers, so anything this screen needs has to be added from the app, not baked into the
 * HTML that every other client receives.
 */
private const val QAHWI_BRIDGE_JS: String = """
(function () {
  if (window.__anharBridge) { return; }
  window.__anharBridge = true;

  function labelOf(el) {
    var text = (el.innerText || '') + ' ' + (el.getAttribute('aria-label') || '');
    return text.replace(/\s+/g, '');
  }

  function copyVia(text) {
    try {
      if (window.QahwiNative && window.QahwiNative.copy) {
        window.QahwiNative.copy(text);
        return true;
      }
    } catch (e) { }
    return false;
  }

  function answerTextFor(el) {
    var node = el;
    for (var depth = 0; depth < 5 && node; depth++) {
      var text = (node.innerText || '').trim();
      if (text.length > 40) {
        var label = labelOf(el);
        return text.split(label).join('').trim();
      }
      node = node.parentElement;
    }
    return '';
  }

  document.addEventListener('click', function (ev) {
    var target = ev.target;
    if (!target || !target.closest) { return; }
    var button = target.closest('button, [role="button"], a, .copy, .copy-btn');
    if (!button) { return; }
    var label = labelOf(button);
    var lowered = label.toLowerCase();
    if (label.indexOf('نسخ') === -1 && lowered.indexOf('copy') === -1) { return; }
    var text = answerTextFor(button);
    if (text) { copyVia(text); }
  }, true);

  document.addEventListener('click', function (ev) {
    var target = ev.target;
    if (!target || !target.closest) { return; }
    var button = target.closest('button, [role="button"], label, a');
    if (!button) { return; }
    var label = labelOf(button);
    var lowered = label.toLowerCase();
    var wantsAttach = label.indexOf('أرفق') !== -1 || label.indexOf('فحوصات') !== -1 ||
      lowered.indexOf('attach') !== -1 || lowered.indexOf('upload') !== -1;
    if (!wantsAttach) { return; }
    var existing = document.getElementById('anhar-file-probe');
    if (existing) { return; }
    var input = document.createElement('input');
    input.type = 'file';
    input.accept = 'image/*';
    input.multiple = true;
    input.id = 'anhar-file-probe';
    input.style.position = 'fixed';
    input.style.left = '-10000px';
    input.addEventListener('change', function () { input.remove(); });
    document.body.appendChild(input);
    input.click();
  }, true);

  window.addEventListener('focusin', function (ev) {
    var el = ev.target;
    if (!el || !el.scrollIntoView) { return; }
    setTimeout(function () { el.scrollIntoView({ block: 'center' }); }, 250);
  });

  var style = document.createElement('style');
  style.textContent = 'html{scroll-behavior:smooth}textarea,input[type=text]{font-size:16px}';
  if (document.head) { document.head.appendChild(style); }
})();
"""

/**
 * The clipboard half of the bridge. One method, nothing else: the page gets exactly the capability the
 * copy button needs and no access to the device.
 */
@Keep
private class QahwiClipboardBridge(private val context: Context) {

    @JavascriptInterface
    fun copy(text: String?): Boolean {
        val value = text?.trim().orEmpty()
        if (value.isEmpty()) return false
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return false
        val copied = runCatching {
            manager.setPrimaryClip(ClipData.newPlainText("المساعد القحوي", value))
            true
        }.getOrDefault(false)
        if (copied && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            // Android 13+ shows its own confirmation; below that the app has to say so or the tap looks lost.
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(context, "تم النسخ", Toast.LENGTH_SHORT).show()
            }
        }
        return copied
    }
}

/** The bridge itself: a full-height WebView with a header, an IME-aware container and a file chooser. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun QahwiWebBridgeScreen(
    isArabic: Boolean = true,
    onBack: () -> Unit = {}
) {
    val context = LocalContext.current
    var webView by remember { mutableStateOf<WebView?>(null) }
    var progress by remember { mutableStateOf(0) }
    var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    // One launcher, two sources. `StartActivityForResult` (not `GetMultipleContents`) because the camera
    // returns through `EXTRA_OUTPUT` and carries no data of its own: a content contract would hand back an
    // empty result for every photograph.
    val fileChooser = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val callback = pendingFileCallback
        pendingFileCallback = null
        val picked = ArrayList<Uri>()
        if (callback != null && result.resultCode == Activity.RESULT_OK) {
            val data = result.data
            val clip = data?.clipData
            if (clip != null) {
                for (index in 0 until clip.itemCount) {
                    clip.getItemAt(index)?.uri?.let { picked.add(it) }
                }
            } else {
                data?.data?.let { picked.add(it) }
            }
            // The camera intent is launched with EXTRA_OUTPUT, so a successful capture comes back with a
            // null data URI and the only record of it is the file this screen created.
            if (picked.isEmpty()) pendingCameraUri?.let { picked.add(it) }
        }
        pendingCameraUri = null
        // `null` is the documented "nothing chosen" answer. It is always sent: a cancelled picker that
        // never answers is the failure mode this whole launcher exists to prevent.
        callback?.onReceiveValue(if (picked.isEmpty()) null else picked.toTypedArray())
    }

    BackHandler(enabled = true) {
        val view = webView
        if (view != null && view.canGoBack()) view.goBack() else onBack()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            // The host Scaffold applies the system bars to this destination's content padding, so the
            // only inset left to honour here is the keyboard.
            .imePadding()
            .testTag("qahwi_web_root")
    ) {
        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("qahwi_web_close")
                ) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = if (isArabic) "إغلاق النسخة الكاملة" else "Close the full console"
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    Text(
                        text = if (isArabic) "المساعد القحوي — المحرّك الإنتاجي" else "Al-Qahwi — production engine",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = if (isArabic) {
                            "نفس البوابة السحابية: مرفقات، جداول، ونسخ مباشر."
                        } else {
                            "The same cloud gateway: attachments, tables, and copy."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = { webView?.reload() },
                    modifier = Modifier.testTag("qahwi_web_reload")
                ) {
                    Icon(
                        Icons.Filled.Refresh,
                        contentDescription = if (isArabic) "إعادة التحميل" else "Reload"
                    )
                }
            }
        }

        if (progress in 1..99) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
        } else {
            Spacer(Modifier.height(2.dp))
        }

        AndroidView(
            modifier = Modifier.fillMaxSize().testTag("qahwi_web_bridge"),
            factory = { viewContext ->
                WebView(viewContext).apply {
                    layoutParams = FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                    )
                    setBackgroundColor(0xFF0B132B.toInt())
                    isNestedScrollingEnabled = true
                    overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
                    settings.applyQahwiBridgeSettings()
                    addJavascriptInterface(QahwiClipboardBridge(viewContext.applicationContext), "QahwiNative")
                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            progress = newProgress
                        }

                        override fun onShowFileChooser(
                            webView: WebView?,
                            filePathCallback: ValueCallback<Array<Uri>>?,
                            fileChooserParams: FileChooserParams?
                        ): Boolean {
                            // A second chooser while one is open must not orphan the first callback.
                            pendingFileCallback?.onReceiveValue(null)
                            pendingFileCallback = filePathCallback
                            pendingCameraUri = null
                            return try {
                                val (intent, cameraUri) = buildQahwiChooserIntent(
                                    context = viewContext,
                                    params = fileChooserParams
                                )
                                pendingCameraUri = cameraUri
                                fileChooser.launch(intent)
                                true
                            } catch (error: Throwable) {
                                // No chooser at all (no documents UI, no camera): answer the page instead
                                // of leaving it waiting forever.
                                pendingFileCallback = null
                                pendingCameraUri = null
                                filePathCallback?.onReceiveValue(null)
                                false
                            }
                        }
                    }
                    webViewClient = qahwiWebViewClient(viewContext) { target ->
                        // External links leave the app rather than turning the console into a browser.
                        runCatching {
                            viewContext.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target)))
                        }
                    }
                    loadUrl(QAHWI_WEB_ENGINE_URL)
                    webView = this
                }
            },
            update = { view ->
                // Nothing to push down: the page owns its own state, and re-loading here would reload the
                // console on every recomposition.
                if (view.url.isNullOrBlank()) view.loadUrl(QAHWI_WEB_ENGINE_URL)
            }
        )
    }
}

/** JavaScript, DOM storage, database storage — the four settings the console actually needs, and no more. */
@SuppressLint("SetJavaScriptEnabled")
private fun WebSettings.applyQahwiBridgeSettings() {
    javaScriptEnabled = true
    domStorageEnabled = true
    databaseEnabled = true
    // The page is responsive; zooming it is how a textarea ends up half off-screen behind the keyboard.
    setSupportZoom(false)
    builtInZoomControls = false
    displayZoomControls = false
    useWideViewPort = true
    loadWithOverviewMode = false
    textZoom = 100
    // The bridge reads images the user picks; the page itself gets no path into the device's storage.
    allowFileAccess = false
    allowContentAccess = true
    mediaPlaybackRequiresUserGesture = true
    cacheMode = WebSettings.LOAD_DEFAULT
}

/**
 * Keeps the engine's own hosts in-app and everything else in the system browser.
 *
 * `onPageFinished` re-injects the bridge because the console is a single-page app: a soft navigation
 * replaces the document, and the copy listener has to be there again when it does.
 */
private fun qahwiWebViewClient(context: Context, onExternal: (String) -> Unit): WebViewClient =
    object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
            val target = request?.url?.toString().orEmpty()
            if (target.isEmpty()) return false
            val inApp = target.startsWith("https://" + QAHWI_WEB_ENGINE_HOST) ||
                target.startsWith("https://" + QAHWI_WEB_ENGINE_ALIAS)
            if (inApp) return false
            onExternal(target)
            return true
        }

        override fun onPageFinished(view: WebView?, url: String?) {
            super.onPageFinished(view, url)
            view?.evaluateJavascript(QAHWI_BRIDGE_JS, null)
        }
    }

/**
 * The chooser: gallery first, camera offered alongside.
 *
 * `EXTRA_INITIAL_INTENTS` is what makes "camera app" appear next to the documents UI without a second
 * dialog; the camera's output URI is returned to the caller because the result code alone cannot describe
 * where the photograph went.
 */
private fun buildQahwiChooserIntent(
    context: Context,
    params: WebChromeClient.FileChooserParams?
): Pair<Intent, Uri?> {
    val accepted = params?.acceptTypes?.filter { it.isNotBlank() }.orEmpty()
    val content = Intent(Intent.ACTION_GET_CONTENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        if (accepted.isEmpty()) {
            type = "image/*"
        } else {
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, accepted.toTypedArray())
        }
        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
    }
    val chooser = Intent.createChooser(content, "اختر صورة أو أشعة")
    val camera = runCatching { createQahwiCameraIntent(context) }.getOrNull()
    if (camera != null) {
        chooser.putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf<android.os.Parcelable>(camera.first))
    }
    return chooser to camera?.second
}

/** A camera intent that writes into the FileProvider path the manifest already declares. */
private fun createQahwiCameraIntent(context: Context): Pair<Intent, Uri>? {
    val directory = File(context.cacheDir, "qahwi-web")
    if (!directory.exists() && !directory.mkdirs()) return null
    val photo = File(directory, "capture_" + System.currentTimeMillis() + ".jpg")
    if (!photo.exists() && !photo.createNewFile()) return null
    val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", photo)
    val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
        putExtra(MediaStore.EXTRA_OUTPUT, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
    }
    return intent to uri
}
