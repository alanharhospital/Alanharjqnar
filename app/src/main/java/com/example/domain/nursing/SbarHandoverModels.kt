package com.example.domain.nursing

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class SbarAcuityLevel(val labelEn: String, val labelAr: String) {
    ROUTINE("Routine / Stable", "روتيني / مستقر"),
    WATCH("Watch / Close Monitoring", "مراقبة لصيقة"),
    URGENT("Urgent Escalation", "تصعيد عاجل"),
    CRITICAL("Critical / Unstable", "حرج / غير مستقر")
}

/**
 * De-identified SBAR clinical handover item for nursing and respiratory shift transitions.
 */
data class SbarPatientHandoverItem(
    val id: String,
    val patientCodeOrBed: String,
    val unitName: String = "",
    val acuityLevel: SbarAcuityLevel = SbarAcuityLevel.ROUTINE,
    val situation: String,
    val background: String,
    val assessment: String,
    val recommendation: String,
    val outgoingNurseName: String,
    val incomingNurseName: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = createdAtMillis,
    val acknowledgedAtMillis: Long? = null
)

fun SbarPatientHandoverItem.formatToClinicalReport(): String {
    val dateFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
    val createdStr = dateFmt.format(Date(createdAtMillis))
    val updatedStr = dateFmt.format(Date(updatedAtMillis))
    val ackStr = acknowledgedAtMillis?.let { dateFmt.format(Date(it)) } ?: "Pending"

    return buildString {
        appendLine("AL-ANHAR CLINICAL SBAR HANDOVER REPORT (DE-IDENTIFIED)")
        appendLine("Case / Bed Code: ${patientCodeOrBed.ifBlank { "Unspecified" }}")
        if (unitName.isNotBlank()) {
            appendLine("Unit: $unitName")
        }
        appendLine("Acuity: ${acuityLevel.labelEn}")
        appendLine("Created: $createdStr | Updated: $updatedStr")
        appendLine()
        appendLine("S - SITUATION")
        appendLine(situation.ifBlank { "Not documented." })
        appendLine()
        appendLine("B - BACKGROUND")
        appendLine(background.ifBlank { "Not documented." })
        appendLine()
        appendLine("A - ASSESSMENT")
        appendLine(assessment.ifBlank { "Not documented." })
        appendLine()
        appendLine("R - RECOMMENDATION")
        appendLine(recommendation.ifBlank { "Not documented." })
        appendLine()
        appendLine("HANDOVER SIGNATURES")
        appendLine("Outgoing Clinician: ${outgoingNurseName.ifBlank { "Unsigned" }}")
        appendLine("Incoming Clinician: ${incomingNurseName.ifBlank { "Pending" }} (Acknowledged: $ackStr)")
    }.trimEnd()
}
