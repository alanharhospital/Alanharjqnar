package com.example.data.remote.ai

import com.example.core.storage.ExtendedVaultLoader
import com.example.core.storage.UniversalVaultSearch
import com.example.core.storage.VaultSearchHit
import com.example.core.storage.VaultSource
import com.example.domain.clinical.model.BedsideTherapeutics
import com.example.domain.clinical.model.FormattedPharmaCard

/**
 * Sprint 6 §3 — the offline half of the Al-Qahwi assistant.
 *
 * The network tiers live in [AiRoutingGateway]. This object is the *other* engine: when there is no
 * internet, the assistant still has to answer, and it answers from the shipped assets rather than
 * from a model's memory. Retrieval is delegated to the existing
 * [ExtendedVaultLoader.searchVaultRecords] so the assistant ranks with exactly the same
 * field-weighted scorer, clinical-intent expansion and typo tolerance as the vault search screen —
 * two different ranking implementations would eventually disagree, and the one a clinician trusts
 * would be whichever they happened to use first.
 *
 * No new assets, no duplicated tables: Harrison, Mandell, CURRENT/CMDT and the Nelson paediatrics
 * deck all come from the loader that already parses them.
 */
object OfflineClinicalRetrieval {

    data class Result(
        val query: String,
        val vaultHits: List<VaultSearchHit>,
        val cards: List<FormattedPharmaCard>,
        val supportiveSteps: List<String>,
        val therapeuticSyndrome: String?,
        val isEmpty: Boolean
    )

    /**
     * @param therapeutics the syndrome + CrCl tier bound to the active case, if any. When present its
     *   drug cards are promoted above vault text, because a bound formulary card is an approved dose
     *   and a book snippet is background reading.
     */
    suspend fun retrieve(
        query: String,
        loader: ExtendedVaultLoader,
        therapeutics: BedsideTherapeutics? = null,
        maxHits: Int = 6
    ): Result {
        if (query.isBlank()) {
            return Result(query, emptyList(), emptyList(), emptyList(), null, true)
        }
        // Already on Dispatchers.Default inside the loader; the UI never awaits this on main.
        val vault: UniversalVaultSearch = loader.searchVaultRecords(query, limitPerSource = maxHits)

        // Mirror the search screen's priority: authoritative monographs first, then CMDT, then the
        // remaining decks. Never merge — keep source attribution intact so the card can say which book.
        // Nursing pearls sit after the authoritative monographs: they answer "what do I do at the
        // bedside right now", which is a different question from "what is the approved regimen".
        // Already entity-gated inside the loader, so nothing unrelated can surface here.
        val ordered = buildList {
            addAll(vault.pinnedClinicalReferences.take(maxHits))
            addAll(vault.current.take(maxHits / 2))
            addAll(vault.brunner.take(maxHits / 2))
        }.distinctBy { it.source to it.syndromeId }

        val cards = therapeutics?.cards.orEmpty()
        val steps = therapeutics?.supportiveProtocols.orEmpty().map { it.labelEn.ifBlank { it.labelAr } }

        return Result(
            query = query,
            vaultHits = ordered,
            cards = cards,
            supportiveSteps = steps,
            therapeuticSyndrome = therapeutics?.syndromeId,
            isEmpty = ordered.isEmpty() && cards.isEmpty() && steps.isEmpty()
        )
    }

    /** Human label for the deck a hit came from, used on the card header. */
    fun sourceLabel(source: VaultSource, isArabic: Boolean): String =
        if (isArabic) source.labelAr else source.labelEn
}

/**
 * Composes the offline assistant's answer from retrieved evidence.
 *
 * This is the anti-hallucination guard in code form: every line it emits is a quotation of an asset
 * row or an approved formulary card. It cannot invent a dose because it has no generator — only a
 * template and a list. When retrieval finds nothing it says so explicitly instead of filling the gap.
 */
object OfflineAssistantComposer {

    const val NO_MATCH_EN =
        "No exact protocol mapped - refer to general supportive protocol"
    const val NO_MATCH_AR =
        "لا يوجد بروتوكول مطابق للحالة — يُرجى الرجوع إلى البروتوكول الداعم العام"

    fun compose(result: OfflineClinicalRetrieval.Result, isArabic: Boolean): String {
        if (result.isEmpty) {
            return if (isArabic) {
                "$NO_MATCH_AR\n\nلم يُعثر على مرجع محلي مطابق لـ «${result.query}». " +
                    "أعد صياغة السؤال بمصطلح سريري أو اسم دواء."
            } else {
                "$NO_MATCH_EN\n\nNothing in the local references matched \"${result.query}\". " +
                    "Rephrase using a clinical term or a drug name."
            }
        }
        val sb = StringBuilder()

        if (result.cards.isNotEmpty()) {
            sb.appendLine(if (isArabic) "الأدوية المعتمدة للحالة:" else "Approved formulary for this case:")
            result.cards.forEach { card ->
                sb.append("• ${card.genericName}: ${card.adultDose}")
                if (card.appliedRenalBand.isNotBlank()) {
                    sb.append(" [${card.appliedRenalBand} → ${card.adjustedDose}]")
                }
                sb.appendLine()
            }
            sb.appendLine()
        }

        if (result.supportiveSteps.isNotEmpty()) {
            sb.appendLine(if (isArabic) "البروتوكول الداعم المعتمد:" else "Approved supportive protocol:")
            result.supportiveSteps.forEachIndexed { i, step -> sb.appendLine("${i + 1}. $step") }
            sb.appendLine()
        }

        if (result.vaultHits.isNotEmpty()) {
            sb.appendLine(if (isArabic) "من المراجع المدمجة:" else "From the embedded references:")
            result.vaultHits.forEach { hit ->
                val src = OfflineClinicalRetrieval.sourceLabel(hit.source, isArabic)
                sb.appendLine("• [$src] ${hit.title(isArabic)} — ${hit.snippet(isArabic).take(240)}")
            }
            sb.appendLine()
        }

        sb.appendLine(
            if (isArabic) "أوفلاين — من المراجع المعتمدة المدمجة، دون أي إضافة خارجها."
            else "Offline — quoted from the embedded approved references, nothing added."
        )
        return sb.toString().trim()
    }

    /**
     * Seed questions the assistant offers when the clinician has not typed anything. Drawn from the
     * assets that actually exist, so tapping one always retrieves something.
     */
    fun suggestedPrompts(isArabic: Boolean): List<String> = if (isArabic) {
        listOf(
            "جرعة الأرتيسونات في الملاريا الوخيمة",
            "تعديل جرعة المضادات الحيوية حسب CrCl",
            "الإنعاش بالسوائل في الصدمة الإنتانية",
            "جرعة الباراسيتامول بالوزن للأطفال"
        )
    } else {
        listOf(
            "Artesunate dose in severe malaria",
            "Antibiotic renal adjustment by CrCl",
            "Fluid resuscitation in septic shock",
            "Weight-based paracetamol in children"
        )
    }
}
