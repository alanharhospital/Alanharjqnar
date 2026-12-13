package com.example.domain.clinical

import java.util.Locale

/**
 * Sprint 6 §4 — obstetric emergency grounding (eclampsia / severe pre-eclampsia).
 *
 * Pure Kotlin with no Android imports, so the detection rule and the whole magnesium protocol can be
 * executed by the headless probe. That matters more here than anywhere else in the app: this is the
 * one pathway where a missed red flag kills two patients, and "it compiled" is not evidence that the
 * rule fires.
 *
 * ## Why a dedicated override rather than another safety flag
 *
 * A convulsing pregnant patient with hypertension is an eclampsia until proven otherwise, and the
 * clock starts at the first seizure. It must not compete for attention with a tachycardia warning in
 * a ranked list, so [ClinicalSafetyScreener] promotes it to a single blocking RED FLAG.
 */
enum class ObstetricSyndrome(val id: String) {
    ECLAMPSIA("ECLAMPSIA"),
    SEVERE_PREECLAMPSIA("SEVERE_PREECLAMPSIA");

    companion object {
        fun fromId(raw: String): ObstetricSyndrome? {
            val key = raw.trim().uppercase(Locale.ROOT).replace(' ', '_').replace('-', '_')
            return entries.firstOrNull { it.id == key }
        }
    }
}

/** One step of the magnesium protocol, bilingual, with the monitoring that gates it. */
data class ObstetricProtocolStep(
    val labelEn: String,
    val labelAr: String,
    val detailEn: String,
    val detailAr: String
)

/**
 * The approved eclampsia / severe pre-eclampsia pathway.
 *
 * Doses are exactly as directed by the hospital: 4 g IV loading over 15–20 min with optional 10 g IM
 * (5 g per buttock), then 1–2 g/hr for 24 h post-delivery or post-last seizure. Nothing here is
 * inferred or extrapolated — an invented magnesium dose is a respiratory arrest.
 */
object ObstetricEmergencyProtocol {

    const val STATUS_EN = "CRITICAL OBSTETRIC EMERGENCY (RED FLAG)"
    const val STATUS_AR = "حالة توليدية حرجة (إنذار أحمر)"

    const val MAGNESIUM_SULFATE = "MAGNESIUM_SULFATE"

    /** Bedside monitoring that must hold before every maintenance dose is continued. */
    data class MonitoringGate(
        val patellarReflexPresent: Boolean,
        val respiratoryRate: Int,
        val urineOutputMlPerHour: Int
    ) {
        val isSafe: Boolean
            get() = patellarReflexPresent && respiratoryRate > 16 && urineOutputMlPerHour > 30

        /** Which gates fail, so the UI can name the reason instead of a generic "unsafe". */
        fun failures(isArabic: Boolean): List<String> = buildList {
            if (!patellarReflexPresent) {
                add(if (isArabic) "انعكاس الرضفة غائب — أوقف المغنيسيوم فوراً"
                else "Patellar reflex absent — stop magnesium immediately")
            }
            if (respiratoryRate <= 16) {
                add(if (isArabic) "معدل التنفس ≤ 16/د — خطر تثبيط تنفسي"
                else "Respiratory rate <= 16/min — risk of respiratory depression")
            }
            if (urineOutputMlPerHour <= 30) {
                add(if (isArabic) "إدرار البول ≤ 30 مل/س — خطر تراكم"
                else "Urine output <= 30 mL/h — risk of accumulation")
            }
        }
    }

    val loading: ObstetricProtocolStep = ObstetricProtocolStep(
        labelEn = "Magnesium sulfate — loading dose",
        labelAr = "كبريتات المغنيسيوم — جرعة التحميل",
        detailEn = "4 g IV in 100 mL over 15-20 min. Optional 10 g IM (5 g into each buttock) " +
            "when IV access is delayed.",
        detailAr = "4 غرام وريدياً في 100 مل خلال 15-20 دقيقة. ويجوز 10 غرام عضلياً " +
            "(5 غرام في كل ألية) عند تأخر الوصول الوريدي."
    )

    val maintenance: ObstetricProtocolStep = ObstetricProtocolStep(
        labelEn = "Magnesium sulfate — maintenance",
        labelAr = "كبريتات المغنيسيوم — الجرعة الحافظة",
        detailEn = "1-2 g/hour IV infusion for 24 hours after delivery or after the last seizure, " +
            "whichever is later.",
        detailAr = "1-2 غرام/ساعة بالتسريب الوريدي لمدة 24 ساعة بعد الولادة أو بعد آخر تشنج، " +
            "أيهما لاحق."
    )

    val monitoring: ObstetricProtocolStep = ObstetricProtocolStep(
        labelEn = "Bedside monitoring before every continuation",
        labelAr = "المراقبة السريرية قبل كل جرعة مستمرة",
        detailEn = "Patellar reflex present · respiratory rate > 16/min · urine output > 30 mL/hour. " +
            "If any fails, stop the infusion.",
        detailAr = "وجود انعكاس الرضفة · معدل التنفس > 16/دقيقة · إدرار البول > 30 مل/ساعة. " +
            "عند اختلال أي منها تُوقف الجرعة."
    )

    val antidote: ObstetricProtocolStep = ObstetricProtocolStep(
        labelEn = "Antidote — calcium gluconate",
        labelAr = "الترياق — غلوكونات الكالسيوم",
        detailEn = "Calcium gluconate 10% — 1 g IV push over 3-5 min for magnesium toxicity.",
        detailAr = "غلوكونات الكالسيوم 10% — 1 غرام وريدياً ببطء خلال 3-5 دقائق عند سمية المغنيسيوم."
    )

    /** For BP >= 160/110 mmHg. */
    val antihypertensives: List<ObstetricProtocolStep> = listOf(
        ObstetricProtocolStep(
            labelEn = "IV Labetalol",
            labelAr = "لابيتالول وريدياً",
            detailEn = "20 mg initial IV bolus for BP >= 160/110 mmHg.",
            detailAr = "20 ملغ وريدياً كجرعة أولى عند ضغط >= 160/110 ملم زئبق."
        ),
        ObstetricProtocolStep(
            labelEn = "IV Hydralazine",
            labelAr = "هيدرالازين وريدياً",
            detailEn = "5-10 mg IV for BP >= 160/110 mmHg.",
            detailAr = "5-10 ملغ وريدياً عند ضغط >= 160/110 ملم زئبق."
        )
    )

    val definitivePlan: ObstetricProtocolStep = ObstetricProtocolStep(
        labelEn = "Definitive plan",
        labelAr = "الخطة الحاسمة",
        detailEn = "Expedited stabilization and delivery. Consult the senior obstetrician immediately.",
        detailAr = "تثبيت سريع ثم إتمام الولادة. استدعِ أخصائي التوليد الأقدم فوراً."
    )

    val essentialLabs: ObstetricProtocolStep = ObstetricProtocolStep(
        labelEn = "Essential labs (rule out HELLP)",
        labelAr = "التحاليل الأساسية (استبعاد HELLP)",
        detailEn = "Platelet count, AST/ALT, LDH, creatinine.",
        detailAr = "تعداد الصفائح، AST/ALT، LDH، الكرياتينين."
    )

    val allSteps: List<ObstetricProtocolStep>
        get() = listOf(loading, maintenance, monitoring, antidote) +
            antihypertensives + listOf(definitivePlan, essentialLabs)

    fun stepsFor(syndrome: ObstetricSyndrome): List<ObstetricProtocolStep> = when (syndrome) {
        // Pre-eclampsia without seizures does not get loading magnesium by reflex; the
        // antihypertensives and the definitive plan are what matter, with magnesium reserved for
        // severe features per the attending.
        ObstetricSyndrome.SEVERE_PREECLAMPSIA -> listOf(monitoring, antidote) +
            antihypertensives + listOf(essentialLabs, definitivePlan)
        ObstetricSyndrome.ECLAMPSIA -> allSteps
    }
}

/**
 * Detection rules for the obstetric override.
 *
 * Deliberately recall-biased. A false positive costs one extra red banner and a magnesium level; a
 * false negative costs a seizure that was already happening. The rule therefore fires on a
 * convulsion **plus any** obstetric-or-hypertensive context, and also on the classic pre-eclampsia
 * dyad even without a documented seizure.
 */
object ObstetricEmergencyDetector {

    private val SEIZURE_TERMS = listOf(
        "convulsion", "convulsing", "seizure", "seizing", "fitting", "eclamptic",
        "تشنج", "تشنجات", "اختلاج", "صرع"
    )

    private val PREGNANCY_TERMS = listOf(
        "pregnan", "gravid", "antepartum", "postpartum", "post-partum", "gestation",
        "obstetric", "eclamp", "pre-eclamp", "preeclamp", "hellp", "trimester",
        "حامل", "حمل", "نفاس", "ولادة", "توليد", "ما بعد الولادة", "تسمم الحمل", "ارتعاج"
    )

    private val HYPERTENSION_TERMS = listOf(
        "htn", "hypertens", "high blood pressure", "proteinuria", "protein in urine",
        "ارتفاع الضغط", "ضغط مرتفع", "بروتين في البول", "زلال"
    )

    /**
     * @param chiefComplaint the free-text complaint
     * @param history the free-text history
     * @param isFemale true when the patient is recorded female
     * @param pregnancyPositive true when pregnancy is recorded as positive (TriStateFinding other
     *   than NOT_PROVIDED/NOT_ASSESSED/NEGATIVE)
     * @return the suspected syndrome, or null when the case is not an obstetric emergency
     */
    fun detect(
        chiefComplaint: String,
        history: String,
        isFemale: Boolean,
        pregnancyPositive: Boolean
    ): ObstetricSyndrome? {
        val text = (chiefComplaint + " " + history).lowercase(Locale.ROOT)
        fun any(terms: List<String>) = terms.any { text.contains(it) }

        val seizure = any(SEIZURE_TERMS)
        val pregnantContext = pregnancyPositive || any(PREGNANCY_TERMS)
        val hypertensiveContext = any(HYPERTENSION_TERMS)

        // 1. Convulsion + any obstetric or hypertensive context, in a female patient.
        if (seizure && isFemale && (pregnantContext || hypertensiveContext)) {
            return ObstetricSyndrome.ECLAMPSIA
        }
        // 2. Convulsion in a patient recorded pregnant, even without a stated sex.
        if (seizure && pregnancyPositive) {
            return ObstetricSyndrome.ECLAMPSIA
        }
        // 3. The pre-eclampsia dyad without a documented seizure: HTN + pregnancy words.
        if (pregnantContext && hypertensiveContext && (isFemale || pregnancyPositive)) {
            return ObstetricSyndrome.SEVERE_PREECLAMPSIA
        }
        return null
    }
}
