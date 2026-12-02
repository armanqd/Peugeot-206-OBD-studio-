package com.example.data.export

import com.example.data.local.DiagnosticSessionEntity
import com.example.data.local.SessionSampleEntity
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@Serializable
data class PortableJsonSample(
    val timestampMs: Long,
    val isoUtc: String,
    val pidHex: String,
    val pidName: String,
    val rawHex: String,
    val rawMetricValue: Double?,
    val unitMetric: String,
    val qualityState: String,
    val provenance: String,
    val sourceEcu: String
)

@Serializable
data class PortableJsonSessionExport(
    val schemaVersion: String = "1.0",
    val exportedByApp: String,
    val exportedAtIsoUtc: String,
    val sessionId: Long,
    val title: String,
    val isDemoSession: Boolean,
    val startedAtMs: Long,
    val endedAtMs: Long?,
    val vehicleSummary: String,
    val adapterName: String,
    val adapterType: String,
    val protocolUsed: String,
    val selectedPids: List<String>,
    val averageIntervalMs: Long,
    val interruptionsCount: Int,
    val dtcSummary: String,
    val samples: List<PortableJsonSample>
)

object SessionExporter {

    private val prettyJson = Json { prettyPrint = true }

    private fun formatIsoUtc(ms: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date(ms))
    }

    fun toCsv(
        appTitle: String,
        session: DiagnosticSessionEntity,
        samples: List<SessionSampleEntity>
    ): String {
        val sb = StringBuilder()
        sb.appendLine("# Exported By: ${escapeCsv(appTitle)}")
        sb.appendLine("# Session: ${escapeCsv(session.title)} (ID=${session.id}, Demo=${session.isDemoSession})")
        sb.appendLine("# Vehicle: ${escapeCsv(session.vehicleSummary)}")
        sb.appendLine("# Adapter: ${escapeCsv(session.adapterName)} [${escapeCsv(session.adapterType)}] Protocol: ${escapeCsv(session.protocolUsed)}")
        sb.appendLine("# Started: ${formatIsoUtc(session.startedAtMs)} | Ended: ${session.endedAtMs?.let { formatIsoUtc(it) } ?: "Active"} | Interruptions: ${session.interruptionsCount}")
        sb.appendLine("# DTC Summary: ${escapeCsv(session.dtcSummary)}")
        sb.appendLine("timestamp_ms,iso_utc,pid_hex,pid_name,raw_hex,raw_metric_value,unit_metric,quality_state,provenance,source_ecu")
        for (s in samples) {
            sb.appendLine(
                listOf(
                    s.timestampMs.toString(),
                    formatIsoUtc(s.timestampMs),
                    escapeCsv(s.pidHex),
                    escapeCsv(s.pidName),
                    escapeCsv(s.rawHex),
                    s.rawMetricValue?.toString() ?: "",
                    escapeCsv(s.unitMetric),
                    escapeCsv(s.qualityState),
                    escapeCsv(s.provenance),
                    escapeCsv(s.sourceEcu)
                ).joinToString(",")
            )
        }
        return sb.toString()
    }

    fun toJson(
        appTitle: String,
        session: DiagnosticSessionEntity,
        samples: List<SessionSampleEntity>
    ): String {
        val exportObj = PortableJsonSessionExport(
            exportedByApp = appTitle,
            exportedAtIsoUtc = formatIsoUtc(System.currentTimeMillis()),
            sessionId = session.id,
            title = session.title,
            isDemoSession = session.isDemoSession,
            startedAtMs = session.startedAtMs,
            endedAtMs = session.endedAtMs,
            vehicleSummary = session.vehicleSummary,
            adapterName = session.adapterName,
            adapterType = session.adapterType,
            protocolUsed = session.protocolUsed,
            selectedPids = session.selectedPidsCsv.split(",").filter { it.isNotBlank() },
            averageIntervalMs = session.averageIntervalMs,
            interruptionsCount = session.interruptionsCount,
            dtcSummary = session.dtcSummary,
            samples = samples.map { s ->
                PortableJsonSample(
                    timestampMs = s.timestampMs,
                    isoUtc = formatIsoUtc(s.timestampMs),
                    pidHex = s.pidHex,
                    pidName = s.pidName,
                    rawHex = s.rawHex,
                    rawMetricValue = s.rawMetricValue,
                    unitMetric = s.unitMetric,
                    qualityState = s.qualityState,
                    provenance = s.provenance,
                    sourceEcu = s.sourceEcu
                )
            }
        )
        return prettyJson.encodeToString(exportObj)
    }

    private fun escapeCsv(value: String): String {
        val needsQuotes = value.contains(',') || value.contains('"') || value.contains('\n')
        return if (needsQuotes) "\"${value.replace("\"", "\"\"")}\"" else value
    }
}
