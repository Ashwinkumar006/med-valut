package com.example.ui.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firestore.MedVaultRepository
import com.example.data.firestore.SnapshotSyncStatus
import com.example.data.notifications.ExpirationAlertManager
import com.example.data.preferences.VaultPreferences
import com.example.data.preferences.VaultPreferencesState
import com.example.data.sensors.HardwareSensorMonitor
import com.example.data.sensors.LiveTelemetryState
import com.example.data.sensors.TelemetryEvaluation
import com.example.domain.model.DetectionSource
import com.example.domain.model.EnvironmentSector
import com.example.domain.model.MedicationItem
import com.example.domain.model.MedicationStatus
import com.example.domain.model.SyncMetadataState
import com.example.domain.model.TelemetrySnapshot
import com.example.domain.model.UiState
import com.example.domain.model.VaultStation
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MedVaultViewModel(
    private val repository: MedVaultRepository,
    private val sensorMonitor: HardwareSensorMonitor,
    private val preferences: VaultPreferences,
    private val appContext: Context,
    val currentUserId: String
) : ViewModel() {

    private val _syncStatus = MutableStateFlow(SnapshotSyncStatus(isFromCache = true, hasPendingWrites = false))
    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toastEvents: SharedFlow<String> = _toastEvents.asSharedFlow()

    private val _isMutating = MutableStateFlow(false)
    val isMutating: StateFlow<Boolean> = _isMutating.asStateFlow()

    val preferencesState: StateFlow<VaultPreferencesState> = preferences.state
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = VaultPreferencesState()
        )

    val liveTelemetry: StateFlow<LiveTelemetryState> = sensorMonitor.telemetry

    val medicationsState: StateFlow<UiState<List<MedicationItem>>> = repository.observeMedications()
        .map<Pair<List<MedicationItem>, SnapshotSyncStatus>, UiState<List<MedicationItem>>> { (items, sync) ->
            _syncStatus.value = sync
            viewModelScope.launch {
                preferences.cacheMedicationsForOfflineWorker(items)
            }
            UiState.Success(items)
        }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing medications", rootError)
            emit(UiState.Error(rootError.localizedMessage ?: "Failed to load medication vault"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val telemetryHistoryState: StateFlow<UiState<List<TelemetrySnapshot>>> =
        repository.observeTelemetrySnapshots()
            .map<List<TelemetrySnapshot>, UiState<List<TelemetrySnapshot>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing telemetry history", rootError)
                emit(UiState.Error(rootError.localizedMessage ?: "Failed to load telemetry logs"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading
            )

    val vaultStationsState: StateFlow<UiState<List<VaultStation>>> =
        repository.observeVaultStations()
            .map<List<VaultStation>, UiState<List<VaultStation>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing vault stations", rootError)
                emit(UiState.Error(rootError.localizedMessage ?: "Failed to load vault stations"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading
            )

    val syncMetadata: StateFlow<SyncMetadataState> = combine(
        _syncStatus,
        liveTelemetry
    ) { snapshotSync, hw ->
        SyncMetadataState(
            isFromCache = snapshotSync.isFromCache,
            hasPendingWrites = snapshotSync.hasPendingWrites,
            isNetworkConnected = hw.isNetworkConnected
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = SyncMetadataState()
    )

    val telemetryEvaluation: StateFlow<TelemetryEvaluation> = combine(
        liveTelemetry,
        preferencesState,
        vaultStationsState
    ) { hw, prefs, stationsUi ->
        val stations = (stationsUi as? UiState.Success)?.data.orEmpty()
        val activeStation = stations.firstOrNull { it.sector == prefs.selectedSector.name }
        HardwareSensorMonitor.evaluateAgainstSector(hw, prefs.selectedSector, activeStation)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = TelemetryEvaluation(100L, false, emptyList())
    )

    init {
        sensorMonitor.start()
        ExpirationAlertManager.ensureNotificationChannel(appContext)
        ExpirationAlertManager.schedulePeriodicChecks(appContext)
    }

    override fun onCleared() {
        super.onCleared()
        sensorMonitor.stop()
    }

    fun selectSector(sector: EnvironmentSector) {
        viewModelScope.launch {
            preferences.setSelectedSector(sector)
        }
    }

    fun resetPeakGForce() {
        sensorMonitor.resetPeakGForce()
        _toastEvents.tryEmit("Peak G-Force accelerometer baseline reset")
    }

    fun addMedication(
        name: String,
        category: String,
        sector: EnvironmentSector,
        compartment: String,
        lotNumber: String,
        barcodeValue: String?,
        quantity: Long,
        expirationIso: String,
        minTempC: Double,
        maxTempC: Double,
        maxGForce: Double,
        alertLeadDays: Long,
        detectionSource: DetectionSource,
        scanConfidence: Double,
        notes: String?,
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch {
            _isMutating.value = true
            val result = repository.addMedication(
                name = name,
                category = category,
                sector = sector,
                compartment = compartment,
                lotNumber = lotNumber,
                barcodeValue = barcodeValue,
                quantity = quantity,
                expirationIso = expirationIso,
                minTempC = minTempC,
                maxTempC = maxTempC,
                maxGForce = maxGForce,
                alertLeadDays = alertLeadDays,
                detectionSource = detectionSource,
                scanConfidence = scanConfidence,
                notes = notes
            )
            _isMutating.value = false
            result.onSuccess {
                val syncLabel = if (liveTelemetry.value.isNetworkConnected) "synced" else "cached offline"
                _toastEvents.tryEmit("$name logged ($syncLabel)")
                onSuccess()
            }.onFailure { err ->
                _toastEvents.tryEmit(err.localizedMessage ?: "Failed to save medication")
            }
        }
    }

    fun consumeOneUnit(item: MedicationItem) {
        viewModelScope.launch {
            val result = repository.consumeMedicationUnit(item)
            result.onSuccess {
                _toastEvents.tryEmit("Dispensed 1 unit of ${item.name}")
            }.onFailure { err ->
                _toastEvents.tryEmit(err.localizedMessage ?: "Failed to update quantity")
            }
        }
    }

    fun toggleQuarantine(item: MedicationItem) {
        viewModelScope.launch {
            val nextStatus = if (item.storedStatusEnum() == MedicationStatus.QUARANTINED) {
                MedicationStatus.ACTIVE
            } else {
                MedicationStatus.QUARANTINED
            }
            val result = repository.updateMedicationStatus(item, nextStatus)
            result.onSuccess {
                _toastEvents.tryEmit("${item.name} -> ${nextStatus.label}")
            }.onFailure { err ->
                _toastEvents.tryEmit(err.localizedMessage ?: "Failed to update status")
            }
        }
    }

    fun deleteMedication(item: MedicationItem) {
        viewModelScope.launch {
            val result = repository.deleteMedication(item.id)
            result.onSuccess {
                _toastEvents.tryEmit("${item.name} removed from vault")
            }.onFailure { err ->
                _toastEvents.tryEmit(err.localizedMessage ?: "Failed to delete medication")
            }
        }
    }

    fun logCurrentTelemetrySnapshot() {
        viewModelScope.launch {
            val hw = liveTelemetry.value
            val prefs = preferencesState.value
            val eval = telemetryEvaluation.value
            val stations = (vaultStationsState.value as? UiState.Success)?.data.orEmpty()
            val station = stations.firstOrNull { it.sector == prefs.selectedSector.name }
            val stationName = station?.stationName ?: prefs.stationName

            _isMutating.value = true
            val result = repository.logTelemetrySnapshot(
                sector = prefs.selectedSector,
                stationName = stationName,
                temperatureC = hw.effectiveTemperatureC(),
                pressureHpa = hw.effectivePressureHpa(),
                humidityPct = hw.effectiveHumidityPct(),
                lightLux = hw.effectiveLightLux(),
                gForcePeak = hw.peakGForce,
                magneticUt = hw.effectiveMagneticUt(),
                stabilityScore = eval.stabilityScore,
                excursionFlag = eval.excursionFlag,
                excursionReason = eval.excursionReasons.joinToString("; ").ifEmpty { null },
                sensorMode = hw.sensorMode
            )
            _isMutating.value = false
            result.onSuccess {
                if (eval.excursionFlag) {
                    ExpirationAlertManager.notifyExcursion(
                        appContext,
                        prefs.selectedSector.displayName,
                        eval.excursionReasons.firstOrNull() ?: "Threshold exceeded"
                    )
                }
                val tag = if (hw.isNetworkConnected) "synced to remote monitor" else "queued offline"
                _toastEvents.tryEmit("Telemetry snapshot $tag")
            }.onFailure { err ->
                _toastEvents.tryEmit(err.localizedMessage ?: "Failed to log telemetry")
            }
        }
    }

    fun saveVaultStationProfile(
        sector: EnvironmentSector,
        stationCode: String,
        stationName: String,
        minTempC: Double,
        maxTempC: Double,
        maxHumidityPct: Double,
        maxGForce: Double,
        minPressureHpa: Double,
        maxPressureHpa: Double,
        alertLeadDays: Long,
        offlineModeEnabled: Boolean,
        remoteSyncActive: Boolean
    ) {
        viewModelScope.launch {
            val stations = (vaultStationsState.value as? UiState.Success)?.data.orEmpty()
            val existing = stations.firstOrNull { it.sector == sector.name }
            _isMutating.value = true
            val result = repository.upsertVaultStation(
                sector = sector,
                stationCode = stationCode,
                stationName = stationName,
                minTempC = minTempC,
                maxTempC = maxTempC,
                maxHumidityPct = maxHumidityPct,
                maxGForce = maxGForce,
                minPressureHpa = minPressureHpa,
                maxPressureHpa = maxPressureHpa,
                alertLeadDays = alertLeadDays,
                offlineModeEnabled = offlineModeEnabled,
                remoteSyncActive = remoteSyncActive,
                existingStation = existing
            )
            _isMutating.value = false
            result.onSuccess {
                preferences.setStationName(stationName)
                preferences.setDefaultLeadDays(alertLeadDays)
                preferences.setOfflineEdgeOnly(offlineModeEnabled)
                _toastEvents.tryEmit("${sector.displayName} threshold profile saved")
            }.onFailure { err ->
                _toastEvents.tryEmit(err.localizedMessage ?: "Failed to save vault station")
            }
        }
    }

    fun runExpirationAlertScanNow() {
        val meds = (medicationsState.value as? UiState.Success)?.data.orEmpty()
        val count = ExpirationAlertManager.notifyMedicationsIfNeeded(appContext, meds)
        ExpirationAlertManager.triggerImmediateCheck(appContext)
        if (count > 0) {
            _toastEvents.tryEmit("Alert dispatched for $count expiring/expired item(s)")
        } else {
            _toastEvents.tryEmit("All stored medications are within safe expiration margins")
        }
    }

    private companion object {
        const val TAG = "MedVaultVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
