package com.example

import android.content.Context
import android.util.Base64
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.security.AiKeyVault
import com.example.core.security.AiProviderPreferencesStore
import com.example.core.security.CachedProviderModels
import com.example.core.security.EncryptedSecret
import com.example.core.security.SecretCipher
import com.example.data.local.JournalDatabase
import com.example.data.remote.AcademicNetworkClients
import com.example.data.remote.MultiDatabaseSearchService
import com.example.data.repository.AiCaseFailoverOrchestrator
import com.example.data.repository.AiCaseProvider
import com.example.data.repository.CasePiiDetector
import com.example.data.repository.ClinicalReportPdfExporter
import com.example.data.repository.FirestoreJournalRepository
import com.example.data.repository.GeminiScientificAssistant
import com.example.data.repository.OpenAiCompatibleAiProvider
import com.example.domain.model.AiFailureKind
import com.example.domain.model.AiModelOption
import com.example.domain.model.AiProviderCallException
import com.example.domain.model.AiProviderId
import com.example.domain.model.ClinicalCaseAnalysisResult
import com.example.domain.model.ClinicalCaseInput
import com.example.domain.model.FailoverAnalysisOutcome
import com.example.domain.model.PiiCategory
import com.example.domain.model.ResearchArticle
import com.example.domain.model.SearchFilters
import com.example.domain.model.UiState
import com.example.ui.viewmodel.ClinicalIntelligenceViewModel
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AiFailoverAndVaultTest {

    private lateinit var context: Context
    private lateinit var db: JournalDatabase
    private lateinit var tempVaultDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
        db = Room.inMemoryDatabaseBuilder(context, JournalDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        tempVaultDir = File(context.cacheDir, "test_vault_${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        db.close()
        tempVaultDir.deleteRecursively()
    }

    private class FakeSecretCipher : SecretCipher {
        val deletedAliases = mutableListOf<String>()
        private val xorKey: Byte = 0x5A

        override fun encrypt(keyAlias: String, plaintext: String): EncryptedSecret {
            val raw = plaintext.toByteArray(Charsets.UTF_8)
            val xored = ByteArray(raw.size) { idx -> (raw[idx].toInt() xor xorKey.toInt()).toByte() }
            val iv = keyAlias.toByteArray(Charsets.UTF_8)
            return EncryptedSecret(
                ivBase64 = Base64.encodeToString(iv, Base64.NO_WRAP),
                ciphertextBase64 = Base64.encodeToString(xored, Base64.NO_WRAP)
            )
        }

        override fun decrypt(keyAlias: String, secret: EncryptedSecret): String {
            val ct = Base64.decode(secret.ciphertextBase64, Base64.NO_WRAP)
            val plain = ByteArray(ct.size) { idx -> (ct[idx].toInt() xor xorKey.toInt()).toByte() }
            return String(plain, Charsets.UTF_8)
        }

        override fun deleteKeyMaterial(keyAlias: String) {
            deletedAliases += keyAlias
        }
    }

    private class InMemoryPrefsStore : AiProviderPreferencesStore {
        // Explicit, because these tests model a profile that has been configured by hand. Defaults for
        // new provider ids are not assumed here: enabling one silently would change which provider each
        // assertion is about.
        private val enabledMap = mutableMapOf(
            AiProviderId.CLOUDFLARE to false,
            AiProviderId.GEMINI to true,
            AiProviderId.GROQ to false,
            AiProviderId.OPENROUTER to false
        )
        private val consentMap = mutableMapOf(
            AiProviderId.GEMINI to true,
            AiProviderId.GROQ to false,
            AiProviderId.OPENROUTER to false
        )
        private val selectedModelMap = mutableMapOf<AiProviderId, String?>()
        private val cachedModelsMap = mutableMapOf<AiProviderId, CachedProviderModels>()
        private val cooldownMap = mutableMapOf<AiProviderId, Long>()

        override fun isEnabled(providerId: AiProviderId): Boolean = enabledMap[providerId] ?: false
        override fun setEnabled(providerId: AiProviderId, enabled: Boolean) {
            enabledMap[providerId] = enabled
        }

        override fun hasConsent(providerId: AiProviderId): Boolean =
            if (!providerId.requiresConsent) true else consentMap[providerId] ?: false

        override fun setConsent(providerId: AiProviderId, accepted: Boolean) {
            consentMap[providerId] = accepted
        }

        override fun getSelectedModelId(providerId: AiProviderId): String? = selectedModelMap[providerId]
        override fun setSelectedModelId(providerId: AiProviderId, modelId: String?) {
            if (modelId == null) selectedModelMap.remove(providerId) else selectedModelMap[providerId] = modelId
        }

        override fun getCachedModels(providerId: AiProviderId): CachedProviderModels? = cachedModelsMap[providerId]
        override fun saveCachedModels(providerId: AiProviderId, models: List<AiModelOption>, fetchedAtMillis: Long) {
            cachedModelsMap[providerId] = CachedProviderModels(models, fetchedAtMillis)
        }

        override fun clearCachedModels(providerId: AiProviderId) {
            cachedModelsMap.remove(providerId)
        }

        override fun getCooldownUntilMillis(providerId: AiProviderId): Long = cooldownMap[providerId] ?: 0L
        override fun setCooldownUntilMillis(providerId: AiProviderId, untilMillis: Long) {
            cooldownMap[providerId] = untilMillis
        }
    }

    private class FakeProvider(
        override val providerId: AiProviderId,
        private val modelsToReturn: List<AiModelOption> = listOf(AiModelOption("free-model-${providerId.name.lowercase()}", "Free Model")),
        private val onAnalyze: (Int, String?) -> Result<ClinicalCaseAnalysisResult>
    ) : AiCaseProvider {
        var callCount = 0

        override suspend fun analyzeCase(
            caseInput: ClinicalCaseInput,
            evidenceRefs: List<ResearchArticle>,
            isArabic: Boolean,
            apiKey: String?,
            modelId: String?
        ): Result<ClinicalCaseAnalysisResult> {
            callCount++
            return onAnalyze(callCount, modelId)
        }

        override suspend fun fetchAvailableModels(apiKey: String): Result<List<AiModelOption>> =
            Result.success(modelsToReturn)

        override suspend fun testConnection(apiKey: String?, modelId: String?, isArabic: Boolean): Result<String> =
            Result.success("${providerId.displayNameEn}: OK")
    }

    private fun sampleAnalysis(label: String) = ClinicalCaseAnalysisResult(
        identifiedTopic = "Acute Hypoxemic Respiratory Failure",
        availableInformationSummary = "SpO2 88%",
        establishedMedicalEvidence = "Oxygenation assessment principles.",
        publishedGuidelinesSummary = "ATS/ERS guidance.",
        researchFindingsSummary = "No invented studies.",
        aiEducationalInterpretation = "Educational overview only.",
        missingInformation = emptyList(),
        assessmentChecklist = listOf("Verify ABG"),
        differentialDiagnoses = emptyList(),
        relevantInvestigations = emptyList(),
        traceableReferences = emptyList(),
        providerLabel = label
    )

    private fun mockHttpClient(handler: (okhttp3.Request) -> Response): OkHttpClient {
        return OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .addInterceptor(Interceptor { chain -> handler(chain.request()) })
            .build()
    }

    @Test
    fun cipherRoundTrip_andVaultMaskingAndDeletion() {
        val fakeCipher = FakeSecretCipher()
        val vault = AiKeyVault(tempVaultDir, fakeCipher)
        val rawGroqKey = "gsk_synthetic_test_token_1234567890"

        val masked = vault.saveKey(AiProviderId.GROQ, "  $rawGroqKey  ")
        assertEquals("••••••••7890", masked)
        assertTrue(vault.hasKey(AiProviderId.GROQ))
        assertEquals(rawGroqKey, vault.getKey(AiProviderId.GROQ))
        assertEquals("••••••••7890", vault.maskedKey(AiProviderId.GROQ))

        // Stored JSON must NOT contain plaintext secret
        val diskText = File(tempVaultDir, AiKeyVault.DEFAULT_VAULT_FILE).readText()
        assertFalse(diskText.contains(rawGroqKey))
        assertFalse(diskText.contains("7890"))

        vault.deleteKey(AiProviderId.GROQ)
        assertFalse(vault.hasKey(AiProviderId.GROQ))
        assertNull(vault.getKey(AiProviderId.GROQ))
        assertTrue(fakeCipher.deletedAliases.contains("alanhar_ai_key_groq"))
    }

    @Test
    fun openRouterFilter_keepsOnlyZeroPriceModels() {
        val rawCatalogJson = """
            {
              "data": [
                {"id": "vendor/paid-alpha", "name": "Paid Alpha", "pricing": {"prompt": "0.0001", "completion": "0.0002"}},
                {"id": "vendor/free-beta:free", "name": "Free Beta", "pricing": {"prompt": "0", "completion": "0"}},
                {"id": "vendor/half-free", "name": "Half Free", "pricing": {"prompt": "0", "completion": "0.00001"}},
                {"id": "vendor/free-gamma", "name": "Free Gamma", "pricing": {"prompt": 0.0, "completion": "0.00"}},
                {"id": "vendor/missing-pricing", "name": "No Pricing"}
              ]
            }
        """.trimIndent()

        val filtered = OpenAiCompatibleAiProvider.parseModelsCatalog(AiProviderId.OPENROUTER, rawCatalogJson)
        val ids = filtered.map { it.id }
        assertEquals(listOf("vendor/free-beta:free", "vendor/free-gamma"), ids)
        assertTrue(filtered.all { it.isFreeVerified })
    }

    @Test
    fun rateLimit429_failsOverToNextEnabledProvider_andRecordsCooldown() = runBlocking {
        var now = 1_000_000L
        val cipher = FakeSecretCipher()
        val vault = AiKeyVault(tempVaultDir, cipher).apply {
            saveKey(AiProviderId.GROQ, "gsk_test_0001")
        }
        val prefs = InMemoryPrefsStore().apply {
            setEnabled(AiProviderId.GEMINI, true)
            setEnabled(AiProviderId.GROQ, true)
            setConsent(AiProviderId.GROQ, true)
        }

        val gemini = FakeProvider(AiProviderId.GEMINI) { _, _ ->
            Result.failure(
                AiProviderCallException(
                    providerId = AiProviderId.GEMINI,
                    kind = AiFailureKind.RATE_LIMIT_429,
                    retryAfterSeconds = null,
                    shortReasonEn = "Gemini: quota 429.",
                    shortReasonAr = "Gemini: حد الاستخدام 429."
                )
            )
        }
        val groq = FakeProvider(AiProviderId.GROQ) { _, model ->
            Result.success(sampleAnalysis("Groq Free Tier • $model"))
        }

        val orchestrator = AiCaseFailoverOrchestrator(
            providers = mapOf(AiProviderId.GEMINI to gemini, AiProviderId.GROQ to groq),
            keyVault = vault,
            prefsStore = prefs,
            clockMillis = { now }
        )

        val outcome = orchestrator.analyzeCase(ClinicalCaseInput(chiefComplaint = "Dyspnea"), emptyList(), isArabic = false)
        assertTrue(outcome is FailoverAnalysisOutcome.Success)
        val res = (outcome as FailoverAnalysisOutcome.Success).result
        assertTrue(res.providerLabel.startsWith("Groq Free Tier"))
        assertEquals(1, gemini.callCount)
        assertEquals(1, groq.callCount)
        // Missing Retry-After defaults to 60s cooldown on Gemini
        assertEquals(now + 60_000L, prefs.getCooldownUntilMillis(AiProviderId.GEMINI))

        // Second call within 60s skips Gemini completely
        now += 15_000L
        val secondOutcome = orchestrator.analyzeCase(ClinicalCaseInput(chiefComplaint = "Dyspnea"), emptyList(), isArabic = false)
        assertTrue(secondOutcome is FailoverAnalysisOutcome.Success)
        assertEquals(1, gemini.callCount)
        assertEquals(2, groq.callCount)

        // Advance past 60s -> Gemini attempted again
        now += 50_000L
        orchestrator.analyzeCase(ClinicalCaseInput(chiefComplaint = "Dyspnea"), emptyList(), isArabic = false)
        assertEquals(2, gemini.callCount)
    }

    @Test
    fun http400AndInvalidKey401_doNotFailOver() = runBlocking {
        val cipher = FakeSecretCipher()
        val vault = AiKeyVault(tempVaultDir, cipher).apply {
            saveKey(AiProviderId.GROQ, "gsk_bad_key")
            saveKey(AiProviderId.OPENROUTER, "or_valid_key")
        }
        val prefs = InMemoryPrefsStore().apply {
            setEnabled(AiProviderId.GEMINI, true)
            setEnabled(AiProviderId.GROQ, true)
            setConsent(AiProviderId.GROQ, true)
            setEnabled(AiProviderId.OPENROUTER, true)
            setConsent(AiProviderId.OPENROUTER, true)
        }

        val gemini400 = FakeProvider(AiProviderId.GEMINI) { _, _ ->
            Result.failure(
                AiProviderCallException(
                    providerId = AiProviderId.GEMINI,
                    kind = AiFailureKind.BAD_REQUEST_400,
                    shortReasonEn = "Gemini: bad request (400).",
                    shortReasonAr = "Gemini: طلب غير صالح (400)."
                )
            )
        }
        val groqUnused = FakeProvider(AiProviderId.GROQ) { _, _ -> Result.success(sampleAnalysis("Groq")) }
        val openRouterUnused = FakeProvider(AiProviderId.OPENROUTER) { _, _ -> Result.success(sampleAnalysis("OR")) }

        val orchestrator400 = AiCaseFailoverOrchestrator(
            providers = mapOf(
                AiProviderId.GEMINI to gemini400,
                AiProviderId.GROQ to groqUnused,
                AiProviderId.OPENROUTER to openRouterUnused
            ),
            keyVault = vault,
            prefsStore = prefs
        )
        val out400 = orchestrator400.analyzeCase(ClinicalCaseInput(chiefComplaint = "Hypoxia"), emptyList(), isArabic = false)
        assertTrue(out400 is FailoverAnalysisOutcome.Failure)
        assertEquals(1, gemini400.callCount)
        assertEquals(0, groqUnused.callCount)
        assertEquals(0, openRouterUnused.callCount)

        // Now Gemini disabled, Groq returns 401 -> MUST NOT fail over to OpenRouter
        prefs.setEnabled(AiProviderId.GEMINI, false)
        val groq401 = FakeProvider(AiProviderId.GROQ) { _, _ ->
            Result.failure(
                AiProviderCallException(
                    providerId = AiProviderId.GROQ,
                    kind = AiFailureKind.INVALID_KEY_401_403,
                    shortReasonEn = "Groq: invalid API key (401).",
                    shortReasonAr = "Groq: مفتاح API غير صالح (401)."
                )
            )
        }
        val orchestrator401 = AiCaseFailoverOrchestrator(
            providers = mapOf(
                AiProviderId.GROQ to groq401,
                AiProviderId.OPENROUTER to openRouterUnused
            ),
            keyVault = vault,
            prefsStore = prefs
        )
        val out401 = orchestrator401.analyzeCase(ClinicalCaseInput(chiefComplaint = "Hypoxia"), emptyList(), isArabic = true)
        assertTrue(out401 is FailoverAnalysisOutcome.Failure)
        assertEquals(1, groq401.callCount)
        assertEquals(0, openRouterUnused.callCount)
        val msg = (out401 as FailoverAnalysisOutcome.Failure).combinedMessage
        assertTrue(msg.contains("401"))
    }

    @Test
    fun allFail_producesCombinedArabicAndEnglishMessageWithReasonsAndEarliestRetry() = runBlocking {
        val now = 2_000_000L
        val cipher = FakeSecretCipher()
        val vault = AiKeyVault(tempVaultDir, cipher).apply {
            saveKey(AiProviderId.GROQ, "gsk_123456789")
            saveKey(AiProviderId.OPENROUTER, "or_123456789")
        }
        val prefs = InMemoryPrefsStore().apply {
            setEnabled(AiProviderId.GEMINI, true)
            setEnabled(AiProviderId.GROQ, true)
            setConsent(AiProviderId.GROQ, true)
            setEnabled(AiProviderId.OPENROUTER, true)
            setConsent(AiProviderId.OPENROUTER, true)
        }

        val clientWithRetryAfter = mockHttpClient { req ->
            when {
                req.url.encodedPath.endsWith("/models") -> Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("""{"data":[{"id":"test-chat-model","name":"Test Model","pricing":{"prompt":"0","completion":"0"}}]}""".toResponseBody("application/json".toMediaType()))
                    .build()
                req.url.host == "api.groq.com" -> Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(429)
                    .message("Too Many Requests")
                    .header("Retry-After", "45")
                    .body("""{"error":"rate limit"}""".toResponseBody("application/json".toMediaType()))
                    .build()
                else -> Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(503)
                    .message("Service Unavailable")
                    .body("""{"error":"down"}""".toResponseBody("application/json".toMediaType()))
                    .build()
            }
        }

        val gemini = FakeProvider(AiProviderId.GEMINI) { _, _ ->
            Result.failure(
                AiProviderCallException(
                    providerId = AiProviderId.GEMINI,
                    kind = AiFailureKind.NETWORK,
                    shortReasonEn = "Gemini: network timeout.",
                    shortReasonAr = "Gemini: انقطاع الشبكة."
                )
            )
        }

        val orchestrator = AiCaseFailoverOrchestrator(
            providers = mapOf(
                AiProviderId.GEMINI to gemini,
                AiProviderId.GROQ to OpenAiCompatibleAiProvider(AiProviderId.GROQ, clientWithRetryAfter) { now },
                AiProviderId.OPENROUTER to OpenAiCompatibleAiProvider(AiProviderId.OPENROUTER, clientWithRetryAfter) { now }
            ),
            keyVault = vault,
            prefsStore = prefs,
            clockMillis = { now }
        )

        val outcome = orchestrator.analyzeCase(ClinicalCaseInput(chiefComplaint = "Sepsis"), emptyList(), isArabic = true)
        assertTrue(outcome is FailoverAnalysisOutcome.Failure)
        val failure = outcome as FailoverAnalysisOutcome.Failure
        assertEquals(3, failure.failures.size)
        // Earliest retry matches Groq's explicit Retry-After: 45s header!
        assertEquals(now + 45_000L, failure.earliestRetryAtMillis)
        assertTrue(failure.combinedMessage.contains("تعذّر التحليل"))
        assertTrue(failure.combinedMessage.contains("Analysis failed across all active AI providers"))
        assertTrue(failure.combinedMessage.contains("45"))
        assertTrue(failure.combinedMessage.contains("Gemini"))
        assertTrue(failure.combinedMessage.contains("Groq"))
        assertTrue(failure.combinedMessage.contains("OpenRouter"))
    }

    @Test
    fun noConsent_blocksExternalProvider_evenWhenEnabledAndKeyed() = runBlocking {
        val cipher = FakeSecretCipher()
        val vault = AiKeyVault(tempVaultDir, cipher).apply {
            saveKey(AiProviderId.GROQ, "gsk_valid_key_9999")
        }
        val prefs = InMemoryPrefsStore().apply {
            setEnabled(AiProviderId.GEMINI, false)
            setEnabled(AiProviderId.GROQ, true)
            setConsent(AiProviderId.GROQ, false)
        }
        val groq = FakeProvider(AiProviderId.GROQ) { _, _ -> Result.success(sampleAnalysis("Groq")) }

        // Cloudflare must be explicitly disabled here: it is keyless and on by default, so it *is* an
        // external destination for this case and the de-identification gate is correct to fire. The
        // property under test is "a consentless provider is not dispatched to", not "nothing external
        // exists" — the old assertion conflated the two, which is how the Cloudflare PII gap hid.
        prefs.setEnabled(AiProviderId.CLOUDFLARE, false)
        val orchestrator = AiCaseFailoverOrchestrator(
            providers = mapOf(AiProviderId.GROQ to groq),
            keyVault = vault,
            prefsStore = prefs
        )
        assertFalse(orchestrator.hasActiveExternalProvider())
        val outcome = orchestrator.analyzeCase(ClinicalCaseInput(chiefComplaint = "Asthma"), emptyList(), isArabic = false)
        assertTrue(outcome is FailoverAnalysisOutcome.Failure)
        assertEquals(0, groq.callCount)
    }

    /**
     * The Cloudflare PII gap, as a test.
     *
     * On a default install Cloudflare is the only enabled provider and it needs no key. The previous
     * `hasActiveExternalProvider()` listed only the two keyed providers, so it answered "false" and the
     * view model skipped `CasePiiDetector` — then sent the narrative to the Worker. A keyless tier is
     * still an external destination.
     */
    @Test
    fun keylessCloudflare_countsAsExternalDestination_forPiiGate() = runBlocking {
        val vault = AiKeyVault(tempVaultDir, FakeSecretCipher())
        val prefs = InMemoryPrefsStore().apply {
            setEnabled(AiProviderId.CLOUDFLARE, true)
            setEnabled(AiProviderId.GEMINI, false)
            setEnabled(AiProviderId.GROQ, false)
            setEnabled(AiProviderId.OPENROUTER, false)
        }
        val orchestrator = AiCaseFailoverOrchestrator(
            providers = emptyMap(), // MainActivity registers nothing for Cloudflare; it is resolved by default
            keyVault = vault,
            prefsStore = prefs
        )
        assertTrue(
            "a keyless provider still leaves the device, so the PII gate must run",
            orchestrator.hasActiveExternalProvider()
        )
        // And it is planned first, without a key and without a map entry.
        assertEquals(AiProviderId.CLOUDFLARE, orchestrator.tierPlan().ids.firstOrNull())
        assertTrue(orchestrator.hasProvider(AiProviderId.CLOUDFLARE))
    }

    @Test
    fun piiDetector_detectsPhoneEmailLongDigitsAndNameLabels_withoutModifyingInput() {
        val cleanInput = ClinicalCaseInput(
            chiefComplaint = "Acute hypercapnic respiratory failure",
            bloodPressureMmHg = "120/80",
            demographicsNote = "Admitted 2026-11-19"
        )
        assertFalse(CasePiiDetector.inspect(cleanInput).hasPotentialPii)

        val phoneCase = ClinicalCaseInput(chiefComplaint = "Call +966 50 123 4567 if unstable")
        assertTrue(CasePiiDetector.inspect(phoneCase).categories.contains(PiiCategory.PHONE_NUMBER))

        val emailCase = ClinicalCaseInput(medicalHistory = "Follow up report sent to patient@example.com")
        assertTrue(CasePiiDetector.inspect(emailCase).categories.contains(PiiCategory.EMAIL_ADDRESS))

        val digitsCase = ClinicalCaseInput(otherReports = "File reference 987654321 reviewed")
        assertTrue(CasePiiDetector.inspect(digitsCase).categories.contains(PiiCategory.LONG_NUMBER_SEQUENCE))

        val nameEnCase = ClinicalCaseInput(demographicsNote = "Patient Name: John Doe")
        assertTrue(CasePiiDetector.inspect(nameEnCase).categories.contains(PiiCategory.NAME_LABEL))

        val nameArCase = ClinicalCaseInput(demographicsNote = "الاسم: محمد علي")
        assertTrue(CasePiiDetector.inspect(nameArCase).categories.contains(PiiCategory.NAME_LABEL))

        // ViewModel pauses without modifying caseInput, then succeeds on confirmPiiSendAnyway
        val cipher = FakeSecretCipher()
        val vault = AiKeyVault(tempVaultDir, cipher).apply { saveKey(AiProviderId.GROQ, "gsk_valid_key") }
        val prefs = InMemoryPrefsStore().apply {
            setEnabled(AiProviderId.GEMINI, false)
            setEnabled(AiProviderId.GROQ, true)
            setConsent(AiProviderId.GROQ, true)
        }
        val groq = FakeProvider(AiProviderId.GROQ) { _, m -> Result.success(sampleAnalysis("Groq • $m")) }
        val orchestrator = AiCaseFailoverOrchestrator(mapOf(AiProviderId.GROQ to groq), vault, prefs)
        val noNetClients = object : AcademicNetworkClients() {
            override suspend fun searchPubMed(filters: SearchFilters, page: Int, pageSize: Int) = emptyList<ResearchArticle>()
            override suspend fun searchEuropePmc(filters: SearchFilters, page: Int, pageSize: Int) = emptyList<ResearchArticle>()
        }
        val vm = ClinicalIntelligenceViewModel(
            firestoreRepo = FirestoreJournalRepository(context),
            searchService = MultiDatabaseSearchService(noNetClients, db.cachedArticleDao(), db.syncLogDao()),
            geminiAssistant = GeminiScientificAssistant(),
            pdfExporter = ClinicalReportPdfExporter(context),
            currentUserId = "test-user",
            keyVault = vault,
            providerPrefsStore = prefs,
            aiFailoverOrchestrator = orchestrator
        )

        val originalComplaint = "Name: Ali Phone 050-123-4567"
        vm.updateCaseInput { it.copy(chiefComplaint = originalComplaint) }
        vm.analyzeClinicalCase(isArabic = false, saveSession = false)

        // Must pause with PII warning and keep text untouched
        assertNotNull(vm.pendingPiiWarning.value)
        assertEquals(originalComplaint, vm.caseInput.value.chiefComplaint)
        assertEquals(0, groq.callCount)

        // Confirm send anyway
        vm.confirmPiiSendAnyway(isArabic = false)
        val deadline = System.currentTimeMillis() + 5000L
        while (vm.caseAnalysisState.value is UiState.Loading && System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        assertNull(vm.pendingPiiWarning.value)
        assertTrue(vm.caseAnalysisState.value is UiState.Success)
        assertEquals(1, groq.callCount)
        assertEquals(originalComplaint, vm.caseInput.value.chiefComplaint)

        // Deleting key revokes consent and disables provider
        vm.deleteProviderKey(AiProviderId.GROQ)
        assertFalse(prefs.hasConsent(AiProviderId.GROQ))
        assertFalse(prefs.isEnabled(AiProviderId.GROQ))
    }

    @Test
    fun responseSizeCap_rejectsPayloadsOver2Mb() = runBlocking {
        val oversizedBody = "x".repeat((2 * 1024 * 1024) + 512)
        val oversizedClient = mockHttpClient { req ->
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(oversizedBody.toResponseBody("application/json".toMediaType()))
                .build()
        }
        val groq = OpenAiCompatibleAiProvider(AiProviderId.GROQ, oversizedClient)
        val res = groq.fetchAvailableModels("gsk_key")
        assertTrue(res.isFailure)
        val ex = res.exceptionOrNull() as? AiProviderCallException
        assertEquals(AiFailureKind.CONTENT_OR_VALIDATION, ex?.kind)
        assertTrue(ex?.shortReasonEn?.contains("2 MB") == true)
    }

    @Test
    fun neverFailCircuitBreaker_inProtocolsAndCaseAnalysis_returnsStructuredSuccessWhenCloudFails() = runBlocking {
        val cipher = FakeSecretCipher()
        val vault = AiKeyVault(tempVaultDir, cipher)
        val prefs = InMemoryPrefsStore().apply {
            setEnabled(AiProviderId.GEMINI, false)
            setEnabled(AiProviderId.GROQ, false)
            setEnabled(AiProviderId.OPENROUTER, false)
        }
        val failingClients = object : AcademicNetworkClients() {
            override suspend fun searchPubMed(filters: SearchFilters, page: Int, pageSize: Int) =
                throw java.net.UnknownHostException("offline")
            override suspend fun searchEuropePmc(filters: SearchFilters, page: Int, pageSize: Int) =
                throw java.net.UnknownHostException("offline")
            override suspend fun searchOpenAlex(filters: SearchFilters, page: Int, pageSize: Int) =
                throw java.net.UnknownHostException("offline")
        }
        val orchestrator = AiCaseFailoverOrchestrator(emptyMap(), vault, prefs)
        val vm = ClinicalIntelligenceViewModel(
            firestoreRepo = FirestoreJournalRepository(context),
            searchService = MultiDatabaseSearchService(failingClients, db.cachedArticleDao(), db.syncLogDao()),
            geminiAssistant = GeminiScientificAssistant(),
            pdfExporter = ClinicalReportPdfExporter(context),
            currentUserId = "test-user",
            keyVault = vault,
            providerPrefsStore = prefs,
            aiFailoverOrchestrator = orchestrator
        )

        // 1. Protocols & Guidelines Explorer Never-Fail Circuit Breaker
        vm.exploreDiagnosis("mechanical ventilation and ards", isArabic = false, bookmarkTopic = false)
        val deadline = System.currentTimeMillis() + 8000L
        while (vm.diagnosisReportState.value is UiState.Loading && System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        val diagState = vm.diagnosisReportState.value
        assertTrue("Expected Never-Fail UiState.Success for exploreDiagnosis, got $diagState", diagState is UiState.Success)
        val report = (diagState as UiState.Success).data
        assertTrue(report.definition.isNotBlank())
        assertTrue(report.evidenceBasedManagementPrinciples.isNotBlank())
        assertTrue(report.traceableReferences.isNotEmpty())

        // 2. Evidence Comparison Never-Fail Circuit Breaker
        vm.compareEvidenceForTopic("mechanical ventilation and ards", isArabic = false)
        val deadline2 = System.currentTimeMillis() + 8000L
        while (vm.evidenceComparisonState.value is UiState.Loading && System.currentTimeMillis() < deadline2) {
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        val compState = vm.evidenceComparisonState.value
        assertTrue("Expected Never-Fail UiState.Success for compareEvidenceForTopic, got $compState", compState is UiState.Success)

        // 3. Case Analysis with every cloud provider down.
        //
        // The contract changed deliberately. It used to assert a success whose providerLabel said
        // "Level-4" and whose interpretation mentioned the screening engines — i.e. it certified the
        // canned fallback as an analysis. What matters now is that the screen still carries the
        // hospital's own evidence AND says, in the answer, why no model produced it. A silent
        // substitution is the failure this asserts against.
        vm.updateCaseInput {
            it.copy(
                chiefComplaint = "Severe ARDS and septic shock",
                spo2Percent = "85",
                abgPh = "7.21",
                labCreatinineMgDl = "2.1"
            )
        }
        vm.analyzeClinicalCase(isArabic = false, saveSession = false)
        val deadline3 = System.currentTimeMillis() + 8000L
        while (vm.caseAnalysisState.value is UiState.Loading && System.currentTimeMillis() < deadline3) {
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        val caseState = vm.caseAnalysisState.value
        assertTrue("Expected UiState.Success with the local floor, got $caseState", caseState is UiState.Success)
        val caseRes = (caseState as UiState.Success).data
        // Named honestly, not as an "intelligence synthesis".
        assertTrue(
            "The local floor must be labelled as such: '${caseRes.providerLabel}'",
            caseRes.providerLabel.contains("Local hospital reference")
        )
        // The clinician must be told why no cloud provider answered.
        assertTrue(
            "The answer must state the provider failure reason",
            caseRes.aiEducationalInterpretation.contains("Why no cloud provider answered")
        )
        // And the evidence engine still contributes: no regression in the offline floor.
        assertTrue(caseRes.aiEducationalInterpretation.contains("ClinicalSafetyScreener"))
        assertTrue(caseRes.aiEducationalInterpretation.contains("ClinicalDosageEngine"))
        // A differential is now produced instead of an empty list — an empty DDx was the symptom that
        // made the old fallback look like a silent failure.
        assertTrue(
            "The local floor must still rank a differential: ${caseRes.differentialDiagnoses.size}",
            caseRes.differentialDiagnoses.isNotEmpty()
        )
        // 4. Explore Diagnosis: Liver disease returns Hepatology (EASL/AASLD) WITHOUT ARDS Berlin criteria
        vm.exploreDiagnosis("liver disease", isArabic = false, bookmarkTopic = false)
        val deadline4 = System.currentTimeMillis() + 8000L
        while (vm.diagnosisReportState.value is UiState.Loading && System.currentTimeMillis() < deadline4) {
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        val liverDiag = vm.diagnosisReportState.value
        assertTrue("Expected Hepatology protocol Success for 'liver disease', got $liverDiag", liverDiag is UiState.Success)
        val liverReport = (liverDiag as UiState.Success).data
        assertTrue(liverReport.definition.contains("Hepatology", ignoreCase = true) || liverReport.definition.contains("Liver", ignoreCase = true))
        assertFalse("Liver query must not inject Berlin/ARDS boilerplate", liverReport.definition.contains("Berlin", ignoreCase = true))

        // 5. Explore Diagnosis: Unmatched gibberish returns UiState.Error (no fabricated ARDS report)
        vm.exploreDiagnosis("xyzunknowncondition999", isArabic = false, bookmarkTopic = false)
        val deadline5 = System.currentTimeMillis() + 8000L
        while (vm.diagnosisReportState.value is UiState.Loading && System.currentTimeMillis() < deadline5) {
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        assertTrue(
            "Expected UiState.Error on completely unrecognized query, got ${vm.diagnosisReportState.value}",
            vm.diagnosisReportState.value is UiState.Error
        )
    }
}
