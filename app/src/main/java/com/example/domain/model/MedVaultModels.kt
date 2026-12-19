package com.example.domain.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.ceil

enum class EnvironmentSector(
    val displayName: String,
    val shortCode: String,
    val defaultMinTempC: Double,
    val defaultMaxTempC: Double,
    val defaultMaxHumidityPct: Double,
    val defaultMaxGForce: Double,
    val defaultMinPressureHpa: Double,
    val defaultMaxPressureHpa: Double,
    val defaultAlertLeadDays: Long,
    val tacticalBrief: String
) {
    SPACE(
        displayName = "Orbital & Space",
        shortCode = "SPC",
        defaultMinTempC = 15.0,
        defaultMaxTempC = 25.0,
        defaultMaxHumidityPct = 60.0,
        defaultMaxGForce = 9.0,
        defaultMinPressureHpa = 700.0,
        defaultMaxPressureHpa = 1050.0,
        defaultAlertLeadDays = 60L,
        tacticalBrief = "Microgravity & radiation-shielded medical cryo-lockers"
    ),
    BIO(
        displayName = "Bio-Containment",
        shortCode = "BIO",
        defaultMinTempC = 2.0,
        defaultMaxTempC = 8.0,
        defaultMaxHumidityPct = 55.0,
        defaultMaxGForce = 2.5,
        defaultMinPressureHpa = 950.0,
        defaultMaxPressureHpa = 1040.0,
        defaultAlertLeadDays = 30L,
        tacticalBrief = "BSL-3/4 cold-chain biologics & sterile reagent vaults"
    ),
    MARINE(
        displayName = "Deep-Sea Marine",
        shortCode = "MAR",
        defaultMinTempC = 10.0,
        defaultMaxTempC = 25.0,
        defaultMaxHumidityPct = 75.0,
        defaultMaxGForce = 5.0,
        defaultMinPressureHpa = 980.0,
        defaultMaxPressureHpa = 1200.0,
        defaultAlertLeadDays = 45L,
        tacticalBrief = "Subsea & offshore vessel salt-fog sealed trauma kits"
    ),
    NUCLEAR(
        displayName = "Nuclear Facility",
        shortCode = "NUC",
        defaultMinTempC = 15.0,
        defaultMaxTempC = 24.0,
        defaultMaxHumidityPct = 50.0,
        defaultMaxGForce = 3.0,
        defaultMinPressureHpa = 970.0,
        defaultMaxPressureHpa = 1040.0,
        defaultAlertLeadDays = 45L,
        tacticalBrief = "KI & Prussian Blue radiological countermeasure vaults"
    ),
    MOTORSPORTS(
        displayName = "Motorsports Pit",
        shortCode = "MTR",
        defaultMinTempC = 10.0,
        defaultMaxTempC = 32.0,
        defaultMaxHumidityPct = 70.0,
        defaultMaxGForce = 18.0,
        defaultMinPressureHpa = 900.0,
        defaultMaxPressureHpa = 1060.0,
        defaultAlertLeadDays = 21L,
        tacticalBrief = "High-G shock-mounted trackside trauma & burn response"
    ),
    MEGA_YACHT(
        displayName = "Mega Yacht",
        shortCode = "YCT",
        defaultMinTempC = 14.0,
        defaultMaxTempC = 24.0,
        defaultMaxHumidityPct = 65.0,
        defaultMaxGForce = 4.0,
        defaultMinPressureHpa = 980.0,
        defaultMaxPressureHpa = 1050.0,
        defaultAlertLeadDays = 45L,
        tacticalBrief = "Ocean-crossing maritime medical suite & remote pharmacy"
    );

    companion object {
        fun fromRaw(raw: String?): EnvironmentSector =
            entries.firstOrNull { it.name == raw } ?: SPACE
    }
}

enum class MedicationStatus(val label: String) {
    ACTIVE("ACTIVE"),
    EXPIRING_SOON("EXPIRING SOON"),
    EXPIRED("EXPIRED"),
    QUARANTINED("QUARANTINED"),
    CONSUMED("CONSUMED");

    companion object {
        fun fromRaw(raw: String?): MedicationStatus =
            entries.firstOrNull { it.name == raw } ?: ACTIVE
    }
}

enum class DetectionSource(val label: String) {
    ML_OBJECT_OCR("CV Object + OCR"),
    BARCODE_OCR("Barcode + OCR"),
    MANUAL("Manual Entry");

    companion object {
        fun fromRaw(raw: String?): DetectionSource =
            entries.firstOrNull { it.name == raw } ?: MANUAL
    }
}

enum class SensorMode(val label: String) {
    HARDWARE_LIVE("Full Hardware Telemetry"),
    HARDWARE_PARTIAL("Partial Hardware Sensors");

    companion object {
        fun fromRaw(raw: String?): SensorMode =
            entries.firstOrNull { it.name == raw } ?: HARDWARE_PARTIAL
    }
}

@Keep
@IgnoreExtraProperties
data class MedicationItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val category: String = "GENERAL",
    val sector: String = EnvironmentSector.SPACE.name,
    val compartment: String = "Bay A-1",
    val lotNumber: String = "LOT-000",
    val barcodeValue: String? = null,
    val quantity: Long = 1L,
    val expiryEpochMs: Long = 0L,
    val expirationText: String = "",
    val minTempC: Double = 15.0,
    val maxTempC: Double = 25.0,
    val maxGForce: Double = 8.0,
    val alertLeadDays: Long = 30L,
    val detectionSource: String = DetectionSource.MANUAL.name,
    val scanConfidence: Double = 1.0,
    val notes: String? = null,
    val status: String = MedicationStatus.ACTIVE.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun sectorEnum(): EnvironmentSector = EnvironmentSector.fromRaw(sector)

    fun storedStatusEnum(): MedicationStatus = MedicationStatus.fromRaw(status)

    fun effectiveStatus(nowMs: Long = System.currentTimeMillis()): MedicationStatus {
        val stored = storedStatusEnum()
        if (stored == MedicationStatus.CONSUMED || stored == MedicationStatus.QUARANTINED) {
            return stored
        }
        val daysLeft = daysRemaining(nowMs)
        return when {
            daysLeft < 0L -> MedicationStatus.EXPIRED
            daysLeft <= alertLeadDays -> MedicationStatus.EXPIRING_SOON
            else -> MedicationStatus.ACTIVE
        }
    }

    fun daysRemaining(nowMs: Long = System.currentTimeMillis()): Long {
        if (expiryEpochMs <= 0L) return 0L
        val diff = expiryEpochMs - nowMs
        return if (diff >= 0L) {
            diff / 86_400_000L
        } else {
            -ceil((-diff).toDouble() / 86_400_000.0).toLong()
        }
    }
}

@Keep
@IgnoreExtraProperties
data class TelemetrySnapshot(
    @DocumentId val id: String = "",
    val userId: String = "",
    val sector: String = EnvironmentSector.SPACE.name,
    val stationName: String = "Primary MedVault",
    val temperatureC: Double = 20.0,
    val pressureHpa: Double = 1013.25,
    val humidityPct: Double = 45.0,
    val lightLux: Double = 0.0,
    val gForcePeak: Double = 1.0,
    val magneticUt: Double = 45.0,
    val stabilityScore: Long = 100L,
    val excursionFlag: Boolean = false,
    val excursionReason: String? = null,
    val sensorMode: String = SensorMode.HARDWARE_PARTIAL.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class VaultStation(
    @DocumentId val id: String = "",
    val userId: String = "",
    val sector: String = EnvironmentSector.SPACE.name,
    val stationCode: String = "VAULT-01",
    val stationName: String = "Primary Extreme Vault",
    val minTempC: Double = 15.0,
    val maxTempC: Double = 25.0,
    val maxHumidityPct: Double = 60.0,
    val maxGForce: Double = 8.0,
    val minPressureHpa: Double = 700.0,
    val maxPressureHpa: Double = 1050.0,
    val alertLeadDays: Long = 30L,
    val offlineModeEnabled: Boolean = true,
    val remoteSyncActive: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

data class SyncMetadataState(
    val isFromCache: Boolean = true,
    val hasPendingWrites: Boolean = false,
    val isNetworkConnected: Boolean = false
)

object MedicationDateUtils {
    private val isoFormat: SimpleDateFormat
        get() = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
            isLenient = false
        }

    fun parseIsoDateToEpochMs(isoDate: String): Long? {
        val trimmed = isoDate.trim()
        if (!Regex("""^\d{4}-\d{2}-\d{2}$""").matches(trimmed)) return null
        return try {
            val parsed: Date = isoFormat.parse(trimmed) ?: return null
            val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                time = parsed
                set(Calendar.HOUR_OF_DAY, 23)
                set(Calendar.MINUTE, 59)
                set(Calendar.SECOND, 59)
            }
            cal.timeInMillis
        } catch (_: Exception) {
            null
        }
    }

    fun formatEpochMsToIso(epochMs: Long): String =
        isoFormat.format(Date(epochMs))

    fun defaultFutureDateIso(daysFromNow: Int = 180): String {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        cal.add(Calendar.DAY_OF_YEAR, daysFromNow)
        return isoFormat.format(cal.time)
    }
}
