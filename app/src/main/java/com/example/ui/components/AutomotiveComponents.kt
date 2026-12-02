package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.model.ConnectionStage
import com.example.core.model.DataQualityState
import com.example.core.model.DataSourceProvenance
import com.example.core.model.UnitSystem
import com.example.obd.pid.PidDefinition
import com.example.obd.pid.PidReading
import com.example.ui.RecordingState
import com.example.ui.TelemetryPoint
import com.example.ui.theme.CockpitBorder
import com.example.ui.theme.CockpitSurface
import com.example.ui.theme.CockpitSurfaceHigh
import com.example.ui.theme.StatusDemo
import com.example.ui.theme.StatusDemoBg
import com.example.ui.theme.StatusFault
import com.example.ui.theme.StatusFaultBg
import com.example.ui.theme.StatusStale
import com.example.ui.theme.StatusUnsupported
import com.example.ui.theme.StatusValid
import com.example.ui.theme.StatusValidBg
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.TelemetryMonoSmall
import com.example.ui.theme.TelemetryNumberLarge
import com.example.ui.theme.TelemetryNumberMedium
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextSecondary

@Composable
fun DemoModeBanner(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = StatusDemoBg,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, StatusDemo.copy(alpha = 0.7f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Science,
                contentDescription = "Demo mode indicator",
                tint = StatusDemo,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "DEMO MODE — SIMULATED ECU DATA (NOT A REAL VEHICLE)",
                style = MaterialTheme.typography.labelMedium,
                color = StatusDemo,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun ParkedOnlyBanner(
    message: String = "Parked-only reminder: Perform diagnostic scans and code clears only while safely parked.",
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = StatusWarningBg,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, StatusStale.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Info,
                contentDescription = "Parked safety notice",
                tint = StatusStale,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = StatusStale
            )
        }
    }
}

@Composable
fun ConnectionStatusHeaderBar(
    stage: ConnectionStage,
    isDemo: Boolean,
    recordingState: RecordingState,
    measuredHz: Double,
    onClickConnection: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (pillColor, pillBg) = when {
        isDemo && stage.isVehicleReady -> StatusDemo to StatusDemoBg
        stage == ConnectionStage.CONNECTED_VEHICLE -> StatusValid to StatusValidBg
        stage == ConnectionStage.ADAPTER_READY_NO_VEHICLE -> StatusStale to StatusWarningBg
        stage == ConnectionStage.ERROR -> StatusFault to StatusFaultBg
        else -> TextSecondary to CockpitSurfaceHigh
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onClickConnection),
            color = pillBg,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, pillColor.copy(alpha = 0.45f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (stage.isVehicleReady) Icons.Default.DirectionsCar else Icons.Default.BluetoothConnected,
                    contentDescription = "Connection state",
                    tint = pillColor,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isDemo && stage.isVehicleReady) "Simulated ECU Active" else stage.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = pillColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (stage.isVehicleReady && measuredHz > 0.0) {
                        Text(
                            text = "Measured rate: ${"%.1f".format(java.util.Locale.US, measuredHz)} req/s",
                            style = TelemetryMonoSmall,
                            color = TextSecondary
                        )
                    }
                }
            }
        }

        if (recordingState != RecordingState.IDLE) {
            Spacer(Modifier.width(8.dp))
            Surface(
                color = if (recordingState == RecordingState.RECORDING) StatusFaultBg else StatusWarningBg,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(
                    1.dp,
                    if (recordingState == RecordingState.RECORDING) StatusFault else StatusStale
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (recordingState == RecordingState.RECORDING) Icons.Default.FiberManualRecord else Icons.Default.Pause,
                        contentDescription = "Recording state",
                        tint = if (recordingState == RecordingState.RECORDING) StatusFault else StatusStale,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (recordingState == RecordingState.RECORDING) "REC" else "PAUSED",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (recordingState == RecordingState.RECORDING) StatusFault else StatusStale,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
fun QualityStateChip(quality: DataQualityState) {
    val (color, bg) = when (quality) {
        DataQualityState.SUPPORTED_VALID -> StatusValid to StatusValidBg
        DataQualityState.STALE -> StatusStale to StatusWarningBg
        DataQualityState.INVALID_MALFORMED -> StatusFault to StatusFaultBg
        DataQualityState.UNSUPPORTED, DataQualityState.UNAVAILABLE, DataQualityState.NOT_CHECKED ->
            StatusUnsupported to CockpitSurfaceHigh
    }
    Box(
        modifier = Modifier
            .background(bg, RoundedCornerShape(6.dp))
            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = quality.label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = color
        )
    }
}

@Composable
fun ProvenanceChip(provenance: DataSourceProvenance) {
    val color = when (provenance) {
        DataSourceProvenance.SIMULATED_DEMO -> StatusDemo
        DataSourceProvenance.VERIFIED_MANUFACTURER_PROFILE -> StatusValid
        else -> TextSecondary
    }
    Box(
        modifier = Modifier
            .background(CockpitSurfaceHigh, RoundedCornerShape(6.dp))
            .border(1.dp, CockpitBorder, RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = provenance.shortBadge,
            style = MaterialTheme.typography.labelSmall,
            color = color
        )
    }
}

@Composable
fun TelemetryGaugeCard(
    definition: PidDefinition,
    reading: PidReading?,
    unitSystem: UnitSystem,
    smoothingEnabled: Boolean,
    useGaugeArc: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val quality = reading?.qualityState ?: DataQualityState.NOT_CHECKED
    val isValid = quality == DataQualityState.SUPPORTED_VALID || quality == DataQualityState.STALE
    val displayMetric = when {
        !isValid -> null
        smoothingEnabled -> reading?.smoothedMetricValue ?: reading?.metricValue
        else -> reading?.metricValue
    }
    val formattedValue = if (isValid && definition.discreteTextDecoder != null && reading?.discreteText != null) {
        reading.discreteText
    } else if (isValid) {
        definition.formatValue(displayMetric, unitSystem)
    } else {
        quality.label.uppercase()
    }

    val accent = MaterialTheme.colorScheme.primary
    val borderColor = when (quality) {
        DataQualityState.STALE -> StatusStale.copy(alpha = 0.6f)
        DataQualityState.INVALID_MALFORMED -> StatusFault.copy(alpha = 0.6f)
        DataQualityState.SUPPORTED_VALID -> CockpitBorder
        else -> CockpitBorder.copy(alpha = 0.45f)
    }

    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        color = CockpitSurface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, borderColor),
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = definition.shortName,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                QualityStateChip(quality)
            }

            Spacer(Modifier.height(8.dp))

            if (useGaugeArc && isValid && displayMetric != null && definition.discreteTextDecoder == null) {
                val minVal = definition.minRangeMetric
                val maxVal = definition.maxRangeMetric
                val fraction = ((displayMetric - minVal) / (maxVal - minVal).coerceAtLeast(1.0))
                    .toFloat()
                    .coerceIn(0f, 1f)
                val arcColor = if (quality == DataQualityState.STALE) StatusStale else accent

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(104.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.size(104.dp)) {
                        val strokeWidth = 10.dp.toPx()
                        val pad = strokeWidth / 2f
                        val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
                        drawArc(
                            color = CockpitSurfaceHigh,
                            startAngle = 140f,
                            sweepAngle = 260f,
                            useCenter = false,
                            topLeft = Offset(pad, pad),
                            size = arcSize,
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                        )
                        drawArc(
                            color = arcColor,
                            startAngle = 140f,
                            sweepAngle = 260f * fraction,
                            useCenter = false,
                            topLeft = Offset(pad, pad),
                            size = arcSize,
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = formattedValue,
                            style = TelemetryNumberMedium,
                            color = if (quality == DataQualityState.STALE) StatusStale else MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = definition.unitFor(unitSystem),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(74.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = formattedValue,
                        style = if (isValid && formattedValue.length <= 8) TelemetryNumberLarge else MaterialTheme.typography.titleMedium,
                        color = when (quality) {
                            DataQualityState.SUPPORTED_VALID -> MaterialTheme.colorScheme.onSurface
                            DataQualityState.STALE -> StatusStale
                            DataQualityState.INVALID_MALFORMED -> StatusFault
                            else -> TextMuted
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isValid && definition.discreteTextDecoder == null) {
                        Text(
                            text = definition.unitFor(unitSystem),
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )
                    } else if (!isValid) {
                        Text(
                            text = if (quality == DataQualityState.UNSUPPORTED) "Not reported by ECU" else "No valid reading",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                    }
                }
            }

            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = definition.servicePidLabel,
                    style = TelemetryMonoSmall,
                    color = TextMuted
                )
                reading?.provenance?.let { ProvenanceChip(it) }
            }
        }
    }
}

@Composable
fun TelemetryLineChart(
    points: List<TelemetryPoint>,
    definition: PidDefinition,
    unitSystem: UnitSystem,
    showSmoothedOverlay: Boolean,
    modifier: Modifier = Modifier
) {
    val accent = MaterialTheme.colorScheme.primary
    if (points.size < 2) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(180.dp)
                .background(CockpitSurface, RoundedCornerShape(14.dp))
                .border(1.dp, CockpitBorder, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Waiting for live telemetry samples for ${definition.shortName}...",
                style = MaterialTheme.typography.bodyMedium,
                color = TextMuted
            )
        }
        return
    }

    val convertedRaw = points.map { definition.convertValue(it.rawMetric, unitSystem) }
    val convertedSmooth = points.map { definition.convertValue(it.smoothedMetric, unitSystem) }
    val minVal = (convertedRaw.minOrNull() ?: 0.0).coerceAtMost(definition.minFor(unitSystem))
    val maxVal = (convertedRaw.maxOrNull() ?: 100.0).let {
        if (it - minVal < 1.0) minVal + 10.0 else it
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(200.dp)
            .background(CockpitSurface, RoundedCornerShape(14.dp))
            .border(1.dp, CockpitBorder, RoundedCornerShape(14.dp))
            .padding(12.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val span = (maxVal - minVal).coerceAtLeast(1e-6)

            // Horizontal reference lines
            for (i in 0..3) {
                val y = h * i / 3f
                drawLine(
                    color = CockpitBorder.copy(alpha = 0.5f),
                    start = Offset(0f, y),
                    end = Offset(w, y),
                    strokeWidth = 1.dp.toPx()
                )
            }

            fun buildPath(values: List<Double>): Path {
                val p = Path()
                values.forEachIndexed { idx, v ->
                    val x = (idx.toFloat() / (values.size - 1).coerceAtLeast(1)) * w
                    val normY = ((v - minVal) / span).toFloat().coerceIn(0f, 1f)
                    val y = h - normY * h
                    if (idx == 0) p.moveTo(x, y) else p.lineTo(x, y)
                }
                return p
            }

            // Raw unsmoothed trace
            drawPath(
                path = buildPath(convertedRaw),
                color = if (showSmoothedOverlay) TextSecondary.copy(alpha = 0.55f) else accent,
                style = Stroke(width = if (showSmoothedOverlay) 1.5.dp.toPx() else 2.5.dp.toPx(), cap = StrokeCap.Round)
            )

            // Optional smoothed display overlay
            if (showSmoothedOverlay) {
                drawPath(
                    path = buildPath(convertedSmooth),
                    color = accent,
                    style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }

        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Max ${"%.1f".format(java.util.Locale.US, maxVal)} ${definition.unitFor(unitSystem)}",
                style = TelemetryMonoSmall,
                color = TextMuted
            )
            Text(
                text = "Min ${"%.1f".format(java.util.Locale.US, minVal)} ${definition.unitFor(unitSystem)}",
                style = TelemetryMonoSmall,
                color = TextMuted
            )
        }
    }
}
