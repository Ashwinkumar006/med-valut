package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.EnvironmentSector
import com.example.domain.model.MedicationItem
import com.example.domain.model.MedicationStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.vaultDataStore: DataStore<Preferences> by preferencesDataStore(name = "medvault_prefs")

data class VaultPreferencesState(
    val selectedSector: EnvironmentSector = EnvironmentSector.SPACE,
    val stationName: String = "Orbital Cryo-Bay 01",
    val offlineEdgeOnly: Boolean = false,
    val alertsEnabled: Boolean = true,
    val defaultLeadDays: Long = 30L
)

data class CachedAlertMed(
    val id: String,
    val name: String,
    val sector: String,
    val expirationText: String,
    val expiryEpochMs: Long,
    val alertLeadDays: Long
)

class VaultPreferences(context: Context) {
    private val dataStore = context.applicationContext.vaultDataStore

    val state: Flow<VaultPreferencesState> = dataStore.data.map { prefs ->
        VaultPreferencesState(
            selectedSector = EnvironmentSector.fromRaw(prefs[KEY_SECTOR]),
            stationName = prefs[KEY_STATION_NAME] ?: "Orbital Cryo-Bay 01",
            offlineEdgeOnly = prefs[KEY_OFFLINE_EDGE_ONLY] ?: false,
            alertsEnabled = prefs[KEY_ALERTS_ENABLED] ?: true,
            defaultLeadDays = prefs[KEY_LEAD_DAYS] ?: 30L
        )
    }

    suspend fun setSelectedSector(sector: EnvironmentSector) {
        dataStore.edit { prefs ->
            prefs[KEY_SECTOR] = sector.name
            prefs[KEY_STATION_NAME] = "${sector.displayName} Vault"
            prefs[KEY_LEAD_DAYS] = sector.defaultAlertLeadDays
        }
    }

    suspend fun setStationName(name: String) {
        dataStore.edit { it[KEY_STATION_NAME] = name.trim().take(80) }
    }

    suspend fun setOfflineEdgeOnly(enabled: Boolean) {
        dataStore.edit { it[KEY_OFFLINE_EDGE_ONLY] = enabled }
    }

    suspend fun setAlertsEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_ALERTS_ENABLED] = enabled }
    }

    suspend fun setDefaultLeadDays(days: Long) {
        dataStore.edit { it[KEY_LEAD_DAYS] = days.coerceIn(1L, 365L) }
    }

    suspend fun cacheMedicationsForOfflineWorker(items: List<MedicationItem>) {
        val array = JSONArray()
        items.filter {
            val st = it.storedStatusEnum()
            st != MedicationStatus.CONSUMED && st != MedicationStatus.QUARANTINED
        }.forEach { item ->
            array.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("name", item.name)
                    put("sector", item.sector)
                    put("expirationText", item.expirationText)
                    put("expiryEpochMs", item.expiryEpochMs)
                    put("alertLeadDays", item.alertLeadDays)
                }
            )
        }
        dataStore.edit { it[KEY_CACHED_MEDS] = array.toString() }
    }

    suspend fun readCachedMedicationsForWorker(): List<CachedAlertMed> {
        val raw = dataStore.data.first()[KEY_CACHED_MEDS] ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        CachedAlertMed(
                            id = obj.optString("id"),
                            name = obj.optString("name"),
                            sector = obj.optString("sector"),
                            expirationText = obj.optString("expirationText"),
                            expiryEpochMs = obj.optLong("expiryEpochMs"),
                            alertLeadDays = obj.optLong("alertLeadDays", 30L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private companion object {
        val KEY_SECTOR = stringPreferencesKey("selected_sector")
        val KEY_STATION_NAME = stringPreferencesKey("station_name")
        val KEY_OFFLINE_EDGE_ONLY = booleanPreferencesKey("offline_edge_only")
        val KEY_ALERTS_ENABLED = booleanPreferencesKey("alerts_enabled")
        val KEY_LEAD_DAYS = longPreferencesKey("default_lead_days")
        val KEY_CACHED_MEDS = stringPreferencesKey("cached_meds_json")
    }
}
