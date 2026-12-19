package com.example.data.firestore

import android.content.Context
import com.example.R
import com.example.domain.model.DetectionSource
import com.example.domain.model.EnvironmentSector
import com.example.domain.model.MedicationDateUtils
import com.example.domain.model.MedicationItem
import com.example.domain.model.MedicationStatus
import com.example.domain.model.SensorMode
import com.example.domain.model.TelemetrySnapshot
import com.example.domain.model.VaultStation
import com.google.android.gms.tasks.Task
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.firestoreSettings
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

data class SnapshotSyncStatus(
    val isFromCache: Boolean,
    val hasPendingWrites: Boolean
)

class MedVaultRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        createConfiguredFirestore(context.applicationContext)
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun observeMedications(): Flow<Pair<List<MedicationItem>, SnapshotSyncStatus>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/medications"
        emitAll(
            db.collection("users")
                .document(uid)
                .collection("medications")
                .orderBy("expiryEpochMs", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    val items = snapshot.toObjects(
                        MedicationItem::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                    val syncStatus = SnapshotSyncStatus(
                        isFromCache = snapshot.metadata.isFromCache,
                        hasPendingWrites = snapshot.metadata.hasPendingWrites()
                    )
                    items to syncStatus
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeTelemetrySnapshots(): Flow<List<TelemetrySnapshot>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/telemetry_snapshots"
        emitAll(
            db.collection("users")
                .document(uid)
                .collection("telemetry_snapshots")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(40)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        TelemetrySnapshot::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeVaultStations(): Flow<List<VaultStation>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/vault_stations"
        emitAll(
            db.collection("users")
                .document(uid)
                .collection("vault_stations")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        VaultStation::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun addMedication(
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
        notes: String?
    ): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/medications"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(120)
            require(cleanName.isNotEmpty()) { "Medication name is required." }
            val cleanCategory = category.trim().ifEmpty { "GENERAL" }.take(40)
            val cleanCompartment = compartment.trim().ifEmpty { "Bay A-1" }.take(60)
            val cleanLot = lotNumber.trim().ifEmpty { "LOT-UNSPECIFIED" }.take(60)
            val expiryEpochMs = MedicationDateUtils.parseIsoDateToEpochMs(expirationIso)
                ?: throw IllegalArgumentException("Expiration date must use YYYY-MM-DD format.")
            require(quantity in 0L..100_000L) { "Quantity must be between 0 and 100,000." }
            require(minTempC <= maxTempC) { "Min temperature must be <= max temperature." }
            require(minTempC in -273.15..100.0 && maxTempC in -273.15..100.0) {
                "Temperature limits out of physical bounds."
            }
            require(maxGForce in 0.0..100.0) { "G-Force tolerance must be 0..100G." }
            val clampedLead = alertLeadDays.coerceIn(1L, 365L)
            val clampedConfidence = scanConfidence.coerceIn(0.0, 1.0)

            val daysRemaining = (expiryEpochMs - System.currentTimeMillis()) / 86_400_000L
            val initialStatus = when {
                quantity == 0L -> MedicationStatus.CONSUMED.name
                expiryEpochMs < System.currentTimeMillis() -> MedicationStatus.EXPIRED.name
                daysRemaining <= clampedLead -> MedicationStatus.EXPIRING_SOON.name
                else -> MedicationStatus.ACTIVE.name
            }

            val docRef = db.collection("users").document(uid).collection("medications").document()
            docPath = docRef.path

            val payload = buildMap<String, Any?> {
                put("userId", uid)
                put("name", cleanName)
                put("category", cleanCategory)
                put("sector", sector.name)
                put("compartment", cleanCompartment)
                put("lotNumber", cleanLot)
                put("barcodeValue", barcodeValue?.trim()?.take(128)?.takeIf { it.isNotEmpty() })
                put("quantity", quantity)
                put("expiryEpochMs", expiryEpochMs)
                put("expirationText", expirationIso.trim().take(32))
                put("minTempC", minTempC)
                put("maxTempC", maxTempC)
                put("maxGForce", maxGForce)
                put("alertLeadDays", clampedLead)
                put("detectionSource", detectionSource.name)
                put("scanConfidence", clampedConfidence)
                put("notes", notes?.trim()?.take(300)?.takeIf { it.isNotEmpty() })
                put("status", initialStatus)
                put("createdAt", FieldValue.serverTimestamp())
                put("updatedAt", FieldValue.serverTimestamp())
            }.filterValues { it != null } as Map<String, Any>

            awaitOfflineSafe(docRef.set(payload), OperationType.CREATE, docPath)
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun consumeMedicationUnit(item: MedicationItem): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/medications/${item.id}"
        return try {
            val uid = requireUserId()
            require(item.id.isNotBlank()) { "Medication ID required." }
            require(item.storedStatusEnum() != MedicationStatus.CONSUMED) {
                "Consumed medications are locked."
            }
            val docRef = db.collection("users").document(uid)
                .collection("medications").document(item.id)
            docPath = docRef.path
            val nextQty = (item.quantity - 1L).coerceAtLeast(0L)
            val nextStatus = if (nextQty == 0L) {
                MedicationStatus.CONSUMED.name
            } else {
                item.effectiveStatus().name
            }
            awaitOfflineSafe(
                docRef.update(
                    mapOf(
                        "quantity" to nextQty,
                        "status" to nextStatus,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ),
                OperationType.UPDATE,
                docPath
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateMedicationStatus(
        item: MedicationItem,
        newStatus: MedicationStatus,
        notes: String? = item.notes
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/medications/${item.id}"
        return try {
            val uid = requireUserId()
            require(item.id.isNotBlank()) { "Medication ID required." }
            require(item.storedStatusEnum() != MedicationStatus.CONSUMED) {
                "Consumed medications cannot be modified."
            }
            val docRef = db.collection("users").document(uid)
                .collection("medications").document(item.id)
            docPath = docRef.path
            val updates = buildMap<String, Any?> {
                put("status", newStatus.name)
                put("notes", notes?.trim()?.take(300)?.takeIf { it.isNotEmpty() })
                put("updatedAt", FieldValue.serverTimestamp())
            }.filterValues { it != null } as Map<String, Any>
            awaitOfflineSafe(docRef.update(updates), OperationType.UPDATE, docPath)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteMedication(medicationId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/medications/$medicationId"
        return try {
            val uid = requireUserId()
            require(medicationId.isNotBlank()) { "Medication ID required." }
            val docRef = db.collection("users").document(uid)
                .collection("medications").document(medicationId)
            docPath = docRef.path
            awaitOfflineSafe(docRef.delete(), OperationType.DELETE, docPath)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun logTelemetrySnapshot(
        sector: EnvironmentSector,
        stationName: String,
        temperatureC: Double,
        pressureHpa: Double,
        humidityPct: Double,
        lightLux: Double,
        gForcePeak: Double,
        magneticUt: Double,
        stabilityScore: Long,
        excursionFlag: Boolean,
        excursionReason: String?,
        sensorMode: SensorMode
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/telemetry_snapshots"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
                .collection("telemetry_snapshots").document()
            docPath = docRef.path
            val payload = buildMap<String, Any?> {
                put("userId", uid)
                put("sector", sector.name)
                put("stationName", stationName.trim().ifEmpty { "Primary MedVault" }.take(80))
                put("temperatureC", temperatureC.coerceIn(-273.15, 200.0))
                put("pressureHpa", pressureHpa.coerceIn(0.0, 5000.0))
                put("humidityPct", humidityPct.coerceIn(0.0, 100.0))
                put("lightLux", lightLux.coerceIn(0.0, 200_000.0))
                put("gForcePeak", gForcePeak.coerceIn(0.0, 100.0))
                put("magneticUt", magneticUt.coerceIn(0.0, 10_000.0))
                put("stabilityScore", stabilityScore.coerceIn(0L, 100L))
                put("excursionFlag", excursionFlag)
                put("excursionReason", excursionReason?.trim()?.take(200)?.takeIf { it.isNotEmpty() })
                put("sensorMode", sensorMode.name)
                put("createdAt", FieldValue.serverTimestamp())
                put("updatedAt", FieldValue.serverTimestamp())
            }.filterValues { it != null } as Map<String, Any>
            awaitOfflineSafe(docRef.set(payload), OperationType.CREATE, docPath)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun upsertVaultStation(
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
        remoteSyncActive: Boolean,
        existingStation: VaultStation?
    ): Result<Unit> {
        val docId = existingStation?.id?.takeIf { it.isNotBlank() }
            ?: "station_${sector.name.lowercase()}"
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/vault_stations/$docId"
        return try {
            val uid = requireUserId()
            require(minTempC <= maxTempC) { "Min temp must be <= max temp." }
            require(minPressureHpa <= maxPressureHpa) { "Min pressure must be <= max pressure." }
            val docRef = db.collection("users").document(uid)
                .collection("vault_stations").document(docId)
            docPath = docRef.path
            val cleanCode = stationCode.trim().ifEmpty { "${sector.shortCode}-01" }.take(40)
            val cleanName = stationName.trim().ifEmpty { "${sector.displayName} Vault" }.take(80)

            if (existingStation != null && existingStation.id.isNotBlank()) {
                awaitOfflineSafe(
                    docRef.update(
                        mapOf(
                            "sector" to sector.name,
                            "stationCode" to cleanCode,
                            "stationName" to cleanName,
                            "minTempC" to minTempC.coerceIn(-273.15, 100.0),
                            "maxTempC" to maxTempC.coerceIn(-273.15, 100.0),
                            "maxHumidityPct" to maxHumidityPct.coerceIn(0.0, 100.0),
                            "maxGForce" to maxGForce.coerceIn(0.0, 100.0),
                            "minPressureHpa" to minPressureHpa.coerceIn(0.0, 5000.0),
                            "maxPressureHpa" to maxPressureHpa.coerceIn(0.0, 5000.0),
                            "alertLeadDays" to alertLeadDays.coerceIn(1L, 365L),
                            "offlineModeEnabled" to offlineModeEnabled,
                            "remoteSyncActive" to remoteSyncActive,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ),
                    OperationType.UPDATE,
                    docPath
                )
            } else {
                awaitOfflineSafe(
                    docRef.set(
                        mapOf(
                            "userId" to uid,
                            "sector" to sector.name,
                            "stationCode" to cleanCode,
                            "stationName" to cleanName,
                            "minTempC" to minTempC.coerceIn(-273.15, 100.0),
                            "maxTempC" to maxTempC.coerceIn(-273.15, 100.0),
                            "maxHumidityPct" to maxHumidityPct.coerceIn(0.0, 100.0),
                            "maxGForce" to maxGForce.coerceIn(0.0, 100.0),
                            "minPressureHpa" to minPressureHpa.coerceIn(0.0, 5000.0),
                            "maxPressureHpa" to maxPressureHpa.coerceIn(0.0, 5000.0),
                            "alertLeadDays" to alertLeadDays.coerceIn(1L, 365L),
                            "offlineModeEnabled" to offlineModeEnabled,
                            "remoteSyncActive" to remoteSyncActive,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ),
                    OperationType.CREATE,
                    docPath
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val op = if (existingStation != null) OperationType.UPDATE else OperationType.CREATE
            handleFirestoreError(e, op, docPath)
            Result.failure(e)
        }
    }

    private suspend fun awaitOfflineSafe(
        task: Task<Void>,
        op: OperationType,
        path: String
    ) {
        task.addOnFailureListener { err ->
            handleFirestoreError(err, op, path)
        }
        withTimeoutOrNull(1200L) {
            task.await()
        }
    }

    companion object {
        fun createConfiguredFirestore(appContext: Context): FirebaseFirestore {
            val dbId = appContext.getString(R.string.firestore_database_id)
            val instance = FirebaseFirestore.getInstance(dbId)
            try {
                val settings = firestoreSettings {
                    setLocalCacheSettings(
                        PersistentCacheSettings.newBuilder()
                            .setSizeBytes(com.google.firebase.firestore.FirebaseFirestoreSettings.CACHE_SIZE_UNLIMITED)
                            .build()
                    )
                }
                instance.firestoreSettings = settings
            } catch (_: IllegalStateException) {
                // Settings already frozen after first Firestore operation; persistent cache is already active.
            }
            return instance
        }
    }
}
