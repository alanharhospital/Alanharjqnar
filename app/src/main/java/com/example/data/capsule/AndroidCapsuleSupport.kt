package com.example.data.capsule

import android.content.Context
import com.example.domain.capsule.CapsuleRawResponse
import com.example.domain.capsule.CapsuleStore
import com.example.domain.capsule.CapsuleTransport
import com.example.domain.capsule.ClinicalCapsuleRepository
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * The two Android-side pieces the pure capsule layer asks for: a `File` store under `cacheDir`, and
 * an OkHttp GET.
 *
 * Everything that decides *what the reader sees* stays in `domain/capsule` and is executed by
 * `verification/ClinicalCapsuleCheck.kt`. This file only moves bytes, and it is deliberately dull.
 */

/**
 * Capsules live in `cacheDir/capsules/` — not `filesDir`.
 *
 * `cacheDir` is the honest home for a copy that can be re-fetched: Android may evict it under storage
 * pressure, and losing a capsule costs a network round-trip, not a record. Nothing about a patient is
 * ever written here.
 */
class FileCapsuleStore(private val dir: File) : CapsuleStore {

    private fun fileFor(key: String): File? {
        // The key is validated upstream, but a store that writes wherever it is told is one bug away
        // from writing outside its directory.
        if (key.isEmpty() || key.contains('/') || key.contains('\\') || key.contains("..")) return null
        return File(dir, "$key.json")
    }

    override fun read(key: String): String? {
        val file = fileFor(key) ?: return null
        if (!file.isFile) return null
        return try {
            if (file.length() > MAX_BYTES) {
                // A file this large is not a capsule; drop it rather than parse it.
                file.delete()
                null
            } else {
                file.readText(Charsets.UTF_8)
            }
        } catch (error: IOException) {
            null
        }
    }

    override fun write(key: String, text: String): Boolean {
        val file = fileFor(key) ?: return false
        if (text.length > MAX_BYTES) return false
        return try {
            dir.mkdirs()
            // Write-then-rename: a process killed mid-write must never leave a half-capsule that the
            // next launch parses as real clinical text.
            val temp = File(dir, "$key.json.tmp")
            temp.writeText(text, Charsets.UTF_8)
            if (file.exists() && !file.delete()) return false
            temp.renameTo(file)
        } catch (error: IOException) {
            false
        }
    }

    override fun delete(key: String) {
        fileFor(key)?.delete()
    }

    private companion object {
        const val MAX_BYTES = 4L * 1024 * 1024
    }
}

/** A blocking GET, because [CapsuleTransport] is called from `Dispatchers.IO`. */
class OkHttpCapsuleTransport(
    private val client: OkHttpClient = defaultClient()
) : CapsuleTransport {

    override fun get(url: String): CapsuleRawResponse {
        val request = Request.Builder()
            .url(url)
            // Ask for JSON explicitly: the Worker can serve an HTML page for `/`, and a challenge page
            // is HTML. A wrong-content-type answer must not be read as a capsule.
            .header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
        return try {
            client.newCall(request).execute().use { response ->
                // A body read failure after headers is still a transport problem, not a server verdict.
                val body = runCatching { response.body?.string() }.getOrNull()
                CapsuleRawResponse(status = response.code, body = body)
            }
        } catch (error: Exception) {
            // UnknownHost, timeout, TLS, socket reset: all mean "offline", and the caller has a cached
            // copy or a sentence for the reader. Never an exception out of a refresh.
            CapsuleRawResponse(transportError = error.message ?: error.javaClass.simpleName)
        }
    }

    private companion object {
        const val USER_AGENT = "AlAnharClinicalCapsules/1.0 (Al-Anhar Specialized Hospital)"

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            // 8 s / 12 s / 15 s was sized for a capsule's few kilobytes on a link that works. On a cold
            // 4G radio — the actual field case — the TLS handshake alone can consume most of 8 s, so the
            // section reported "offline" for a device that was merely waking up (PR-009). The budgets
            // now match the rest of the assistant: 30 s connect, 35 s read, and a call ceiling above
            // both so the socket's own reason survives.
            //
            // The capsule is still a cache-first read: this only governs the *refresh*, and a failed
            // refresh still serves the saved copy rather than blocking the reader.
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(35, TimeUnit.SECONDS)
            .callTimeout(40, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}

/** One repository per process: the cache is a directory, and two of them would just race. */
object ClinicalCapsules {

    @Volatile
    private var instance: ClinicalCapsuleRepository? = null

    fun repository(context: Context): ClinicalCapsuleRepository {
        instance?.let { return it }
        return synchronized(this) {
            instance ?: ClinicalCapsuleRepository(
                store = FileCapsuleStore(File(context.applicationContext.cacheDir, "capsules")),
                transport = OkHttpCapsuleTransport()
            ).also { instance = it }
        }
    }

    /** Bytes currently used by cached capsules — shown in the section so the copy is not invisible. */
    fun cacheSizeBytes(context: Context): Long {
        val dir = File(context.applicationContext.cacheDir, "capsules")
        return dir.listFiles()?.sumOf { it.length() } ?: 0L
    }
}
