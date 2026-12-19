package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.vision.ParsedMedicationCandidate
import com.example.domain.model.DetectionSource
import com.example.domain.model.EnvironmentSector
import com.example.domain.model.MedicationDateUtils
import com.example.domain.model.MedicationStatus
import com.example.domain.model.SyncMetadataState
import com.example.ui.theme.AmberCaution
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CrimsonContainer
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldSafe
import com.example.ui.theme.IceWhite
import com.example.ui.theme.ObsidianCardBorder
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SlateMuted
import com.example.ui.theme.SlateSecondary
import com.example.ui.theme.TelemetryValueStyle

@Composable
fun SyncStatusPill(
    syncState: SyncMetadataState,
    modifier: Modifier = Modifier
) {
    val (label, tint, bg, icon) = when {
        !syncState.isNetworkConnected -> Quad(
            "OFFLINE EDGE // CACHED",
            AmberCaution,
            AmberContainer,
            Icons.Filled.CloudOff
        )
        syncState.hasPendingWrites -> Quad(
            "SYNCING QUEUED WRITES",
            CyanPulse,
            CyanContainer,
            Icons.Filled.Sync
        )
        else -> Quad(
            "REMOTE SYNCED",
            EmeraldSafe,
            EmeraldContainer,
            Icons.Filled.CloudDone
        )
    }

    Surface(
        color = bg,
        shape = RoundedCornerShape(999.dp),
        modifier = modifier.border(1.dp, tint.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = tint
            )
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
fun SectorChipRow(
    selectedSector: EnvironmentSector,
    onSelectSector: (EnvironmentSector) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        EnvironmentSector.entries.forEach { sector ->
            val selected = sector == selectedSector
            FilterChip(
                selected = selected,
                onClick = { onSelectSector(sector) },
                label = {
                    Text(
                        text = "${sector.shortCode} · ${sector.displayName}",
                        style = MaterialTheme.typography.labelLarge
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = CyanContainer,
                    selectedLabelColor = CyanPulse,
                    containerColor = ObsidianElevated,
                    labelColor = SlateSecondary
                ),
                modifier = Modifier.testTag("sector_chip_${sector.name.lowercase()}")
            )
        }
    }
}

@Composable
fun StabilityGauge(
    score: Long,
    excursionFlag: Boolean,
    modifier: Modifier = Modifier
) {
    val animatedSweep by animateFloatAsState(
        targetValue = (score.coerceIn(0L, 100L) / 100f) * 260f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 240f),
        label = "stabilitySweep"
    )
    val gaugeColor = when {
        excursionFlag || score < 70L -> CrimsonAlert
        score < 88L -> AmberCaution
        else -> EmeraldSafe
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(116.dp)
    ) {
        Canvas(modifier = Modifier.size(108.dp)) {
            val strokePx = 10.dp.toPx()
            val arcSize = Size(size.width - strokePx, size.height - strokePx)
            val topLeft = Offset(strokePx / 2f, strokePx / 2f)
            drawArc(
                color = ObsidianCardBorder,
                startAngle = 140f,
                sweepAngle = 260f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            drawArc(
                color = gaugeColor,
                startAngle = 140f,
                sweepAngle = animatedSweep,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "$score%",
                style = TelemetryValueStyle,
                color = gaugeColor
            )
            Text(
                text = "STABILITY",
                style = MaterialTheme.typography.labelSmall,
                color = SlateSecondary
            )
        }
    }
}

@Composable
fun HardwareSensorTile(
    title: String,
    valueText: String,
    thresholdText: String,
    icon: ImageVector,
    isHardwareLive: Boolean,
    isBreached: Boolean,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val borderColor = when {
        isBreached -> CrimsonAlert
        isHardwareLive -> ObsidianCardBorder
        else -> ObsidianCardBorder.copy(alpha = 0.55f)
    }
    val statusDotColor = when {
        isBreached -> CrimsonAlert
        isHardwareLive -> EmeraldSafe
        else -> SlateMuted
    }
    Surface(
        color = ObsidianElevated,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = title,
                        tint = if (isBreached) CrimsonAlert else CyanPulse,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelSmall,
                        color = SlateSecondary
                    )
                }
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(statusDotColor)
                )
            }
            Text(
                text = valueText,
                style = TelemetryValueStyle,
                color = if (isBreached) CrimsonAlert else IceWhite
            )
            Text(
                text = if (isHardwareLive) thresholdText else "Hardware sensor unavailable",
                style = MaterialTheme.typography.labelSmall,
                color = if (isBreached) CrimsonAlert else SlateMuted
            )
        }
    }
}

@Composable
fun StatusBadge(status: MedicationStatus) {
    val (bg, fg) = when (status) {
        MedicationStatus.ACTIVE -> EmeraldContainer to EmeraldSafe
        MedicationStatus.EXPIRING_SOON -> AmberContainer to AmberCaution
        MedicationStatus.EXPIRED -> CrimsonContainer to CrimsonAlert
        MedicationStatus.QUARANTINED -> CrimsonContainer to AmberCaution
        MedicationStatus.CONSUMED -> ObsidianElevated to SlateSecondary
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(6.dp)
    ) {
        Text(
            text = status.label,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MedicationEditorSheet(
    initialCandidate: ParsedMedicationCandidate?,
    activeSector: EnvironmentSector,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onConfirmSave: (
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
    ) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var name by remember(initialCandidate) {
        mutableStateOf(initialCandidate?.suggestedName ?: "")
    }
    var category by remember(initialCandidate) {
        mutableStateOf(initialCandidate?.suggestedCategory ?: "GENERAL")
    }
    var sector by remember(activeSector) { mutableStateOf(activeSector) }
    var compartment by remember { mutableStateOf("Cryo-Bay A1") }
    var lotNumber by remember(initialCandidate) {
        mutableStateOf(initialCandidate?.lotNumber ?: "LOT-2026-01")
    }
    var barcodeValue by remember(initialCandidate) {
        mutableStateOf(initialCandidate?.barcodeValue ?: "")
    }
    var quantityText by remember { mutableStateOf("2") }
    var expirationIso by remember(initialCandidate) {
        mutableStateOf(initialCandidate?.expirationIso ?: MedicationDateUtils.defaultFutureDateIso(180))
    }
    var minTempText by remember(sector) { mutableStateOf(sector.defaultMinTempC.toString()) }
    var maxTempText by remember(sector) { mutableStateOf(sector.defaultMaxTempC.toString()) }
    var maxGText by remember(sector) { mutableStateOf(sector.defaultMaxGForce.toString()) }
    var leadDaysText by remember(sector) { mutableStateOf(sector.defaultAlertLeadDays.toString()) }
    var notes by remember { mutableStateOf("") }
    var validationError by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianSurface,
        contentColor = IceWhite
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = if (initialCandidate != null) {
                    "Verify CV Detection & Store"
                } else {
                    "Log Medication to Extreme Vault"
                },
                style = MaterialTheme.typography.headlineMedium,
                color = IceWhite
            )

            if (initialCandidate != null) {
                Surface(
                    color = CyanContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "${initialCandidate.detectionSource.label} · ${(initialCandidate.confidence * 100).toInt()}% confidence",
                        style = MaterialTheme.typography.labelMedium,
                        color = CyanPulse,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Medication Name") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("med_name_input")
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = expirationIso,
                    onValueChange = { expirationIso = it },
                    label = { Text("Expiration (YYYY-MM-DD)") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1.3f)
                        .testTag("med_expiry_input")
                )
                OutlinedTextField(
                    value = quantityText,
                    onValueChange = { quantityText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Qty") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier
                        .weight(0.7f)
                        .testTag("med_qty_input")
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = lotNumber,
                    onValueChange = { lotNumber = it },
                    label = { Text("Lot / Batch") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = compartment,
                    onValueChange = { compartment = it },
                    label = { Text("Compartment") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Text(
                text = "Target Extreme Environment Sector",
                style = MaterialTheme.typography.labelLarge,
                color = SlateSecondary
            )
            SectorChipRow(
                selectedSector = sector,
                onSelectSector = { chosen ->
                    sector = chosen
                    minTempText = chosen.defaultMinTempC.toString()
                    maxTempText = chosen.defaultMaxTempC.toString()
                    maxGText = chosen.defaultMaxGForce.toString()
                    leadDaysText = chosen.defaultAlertLeadDays.toString()
                }
            )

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
                    value = leadDaysText,
                    onValueChange = { leadDaysText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Alert Days") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            OutlinedTextField(
                value = barcodeValue,
                onValueChange = { barcodeValue = it },
                label = { Text("Barcode / GS1 DataMatrix (Optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Handling Notes (Optional)") },
                maxLines = 2,
                modifier = Modifier.fillMaxWidth()
            )

            if (validationError != null) {
                Text(
                    text = validationError!!,
                    style = MaterialTheme.typography.bodyMedium,
                    color = CrimsonAlert
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text("Cancel")
                }
                Button(
                    enabled = !isSaving,
                    onClick = {
                        val qty = quantityText.toLongOrNull()
                        val minT = minTempText.toDoubleOrNull()
                        val maxT = maxTempText.toDoubleOrNull()
                        val maxG = maxGText.toDoubleOrNull() ?: sector.defaultMaxGForce
                        val lead = leadDaysText.toLongOrNull()
                        val parsedEpoch = MedicationDateUtils.parseIsoDateToEpochMs(expirationIso)

                        when {
                            name.isBlank() -> validationError = "Enter a medication name."
                            parsedEpoch == null -> validationError = "Use YYYY-MM-DD expiration date format."
                            qty == null || qty < 0L -> validationError = "Enter a valid quantity."
                            minT == null || maxT == null || minT > maxT ->
                                validationError = "Ensure Min °C <= Max °C."
                            lead == null || lead !in 1L..365L ->
                                validationError = "Alert lead days must be 1..365."
                            else -> {
                                validationError = null
                                onConfirmSave(
                                    name,
                                    category,
                                    sector,
                                    compartment,
                                    lotNumber,
                                    barcodeValue.ifBlank { null },
                                    qty,
                                    expirationIso,
                                    minT,
                                    maxT,
                                    maxG,
                                    lead,
                                    initialCandidate?.detectionSource ?: DetectionSource.MANUAL,
                                    initialCandidate?.confidence ?: 1.0,
                                    notes.ifBlank { null }
                                )
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CyanPulse,
                        contentColor = ObsidianVoid
                    ),
                    modifier = Modifier
                        .weight(1.6f)
                        .height(48.dp)
                        .testTag("save_medication_button")
                ) {
                    Text(
                        text = if (isSaving) "Saving..." else "Commit to Vault",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
