package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.SettingsInputComponent
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.model.ManufacturerProfileRegistry
import com.example.core.model.VehicleProfile
import com.example.ui.theme.CockpitBorder
import com.example.ui.theme.CockpitSurface
import com.example.ui.theme.StatusStale
import com.example.ui.theme.StatusValid
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.TelemetryMonoSmall
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VehicleProfileScreen(
    activeVehicle: VehicleProfile?,
    scannedVin: String?,
    onSaveVehicle: (VehicleProfile) -> Unit,
    onOpenAl4Page: () -> Unit,
    onBack: () -> Unit
) {
    val base = activeVehicle ?: VehicleProfile(id = "peugeot_206_default", displayName = "Peugeot 206")
    var displayName by remember(base.id) { mutableStateOf(base.displayName) }
    var modelYearText by remember(base.id) { mutableStateOf(base.modelYear?.toString() ?: "") }
    var engineCode by remember(base.id) { mutableStateOf(base.engineCode) }
    var engineConfirmed by remember(base.id) { mutableStateOf(base.engineConfirmed) }
    var transmissionCode by remember(base.id) { mutableStateOf(base.transmissionCode) }
    var transmissionConfirmed by remember(base.id) { mutableStateOf(base.transmissionConfirmed) }
    var ecuFamily by remember(base.id) { mutableStateOf(base.ecuFamily) }
    var ecuConfirmed by remember(base.id) { mutableStateOf(base.ecuConfirmed) }
    var vin by remember(base.id) { mutableStateOf(base.vin) }
    var vinConfirmed by remember(base.id) { mutableStateOf(base.vinConfirmed) }
    var preferredProto by remember(base.id) { mutableStateOf(base.preferredProtocolCode) }
    var mfrProfileId by remember(base.id) { mutableStateOf(base.manufacturerProfileId) }
    var notes by remember(base.id) { mutableStateOf(base.notes) }

    val protocolOptions = listOf(
        "0" to "Auto (ATSP0 — Default)",
        "3" to "ISO 9141-2 (5-baud)",
        "4" to "KWP2000 (5-baud)",
        "5" to "KWP2000 (Fast Init)",
        "6" to "CAN 11-bit 500k"
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Peugeot 206 Vehicle Profile") },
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
                color = StatusWarningBg,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, StatusStale.copy(alpha = 0.5f))
            ) {
                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                    Icon(Icons.Default.Info, contentDescription = null, tint = StatusStale)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Peugeot 206 models vary by year and market (non-MUX ISO-9141/KWP2000 vs MUX VAN/CAN, TU3JP/TU5JP4/EW10J4/HDi, Bosch ME7.4.4/ME7.4.5/Sagem/Magneti Marelli). Confirm each identity explicitly below instead of assuming.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = StatusStale
                    )
                }
            }

            OutlinedTextField(
                value = displayName,
                onValueChange = { displayName = it },
                label = { Text("Profile Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = modelYearText,
                onValueChange = { modelYearText = it.filter { c -> c.isDigit() }.take(4) },
                label = { Text("Model Year (e.g., 2006)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            ConfirmedFieldCard(
                label = "Engine Code (e.g., TU5JP4)",
                value = engineCode,
                onValueChange = { engineCode = it },
                confirmed = engineConfirmed,
                onConfirmedChange = { engineConfirmed = it }
            )
            ConfirmedFieldCard(
                label = "Transmission (e.g., AL4 Automatic / MA5 Manual)",
                value = transmissionCode,
                onValueChange = { transmissionCode = it },
                confirmed = transmissionConfirmed,
                onConfirmedChange = { transmissionConfirmed = it }
            )
            ConfirmedFieldCard(
                label = "ECU Family (e.g., Bosch ME7.4.5)",
                value = ecuFamily,
                onValueChange = { ecuFamily = it },
                confirmed = ecuConfirmed,
                onConfirmedChange = { ecuConfirmed = it }
            )

            Surface(
                color = CockpitSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, CockpitBorder)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = vin,
                        onValueChange = { vin = it.uppercase().take(17) },
                        label = { Text("VIN (17 characters)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (!scannedVin.isNullOrBlank()) {
                        OutlinedButton(
                            onClick = { vin = scannedVin },
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Text("Use Mode $09 Scanned VIN: $scannedVin")
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("User-confirmed VIN", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = vinConfirmed, onCheckedChange = { vinConfirmed = it })
                    }
                }
            }

            // Protocol preference
            Surface(
                color = CockpitSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, CockpitBorder)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("OBD-II Protocol Selection", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Automatic detection (ATSP0) is recommended unless your specific 206 requires manual KWP2000/ISO-9141 selection.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    protocolOptions.forEach { (code, label) ->
                        FilterChip(
                            selected = preferredProto == code,
                            onClick = { preferredProto = code },
                            label = { Text(label) }
                        )
                    }
                }
            }

            // Versioned Manufacturer Profile Selector
            Surface(
                color = CockpitSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, CockpitBorder)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Diagnostic Profile Layer (Versioned)", style = MaterialTheme.typography.titleMedium)
                    ManufacturerProfileRegistry.profiles.forEach { prof ->
                        val selected = mfrProfileId == prof.id
                        Surface(
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f) else CockpitSurface,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else CockpitBorder)
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(prof.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                    FilterChip(
                                        selected = selected,
                                        onClick = { mfrProfileId = prof.id },
                                        label = { Text(if (selected) "Selected" else "Use") }
                                    )
                                }
                                Text("Version ${prof.version} • Protocol: ${prof.requiredProtocol}", style = TelemetryMonoSmall, color = TextMuted)
                                Text(prof.summary, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = onOpenAl4Page,
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("open_al4_page_button")
            ) {
                Icon(Icons.Default.SettingsInputComponent, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("AL4 Transmission Diagnostics Status")
            }

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Vehicle Notes") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2
            )

            Button(
                onClick = {
                    onSaveVehicle(
                        base.copy(
                            displayName = displayName.trim().ifBlank { "Peugeot 206" },
                            modelYear = modelYearText.toIntOrNull(),
                            engineCode = engineCode.trim(),
                            engineConfirmed = engineConfirmed,
                            transmissionCode = transmissionCode.trim(),
                            transmissionConfirmed = transmissionConfirmed,
                            ecuFamily = ecuFamily.trim(),
                            ecuConfirmed = ecuConfirmed,
                            vin = vin.trim(),
                            vinConfirmed = vinConfirmed,
                            preferredProtocolCode = preferredProto,
                            manufacturerProfileId = mfrProfileId,
                            notes = notes.trim()
                        )
                    )
                },
                modifier = Modifier.fillMaxWidth().height(52.dp).testTag("save_vehicle_profile_button")
            ) {
                Text("Save Vehicle Profile")
            }
        }
    }
}

@Composable
private fun ConfirmedFieldCard(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    confirmed: Boolean,
    onConfirmedChange: (Boolean) -> Unit
) {
    Surface(
        color = CockpitSurface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, if (confirmed) StatusValid.copy(alpha = 0.5f) else CockpitBorder)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (confirmed) "Confirmed by user" else "Unconfirmed assumption",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (confirmed) StatusValid else StatusStale
                )
                Switch(checked = confirmed, onCheckedChange = onConfirmedChange)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Al4TransmissionScreen(
    activeVehicle: VehicleProfile?,
    onBack: () -> Unit
) {
    val profile = ManufacturerProfileRegistry.findById(
        activeVehicle?.manufacturerProfileId ?: ManufacturerProfileRegistry.GENERIC_ONLY_ID
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("AL4 Automatic Transmission") },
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                color = StatusWarningBg,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, StatusStale)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Lock, contentDescription = null, tint = StatusStale)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Not available through this adapter/profile",
                            style = MaterialTheme.typography.titleMedium,
                            color = StatusStale
                        )
                    }
                    Text(
                        text = profile.al4RequirementNote,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            }

            Surface(
                color = CockpitSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, CockpitBorder)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Why Generic OBD-II Cannot Read AL4 Internals", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "• Standard Mode $01 queries only the emissions powertrain ECU (typically $7E8 or ISO-9141 engine address $10).\n" +
                            "• On Peugeot 206 vehicles fitted with the AL4 4-speed automatic gearbox, transmission fluid temperature, hydraulic line pressure (bar), EVM/lockup duty cycle, gear selector state, and oil-wear counters reside in a separate transmission ECU using PSA manufacturer-specific KWP2000/CAN frames.\n" +
                            "• To protect data integrity, this app never fabricates AL4 PIDs or guesses hydraulic values. Only generic P07xx transmission MIL requests (if forwarded by the engine ECU) will appear in the standard DTC scan.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            }

            Surface(
                color = CockpitSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, CockpitBorder)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Profile & Adapter Requirements", style = MaterialTheme.typography.titleMedium)
                    Text("Active Profile: ${profile.title} (v${profile.version})", style = TelemetryMonoSmall, color = MaterialTheme.colorScheme.primary)
                    Text("AL4 Verified Profile Installed: ${if (profile.al4Supported) "Yes" else "No (Read-only Generic Mode)"}", style = TelemetryMonoSmall, color = TextMuted)
                    Text("Read-only policy enforced: No adaptation resets, solenoid actuator tests, or oil-counter writes are enabled.", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                }
            }
        }
    }
}
