package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.core.model.ConnectionStage
import com.example.data.local.DiagnosticSessionEntity
import com.example.data.local.SessionSampleEntity
import com.example.data.preferences.AppSettingsState
import com.example.obd.pid.PidRegistry
import com.example.ui.ActiveRecordingStats
import com.example.ui.RecordingState
import com.example.ui.TelemetryPoint
import com.example.ui.components.TelemetryLineChart
import com.example.ui.theme.CockpitBorder
import com.example.ui.theme.CockpitSurface
import com.example.ui.theme.StatusDemo
import com.example.ui.theme.StatusFault
import com.example.ui.theme.TelemetryMonoSmall
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SessionsListScreen(
    sessions: List<DiagnosticSessionEntity>,
    connectionStage: ConnectionStage,
    recordingStats: ActiveRecordingStats,
    onStartRecording: () -> Unit,
    onPauseRecording: () -> Unit,
    onResumeRecording: () -> Unit,
    onStopRecording: () -> Unit,
    onOpenSessionDetail: (Long) -> Unit,
    onDeleteSession: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val dateFmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Session History & Logging", style = MaterialTheme.typography.headlineMedium)
        }

        item {
            Surface(
                color = CockpitSurface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, CockpitBorder)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = when (recordingStats.state) {
                            RecordingState.IDLE -> "New Local Diagnostic Recording"
                            RecordingState.RECORDING -> "Recording Active: ${recordingStats.sampleCount} raw samples"
                            RecordingState.PAUSED -> "Recording Paused (${recordingStats.sampleCount} samples)"
                        },
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "Saves timestamped raw ECU hex bytes and decoded values locally. UI smoothing never alters stored raw samples.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        when (recordingStats.state) {
                            RecordingState.IDLE -> {
                                Button(
                                    onClick = onStartRecording,
                                    enabled = connectionStage.isVehicleReady,
                                    modifier = Modifier.fillMaxWidth().height(48.dp)
                                ) {
                                    Icon(Icons.Default.FiberManualRecord, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(if (connectionStage.isVehicleReady) "Start Recording Session" else "Connect ECU / Demo to Record")
                                }
                            }
                            RecordingState.RECORDING -> {
                                OutlinedButton(onClick = onPauseRecording, modifier = Modifier.weight(1f).height(48.dp)) {
                                    Icon(Icons.Default.Pause, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Pause")
                                }
                                Button(
                                    onClick = onStopRecording,
                                    colors = ButtonDefaults.buttonColors(containerColor = StatusFault),
                                    modifier = Modifier.weight(1f).height(48.dp)
                                ) {
                                    Icon(Icons.Default.Stop, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Stop & Save")
                                }
                            }
                            RecordingState.PAUSED -> {
                                Button(onClick = onResumeRecording, modifier = Modifier.weight(1f).height(48.dp)) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Resume")
                                }
                                Button(
                                    onClick = onStopRecording,
                                    colors = ButtonDefaults.buttonColors(containerColor = StatusFault),
                                    modifier = Modifier.weight(1f).height(48.dp)
                                ) {
                                    Icon(Icons.Default.Stop, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Stop & Save")
                                }
                            }
                        }
                    }
                }
            }
        }

        if (sessions.isEmpty()) {
            item {
                Surface(
                    color = CockpitSurface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, CockpitBorder)
                ) {
                    Text(
                        text = "No recorded diagnostic sessions yet. Start a recording during live polling or Demo Mode to inspect playback and export CSV/JSON.",
                        modifier = Modifier.padding(16.dp),
                        color = TextSecondary
                    )
                }
            }
        } else {
            items(sessions, key = { it.id }) { session ->
                Surface(
                    modifier = Modifier.fillMaxWidth().clickable { onOpenSessionDetail(session.id) },
                    color = CockpitSurface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, CockpitBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(session.title, style = MaterialTheme.typography.titleMedium)
                                if (session.isDemoSession) {
                                    Text("DEMO", style = MaterialTheme.typography.labelSmall, color = StatusDemo)
                                }
                            }
                            Text(
                                text = "${dateFmt.format(Date(session.startedAtMs))} • ${session.sampleCount} samples • ${session.interruptionsCount} drops",
                                style = TelemetryMonoSmall,
                                color = TextSecondary
                            )
                            Text(
                                text = "${session.adapterName} (${session.protocolUsed})",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextMuted
                            )
                        }
                        IconButton(onClick = { onDeleteSession(session.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete session", tint = TextMuted)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionDetailScreen(
    session: DiagnosticSessionEntity?,
    samples: List<SessionSampleEntity>,
    settings: AppSettingsState,
    buildExport: suspend (Long, Boolean) -> Pair<String, String>?,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dateFmt = remember { SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault()) }

    var pendingExportText by remember { mutableStateOf<String?>(null) }
    var selectedPidHex by remember(samples) {
        mutableStateOf(samples.firstOrNull()?.pidHex ?: "0C")
    }
    var playbackFraction by remember { mutableFloatStateOf(1f) }
    var isPlaying by remember { mutableStateOf(false) }

    val saveCsvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        val txt = pendingExportText
        if (uri != null && txt != null) {
            context.contentResolver.openOutputStream(uri)?.use { it.write(txt.toByteArray()) }
        }
        pendingExportText = null
    }

    val saveJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val txt = pendingExportText
        if (uri != null && txt != null) {
            context.contentResolver.openOutputStream(uri)?.use { it.write(txt.toByteArray()) }
        }
        pendingExportText = null
    }

    val pidSamples = remember(samples, selectedPidHex) {
        samples.filter { it.pidHex == selectedPidHex && it.rawMetricValue != null }
    }

    LaunchedEffect(isPlaying, pidSamples.size) {
        if (isPlaying && pidSamples.size >= 2) {
            if (playbackFraction >= 0.99f) playbackFraction = 0.05f
            while (isPlaying && playbackFraction < 1f) {
                delay(120L)
                playbackFraction = (playbackFraction + 0.03f).coerceAtMost(1f)
                if (playbackFraction >= 1f) isPlaying = false
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(session?.title ?: "Session Playback") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        if (session == null) {
            Column(modifier = Modifier.padding(innerPadding).padding(16.dp)) {
                Text("Session not found.")
            }
            return@Scaffold
        }

        val availablePidHexes = remember(samples) { samples.map { it.pidHex }.distinct() }
        val pidDef = PidRegistry.findByPid(selectedPidHex.toIntOrNull(16) ?: 0x0C)

        val visibleCount = ((pidSamples.size) * playbackFraction).toInt().coerceIn(0, pidSamples.size)
        val visibleSamples = pidSamples.take(visibleCount.coerceAtLeast(1).coerceAtMost(pidSamples.size))
        val cursorSample = visibleSamples.lastOrNull()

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
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, CockpitBorder)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(session.vehicleSummary, style = MaterialTheme.typography.titleMedium)
                    Text("Adapter: ${session.adapterName} (${session.adapterType})", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                    Text("Protocol: ${session.protocolUsed} • Avg Interval: ${session.averageIntervalMs} ms • Drops: ${session.interruptionsCount}", style = TelemetryMonoSmall, color = TextMuted)
                    Text("DTCs: ${session.dtcSummary}", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                }
            }

            // Export buttons (SAF + Share Sheet)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        scope.launch {
                            val built = buildExport(session.id, true) ?: return@launch
                            pendingExportText = built.second
                            saveCsvLauncher.launch(built.first)
                        }
                    },
                    modifier = Modifier.weight(1f).height(48.dp).testTag("export_csv_button")
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Save CSV")
                }
                Button(
                    onClick = {
                        scope.launch {
                            val built = buildExport(session.id, false) ?: return@launch
                            pendingExportText = built.second
                            saveJsonLauncher.launch(built.first)
                        }
                    },
                    modifier = Modifier.weight(1f).height(48.dp).testTag("export_json_button")
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Save JSON")
                }
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            val built = buildExport(session.id, false) ?: return@launch
                            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                            val file = File(dir, built.first)
                            file.writeText(built.second)
                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "application/json"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(intent, "Share OBD Session JSON"))
                        }
                    },
                    modifier = Modifier.height(48.dp)
                ) {
                    Icon(Icons.Default.Share, contentDescription = "Share JSON")
                }
            }

            if (availablePidHexes.isNotEmpty()) {
                Text("Playback PID Channel", style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    availablePidHexes.take(6).forEach { hex ->
                        val def = PidRegistry.findByPid(hex.toIntOrNull(16) ?: -1)
                        FilterChip(
                            selected = selectedPidHex == hex,
                            onClick = { selectedPidHex = hex },
                            label = { Text(def?.shortName ?: "$$hex") }
                        )
                    }
                }
            }

            if (pidDef != null && pidSamples.isNotEmpty()) {
                TelemetryLineChart(
                    points = visibleSamples.mapNotNull { s ->
                        s.rawMetricValue?.let { TelemetryPoint(s.timestampMs, it, it) }
                    },
                    definition = pidDef,
                    unitSystem = settings.unitSystem,
                    showSmoothedOverlay = false
                )

                Surface(
                    color = CockpitSurface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, CockpitBorder)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = cursorSample?.let {
                                        val valStr = pidDef.formatValue(it.rawMetricValue, settings.unitSystem)
                                        "$valStr ${pidDef.unitFor(settings.unitSystem)} (Raw: ${it.rawHex})"
                                    } ?: "—",
                                    style = MaterialTheme.typography.titleLarge
                                )
                                Text(
                                    text = cursorSample?.let { "Time: ${dateFmt.format(Date(it.timestampMs))}" } ?: "",
                                    style = TelemetryMonoSmall,
                                    color = TextMuted
                                )
                            }
                            Button(
                                onClick = { isPlaying = !isPlaying },
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(if (isPlaying) "Pause" else "Play")
                            }
                        }
                        Slider(
                            value = playbackFraction,
                            onValueChange = {
                                isPlaying = false
                                playbackFraction = it
                            },
                            valueRange = 0.05f..1f
                        )
                    }
                }
            }
        }
    }
}
