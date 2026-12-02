package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.model.ConnectionStage
import com.example.core.model.VehicleProfile
import com.example.data.preferences.AppSettingsState
import com.example.obd.dtc.DecodedDtc
import com.example.obd.dtc.DtcDatabase
import com.example.obd.dtc.DtcScope
import com.example.obd.dtc.DtcStatusCategory
import com.example.obd.pid.PidRegistry
import com.example.obd.protocol.DiagnosticScanResult
import com.example.ui.DiagnosticScanProgress
import com.example.ui.components.DemoModeBanner
import com.example.ui.components.ParkedOnlyBanner
import com.example.ui.theme.CockpitBorder
import com.example.ui.theme.CockpitSurface
import com.example.ui.theme.StatusFault
import com.example.ui.theme.StatusFaultBg
import com.example.ui.theme.StatusStale
import com.example.ui.theme.StatusValid
import com.example.ui.theme.StatusValidBg
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.TelemetryMonoSmall
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextSecondary

@Composable
fun DiagnosticsSummaryScreen(
    connectionStage: ConnectionStage,
    isDemoMode: Boolean,
    scanProgress: DiagnosticScanProgress,
    scanResult: DiagnosticScanResult?,
    onRunScan: () -> Unit,
    onOpenDtcList: () -> Unit,
    onOpenReadiness: () -> Unit,
    onOpenFreezeFrame: () -> Unit,
    onOpenAl4Page: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Diagnostics & DTC Scan", style = MaterialTheme.typography.headlineMedium)
                if (isDemoMode) DemoModeBanner()
                ParkedOnlyBanner()

                Button(
                    onClick = onRunScan,
                    enabled = connectionStage.isVehicleReady && !scanProgress.isRunning,
                    modifier = Modifier.fillMaxWidth().height(52.dp).testTag("run_full_scan_button")
                ) {
                    Icon(Icons.Default.Build, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (scanProgress.isRunning) "Scanning ECU..." else "Run Full OBD-II Diagnostic Scan")
                }

                if (scanProgress.isRunning) {
                    LinearProgressIndicator(
                        progress = { scanProgress.progressFraction },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(scanProgress.stepLabel, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                }

                if (!scanProgress.errorMessage.isNullOrBlank()) {
                    Surface(
                        color = StatusFaultBg,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, StatusFault)
                    ) {
                        Text(
                            text = scanProgress.errorMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = StatusFault,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        }

        if (scanResult != null) {
            item {
                val milOn = scanResult.readiness?.milOn == true
                Surface(
                    color = if (milOn) StatusFaultBg else StatusValidBg,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, if (milOn) StatusFault else StatusValid)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (milOn) Icons.Default.Warning else Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = if (milOn) StatusFault else StatusValid
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = if (milOn) "Check Engine Light (MIL) ON" else "Check Engine Light (MIL) OFF",
                                style = MaterialTheme.typography.titleMedium,
                                color = if (milOn) StatusFault else StatusValid
                            )
                            Text(
                                text = "Stored: ${scanResult.storedDtcs.size} • Pending: ${scanResult.pendingDtcs.size} • Permanent: ${if (scanResult.permanentDtcSupported) scanResult.permanentDtcs.size else "Unsupported"}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary
                            )
                            Text(
                                text = "VIN (Mode $09): ${scanResult.vin ?: "Not reported / unsupported"}",
                                style = TelemetryMonoSmall,
                                color = TextMuted
                            )
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    NavCard(
                        title = "Trouble Codes",
                        subtitle = "${scanResult.storedDtcs.size + scanResult.pendingDtcs.size} active",
                        onClick = onOpenDtcList,
                        modifier = Modifier.weight(1f)
                    )
                    NavCard(
                        title = "Readiness",
                        subtitle = "${scanResult.readiness?.monitors?.count { it.ready } ?: 0} ready",
                        onClick = onOpenReadiness,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    NavCard(
                        title = "Freeze Frame",
                        subtitle = scanResult.freezeFrameTriggerDtc ?: "No snapshot",
                        onClick = onOpenFreezeFrame,
                        modifier = Modifier.weight(1f)
                    )
                    NavCard(
                        title = "AL4 Gearbox",
                        subtitle = "Profile & status",
                        onClick = onOpenAl4Page,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item {
                Surface(
                    color = CockpitSurface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, CockpitBorder)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Standard OBD-II Service Support", style = MaterialTheme.typography.titleMedium)
                        Text("• Mode $01 Live PIDs: Supported (${scanResult.supportedMode01Pids.size} PIDs)", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        Text("• Mode $02 Freeze Frame: ${if (scanResult.freezeFrameReadings.isNotEmpty()) "Available" else "Empty / Unsupported"}", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        Text("• Mode $03 / $07 DTCs: Supported", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        Text("• Mode $0A Permanent DTCs: ${if (scanResult.permanentDtcSupported) "Supported" else "Unsupported on this ECU"}", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        Text("• Mode $06 Onboard Monitors: ${if (scanResult.mode06Supported) "Supported (${scanResult.mode06Results.size} tests)" else "Unsupported"}", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        Text("• Mode $09 VIN: ${if (scanResult.vin != null) "Supported" else "Unsupported / Empty"}", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                    }
                }
            }

            if (scanResult.mode06Results.isNotEmpty()) {
                item {
                    Text("Mode $06 Onboard Monitor Tests", style = MaterialTheme.typography.titleMedium)
                }
                items(scanResult.mode06Results) { m ->
                    Surface(
                        color = CockpitSurface,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, CockpitBorder)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("MID $${m.midHex} • TID $${m.tidHex} (UAS $${m.uasHex})", style = TelemetryMonoSmall)
                                Text("Value: ${m.rawValue} (Range ${m.minLimit}..${m.maxLimit})", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                            }
                            Text(
                                text = if (m.passed) "PASS" else "OUT OF RANGE",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (m.passed) StatusValid else StatusFault
                            )
                        }
                    }
                }
            }
        } else {
            item {
                OutlinedButton(
                    onClick = onOpenDtcList,
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text("Browse Offline DTC Reference Database")
                }
            }
        }
    }
}

@Composable
private fun NavCard(title: String, subtitle: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        color = CockpitSurface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, CockpitBorder)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DtcListScreen(
    connectionStage: ConnectionStage,
    isDemoMode: Boolean,
    scanResult: DiagnosticScanResult?,
    vehicles: List<VehicleProfile>,
    activeVehicle: VehicleProfile?,
    onOpenDtcDetail: (DecodedDtc) -> Unit,
    onClearCodesConfirmed: (String) -> Unit,
    onBack: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) } // 0=Stored, 1=Pending, 2=Permanent, 3=Reference DB
    var dbQuery by remember { mutableStateOf("") }
    var showClearDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Diagnostic Trouble Codes") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (isDemoMode) DemoModeBanner()
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(selected = selectedTab == 0, onClick = { selectedTab = 0 }, label = { Text("Stored (${scanResult?.storedDtcs?.size ?: 0})") })
                        FilterChip(selected = selectedTab == 1, onClick = { selectedTab = 1 }, label = { Text("Pending (${scanResult?.pendingDtcs?.size ?: 0})") })
                        FilterChip(selected = selectedTab == 2, onClick = { selectedTab = 2 }, label = { Text("Permanent (${scanResult?.permanentDtcs?.size ?: 0})") })
                        FilterChip(selected = selectedTab == 3, onClick = { selectedTab = 3 }, label = { Text("DTC Reference DB") })
                    }
                }
            }

            if (selectedTab < 3) {
                val list = when (selectedTab) {
                    0 -> scanResult?.storedDtcs.orEmpty()
                    1 -> scanResult?.pendingDtcs.orEmpty()
                    else -> scanResult?.permanentDtcs.orEmpty()
                }
                if (selectedTab == 2 && scanResult?.permanentDtcSupported == false) {
                    item {
                        Text("Mode $0A Permanent DTCs are not supported by this ECU.", color = TextMuted)
                    }
                } else if (list.isEmpty()) {
                    item {
                        Surface(
                            color = CockpitSurface,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, CockpitBorder)
                        ) {
                            Text(
                                text = "No ${DtcStatusCategory.entries[selectedTab].label.lowercase()} DTCs reported.",
                                modifier = Modifier.padding(16.dp),
                                color = TextSecondary
                            )
                        }
                    }
                } else {
                    items(list) { dtc ->
                        Surface(
                            modifier = Modifier.fillMaxWidth().clickable { onOpenDtcDetail(dtc) },
                            color = CockpitSurface,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, CockpitBorder)
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(dtc.code, style = MaterialTheme.typography.headlineMedium, color = StatusFault)
                                    Text(dtc.scope.label, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                                }
                                Text(dtc.description, style = MaterialTheme.typography.titleMedium)
                                Text("${dtc.status.serviceCode} • Raw ${dtc.rawHex} • ECU ${dtc.sourceEcu ?: "Default"}", style = TelemetryMonoSmall, color = TextMuted)
                            }
                        }
                    }
                }

                item {
                    Spacer(Modifier.height(6.dp))
                    ParkedOnlyBanner("Clearing codes resets readiness monitors and does not fix underlying faults.")
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { showClearDialog = true },
                        enabled = connectionStage.isVehicleReady,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = StatusFault),
                        modifier = Modifier.fillMaxWidth().height(50.dp).testTag("open_clear_dtc_dialog_button")
                    ) {
                        Icon(Icons.Default.DeleteForever, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Clear Emissions DTCs (Mode $04)")
                    }
                }
            } else {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Database ${DtcDatabase.DATABASE_VERSION} • ${DtcDatabase.SOURCE_ATTRIBUTION}",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                        OutlinedTextField(
                            value = dbQuery,
                            onValueChange = { dbQuery = it },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            placeholder = { Text("Search code or symptom (e.g. P0116, O2, misfire)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                val refList = DtcDatabase.search(dbQuery)
                items(refList, key = { it.code }) { entry ->
                    Surface(
                        color = CockpitSurface,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, CockpitBorder)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(entry.code, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                                Text(entry.scope.label, style = MaterialTheme.typography.labelSmall, color = TextMuted)
                            }
                            Text(entry.title, style = MaterialTheme.typography.titleMedium)
                            Text(entry.details, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        }
                    }
                }
            }
        }
    }

    if (showClearDialog) {
        var selectedVehId by remember { mutableStateOf(activeVehicle?.id ?: vehicles.firstOrNull()?.id ?: "") }
        var confirmChecked by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Confirm Mode $04 Code Clear") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.clear_dtc_warning), style = MaterialTheme.typography.bodyMedium, color = StatusStale)
                    Text("Select target vehicle to confirm:", style = MaterialTheme.typography.titleMedium)
                    vehicles.forEach { v ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { selectedVehId = v.id },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = selectedVehId == v.id, onClick = { selectedVehId = v.id })
                            Text("${v.displayName} (${v.engineCode})", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { confirmChecked = !confirmChecked },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = confirmChecked, onCheckedChange = { confirmChecked = it })
                        Text("I am safely parked and understand clearing DTCs does not repair the fault.", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearDialog = false
                        onClearCodesConfirmed(selectedVehId)
                    },
                    enabled = confirmChecked && selectedVehId.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = StatusFault),
                    modifier = Modifier.testTag("confirm_clear_dtc_button")
                ) {
                    Text("Clear Codes Now")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DtcDetailScreen(
    code: String,
    statusName: String,
    scanResult: DiagnosticScanResult?,
    dtcNotes: Map<String, String>,
    settings: AppSettingsState,
    onSaveNote: (String, String) -> Unit,
    onBack: () -> Unit
) {
    val allScanned = scanResult?.let { it.storedDtcs + it.pendingDtcs + it.permanentDtcs }.orEmpty()
    val dtc = allScanned.firstOrNull { it.code.equals(code, true) && it.status.name == statusName }
    val dbEntry = DtcDatabase.lookup(code)
    var noteText by remember(code, dtcNotes[code]) { mutableStateOf(dtcNotes[code].orEmpty()) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("DTC $code") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                color = CockpitSurface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, StatusFault.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(code, style = MaterialTheme.typography.displayMedium, color = StatusFault)
                    Text(dtc?.description ?: dbEntry?.title ?: "Unknown code", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = "${dtc?.scope?.label ?: dbEntry?.scope?.label ?: DtcScope.GENERIC_SAE.label} • ${dtc?.systemCategory ?: dbEntry?.system ?: ""}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(dtc?.notesHint ?: dbEntry?.details ?: "", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                    if (dtc != null) {
                        Text("Service: ${dtc.status.serviceCode} • Raw Bytes: ${dtc.rawHex} • Source ECU: ${dtc.sourceEcu ?: "Default"}", style = TelemetryMonoSmall, color = TextMuted)
                    }
                }
            }

            if (scanResult?.freezeFrameTriggerDtc?.equals(code, true) == true && scanResult.freezeFrameReadings.isNotEmpty()) {
                Surface(
                    color = CockpitSurface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, CockpitBorder)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Linked Freeze-Frame Snapshot (Mode $02)", style = MaterialTheme.typography.titleMedium)
                        scanResult.freezeFrameReadings.forEach { r ->
                            val def = PidRegistry.findByPid(r.pid)
                            if (def != null) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(def.name, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                                    Text("${def.formatValue(r.metricValue, settings.unitSystem)} ${def.unitFor(settings.unitSystem)}", style = TelemetryMonoSmall)
                                }
                            }
                        }
                    }
                }
            }

            OutlinedTextField(
                value = noteText,
                onValueChange = { noteText = it },
                label = { Text("Diagnostic Notes for $code") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3
            )
            Button(
                onClick = { onSaveNote(code, noteText) },
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Text("Save Note")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FreezeFrameScreen(
    scanResult: DiagnosticScanResult?,
    settings: AppSettingsState,
    onBack: () -> Unit
) {
    var selectedFrame by remember { mutableIntStateOf(0) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Freeze-Frame Data (Mode $02)") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (0..2).forEach { frame ->
                    FilterChip(
                        selected = selectedFrame == frame,
                        onClick = { selectedFrame = frame },
                        label = { Text("Frame #$frame") }
                    )
                }
            }

            if (selectedFrame != 0 || scanResult == null || scanResult.freezeFrameReadings.isEmpty()) {
                Surface(
                    color = CockpitSurface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, CockpitBorder)
                ) {
                    Text(
                        text = if (selectedFrame != 0) "No freeze-frame snapshot recorded in Frame #$selectedFrame."
                        else "No freeze-frame data available. Run a diagnostic scan when a stored fault is present.",
                        modifier = Modifier.padding(16.dp),
                        color = TextSecondary
                    )
                }
            } else {
                Surface(
                    color = StatusWarningBg,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, StatusStale)
                ) {
                    Text(
                        text = "Triggering DTC: ${scanResult.freezeFrameTriggerDtc ?: "Unknown"}",
                        style = MaterialTheme.typography.titleMedium,
                        color = StatusStale,
                        modifier = Modifier.padding(14.dp)
                    )
                }
                scanResult.freezeFrameReadings.forEach { reading ->
                    val def = PidRegistry.findByPid(reading.pid) ?: return@forEach
                    Surface(
                        color = CockpitSurface,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, CockpitBorder)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(def.name, style = MaterialTheme.typography.titleMedium)
                                Text("Mode $02 PID $${def.pidHex} • Raw ${reading.rawHex}", style = TelemetryMonoSmall, color = TextMuted)
                            }
                            Text(
                                text = "${def.formatValue(reading.metricValue, settings.unitSystem)} ${def.unitFor(settings.unitSystem)}",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReadinessScreen(
    scanResult: DiagnosticScanResult?,
    onBack: () -> Unit
) {
    val readiness = scanResult?.readiness
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Readiness Monitors ($01 $01)") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Surface(
                    color = CockpitSurface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, CockpitBorder)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("What Readiness States Mean", style = MaterialTheme.typography.titleMedium)
                        Text("• Ready (Complete): The ECU finished self-testing this system since the last code clear.", style = MaterialTheme.typography.bodyMedium, color = StatusValid)
                        Text("• Not Ready (Incomplete): Drive-cycle conditions have not yet allowed this self-test to finish (normal after clearing codes or disconnecting battery).", style = MaterialTheme.typography.bodyMedium, color = StatusStale)
                        Text("• Unsupported: This vehicle/ECU does not include this emissions monitor.", style = MaterialTheme.typography.bodyMedium, color = TextMuted)
                    }
                }
            }

            if (readiness == null) {
                item {
                    Text("Run a diagnostic scan first to query Mode $01 PID $01 readiness bytes.", color = TextMuted)
                }
            } else {
                item {
                    Surface(
                        color = if (readiness.milOn) StatusFaultBg else StatusValidBg,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, if (readiness.milOn) StatusFault else StatusValid)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                            Text(
                                text = "MIL Status: ${if (readiness.milOn) "ON" else "OFF"} • Emission DTC Count: ${readiness.dtcCount}",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Ignition Type: ${if (readiness.isCompressionIgnition) "Compression (Diesel)" else "Spark (Petrol)"} • Raw: ${readiness.rawBytesHex}",
                                style = TelemetryMonoSmall,
                                color = TextSecondary
                            )
                        }
                    }
                }

                items(readiness.monitors, key = { it.id }) { m ->
                    val (label, color) = when {
                        !m.supported -> "Unsupported" to TextMuted
                        m.ready -> "Ready" to StatusValid
                        else -> "Not Ready" to StatusStale
                    }
                    Surface(
                        color = CockpitSurface,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, CockpitBorder)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(m.name, style = MaterialTheme.typography.titleMedium)
                                Text(label, style = MaterialTheme.typography.labelLarge, color = color)
                            }
                            Text(m.plainExplanation, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        }
                    }
                }
            }
        }
    }
}
