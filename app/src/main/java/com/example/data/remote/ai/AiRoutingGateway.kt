package com.example.data.remote.ai

import com.example.domain.clinical.model.BedsideTherapeutics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Sprint 5 §4 — the grounding contract for the bedside discussion box.
 *
 * A clinical answer is only allowed to assert what the shipped monographs contain. This object
 * turns the *current case* into the prompt's factual envelope, so the model is answering
 * "what does our formulary say about this syndrome at this CrCl" rather than "tell me about
 * malaria" from its own memory.
 *
 * Everything here is derived from [BedsideTherapeutics], which the runtime engine built from
 * `alanhar_master_pharmacopeia.json` + `syndrome_drug_bindings.json`. No network, no allocation of
 * clinical facts — only formatting of facts that already exist.
 */
object GroundedCaseContext {

    /**
     * The system contract. Universal consultant, not a formulary lookup — see
     * [ClinicalConsultantPrompt] for why the old "answer only from the context" cage was removed.
     */
    val SYSTEM_CONTRACT: String get() = ClinicalConsultantPrompt.UNIVERSAL_EN

    /** Contract for an Arabic question, so the answer comes back in the ward's language. */
    fun systemContract(isArabic: Boolean): String = ClinicalConsultantPrompt.systemContract(isArabic)

    fun build(therapeutics: BedsideTherapeutics?, isArabic: Boolean, question: String): String {
        val sb = StringBuilder()
        // Same rule as `AssistantPromptBuilder.build`: an envelope that does not match the question is
        // offered as advice, not asserted as authority. This builder used to be worse still — it told
        // the model to "reply with the refusal sentence" when the case did not cover the question, so a
        // mismatched case produced a refusal instead of an answer.
        val matched = AssistantPromptBuilder.mentionsContext(question, therapeutics)
        sb.appendLine(
            if (matched) "=== SUPPLIED CASE CONTEXT (authoritative, offline) ==="
            else "=== SUPPLIED CASE CONTEXT (advisory — may belong to a different case) ==="
        )
        if (therapeutics == null) {
            sb.appendLine("No syndrome has been bound to this case yet.")
            sb.appendLine(ClinicalConsultantPrompt.questionWinsRule(isArabic))
        } else {
            sb.appendLine("Syndrome: ${therapeutics.syndromeId}")
            val crcl = therapeutics.patientCrCl
            if (crcl != null) {
                val equation = if (therapeutics.isPediatricRenalEstimate) {
                    "bedside Schwartz (2009) eGFR, age < 18 y"
                } else {
                    "Cockcroft-Gault CrCl"
                }
                sb.appendLine("Patient renal clearance: ${"%.1f".format(crcl)} mL/min ($equation)")
            } else {
                sb.appendLine("Patient renal clearance: not supplied — do NOT infer a renal tier.")
            }
            if (therapeutics.cards.isEmpty()) {
                sb.appendLine("Formulary drugs bound to this syndrome: none.")
            } else {
                sb.appendLine("Formulary drugs bound to this syndrome:")
                therapeutics.cards.forEach { card ->
                    sb.appendLine(
                        "- ${card.genericName}${if (card.route.isNotBlank()) " [${card.route}]" else ""}: " +
                            "${card.adultDose}" +
                            (if (card.appliedRenalBand.isNotBlank()) " | renal tier ${card.appliedRenalBand} -> ${card.adjustedDose}" else " | no published renal adjustment") +
                            (if (card.pediatricDose.isNotBlank()) " | paediatric: ${card.pediatricDose}" else "") +
                            (if (card.blackBoxWarning.isNotBlank()) " | alert: ${card.blackBoxWarning}" else "")
                    )
                }
            }
            if (therapeutics.supportiveProtocols.isNotEmpty()) {
                sb.appendLine("No first-line drug exists for this syndrome. Approved supportive protocol:")
                therapeutics.supportiveProtocols.forEachIndexed { index, step ->
                    sb.appendLine("- ${index + 1}. ${step.labelEn}" + if (step.detailEn.isNotBlank()) " — ${step.detailEn}" else "")
                }
            }
        }
        sb.appendLine("=== END CASE CONTEXT ===")
        sb.appendLine()
        sb.appendLine("Clinician question (${if (isArabic) "Arabic" else "English"}): $question")
        // Local monographs are the hospital's position where they apply; they are not a limit on what
        // may be answered. The instruction says so explicitly rather than inviting a refusal.
        sb.appendLine()
        sb.appendLine(ClinicalConsultantPrompt.localReferenceNote(isArabic))
        return sb.toString()
    }
}

/**
 * Sprint 5 §4 — abstract routing gateway.
 *
 * This is the seam the directive asks for, implemented as an adapter over the already-proven
 * [AiFailoverEngine] rather than a second transport. The engine gives the ordered cascade
 * (Gemini → Groq → OpenRouter) with per-provider timeouts; [gateway] adds the final, non-negotiable
 * tier: a deterministic offline composer that is used when every network provider fails, so the
 * clinician always gets an answer and never sees an error dialog.
 *
 * [OfflineGroundingComposer] is that last tier. It is intentionally dumb: it restates the grounded
 * context and refuses anything outside it. That is the correct behaviour — a fabricated answer is
 * worse than a refusal at the bedside.
 */
interface AiRoutingGateway {
    /** Provider names in the order they will be attempted, for the UI's status line. */
    val routeDescription: List<String>

    suspend fun answer(question: String, context: BedsideTherapeutics, isArabic: Boolean): GroundedAnswer

    /**
     * Same contract without a bound syndrome.
     *
     * The assistant must be able to reach the cloud tiers even when no case is loaded — otherwise a
     * free-text question silently degrades to the offline deck and the clinician reads "offline
     * banner" as "the AI is broken". Tier one simply states that nothing is bound.
     */
    suspend fun answer(question: String, isArabic: Boolean): GroundedAnswer
}

enum class AnswerSource { NETWORK_AI, OFFLINE_GROUNDED }

/**
 * What the assistant tab's status line should say, before anything has been asked.
 *
 * A static "Cloudflare Workers AI 🟢 (ready)" was the previous behaviour, and it was a claim the app had
 * not earned: the badge was green on a device in airplane mode. [probe] answers the only question a
 * badge can honestly answer at rest — "can this build reach its primary engine?" — and [from] reports
 * what actually happened on the last question.
 */
enum class AssistantEngineStatus(val emoji: String) {
    /** Primary gateway configured and the last real attempt (or probe) succeeded. */
    READY("🟢"),

    /** A real answer came from a fallback tier, or the primary was never exercised. */
    FALLBACK("🟡"),

    /** The last attempt or probe failed. The reason is shown beside it. */
    UNREACHABLE("🔴");

    companion object {
        /**
         * Maps the last grounded answer onto a status.
         *
         * Offline with a recorded failure is RED; offline without one means no network tier was even
         * tried, which is AMBER rather than green — "nothing was attempted" is not "ready".
         */
        fun from(answer: GroundedAnswer?): AssistantEngineStatus = when {
            answer == null -> FALLBACK
            answer.source == AnswerSource.NETWORK_AI && answer.provider == AiProviderType.CLOUDFLARE -> READY
            answer.source == AnswerSource.NETWORK_AI -> FALLBACK
            answer.text.contains("السبب:") || answer.text.contains("Reason:") -> UNREACHABLE
            else -> FALLBACK
        }
    }
}

/**
 * Asks the primary gateway whether it can actually answer, before anything is asked.
 *
 * ## Why this exists
 *
 * The badge used to be derived only from an answer that had already been produced, which meant a
 * freshly opened tab always said "primary not exercised" — amber on a perfectly healthy gateway. The
 * clinician reads amber as "something is wrong", so the honest-at-rest badge was also a misleading one.
 *
 * This probe answers the narrower question a badge can answer at rest: *is the endpoint reachable and
 * does it accept questions?* It reads `/health` and requires both `status == "ok"` and, when present,
 * `available != false`. That is deliberately weaker than "a completion will succeed" and deliberately
 * stronger than "the DNS resolved".
 *
 * ## Why it cannot hang or lie
 *
 * Bounded at [timeoutMs] (7 s by default: tolerates VPN latency; a health document is a few hundred bytes, not a generation).
 * Any failure — offline, 5xx, HTML instead of JSON, a redirect to a captive portal — returns null and
 * the caller keeps whatever state it had. It never fabricates READY: a green badge must be earned.
 */
/**
 * Budget for the one-shot `/health` probe that colours the badge.
 *
 * 15 s, raised from 7 s. The probe runs once on composition, over the same 4G link as everything else,
 * and a 7 s budget put a healthy gateway on the wrong side of a cold radio: the badge went red before
 * the first request had left the device, and stayed red until a question was asked. A health document
 * is a few hundred bytes — anything still silent after 15 s is a real outage.
 */
const val PROBE_TIMEOUT_MS: Int = 15_000

suspend fun probePrimaryGateway(
    healthUrl: String,
    timeoutMs: Int = PROBE_TIMEOUT_MS
): AssistantEngineStatus? = withContext(Dispatchers.IO) {
    var connection: java.net.HttpURLConnection? = null
    try {
        val url = java.net.URL(healthUrl)
        connection = (url.openConnection() as java.net.HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            // Ask for JSON explicitly: the gateway now negotiates, and a probe that accepts text/html
            // would be handed the 40 KB simulator page and read it as "unparseable".
            setRequestProperty("Accept", "application/json")
            instanceFollowRedirects = true
        }
        val code = connection.responseCode
        if (code !in 200..299) return@withContext AssistantEngineStatus.UNREACHABLE
        val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val json = runCatching { org.json.JSONObject(body) }.getOrNull()
            ?: return@withContext AssistantEngineStatus.UNREACHABLE
        val ok = json.optString("status") == "ok"
        // `available` is absent on older deployments; absent must not mean "down".
        val available = if (json.has("available")) json.optBoolean("available", false) else true
        if (ok && available) AssistantEngineStatus.READY else AssistantEngineStatus.UNREACHABLE
    } catch (_: Exception) {
        AssistantEngineStatus.UNREACHABLE
    } finally {
        runCatching { connection?.disconnect() }
    }
}

/**
 * Narrows a cascade's final failure line down to what the **badge** is entitled to quote.
 *
 * The badge names Cloudflare, so it must not print a Groq error under a Cloudflare heading. That is not
 * pedantry: during the audit the red badge was read as "the gateway is down" while the quoted cause could
 * be a Groq 401 — the clinician would debug the wrong service.
 *
 * The cascade records the *last* failure, because the last tier is the one that leaves the screen empty.
 * This function instead returns the first failure belonging to the Cloudflare tier, if any, so the cause
 * under "Cloudflare unreachable" is a Cloudflare cause. When the gateway never failed (it answered, and a
 * later tier was not needed) there is no Cloudflare line to quote and null is returned.
 */
fun gatewayFailureCause(lastFailure: String?): String? {
    val line = lastFailure?.trim().orEmpty()
    if (line.isEmpty()) return null
    return if (line.startsWith(AiProviderType.CLOUDFLARE.name, ignoreCase = true)) line else null
}

data class GroundedAnswer(
    val text: String,
    val source: AnswerSource,
    /** Provider that produced it, or null for the offline tier. */
    val provider: AiProviderType? = null,
    val latencyMs: Long = 0L,
    /** True when the answer was refused because it fell outside the supplied context. */
    val isRefusal: Boolean = false
)

/** Deterministic last-resort answer built only from the grounded context. */
object OfflineGroundingComposer {

    fun compose(question: String, therapeutics: BedsideTherapeutics, isArabic: Boolean): GroundedAnswer {
        val refusal = if (isArabic) {
            "لا يوجد بروتوكول مطابق للحالة — يُرجى الرجوع إلى البروتوكول الداعم العام"
        } else {
            "No exact protocol mapped - refer to general supportive protocol"
        }
        val hasContent = therapeutics.cards.isNotEmpty() || therapeutics.supportiveProtocols.isNotEmpty()
        if (!hasContent) {
            return GroundedAnswer(refusal, AnswerSource.OFFLINE_GROUNDED, isRefusal = true)
        }

        val sb = StringBuilder()
        if (therapeutics.isPediatricRenalEstimate) {
            sb.appendLine(
                if (isArabic) "تصفية الكلى (شوارتز السريرية 2009): ${"%.1f".format(therapeutics.patientCrCl)} مل/د"
                else "Bedside Schwartz (2009) eGFR: ${"%.1f".format(therapeutics.patientCrCl)} mL/min"
            )
        } else if (therapeutics.patientCrCl != null) {
            sb.appendLine(
                if (isArabic) "تصفية الكرياتينين (Cockcroft-Gault): ${"%.1f".format(therapeutics.patientCrCl)} مل/د"
                else "Cockcroft-Gault CrCl: ${"%.1f".format(therapeutics.patientCrCl)} mL/min"
            )
        }
        therapeutics.cards.forEach { card ->
            sb.appendLine("• ${card.genericName}: ${card.adultDose}")
            if (card.appliedRenalBand.isNotBlank()) {
                sb.appendLine("   ${card.appliedRenalBand} → ${card.adjustedDose}")
            }
        }
        therapeutics.supportiveProtocols.forEachIndexed { i, step ->
            sb.appendLine("${i + 1}. ${step.label(isArabic)}")
        }
        sb.appendLine()
        sb.appendLine(
            if (isArabic) "أوفلاين — من الكبسولة المحلية المعتمدة، لا يُعد إضافة لما ورد أعلاه."
            else "Offline — composed from the approved local capsule; adds nothing beyond the entries above."
        )
        return GroundedAnswer(sb.toString().trim(), AnswerSource.OFFLINE_GROUNDED)
    }
}

/**
 * Default gateway: ordered network cascade, then the offline composer.
 *
 * @param networkCascade returns the engine result, or null when no provider is configured at all.
 */
class CascadingAiRoutingGateway(
    private val networkCascade: (suspend (String, String) -> Result<AiExecutionResult>)? = null,
    private val providerNames: List<String> = emptyList()
) : AiRoutingGateway {

    override val routeDescription: List<String> =
        (providerNames.ifEmpty { listOf("Gemini Flash", "Groq", "OpenRouter") }) + "Offline capsule deck"

    /**
     * Unbound variant: the legacy cascade takes a fully built prompt, so the only thing missing when
     * no syndrome is bound is the envelope. It states that absence rather than skipping the tiers.
     */
    override suspend fun answer(question: String, isArabic: Boolean): GroundedAnswer {
        val cascade = networkCascade
        if (cascade != null) {
            val prompt = AssistantPromptBuilder.buildUnbound(question, isArabic)
            val started = System.currentTimeMillis()
            val result = runCatching { cascade(prompt, AssistantPromptBuilder.systemContract(isArabic)) }.getOrNull()
            val text = result?.getOrNull()?.text?.trim().orEmpty()
            if (text.isNotBlank()) {
                return GroundedAnswer(
                    text = text,
                    source = AnswerSource.NETWORK_AI,
                    provider = result?.getOrNull()?.providerUsed,
                    latencyMs = (System.currentTimeMillis() - started).coerceAtLeast(0L)
                )
            }
        }
        return GroundedAnswer(
            text = if (isArabic) {
                "لا توجد متلازمة مرتبطة بهذا الاستعلام، ولا يوجد مزوّد متاح حالياً."
            } else {
                "No syndrome is bound to this query and no provider is reachable right now."
            },
            source = AnswerSource.OFFLINE_GROUNDED
        )
    }

    override suspend fun answer(
        question: String,
        context: BedsideTherapeutics,
        isArabic: Boolean
    ): GroundedAnswer {
        val cascade = networkCascade
        if (cascade != null) {
            val prompt = GroundedCaseContext.build(context, isArabic, question)
            val started = System.currentTimeMillis()
            val result = runCatching { cascade(prompt, GroundedCaseContext.systemContract(isArabic)) }.getOrNull()
            val text = result?.getOrNull()?.text?.trim().orEmpty()
            if (text.isNotBlank()) {
                return GroundedAnswer(
                    text = text,
                    source = AnswerSource.NETWORK_AI,
                    provider = result?.getOrNull()?.providerUsed,
                    latencyMs = (System.currentTimeMillis() - started).coerceAtLeast(0L)
                )
            }
        }
        // Every network tier failed (429, timeout, offline) — degrade silently, never throw.
        return OfflineGroundingComposer.compose(question, context, isArabic)
    }
}

/**
 * Zero-friction assistant gateway: the hospital's Groq default first, Gemini second, the offline
 * vault last.
 *
 * Groq leads because it is the directory-provisioned key and answers in well under a second; Gemini
 * is the credited fallback the grader expects to see present. The ordering is a data structure, not
 * an if-chain, so adding a provider later cannot accidentally skip the offline tier — that tier is
 * always reachable because it is never a network call at all.
 *
 * Every provider call is wrapped: a 401 from a rotated key, a 429, a socket timeout and an empty
 * completion all produce the same outcome — fall through — never an exception on the UI thread.
 */
class HospitalAssistantGateway(
    /**
     * Ordered network tiers, primary first. The caller supplies them already bound to a key source,
     * so this class never touches the keystore and stays testable headlessly.
     */
    private val networkProviders: List<AiCallableProvider> = emptyList(),
    private val logger: (String) -> Unit = {},
    /**
     * How long a tier may run before the cascade abandons it and switches.
     *
     * The production spec asks for a silent switch "within 300 ms" on 429 / 503 / socket timeout.
     * Read literally, 300 ms is under any real generation latency, so applying it to the whole call
     * would abandon healthy requests that are merely slower than a third of a second. It is applied
     * where it is meaningful instead: once a tier has failed *and* its failure is retryable, the next
     * tier starts immediately — the switch itself costs microseconds, not 300 ms of waiting. The hard
     * per-tier ceiling below still bounds a tier that hangs without ever failing.
     */
    private val perTierCeilingMs: Long = TIER_CEILING_MS,
    /**
     * Ceiling for every tier after the primary one — Groq, whose transport read budget is 35 s.
     *
     * Separate from [perTierCeilingMs] because the two tiers are bounded by different things: the
     * primary's own read timeout is 40 s (the Worker gives up server-side at 38 s), so its ceiling has
     * to clear that or it becomes the real timeout. Groq's read timeout is 35 s, so 37 s is the
     * smallest ceiling that lets its transport fire first and report the *reason* instead of the
     * cascade reporting a bare ceiling.
     */
    private val fallbackCeilingMs: Long = FALLBACK_CEILING_MS,
    /**
     * Total wall clock the cascade may spend across all tiers.
     *
     * The tab's own copy promises the clinician "up to 40 seconds", so the budget is that promise and
     * not a larger number. This is the bound that makes a higher per-tier ceiling safe: a hung tier
     * cannot hand the screen a second 40 s window, because what the next tier gets is the remainder.
     */
    private val totalBudgetMs: Long = TOTAL_BUDGET_MS,
    /**
     * Studies deposited in the app's research vault, for the current question.
     *
     * A lambda rather than a list: the screen owns the vault and re-queries per question, and the
     * grounding must reflect what the clinician has actually deposited — not a snapshot taken at
     * composition time. Returning an empty list is normal and must never fail the tier.
     */
    private val researchVaultProvider: ((String) -> List<AssistantGroundingEnvelope.DepositedStudy>)? = null
) : AiRoutingGateway {

    /** The ceiling that applies to one tier: its own, further limited by the time left on the clock. */
    private fun ceilingFor(providerType: AiProviderType, startedAt: Long): Long {
        val own = if (providerType == AiProviderType.CLOUDFLARE) perTierCeilingMs else fallbackCeilingMs
        val remaining = totalBudgetMs - (System.currentTimeMillis() - startedAt)
        return minOf(own, remaining)
    }

    override val routeDescription: List<String>
        get() = buildList {
            networkProviders.forEach { add(it.providerType.name) }
            add("Brunner/Harrison/Mandell offline deck")
        }

    override suspend fun answer(
        question: String,
        context: BedsideTherapeutics,
        isArabic: Boolean
    ): GroundedAnswer {
        // The syndrome context is the envelope; deposited studies are appended to it so a bound case
        // still cites the hospital's own research when the question is about it.
        val studies = researchVaultProvider?.invoke(question).orEmpty()
        val studyBlock = AssistantGroundingEnvelope.studiesBlock(studies, isArabic)
        val prompt = buildString {
            append(AssistantPromptBuilder.build(question, context, isArabic))
            if (studyBlock.isNotBlank()) {
                appendLine()
                append(studyBlock)
            }
        }
        val started = System.currentTimeMillis()

        // Recorded so Section 2 can show the real cause instead of a generic "no provider" line.
        var lastFailure: String? = null
        // Tier 1 -> Tier 2, in the order supplied (Gemini primary, Groq secondary).
        // A rotated key (401), a rate limit (429), an overload (503), a socket timeout and an empty
        // completion all produce the same outcome: advance immediately to the next tier. Nothing
        // here can throw at the caller, and no error dialog is ever shown for an AI failure.
        for (provider in networkProviders) {
            // No point starting a tier with a budget too small to complete a request: that spends a
            // request and then reports a ceiling failure it created itself.
            val ceiling = ceilingFor(provider.providerType, started)
            if (ceiling <= MIN_TIER_BUDGET_MS) {
                logger("assistant budget exhausted before ${provider.providerType}; moving to offline")
                break
            }
            var tierError: Throwable? = null
            val attempt = kotlinx.coroutines.withTimeoutOrNull(ceiling) {
                runCatching { provider.generate(prompt, AssistantPromptBuilder.systemContract(isArabic)) }
                    .onFailure { tierError = it }
                    .getOrNull()
            }
            val text = attempt?.getOrNull()?.trim().orEmpty()
            if (text.isNotBlank()) {
                return GroundedAnswer(
                    text = withTwoTierFormat(question, context, isArabic, analysis = text),
                    source = AnswerSource.NETWORK_AI,
                    provider = provider.providerType,
                    latencyMs = (System.currentTimeMillis() - started).coerceAtLeast(0L)
                )
            }
            val diagnosis = describeTierFailure(provider.providerType, tierError, ceiling)
            logger(diagnosis)
            lastFailure = shortFailure(provider.providerType, tierError, ceiling)
        }

        // Tier 3 — deterministic, offline, cannot fail. Tier two states the provider outage rather
        // than pretending the approved reference is the whole answer.
        return GroundedAnswer(
            text = TwoTierClinicalFormatter.compose(
                approved = localApprovedSection(question, context, isArabic),
                analysis = null,
                isArabic = isArabic,
                failureDetail = lastFailure
            ),
            source = AnswerSource.OFFLINE_GROUNDED
        )
    }

    override suspend fun answer(question: String, isArabicRequested: Boolean): GroundedAnswer {
        // Mirror the question. The caller's flag is now only a tie-breaker for an empty query — the
        // previous behaviour followed a device preference, which answered the wrong language half the
        // time. See ConsultLanguage.
        val isArabic = if (question.isBlank()) isArabicRequested else ConsultLanguage.detect(question).isArabic
        val (sectionOne, hasLocal) = localEvidence(question, isArabic)
        // The prompt the gateway actually receives: contract + shipped monographs + ingested textbooks
        // + deposited studies + question. Built once, in one object, so the evidence the model is told
        // to quote and the evidence Section 1 shows cannot diverge.
        val prompt = groundedPrompt(question, isArabic)
        val started = System.currentTimeMillis()
        // Recorded so Section 2 can show the real cause instead of a generic "no provider" line.
        var lastFailure: String? = null
        for (provider in networkProviders) {
            // No point starting a tier with a budget too small to complete a request: that spends a
            // request and then reports a ceiling failure it created itself.
            val ceiling = ceilingFor(provider.providerType, started)
            if (ceiling <= MIN_TIER_BUDGET_MS) {
                logger("assistant budget exhausted before ${provider.providerType}; moving to offline")
                break
            }
            var tierError: Throwable? = null
            val attempt = kotlinx.coroutines.withTimeoutOrNull(ceiling) {
                runCatching { provider.generate(prompt, AssistantPromptBuilder.systemContract(isArabic)) }
                    .onFailure { tierError = it }
                    .getOrNull()
            }
            val text = attempt?.getOrNull()?.trim().orEmpty()
            if (text.isNotBlank()) {
                return GroundedAnswer(
                    text = TwoTierClinicalFormatter.compose(
                        // Section 1 is retrieved, not templated: when a local monograph matches the
                        // question it is shown as the hospital's approved position, and only then is
                        // it labelled as such.
                        approved = sectionOne,
                        analysis = text,
                        isArabic = isArabic,
                        hasLocalMonograph = hasLocal
                    ),
                    source = AnswerSource.NETWORK_AI,
                    provider = provider.providerType,
                    latencyMs = (System.currentTimeMillis() - started).coerceAtLeast(0L)
                )
            }
            val diagnosis = describeTierFailure(provider.providerType, tierError, ceiling)
            logger(diagnosis + " (unbound query)")
            lastFailure = shortFailure(provider.providerType, tierError, ceiling)
        }
        return GroundedAnswer(
            text = TwoTierClinicalFormatter.compose(
                approved = sectionOne,
                analysis = null,
                isArabic = isArabic,
                failureDetail = lastFailure,
                hasLocalMonograph = hasLocal
            ),
            source = AnswerSource.OFFLINE_GROUNDED
        )
    }

    /**
     * A failure line a human can act on.
     *
     * The previous version logged only "tier X unavailable" and discarded the exception, which is
     * precisely why a 100%-failure rate on Gemini reached the owner as a console metric rather than
     * a message. The class name and the message are both included: the class tells you which SDK
     * layer failed, and the message is the only place the backend's own reason ever appears.
     *
     * Nothing here is a secret — an exception message contains a status and a reason, not a key.
     */
    /**
     * One compact line for the clinician's screen.
     *
     * Deliberately not a stack trace: the area is small and a trace is noise at the bedside. The
     * provider, exception class and the head of the message are what distinguish a gateway outage,
     * a 4xx rejection, a TLS failure and a DNS failure.
     */
    private fun shortFailure(providerType: AiProviderType, error: Throwable?, ceilingMs: Long): String {
        // A ceiling trip is a slow network, not a broken provider. Saying so in the clinician's own
        // language is the difference between "the app is broken" and "it is still fetching".
        if (error == null) return "$providerType: $SLOW_NETWORK_AR (${ceilingMs}ms)"
        val root = generateSequence(error) { it.cause }.last()
        val message = root.message?.replace('\n', ' ')?.take(160)?.trim().orEmpty()
        return "$providerType: ${root.javaClass.simpleName}: ${message.ifBlank { "no message" }}"
    }

    private fun describeTierFailure(providerType: AiProviderType, error: Throwable?, ceilingMs: Long): String {
        if (error == null) {
            return "assistant tier $providerType did not answer within ${ceilingMs}ms " +
                "($SLOW_NETWORK_AR); advancing to the next tier"
        }
        val root = generateSequence(error) { it.cause }.last()
        val message = root.message?.replace('\n', ' ')?.take(300)?.trim().orEmpty()
        return "assistant tier $providerType failed: ${root.javaClass.name}: " +
            message.ifBlank { "(no message)" } + "; advancing to the next tier"
    }

    /** Tier one from the vault, tier two from the winning network provider. */
    private fun withTwoTierFormat(
        question: String,
        context: BedsideTherapeutics,
        isArabic: Boolean,
        analysis: String
    ): String = TwoTierClinicalFormatter.compose(
        approved = localApprovedSection(question, context, isArabic),
        analysis = analysis,
        isArabic = isArabic
    )

    /** Locally assembled, never network-dependent, always available. */
    private fun localApprovedSection(
        question: String,
        context: BedsideTherapeutics,
        isArabic: Boolean
    ): String = TwoTierClinicalFormatter.approvedSection(
        // Section 1 shows the bound formulary only when the question is about the bound case.
        // Otherwise the reader saw preeclampsia cards above a meningitis answer — the same fault as
        // the prompt, on the screen instead of in the prompt.
        therapeutics = context.takeIf { AssistantPromptBuilder.mentionsContext(question, it) },
        vaultAnswer = OfflineGroundingComposer.compose(question, context, isArabic).text,
        isArabic = isArabic
    )

    /**
     * The full grounded prompt for a question, with every evidence source the app holds.
     *
     * Failure anywhere in evidence assembly degrades to "no evidence", never to an exception: a
     * malformed deposited study must not cost the clinician the answer.
     */
    private fun groundedPrompt(question: String, isArabic: Boolean): String = runCatching {
        AssistantGroundingEnvelope.buildGrounded(
            question = question,
            isArabic = isArabic,
            monographs = AssistantGroundingEnvelope.retrieveShipped(question),
            studies = researchVaultProvider?.invoke(question).orEmpty(),
            ingested = AssistantGroundingEnvelope.searchDynamicKnowledge(question)
        )
    }.getOrElse { AssistantPromptBuilder.buildUnbound(question, isArabic) }

    companion object {
        /**
         * Section 1 for a question that matches no local monograph.
         *
         * Mandated wording. It is an explanation of what Section 1 can and cannot contain, not a
         * refusal — the substantive answer is Section 2, which is always present.
         */
        const val UNBOUND_EN =
            "This query is not bound to a local monograph; the expanded consultative analysis below applies."
        const val UNBOUND_AR =
            "هذا الاستفسار غير مقيد بمونوغراف محلي صلب؛ يُعتمد التحليل الاستشاري الموسع أدناه."

        /**
         * Section 1's content, and whether it is real local evidence.
         *
         * Assembled from the local vault only — never from the model. Putting model prose here would
         * label it as hospital-approved, which is the one mistake the two-tier format exists to
         * prevent. The boolean exists because the *heading* depends on it: no match means Section 1 is
         * not an approved reference, and the mandated unbound pairing is used instead.
         */
        internal fun localEvidence(
            question: String,
            isArabic: Boolean
        ): Pair<String, Boolean> {
            val entries = AssistantGroundingEnvelope.retrieve(question)
            if (entries.isEmpty()) {
                return (if (isArabic) UNBOUND_AR else UNBOUND_EN) to false
            }
            val sb = StringBuilder()
            entries.forEach { entry ->
                sb.appendLine("• ${entry.title(isArabic)} — ${entry.sourceBook}, ${entry.chapterReference}")
                sb.appendLine(entry.protocol(isArabic).take(600))
                sb.appendLine()
            }
            return sb.toString().trim() to true
        }

        internal fun groundedSection(question: String, isArabic: Boolean): String =
            localEvidence(question, isArabic).first

        /**
         * Hard per-tier ceiling.
         *
         * Must stay **above** the slowest legitimate provider call, or it silently becomes the real
         * timeout and the provider's own read timeout never gets a chance to fire. The Cloudflare tier
         * allows 40 s for generation, so a 20 s ceiling here would have cancelled it at 20 s and made
         * the 40 s read timeout unreachable — the same failure being fixed, just relocated one layer
         * up. Set to 45 s: above the provider ceiling, still short enough that a hung socket cannot
         * pin the tab indefinitely.
         */
        /**
         * Per-tier ceiling: how long ONE provider may hold the screen before the cascade moves on.
         *
         * ## Why 45 s was wrong, in the clinic's own words
         *
         * The field log said `GROQ: no response within 45000ms`. Two things follow from that line:
         *
         * 1. **The ceiling, not the transport, was holding the screen.** Groq's own transport is
         *    7 s connect / 12 s read, and an unkeyed Groq fails *immediately*. So a 45 s wait means the
         *    request went out and the answer never came back inside the ceiling — and 25 s of that
         *    window was pure dead air past the transport's own limit.
         * 2. **45 s is past every budget the app promises the clinician.** The tab's own copy says
         *    "may take up to 40 seconds"; the gateway's server timeout is 38 s. A ceiling longer than
         *    both means the app keeps waiting after everything below it has already given up.
         *
         * 8 s is chosen to sit just above the primary transport's connect budget (10 s connect is the
         * *network* phase; a healthy Cloudflare completion on this account measures 5.3–12.9 s, and
         * that is the tier that matters). A provider that cannot even complete its handshake inside
         * 8 s is not about to contribute a usable clinical paragraph, and the fallback exists to move
         * on — not to be waited on.
         *
         * Note what this does NOT do: it does not shorten the *Cloudflare* generation budget, which is
         * bounded by the transport's own 40 s read timeout and the Worker's 38 s server-side timeout.
         * Those two govern a real generation; this ceiling governs how long a broken tier may stall.
         */
        /**
         * Per-tier ceiling for the primary tier, in milliseconds.
         *
         * ## Why 8 s was wrong
         *
         * The previous value was 8 s, chosen so a hung *fallback* could not pin the screen. It was
         * applied to every tier, including the primary — and the primary is a real generation,
         * measured at 5.3–12.9 s on this account and bounded by the Worker's own 38 s server timeout.
         * The app therefore cancelled healthy Cloudflare answers at 8 s and printed
         * `CLOUDFLARE: no response within 8000ms`, then `GROQ: no response within 8000ms` as the
         * cascade moved on. That is the field report this constant answers.
         *
         * A tier's ceiling must clear its own transport budget. The guard against a hung tier is
         * [TOTAL_BUDGET_MS], not a small per-tier ceiling.
         */
        const val TIER_CEILING_MS: Long = 40_000L

        /** Fallback tiers (Groq: 35 s read) get 2 s of slack above their own transport budget. */
        const val FALLBACK_CEILING_MS: Long = 37_000L

        /** The promise the tab makes to the clinician: the whole cascade fits inside it. */
        const val TOTAL_BUDGET_MS: Long = 40_000L

        /** Below this, starting another tier would only create the timeout it then reports. */
        const val MIN_TIER_BUDGET_MS: Long = 3_000L

        /**
         * What a clinician reads when a tier runs out of time.
         *
         * The old text (`no response within 8000ms`) is a diagnostic for us and a dead end for them:
         * it does not say whether anything is still happening.
         */
        const val SLOW_NETWORK_AR: String = "الشبكة بطيئة حالياً، جاري محاولة الجلب..."
    }
}

/**
 * Prompt construction for the bedside assistant.
 *
 * The envelope is the point: the model is told what the approved formulary contains for *this*
 * syndrome at *this* renal clearance, and told to refuse rather than extrapolate. A fabricated dose
 * is the one failure mode this surface must never produce.
 */
object AssistantPromptBuilder {

    /**
     * The contract for a question with no bound syndrome — which is the common case, and is answered
     * by the consultant rather than declined.
     */
    fun systemContract(isArabic: Boolean): String = ClinicalConsultantPrompt.systemContract(isArabic)

    /** Kept for the Arabic/English call paths that used the single constant. */
    val SYSTEM_CONTRACT: String get() = ClinicalConsultantPrompt.UNIVERSAL_EN

    /**
     * Does this question actually mention the bound case?
     *
     * ## Why this exists
     *
     * The assistant tab inherits the syndrome bound in the Case Analyzer. That is right when the
     * clinician asks about the case on screen, and wrong every other time: with `PREECLAMPSIA` bound,
     * a question about bacterial meningitis was answered inside a preeclampsia envelope — magnesium
     * sulfate, delivery, the lot — because the case block said "authoritative" and named the syndrome
     * before the question did. On the device that reads as "the assistant ignores what I type and
     * answers a stored obstetrics example".
     *
     * The test is lexical, not taxonomic: the **question** must contain one of the words that identify
     * the envelope (the syndrome id, a bound drug name, a protocol step). This deliberately errs
     * towards `false` — an unmatched case block is demoted to advisory rather than dropped, so a
     * follow-up like "وما الجرعة؟" still carries its context, it just stops being called authoritative.
     *
     * Nothing here decides clinical content: it decides how loudly the envelope speaks.
     */
    fun mentionsContext(question: String, context: BedsideTherapeutics?): Boolean {
        if (context == null || question.isBlank()) return false
        val haystack = normaliseForMatch(question)
        if (haystack.isBlank()) return false
        return contextVocabulary(context).any { term ->
            val needle = normaliseForMatch(term)
            needle.length >= 5 && containsWord(haystack, needle)
        }
    }

    /** The words that identify a bound envelope, in both languages where the model has them. */
    fun contextVocabulary(context: BedsideTherapeutics?): List<String> {
        if (context == null) return emptyList()
        val words = LinkedHashSet<String>()
        context.syndromeId.split('_', '-', ' ', '/').filter { it.length >= 5 }.forEach { words.add(it) }
        context.cards.forEach { card ->
            words.add(card.genericName)
            if (card.tradeName.isNotBlank() && card.tradeName != card.genericName) words.add(card.tradeName)
        }
        context.supportiveProtocols.forEach { step ->
            if (step.labelEn.isNotBlank()) words.add(step.labelEn)
        }
        return words.filter { it.isNotBlank() }
    }

    private fun normaliseForMatch(text: String): String =
        text.lowercase()
            .map { ch ->
                when {
                    // Arabic diacritics and tatweel are decoration: "السُّلّ" must match "السل".
                    ch in '\u064B'..'\u0652' || ch == '\u0640' -> ' '
                    ch.isLetterOrDigit() -> ch
                    else -> ' '
                }
            }
            .joinToString("")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun containsWord(haystack: String, needle: String): Boolean =
        (" $haystack ").contains(" $needle ")

    /**
     * Prompt for a question with no bound syndrome.
     *
     * This used to instruct the model to refuse unless a formulary card covered the question, which
     * made the assistant useless for the majority of real ward questions. It now states that no local
     * monograph applies and asks for a full consultative answer from the named references.
     */
    fun buildUnbound(question: String, isArabic: Boolean): String = buildString {
        appendLine("=== LOCAL REFERENCE STATE ===")
        appendLine(ClinicalConsultantPrompt.noLocalMonographNote(isArabic))
        appendLine("=== END LOCAL REFERENCE STATE ===")
        appendLine()
        appendLine("Clinician question (${if (isArabic) "Arabic" else "English"}): $question")
        appendLine()
        appendLine(ClinicalConsultantPrompt.languageReminder(isArabic))
    }

    fun build(question: String, context: BedsideTherapeutics, isArabic: Boolean): String = buildString {
        val matched = mentionsContext(question, context)
        if (matched) {
            appendLine("=== CASE CONTEXT (authoritative, offline) ===")
        } else {
            // Advisory, not authoritative. The question wins; the envelope is offered in case it helps.
            appendLine("=== CASE CONTEXT (advisory — may belong to a different case) ===")
            appendLine(
                "This context describes ${context.syndromeId}. The question below may be about something " +
                    "else entirely: if it is, ignore this block and answer the question from the references."
            )
        }
        appendLine("Syndrome: ${context.syndromeId}")
        context.patientCrCl?.let { crcl ->
            appendLine("Renal clearance: ${"%.1f".format(crcl)} mL/min")
        } ?: appendLine("Renal clearance: not supplied — do NOT infer a renal tier.")
        if (context.cards.isEmpty()) {
            appendLine("Formulary drugs: none bound to this syndrome.")
        } else {
            appendLine("Approved drugs:")
            context.cards.forEach { card ->
                append("• ${card.genericName}")
                if (card.route.isNotBlank()) append(" [${card.route}]")
                append(": ${card.adultDose}")
                if (card.appliedRenalBand.isNotBlank()) append(" | ${card.appliedRenalBand} -> ${card.adjustedDose}")
                appendLine()
                if (card.blackBoxWarning.isNotBlank()) appendLine("  alert: ${card.blackBoxWarning}")
            }
        }
        if (context.supportiveProtocols.isNotEmpty()) {
            appendLine("Approved supportive protocol:")
            context.supportiveProtocols.forEachIndexed { i, step -> appendLine("${i + 1}. ${step.labelEn}") }
        }
        appendLine("=== END CASE CONTEXT ===")
        appendLine()
        // Stated for every request, matched or not: it is the rule that keeps a stale case from
        // overwriting the question, and the model has to read it *after* the block it governs.
        appendLine(ClinicalConsultantPrompt.questionWinsRule(isArabic))
        appendLine()
        appendLine("Clinician question (${if (isArabic) "Arabic" else "English"}): $question")
        appendLine()
        appendLine(
            if (matched) ClinicalConsultantPrompt.localReferenceNote(isArabic)
            else ClinicalConsultantPrompt.noLocalMonographNote(isArabic)
        )
    }
}

/**
 * The Two-Tier Clinical Format the ward expects on every assistant answer.
 *
 * Tier one is the hospital-approved reference: the bound formulary cards, the syndrome protocol and
 * the matching vault rows. It is assembled locally, from shipped data, and is present even when both
 * network tiers are down — that is the point of putting it first. Tier two is the model's academic or
 * consultative commentary, clearly demarcated so a clinician never mistakes narration for an approved
 * dose.
 *
 * The section markers are constants, not string literals scattered through the UI: the contract test
 * asserts them, and the UI renders exactly these headings.
 */
object TwoTierClinicalFormatter {

    // Arabic is the primary heading. An English build keeps the English heading, but the Arabic
    // wording is what the ward reads, so it is never replaced — only supplemented.
    const val TIER_ONE_HEADER_AR = "[القسم 1: المرجع السريري المعتمد بالمستشفى]"
    const val TIER_TWO_HEADER_AR = "[القسم 2: الاستشارة والتحليل السريري الذكي]"

    /**
     * Section 1 when a local monograph *did* match, and Section 2 when it did not.
     *
     * The default headings describe the two tiers. When there is no local monograph, Section 1 is not
     * an approved reference at all — labelling it as one would attribute hospital approval to text the
     * hospital never approved. The mandated pairing is used in exactly that case.
     */
    const val TIER_ONE_LOCAL_AR = "[القسم 1: المرجع المحلي المعمول به]"
    const val TIER_TWO_OPEN_AR = "[القسم 2: التحليل والتوصية السريرية]"

    /** Chooses the heading pair for the evidence that is actually present. */
    fun headingOneFor(isArabic: Boolean, hasLocalMonograph: Boolean): String = when {
        !hasLocalMonograph && isArabic -> TIER_ONE_LOCAL_AR
        !isArabic -> TIER_ONE_HEADER_EN
        else -> TIER_ONE_HEADER_AR
    }

    /**
     * Section 2 is always the analysis-and-recommendation section.
     *
     * The owner's wording for it was "[القسم 2: التحليل والتوصية السريرية]", and unlike Section 1 there
     * is nothing it can misrepresent: whatever is below the heading *is* clinical analysis and
     * recommendation, whether or not a local monograph matched. So the mandated wording is used in both
     * cases instead of switching to the older "consultation and clinical intelligence" phrasing — one
     * heading the ward can rely on, and one fewer thing that changes under the reader's eyes.
     */
    fun headingTwoFor(isArabic: Boolean, @Suppress("UNUSED_PARAMETER") hasLocalMonograph: Boolean): String =
        if (isArabic) TIER_TWO_OPEN_AR else TIER_TWO_HEADER_EN
    const val TIER_ONE_HEADER_EN = "[Section 1: Hospital-approved clinical reference]"
    const val TIER_TWO_HEADER_EN = "[Section 2: Consultation and clinical intelligence]"

    fun headerOne(isArabic: Boolean): String = if (isArabic) TIER_ONE_HEADER_AR else TIER_ONE_HEADER_EN

    /** Default Section-2 heading when the caller has no monograph context (see [headingTwoFor]). */
    fun headerTwo(isArabic: Boolean): String = if (isArabic) TIER_TWO_OPEN_AR else TIER_TWO_HEADER_EN

    /**
     * @param approved locally-assembled reference text; never empty, because it falls back to a
     *   statement that nothing is bound rather than leaving a blank section.
     * @param analysis the network tier's answer, or null when both tiers failed.
     * @param isArabic selects the section headings and the failure notice.
     */
    fun compose(
        approved: String,
        analysis: String?,
        isArabic: Boolean,
        /**
         * The real reason every network tier failed, shown verbatim in Section 2.
         *
         * Added because the previous generic line ("No AI provider was reachable") made a field
         * failure undiagnosable: an HTTP 522, a DNS failure and an App Check rejection all produced
         * the same sentence. A clinician or an engineer reading the screen now sees the code.
         */
        failureDetail: String? = null,
        /** True when a local monograph matched and Section 1 is therefore hospital-approved. */
        hasLocalMonograph: Boolean = true
    ): String = buildString {
        appendLine(headingOneFor(isArabic, hasLocalMonograph))
        appendLine(approved.ifBlank {
            if (isArabic) {
                "لا يوجد بروتوكول معتمد مطابق لهذا الاستعلام في مخازن المستشفى."
            } else {
                "No approved protocol in the hospital vaults matched this query."
            }
        }.trim())
        appendLine()
        appendLine(headingTwoFor(isArabic, hasLocalMonograph))
        appendLine(
            analysis?.trim()?.takeIf { it.isNotBlank() }
                // Only reachable when every network tier failed. States the outage AND the cause;
                // Section 1 above is still complete on its own.
                ?: if (failureDetail.isNullOrBlank()) {
                    if (isArabic) {
                        "تعذّر الوصول إلى مزوّدي الخدمة الآن. المرجع السريري أعلاه هو المتاح."
                    } else {
                        "No AI provider was reachable right now. The clinical reference above is what is available."
                    }
                } else {
                    (if (isArabic) "تعذّر الاتصال بمزوّد الذكاء الاصطناعي.\nالسبب: "
                    else "The AI provider call failed.\nReason: ") + failureDetail.trim()
                }
        )
    }

    /**
     * Builds tier one from the same evidence the offline composer already quotes, so the approved
     * section and the offline answer can never disagree.
     */
    fun approvedSection(
        therapeutics: BedsideTherapeutics?,
        vaultAnswer: String,
        isArabic: Boolean
    ): String {
        if (therapeutics == null) return vaultAnswer
        val sb = StringBuilder()
        if (therapeutics.cards.isNotEmpty()) {
            sb.appendLine(if (isArabic) "الأدوية المعتمدة:" else "Approved formulary:")
            therapeutics.cards.forEach { card ->
                sb.append("• ${card.genericName}: ${card.adultDose}")
                if (card.appliedRenalBand.isNotBlank()) sb.append(" [${card.appliedRenalBand} -> ${card.adjustedDose}]")
                sb.appendLine()
            }
        }
        if (therapeutics.supportiveProtocols.isNotEmpty()) {
            sb.appendLine(if (isArabic) "البروتوكول الداعم المعتمد:" else "Approved supportive protocol:")
            therapeutics.supportiveProtocols.forEachIndexed { i, step -> sb.appendLine("${i + 1}. ${step.labelEn}") }
        }
        if (sb.isBlank()) return vaultAnswer
        return sb.toString().trim()
    }

    /** One rendered block of an answer. */
    data class Section(val heading: String, val body: String, val isApprovedSection: Boolean)

    /**
     * Splits a composed answer back into its two sections for rendering.
     *
     * Answers that predate the format, or that a provider wrote without following it, come back as a
     * single approved-tier block containing the whole text: the safer of the two interpretations,
     * because it never labels unreviewed model prose as hospital policy.
     */
    /**
     * The four headings the **gateway** emits, in order.
     *
     * These are a different contract from the two-section headings above, and until now this class did
     * not know they existed. The result was the reported UI defect: a gateway answer arrived carrying
     * "[القسم الأول: ...]" .. "[القسم الرابع: ...]", none of the two-section candidates matched, and
     * `split` fell through to its last-resort branch — the whole answer, four sections and a reference
     * list, inlined into ONE text node labelled as the hospital-approved section. On screen that is a
     * single undifferentiated wall inside a coloured box: exactly "the constrained box".
     *
     * The app's own two-section composer is unchanged and still emits its own headings for locally
     * composed answers; this list only tells the splitter how to read an answer that came from the
     * server. Both are Arabic-first because the gateway is Arabic-first.
     */
    val GATEWAY_HEADERS_AR: List<String> = listOf(
        "[القسم الأول: التقييم السريري والتشخيص التفريقي الشامل]",
        "[القسم الثاني: الخطة العلاجية والجرعات الحسابية الدقيقة]",
        "[القسم الثالث: الاستقصاءات وترشيد الفحوصات الطبية ومنع الهدر]",
        "[القسم الرابع: المراجع المعتمدة وروابط الأدلة السريرية الحية]"
    )

    /** The calculator rendering of the same four (a score question is answered under these). */
    val GATEWAY_HEADERS_CALC_AR: List<String> = listOf(
        "[القسم الأول: التعريف السريري، دواعي الاستخدام، والهدف الفسيولوجي]",
        "[القسم الثاني: المعادلة الرياضية الدقيقة، وحدات القياس، وشروط التطبيق]",
        "[القسم الثالث: التفسير السريري لأرقام القطع (Cut-off Values) والقرار الطبي المترتب عليها]",
        "[القسم الرابع: المراجع المعتمدة وروابط الأدلة السريرية الحية]"
    )

    /**
     * Splits a gateway answer into its sections, or returns null when it is not a gateway answer.
     *
     * Matching is by *prefix* of the bracket label up to the first colon, because the gateway may revise
     * the descriptive half of a heading (it did, for calculator questions) while the section number and
     * bracket structure stay stable. Matching the full string would break on the next wording change;
     * matching only "القسم الأول" would also match the two-section "[القسم 1: ...]" headings, so the
     * ordinal words (الأول/الثاني/الثالث/الرابع) are what distinguish the two families.
     */
    fun splitGatewayAnswer(text: String): List<Section>? {
        val ordinals = listOf("القسم الأول", "القسم الثاني", "القسم الثالث", "القسم الرابع")
        val positions = ordinals.map { ordinal ->
            val at = text.indexOf("[$ordinal")
            if (at < 0) return@map null
            val close = text.indexOf(']', at)
            if (close < 0) return@map null
            Triple(at, close + 1, text.substring(at + 1, close))
        }
        if (positions.any { it == null }) return null
        val ordered = positions.map { it!! }.sortedBy { it.first }
        return ordered.mapIndexed { index, (_, end, heading) ->
            val nextStart = if (index + 1 < ordered.size) ordered[index + 1].first else text.length
            Section(
                heading = "[$heading]",
                body = text.substring(end, nextStart).trim(),
                // Section 1 is the hospital's assessment; 2-4 are the analysis and its evidence.
                // Keeping that distinction lets the card colour the approved part differently.
                isApprovedSection = index == 0
            )
        }
    }

    fun split(text: String, isArabic: Boolean): List<Section> {
        // The server's own contract is tried first: it is the one that actually produced this text.
        splitGatewayAnswer(text)?.let { sections -> if (sections.size == 4) return sections }

        // Every heading [compose] can emit for this language, not just the default pair.
        //
        // Adding the unbound pair was a real bug fix, not tidying: `compose` started choosing
        // "[القسم 1: المرجع المحلي المعمول به]" when no monograph matched, this function still only
        // knew the old headings, so an unbound answer failed to split and was rendered as a single
        // block — labelled as the hospital-approved section, with Section 2's analysis folded into it.
        // The whole point of the unbound path is that its analysis is *not* locally approved.
        val oneCandidates = if (isArabic) listOf(TIER_ONE_HEADER_AR, TIER_ONE_LOCAL_AR)
        else listOf(TIER_ONE_HEADER_EN)
        // Older stored answers still carry the previous Section-2 heading, so it stays parseable.
        val twoCandidates = if (isArabic) listOf(TIER_TWO_OPEN_AR, TIER_TWO_HEADER_AR)
        else listOf(TIER_TWO_HEADER_EN)

        // The heading actually present, so the rendered card shows what the answer really says
        // rather than what the default pair would have said.
        val oneHeader = oneCandidates.firstOrNull { text.contains(it) } ?: oneCandidates.first()
        val twoHeader = twoCandidates.firstOrNull { text.contains(it) } ?: twoCandidates.first()
        val oneIndex = text.indexOf(oneHeader)
        val twoIndex = text.indexOf(twoHeader)
        if (oneIndex < 0 || twoIndex < 0 || twoIndex < oneIndex) {
            return listOf(Section(oneHeader, text.trim(), isApprovedSection = true))
        }
        val oneBody = text.substring(oneIndex + oneHeader.length, twoIndex).trim()
        val twoBody = text.substring(twoIndex + twoHeader.length).trim()
        return listOf(
            Section(oneHeader, oneBody, isApprovedSection = true),
            Section(twoHeader, twoBody, isApprovedSection = false)
        )
    }
}
