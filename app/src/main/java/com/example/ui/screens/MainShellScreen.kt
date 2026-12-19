package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.vision.ParsedMedicationCandidate
import com.example.ui.auth.signOutOperator
import com.example.ui.components.MedicationEditorSheet
import com.example.ui.components.SyncStatusPill
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.IceWhite
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SlateSecondary
import com.example.ui.viewmodel.MedVaultViewModel

enum class MedVaultTab(val route: String, val icon: ImageVector) {
    COMMAND("command", Icons.Filled.Dashboard),
    SCANNER("scanner", Icons.Filled.CameraAlt),
    VAULT("vault", Icons.Filled.Inventory2),
    TELEMETRY("telemetry", Icons.Filled.Sensors)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainShellScreen(
    viewModel: MedVaultViewModel,
    widthSizeClass: WindowWidthSizeClass
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val prefs by viewModel.preferencesState.collectAsStateWithLifecycle()
    val telemetry by viewModel.liveTelemetry.collectAsStateWithLifecycle()
    val evaluation by viewModel.telemetryEvaluation.collectAsStateWithLifecycle()
    val medicationsState by viewModel.medicationsState.collectAsStateWithLifecycle()
    val stationsState by viewModel.vaultStationsState.collectAsStateWithLifecycle()
    val telemetryHistoryState by viewModel.telemetryHistoryState.collectAsStateWithLifecycle()
    val syncState by viewModel.syncMetadata.collectAsStateWithLifecycle()
    val isMutating by viewModel.isMutating.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableStateOf(MedVaultTab.COMMAND) }
    var editorVisible by remember { mutableStateOf(false) }
    var pendingCandidate by remember { mutableStateOf<ParsedMedicationCandidate?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.toastEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    // BackHandler returns secondary tabs to Command Dashboard
    BackHandler(enabled = selectedTab != MedVaultTab.COMMAND) {
        selectedTab = MedVaultTab.COMMAND
    }

    val useRail = widthSizeClass != WindowWidthSizeClass.Compact

    Scaffold(
        containerColor = ObsidianVoid,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleLarge,
                                color = IceWhite
                            )
                            Text(
                                text = "${prefs.selectedSector.shortCode} // ${prefs.selectedSector.displayName}",
                                style = MaterialTheme.typography.labelSmall,
                                color = CyanPulse
                            )
                        }
                    }
                },
                actions = {
                    SyncStatusPill(
                        syncState = syncState,
                        modifier = Modifier.padding(end = 4.dp)
                    )
                    IconButton(
                        onClick = { signOutOperator(credentialManager, scope) },
                        modifier = Modifier.testTag("sign_out_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Logout,
                            contentDescription = stringResource(R.string.sign_out),
                            tint = SlateSecondary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = ObsidianSurface,
                    titleContentColor = IceWhite
                )
            )
        },
        bottomBar = {
            if (!useRail) {
                NavigationBar(
                    containerColor = ObsidianSurface,
                    modifier = Modifier.navigationBarsPadding()
                ) {
                    MedVaultTab.entries.forEach { tab ->
                        val label = when (tab) {
                            MedVaultTab.COMMAND -> stringResource(R.string.nav_command)
                            MedVaultTab.SCANNER -> stringResource(R.string.nav_scanner)
                            MedVaultTab.VAULT -> stringResource(R.string.nav_vault)
                            MedVaultTab.TELEMETRY -> stringResource(R.string.nav_telemetry)
                        }
                        NavigationBarItem(
                            selected = selectedTab == tab,
                            onClick = { selectedTab = tab },
                            icon = { Icon(tab.icon, contentDescription = label) },
                            label = { Text(label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = CyanPulse,
                                selectedTextColor = CyanPulse,
                                indicatorColor = CyanContainer,
                                unselectedIconColor = SlateSecondary,
                                unselectedTextColor = SlateSecondary
                            ),
                            modifier = Modifier.testTag("nav_tab_${tab.route}")
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(ObsidianVoid)
        ) {
            if (useRail) {
                NavigationRail(containerColor = ObsidianSurface) {
                    Spacer(Modifier.size(12.dp))
                    MedVaultTab.entries.forEach { tab ->
                        val label = when (tab) {
                            MedVaultTab.COMMAND -> stringResource(R.string.nav_command)
                            MedVaultTab.SCANNER -> stringResource(R.string.nav_scanner)
                            MedVaultTab.VAULT -> stringResource(R.string.nav_vault)
                            MedVaultTab.TELEMETRY -> stringResource(R.string.nav_telemetry)
                        }
                        NavigationRailItem(
                            selected = selectedTab == tab,
                            onClick = { selectedTab = tab },
                            icon = { Icon(tab.icon, contentDescription = label) },
                            label = { Text(label) },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = CyanPulse,
                                selectedTextColor = CyanPulse,
                                indicatorColor = CyanContainer,
                                unselectedIconColor = SlateSecondary,
                                unselectedTextColor = SlateSecondary
                            ),
                            modifier = Modifier.testTag("nav_rail_${tab.route}")
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize(),
                contentAlignment = Alignment.TopCenter
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 840.dp)
                ) {
                    when (selectedTab) {
                        MedVaultTab.COMMAND -> CommandDashboardScreen(
                            prefs = prefs,
                            telemetry = telemetry,
                            evaluation = evaluation,
                            medicationsState = medicationsState,
                            stationsState = stationsState,
                            isMutating = isMutating,
                            onSelectSector = viewModel::selectSector,
                            onOpenScanner = { selectedTab = MedVaultTab.SCANNER },
                            onOpenVault = { selectedTab = MedVaultTab.VAULT },
                            onLogTelemetry = viewModel::logCurrentTelemetrySnapshot,
                            onRunExpiryScan = viewModel::runExpirationAlertScanNow,
                            onResetPeakGForce = viewModel::resetPeakGForce
                        )
                        MedVaultTab.SCANNER -> VisionScannerScreen(
                            onCommitCandidate = { candidate ->
                                pendingCandidate = candidate
                                editorVisible = true
                            }
                        )
                        MedVaultTab.VAULT -> InventoryVaultScreen(
                            medicationsState = medicationsState,
                            onOpenManualAdd = {
                                pendingCandidate = null
                                editorVisible = true
                            },
                            onOpenScanner = { selectedTab = MedVaultTab.SCANNER },
                            onConsumeUnit = viewModel::consumeOneUnit,
                            onToggleQuarantine = viewModel::toggleQuarantine,
                            onDeleteMedication = viewModel::deleteMedication
                        )
                        MedVaultTab.TELEMETRY -> TelemetryAndSectorsScreen(
                            prefs = prefs,
                            syncState = syncState,
                            liveTelemetry = telemetry,
                            stationsState = stationsState,
                            telemetryHistoryState = telemetryHistoryState,
                            isMutating = isMutating,
                            onSelectSector = viewModel::selectSector,
                            onSaveStation = viewModel::saveVaultStationProfile,
                            onLogTelemetrySnapshot = viewModel::logCurrentTelemetrySnapshot,
                            onRunExpiryScan = viewModel::runExpirationAlertScanNow
                        )
                    }
                }
            }
        }
    }

    if (editorVisible) {
        MedicationEditorSheet(
            initialCandidate = pendingCandidate,
            activeSector = prefs.selectedSector,
            isSaving = isMutating,
            onDismiss = { editorVisible = false },
            onConfirmSave = { name, category, sector, compartment, lot, barcode, qty, expIso, minT, maxT, maxG, leadDays, source, conf, notes ->
                viewModel.addMedication(
                    name = name,
                    category = category,
                    sector = sector,
                    compartment = compartment,
                    lotNumber = lot,
                    barcodeValue = barcode,
                    quantity = qty,
                    expirationIso = expIso,
                    minTempC = minT,
                    maxTempC = maxT,
                    maxGForce = maxG,
                    alertLeadDays = leadDays,
                    detectionSource = source,
                    scanConfidence = conf,
                    notes = notes,
                    onSuccess = {
                        editorVisible = false
                        pendingCandidate = null
                        selectedTab = MedVaultTab.VAULT
                    }
                )
            }
        )
    }
}
