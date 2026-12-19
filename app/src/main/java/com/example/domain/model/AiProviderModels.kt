package com.example.domain.model

enum class AiProviderId(
    val orderIndex: Int,
    val requiresKey: Boolean,
    val requiresConsent: Boolean,
    val baseUrl: String,
    val displayNameEn: String,
    val displayNameAr: String
) {
    GEMINI(
        orderIndex = 0,
        requiresKey = false,
        requiresConsent = false,
        baseUrl = "",
        displayNameEn = "Gemini (Firebase AI)",
        displayNameAr = "Gemini (Firebase AI)"
    ),
    GROQ(
        orderIndex = 1,
        requiresKey = true,
        requiresConsent = true,
        baseUrl = "https://api.groq.com/openai/v1",
        displayNameEn = "Groq Free Tier",
        displayNameAr = "Groq المجاني"
    ),
    /**
     * The hospital Cloudflare Worker gateway.
     *
     * First-class and **keyless**: it needs no API key and no consent, because it is the hospital's own
     * endpoint rather than a third-party account. `orderIndex = -1` puts it first, ahead of Gemini,
     * which cannot authenticate from an installed APK (App Check).
     */
    CLOUDFLARE(
        orderIndex = -1,
        requiresKey = false,
        requiresConsent = false,
        // PR-014 — the official domain, and only it.
        //
        // This string is what the settings sheet prints ("بوابة المستشفى السحابية • ${id.baseUrl}") and
        // what `GeminiScientificAssistant` appends "/chat/completions" to when this provider is the
        // configured one. A `*.workers.dev` hostname here therefore was not a comment: it was a network
        // path a clinician could reach from a settings toggle. No trailing slash, because every caller
        // appends "/…" itself and "//chat" is a different URL.
        baseUrl = "https://ai.alanharhospital.com",
        displayNameEn = "Cloudflare Workers AI (Llama 3.3 70B free cloud)",
        displayNameAr = "Cloudflare Workers AI (Llama 3.3 70B السحابي المجاني)"
    ),
    OPENROUTER(
        orderIndex = 2,
        requiresKey = true,
        requiresConsent = true,
        baseUrl = "https://openrouter.ai/api/v1",
        displayNameEn = "OpenRouter Free Models",
        displayNameAr = "نماذج OpenRouter المجانية"
    );

    fun displayName(isArabic: Boolean): String = if (isArabic) displayNameAr else displayNameEn
}

data class AiModelOption(
    val id: String,
    val displayName: String,
    val isFreeVerified: Boolean = true
)

enum class AiFailureKind(val shouldFailOver: Boolean) {
    RATE_LIMIT_429(true),
    SERVER_5XX(true),
    TIMEOUT(true),
    NETWORK(true),
    APP_CHECK(true),
    BAD_REQUEST_400(false),
    INVALID_KEY_401_403(false),
    CONTENT_OR_VALIDATION(false)
}

class AiProviderCallException(
    val providerId: AiProviderId,
    val kind: AiFailureKind,
    val retryAfterSeconds: Long? = null,
    val shortReasonEn: String,
    val shortReasonAr: String,
    cause: Throwable? = null
) : Exception(shortReasonEn, cause)

data class ProviderAttemptFailure(
    val providerId: AiProviderId,
    val kind: AiFailureKind,
    val shortReasonEn: String,
    val shortReasonAr: String,
    val retryAtMillis: Long? = null
)

sealed interface FailoverAnalysisOutcome {
    data class Success(val result: ClinicalCaseAnalysisResult) : FailoverAnalysisOutcome
    data class Failure(
        val combinedMessage: String,
        val failures: List<ProviderAttemptFailure>,
        val earliestRetryAtMillis: Long? = null
    ) : FailoverAnalysisOutcome
}

data class ProviderSettingsItemState(
    val providerId: AiProviderId,
    val enabled: Boolean,
    val hasKey: Boolean,
    val maskedKey: String?,
    val consentAccepted: Boolean,
    val selectedModelId: String?,
    val availableModels: List<AiModelOption>,
    val modelsLastFetchedMillis: Long,
    val modelsLoading: Boolean = false,
    val modelsError: String? = null,
    val cooldownUntilMillis: Long = 0L,
    val testStatusMessage: String? = null,
    val testSucceeded: Boolean? = null,
    val testingConnection: Boolean = false
)

enum class PiiCategory {
    PHONE_NUMBER,
    EMAIL_ADDRESS,
    LONG_NUMBER_SEQUENCE,
    NAME_LABEL;

    fun label(isArabic: Boolean): String = when (this) {
        PHONE_NUMBER -> if (isArabic) "رقم هاتف محتمل" else "Possible phone number"
        EMAIL_ADDRESS -> if (isArabic) "بريد إلكتروني" else "Email address"
        LONG_NUMBER_SEQUENCE -> if (isArabic) "تسلسل أرقام طويل (رقم ملف/هوية)" else "Long digit sequence (MRN/ID)"
        NAME_LABEL -> if (isArabic) "تسمية تشير إلى اسم مريض" else "Name or identifier label"
    }
}

data class PiiWarningState(
    val categories: List<PiiCategory>,
    val matchedFieldLabels: List<String>,
    val saveSessionAfterConfirm: Boolean
)
