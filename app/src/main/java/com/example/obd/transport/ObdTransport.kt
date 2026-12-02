package com.example.obd.transport

import com.example.core.model.CompatibilityLevel
import com.example.core.model.CompatibilityReport
import com.example.core.model.TransportEndpoint

interface ObdTransport {
    val endpoint: TransportEndpoint
    val isConnected: Boolean

    suspend fun connect(timeoutMs: Long = 6000L): Result<Unit>
    suspend fun disconnect()

    /**
     * Sends a single AT or OBD-II command (without trailing \r) and waits until the adapter
     * returns the '>' prompt or times out.
     */
    suspend fun exchangeCommand(command: String, timeoutMs: Long = 3000L): Result<String>

    suspend fun readSignalQualityLabel(): String =
        endpoint.rssiDbm?.let { "$it dBm" } ?: endpoint.adapterType.shortLabel
}

object AdapterCompatibilityAnalyzer {

    fun analyze(
        elmVersionLine: String?,
        atAlSupported: Boolean,
        atSp0Supported: Boolean,
        atH1Supported: Boolean,
        averageRttMs: Long?
    ): CompatibilityReport {
        val advisories = mutableListOf<String>()
        val verUpper = elmVersionLine?.uppercase().orEmpty()

        val looksLikeGeneric21Clone = verUpper.contains("ELM327 V2.1")
        if (looksLikeGeneric21Clone) {
            advisories.add(
                "Adapter identifies as ELM327 v2.1. Many low-cost v2.1 clones omit long-frame (ATAL), KWP2000 fast-init, or multi-ECU header commands. If communication is unreliable, try a genuine STN11xx/STN21xx or verified ELM327 v1.4/v1.5 adapter."
            )
        }
        if (!atAlSupported) {
            advisories.add("Adapter rejected ATAL (long messages >7 bytes); multi-frame VIN or Mode $06 responses may be truncated.")
        }
        if (!atH1Supported) {
            advisories.add("Adapter rejected ATH1 (ECU header display); source ECU identification ($7E8 vs $7E9) will be unavailable.")
        }
        if (!atSp0Supported) {
            advisories.add("Adapter rejected ATSP0 (automatic protocol detection).")
        }
        if (averageRttMs != null && averageRttMs > 250L) {
            advisories.add("High command round-trip latency (${averageRttMs} ms). Prefer Low or Balanced polling profile to prevent bus congestion.")
        }

        val level = when {
            !atSp0Supported -> CompatibilityLevel.INCOMPATIBLE_OR_CLONE_RISK
            looksLikeGeneric21Clone || !atAlSupported || !atH1Supported -> CompatibilityLevel.CAUTION_LIMITED
            else -> CompatibilityLevel.VERIFIED_GOOD
        }

        if (advisories.isEmpty()) {
            advisories.add("All baseline ELM/STN initialization checks passed with healthy response timing.")
        }

        return CompatibilityReport(
            level = level,
            elmIdentity = elmVersionLine?.trim(),
            supportsAtal = atAlSupported,
            supportsAtsp0 = atSp0Supported,
            supportsHeaders = atH1Supported,
            averageRttMs = averageRttMs,
            advisories = advisories
        )
    }
}
