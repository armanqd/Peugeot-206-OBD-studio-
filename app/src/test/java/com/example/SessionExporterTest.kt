package com.example

import com.example.data.export.SessionExporter
import com.example.data.local.DiagnosticSessionEntity
import com.example.data.local.SessionSampleEntity
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionExporterTest {

    @Test
    fun `exports unsmoothed raw hex and decoded values to CSV and JSON`() {
        val session = DiagnosticSessionEntity(
            id = 42L,
            title = "Peugeot 206 Test Run",
            startedAtMs = 1_700_000_000_000L,
            endedAtMs = 1_700_000_060_000L,
            vehicleId = "peugeot_206_default",
            vehicleSummary = "Peugeot 206 | Engine: TU5JP4",
            adapterName = "ELM327 v1.5",
            adapterType = "Bluetooth Classic",
            protocolUsed = "ISO 15765-4",
            isDemoSession = true,
            selectedPidsCsv = "0C,05",
            dtcSummary = "Stored: P0116",
            sampleCount = 2,
            averageIntervalMs = 180L,
            interruptionsCount = 1
        )
        val samples = listOf(
            SessionSampleEntity(
                id = 1L,
                sessionId = 42L,
                timestampMs = 1_700_000_001_000L,
                pidHex = "0C",
                pidName = "Engine RPM",
                rawHex = "0C 80",
                rawMetricValue = 800.0,
                unitMetric = "rpm",
                qualityState = "SUPPORTED_VALID",
                provenance = "SIMULATED_DEMO",
                sourceEcu = "7E8"
            )
        )

        val csv = SessionExporter.toCsv("206 OBD Studio", session, samples)
        assertTrue(csv.contains("timestamp_ms,iso_utc,pid_hex,pid_name,raw_hex"))
        assertTrue(csv.contains("0C,Engine RPM,0C 80,800.0,rpm"))

        val json = SessionExporter.toJson("206 OBD Studio", session, samples)
        assertTrue(json.contains("\"exportedByApp\": \"206 OBD Studio\""))
        assertTrue(json.contains("\"rawHex\": \"0C 80\""))
        assertTrue(json.contains("\"interruptionsCount\": 1"))
    }
}
