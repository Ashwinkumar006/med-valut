package com.example.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.model.EnvironmentSector
import com.example.domain.model.MedicationItem
import com.example.domain.model.MedicationStatus
import com.example.domain.model.UiState
import com.example.ui.components.StatusBadge
import com.example.ui.theme.AmberCaution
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

@Composable
fun InventoryVaultScreen(
    medicationsState: UiState<List<MedicationItem>>,
    onOpenManualAdd: () -> Unit,
    onOpenScanner: () -> Unit,
    onConsumeUnit: (MedicationItem) -> Unit,
    onToggleQuarantine: (MedicationItem) -> Unit,
    onDeleteMedication: (MedicationItem) -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedSectorFilter by remember { mutableStateOf<EnvironmentSector?>(null) }
    var selectedStatusFilter by remember { mutableStateOf<MedicationStatus?>(null) }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search medication, lot #, or compartment...") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("vault_search_input")
            )

            // Sector filter chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedSectorFilter == null,
                    onClick = { selectedSectorFilter = null },
                    label = { Text("All Sectors") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = CyanContainer,
                        selectedLabelColor = CyanPulse
                    )
                )
                EnvironmentSector.entries.forEach { sec ->
                    FilterChip(
                        selected = selectedSectorFilter == sec,
                        onClick = { selectedSectorFilter = if (selectedSectorFilter == sec) null else sec },
                        label = { Text(sec.shortCode) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CyanContainer,
                            selectedLabelColor = CyanPulse
                        )
                    )
                }
            }

            // Status filter chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedStatusFilter == null,
                    onClick = { selectedStatusFilter = null },
                    label = { Text("All States") }
                )
                listOf(
                    MedicationStatus.EXPIRING_SOON,
                    MedicationStatus.EXPIRED,
                    MedicationStatus.ACTIVE,
                    MedicationStatus.QUARANTINED,
                    MedicationStatus.CONSUMED
                ).forEach { st ->
                    FilterChip(
                        selected = selectedStatusFilter == st,
                        onClick = { selectedStatusFilter = if (selectedStatusFilter == st) null else st },
                        label = { Text(st.label) }
                    )
                }
            }

            when (medicationsState) {
                is UiState.Loading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = CyanPulse)
                    }
                }
                is UiState.Error -> {
                    Surface(
                        color = CrimsonContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = medicationsState.message,
                            color = CrimsonAlert,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
                is UiState.Success -> {
                    val nowMs = System.currentTimeMillis()
                    val filtered = remember(medicationsState.data, searchQuery, selectedSectorFilter, selectedStatusFilter) {
                        medicationsState.data.filter { item ->
                            val matchesSearch = searchQuery.isBlank() ||
                                item.name.contains(searchQuery, ignoreCase = true) ||
                                item.lotNumber.contains(searchQuery, ignoreCase = true) ||
                                item.compartment.contains(searchQuery, ignoreCase = true)
                            val matchesSector = selectedSectorFilter == null || item.sector == selectedSectorFilter?.name
                            val matchesStatus = selectedStatusFilter == null || item.effectiveStatus(nowMs) == selectedStatusFilter
                            matchesSearch && matchesSector && matchesStatus
                        }
                    }

                    if (filtered.isEmpty()) {
                        Surface(
                            color = ObsidianSurface,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, ObsidianCardBorder, RoundedCornerShape(18.dp))
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Inventory2,
                                    contentDescription = null,
                                    tint = CyanPulse,
                                    modifier = Modifier.size(40.dp)
                                )
                                Text(
                                    text = if (medicationsState.data.isEmpty()) "No Medications Stored" else "No Matching Assets",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = IceWhite
                                )
                                Text(
                                    text = "Scan a medication package with computer vision or log an asset manually to begin expiration tracking.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = SlateSecondary
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    OutlinedButton(onClick = onOpenManualAdd) {
                                        Text("Manual Entry")
                                    }
                                    Button(
                                        onClick = onOpenScanner,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = CyanPulse,
                                            contentColor = ObsidianVoid
                                        )
                                    ) {
                                        Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("CV Scan", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 84.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(filtered, key = { it.id }) { item ->
                                val effective = item.effectiveStatus(nowMs)
                                val daysLeft = item.daysRemaining(nowMs)
                                val isLocked = item.storedStatusEnum() == MedicationStatus.CONSUMED

                                Surface(
                                    color = ObsidianElevated,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, ObsidianCardBorder, RoundedCornerShape(16.dp))
                                        .testTag("medication_card_${item.id}")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.Top
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = item.name,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    color = IceWhite
                                                )
                                                Text(
                                                    text = "${item.sectorEnum().displayName} · ${item.compartment}",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = SlateSecondary
                                                )
                                            }
                                            StatusBadge(effective)
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "LOT ${item.lotNumber} · QTY ${item.quantity}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = CyanPulse
                                            )
                                            Text(
                                                text = when {
                                                    effective == MedicationStatus.CONSUMED -> "DEPLETED"
                                                    daysLeft < 0 -> "EXPIRED ${-daysLeft}d AGO"
                                                    else -> "EXP ${item.expirationText} (${daysLeft}d)"
                                                },
                                                style = MaterialTheme.typography.labelMedium,
                                                color = when {
                                                    daysLeft < 0 -> CrimsonAlert
                                                    daysLeft <= item.alertLeadDays -> AmberCaution
                                                    else -> EmeraldSafe
                                                }
                                            )
                                        }

                                        Text(
                                            text = "Bounds: ${item.minTempC}..${item.maxTempC}°C · Max ${item.maxGForce}G · Alert -${item.alertLeadDays}d",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = SlateSecondary
                                        )

                                        if (!item.notes.isNullOrBlank()) {
                                            Text(
                                                text = item.notes,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = SlateSecondary
                                            )
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.End,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (!isLocked && item.quantity > 0L) {
                                                IconButton(
                                                    onClick = { onConsumeUnit(item) },
                                                    modifier = Modifier.testTag("consume_unit_${item.id}")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.RemoveCircleOutline,
                                                        contentDescription = "Dispense 1 unit",
                                                        tint = CyanPulse
                                                    )
                                                }
                                            }
                                            if (!isLocked) {
                                                IconButton(
                                                    onClick = { onToggleQuarantine(item) },
                                                    modifier = Modifier.testTag("quarantine_${item.id}")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.Shield,
                                                        contentDescription = "Toggle quarantine",
                                                        tint = if (effective == MedicationStatus.QUARANTINED) AmberCaution else SlateSecondary
                                                    )
                                                }
                                            }
                                            IconButton(
                                                onClick = { onDeleteMedication(item) },
                                                modifier = Modifier.testTag("delete_med_${item.id}")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.DeleteOutline,
                                                    contentDescription = "Delete medication",
                                                    tint = CrimsonAlert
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
        }

        FloatingActionButton(
            onClick = onOpenManualAdd,
            containerColor = CyanPulse,
            contentColor = ObsidianVoid,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("add_medication_fab")
        ) {
            Icon(Icons.Filled.Add, contentDescription = "Log medication")
        }
    }
}
