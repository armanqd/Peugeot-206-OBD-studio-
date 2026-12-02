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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Checkbox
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
import com.example.core.model.DataQualityState
import com.example.core.model.UnitSystem
import com.example.data.preferences.AppSettingsState
import com.example.obd.pid.PidCategory
import com.example.obd.pid.PidReading
import com.example.obd.pid.PidRegistry
import com.example.ui.TelemetryPoint
import com.example.ui.components.DemoModeBanner
import com.example.ui.components.ProvenanceChip
import com.example.ui.components.QualityStateChip
import com.example.ui.components.TelemetryLineChart
import com.example.ui.theme.CockpitBorder
import com.example.ui.theme.CockpitSurface
import com.example.ui.theme.StatusStale
import com.example.ui.theme.StatusValid
import com.example.ui.theme.TelemetryMonoSmall
import com.example.ui.theme.TelemetryNumberLarge
import com.example.ui.theme.TelemetryNumberMedium
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextSecondary

@Composable
fun SensorsScreen(
    settings: AppSettingsState,
    isDemoMode: Boolean,
    supportedPids: Set<Int>,
    readings: Map<Int, PidReading>,
    onTogglePollPid: (String) -> Unit,
    onOpenSensorDetail: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }
    var supportedOnly by remember { mutableStateOf(false) }
    var selectedCategory by remember { mutableStateOf<PidCategory?>(null) }

    val filteredPids = remember(searchQuery, supportedOnly, selectedCategory, supportedPids) {
        val q = searchQuery.trim().uppercase()
        PidRegistry.standardPids.filter { def ->
            val matchesQuery = q.isEmpty() ||
                def.name.uppercase().contains(q) ||
                def.shortName.uppercase().contains(q) ||
                def.pidHex.contains(q)
            val matchesSupported = !supportedOnly || supportedPids.contains(def.pid)
            val matchesCat = selectedCategory == null || def.category == selectedCategory
            matchesQuery && matchesSupported && matchesCat
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Live OBD-II Sensors", style = MaterialTheme.typography.headlineMedium)
                if (isDemoMode) DemoModeBanner()

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sensor_search_input"),
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    placeholder = { Text("Search PID name or hex (e.g. RPM, 0C, Coolant)") },
                    singleLine = true
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = supportedOnly,
                        onClick = { supportedOnly = !supportedOnly },
                        label = { Text("Supported Only (${supportedPids.size})") }
                    )
                    FilterChip(
                        selected = selectedCategory == null,
                        onClick = { selectedCategory = null },
                        label = { Text("All") }
                    )
                    PidCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = if (selectedCategory == cat) null else cat },
                            label = { Text(cat.label) }
                        )
                    }
                }
            }
        }

        items(filteredPids, key = { it.pid }) { def ->
            val reading = readings[def.pid]
            val quality = reading?.qualityState ?: if (supportedPids.isNotEmpty() && !supportedPids.contains(def.pid)) {
                DataQualityState.UNSUPPORTED
            } else {
                DataQualityState.NOT_CHECKED
            }
            val isPolled = settings.polledPidHexes.contains(def.pidHex)
            val isValid = quality == DataQualityState.SUPPORTED_VALID || quality == DataQualityState.STALE

            val displayVal = when {
                !isValid -> quality.label
                def.discreteTextDecoder != null && reading?.discreteText != null -> reading.discreteText
                else -> {
                    val m = if (settings.smoothingEnabled) reading?.smoothedMetricValue ?: reading?.metricValue else reading?.metricValue
                    "${def.formatValue(m, settings.unitSystem)} ${def.unitFor(settings.unitSystem)}"
                }
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenSensorDetail(def.pidHex) },
                color = CockpitSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, CockpitBorder)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = isPolled,
                        onCheckedChange = { onTogglePollPid(def.pidHex) }
                    )
                    Spacer(Modifier.width(6.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = def.servicePidLabel,
                                style = TelemetryMonoSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            QualityStateChip(quality)
                            reading?.provenance?.let { ProvenanceChip(it) }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(text = def.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = if (reading?.rawHex?.isNotBlank() == true) "Raw: ${reading.rawHex}" else def.description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            maxLines = 1
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = displayVal,
                        style = if (isValid) TelemetryNumberMedium else MaterialTheme.typography.labelMedium,
                        color = when (quality) {
                            DataQualityState.SUPPORTED_VALID -> StatusValid
                            DataQualityState.STALE -> StatusStale
                            else -> TextMuted
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SensorDetailScreen(
    pidHex: String,
    settings: AppSettingsState,
    isDemoMode: Boolean,
    reading: PidReading?,
    historyPoints: List<TelemetryPoint>,
    onTogglePollPid: (String) -> Unit,
    onOpenAlertSettings: () -> Unit,
    onBack: () -> Unit
) {
    val pidInt = pidHex.toIntOrNull(16) ?: 0x0C
    val def = PidRegistry.findByPid(pidInt)
    var showSmoothed by remember { mutableStateOf(settings.smoothingEnabled) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(def?.name ?: "PID $pidHex") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        if (def == null) {
            Column(modifier = Modifier.padding(innerPadding).padding(20.dp)) {
                Text("Unknown PID $pidHex")
            }
            return@Scaffold
        }

        val quality = reading?.qualityState ?: DataQualityState.NOT_CHECKED
        val isPolled = settings.polledPidHexes.contains(def.pidHex)
        val unitLabel = def.unitFor(settings.unitSystem)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (isDemoMode) DemoModeBanner()

            Surface(
                color = CockpitSurface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, CockpitBorder)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(def.servicePidLabel, style = TelemetryMonoSmall, color = MaterialTheme.colorScheme.primary)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            QualityStateChip(quality)
                            reading?.provenance?.let { ProvenanceChip(it) }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    val rawStr = def.formatValue(reading?.metricValue, settings.unitSystem)
                    val smoothStr = def.formatValue(reading?.smoothedMetricValue, settings.unitSystem)
                    Text(
                        text = if (quality == DataQualityState.SUPPORTED_VALID || quality == DataQualityState.STALE) {
                            "${if (showSmoothed) smoothStr else rawStr} $unitLabel"
                        } else {
                            quality.label.uppercase()
                        },
                        style = TelemetryNumberLarge
                    )
                    if (reading?.discreteText != null) {
                        Spacer(Modifier.height(4.dp))
                        Text(reading.discreteText, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Raw ECU Value: $rawStr $unitLabel | Raw Hex Bytes: ${reading?.rawHex?.ifBlank { "—" } ?: "—"}",
                        style = TelemetryMonoSmall,
                        color = TextSecondary
                    )
                    Text(
                        text = "Source ECU: ${reading?.sourceEcu ?: "Unknown"} | Range: ${def.formatValue(def.minRangeMetric, settings.unitSystem)}..${def.formatValue(def.maxRangeMetric, settings.unitSystem)} $unitLabel",
                        style = TelemetryMonoSmall,
                        color = TextMuted
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Real-Time Telemetry Graph", style = MaterialTheme.typography.titleMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Smooth Overlay", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                    Spacer(Modifier.width(6.dp))
                    Switch(checked = showSmoothed, onCheckedChange = { showSmoothed = it })
                }
            }

            TelemetryLineChart(
                points = historyPoints,
                definition = def,
                unitSystem = settings.unitSystem,
                showSmoothedOverlay = showSmoothed
            )

            if (historyPoints.isNotEmpty()) {
                val vals = historyPoints.map { def.convertValue(it.rawMetric, settings.unitSystem) }
                val minV = vals.minOrNull() ?: 0.0
                val maxV = vals.maxOrNull() ?: 0.0
                val avgV = vals.average()
                Surface(
                    color = CockpitSurface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, CockpitBorder)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceAround
                    ) {
                        StatCell("Session Min", "${"%.1f".format(java.util.Locale.US, minV)} $unitLabel")
                        StatCell("Session Avg", "${"%.1f".format(java.util.Locale.US, avgV)} $unitLabel")
                        StatCell("Session Max", "${"%.1f".format(java.util.Locale.US, maxV)} $unitLabel")
                    }
                }
            }

            Surface(
                color = CockpitSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, CockpitBorder)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("PID Specification & Formula", style = MaterialTheme.typography.titleMedium)
                    Text(def.description, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                    Text("Formula: ${def.formulaDescription} (min ${def.minBytes} bytes)", style = TelemetryMonoSmall, color = MaterialTheme.colorScheme.primary)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { onTogglePollPid(def.pidHex) },
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Text(if (isPolled) "Disable Polling" else "Enable Polling")
                }
                OutlinedButton(
                    onClick = onOpenAlertSettings,
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Text("Configure Alert")
                }
            }
        }
    }
}

@Composable
private fun StatCell(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = TextMuted)
        Spacer(Modifier.height(2.dp))
        Text(value, style = TelemetryMonoSmall, color = MaterialTheme.colorScheme.onSurface)
    }
}
