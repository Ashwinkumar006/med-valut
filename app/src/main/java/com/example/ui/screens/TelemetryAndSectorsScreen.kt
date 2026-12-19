package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.notifications.ExpirationAlertManager
import com.example.data.preferences.VaultPreferencesState
import com.example.data.sensors.LiveTelemetryState
import com.example.domain.model.EnvironmentSector
import com.example.domain.model.SyncMetadataState
import com.example.domain.model.TelemetrySnapshot
import com.example.domain.model.UiState
import com.example.domain.model.VaultStation
import com.example.ui.components.SectorChipRow
import com.example.ui.components.SyncStatusPill
import com.example.ui.theme.AmberCaution
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CrimsonContainer
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldSafe
import com.example.ui.theme.IceWhite
import com.example.ui.theme.ObsidianCardBorder
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SlateSecondary
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun TelemetryAndSectorsScreen(
    prefs: VaultPreferencesState,
    syncState: SyncMetadataState,
    liveTelemetry: LiveTelemetryState,
    stationsState: UiState<List<VaultStation>>,
    telemetryHistoryState: UiState<List<TelemetrySnapshot>>,
    isMutating: Boolean,
    onSelectSector: (EnvironmentSector) -> Unit,
    onSaveStation: (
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
    ) -> Unit,
    onLogTelemetrySnapshot: () -> Unit,
    onRunExpiryScan: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activeSector = prefs.selectedSector
    val stations = (stationsState as? UiState.Success)?.data.orEmpty()
    val savedStation = stations.firstOrNull { it.sector == activeSector.name }

    var hasNotifPermission by remember {
        mutableStateOf(ExpirationAlertManager.hasNotificationPermission(context))
    }
    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPermission = granted
    }

    var stationCode by remember(activeSector, savedStation) {
        mutableStateOf(savedStation?.stationCode ?: "${activeSector.shortCode}-VAULT-01")
    }
    var stationName by remember(activeSector, savedStation) {
        mutableStateOf(savedStation?.stationName ?: "${activeSector.displayName} Vault")
    }
    var minTempText by remember(activeSector, savedStation) {
        mutableStateOf((savedStation?.minTempC ?: activeSector.defaultMinTempC).toString())
    }
    var maxTempText by remember(activeSector, savedStation) {
        mutableStateOf((savedStation?.maxTempC ?: activeSector.defaultMaxTempC).toString())
    }
    var maxHumText by remember(activeSector, savedStation) {
        mutableStateOf((savedStation?.maxHumidityPct ?: activeSector.defaultMaxHumidityPct).toString())
    }
    var maxGText by remember(activeSector, savedStation) {
        mutableStateOf((savedStation?.maxGForce ?: activeSector.defaultMaxGForce).toString())
    }
    var minPresText by remember(activeSector, savedStation) {
        mutableStateOf((savedStation?.minPressureHpa ?: activeSector.defaultMinPressureHpa).toString())
    }
    var maxPresText by remember(activeSector, savedStation) {
        mutableStateOf((savedStation?.maxPressureHpa ?: activeSector.defaultMaxPressureHpa).toString())
    }
    var leadDaysText by remember(activeSector, savedStation) {
        mutableStateOf((savedStation?.alertLeadDays ?: activeSector.defaultAlertLeadDays).toString())
    }
    var offlineModeEnabled by remember(activeSector, savedStation) {
        mutableStateOf(savedStation?.offlineModeEnabled ?: true)
    }
    var remoteSyncActive by remember(activeSector, savedStation) {
        mutableStateOf(savedStation?.remoteSyncActive ?: true)
    }
    var formError by remember { mutableStateOf<String?>(null) }

    val timeFormat = remember { SimpleDateFormat("MMM dd HH:mm:ss", Locale.US) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SectorChipRow(
                selectedSector = activeSector,
                onSelectSector = onSelectSector
            )
        }

        // Remote Monitoring & Offline Sync Card
        item {
            Surface(
                color = ObsidianElevated,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, ObsidianCardBorder, RoundedCornerShape(16.dp))
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.CloudSync, contentDescription = null, tint = CyanPulse)
                            Text(
                                text = "REMOTE MONITORING UPLINK",
                                style = MaterialTheme.typography.titleMedium,
                                color = IceWhite
                            )
                        }
                        SyncStatusPill(syncState)
                    }
                    Text(
                        text = "Sensor Engine: ${liveTelemetry.sensorMode.label} (${liveTelemetry.activeHardwareCount} channels). Offline cache queues all medication & sensor writes locally and syncs automatically when uplink returns.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SlateSecondary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onLogTelemetrySnapshot,
                            enabled = !isMutating,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CyanPulse,
                                contentColor = ObsidianVoid
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("sync_telemetry_button")
                        ) {
                            Icon(Icons.Filled.Sensors, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Log Sensor Snapshot", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Pre-Expiry Notification Controls
        item {
            Surface(
                color = ObsidianSurface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, ObsidianCardBorder, RoundedCornerShape(16.dp))
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.NotificationsActive, contentDescription = null, tint = AmberCaution)
                        Text(
                            text = "OFFLINE EXPIRATION ALERTS",
                            style = MaterialTheme.typography.titleMedium,
                            color = IceWhite
                        )
                    }
                    Text(
                        text = "WorkManager scans cached expiration dates every 12h offline and notifies operators before medications reach expiry.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SlateSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (!hasNotifPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            OutlinedButton(
                                onClick = { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Text("Allow Alerts")
                            }
                        }
                        Button(
                            onClick = onRunExpiryScan,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ObsidianElevated,
                                contentColor = CyanPulse
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("run_expiry_scan_button")
                        ) {
                            Text("Run Expiry Check Now")
                        }
                    }
                }
            }
        }

        // Sector Station Threshold Configurator
        item {
            Surface(
                color = ObsidianSurface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, ObsidianCardBorder, RoundedCornerShape(16.dp))
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "${activeSector.displayName.uppercase()} THRESHOLDS",
                        style = MaterialTheme.typography.titleMedium,
                        color = CyanPulse
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = stationCode,
                            onValueChange = { stationCode = it },
                            label = { Text("Station Code") },
                            singleLine = true,
                            modifier = Modifier.weight(0.9f)
                        )
                        OutlinedTextField(
                            value = stationName,
                            onValueChange = { stationName = it },
                            label = { Text("Station Name") },
                            singleLine = true,
                            modifier = Modifier.weight(1.4f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = minTempText,
                            onValueChange = { minTempText = it },
                            label = { Text("Min °C") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = maxTempText,
                            onValueChange = { maxTempText = it },
                            label = { Text("Max °C") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = maxHumText,
                            onValueChange = { maxHumText = it },
                            label = { Text("Max RH%") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = minPresText,
                            onValueChange = { minPresText = it },
                            label = { Text("Min hPa") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = maxPresText,
                            onValueChange = { maxPresText = it },
                            label = { Text("Max hPa") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = maxGText,
                            onValueChange = { maxGText = it },
                            label = { Text("Max G") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedTextField(
                        value = leadDaysText,
                        onValueChange = { leadDaysText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Pre-Expiry Alert Lead Days") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Offline Edge Persistence", color = IceWhite)
                        Switch(checked = offlineModeEnabled, onCheckedChange = { offlineModeEnabled = it })
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Remote Telemetry Sync", color = IceWhite)
                        Switch(checked = remoteSyncActive, onCheckedChange = { remoteSyncActive = it })
                    }

                    if (formError != null) {
                        Text(text = formError!!, color = CrimsonAlert, style = MaterialTheme.typography.bodyMedium)
                    }

                    Button(
                        enabled = !isMutating,
                        onClick = {
                            val minT = minTempText.toDoubleOrNull()
                            val maxT = maxTempText.toDoubleOrNull()
                            val maxH = maxHumText.toDoubleOrNull()
                            val minP = minPresText.toDoubleOrNull()
                            val maxP = maxPresText.toDoubleOrNull()
                            val maxG = maxGText.toDoubleOrNull()
                            val lead = leadDaysText.toLongOrNull()
                            when {
                                minT == null || maxT == null || minT > maxT ->
                                    formError = "Ensure Min °C <= Max °C."
                                minP == null || maxP == null || minP > maxP ->
                                    formError = "Ensure Min hPa <= Max hPa."
                                maxH == null || maxH !in 0.0..100.0 ->
                                    formError = "Max Humidity must be 0..100%."
                                maxG == null || maxG !in 0.0..100.0 ->
                                    formError = "Max G-Force must be 0..100G."
                                lead == null || lead !in 1L..365L ->
                                    formError = "Alert lead days must be 1..365."
                                else -> {
                                    formError = null
                                    onSaveStation(
                                        activeSector,
                                        stationCode,
                                        stationName,
                                        minT,
                                        maxT,
                                        maxH,
                                        maxG,
                                        minP,
                                        maxP,
                                        lead,
                                        offlineModeEnabled,
                                        remoteSyncActive
                                    )
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyanPulse,
                            contentColor = ObsidianVoid
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("save_station_profile_button")
                    ) {
                        Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Save Sector Thresholds", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Synced Telemetry Audit History
        item {
            Text(
                text = "REMOTE TELEMETRY AUDIT LOG",
                style = MaterialTheme.typography.labelLarge,
                color = SlateSecondary
            )
        }

        when (telemetryHistoryState) {
            is UiState.Loading -> {
                item {
                    CircularProgressIndicator(color = CyanPulse)
                }
            }
            is UiState.Error -> {
                item {
                    Surface(color = CrimsonContainer, shape = RoundedCornerShape(12.dp)) {
                        Text(
                            text = telemetryHistoryState.message,
                            color = CrimsonAlert,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }
            is UiState.Success -> {
                if (telemetryHistoryState.data.isEmpty()) {
                    item {
                        Surface(
                            color = ObsidianSurface,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, ObsidianCardBorder, RoundedCornerShape(14.dp))
                        ) {
                            Text(
                                text = "No telemetry snapshots logged yet. Tap 'Log Sensor Snapshot' to record live hardware metrics.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = SlateSecondary,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                } else {
                    items(telemetryHistoryState.data, key = { it.id }) { snap ->
                        val dateText = snap.createdAt?.toDate()?.let { timeFormat.format(it) } ?: "Syncing..."
                        Surface(
                            color = ObsidianElevated,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    1.dp,
                                    if (snap.excursionFlag) CrimsonAlert.copy(alpha = 0.7f) else ObsidianCardBorder,
                                    RoundedCornerShape(14.dp)
                                )
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${snap.sector} // ${snap.stationName}",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = IceWhite
                                    )
                                    Surface(
                                        color = if (snap.excursionFlag) CrimsonContainer else EmeraldContainer,
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = "STABILITY ${snap.stabilityScore}%",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (snap.excursionFlag) CrimsonAlert else EmeraldSafe,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = "${snap.temperatureC}°C · ${snap.pressureHpa} hPa · ${snap.humidityPct}% RH · Peak ${snap.gForcePeak}G",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CyanPulse
                                )
                                if (!snap.excursionReason.isNullOrBlank()) {
                                    Text(
                                        text = "Excursion: ${snap.excursionReason}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = CrimsonAlert
                                    )
                                }
                                Text(
                                    text = "$dateText · ${snap.sensorMode}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SlateSecondary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
