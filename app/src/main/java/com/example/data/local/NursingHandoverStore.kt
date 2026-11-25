package com.example.data.local

import android.content.Context
import android.content.SharedPreferences
import com.example.domain.nursing.SbarAcuityLevel
import com.example.domain.nursing.SbarPatientHandoverItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Offline local store for de-identified SBAR shift handover records backed by SharedPreferences/JSON.
 */
class NursingHandoverStore internal constructor(
    private val prefs: SharedPreferences
) {
    constructor(context: Context) : this(
        (context.applicationContext ?: context).getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    )

    private val lock = Any()
    private val _handovers = MutableStateFlow(loadPersisted())
    val handovers: StateFlow<List<SbarPatientHandoverItem>> = _handovers.asStateFlow()

    fun getAll(): List<SbarPatientHandoverItem> = _handovers.value

    fun getById(id: String): SbarPatientHandoverItem? {
        val cleanId = id.trim()
        if (cleanId.isEmpty()) return null
        return _handovers.value.firstOrNull { it.id == cleanId }
    }

    fun upsert(item: SbarPatientHandoverItem): SbarPatientHandoverItem {
        synchronized(lock) {
            val now = System.currentTimeMillis()
            val resolvedId = item.id.trim().ifEmpty { UUID.randomUUID().toString() }
            val current = _handovers.value.toMutableList()
            val existingIdx = current.indexOfFirst { it.id == resolvedId }
            val normalized = if (existingIdx >= 0) {
                item.copy(
                    id = resolvedId,
                    createdAtMillis = current[existingIdx].createdAtMillis,
                    updatedAtMillis = now
                )
            } else {
                item.copy(
                    id = resolvedId,
                    createdAtMillis = if (item.createdAtMillis > 0L) item.createdAtMillis else now,
                    updatedAtMillis = now
                )
            }
            if (existingIdx >= 0) {
                current[existingIdx] = normalized
            } else {
                current.add(0, normalized)
            }
            val sorted = current.sortedByDescending { it.updatedAtMillis }
            persistLocked(sorted)
            return normalized
        }
    }

    fun acknowledge(
        id: String,
        incomingNurseName: String,
        timestampMillis: Long = System.currentTimeMillis()
    ): Boolean {
        val cleanId = id.trim()
        if (cleanId.isEmpty()) return false
        synchronized(lock) {
            val current = _handovers.value.toMutableList()
            val idx = current.indexOfFirst { it.id == cleanId }
            if (idx < 0) return false
            val existing = current[idx]
            current[idx] = existing.copy(
                incomingNurseName = incomingNurseName.trim(),
                acknowledgedAtMillis = timestampMillis,
                updatedAtMillis = timestampMillis
            )
            persistLocked(current.sortedByDescending { it.updatedAtMillis })
            return true
        }
    }

    fun delete(id: String): Boolean {
        val cleanId = id.trim()
        if (cleanId.isEmpty()) return false
        synchronized(lock) {
            val current = _handovers.value
            val updated = current.filterNot { it.id == cleanId }
            if (updated.size == current.size) return false
            persistLocked(updated)
            return true
        }
    }

    fun clearAll() {
        synchronized(lock) {
            prefs.edit().remove(KEY_HANDOVERS_JSON).apply()
            _handovers.value = emptyList()
        }
    }

    private fun persistLocked(items: List<SbarPatientHandoverItem>) {
        val snapshot = items.toList()
        prefs.edit().putString(KEY_HANDOVERS_JSON, encodeJson(snapshot)).apply()
        _handovers.value = snapshot
    }

    private fun loadPersisted(): List<SbarPatientHandoverItem> {
        val raw = prefs.getString(KEY_HANDOVERS_JSON, null).orEmpty()
        if (raw.isBlank()) return emptyList()
        return decodeJson(raw)
    }

    private fun encodeJson(items: List<SbarPatientHandoverItem>): String {
        val arr = JSONArray()
        items.forEach { item ->
            val obj = JSONObject().apply {
                put("id", item.id)
                put("patientCodeOrBed", item.patientCodeOrBed)
                put("unitName", item.unitName)
                put("acuityLevel", item.acuityLevel.name)
                put("situation", item.situation)
                put("background", item.background)
                put("assessment", item.assessment)
                put("recommendation", item.recommendation)
                put("outgoingNurseName", item.outgoingNurseName)
                put("incomingNurseName", item.incomingNurseName)
                put("createdAtMillis", item.createdAtMillis)
                put("updatedAtMillis", item.updatedAtMillis)
                if (item.acknowledgedAtMillis != null) {
                    put("acknowledgedAtMillis", item.acknowledgedAtMillis)
                } else {
                    put("acknowledgedAtMillis", JSONObject.NULL)
                }
            }
            arr.put(obj)
        }
        return arr.toString()
    }

    private fun decodeJson(raw: String): List<SbarPatientHandoverItem> {
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    if (id.isEmpty()) continue
                    val acuityName = obj.optString("acuityLevel", SbarAcuityLevel.ROUTINE.name)
                    val acuity = SbarAcuityLevel.entries.firstOrNull { it.name == acuityName }
                        ?: SbarAcuityLevel.ROUTINE
                    val ackMillis = if (obj.isNull("acknowledgedAtMillis")) {
                        null
                    } else {
                        obj.optLong("acknowledgedAtMillis", 0L).takeIf { it > 0L }
                    }
                    add(
                        SbarPatientHandoverItem(
                            id = id,
                            patientCodeOrBed = obj.optString("patientCodeOrBed"),
                            unitName = obj.optString("unitName"),
                            acuityLevel = acuity,
                            situation = obj.optString("situation"),
                            background = obj.optString("background"),
                            assessment = obj.optString("assessment"),
                            recommendation = obj.optString("recommendation"),
                            outgoingNurseName = obj.optString("outgoingNurseName"),
                            incomingNurseName = obj.optString("incomingNurseName"),
                            createdAtMillis = obj.optLong("createdAtMillis", 0L),
                            updatedAtMillis = obj.optLong("updatedAtMillis", 0L),
                            acknowledgedAtMillis = ackMillis
                        )
                    )
                }
            }.sortedByDescending { it.updatedAtMillis }
        }.getOrDefault(emptyList())
    }

    companion object {
        internal const val PREFS_NAME = "alanhar_nursing_handovers_prefs"
        private const val KEY_HANDOVERS_JSON = "sbar_handovers_json"
    }
}
