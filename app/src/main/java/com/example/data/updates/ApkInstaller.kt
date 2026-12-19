package com.example.data.updates

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.domain.updates.AppUpdateManifest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Downloads the published APK and hands it to Android's own package installer.
 *
 * ## Why an in-place install keeps Room v3 alive
 *
 * `ACTION_VIEW` with `application/vnd.android.package-archive` runs the system installer, which
 * *replaces* the package: same application id, same signing key, data directory untouched. That is the
 * whole reason this feature needs no migration, no export and no backup step — the database file is
 * never opened by this code, and the app that comes back is the app that was there, reading the same
 * Room v3 schema.
 *
 * Two conditions make the difference between "updated" and `INSTALL_FAILED_UPDATE_INCOMPATIBLE`:
 * the new APK must carry a **higher versionCode** (see `AppUpdateManifest.isNewerThan`) and it must be
 * **signed with the same key** as the installed build. The second one is a release-process property,
 * not something this class can check: an APK built with a different keystore will be refused by
 * Android and the clinician will see a plain "app not installed" dialog.
 *
 * ## Zero new dependencies
 *
 * `HttpURLConnection` for the bytes, the framework's `DownloadManager`-free path (a plain stream, so the
 * destination is ordinary app storage and no system notification permission is involved), and the
 * `FileProvider` the app already declares for camera and PDF sharing. Nothing is added to Gradle.
 */
object ApkInstaller {

    /** Where the download lands: inside `cacheDir`, which the existing `file_paths.xml` already exposes. */
    private const val UPDATE_DIR = "updates"

    /**
     * Streams the APK to cache and returns the file, or null.
     *
     * A partial file is deleted rather than kept: a resumed download that is missing its tail would
     * otherwise be offered to the installer as a corrupt package.
     */
    suspend fun download(
        context: Context,
        manifest: AppUpdateManifest,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): File? = withContext(Dispatchers.IO) {
        val url = manifest.trustedDownloadUrl(AppUpdateManifest.OFFICIAL_HOST)
            ?: manifest.trustedDownloadUrl(AppUpdateManifest.GITHUB_HOST)
            ?: return@withContext null

        val dir = File(context.cacheDir, UPDATE_DIR).apply { mkdirs() }
        val target = File(dir, "al-anhar-${manifest.latestVersionCode}.apk")
        val partial = File(dir, "${target.name}.part")
        var connection: HttpURLConnection? = null

        try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                // GitHub release assets redirect to a CDN; a client that refuses the hop gets nothing.
                setRequestProperty("Accept", "application/octet-stream")
            }
            if (connection.responseCode !in 200..299) return@withContext null
            val total = connection.contentLengthLong.coerceAtLeast(-1L)

            connection.inputStream.use { input ->
                partial.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var downloaded = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        onProgress(downloaded, total)
                    }
                }
            }

            // Zero bytes is a truncated response that never threw — treat it as a failure, not an APK.
            if (partial.length() <= 0L) {
                partial.delete()
                return@withContext null
            }
            if (target.exists()) target.delete()
            if (!partial.renameTo(target)) {
                partial.delete()
                return@withContext null
            }
            target
        } catch (error: Exception) {
            runCatching { partial.delete() }
            null
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    /**
     * True when Android will let this app launch the package installer.
     *
     * Since Android 8 the permission is per-app and granted by the user, not by the manifest alone; the
     * manifest declares `REQUEST_INSTALL_PACKAGES` and the system still asks. When it has not been
     * granted, the honest flow is to say so and open the exact settings screen — not to fire an intent
     * that dies silently.
     */
    fun canInstall(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
        } else {
            true
        }

    /** The per-app "install unknown apps" screen, so the clinician does not have to find it. */
    fun openInstallPermissionSettings(context: Context) {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS)
        }
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /**
     * Opens the system installer on [apk].
     *
     * `FileProvider` is the only correct way to hand a file to another app on API 24+: a `file://` URI
     * throws `FileUriExposedException`, which is why the APK lives in `cacheDir` behind the provider the
     * manifest already declares (authority `${applicationId}.fileprovider`, paths in `file_paths.xml`).
     */
    fun install(context: Context, apk: File): Boolean = runCatching {
        val authority = "${context.packageName}.fileprovider"
        val uri: Uri = FileProvider.getUriForFile(context, authority, apk)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    }.getOrDefault(false)

    private const val CONNECT_TIMEOUT_MS = 20_000
    private const val READ_TIMEOUT_MS = 60_000
}
