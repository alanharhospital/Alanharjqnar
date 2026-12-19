package com.example.ui.updates

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.example.BuildConfig
import com.example.data.remote.AppUpdateClient
import com.example.data.updates.ApkInstaller
import com.example.domain.updates.AppUpdateManifest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The launch-time update check, mounted once inside the theme.
 *
 * ## The whole design is "quiet unless it matters"
 *
 * The check runs on first composition and, if anything goes wrong, renders **nothing**: no snackbar, no
 * retry banner, no log line on the clinician's screen. The app they are holding works; the version
 * server's opinion is not their problem. Only two conditions produce a dialog — a strictly newer
 * versionCode, and a download URL on a host this app trusts.
 *
 * ## Why the version check is not a network dependency
 *
 * `BuildConfig.VERSION_CODE` is read from the installed package. Nothing is cached, no "last dismissed
 * version" is written to disk either: dismissing hides the prompt for this session, and the next launch
 * asks again. That is deliberate for a *critical* build, and harmless for a normal one because the
 * dialog is one tap to dismiss.
 */
@Composable
fun UpdateGate(isArabic: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var manifest by remember { mutableStateOf<AppUpdateManifest?>(null) }
    var dismissed by remember { mutableStateOf(false) }
    var progressText by remember { mutableStateOf<String?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val fetched = withContext(Dispatchers.IO) { AppUpdateClient().fetch() } ?: return@LaunchedEffect
        // Three gates before a dialog is even constructed: newer, installable, and downloadable from a
        // host we trust. Each one is a failure mode that would otherwise end in a broken install.
        if (!fetched.isNewerThan(BuildConfig.VERSION_CODE)) return@LaunchedEffect
        val trusted = fetched.trustedDownloadUrl(AppUpdateManifest.OFFICIAL_HOST) != null ||
            fetched.trustedDownloadUrl(AppUpdateManifest.GITHUB_HOST) != null
        if (trusted) manifest = fetched
    }

    val current = manifest ?: return
    if (dismissed) return

    UpdateDialog(
        versionName = current.latestVersionName.ifBlank { current.latestVersionCode.toString() },
        releaseNotes = current.releaseNotes,
        isCritical = current.isCritical,
        progressText = progressText,
        errorText = errorText,
        isArabic = isArabic,
        onUpdate = {
            errorText = null
            if (!ApkInstaller.canInstall(context)) {
                // Honest order: tell the reader what to allow, then open that exact screen. Firing the
                // installer without the permission shows nothing at all and looks like a frozen button.
                errorText = if (isArabic) {
                    "اسمح لهذا التطبيق بتثبيت التطبيقات من الإعدادات التي فُتحت، ثم اضغط «تحديث الآن» مرة أخرى."
                } else {
                    "Allow this app to install apps in the settings screen that just opened, then tap “Update now” again."
                }
                ApkInstaller.openInstallPermissionSettings(context)
                return@UpdateDialog
            }
            if (progressText != null) return@UpdateDialog

            scope.launch {
                progressText = if (isArabic) "جارٍ التنزيل…" else "Downloading…"
                var lastPercent = -1
                val file = ApkInstaller.download(context, current) { done, total ->
                    if (total > 0) {
                        val percent = ((done * 100) / total).toInt()
                        // One state write per percent: a per-chunk write would recompose thousands of
                        // times on a 36 MB package.
                        if (percent != lastPercent) {
                            lastPercent = percent
                            progressText = if (isArabic) "جارٍ التنزيل… $percent٪" else "Downloading… $percent%"
                        }
                    }
                }
                progressText = null
                if (file == null) {
                    errorText = if (isArabic) {
                        "تعذّر تنزيل التحديث. تحقّق من الشبكة وأعد المحاولة."
                    } else {
                        "The update could not be downloaded. Check the connection and try again."
                    }
                    return@launch
                }
                val opened = ApkInstaller.install(context, file)
                if (!opened) {
                    errorText = if (isArabic) {
                        "تعذّر فتح مثبّت الحزمة. التحديث محفوظ، أعد المحاولة."
                    } else {
                        "The package installer could not be opened. The download is saved; try again."
                    }
                }
            }
        },
        onDismiss = {
            dismissed = true
            errorText = null
            progressText = null
        }
    )
}
