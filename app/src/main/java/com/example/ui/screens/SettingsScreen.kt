package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.model.AlertEvent
import com.example.core.model.AlertRule
import com.example.core.model.PollingRateProfile
import com.example.core.model.UnitSystem
import com.example.data.preferences.AppSettingsState
import com.example.ui.theme.AccentPreset
import com.example.ui.theme.CockpitBorder
import com.example.ui.theme.CockpitSurface
import com.example.ui.theme.StatusStale
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.TelemetryMonoSmall
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(
    settings: AppSettingsState,
    alertRules: List<AlertRule>,
    alertEvents: List<AlertEvent>,
    developerTerminalOutput: List<String>,
    onUpdateSettings: ((AppSettingsState) -> AppSettingsState) -> Unit,
    onSaveAlertRule: (AlertRule) -> Unit,
    onClearAlertHistory: () -> Unit,
    onApplyRetentionNow: (Int) -> Unit,
    onSendDeveloperCommand: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var projectNameInput by remember(settings.projectName) { mutableStateOf(settings.projectName) }
    var showDevWarningDialog by remember { mutableStateOf(false) }
    var devCmdInput by remember { mutableStateOf("ATRV") }
    val timeFmt = remember { SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Studio Settings & Alerts", style = MaterialTheme.typography.headlineMedium)
        }

        // Editable Project Name
        item {
            Surface(
                color = CockpitSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, CockpitBorder)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Project Name", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = projectNameInput,
                        onValueChange = { projectNameInput = it },
                        label = { Text("Editable App / Project Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("project_name_input")
                    )
                    Button(
                        onClick = {
                            val clean = projectNameInput.trim().ifBlank { "206 OBD Studio" }
                            onUpdateSettings { it.copy(projectName = clean) }
                        },
                        modifier = Modifier.height(48.dp).testTag("save_project_name_button")
                    ) {
                        Text("Save Project Name")
                    }
                }
            }
        }

        // Theme Accent & Units
        item {
            Surface(
                color = CockpitSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, CockpitBorder)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Display Accent & Units", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AccentPreset.entries.forEach { preset ->
                            val selected = settings.accentColorKey == preset.key
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(preset.primary)
                                    .border(
                                        width = if (selected) 3.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.onSurface else CockpitBorder,
                                        shape = CircleShape
                                    )
                                    .clickable { onUpdateSettings { it.copy(accentColorKey = preset.key) } }
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        UnitSystem.entries.forEach { u ->
                            FilterChip(
                                selected = settings.unitSystem == u,
                                onClick = { onUpdateSettings { it.copy(unitSystem = u) } },
                                label = { Text(u.label) }
                            )
                        }
                    }
                }
            }
        }

        // Polling, Stale Timeout & Smoothing
        item {
            Surface(
                color = CockpitSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, CockpitBorder)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Polling Scheduler & Data Quality", style = MaterialTheme.typography.titleMedium)
                    PollingRateProfile.entries.forEach { prof ->
                        FilterChip(
                            selected = settings.pollingProfile == prof,
                            onClick = { onUpdateSettings { it.copy(pollingProfile = prof) } },
                            label = { Text(prof.label) }
                        )
                        Text(prof.description, style = MaterialTheme.typography.bodyMedium, color = TextMuted)
                    }

                    Text(
                        text = "Stale Data Threshold: ${settings.staleTimeoutMs / 1000.0} s",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Slider(
                        value = settings.staleTimeoutMs.toFloat(),
                        onValueChange = { v -> onUpdateSettings { it.copy(staleTimeoutMs = v.toLong()) } },
                        valueRange = 1500f..10000f
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Gauge Display Smoothing (EMA)", style = MaterialTheme.typography.bodyLarge)
                            Text("Visual smoothing only — raw logged values are never altered.", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        }
                        Switch(
                            checked = settings.smoothingEnabled,
                            onCheckedChange = { en -> onUpdateSettings { it.copy(smoothingEnabled = en) } }
                        )
                    }
                }
            }
        }

        // User-Configured Threshold Alerts
        item {
            Surface(
                color = CockpitSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, CockpitBorder)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("User-Configured Threshold Alerts", style = MaterialTheme.typography.titleMedium)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Mute", style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.width(6.dp))
                            Switch(
                                checked = settings.alertsMuted,
                                onCheckedChange = { m -> onUpdateSettings { it.copy(alertsMuted = m) } }
                            )
                        }
                    }
                    Text(
                        text = "Alerts notify only when a live valid reading crosses your user-configured threshold (never on stale/invalid data). They are informational and not a definitive diagnosis.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )

                    alertRules.forEach { rule ->
                        var threshInput by remember(rule.pidHex, rule.thresholdMetric) {
                            mutableStateOf(rule.thresholdMetric.toString())
                        }
                        Surface(
                            color = CockpitSurface,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, CockpitBorder)
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("${rule.pidName} ($${rule.pidHex})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                    Switch(
                                        checked = rule.enabled,
                                        onCheckedChange = { en -> onSaveAlertRule(rule.copy(enabled = en)) }
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = threshInput,
                                        onValueChange = { threshInput = it },
                                        label = { Text("${if (rule.isUpperBound) ">=" else "<="} (${rule.unitMetric})") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedButton(
                                        onClick = {
                                            threshInput.toDoubleOrNull()?.let { v ->
                                                onSaveAlertRule(rule.copy(thresholdMetric = v))
                                            }
                                        },
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Text("Set")
                                    }
                                }
                            }
                        }
                    }

                    if (alertEvents.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Alert History (${alertEvents.size})", style = MaterialTheme.typography.titleMedium)
                            TextButton(onClick = onClearAlertHistory) { Text("Clear") }
                        }
                        alertEvents.take(5).forEach { ev ->
                            Text(
                                text = "${timeFmt.format(Date(ev.timestampMs))} • ${ev.pidName}: ${"%.1f".format(Locale.US, ev.readingMetric)} ${ev.unitLabel} (threshold ${ev.thresholdMetric})",
                                style = TelemetryMonoSmall,
                                color = StatusStale
                            )
                        }
                    }
                }
            }
        }

        // Privacy & Retention
        item {
            Surface(
                color = CockpitSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, CockpitBorder)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Privacy & Data Retention", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "All session logs, VINs, and notes remain stored locally on this device. No vehicle telemetry or VIN is uploaded automatically.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Record Raw Protocol TX/RX Log", style = MaterialTheme.typography.bodyLarge)
                        Switch(
                            checked = settings.protocolLoggingEnabled,
                            onCheckedChange = { en -> onUpdateSettings { it.copy(protocolLoggingEnabled = en) } }
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(30, 90, 365).forEach { days ->
                            FilterChip(
                                selected = settings.retentionDays == days,
                                onClick = { onApplyRetentionNow(days) },
                                label = { Text("${days}d") }
                            )
                        }
                    }
                }
            }
        }

        // Developer Mode Gated Safe Terminal
        item {
            Surface(
                color = CockpitSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, CockpitBorder)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Terminal, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Developer Mode (Read-Only Terminal)", style = MaterialTheme.typography.titleMedium)
                        }
                        Switch(
                            checked = settings.developerModeEnabled,
                            onCheckedChange = { wantEnable ->
                                if (wantEnable && !settings.developerWarningAccepted) {
                                    showDevWarningDialog = true
                                } else {
                                    onUpdateSettings { it.copy(developerModeEnabled = wantEnable) }
                                }
                            }
                        )
                    }
                    if (settings.developerModeEnabled) {
                        Surface(
                            color = StatusWarningBg,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, StatusStale)
                        ) {
                            Text(
                                text = "Restricted to read-only OBD queries ($01/$02/$03/$06/$07/$09/$0A) and safe AT info commands. Write/coding commands are blocked.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = StatusStale,
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = devCmdInput,
                                onValueChange = { devCmdInput = it.uppercase() },
                                label = { Text("Command (e.g. ATRV, 0100)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = { onSendDeveloperCommand(devCmdInput) },
                                modifier = Modifier.height(48.dp)
                            ) { Text("Send") }
                        }
                        developerTerminalOutput.takeLast(8).forEach { line ->
                            Text(line, style = TelemetryMonoSmall, color = TextSecondary)
                        }
                    }
                }
            }
        }

        // Hardware Test Checklist & App Info
        item {
            Surface(
                color = CockpitSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, CockpitBorder)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("ELM/STN Hardware Test Checklist & App Info", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "1. Vehicle parked safely with ignition ON (engine off or idling).\n" +
                            "2. Seat ELM327/STN adapter firmly in Peugeot 206 OBD-II port (under steering column/fuse panel).\n" +
                            "3. Pair Bluetooth or join adapter Wi-Fi AP (or attach USB OTG cable).\n" +
                            "4. Verify Step 1 (Adapter Ready) and Step 2 (ECU Responding) in Adapter Connect.\n" +
                            "5. Check Comms Test report for ATAL/ATH1/ATSP0 support and measured RTT.\n" +
                            "6. Confirm VIN, engine, and ECU identity in Vehicle Profile.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "${settings.projectName} • Informational Read-Only OBD-II Diagnostics • Local Room + DataStore",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }
            }
        }
    }

    if (showDevWarningDialog) {
        AlertDialog(
            onDismissRequest = { showDevWarningDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = StatusStale)
                    Spacer(Modifier.width(8.dp))
                    Text("Enable Developer Terminal?")
                }
            },
            text = {
                Text("Only use the raw command terminal while safely parked. Arbitrary write or coding commands remain blocked to protect your vehicle ECU.")
            },
            confirmButton = {
                Button(onClick = {
                    showDevWarningDialog = false
                    onUpdateSettings { it.copy(developerModeEnabled = true, developerWarningAccepted = true) }
                }) { Text("Enable Read-Only Terminal") }
            },
            dismissButton = {
                TextButton(onClick = { showDevWarningDialog = false }) { Text("Cancel") }
            }
        )
    }
}
