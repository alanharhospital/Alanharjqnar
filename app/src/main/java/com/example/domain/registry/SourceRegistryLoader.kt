package com.example.domain.registry

import android.content.Context
import com.squareup.moshi.Json
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.io.InputStream
import java.net.URI
import java.util.Locale

internal data class RawSourceRegistryRecord(
    val id: String? = null,
    @Json(name = "name_en") val nameEn: String? = null,
    @Json(name = "name_ar") val nameAr: String? = null,
    val url: String? = null,
    @Json(name = "source_type_raw") val sourceTypeRaw: String? = null,
    @Json(name = "specialty_raw") val specialtyRaw: String? = null,
    @Json(name = "content_type_raw") val contentTypeRaw: String? = null,
    @Json(name = "access_raw") val accessRaw: String? = null,
    @Json(name = "integration_raw") val integrationRaw: String? = null,
    @Json(name = "license_note_raw") val licenseNoteRaw: String? = null,
    @Json(name = "access_codes") val accessCodes: List<String>? = null,
    @Json(name = "verification_status") val verificationStatus: String? = null,
    @Json(name = "last_verified") val lastVerified: String? = null,
    @Json(name = "reported_candidate") val reportedCandidate: Boolean? = null,
    @Json(name = "use_policy") val usePolicy: String? = null,
    @Json(name = "no_content_use") val noContentUse: Boolean? = null,
    val notes: String? = null,
    @Json(name = "needs_url_check") val needsUrlCheck: Boolean? = null
)

object SourceRegistryLoader {

    const val DEFAULT_ASSET_NAME = "source_registry.json"

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val rawListType = Types.newParameterizedType(
        List::class.java,
        RawSourceRegistryRecord::class.java
    )
    private val rawAdapter = moshi.adapter<List<RawSourceRegistryRecord>>(rawListType)

    private val trackingParamExact = setOf(
        "trk",
        "fbclid",
        "gclid",
        "mc_cid",
        "mc_eid",
        "igshid",
        "yclid",
        "_hsenc",
        "_hsmi"
    )

    fun loadFromAssets(
        context: Context,
        assetFileName: String = DEFAULT_ASSET_NAME
    ): SourceRegistryLoadResult {
        return try {
            context.assets.open(assetFileName).use { stream ->
                loadFromStream(stream)
            }
        } catch (e: Exception) {
            SourceRegistryLoadResult(
                records = emptyList(),
                rejections = listOf(
                    SourceRegistryRejection(
                        id = null,
                        reason = "Failed to open asset $assetFileName: ${e.message ?: "unknown error"}"
                    )
                ),
                counts = computeCounts(emptyList())
            )
        }
    }

    fun loadFromStream(inputStream: InputStream): SourceRegistryLoadResult {
        val text = inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        return parseJson(text)
    }

    fun parseJson(json: String): SourceRegistryLoadResult {
        val rawItems = try {
            rawAdapter.fromJson(json)
        } catch (e: Exception) {
            return SourceRegistryLoadResult(
                records = emptyList(),
                rejections = listOf(
                    SourceRegistryRejection(
                        id = null,
                        reason = "Malformed registry JSON: ${e.message ?: "parse error"}"
                    )
                ),
                counts = computeCounts(emptyList())
            )
        }

        if (rawItems == null) {
            return SourceRegistryLoadResult(
                records = emptyList(),
                rejections = listOf(SourceRegistryRejection(id = null, reason = "Registry JSON was null")),
                counts = computeCounts(emptyList())
            )
        }

        val accepted = mutableListOf<SourceRegistryRecord>()
        val rejections = mutableListOf<SourceRegistryRejection>()
        val seenIds = LinkedHashSet<String>()

        for (raw in rawItems) {
            val cleanId = raw.id?.trim().orEmpty()
            if (cleanId.isEmpty()) {
                rejections += SourceRegistryRejection(id = null, reason = "Missing or blank id")
                continue
            }
            val canonicalId = cleanId.uppercase(Locale.ROOT)
            if (!seenIds.add(canonicalId)) {
                rejections += SourceRegistryRejection(id = cleanId, reason = "Duplicate id: $cleanId")
                continue
            }

            val cleanNameEn = raw.nameEn?.trim().orEmpty()
            if (cleanNameEn.isEmpty()) {
                rejections += SourceRegistryRejection(id = cleanId, reason = "Missing or blank name_en")
                continue
            }

            val needsUrlCheck = raw.needsUrlCheck == true
            val rawUrl = raw.url?.trim()?.takeIf { it.isNotEmpty() }
            val validatedUrl: String?
            if (rawUrl == null) {
                if (!needsUrlCheck) {
                    rejections += SourceRegistryRejection(
                        id = cleanId,
                        reason = "Null url is only allowed when needs_url_check is true"
                    )
                    continue
                }
                validatedUrl = null
            } else {
                val sanitized = sanitizeHttpsUrl(rawUrl)
                if (sanitized == null) {
                    rejections += SourceRegistryRejection(
                        id = cleanId,
                        reason = "Rejected non-https or invalid url: $rawUrl"
                    )
                    continue
                }
                validatedUrl = sanitized
            }

            val verificationStatus = parseVerificationStatus(raw.verificationStatus)
            if (verificationStatus == null) {
                rejections += SourceRegistryRejection(
                    id = cleanId,
                    reason = "Invalid verification_status: ${raw.verificationStatus}"
                )
                continue
            }

            val usePolicy = parseUsePolicy(raw.usePolicy)
            if (usePolicy == null) {
                rejections += SourceRegistryRejection(
                    id = cleanId,
                    reason = "Invalid use_policy: ${raw.usePolicy}"
                )
                continue
            }

            val mappedAccess = parseAccessCodes(raw.accessCodes)
            if (mappedAccess == null) {
                rejections += SourceRegistryRejection(
                    id = cleanId,
                    reason = "Invalid access_codes: ${raw.accessCodes}"
                )
                continue
            }

            accepted += SourceRegistryRecord(
                id = cleanId,
                nameEn = cleanNameEn,
                nameAr = raw.nameAr?.trim()?.takeIf { it.isNotEmpty() },
                url = validatedUrl,
                sourceTypeRaw = raw.sourceTypeRaw?.trim()?.takeIf { it.isNotEmpty() },
                specialtyRaw = raw.specialtyRaw?.trim()?.takeIf { it.isNotEmpty() },
                contentTypeRaw = raw.contentTypeRaw?.trim()?.takeIf { it.isNotEmpty() },
                accessRaw = raw.accessRaw?.trim()?.takeIf { it.isNotEmpty() },
                integrationRaw = raw.integrationRaw?.trim()?.takeIf { it.isNotEmpty() },
                licenseNoteRaw = raw.licenseNoteRaw?.trim()?.takeIf { it.isNotEmpty() },
                accessCodes = mappedAccess,
                verificationStatus = verificationStatus,
                lastVerified = raw.lastVerified?.trim()?.takeIf { it.isNotEmpty() },
                reportedCandidate = raw.reportedCandidate == true,
                usePolicy = usePolicy,
                noContentUse = raw.noContentUse == true,
                notes = raw.notes?.trim()?.takeIf { it.isNotEmpty() },
                needsUrlCheck = needsUrlCheck
            )
        }

        return SourceRegistryLoadResult(
            records = accepted,
            rejections = rejections,
            counts = computeCounts(accepted)
        )
    }

    fun sanitizeHttpsUrl(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return null
        val uri = try {
            URI(trimmed)
        } catch (_: Exception) {
            return null
        }
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
        if (scheme != "https") return null
        val host = uri.host?.takeIf { it.isNotBlank() } ?: return null

        val rawQuery = uri.rawQuery
        if (rawQuery.isNullOrEmpty()) {
            return if (uri.scheme == "https") {
                trimmed
            } else {
                URI(
                    "https",
                    uri.rawUserInfo,
                    host,
                    uri.port,
                    uri.rawPath,
                    null,
                    uri.rawFragment
                ).toASCIIString()
            }
        }

        val keptPairs = rawQuery.split("&")
            .filter { it.isNotEmpty() }
            .filterNot { pair ->
                val key = pair.substringBefore("=").lowercase(Locale.ROOT)
                isTrackingParam(key)
            }

        val cleanedQuery = if (keptPairs.isEmpty()) null else keptPairs.joinToString("&")
        return try {
            URI(
                "https",
                uri.rawUserInfo,
                host,
                uri.port,
                uri.rawPath,
                cleanedQuery,
                uri.rawFragment
            ).toASCIIString()
        } catch (_: Exception) {
            null
        }
    }

    fun isTrackingParam(paramName: String): Boolean {
        val key = paramName.lowercase(Locale.ROOT)
        return key.startsWith("utm_") ||
            key.startsWith("trk_") ||
            key in trackingParamExact
    }

    fun computeCounts(records: List<SourceRegistryRecord>): SourceRegistryCounts {
        val byAccess = LinkedHashMap<AccessCode, Int>()
        AccessCode.entries.forEach { byAccess[it] = 0 }
        var unknownAccess = 0
        val byPolicy = LinkedHashMap<SourceUsePolicy, Int>()
        SourceUsePolicy.entries.forEach { byPolicy[it] = 0 }
        var reported = 0
        var nullUrls = 0
        var noContentUse = 0

        for (record in records) {
            if (record.accessCodes.isEmpty()) {
                unknownAccess++
            } else {
                for (code in record.accessCodes.distinct()) {
                    byAccess[code] = (byAccess[code] ?: 0) + 1
                }
            }
            byPolicy[record.usePolicy] = (byPolicy[record.usePolicy] ?: 0) + 1
            if (record.reportedCandidate) reported++
            if (record.url == null) nullUrls++
            if (record.noContentUse) noContentUse++
        }

        return SourceRegistryCounts(
            total = records.size,
            byAccessCode = byAccess,
            unknownAccessCount = unknownAccess,
            byUsePolicy = byPolicy,
            reportedCandidates = reported,
            nullUrls = nullUrls,
            noContentUse = noContentUse
        )
    }

    private fun parseVerificationStatus(raw: String?): SourceVerificationStatus? {
        val value = raw?.trim()?.uppercase(Locale.ROOT) ?: return SourceVerificationStatus.UNVERIFIED
        return SourceVerificationStatus.entries.firstOrNull { it.name == value }
    }

    private fun parseUsePolicy(raw: String?): SourceUsePolicy? {
        val value = raw?.trim()?.uppercase(Locale.ROOT) ?: return SourceUsePolicy.LINK_ONLY
        return SourceUsePolicy.entries.firstOrNull { it.name == value }
    }

    private fun parseAccessCodes(raw: List<String>?): List<AccessCode>? {
        if (raw == null) return emptyList()
        val result = ArrayList<AccessCode>(raw.size)
        for (item in raw) {
            val normalized = item.trim().uppercase(Locale.ROOT)
            if (normalized.isEmpty()) continue
            val matched = AccessCode.entries.firstOrNull { it.name == normalized } ?: return null
            if (matched !in result) {
                result += matched
            }
        }
        return result
    }
}
