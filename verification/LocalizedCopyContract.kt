// Regression guard for the CI failures fixed in `fix(ci): resolve two unresolved references`.
//
// Both defects were structural, not typographical:
//   * AiCaseFailoverOrchestrator used ClinicalTopicFamily without importing it (declared in
//     com.example.core.clinical, not com.example.domain.clinical.model as first assumed);
//   * medicalUpdatesCopy() passed offlineBanner/offlineBadge/offlineEmptyNotice to a data class
//     that had no such fields.
// This file compiles the strings file on its own and asserts the contract the rest of the
// app (and ClinicalAndSearchUnitTest) depends on.

import com.example.ui.updates.medicalUpdatesCopy
fun main() {
    var fail = 0
    fun check(name: String, cond: Boolean, got: String) {
        if (!cond) { fail++; println("FAIL $name -> [$got]") }
    }
    val ar = medicalUpdatesCopy(true)
    val en = medicalUpdatesCopy(false)
    // mirrors ClinicalAndSearchUnitTest:861-863 exactly
    check("AR offlineBanner",
        ar.offlineBanner == "عرض المحتوى المحلي المعتمد أوفلاين (المزامنة مع الإنترنت غير متاحة حالياً)",
        ar.offlineBanner)
    check("EN offlineBanner contains 'offline'", en.offlineBanner.contains("offline"), en.offlineBanner)
    check("AR badge", ar.offlineBadge == "أوفلاين", ar.offlineBadge)
    check("EN badge", en.offlineBadge == "OFFLINE", en.offlineBadge)
    check("AR empty non-blank", ar.offlineEmptyNotice.isNotBlank(), ar.offlineEmptyNotice)
    check("EN empty non-blank", en.offlineEmptyNotice.isNotBlank(), en.offlineEmptyNotice)
    check("isArabic flags", ar.isArabic && !en.isArabic, "${ar.isArabic}/${en.isArabic}")
    println(if (fail == 0) "COPY CONTRACT PASSED (7/7)" else "COPY CONTRACT FAILED ($fail)")
    if (fail != 0) throw IllegalStateException("contract broken")
}
