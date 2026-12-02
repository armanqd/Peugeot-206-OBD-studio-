package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DashboardCustomize
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.model.AlertEvent
import com.example.core.model.ConnectionStage
import com.example.core.model.VehicleProfile
import com.example.data.preferences.AppSettingsState
import com.example.obd.pid.PidReading
import com.example.obd.pid.PidRegistry
import com.example.ui.ActiveRecordingStats
import com.example.ui.RecordingState
import com.example.ui.components.ConnectionStatusHeaderBar
import com.example.ui.components.DemoModeBanner
import com.example.ui.components.ParkedOnlyBanner
import com.example.ui.components.TelemetryGaugeCard
import com.example.ui.theme.CockpitBorder
import com.example.ui.theme.CockpitSurface
import com.example.ui.theme.CockpitSurfaceHigh
import com.example.ui.theme.StatusFault
import com.example.ui.theme.StatusFaultBg
import com.example.ui.theme.StatusStale
import com.example.ui.theme.TextSecondary

@Composable
fun DashboardScreen(
    settings: AppSettingsState,
    activeVehicle: VehicleProfile?,
    connectionStage: ConnectionStage,
    isDemoMode: Boolean,
    readings: Map<Int, PidReading>,
    supportedPids: Set<Int>,
    measuredHz: Double,
    recordingStats: ActiveRecordingStats,
    unacknowledgedAlerts: List<AlertEvent>,
    onAcknowledgeAlert: (Long) -> Unit,
    onOpenAdapterConnect: () -> Unit,
    onOpenVehicleProfile: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenSessions: () -> Unit,
    onOpenSensorDetail: (String) -> Unit,
    onStartDemoMode: () -> Unit,
    onStartRecording: () -> Unit,
    onPauseRecording: () -> Unit,
    onResumeRecording: () -> Unit,
    onStopRecording: () -> Unit,
    onToggleCompactMode: () -> Unit,
    onToggleGaugeStyle: () -> Unit,
    onToggleDashboardPid: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var showCustomizeDialog by remember { mutableStateOf(false) }

    val dashboardDefs = remember(settings.dashboardPidHexes) {
        settings.dashboardPidHexes.mapNotNull { hex ->
            hex.toIntOrNull(16)?.let { PidRegistry.findByPid(it) }
        }
    }

    val columns = if (settings.compactDashboard) 3 else 2

    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(span = { GridItemSpan(columns) }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = settings.projectName,
                            style = MaterialTheme.typography.headlineMedium
                        )
                        Text(
                            text = activeVehicle?.let {
                                "${it.make} ${it.model} • ${it.engineCode}${if (it.engineConfirmed) " ✓" else " (unconfirmed)"}"
                            } ?: "No vehicle selected",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            modifier = Modifier.clickable(onClick = onOpenVehicleProfile)
                        )
                    }
                    IconButton(
                        onClick = { showCustomizeDialog = true },
                        modifier = Modifier.testTag("customize_dashboard_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.DashboardCustomize,
                            contentDescription = "Customize dashboard layout"
                        )
                    }
                }

                if (isDemoMode) {
                    DemoModeBanner()
                }

                ConnectionStatusHeaderBar(
                    stage = connectionStage,
                    isDemo = isDemoMode,
                    recordingState = recordingStats.state,
                    measuredHz = measuredHz,
                    onClickConnection = onOpenAdapterConnect
                )

                // User-configured threshold alert banner (never triggers on stale/invalid data)
                val topAlert = unacknowledgedAlerts.firstOrNull()
                if (topAlert != null) {
                    Surface(
                        color = StatusFaultBg,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, StatusFault)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Warning, contentDescription = null, tint = StatusFault)
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${topAlert.pidName} crossed your configured threshold",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = StatusFault
                                )
                                Text(
                                    text = "Reading ${"%.1f".format(java.util.Locale.US, topAlert.readingMetric)} ${topAlert.unitLabel} (threshold ${topAlert.thresholdMetric} ${topAlert.unitLabel}). Informational alert only.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary
                                )
                            }
                            TextButton(onClick = { onAcknowledgeAlert(topAlert.id) }) {
                                Text("Dismiss")
                            }
                        }
                    }
                }

                if (!connectionStage.isVehicleReady) {
                    Surface(
                        color = CockpitSurface,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, CockpitBorder)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = if (connectionStage == ConnectionStage.ADAPTER_READY_NO_VEHICLE) {
                                    "Adapter Ready — Waiting for Vehicle ECU"
                                } else {
                                    "Ready to Connect"
                                },
                                style = MaterialTheme.typography.titleLarge
                            )
                            Text(
                                text = "Plug in your ELM327/STN adapter with ignition ON, or launch Demo Mode to explore live gauges, DTC scans, and logging.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = onOpenAdapterConnect,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("dashboard_connect_button")
                                ) {
                                    Text("Connect Adapter")
                                }
                                OutlinedButton(
                                    onClick = onStartDemoMode,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("dashboard_demo_button")
                                ) {
                                    Icon(Icons.Default.Science, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Demo ECU")
                                }
                            }
                        }
                    }
                } else {
                    // Recording & Layout Quick Bar
                    Surface(
                        color = CockpitSurface,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, CockpitBorder)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = when (recordingStats.state) {
                                            RecordingState.IDLE -> "Session Logging"
                                            RecordingState.RECORDING -> "Recording (${recordingStats.sampleCount} samples)"
                                            RecordingState.PAUSED -> "Paused (${recordingStats.sampleCount} samples)"
                                        },
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = "Supported Mode $01 PIDs: ${supportedPids.size}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextSecondary
                                    )
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    when (recordingStats.state) {
                                        RecordingState.IDLE -> {
                                            Button(
                                                onClick = onStartRecording,
                                                modifier = Modifier
                                                    .height(48.dp)
                                                    .testTag("start_recording_button")
                                            ) {
                                                Icon(Icons.Default.FiberManualRecord, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Log")
                                            }
                                        }
                                        RecordingState.RECORDING -> {
                                            OutlinedButton(
                                                onClick = onPauseRecording,
                                                modifier = Modifier.height(48.dp)
                                            ) {
                                                Icon(Icons.Default.Pause, contentDescription = "Pause recording")
                                            }
                                            Button(
                                                onClick = onStopRecording,
                                                colors = ButtonDefaults.buttonColors(containerColor = StatusFault),
                                                modifier = Modifier
                                                    .height(48.dp)
                                                    .testTag("stop_recording_button")
                                            ) {
                                                Icon(Icons.Default.Stop, contentDescription = "Stop recording")
                                            }
                                        }
                                        RecordingState.PAUSED -> {
                                            Button(
                                                onClick = onResumeRecording,
                                                modifier = Modifier.height(48.dp)
                                            ) {
                                                Icon(Icons.Default.PlayArrow, contentDescription = "Resume recording")
                                            }
                                            Button(
                                                onClick = onStopRecording,
                                                colors = ButtonDefaults.buttonColors(containerColor = StatusFault),
                                                modifier = Modifier.height(48.dp)
                                            ) {
                                                Icon(Icons.Default.Stop, contentDescription = "Stop recording")
                                            }
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilterChip(
                                    selected = settings.useGaugeCards,
                                    onClick = onToggleGaugeStyle,
                                    label = { Text(if (settings.useGaugeCards) "Gauges: On" else "Numeric Cards") }
                                )
                                FilterChip(
                                    selected = settings.compactDashboard,
                                    onClick = onToggleCompactMode,
                                    label = { Text(if (settings.compactDashboard) "Compact (3-col)" else "Standard (2-col)") }
                                )
                            }
                        }
                    }
                }
            }
        }

        items(dashboardDefs, key = { it.pid }) { def ->
            TelemetryGaugeCard(
                definition = def,
                reading = readings[def.pid],
                unitSystem = settings.unitSystem,
                smoothingEnabled = settings.smoothingEnabled,
                useGaugeArc = settings.useGaugeCards && !settings.compactDashboard,
                onClick = { onOpenSensorDetail(def.pidHex) }
            )
        }

        item(span = { GridItemSpan(columns) }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ParkedOnlyBanner()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onOpenDiagnostics,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("dashboard_diagnostics_button")
                    ) {
                        Icon(Icons.Default.Build, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Scan DTCs")
                    }
                    OutlinedButton(
                        onClick = onOpenVehicleProfile,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("dashboard_vehicle_button")
                    ) {
                        Icon(Icons.Default.DirectionsCar, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("206 Profile")
                    }
                    OutlinedButton(
                        onClick = onOpenSessions,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Logs")
                    }
                }
            }
        }
    }

    if (showCustomizeDialog) {
        AlertDialog(
            onDismissRequest = { showCustomizeDialog = false },
            title = { Text("Customize Dashboard Cards") },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Select which standard PIDs appear on your live cockpit:",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    Spacer(Modifier.height(6.dp))
                    PidRegistry.standardPids.take(14).forEach { def ->
                        val checked = settings.dashboardPidHexes.contains(def.pidHex)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleDashboardPid(def.pidHex) }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { onToggleDashboardPid(def.pidHex) }
                            )
                            Text(
                                text = "${def.shortName} ($${def.pidHex}) — ${def.name}",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCustomizeDialog = false }) {
                    Text("Done")
                }
            }
        )
    }
}
