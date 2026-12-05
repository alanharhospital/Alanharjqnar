package com.example.core.i18n

/**
 * Dedicated bilingual (Arabic/English) string repository for Reference Calculators
 * (`alanhar_calculators.json`) and ICU Drug Vault (`alanhar_drugs.json`) integrations.
 * Keeps `AppStrings.kt` 100% untouched per SHA-256 protection policy.
 */
data class ReferenceClinicalStrings(
    val verifiedCitationPrefix: String,
    val pageLabelPrefix: String,
    val referenceFormulaVaultTitle: String,
    val referenceFormulaVaultSubtitle: String,
    val keyInteractiveFormulasHeader: String,
    val openInteractiveCalculatorLabel: String,
    val browseExtractedFormulasLabel: String,
    val hideExtractedFormulasLabel: String,
    val extractedFormulasCountBadge: String,
    val formulaSnippetLabel: String,
    val textbookExcerptLabel: String,
    val authorityTierHandbookBadge: String,
    val authorityTierMarinoBadge: String,
    val authorityTierSpecializedBadge: String,
    val weightBasedDosageEngineTitle: String,
    val weightBasedDosageEngineSubtitle: String,
    val patientWeightKgLabel: String,
    val computedTotalSingleDoseLabel: String,
    val computedLoadingBolusLabel: String,
    val computedContinuousInfusionLabel: String,
    val rateMlPerHrLabel: String,
    val rateMgPerKgPerHrLabel: String,
    val rateMcgPerKgPerMinLabel: String,
    val structuredProfileHeader: String,
    val genericNameLabel: String,
    val primaryIndicationsLabel: String,
    val standardAndLoadingDoseLabel: String,
    val infusionAndTitrationLabel: String,
    val criticalWarningsLabel: String,
    val sourceCitationLabel: String,
    val referenceFormulasCategoryChip: String,
    val inlineLiveCalculationHeader: String,
    val harrisonVaultChip: String = "Harrison Vault",
    val diagnosticTreatmentProtocolsChip: String = "Diagnostic & Treatment Protocols",
    val allClinicalVaultChip: String = "All Clinical Vault",
    val cachedClinicalContentBadge: String = "Cached Clinical Content",
    val harrisonSectionHeader: String = "Harrison's Internal Medicine & Master Clinical Knowledge Vault (Offline)",
    val tapToExpandPearl: String = "Tap to expand full clinical pearl",
    val tapToCollapsePearl: String = "Tap to collapse summary",
    val openInReaderLabel: String = "Open & Discuss",
    val noMatchingPearlsLabel: String = "No matching entries found in the offline clinical knowledge vault."
) {
    fun formatCitationBadge(bookTitle: String, pageNumber: Int): String {
        val cleanBook = bookTitle.trim().ifEmpty { "Handbook / Marino" }
        return if (pageNumber > 0) {
            "$verifiedCitationPrefix $cleanBook - $pageLabelPrefix $pageNumber"
        } else {
            "$verifiedCitationPrefix $cleanBook"
        }
    }
}

object ReferenceClinicalStringsProvider {

    private val arabic = ReferenceClinicalStrings(
        verifiedCitationPrefix = "مرجع موثق:",
        pageLabelPrefix = "صـ",
        referenceFormulaVaultTitle = "خزينة المعادلات المرجعية الموثقة (Handbook • Marino • Egan's)",
        referenceFormulaVaultSubtitle = "معادلات الحساب التفاعلي المباشر مع توثيق الكتاب ورقم الصفحة الدقيق",
        keyInteractiveFormulasHeader = "المعادلات السريرية الأساسية (حساب تفاعلي فوري)",
        openInteractiveCalculatorLabel = "فتح الحاسبة التفاعلية",
        browseExtractedFormulasLabel = "استعراض مقتطفات المعادلات المرجعية المستخرجة",
        hideExtractedFormulasLabel = "إخفاء المقتطفات المرجعية",
        extractedFormulasCountBadge = "مرجع مستخرج",
        formulaSnippetLabel = "المعادلة المستخرجة:",
        textbookExcerptLabel = "النص المرجعي الموثق:",
        authorityTierHandbookBadge = "أولوية مرجعية 1: Handbook of Drugs in Intensive Care",
        authorityTierMarinoBadge = "أولوية مرجعية 2: Marino's The ICU Book",
        authorityTierSpecializedBadge = "أولوية مرجعية 3: مراجع علم الأدوية التخصصية",
        weightBasedDosageEngineTitle = "محرك الجرعات والتسريب الوريدي الحي حسب الوزن (kg)",
        weightBasedDosageEngineSubtitle = "أدخل وزن المريض لحساب الجرعة الكلية، جرعة التحميل (Bolus)، ومعدل التسريب المستمر (ml/hr • mg/kg/hr • mcg/kg/min)",
        patientWeightKgLabel = "وزن المريض (كجم / kg)",
        computedTotalSingleDoseLabel = "الجرعة القياسية المحسوبة حسب الوزن:",
        computedLoadingBolusLabel = "جرعة التحميل / الدفعة الوريدية (Bolus):",
        computedContinuousInfusionLabel = "معدل التسريب الوريدي المستمر:",
        rateMlPerHrLabel = "معدل المضخة (ml/hr):",
        rateMgPerKgPerHrLabel = "معدل الجرعة (mg/kg/hr):",
        rateMcgPerKgPerMinLabel = "معدل التسريب الدقيق (mcg/kg/min):",
        structuredProfileHeader = "الملف الدوائي المهيكل للعناية المركزة",
        genericNameLabel = "الاسم العلمي (Generic Name):",
        primaryIndicationsLabel = "الاستطبابات السريرية الأساسية:",
        standardAndLoadingDoseLabel = "الجرعة القياسية وجرعة التحميل:",
        infusionAndTitrationLabel = "بروتوكول التسريب والتدرج (Titration):",
        criticalWarningsLabel = "التحذيرات الحرجة وموانع الاستعمال:",
        sourceCitationLabel = "المرجع العلمي ورقم الصفحة:",
        referenceFormulasCategoryChip = "معادلات وحاسبات المراجع",
        inlineLiveCalculationHeader = "الحساب التفاعلي المباشر للمؤشرات السريرية (Static/Dynamic Compliance • PaO2/FiO2 • ΔP • Anion Gap • MAP)",
        harrisonVaultChip = "هاريسون للباطنية",
        diagnosticTreatmentProtocolsChip = "التشخيص والمعالجة",
        allClinicalVaultChip = "كل الخزينة السريرية",
        cachedClinicalContentBadge = "محتوى سريري مخزَّن",
        harrisonSectionHeader = "موسوعة هاريسون للطب الباطني والخزينة السريرية الموحدة (دون اتصال)",
        tapToExpandPearl = "اضغط لعرض النص السريري الكامل",
        tapToCollapsePearl = "اضغط لطي الملخص",
        openInReaderLabel = "فتح ومناقشة",
        noMatchingPearlsLabel = "لا توجد نتائج مطابقة في الخزينة السريرية الموحدة لهذا البحث."
    )

    private val english = ReferenceClinicalStrings(
        verifiedCitationPrefix = "مرجع موثق:",
        pageLabelPrefix = "صـ",
        referenceFormulaVaultTitle = "Verified Reference Formula Vault (Handbook • Marino • Egan's)",
        referenceFormulaVaultSubtitle = "Live interactive clinical calculators paired with exact textbook and page citations",
        keyInteractiveFormulasHeader = "Core Clinical Formulas (Live Interactive Calculation)",
        openInteractiveCalculatorLabel = "Open Interactive Calculator",
        browseExtractedFormulasLabel = "Browse Extracted Reference Formula Snippets",
        hideExtractedFormulasLabel = "Hide Reference Snippets",
        extractedFormulasCountBadge = "extracted references",
        formulaSnippetLabel = "Extracted Formula:",
        textbookExcerptLabel = "Verified Reference Excerpt:",
        authorityTierHandbookBadge = "Authority Tier 1: Handbook of Drugs in Intensive Care",
        authorityTierMarinoBadge = "Authority Tier 2: Marino's The ICU Book",
        authorityTierSpecializedBadge = "Authority Tier 3: Specialized Pharmacology Guides",
        weightBasedDosageEngineTitle = "Live Weight-Based Dosage, Bolus & Infusion Engine",
        weightBasedDosageEngineSubtitle = "Enter patient weight (kg) to compute total dose, bolus/loading dose, and continuous infusion rates (ml/hr • mg/kg/hr • mcg/kg/min)",
        patientWeightKgLabel = "Patient Weight (kg)",
        computedTotalSingleDoseLabel = "Weight-Based Standard Dose:",
        computedLoadingBolusLabel = "Loading / IV Bolus Dose:",
        computedContinuousInfusionLabel = "Continuous Infusion Rates:",
        rateMlPerHrLabel = "Pump Rate (ml/hr):",
        rateMgPerKgPerHrLabel = "Mass Rate (mg/kg/hr):",
        rateMcgPerKgPerMinLabel = "Micro-Infusion Rate (mcg/kg/min):",
        structuredProfileHeader = "Structured ICU Clinical Profile",
        genericNameLabel = "Generic Name:",
        primaryIndicationsLabel = "Primary Clinical Indications:",
        standardAndLoadingDoseLabel = "Standard & Loading Dose:",
        infusionAndTitrationLabel = "Infusion & Titration Protocol:",
        criticalWarningsLabel = "Critical Warnings & Precautions:",
        sourceCitationLabel = "Source Reference & Page:",
        referenceFormulasCategoryChip = "Reference Formulas",
        inlineLiveCalculationHeader = "Inline Live Interactive Calculator (Static/Dynamic Compliance • PaO2/FiO2 • ΔP • Anion Gap • MAP)",
        harrisonVaultChip = "Harrison Vault",
        diagnosticTreatmentProtocolsChip = "Diagnostic & Treatment Protocols",
        allClinicalVaultChip = "All Clinical Vault",
        cachedClinicalContentBadge = "Cached Clinical Content",
        harrisonSectionHeader = "Harrison's Internal Medicine & Master Clinical Knowledge Vault (Offline)",
        tapToExpandPearl = "Tap to expand full clinical pearl",
        tapToCollapsePearl = "Tap to collapse summary",
        openInReaderLabel = "Open & Discuss",
        noMatchingPearlsLabel = "No matching entries found in the offline clinical knowledge vault."
    )

    fun get(isArabic: Boolean): ReferenceClinicalStrings = if (isArabic) arabic else english
}
