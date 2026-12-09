package com.example.ui.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.browser.customtabs.CustomTabsIntent

private const val TAG = "SafeIntents"

/**
 * Hardened OUTWARD intents (Sprint 6 repair, §2).
 *
 * The previous chip handlers were silent no-ops: the call site passed `onOpenArticle = null`, so the
 * Open button rendered nothing useful, and a URL-less article had nowhere to go. Users read that as
 * "the app is broken", which is only marginally better than a crash.
 *
 * These helpers never throw and always report whether the navigation actually happened, so the
 * caller can show an in-app fallback (a bottom sheet with the cached synopsis) instead of failing
 * silently. `FLAG_ACTIVITY_NEW_TASK` is applied because a Context obtained from a Composable is not
 * always an Activity — without the flag `startActivity` throws `AndroidRuntimeException`.
 */
object SafeIntents {

    /**
     * Builds the best available destination for a literature hit, preferring the canonical
     * identifier over a publisher URL (a DOI resolves forever; a publisher page rots).
     *
     * @return null when the article carries no citable location at all — the caller must then fall
     *   back to the in-app synopsis rather than pretending to navigate.
     */
    fun articleUrl(doi: String, pmid: String, publisherUrl: String): String? = when {
        doi.isNotBlank() -> "https://doi.org/${doi.trim()}"
        pmid.isNotBlank() -> "https://pubmed.ncbi.nlm.nih.gov/${pmid.trim()}/"
        publisherUrl.isNotBlank() && publisherUrl.startsWith("http") -> publisherUrl.trim()
        else -> null
    }

    /** A well-formed dialable/viewable URI, or null. Rejects garbage before it reaches the OS. */
    fun safeUri(url: String?): Uri? {
        if (url.isNullOrBlank()) return null
        val trimmed = url.trim()
        val scheme = trimmed.substringBefore(':', "").lowercase()
        if (scheme !in setOf("http", "https", "tel", "mailto", "geo")) return null
        return runCatching { Uri.parse(trimmed) }.getOrNull()
    }

    /**
     * Opens [url] in a Custom Tab when one is available, else a plain browser.
     *
     * @return true when something was launched. False is a normal outcome (no browser, bad URI) and
     *   the caller should render its offline fallback.
     */
    fun openUrl(context: Context, url: String?): Boolean {
        val uri = safeUri(url) ?: return false
        val appContext = context.applicationContext

        // Custom Tabs first: they keep the clinician inside the app's visual context.
        val custom = runCatching {
            CustomTabsIntent.Builder()
                .setShowTitle(true)
                .build()
                .also { it.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                .launchUrl(appContext, uri)
        }
        if (custom.isSuccess) return true

        return runCatching {
            appContext.startActivity(
                Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        }.getOrElse { e ->
            // ActivityNotFoundException is expected on a stripped tablet with no browser.
            if (e !is ActivityNotFoundException) {
                Log.w(TAG, "openUrl failed: ${e.javaClass.simpleName}")
            }
            false
        }
    }

    /** Exposes a share sheet for plain text. Returns false when no target exists. */
    fun shareText(context: Context, subject: String, body: String): Boolean {
        if (body.isBlank()) return false
        val appContext = context.applicationContext
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
        }
        return runCatching {
            val chooser = Intent.createChooser(send, subject)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(chooser)
            true
        }.getOrDefault(false)
    }
}
