package com.example.obd.polling

import com.example.core.model.DataQualityState
import com.example.core.model.PollingRateProfile
import com.example.obd.pid.PidReading
import com.example.obd.pid.PidRegistry
import com.example.obd.protocol.ElmAdapterClient
import com.example.obd.protocol.ObdService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class PollingScheduler(
    private val adapterClient: ElmAdapterClient,
    private val obdService: ObdService
) {

    private val _readings = MutableStateFlow<Map<Int, PidReading>>(emptyMap())
    val readings: StateFlow<Map<Int, PidReading>> = _readings.asStateFlow()

    private val _measuredHz = MutableStateFlow(0.0)
    val measuredHz: StateFlow<Double> = _measuredHz.asStateFlow()

    private val _isPolling = MutableStateFlow(false)
    val isPolling: StateFlow<Boolean> = _isPolling.asStateFlow()

    private var pollingJob: Job? = null
    private var watchdogJob: Job? = null

    private var activeProfile: PollingRateProfile = PollingRateProfile.BALANCED
    private var staleTimeoutMs: Long = 3500L
    private var smoothingEnabled: Boolean = true
    private var smoothingAlpha: Double = 0.35
    private var supportedPids: Set<Int> = emptySet()
    private var selectedPids: Set<Int> = emptySet()
    private var isDemoMode: Boolean = false

    fun updateConfiguration(
        profile: PollingRateProfile,
        staleMs: Long,
        smoothing: Boolean,
        alpha: Double
    ) {
        activeProfile = profile
        staleTimeoutMs = staleMs.coerceIn(1000L, 15000L)
        smoothingEnabled = smoothing
        smoothingAlpha = alpha.coerceIn(0.1, 0.9)
    }

    fun updateSupportedAndSelectedPids(
        supported: Set<Int>,
        selected: Set<Int>,
        isDemo: Boolean
    ) {
        supportedPids = supported
        selectedPids = selected
        isDemoMode = isDemo

        // Initialize explicit state for all known standard PIDs so unsupported ones never show 0!
        val current = _readings.value.toMutableMap()
        val now = System.currentTimeMillis()
        for (def in PidRegistry.standardPids) {
            if (!supported.contains(def.pid)) {
                current[def.pid] = PidReading(
                    pid = def.pid,
                    qualityState = DataQualityState.UNSUPPORTED,
                    updatedAtMs = now
                )
            } else if (!current.containsKey(def.pid) || current[def.pid]?.qualityState == DataQualityState.UNSUPPORTED) {
                current[def.pid] = PidReading(
                    pid = def.pid,
                    qualityState = DataQualityState.NOT_CHECKED,
                    updatedAtMs = now
                )
            }
        }
        _readings.value = current
    }

    fun start(
        scope: CoroutineScope,
        onNewValidReading: suspend (PidReading) -> Unit,
        onConnectionInterrupted: () -> Unit
    ) {
        stop()
        _isPolling.value = true

        pollingJob = scope.launch {
            val recentCompletionTimes = ArrayDeque<Long>()
            var tick = 0
            var consecutiveFailures = 0

            while (isActive) {
                val pollQueue = buildPriorityQueue(tick)
                if (pollQueue.isEmpty()) {
                    _measuredHz.value = 0.0
                    delay(350L)
                    continue
                }

                for (pid in pollQueue) {
                    if (!isActive) break
                    val reading = obdService.readLivePid(pid, isDemoMode)
                    val previous = _readings.value[pid]

                    val merged = if (reading.qualityState == DataQualityState.SUPPORTED_VALID && reading.metricValue != null) {
                        consecutiveFailures = 0
                        val prevSmooth = previous?.smoothedMetricValue
                        val smoothed = if (smoothingEnabled && prevSmooth != null) {
                            smoothingAlpha * reading.metricValue + (1.0 - smoothingAlpha) * prevSmooth
                        } else {
                            reading.metricValue
                        }
                        val finalReading = reading.copy(smoothedMetricValue = smoothed)
                        onNewValidReading(finalReading)
                        finalReading
                    } else {
                        consecutiveFailures++
                        // Keep previously valid reading (and let watchdog mark it STALE) rather than erasing it on transient timeout/dropout
                        when {
                            reading.qualityState == DataQualityState.INVALID_MALFORMED -> reading
                            previous?.metricValue != null -> {
                                val elapsed = System.currentTimeMillis() - previous.updatedAtMs
                                if (elapsed >= staleTimeoutMs) {
                                    previous.copy(qualityState = DataQualityState.STALE)
                                } else {
                                    previous
                                }
                            }
                            else -> reading
                        }
                    }

                    _readings.value = _readings.value.toMutableMap().apply { put(pid, merged) }

                    val now = System.currentTimeMillis()
                    recentCompletionTimes.addLast(now)
                    while (recentCompletionTimes.isNotEmpty() && now - recentCompletionTimes.first() > 2500L) {
                        recentCompletionTimes.removeFirst()
                    }
                    _measuredHz.value = if (recentCompletionTimes.size >= 2) {
                        recentCompletionTimes.size / 2.5
                    } else {
                        0.0
                    }

                    if (consecutiveFailures >= 6) {
                        adapterClient.markVehicleDisconnectedByWatchdog()
                        onConnectionInterrupted()
                        consecutiveFailures = 0
                        delay(1200L)
                    } else {
                        // Adaptive delay based on real adapter response time + profile
                        val rtt = adapterClient.adapterInfo.value?.lastResponseTimeMs ?: 40L
                        val adaptivePause = (activeProfile.baseDelayMs - (rtt / 2)).coerceAtLeast(15L)
                        delay(adaptivePause)
                    }
                }
                tick++
            }
        }

        watchdogJob = scope.launch {
            while (isActive) {
                delay(750L)
                val now = System.currentTimeMillis()
                val current = _readings.value
                var changed = false
                val updated = current.toMutableMap()
                for ((pid, reading) in current) {
                    if (reading.qualityState == DataQualityState.SUPPORTED_VALID &&
                        now - reading.updatedAtMs > staleTimeoutMs
                    ) {
                        updated[pid] = reading.copy(qualityState = DataQualityState.STALE)
                        changed = true
                    }
                }
                if (changed) {
                    _readings.value = updated
                }
            }
        }
    }

    private fun buildPriorityQueue(tick: Int): List<Int> {
        val activeSupported = selectedPids.filter { supportedPids.contains(it) }
        if (activeSupported.isEmpty()) return emptyList()

        val highPriority = activeSupported.filter { pid ->
            (PidRegistry.findByPid(pid)?.dashboardPriority ?: 0) >= 7
        }
        val normalPriority = activeSupported.filter { pid ->
            (PidRegistry.findByPid(pid)?.dashboardPriority ?: 0) < 7
        }

        // Poll high-priority PIDs (RPM, Speed, Coolant, Throttle, MAP) every cycle,
        // and rotate secondary PIDs every 2nd/3rd cycle to avoid saturating K-Line/slow ELM clones.
        val result = mutableListOf<Int>()
        result.addAll(highPriority)
        if (normalPriority.isNotEmpty()) {
            val secondaryBatch = normalPriority.filterIndexed { idx, _ -> idx % 2 == tick % 2 }
            result.addAll(secondaryBatch)
        }
        return result.ifEmpty { activeSupported }
    }

    fun stop() {
        pollingJob?.cancel()
        watchdogJob?.cancel()
        pollingJob = null
        watchdogJob = null
        _isPolling.value = false
        _measuredHz.value = 0.0
    }

    fun resetReadings() {
        _readings.value = emptyMap()
        _measuredHz.value = 0.0
    }
}
