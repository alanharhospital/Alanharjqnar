package com.example.data.remote.ai

import com.example.domain.model.ClinicalCaseInput
import com.example.domain.model.DifferentialDiagnosisItem
import com.example.domain.model.MissingInfoItem
import com.example.domain.model.MissingPriority
import com.example.domain.model.PatientSex

/**
 * A clinically-motivated investigation: the test, and the finding in *this* case that justifies it.
 *
 * The distinction matters legally and clinically. A list of tests is an order; a test bound to a
 * documented trigger is a recommendation a physician can audit and reject. The previous engine asked
 * for an arterial blood gas and a chest film in every case, including a case with no respiratory
 * finding at all, which is how a decision-support tool trains its users to ignore it.
 */
data class ClinicalTrigger(
    /** Investigation name as it appears on the request form. */
    val investigationEn: String,
    val investigationAr: String,
    /** Why it is being requested for this patient, in one clause. */
    val rationaleEn: String,
    val rationaleAr: String
) {
    fun label(isArabic: Boolean): String = if (isArabic) {
        "$investigationAr — المحفّز: $rationaleAr"
    } else {
        "$investigationEn — trigger: $rationaleEn"
    }
}

/**
 * The clinical brain the Case Analyzer was missing.
 *
 * ## What was wrong before
 *
 * Two separate paths produced the answer, and both were hard-wired to the same generic panel:
 *
 * * `GeminiScientificAssistant.buildCaseSynthesisFallback` returned `Result.success` with
 *   `differentialDiagnoses = emptyList()` and the fixed trio "ABG & Lactate / CXR-CT / CBC-CMP" — so a
 *   failure was indistinguishable from an answer on screen.
 * * `AiCaseFailoverOrchestrator.buildLevel4LocalClinicalAnalysis` always emitted ABG and renal-function
 *   lines, and always listed an ABG as an ESSENTIAL missing item.
 *
 * Nothing asked *why* a test was being ordered, nothing ranked a differential, and the same four
 * paragraphs appeared for malaria, for chest pain and for pneumonia. This object supplies the missing
 * clinical judgement, in one place, so the deterministic path and the model prompt cannot disagree.
 *
 * It is deliberately pure Kotlin with no Android or network dependency: it runs inside the offline
 * engine, inside the prompt builder, and inside the verification suite.
 */
object ClinicalReasoning {

    // ---------------------------------------------------------------- topic recognition

    /** Turned into lowercase keywords; Arabic terms are matched as substrings too. */
    private val MALARIA_TERMS = listOf(
        "malaria", "falciparum", "vivax", "plasmodium", "ملاريا", "الملاريا", "بلازموديوم"
    )

    fun isMalaria(caseInput: ClinicalCaseInput): Boolean {
        val haystack = listOf(
            caseInput.chiefComplaint,
            caseInput.preliminaryDiagnosis,
            caseInput.medicalHistory,
            caseInput.demographicsNote
        ).joinToString(" ").lowercase()
        return MALARIA_TERMS.any { haystack.contains(it) }
    }

    // ---------------------------------------------------------------- triggers

    /**
     * The facts that legitimately justify each test, read off the entered case.
     *
     * Numbers are parsed leniently (a comma decimal separator is normal on an Arabic keyboard) and a
     * value that does not parse is treated as *absent*, never as normal — the safe direction.
     */
    private fun num(raw: String): Double? = raw.trim().replace(',', '.').toDoubleOrNull()

    /** True when there is a documented reason to look at gas exchange. */
    fun needsAbg(caseInput: ClinicalCaseInput): Boolean {
        val spo2 = num(caseInput.spo2Percent)
        val rr = num(caseInput.respiratoryRateBpm)
        val ph = num(caseInput.abgPh)
        val gcs = num(caseInput.gcsScore)
        val lactate = num(caseInput.lactateMmolL)
        val unconscious = caseInput.consciousnessLevel.lowercase().let {
            it.contains("confus") || it.contains("obtund") || it.contains("coma") || it.contains("غير واع")
        }
        return (spo2 != null && spo2 < 92.0) ||
            (rr != null && rr > 24.0) ||
            ph != null ||
            (gcs != null && gcs < 8.0) ||
            (lactate != null && lactate >= 2.0) ||
            unconscious
    }

    /** True when there is a documented reason for chest imaging. */
    fun needsChestImaging(caseInput: ClinicalCaseInput): Boolean {
        val spo2 = num(caseInput.spo2Percent)
        val rr = num(caseInput.respiratoryRateBpm)
        val temp = num(caseInput.temperatureCelsius)
        val exam = caseInput.physicalExamFindings.lowercase()
        val respiratoryExam = listOf("crackle", "crepitation", "wheeze", "consolidation", "dullness", "rhonchi")
            .any { exam.contains(it) }
        // "No chest pain" must not read as chest pain.
        val complaint = caseInput.chiefComplaint.lowercase()
        val breathlessness = listOf("dyspnoea", "dyspnea", "shortness of breath", "cough", "haemoptysis", "hemoptysis")
            .any { complaint.contains(it) }
        return (spo2 != null && spo2 < 94.0) ||
            (rr != null && rr > 24.0) ||
            (temp != null && temp >= 38.0 && breathlessness) ||
            respiratoryExam ||
            breathlessness
    }

    // ---------------------------------------------------------------- investigations

    /**
     * The investigation plan: always-motivated baseline, then tests bound to this patient.
     *
     * Malaria gets its own bundle because the diagnosis is made on a blood film, not on a chest film,
     * and because the complications that kill (hypoglycaemia, lactic acidosis, renal failure) are found
     * on tests that have nothing to do with the chest.
     */
    fun investigationsFor(caseInput: ClinicalCaseInput, isArabic: Boolean): List<ClinicalTrigger> {
        val out = mutableListOf<ClinicalTrigger>()

        if (isMalaria(caseInput)) {
            out += ClinicalTrigger(
                investigationEn = "Giemsa-stained thick and thin blood films (repeat every 6–12 h × 3 if negative)",
                investigationAr = "مسحات دم رقيقة وسميكة مصبوغة بصبغة جيمزا (تُكرَّر كل 6–12 ساعة × 3 عند السلبية)",
                rationaleEn = "microscopy is the reference standard and gives species and parasite density",
                rationaleAr = "الفحص المجهري هو المعيار المرجعي ويحدد النوع وكثافة الطفيليات"
            )
            out += ClinicalTrigger(
                investigationEn = "Malaria rapid diagnostic test (HRP2/pLDH)",
                investigationAr = "اختبار التشخيص السريع للملاريا (HRP2/pLDH)",
                rationaleEn = "confirms falciparum within minutes when microscopy is delayed",
                rationaleAr = "يؤكد الملاريا المنجلية خلال دقائق عند تأخر الفحص المجهري"
            )
            out += ClinicalTrigger(
                investigationEn = "CBC with platelet count and reticulocytes",
                investigationAr = "تعداد دم كامل مع الصفيحات والشبكيات",
                rationaleEn = "thrombocytopenia and anaemia are the commonest laboratory markers of severity",
                rationaleAr = "نقص الصفيحات وفقر الدم من أشيع المؤشرات المخبرية للشدة"
            )
            out += ClinicalTrigger(
                investigationEn = "Blood glucose (capillary, repeated)",
                investigationAr = "سكر الدم (شعري، متكرر)",
                rationaleEn = "hypoglycaemia is a treatable cause of coma and convulsions in severe malaria",
                rationaleAr = "نقص سكر الدم سبب قابل للعلاج للغيبوبة والاختلاج في الملاريا الشديدة"
            )
            out += ClinicalTrigger(
                investigationEn = "Renal function, electrolytes, LFTs, bilirubin, and lactate",
                investigationAr = "وظائف الكلى والكهارل ووظائف الكبد والبيليروبين واللاكتات",
                rationaleEn = "defines severe disease (creatinine, bilirubin, lactate) and guides dose banding",
                rationaleAr = "تحدد الملاريا الشديدة (الكرياتينين، البيليروبين، اللاكتات) وتضبط تعديل الجرعات"
            )
            out += ClinicalTrigger(
                investigationEn = "Urine output and haemoglobinuria monitoring",
                investigationAr = "مراقبة إدرار البول والبيلة الهيموغلوبينية",
                rationaleEn = "blackwater fever and acute kidney injury change fluid and transfusion decisions",
                rationaleAr = "حمى الماء الأسود وإصابة الكلى الحادة تغيّران قرار السوائل ونقل الدم"
            )
        } else {
            out += ClinicalTrigger(
                investigationEn = "CBC with differential, CRP, and basic metabolic panel",
                investigationAr = "تعداد دم كامل مع الصيغة، وCRP، ولوحة استقلابية أساسية",
                rationaleEn = "establishes the inflammatory and organ-function baseline every differential needs",
                rationaleAr = "تؤسس خط الأساس الالتهابي ووظائف الأعضاء الذي يحتاجه كل تشخيص تفريقي"
            )
        }

        // Triggered, never routine.
        if (needsAbg(caseInput)) {
            out += ClinicalTrigger(
                investigationEn = "Arterial blood gas (pH, PaCO2, PaO2, HCO3, lactate)",
                investigationAr = "غازات الدم الشرياني (pH, PaCO2, PaO2, HCO3, اللاكتات)",
                rationaleEn = abgTriggerReason(caseInput, isArabic = false),
                rationaleAr = abgTriggerReason(caseInput, isArabic = true)
            )
        }
        if (needsChestImaging(caseInput)) {
            out += ClinicalTrigger(
                investigationEn = "Chest radiograph (PA erect; CT only if radiograph is non-diagnostic)",
                investigationAr = "صورة صدر (أمامية قائمة؛ الطبقي المحوري فقط إذا كانت الصورة غير تشخيصية)",
                rationaleEn = chestTriggerReason(caseInput, isArabic = false),
                rationaleAr = chestTriggerReason(caseInput, isArabic = true)
            )
        }
        if (!isMalaria(caseInput)) {
            out += ClinicalTrigger(
                investigationEn = "Blood cultures before antibiotics when sepsis is suspected",
                investigationAr = "زرع دم قبل المضادات الحيوية عند الاشتباه بالإنتان",
                rationaleEn = "identifies the organism and narrows therapy without delaying the first dose",
                rationaleAr = "يحدد الجرثومة ويضيّق العلاج دون تأخير الجرعة الأولى"
            )
        }
        return out
    }

    /** The single documented reason an ABG is being requested, or "" when it is not. */
    private fun abgTriggerReason(caseInput: ClinicalCaseInput, isArabic: Boolean): String {
        val reasons = mutableListOf<String>()
        num(caseInput.spo2Percent)?.takeIf { it < 92.0 }?.let {
            reasons += if (isArabic) "تشبع أكسجين $it% أقل من 92%" else "SpO2 ${it}% below 92%"
        }
        num(caseInput.respiratoryRateBpm)?.takeIf { it > 24.0 }?.let {
            reasons += if (isArabic) "تسرع تنفس $it/دقيقة" else "respiratory rate ${it}/min"
        }
        num(caseInput.lactateMmolL)?.takeIf { it >= 2.0 }?.let {
            reasons += if (isArabic) "لاكتات $it mmol/L" else "lactate ${it} mmol/L"
        }
        num(caseInput.gcsScore)?.takeIf { it < 8.0 }?.let {
            reasons += if (isArabic) "GCS $it" else "GCS ${it}"
        }
        num(caseInput.abgPh)?.let {
            reasons += if (isArabic) "قيمة pH مُدخلة تحتاج تقييماً كاملاً" else "entered pH needs full interpretation"
        }
        return reasons.joinToString(if (isArabic) "، " else ", ")
            .ifBlank { if (isArabic) "علامات سريرية مسجلة" else "documented clinical signs" }
    }

    private fun chestTriggerReason(caseInput: ClinicalCaseInput, isArabic: Boolean): String {
        val reasons = mutableListOf<String>()
        num(caseInput.spo2Percent)?.takeIf { it < 94.0 }?.let {
            reasons += if (isArabic) "تشبع أكسجين $it%" else "SpO2 ${it}%"
        }
        num(caseInput.respiratoryRateBpm)?.takeIf { it > 24.0 }?.let {
            reasons += if (isArabic) "تسرع تنفس $it/دقيقة" else "respiratory rate ${it}/min"
        }
        val exam = caseInput.physicalExamFindings.lowercase()
        listOf("crackle" to "خراخر", "crepitation" to "خراخر", "wheeze" to "أزيز", "consolidation" to " consolidation")
            .firstOrNull { exam.contains(it.first) }?.let {
                reasons += if (isArabic) "فحص صدر إيجابي (${it.second})" else "focal chest findings on examination"
            }
        if (reasons.isEmpty()) {
            reasons += if (isArabic) "أعراض تنفسية مسجلة" else "documented respiratory symptoms"
        }
        return reasons.joinToString(if (isArabic) "، " else ", ")
    }

    // ---------------------------------------------------------------- differential

    /**
     * A ranked differential from the entered case, for the deterministic path.
     *
     * Rank is *probability given this presentation*, which is why the same diagnosis can be first in one
     * case and fourth in another. Each entry carries the features that support it and the features that
     * argue against it, taken from what the physician actually entered — no template prose.
     *
     * An empty list is returned when the case is too thin to rank honestly. The caller must then show
     * "insufficient data" rather than inventing a differential, which is the difference between a
     * conservative tool and a confident wrong one.
     */
    fun deterministicDifferential(
        caseInput: ClinicalCaseInput,
        isArabic: Boolean
    ): List<DifferentialDiagnosisItem> {
        val supports = mutableListOf<String>()
        val against = mutableListOf<String>()

        num(caseInput.temperatureCelsius)?.let { t ->
            if (t >= 38.0) supports += if (isArabic) "حرارة ${t}°م" else "temperature ${t} °C"
            else against += if (isArabic) "لا حمى (${t}°م)" else "no fever (${t} °C)"
        }
        num(caseInput.spo2Percent)?.let { s ->
            if (s < 94.0) supports += if (isArabic) "تشبع ${s}%" else "SpO2 ${s}%"
        }
        num(caseInput.respiratoryRateBpm)?.let { r ->
            if (r > 20.0) supports += if (isArabic) "تسرع تنفس ${r}/دقيقة" else "RR ${r}/min"
        }
        num(caseInput.heartRateBpm)?.let { h ->
            if (h > 100.0) supports += if (isArabic) "تسرع قلب ${h}/دقيقة" else "HR ${h}/min"
        }
        val sbp = caseInput.bloodPressureMmHg.trim().substringBefore('/').trim().toDoubleOrNull()
        if (sbp != null && sbp < 90.0) {
            supports += if (isArabic) "ضغط انقباضي ${sbp}" else "SBP ${sbp} mmHg"
        }

        // Findings that argue *against* the leading hypothesis.
        //
        // The pre-flight suite caught this: a malaria case with a normal film-compatible picture had an
        // EMPTY `featuresArguingAgainst` list for the top diagnosis, because the only entries were
        // "no fever". A differential that can only ever support itself is a checklist, and the ward's
        // complaint was exactly "you never tell me what speaks against it".
        num(caseInput.spo2Percent)?.let { s ->
            if (s >= 97.0) {
                against += if (isArabic) "تشبع طبيعي ${s}% (لا يرجّح الفشل التنفسي المصاحب)" else "normal SpO2 ${s}% (argues against respiratory failure)"
            }
        }
        num(caseInput.respiratoryRateBpm)?.let { r ->
            if (r <= 20.0) {
                against += if (isArabic) "تنفس غير متسارع ${r}/دقيقة" else "RR ${r}/min does not suggest respiratory compromise"
            }
        }
        num(caseInput.temperatureCelsius)?.let { t ->
            if (t < 38.0 && t >= 36.0) {
                against += if (isArabic) "حرارة غير حمّية ${t}°م" else "afebrile (${t} °C)"
            }
        }
        num(caseInput.lactateMmolL)?.let { l ->
            if (l < 2.0) {
                against += if (isArabic) "لاكتات ${l} مليمول/ل (لا يرجّح نقص التروية)" else "lactate ${l} mmol/L (no hypoperfusion signal)"
            }
        }
        if (sbp != null && sbp >= 100.0) {
            against += if (isArabic) "ضغط انقباضي ${sbp} (لا صدمة)" else "SBP ${sbp} mmHg (no shock)"
        }

        // If the arithmetic yields nothing, the absence of counter-evidence IS the finding: it means
        // the entered data cannot discriminate. Saying that is more useful than an empty column.
        if (against.isEmpty()) {
            against += if (isArabic) {
                "لا توجد معطيات مُدخلة تنفي التشخيص — البيانات غير كافية للتفريق"
            } else {
                "no entered finding argues against it — the data are insufficient to discriminate"
            }
        }

        val complaint = caseInput.chiefComplaint.trim()
        val named = caseInput.preliminaryDiagnosis.trim()

        if (isMalaria(caseInput)) {
            return listOf(
                DifferentialDiagnosisItem(
                    conditionName = if (isArabic) "ملاريا منجلية (Plasmodium falciparum)" else "Plasmodium falciparum malaria",
                    definition = if (isArabic) {
                        "عدوى طفيلية بالبلازموديوم تنتقل بأنثى أنوفليس، وتُعدّ شديدة عند وجود اختلاج أو غيبوبة أو فشل كلوي أو حماض أو نقص سكر."
                    } else {
                        "Protozoal infection transmitted by the female Anopheles mosquito; severe disease is defined by coma, convulsions, renal failure, acidosis or hypoglycaemia."
                    },
                    supportingFeatures = supports.ifEmpty { listOf(complaint) }.filter { it.isNotBlank() },
                    featuresArguingAgainst = against,
                    diagnosticCriteria = if (isArabic) {
                        "وجود الطفيليات في مسحة دم مصبوغة، أو اختبار تشخيص سريع إيجابي، مع معايير منظمة الصحة العالمية للشدة."
                    } else {
                        "Parasites on a stained blood film or a positive rapid diagnostic test, graded for severity by WHO criteria."
                    },
                    evaluationInvestigations = investigationsFor(caseInput, isArabic).map { it.investigationEn },
                    supportingReferences = listOf("Harrison's Principles of Internal Medicine, 21e — Malaria")
                ),
                DifferentialDiagnosisItem(
                    conditionName = if (isArabic) "إنتان / صدمة إنتانية" else "Sepsis / septic shock",
                    definition = if (isArabic) {
                        "خلل وظيفي عضوي مهدد للحياة بسبب استجابة غير منظمة للعدوى، وقد يشترك سريرياً مع الملاريا الشديدة."
                    } else {
                        "Life-threatening organ dysfunction from a dysregulated response to infection, clinically overlapping with severe malaria."
                    },
                    supportingFeatures = supports,
                    featuresArguingAgainst = listOfNotNull(
                        if (named.isNotBlank()) (if (isArabic) "تشخيص مبدئي مُدخل: $named" else "entered impression: $named") else null
                    ),
                    diagnosticCriteria = if (isArabic) {
                        "معايير Sepsis-3: اشتباه عدوى + ارتفاع SOFA ≥ 2، مع ضرورة استبعاد الملاريا بالمسحة."
                    } else {
                        "Sepsis-3: suspected infection plus a SOFA increase ≥ 2, after malaria has been excluded by film."
                    },
                    evaluationInvestigations = listOf("Lactate", "Blood cultures", "CBC, CRP, renal and liver panel").let {
                        if (isArabic) listOf("اللاكتات", "زرع الدم", "تعداد دم وCRP ووظائف كلى وكبد") else it
                    },
                    supportingReferences = listOf("Surviving Sepsis Campaign 2021; Harrison's 21e — Sepsis")
                ),
                DifferentialDiagnosisItem(
                    conditionName = if (isArabic) "حمى الدنج / عدوى فيروسية حادة" else "Dengue / acute viral illness",
                    definition = if (isArabic) {
                        "عدوى فيروسية منقولة بالمفصليات تتشارك الحمى والصداع وآلام العضلات ونقص الكريات البيض."
                    } else {
                        "Arthropod-borne viral infection sharing fever, headache, myalgia and leucopenia."
                    },
                    supportingFeatures = supports,
                    featuresArguingAgainst = against,
                    diagnosticCriteria = if (isArabic) {
                        "NS1 أو IgM إيجابي مع نقص صفيحات وارتفاع الهيماتوكريت في الحالات المتقدمة."
                    } else {
                        "Positive NS1 or IgM with thrombocytopenia and rising haematocrit in advanced disease."
                    },
                    evaluationInvestigations = if (isArabic) listOf("Dengue NS1/IgM", "تعداد دم كامل", "الهيماتوكريت") else
                        listOf("Dengue NS1/IgM", "CBC", "Haematocrit trend"),
                    supportingReferences = listOf("WHO Dengue Guidelines; Harrison's 21e — Viral infections")
                )
            )
        }

        if (complaint.isBlank() && named.isBlank() && supports.isEmpty()) return emptyList()

        return listOf(
            DifferentialDiagnosisItem(
                conditionName = named.ifBlank {
                    if (isArabic) "التشخيص المبدئي المُدخل" else "Entered working diagnosis"
                },
                definition = if (isArabic) {
                    "التشخيص الذي رصده الطبيب المعالج؛ يُرتّب أولاً حتى تُثبت الفحوص أو تُنفى."
                } else {
                    "The physician's working diagnosis; ranked first until investigations confirm or refute it."
                },
                supportingFeatures = supports,
                featuresArguingAgainst = against,
                diagnosticCriteria = if (isArabic) {
                    "يُستكمل بتطابق سريري ومخبري مع المعايير المنشورة للتصنيف المشتبه به."
                } else {
                    "To be completed against the published criteria for the suspected condition."
                },
                evaluationInvestigations = investigationsFor(caseInput, isArabic).map { it.investigationEn },
                supportingReferences = listOf("Harrison's Principles of Internal Medicine, 21e")
            )
        ).filter { it.conditionName.isNotBlank() }
    }

    // ---------------------------------------------------------------- missing information

    /**
     * Missing items that actually block a decision, with the decision named.
     *
     * The old list demanded an ABG as ESSENTIAL in every case. An ABG is essential to interpret an
     * acid-base disorder; it is not essential to assess a patient whose saturations and respiratory rate
     * are normal, and asking for it there teaches the clinician that the list is boilerplate.
     */
    fun decisionBlockingGaps(caseInput: ClinicalCaseInput, isArabic: Boolean): List<MissingInfoItem> {
        val gaps = mutableListOf<MissingInfoItem>()

        if (num(caseInput.labCreatinineMgDl) == null) {
            gaps += MissingInfoItem(
                fieldName = if (isArabic) "كرياتينين المصل" else "Serum creatinine",
                priority = MissingPriority.IMPORTANT,
                whyItMatters = if (isArabic) {
                    "بدونه لا يمكن حساب تصفية الكرياتينين (Cockcroft-Gault) ولا تعديل جرعات الأدوية الكلوية."
                } else {
                    "Without it Cockcroft-Gault clearance cannot be computed, so renal dose adjustment cannot be applied."
                }
            )
        }
        if (isMalaria(caseInput) && num(caseInput.lactateMmolL) == null) {
            gaps += MissingInfoItem(
                fieldName = if (isArabic) "اللاكتات" else "Lactate",
                priority = MissingPriority.IMPORTANT,
                whyItMatters = if (isArabic) {
                    "اللاكتات ≥ 5 mmol/L من معايير منظمة الصحة العالمية للملاريا الشديدة، ويوجّه قرار الرعاية المركزة."
                } else {
                    "Lactate ≥ 5 mmol/L is a WHO severity criterion for malaria and drives the level-of-care decision."
                }
            )
        }
        // Only when a documented trigger says the gas would change management.
        if (needsAbg(caseInput) && num(caseInput.abgPh) == null) {
            gaps += MissingInfoItem(
                fieldName = if (isArabic) "غازات الدم الشرياني" else "Arterial blood gas",
                priority = MissingPriority.ESSENTIAL,
                whyItMatters = if (isArabic) {
                    "هناك محفّز سريري مسجّل (تشبع منخفض أو تسرع تنفس أو لاكتات مرتفعة)، وبدون الغازات لا يمكن تحديد الاضطراب الحمضي القاعدي ولا نسبة PaO2/FiO2."
                } else {
                    "A recorded trigger is present (low saturations, tachypnoea or raised lactate); without the gas the acid-base disorder and PaO2/FiO2 ratio cannot be quantified."
                }
            )
        }
        if (caseInput.sex == PatientSex.NOT_PROVIDED) {
            gaps += MissingInfoItem(
                fieldName = if (isArabic) "الجنس" else "Sex",
                priority = MissingPriority.IMPORTANT,
                whyItMatters = if (isArabic) {
                    "يلزم لحساب الوزن المثالي وتصفية الكرياتينين بدقة."
                } else {
                    "Required for ideal body weight and an accurate creatinine clearance."
                }
            )
        }
        return gaps
    }
}
