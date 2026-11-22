package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.calculators.CalculatorHistoryEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.journalDataStore: DataStore<Preferences> by preferencesDataStore(name = "alanhar_prefs")

data class LocalAppPreferences(
    val language: String = "en",
    val themeMode: String = "system",
    val unpaywallEmail: String = "research@alanharhospital.org",
    val syncFrequencyHours: Int = 12,
    val lastSyncMillis: Long = 0L,
    val calculatorUnitSystem: String = "CONVENTIONAL",
    val favoriteCalculatorIds: Set<String> = emptySet(),
    val calculatorHistory: List<CalculatorHistoryEntry> = emptyList()
)

class PreferencesManager(private val context: Context) {

    private object Keys {
        val LANGUAGE = stringPreferencesKey("language")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val UNPAYWALL_EMAIL = stringPreferencesKey("unpaywall_email")
        val SYNC_FREQUENCY_HOURS = intPreferencesKey("sync_frequency_hours")
        val LAST_SYNC_MILLIS = longPreferencesKey("last_sync_millis")
        val CALCULATOR_UNIT_SYSTEM = stringPreferencesKey("calculator_unit_system")
        val FAVORITE_CALCULATORS = stringSetPreferencesKey("favorite_calculators")
        val CALCULATOR_HISTORY_JSON = stringPreferencesKey("calculator_history_json")
    }

    val preferencesFlow: Flow<LocalAppPreferences> = context.journalDataStore.data.map { prefs ->
        LocalAppPreferences(
            language = prefs[Keys.LANGUAGE] ?: "en",
            themeMode = prefs[Keys.THEME_MODE] ?: "system",
            unpaywallEmail = prefs[Keys.UNPAYWALL_EMAIL] ?: "research@alanharhospital.org",
            syncFrequencyHours = prefs[Keys.SYNC_FREQUENCY_HOURS] ?: 12,
            lastSyncMillis = prefs[Keys.LAST_SYNC_MILLIS] ?: 0L,
            calculatorUnitSystem = prefs[Keys.CALCULATOR_UNIT_SYSTEM] ?: "CONVENTIONAL",
            favoriteCalculatorIds = prefs[Keys.FAVORITE_CALCULATORS] ?: emptySet(),
            calculatorHistory = decodeHistory(prefs[Keys.CALCULATOR_HISTORY_JSON].orEmpty())
        )
    }

    suspend fun setLanguage(language: String) {
        context.journalDataStore.edit { it[Keys.LANGUAGE] = language }
    }

    suspend fun setThemeMode(mode: String) {
        context.journalDataStore.edit { it[Keys.THEME_MODE] = mode }
    }

    suspend fun setUnpaywallEmail(email: String) {
        context.journalDataStore.edit { it[Keys.UNPAYWALL_EMAIL] = email.trim() }
    }

    suspend fun setSyncFrequencyHours(hours: Int) {
        context.journalDataStore.edit { it[Keys.SYNC_FREQUENCY_HOURS] = hours.coerceIn(1, 168) }
    }

    suspend fun setLastSyncMillis(millis: Long) {
        context.journalDataStore.edit { it[Keys.LAST_SYNC_MILLIS] = millis }
    }

    suspend fun setCalculatorUnitSystem(systemName: String) {
        context.journalDataStore.edit { it[Keys.CALCULATOR_UNIT_SYSTEM] = systemName }
    }

    suspend fun toggleFavoriteCalculator(calculatorId: String) {
        context.journalDataStore.edit { prefs ->
            val current = prefs[Keys.FAVORITE_CALCULATORS] ?: emptySet()
            prefs[Keys.FAVORITE_CALCULATORS] = if (calculatorId in current) {
                current - calculatorId
            } else {
                current + calculatorId
            }
        }
    }

    suspend fun addCalculatorHistory(entry: CalculatorHistoryEntry) {
        context.journalDataStore.edit { prefs ->
            val existing = decodeHistory(prefs[Keys.CALCULATOR_HISTORY_JSON].orEmpty())
            val updated = (listOf(entry) + existing).take(20)
            prefs[Keys.CALCULATOR_HISTORY_JSON] = encodeHistory(updated)
        }
    }

    suspend fun clearCalculatorHistory() {
        context.journalDataStore.edit { prefs ->
            prefs.remove(Keys.CALCULATOR_HISTORY_JSON)
        }
    }

    private fun encodeHistory(entries: List<CalculatorHistoryEntry>): String {
        val arr = JSONArray()
        entries.take(20).forEach { e ->
            arr.put(
                JSONObject().apply {
                    put("calculatorId", e.calculatorId)
                    put("abbreviation", e.abbreviation)
                    put("nameEn", e.nameEn)
                    put("nameAr", e.nameAr)
                    put("resultSummary", e.resultSummary)
                    put("unitSystem", e.unitSystem)
                    put("timestampMillis", e.timestampMillis)
                }
            )
        }
        return arr.toString()
    }

    private fun decodeHistory(raw: String): List<CalculatorHistoryEntry> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(
                        CalculatorHistoryEntry(
                            calculatorId = obj.optString("calculatorId"),
                            abbreviation = obj.optString("abbreviation"),
                            nameEn = obj.optString("nameEn"),
                            nameAr = obj.optString("nameAr"),
                            resultSummary = obj.optString("resultSummary"),
                            unitSystem = obj.optString("unitSystem"),
                            timestampMillis = obj.optLong("timestampMillis")
                        )
                    )
                }
            }.take(20)
        }.getOrDefault(emptyList())
    }
}
