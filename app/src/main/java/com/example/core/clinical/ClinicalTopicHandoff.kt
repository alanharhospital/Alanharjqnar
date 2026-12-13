package com.example.core.clinical

import java.util.concurrent.atomic.AtomicReference

/**
 * EMERGENCY INTEGRATION — cross-screen clinical topic hand-off.
 *
 * The Case Analyzer knows the *identified topic* of a case (e.g. "Malaria"). When the clinician taps
 * "🔍 Explore references & research for this case" or "Open matching guidelines", that real topic —
 * never the raw complaint text — is staged here and applied by the Guidelines registry on its next
 * composition.
 *
 * Why a bus and not a navigation argument: `MainActivity.kt` is one of the SHA-256 gate-protected
 * files (`docs/gate_hashes.txt`) and must not be modified, so the existing route signatures stay
 * intact. Instead:
 *   1. `GuidelinesRegistryViewModel` registers a handler in its `init` ([registerHandler]).
 *   2. The Guidelines screen calls [consumeAndApply] on composition.
 *   3. A consumed hand-off is cleared, so a later manual visit never re-applies a stale filter.
 *
 * The bus is process-scoped, single-slot and thread-safe.
 */
object ClinicalTopicHandoff {

    data class Pending(
        val topic: String,
        val specialtySection: String = "",
        val requiresGuidelines: Boolean = false
    )

    private val slot = AtomicReference<Pending?>(null)
    private val handler = AtomicReference<((Pending) -> Unit)?>(null)

    /** Stages a hand-off for the Guidelines registry. Blank topics are ignored. */
    fun publish(topic: String, specialtySection: String = "", requiresGuidelines: Boolean = false) {
        val clean = topic.trim()
        if (clean.isEmpty()) return
        // Tier-2/3 first: a topic handed off from a typed query may be misspelled
        // ("maycardi infraction" -> "myocardial infarction").
        val tolerant = com.example.core.search.ClinicalSearchResilience.resolve(clean)
        val canonical = ClinicalTopicScopeGuard.resolveTopic(
            tolerant.concept?.canonicalEn ?: tolerant.canonical.ifBlank { clean }
        ).canonicalName.ifBlank { tolerant.canonical.ifBlank { clean } }
        slot.set(
            Pending(
                topic = canonical,
                specialtySection = specialtySection.ifBlank {
                    ClinicalProtocolResolver.specialtySectionFor(canonical)
                },
                requiresGuidelines = requiresGuidelines
            )
        )
    }

    /**
     * Called once by [com.example.ui.guidelines.GuidelinesRegistryViewModel] so the bus can drive the
     * registry without the protected navigation host knowing about it.
     */
    fun registerHandler(action: (Pending) -> Unit) {
        handler.set(action)
    }

    fun unregisterHandler() {
        handler.set(null)
    }

    /**
     * Applies a staged hand-off to the registered handler.
     *
     * @return true when a hand-off was delivered. When no handler is registered yet (registry not
     *         created) the hand-off is kept, so nothing is lost.
     */
    fun consumeAndApply(): Boolean {
        val pending = slot.get() ?: return false
        val action = handler.get() ?: return false
        if (!slot.compareAndSet(pending, null)) return false
        action(pending)
        return true
    }

    /** Reads without clearing (diagnostics / tests). */
    fun peek(): Pending? = slot.get()

    fun clear() {
        slot.set(null)
    }
}
