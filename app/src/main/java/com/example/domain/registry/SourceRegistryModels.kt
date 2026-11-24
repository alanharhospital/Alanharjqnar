package com.example.domain.registry

import com.squareup.moshi.Json

enum class AccessCode {
    OA,
    SUB,
    MIX,
    FT,
    REG,
    MEM
}

enum class SourceVerificationStatus {
    UNVERIFIED
}

enum class SourceUsePolicy {
    LINK_ONLY
}

data class SourceRegistryRecord(
    val id: String,
    @Json(name = "name_en") val nameEn: String,
    @Json(name = "name_ar") val nameAr: String? = null,
    val url: String? = null,
    @Json(name = "source_type_raw") val sourceTypeRaw: String? = null,
    @Json(name = "specialty_raw") val specialtyRaw: String? = null,
    @Json(name = "content_type_raw") val contentTypeRaw: String? = null,
    @Json(name = "access_raw") val accessRaw: String? = null,
    @Json(name = "integration_raw") val integrationRaw: String? = null,
    @Json(name = "license_note_raw") val licenseNoteRaw: String? = null,
    @Json(name = "access_codes") val accessCodes: List<AccessCode> = emptyList(),
    @Json(name = "verification_status") val verificationStatus: SourceVerificationStatus = SourceVerificationStatus.UNVERIFIED,
    @Json(name = "last_verified") val lastVerified: String? = null,
    @Json(name = "reported_candidate") val reportedCandidate: Boolean = false,
    @Json(name = "use_policy") val usePolicy: SourceUsePolicy = SourceUsePolicy.LINK_ONLY,
    @Json(name = "no_content_use") val noContentUse: Boolean = false,
    val notes: String? = null,
    @Json(name = "needs_url_check") val needsUrlCheck: Boolean = false
)

data class SourceRegistryRejection(
    val id: String?,
    val reason: String
)

data class SourceRegistryCounts(
    val total: Int,
    val byAccessCode: Map<AccessCode, Int>,
    val unknownAccessCount: Int,
    val byUsePolicy: Map<SourceUsePolicy, Int>,
    val reportedCandidates: Int,
    val nullUrls: Int,
    val noContentUse: Int
)

data class SourceRegistryLoadResult(
    val records: List<SourceRegistryRecord>,
    val rejections: List<SourceRegistryRejection>,
    val counts: SourceRegistryCounts
)
