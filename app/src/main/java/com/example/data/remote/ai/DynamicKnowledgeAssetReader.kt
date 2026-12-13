package com.example.data.remote.ai

import android.content.Context

/**
 * Lists and reads `assets/clinical_knowledge/` for [DynamicKnowledgeIngestion].
 *
 * The only Android-aware part of the ingestion feature: everything that decides *what an entry means*
 * lives in [DynamicKnowledgeIngestion], which is pure and tested headlessly. This class does two things
 * — ask the AssetManager what files exist, and hand back their bytes as text.
 *
 * ## Failure policy
 *
 * Every step is best-effort. A missing directory, an unreadable file, a listing that the platform
 * refuses to give: all produce an empty or partial pool. The assistant already has a defined behaviour
 * for "no ingested evidence" (it answers from the shipped deck), so the correct thing here is to reach
 * that behaviour rather than to throw on a background thread nobody is watching.
 */
object DynamicKnowledgeAssetReader {

    /** Asset file extensions the reader will consider. */
    private val ALLOWED = setOf("json", "md", "markdown", "txt")

    /** Hard ceiling on one file, so a huge accidental drop-in cannot block startup. */
    private const val MAX_BYTES = 2 * 1024 * 1024

    /**
     * Reads the whole pool.
     *
     * @param assetPaths names **relative to** [DynamicKnowledgeIngestion.ASSET_DIR]; production passes
     *   `null` and the reader lists the directory itself. Tests pass explicit names.
     */
    fun load(context: Context, assetPaths: List<String>? = null): DynamicKnowledgeIngestion.Pool {
        val names = assetPaths ?: listAssets(context)
        if (names.isEmpty()) return DynamicKnowledgeIngestion.Pool()
        val contents = linkedMapOf<String, String>()
        names.sorted().forEach { name ->
            val path = "${DynamicKnowledgeIngestion.ASSET_DIR}/$name"
            runCatching {
                context.assets.open(path).use { stream ->
                    // Guard before reading: `available()` is advisory, so the cap is applied to the
                    // bytes actually read as well.
                    val bytes = stream.readNBytes(MAX_BYTES)
                    String(bytes, Charsets.UTF_8)
                }
            }.onSuccess { text -> if (text.isNotBlank()) contents[path] = text }
        }
        return DynamicKnowledgeIngestion.parse(contents)
    }

    private fun listAssets(context: Context): List<String> = runCatching {
        context.assets.list(DynamicKnowledgeIngestion.ASSET_DIR)
            ?.filter { name -> ALLOWED.contains(name.substringAfterLast('.', "").lowercase()) }
            .orEmpty()
    }.getOrDefault(emptyList())
}
