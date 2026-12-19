package com.example.data.remote.ai

/**
 * Two gateway failures that are **not** the doctor's problem and must not read like a crash.
 *
 * ## Why this exists
 *
 * The gateway returns Workers AI's own error strings verbatim inside its JSON. Two of them reached a
 * clinician's screen during this release:
 *
 *  - `4006: you have used up your daily free allocation of 10,000 neurons` — the account's daily quota.
 *    Nothing the doctor did caused it; nothing they can do fixes it; and the English sentence explains
 *    nothing about what to do next.
 *  - `5016: … you must submit the prompt 'agree'` — the vision model's licence has not been accepted.
 *    Again an account fact, not a clinical one.
 *
 * Both are translated here **once**, so the consultation screen, the vision reading and any future
 * caller say the same thing instead of three slightly different ones.
 *
 * ## What this deliberately does not do
 *
 * It does not retry, does not schedule, and does not hide the failure: it names it. A gateway that is
 * out of quota is still a gateway that could not answer, and the clinician must know that before they
 * act on anything.
 */
object GatewayFailureText {

    /**
     * Workers AI's daily free-neuron ceiling.
     *
     * Two families of marker, because the same condition reaches this object in two shapes: the raw
     * Workers AI body (`4006`, "daily free allocation") and the *already translated* sentence this
     * object produced (`حصة الاستدلال`). A detector that knew only the raw shape would fail to
     * recognise the Arabic text on its own way back through the cascade — which is exactly how a
     * definitive quota refusal could be overwritten by a later tier's timeout.
     */
    fun isQuota(body: String?): Boolean {
        val text = body ?: return false
        return text.contains("4006") ||
            text.contains("daily free allocation") ||
            text.contains("neurons") ||
            text.contains("حصة الاستدلال") ||
            text.contains("quota")
    }

    /** The vision model's one-time Community Licence acceptance. */
    fun isLicence(body: String?): Boolean {
        val text = body ?: return false
        return text.contains("5016") || text.contains("prompt 'agree'") ||
            text.contains("موافقة ترخيص") || text.contains("Community License") ||
            text.contains("licence")
    }

    const val QUOTA_ARABIC =
        "حصة الاستدلال اليومية للبوابة استُهلكت (حد Cloudflare المجاني). لا شيء في سؤالك سبب ذلك. " +
            "تُستأنف الاستشارة تلقائياً بعد تجديد الحصة، أو فوراً عند ترقية خطة العامل. " +
            "حتى ذلك الحين: البروتوكولات المثبّتة وحاسبة الجرعات تعملان بلا اتصال."

    const val QUOTA_ENGLISH =
        "The gateway's daily inference quota is exhausted (Cloudflare free tier). Nothing in your " +
            "question caused this. Consultations resume after the quota resets or immediately on a " +
            "paid Workers plan. Until then the pinned protocols and the dose calculator work offline."

    const val LICENCE_ARABIC =
        "قراءة الصور تحتاج موافقة ترخيص لمرة واحدة على حساب Cloudflare (نموذج الرؤية). " +
            "أما الاستشارة النصية فتعمل كما هي."

    const val LICENCE_ENGLISH =
        "Image reading needs a one-time model licence acceptance on the Cloudflare account. " +
            "Text consultation is unaffected."

    /**
     * The sentence for a failure body, or null when the body is an ordinary error that the caller should
     * report as it is.
     */
    fun explain(body: String?, isArabic: Boolean): String? = when {
        isQuota(body) -> if (isArabic) QUOTA_ARABIC else QUOTA_ENGLISH
        isLicence(body) -> if (isArabic) LICENCE_ARABIC else LICENCE_ENGLISH
        else -> null
    }
}
