package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.core.model.AdapterInfo
import com.example.core.model.AdapterType
import com.example.core.model.CompatibilityLevel
import com.example.core.model.ConnectionStage
import com.example.core.model.LogDirection
import com.example.core.model.RawProtocolLogEntry
import com.example.core.model.TransportEndpoint
import com.example.ui.components.DemoModeBanner
import com.example.ui.theme.CockpitBorder
import com.example.ui.theme.CockpitSurface
import com.example.ui.theme.CockpitSurfaceHigh
import com.example.ui.theme.StatusFault
import com.example.ui.theme.StatusFaultBg
import com.example.ui.theme.StatusStale
import com.example.ui.theme.StatusValid
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.TelemetryMonoSmall
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdapterConnectScreen(
    connectionStage: ConnectionStage,
    adapterInfo: AdapterInfo?,
    isDemoMode: Boolean,
    isScanning: Boolean,
    discoveredAdapters: List<TransportEndpoint>,
    savedAdapters: List<TransportEndpoint>,
    protocolLogs: List<RawProtocolLogEntry>,
    connectionError: String?,
    defaultWifiIp: String,
    defaultWifiPort: Int,
    onRefreshLists: () -> Unit,
    onStartScan: (scanClassic: Boolean, scanBle: Boolean) -> Unit,
    onStopScan: () -> Unit,
    onConnectEndpoint: (TransportEndpoint) -> Unit,
    onConnectUsb: (TransportEndpoint) -> Unit,
    onConnectWifi: (String, Int) -> Unit,
    onStartDemoMode: () -> Unit,
    onRetryVehicleProbe: () -> Unit,
    onRunCompatibilityTest: () -> Unit,
    onDisconnect: () -> Unit,
    onRenameAdapter: (TransportEndpoint, String) -> Unit,
    onDeleteSavedAdapter: (String) -> Unit,
    onClearLogs: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val requiredBtPermissions = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(
                Manifest.permission.BLUETOOTH,
                Manifest.permission.BLUETOOTH_ADMIN,
                Manifest.permission.ACCESS_FINE_LOCATION
            )
        }
    }

    var hasBtPermission by remember {
        mutableStateOf(
            requiredBtPermissions.all {
                ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
            }
        )
    }

    val btPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        hasBtPermission = results.values.all { it }
        if (hasBtPermission) {
            onStartScan(true, true)
        }
    }

    var selectedTab by remember { mutableStateOf(0) } // 0=BT/BLE, 1=Wi-Fi, 2=USB, 3=Logs
    var wifiIp by remember(defaultWifiIp) { mutableStateOf(defaultWifiIp) }
    var wifiPortText by remember(defaultWifiPort) { mutableStateOf(defaultWifiPort.toString()) }
    var renameTarget by remember { mutableStateOf<TransportEndpoint?>(null) }
    var renameInput by remember { mutableStateOf("") }

    LaunchedEffect(hasBtPermission) {
        onRefreshLists()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Adapter & Connection") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                if (isDemoMode) DemoModeBanner()
            }

            // Two-tier connection diagnostic status card (Adapter vs Vehicle ECU)
            item {
                Surface(
                    color = CockpitSurface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, CockpitBorder)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Connection Pipeline Status", style = MaterialTheme.typography.titleMedium)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("1. Phone → Adapter:", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                            val adapterOk = connectionStage != ConnectionStage.DISCONNECTED && connectionStage != ConnectionStage.ERROR
                            Text(
                                text = if (adapterOk) "Connected (${adapterInfo?.endpoint?.adapterType?.shortLabel ?: "Active"})" else connectionStage.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (adapterOk) StatusValid else TextMuted
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("2. Adapter → Vehicle ECU:", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                            Text(
                                text = when {
                                    connectionStage.isVehicleReady -> "ECU Responding"
                                    connectionStage == ConnectionStage.ADAPTER_READY_NO_VEHICLE -> "No ECU Response Yet"
                                    else -> "Not Probed"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = when {
                                    connectionStage.isVehicleReady -> StatusValid
                                    connectionStage == ConnectionStage.ADAPTER_READY_NO_VEHICLE -> StatusStale
                                    else -> TextMuted
                                }
                            )
                        }

                        if (adapterInfo != null) {
                            Text(
                                text = "ELM ID: ${adapterInfo.elmVersion ?: "Unknown"} | Voltage: ${adapterInfo.batteryVoltageText ?: "—"} | Signal: ${adapterInfo.signalQualityLabel}",
                                style = TelemetryMonoSmall,
                                color = TextSecondary
                            )
                            Text(
                                text = "Protocol: ${adapterInfo.detectedProtocol ?: "Pending vehicle probe"} | Last RTT: ${adapterInfo.lastResponseTimeMs?.let { "$it ms" } ?: "—"}",
                                style = TelemetryMonoSmall,
                                color = TextMuted
                            )
                        }

                        if (!connectionError.isNullOrBlank()) {
                            Surface(
                                color = StatusFaultBg,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, StatusFault.copy(alpha = 0.5f))
                            ) {
                                Text(
                                    text = connectionError,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = StatusFault,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }

                        if (connectionStage != ConnectionStage.DISCONNECTED) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (connectionStage == ConnectionStage.ADAPTER_READY_NO_VEHICLE) {
                                    Button(
                                        onClick = onRetryVehicleProbe,
                                        modifier = Modifier.weight(1f).height(48.dp)
                                    ) {
                                        Text("Probe ECU")
                                    }
                                }
                                OutlinedButton(
                                    onClick = onRunCompatibilityTest,
                                    modifier = Modifier.weight(1f).height(48.dp)
                                ) {
                                    Text("Comms Test")
                                }
                                OutlinedButton(
                                    onClick = onDisconnect,
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = StatusFault),
                                    modifier = Modifier.weight(1f).height(48.dp)
                                ) {
                                    Text("Disconnect")
                                }
                            }
                        }
                    }
                }
            }

            // Adapter Compatibility Report
            val compat = adapterInfo?.compatibilityReport
            if (compat != null) {
                item {
                    val (cColor, cBg) = when (compat.level) {
                        CompatibilityLevel.VERIFIED_GOOD -> StatusValid to CockpitSurface
                        CompatibilityLevel.CAUTION_LIMITED -> StatusStale to StatusWarningBg
                        CompatibilityLevel.INCOMPATIBLE_OR_CLONE_RISK -> StatusFault to StatusFaultBg
                        CompatibilityLevel.NOT_TESTED -> TextSecondary to CockpitSurface
                    }
                    Surface(
                        color = cBg,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, cColor.copy(alpha = 0.6f))
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (compat.level == CompatibilityLevel.VERIFIED_GOOD) Icons.Default.CheckCircle else Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = cColor,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Adapter Compatibility Check", style = MaterialTheme.typography.titleMedium, color = cColor)
                            }
                            Text(
                                text = "ATAL (Long Frames): ${if (compat.supportsAtal) "OK" else "No"} • ATH1 (Headers): ${if (compat.supportsHeaders) "OK" else "No"} • ATSP0 (Auto): ${if (compat.supportsAtsp0) "OK" else "No"}",
                                style = TelemetryMonoSmall,
                                color = TextSecondary
                            )
                            compat.advisories.forEach { adv ->
                                Text("• $adv", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                            }
                        }
                    }
                }
            }

            // Transport Tabs
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(selected = selectedTab == 0, onClick = { selectedTab = 0 }, label = { Text("BT / BLE") })
                    FilterChip(selected = selectedTab == 1, onClick = { selectedTab = 1 }, label = { Text("Wi-Fi") })
                    FilterChip(selected = selectedTab == 2, onClick = { selectedTab = 2 }, label = { Text("USB") })
                    FilterChip(selected = selectedTab == 3, onClick = { selectedTab = 3 }, label = { Text("Raw Log (${protocolLogs.size})") })
                }
            }

            when (selectedTab) {
                0 -> {
                    item {
                        if (!hasBtPermission) {
                            Surface(
                                color = StatusWarningBg,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, StatusStale.copy(alpha = 0.5f))
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text("Bluetooth Permission Required", style = MaterialTheme.typography.titleMedium, color = StatusStale)
                                    Text(
                                        text = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                            "Android 12+ requires BLUETOOTH_SCAN (configured with neverForLocation) and BLUETOOTH_CONNECT to discover and connect to your ELM327/STN OBD-II adapter."
                                        } else {
                                            "Android 11 and earlier require Bluetooth and Location permission while scanning for nearby Bluetooth Classic/BLE OBD-II adapters. Your location is never recorded or transmitted."
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextSecondary
                                    )
                                    Button(
                                        onClick = { btPermissionLauncher.launch(requiredBtPermissions) },
                                        modifier = Modifier.fillMaxWidth().height(48.dp)
                                    ) {
                                        Text("Grant Bluetooth Permissions")
                                    }
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { if (isScanning) onStopScan() else onStartScan(true, true) },
                                    modifier = Modifier.weight(1f).height(48.dp).testTag("scan_bt_button")
                                ) {
                                    Icon(Icons.Default.Bluetooth, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (isScanning) "Stop Scan" else "Scan BT & BLE")
                                }
                                OutlinedButton(
                                    onClick = onStartDemoMode,
                                    modifier = Modifier.height(48.dp).testTag("adapter_demo_button")
                                ) {
                                    Icon(Icons.Default.Science, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Demo ECU")
                                }
                            }
                        }
                    }

                    if (savedAdapters.isNotEmpty()) {
                        item {
                            Text("Saved Adapters", style = MaterialTheme.typography.titleMedium, color = TextSecondary)
                        }
                        items(savedAdapters, key = { "saved_${it.id}" }) { ep ->
                            AdapterEndpointRow(
                                endpoint = ep,
                                onConnect = {
                                    if (ep.adapterType == AdapterType.USB_SERIAL) onConnectUsb(ep)
                                    else onConnectEndpoint(ep)
                                },
                                onRename = {
                                    renameTarget = ep
                                    renameInput = ep.effectiveName
                                },
                                onDelete = { onDeleteSavedAdapter(ep.id) }
                            )
                        }
                    }

                    val btDiscovered = discoveredAdapters.filter {
                        it.adapterType == AdapterType.BLUETOOTH_CLASSIC || it.adapterType == AdapterType.BLUETOOTH_LE
                    }
                    item {
                        Text(
                            text = if (btDiscovered.isEmpty()) "No paired/nearby Bluetooth OBD adapters found yet." else "Paired & Discovered Bluetooth Adapters",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextSecondary
                        )
                    }
                    items(btDiscovered, key = { "disc_${it.id}" }) { ep ->
                        AdapterEndpointRow(
                            endpoint = ep,
                            onConnect = { onConnectEndpoint(ep) },
                            onRename = null,
                            onDelete = null
                        )
                    }
                }

                1 -> {
                    item {
                        Surface(
                            color = CockpitSurface,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, CockpitBorder)
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text("Wi-Fi OBD-II Adapter (TCP/IP)", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "Connect your phone to the adapter's Wi-Fi access point first. Common ELM327 Wi-Fi defaults are 192.168.0.10:35000.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary
                                )
                                OutlinedTextField(
                                    value = wifiIp,
                                    onValueChange = { wifiIp = it },
                                    label = { Text("Adapter IP Address") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = wifiPortText,
                                    onValueChange = { wifiPortText = it.filter { ch -> ch.isDigit() } },
                                    label = { Text("TCP Port") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(
                                    onClick = {
                                        val port = wifiPortText.toIntOrNull() ?: 35000
                                        onConnectWifi(wifiIp.trim(), port)
                                    },
                                    modifier = Modifier.fillMaxWidth().height(48.dp)
                                ) {
                                    Icon(Icons.Default.Wifi, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Connect via Wi-Fi TCP")
                                }
                            }
                        }
                    }
                }

                2 -> {
                    val usbList = discoveredAdapters.filter { it.adapterType == AdapterType.USB_SERIAL }
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("USB Host Serial Adapters", style = MaterialTheme.typography.titleMedium)
                            OutlinedButton(onClick = onRefreshLists, modifier = Modifier.height(48.dp)) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Refresh")
                            }
                        }
                        Text(
                            text = "Supports USB OTG CDC-ACM, FTDI, CP210x, and CH340 ELM/STN adapters on USB-Host-capable Android devices.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                    if (usbList.isEmpty()) {
                        item {
                            Surface(
                                color = CockpitSurface,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, CockpitBorder)
                            ) {
                                Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Usb, contentDescription = null, tint = TextMuted)
                                    Spacer(Modifier.width(10.dp))
                                    Text("No USB serial OBD adapter detected on OTG port.", color = TextMuted)
                                }
                            }
                        }
                    } else {
                        items(usbList, key = { it.id }) { ep ->
                            AdapterEndpointRow(
                                endpoint = ep,
                                onConnect = { onConnectUsb(ep) },
                                onRename = null,
                                onDelete = null
                            )
                        }
                    }
                }

                3 -> {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Raw TX/RX Protocol Log", style = MaterialTheme.typography.titleMedium)
                            Row {
                                IconButton(onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    val dump = protocolLogs.joinToString("\n") { "[${it.direction}] ${it.payload}" }
                                    cm.setPrimaryClip(ClipData.newPlainText("OBD Protocol Log", dump))
                                }) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy raw protocol log")
                                }
                                TextButton(onClick = onClearLogs) { Text("Clear") }
                            }
                        }
                    }
                    items(protocolLogs.reversed(), key = { it.id }) { entry ->
                        val color = when (entry.direction) {
                            LogDirection.TX -> MaterialTheme.colorScheme.primary
                            LogDirection.RX -> StatusValid
                            LogDirection.ERROR -> StatusFault
                            LogDirection.INFO -> TextSecondary
                        }
                        Text(
                            text = "${entry.direction.name.padEnd(5)} ${entry.payload}${entry.latencyMs?.let { " (${it}ms)" } ?: ""}",
                            style = TelemetryMonoSmall,
                            color = color,
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename Saved Adapter") },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    label = { Text("Custom Adapter Name") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    onRenameAdapter(target, renameInput)
                    renameTarget = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun AdapterEndpointRow(
    endpoint: TransportEndpoint,
    onConnect: () -> Unit,
    onRename: (() -> Unit)?,
    onDelete: (() -> Unit)?
) {
    Surface(
        color = CockpitSurface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, CockpitBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(endpoint.effectiveName, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "${endpoint.adapterType.shortLabel} • ${endpoint.address}${endpoint.rssiDbm?.let { " • $it dBm" } ?: ""}",
                    style = TelemetryMonoSmall,
                    color = TextSecondary
                )
            }
            if (onRename != null) {
                IconButton(onClick = onRename) {
                    Icon(Icons.Default.Edit, contentDescription = "Rename adapter")
                }
            }
            if (onDelete != null) {
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = "Remove saved adapter")
                }
            }
            Button(
                onClick = onConnect,
                modifier = Modifier.height(48.dp)
            ) {
                Text("Connect")
            }
        }
    }
}
