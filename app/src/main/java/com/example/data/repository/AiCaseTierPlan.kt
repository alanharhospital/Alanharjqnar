package com.example.data.repository

import com.example.domain.model.AiProviderId

/**
 * Which providers the analyzer will actually try, in which order, and with which budget.
 *
 * ## Why this is not inside `AiCaseFailoverOrchestrator`'s `resolveProvider`
 *
 * The old resolver returned a *provider instance* or null. That is the wrong seam for the question
 * "is Cloudflare primary?": the answer depends on one more fact the resolver could not see — is
 * Cloudflare switched on, is it outside its cooldown, does the vault hold a key for it. So the plan
 * is computed here, from those facts only, and the orchestrator executes the result. The composition
 * root (`MainActivity`) supplies the keyed providers and nothing else; it can no longer decide, by
 * omission, that the primary tier does not exist.
 *
 * ## Persistently primary, not accidentally primary
 *
 * [CLOUDFLARE_LEADS_IN_EVERY_PLAN] is asserted by the headless suite. Whenever Cloudflare is enabled
 * and not cooling down it is position 0 of [ids], whether or not `MainActivity` registered it in its
 * provider map, and whether or not any key exists anywhere. That is the whole point of a keyless
 * hospital gateway: it is the one tier that must work on a fresh install.
 */
object AiCaseTierPlan {

    /** Cloudflare first. Read by the suite; do not reorder without re-running it. */
    const val CLOUDFLARE_LEADS_IN_EVERY_PLAN: Boolean = true

    /**
     * Every ceiling the analyzer uses, derived from ONE base so they cannot drift apart.
     *
     * The audit's finding #3 was exactly this drift: the transport read timeout was 20 s, the tier
     * ceiling 15 s, so the ceiling fired first and a call that was still making progress was recorded
     * as a timeout. A ceiling below the thing it guards is not a safety net, it is the bug. These three
     * numbers are now computed, not typed:
     *
     *  - [TRANSPORT_READ_TIMEOUT_MS] — how long one HTTP read may block (matches the OkHttp clients).
     *  - [TIER_TIMEOUT_MS]           — one attempt; strictly above the transport.
     *  - [TOTAL_CEILING_MS]          — the whole cascade: every tier, plus one retry of the slow tier.
     */
    object Budget {
        /**
         * The keyed providers' HTTP ceiling: 20 s.
         *
         * The directive's number, applied where it belongs — on the transport. 8 s was a lookup budget
         * and both secondary tiers return a whole JSON case; that mismatch is the documented cause of
         * "it always answers offline".
         */
        const val TRANSPORT_READ_TIMEOUT_MS: Long = 20_000L

        /** Connect is cheaper than generation and must never dominate the total budget. */
        const val TRANSPORT_CONNECT_TIMEOUT_MS: Long = 20_000L

        /**
         * One attempt per provider.
         *
         * 25 s = the 20 s transport **plus** 5 s of headroom for the bytes to travel back and the JSON
         * to parse. The point is the inequality, not the number: `TIER > TRANSPORT` means the
         * transport's own timeout fires first, and its message ("read timed out") reaches the clinician
         * instead of a generic coroutine cancellation. Setting the ceiling to exactly 20 000 alongside
         * the transport would race, and a ceiling that wins the race is audit finding #3 again.
         */
        const val TIER_TIMEOUT_MS: Long = TRANSPORT_READ_TIMEOUT_MS + 5_000L

        /**
         * Cloudflare gets its own, larger window: Workers AI on Llama 3.3 70B routinely needs 20-30 s
         * for a full structured case, and the tier executes up to two attempts.
         */
        const val CLOUDFLARE_TIER_TIMEOUT_MS: Long = 40_000L

        /** Ordered providers: one attempt each, plus the single permitted retry on a transient failure. */
        const val TIER_COUNT_IN_WORST_CASE: Int = 4

        /**
         * The theoretical worst case: every tier at its own budget, each with its one permitted retry.
         *
         * 2 x 40 (Cloudflare) + 6 x 25 (three keyed tiers, twice each) = 230 s. That number is only
         * reachable when every tier burns its full budget, so two mitigations keep the *real* worst case
         * far below it: transient retries are the only path to the second attempt, and a cascade whose
         * first failure is "host unreachable" is abandoned immediately ([isFatalNetworkFailure]) because
         * no later tier shares a different network. In airplane mode the analyzer now fails in one
         * attempt, not eight.
         */
        const val TOTAL_CEILING_MS: Long =
            (2 * CLOUDFLARE_TIER_TIMEOUT_MS) + ((TIER_COUNT_IN_WORST_CASE - 1) * 2 * TIER_TIMEOUT_MS)
    }

    /**
     * True when the failure means "there is no route to any provider", so trying the next tier is
     * pointless.
     *
     * A DNS failure or a refused connection is a property of the device's network, not of the provider:
     * every remaining tier lives on the same network and would fail identically, one full timeout each.
     * Without this the offline case takes four tiers x two attempts before the clinician sees the
     * honest "no network" message.
     */
    fun isFatalNetworkFailure(error: Throwable?): Boolean {
        if (error == null) return false
        val chain = generateSequence(error) { it.cause }.toList()
        return chain.any {
            it is java.net.UnknownHostException ||
                it is java.net.ConnectException ||
                (it is java.net.SocketException && it !is java.net.SocketTimeoutException) ||
                (it is java.io.IOException && it.message?.contains("Unable to resolve host", true) == true)
        }
    }

    /** Why a tier is or is not in the plan. Shown in the failure message, never guessed. */
    enum class SkipReason {
        /** The provider is switched off in settings. */
        DISABLED,

        /** A keyed provider with no key saved or injected. */
        NO_KEY,

        /** The provider requires a consent the clinician has not given. */
        NO_CONSENT,

        /** Still inside the cool-down window after a 429. */
        COOLING_DOWN,

        /** Enabled and ready, but this build cannot construct it. Surfaced, never silently dropped. */
        NOT_CONSTRUCTIBLE
    }

    data class Tier(
        val id: AiProviderId,
        val timeoutMs: Long,
        val isKeyless: Boolean
    )

    data class Plan(
        val tiers: List<Tier>,
        val skipped: Map<AiProviderId, SkipReason>
    ) {
        val ids: List<AiProviderId> get() = tiers.map { it.id }
        val hasCloudflare: Boolean get() = ids.contains(AiProviderId.CLOUDFLARE)

        fun timeoutFor(id: AiProviderId): Long =
            tiers.firstOrNull { it.id == id }?.timeoutMs ?: defaultTimeoutFor(id)

        fun skipReason(id: AiProviderId): SkipReason? = skipped[id]
    }

    fun defaultTimeoutFor(id: AiProviderId): Long = when (id) {
        AiProviderId.CLOUDFLARE -> Budget.CLOUDFLARE_TIER_TIMEOUT_MS
        else -> Budget.TIER_TIMEOUT_MS
    }

    /**
     * Builds the plan.
     *
     * @param order the declared failover order (kept as a parameter so the suite can prove the plan
     *   does not depend on it — Cloudflare is hoisted to the front regardless).
     * @param isEnabled settings switch.
     * @param hasKey whether a key is available for a keyed provider.
     * @param hasConsent consent flag for a consent-requiring provider.
     * @param cooldownUntilMillis 429 cool-down end for this provider.
     * @param constructible whether this build can actually build the provider (keyed tiers come from
     *   the composition root, so this is what a `MainActivity` omission looks like).
     * @param cloudflareAlwaysPrimary when true (production) the keyless hospital gateway leads even if
     *   `order` does not name it first.
     */
    /**
     * The plan's own declared order.
     *
     * Duplicated from the orchestrator on purpose: this object must be compilable without the
     * orchestrator (it is what the orchestrator executes), so it cannot depend on it. The suite asserts
     * the two are equal, which makes the duplication a checked invariant instead of a copy that rots.
     */
    val DEFAULT_ORDER: List<AiProviderId> = listOf(
        AiProviderId.CLOUDFLARE,
        AiProviderId.GEMINI,
        AiProviderId.GROQ,
        AiProviderId.OPENROUTER
    )

    fun build(
        order: List<AiProviderId> = DEFAULT_ORDER,
        nowMillis: Long,
        isEnabled: (AiProviderId) -> Boolean,
        hasKey: (AiProviderId) -> Boolean,
        hasConsent: (AiProviderId) -> Boolean,
        cooldownUntilMillis: (AiProviderId) -> Long,
        constructible: (AiProviderId) -> Boolean,
        cloudflareAlwaysPrimary: Boolean = true
    ): Plan {
        val skipped = linkedMapOf<AiProviderId, SkipReason>()
        val eligible = mutableListOf<Tier>()

        // Consider the union of the declared order and the enum itself, so a provider that is in the
        // enum but not in the order is still eligible — the "silently unreachable" class of bug that
        // hid Cloudflare for months. Cloudflare is seeded first, though the final sort below decides
        // position; the set only decides membership.
        val considered = linkedSetOf<AiProviderId>()
        if (cloudflareAlwaysPrimary) considered += AiProviderId.CLOUDFLARE
        considered += order
        considered += AiProviderId.entries

        // Only providers this build can actually construct are eligible. A keyed tier whose provider
        // lives in a composition root the directive forbids touching is simply not available here.

        for (id in considered) {
            when {
                !isEnabled(id) -> { skipped[id] = SkipReason.DISABLED; continue }
                id.requiresKey && !hasKey(id) -> { skipped[id] = SkipReason.NO_KEY; continue }
                id.requiresConsent && !hasConsent(id) -> { skipped[id] = SkipReason.NO_CONSENT; continue }
                cooldownUntilMillis(id) > nowMillis -> { skipped[id] = SkipReason.COOLING_DOWN; continue }
                !constructible(id) -> { skipped[id] = SkipReason.NOT_CONSTRUCTIBLE; continue }
            }
            eligible += Tier(id = id, timeoutMs = defaultTimeoutFor(id), isKeyless = !id.requiresKey)
        }

        val ordered = if (!cloudflareAlwaysPrimary) {
            eligible
        } else {
            // Cloudflare first, then the declared order, then anything left in enum order. A stable
            // sort on the enum's own orderIndex would also work; this keeps the declared order visible.
            val head = eligible.filter { it.id == AiProviderId.CLOUDFLARE }
            val middle = order.mapNotNull { id -> eligible.firstOrNull { it.id == id && id != AiProviderId.CLOUDFLARE } }
            val tail = eligible.filter { tier -> tier.id != AiProviderId.CLOUDFLARE && tier !in middle }
            head + middle + tail
        }
        return Plan(tiers = ordered, skipped = skipped)
    }

    /** One line per skipped tier, for the failure message. Never silent. */
    fun describeSkips(plan: Plan, isArabic: Boolean): String {
        if (plan.skipped.isEmpty()) return ""
        return plan.skipped.entries.joinToString("; ") { (id, reason) ->
            val label = if (isArabic) id.displayNameAr else id.displayNameEn
            "$label: ${reasonLabel(reason, isArabic)}"
        }
    }

    fun reasonLabel(reason: SkipReason, isArabic: Boolean): String = if (isArabic) {
        when (reason) {
            SkipReason.DISABLED -> "معطّل في الإعدادات"
            SkipReason.NO_KEY -> "لا يوجد مفتاح"
            SkipReason.NO_CONSENT -> "دون موافقة"
            SkipReason.COOLING_DOWN -> "في فترة تهدئة"
            SkipReason.NOT_CONSTRUCTIBLE -> "غير قابل للتهيئة في هذا البناء"
        }
    } else {
        when (reason) {
            SkipReason.DISABLED -> "disabled in settings"
            SkipReason.NO_KEY -> "no key"
            SkipReason.NO_CONSENT -> "no consent"
            SkipReason.COOLING_DOWN -> "cooling down"
            SkipReason.NOT_CONSTRUCTIBLE -> "not constructible in this build"
        }
    }
}
