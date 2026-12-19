package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.preferences.VaultPreferencesState
import com.example.data.sensors.LiveTelemetryState
import com.example.data.sensors.TelemetryEvaluation
import com.example.domain.model.EnvironmentSector
import com.example.domain.model.MedicationItem
import com.example.domain.model.MedicationStatus
import com.example.domain.model.UiState
import com.example.domain.model.VaultStation
import com.example.ui.components.HardwareSensorTile
import com.example.ui.components.SectorChipRow
import com.example.ui.components.StabilityGauge
import com.example.ui.components.StatusBadge
import com.example.ui.theme.AmberCaution
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CrimsonContainer
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldSafe
import com.example.ui.theme.IceWhite
import com.example.ui.theme.ObsidianCardBorder
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SlateSecondary
import com.example.ui.theme.TelemetryValueStyle

@Composable
fun CommandDashboardScreen(
    prefs: VaultPreferencesState,
    telemetry: LiveTelemetryState,
    evaluation: TelemetryEvaluation,
    medicationsState: UiState<List<MedicationItem>>,
    stationsState: UiState<List<VaultStation>>,
    isMutating: Boolean,
    onSelectSector: (EnvironmentSector) -> Unit,
    onOpenScanner: () -> Unit,
    onOpenVault: () -> Unit,
    onLogTelemetry: () -> Unit,
    onRunExpiryScan: () -> Unit,
    onResetPeakGForce: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeSector = prefs.selectedSector
    val stations = (stationsState as? UiState.Success)?.data.orEmpty()
    val station = stations.firstOrNull { it.sector == activeSector.name }

    val minTemp = station?.minTempC ?: activeSector.defaultMinTempC
    val maxTemp = station?.maxTempC ?: activeSector.defaultMaxTempC
    val maxHum = station?.maxHumidityPct ?: activeSector.defaultMaxHumidityPct
    val maxG = station?.maxGForce ?: activeSector.defaultMaxGForce
    val minPres = station?.minPressureHpa ?: activeSector.defaultMinPressureHpa
    val maxPres = station?.maxPressureHpa ?: activeSector.defaultMaxPressureHpa

    val medications = (medicationsState as? UiState.Success)?.data.orEmpty()
    val nowMs = System.currentTimeMillis()
    val expiredList = medications.filter { it.effectiveStatus(nowMs) == MedicationStatus.EXPIRED }
    val soonList = medications.filter { it.effectiveStatus(nowMs) == MedicationStatus.EXPIRING_SOON }
    val activeList = medications.filter { it.effectiveStatus(nowMs) == MedicationStatus.ACTIVE }
    val urgentList = (expiredList + soonList).take(4)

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

        // Hero Command Card
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .border(1.dp, ObsidianCardBorder, RoundedCornerShape(20.dp))
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_medvault_hero_1797600558344),
                    contentDescription = "Sector cryo vault banner",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .matchParentSize()
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    ObsidianVoid.copy(alpha = 0.94f),
                                    ObsidianSurface.copy(alpha = 0.82f)
                                )
                            )
                        )
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            color = CyanContainer,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "SECTOR // ${activeSector.shortCode}",
                                style = MaterialTheme.typography.labelMedium,
                                color = CyanPulse,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        Text(
                            text = station?.stationName ?: "${activeSector.displayName} Vault",
                            style = MaterialTheme.typography.headlineMedium,
                            color = IceWhite
                        )
                        Text(
                            text = activeSector.tacticalBrief,
                            style = MaterialTheme.typography.bodyMedium,
                            color = SlateSecondary
                        )
                        Text(
                            text = "${telemetry.activeHardwareCount} HW sensor channels active",
                            style = MaterialTheme.typography.labelSmall,
                            color = EmeraldSafe
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    StabilityGauge(
                        score = evaluation.stabilityScore,
                        excursionFlag = evaluation.excursionFlag
                    )
                }
            }
        }

        // Excursion Alert Banner if breached
        if (evaluation.excursionFlag) {
            item {
                Surface(
                    color = CrimsonContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, CrimsonAlert, RoundedCornerShape(14.dp))
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Warning,
                            contentDescription = "Sensor Excursion",
                            tint = CrimsonAlert
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "ENVIRONMENTAL EXCURSION DETECTED",
                                style = MaterialTheme.typography.labelLarge,
                                color = CrimsonAlert
                            )
                            Text(
                                text = evaluation.excursionReasons.joinToString(" · "),
                                style = MaterialTheme.typography.bodyMedium,
                                color = IceWhite
                            )
                        }
                    }
                }
            }
        }

        // Primary Actions Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onOpenScanner,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CyanPulse,
                        contentColor = ObsidianVoid
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("dashboard_scan_button")
                ) {
                    Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("CV Scan", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onLogTelemetry,
                    enabled = !isMutating,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("dashboard_log_telemetry_button")
                ) {
                    Icon(Icons.Filled.Sensors, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Log Telemetry")
                }
            }
        }

        // Hardware Sensor Array
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "ON-DEVICE HARDWARE SENSORS",
                    style = MaterialTheme.typography.labelLarge,
                    color = SlateSecondary
                )
                TextButton(onClick = onRunExpiryScan) {
                    Icon(
                        Icons.Filled.NotificationsActive,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Check Alerts")
                }
            }
        }

        item {
            val activeTemp = telemetry.ambientTempC.value ?: telemetry.deviceThermalC.value
            val tempBreached = activeTemp != null && (activeTemp < minTemp || activeTemp > maxTemp)
            val tempLabel = if (telemetry.ambientTempC.available) "AMBIENT TEMP" else "THERMAL PROBE"

            val presVal = telemetry.pressureHpa.value
            val presBreached = presVal != null && (presVal < minPres || presVal > maxPres)

            val humVal = telemetry.humidityPct.value
            val humBreached = humVal != null && humVal > maxHum

            val luxVal = telemetry.lightLux.value
            val luxBreached = luxVal != null && luxVal > 1500.0

            val gBreached = telemetry.peakGForce > maxG

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HardwareSensorTile(
                        title = tempLabel,
                        valueText = activeTemp?.let { "${it}°C" } ?: "-- °C",
                        thresholdText = "Safe ${minTemp}..${maxTemp}°C",
                        icon = Icons.Filled.Thermostat,
                        isHardwareLive = activeTemp != null,
                        isBreached = tempBreached,
                        modifier = Modifier.weight(1f)
                    )
                    HardwareSensorTile(
                        title = "BAROMETRIC",
                        valueText = presVal?.let { "$it hPa" } ?: "N/A",
                        thresholdText = "Safe ${minPres.toInt()}..${maxPres.toInt()} hPa",
                        icon = Icons.Filled.Compress,
                        isHardwareLive = telemetry.pressureHpa.available,
                        isBreached = presBreached,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HardwareSensorTile(
                        title = "HUMIDITY",
                        valueText = humVal?.let { "$it%" } ?: "N/A",
                        thresholdText = "Max ${maxHum}% RH",
                        icon = Icons.Filled.WaterDrop,
                        isHardwareLive = telemetry.humidityPct.available,
                        isBreached = humBreached,
                        modifier = Modifier.weight(1f)
                    )
                    HardwareSensorTile(
                        title = "LIGHT / UV",
                        valueText = luxVal?.let { "${it.toInt()} lx" } ?: "N/A",
                        thresholdText = "Vault dark <1500 lx",
                        icon = Icons.Filled.WbSunny,
                        isHardwareLive = telemetry.lightLux.available,
                        isBreached = luxBreached,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HardwareSensorTile(
                        title = "PEAK SHOCK (TAP RESET)",
                        valueText = "${telemetry.peakGForce} G",
                        thresholdText = "Max ${maxG}G (Live ${telemetry.liveGForce.value ?: 1.0}G)",
                        icon = Icons.Filled.Vibration,
                        isHardwareLive = telemetry.liveGForce.available,
                        isBreached = gBreached,
                        onClick = onResetPeakGForce,
                        modifier = Modifier.weight(1f)
                    )
                    HardwareSensorTile(
                        title = "EM / MAGNETIC",
                        valueText = telemetry.magneticUt.value?.let { "$it µT" } ?: "N/A",
                        thresholdText = "Field flux density",
                        icon = Icons.Filled.Explore,
                        isHardwareLive = telemetry.magneticUt.available,
                        isBreached = false,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Expiration Radar
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "EXPIRATION RADAR",
                    style = MaterialTheme.typography.labelLarge,
                    color = SlateSecondary
                )
                TextButton(onClick = onOpenVault) {
                    Text("Open Full Vault (${medications.size})")
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                RadarCountCard(
                    label = "ACTIVE",
                    count = activeList.size,
                    accent = EmeraldSafe,
                    modifier = Modifier.weight(1f)
                )
                RadarCountCard(
                    label = "EXPIRING",
                    count = soonList.size,
                    accent = AmberCaution,
                    modifier = Modifier.weight(1f)
                )
                RadarCountCard(
                    label = "EXPIRED",
                    count = expiredList.size,
                    accent = CrimsonAlert,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        when (medicationsState) {
            is UiState.Loading -> {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = CyanPulse)
                    }
                }
            }
            is UiState.Error -> {
                item {
                    Surface(
                        color = CrimsonContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = medicationsState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = CrimsonAlert,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }
            is UiState.Success -> {
                if (medications.isEmpty()) {
                    item {
                        Surface(
                            color = ObsidianSurface,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, ObsidianCardBorder, RoundedCornerShape(16.dp))
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Bolt,
                                    contentDescription = null,
                                    tint = CyanPulse,
                                    modifier = Modifier.size(34.dp)
                                )
                                Text(
                                    text = "Medical Storage Vault Empty",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = IceWhite
                                )
                                Text(
                                    text = "Point the offline CV camera at any medication package or barcode to auto-detect name, lot number, and expiration date.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = SlateSecondary
                                )
                                Button(
                                    onClick = onOpenScanner,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = CyanPulse,
                                        contentColor = ObsidianVoid
                                    )
                                ) {
                                    Text("Launch CV Scanner", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                } else if (urgentList.isEmpty()) {
                    item {
                        Surface(
                            color = ObsidianElevated,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, ObsidianCardBorder, RoundedCornerShape(14.dp))
                        ) {
                            Text(
                                text = "All ${medications.size} tracked medical units are within safe expiration thresholds.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = EmeraldSafe,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                } else {
                    items(urgentList, key = { it.id }) { item ->
                        val effective = item.effectiveStatus(nowMs)
                        val daysLeft = item.daysRemaining(nowMs)
                        Surface(
                            color = ObsidianElevated,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, ObsidianCardBorder, RoundedCornerShape(14.dp))
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = IceWhite
                                    )
                                    Text(
                                        text = "${item.sectorEnum().shortCode} · ${item.compartment} · EXP ${item.expirationText}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = SlateSecondary
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    StatusBadge(effective)
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = if (daysLeft < 0) "${-daysLeft}d overdue" else "${daysLeft}d left",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (daysLeft < 0) CrimsonAlert else AmberCaution
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RadarCountCard(
    label: String,
    count: Int,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = ObsidianElevated,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = count.toString(), style = TelemetryValueStyle, color = accent)
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = SlateSecondary)
        }
    }
}
