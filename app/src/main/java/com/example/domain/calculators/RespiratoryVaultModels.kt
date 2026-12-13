package com.example.domain.calculators

/**
 * The 8 clinical domains in `respiratory_care_calculators_vault.json`.
 */
enum class RespiratoryVaultCategory(
    val key: String,
    val titleAr: String,
    val titleEn: String,
    val shortChipAr: String,
    val shortChipEn: String
) {
    VENT_MECH(
        key = "VENT_MECH",
        titleAr = "ميكانيكا الرئة والمنفسة",
        titleEn = "Ventilator Mechanics",
        shortChipAr = "ميكانيكا المنفسة",
        shortChipEn = "Ventilator Mechanics"
    ),
    OXYGENATION(
        key = "OXYGENATION",
        titleAr = "الأكسجة والتبادل الغازي والتحويلة",
        titleEn = "Oxygenation & Shunt",
        shortChipAr = "الأكسجة",
        shortChipEn = "Oxygenation"
    ),
    ABG_VENT(
        key = "ABG_VENT",
        titleAr = "التهوية وغازات الدم والتوازن الحمضي",
        titleEn = "ABG & Ventilation",
        shortChipAr = "غازات الدم",
        shortChipEn = "ABG & Vent"
    ),
    HEMODYNAMICS(
        key = "HEMODYNAMICS",
        titleAr = "ديناميكا الدم ونقل الأكسجين",
        titleEn = "Hemodynamics & DO2/VO2",
        shortChipAr = "ديناميكا الدم",
        shortChipEn = "Hemodynamics"
    ),
    WEANING(
        key = "WEANING",
        titleAr = "معايير الفطام ونزع الأنبوب الرغامي",
        titleEn = "Weaning & Extubation",
        shortChipAr = "الفطام",
        shortChipEn = "Weaning"
    ),
    PFT(
        key = "PFT",
        titleAr = "اختبارات وظائف الرئة والحجوم والسعات",
        titleEn = "PFT & Lung Volumes",
        shortChipAr = "وظائف الرئة",
        shortChipEn = "PFT"
    ),
    NEO_PED(
        key = "NEO_PED",
        titleAr = "العناية التنفسية للأطفال وحديثي الولادة",
        titleEn = "Neonatal & Pediatric",
        shortChipAr = "حديثي الولادة والأطفال",
        shortChipEn = "Neonatal & Ped"
    ),
    O2_EQUIP(
        key = "O2_EQUIP",
        titleAr = "أسطوانات الأكسجين والرطوبة وقوانين الغازات",
        titleEn = "Cylinders & Gas Laws",
        shortChipAr = "الأسطوانات وقوانين الغازات",
        shortChipEn = "Cylinders & Laws"
    );

    companion object {
        fun fromKey(raw: String): RespiratoryVaultCategory? {
            val cleaned = raw.trim().uppercase()
            return entries.firstOrNull { it.key == cleaned }
        }
    }
}

data class RespiratoryVaultJsonEntry(
    val id: String,
    val nameAr: String,
    val formula: String,
    val category: String,
    val categoryAr: String,
    val unit: String,
    val clinicalImportance: String
)

data class RespiratoryVaultSummary(
    val vaultName: String = "Complete Master Respiratory Care Calculations Vault",
    val sourceReference: String = "respiratory care calculations.pdf",
    val totalRawCount: Int = 0,
    val deduplicatedExistingCount: Int = 0,
    val newlyAddedCount: Int = 0
)

/**
 * Unified deduplicated calculator item displayed in the Calculators screen.
 * Existing calculators in [MedicalCalculatorRegistry] are enriched in place (no duplicate cards);
 * new calculators from the Respiratory Care Vault appear cleanly alongside them.
 */
data class UnifiedCalculatorItem(
    val definition: CalculatorDefinition,
    val respiratoryCategory: RespiratoryVaultCategory?,
    val isFromRespiratoryVault: Boolean,
    val isNewFromVault: Boolean,
    val matchedVaultIds: List<String>,
    val clinicalImportanceAr: String,
    val clinicalImportanceEn: String,
    val normalRangeAr: String,
    val normalRangeEn: String,
    val outputUnit: String,
    val searchAliases: List<String> = emptyList()
)
