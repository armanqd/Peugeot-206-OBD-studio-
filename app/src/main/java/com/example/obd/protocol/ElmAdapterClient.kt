package com.example.obd.protocol

import com.example.core.model.AdapterInfo
import com.example.core.model.CompatibilityReport
import com.example.core.model.ConnectionStage
import com.example.core.model.LogDirection
import com.example.core.model.RawProtocolLogEntry
import com.example.obd.transport.AdapterCompatibilityAnalyzer
import com.example.obd.transport.ObdTransport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicLong

class ElmAdapterClient {

    private val requestMutex = Mutex()
    private val logIdSeq = AtomicLong(1L)
    private var transport: ObdTransport? = null

    private val _connectionStage = MutableStateFlow(ConnectionStage.DISCONNECTED)
    val connectionStage: StateFlow<ConnectionStage> = _connectionStage.asStateFlow()

    private val _adapterInfo = MutableStateFlow<AdapterInfo?>(null)
    val adapterInfo: StateFlow<AdapterInfo?> = _adapterInfo.asStateFlow()

    private val _protocolLogs = MutableStateFlow<List<RawProtocolLogEntry>>(emptyList())
    val protocolLogs: StateFlow<List<RawProtocolLogEntry>> = _protocolLogs.asStateFlow()

    private val _loggingEnabled = MutableStateFlow(true)
    fun setLoggingEnabled(enabled: Boolean) {
        _loggingEnabled.value = enabled
    }

    fun clearLogs() {
        _protocolLogs.value = emptyList()
    }

    var commandTimeoutMs: Long = 3200L
    var maxRetries: Int = 1

    suspend fun connectAndInitialize(
        newTransport: ObdTransport,
        preferredProtocolCode: String = "0"
    ): Result<AdapterInfo> {
        disconnect()
        transport = newTransport
        _connectionStage.value = ConnectionStage.CONNECTING_TRANSPORT
        appendLog(LogDirection.INFO, "Connecting transport: ${newTransport.endpoint.effectiveName} (${newTransport.endpoint.adapterType.displayName})")

        val connectResult = newTransport.connect(timeoutMs = 7000L)
        if (connectResult.isFailure) {
            val err = connectResult.exceptionOrNull()
            _connectionStage.value = ConnectionStage.ERROR
            appendLog(LogDirection.ERROR, "Transport connect failed: ${err?.message}")
            return Result.failure(err ?: IllegalStateException("Transport connection failed"))
        }

        _connectionStage.value = ConnectionStage.INITIALIZING_ADAPTER
        return initializeAdapterSequence(newTransport, preferredProtocolCode)
    }

    private suspend fun initializeAdapterSequence(
        activeTransport: ObdTransport,
        preferredProtocolCode: String
    ): Result<AdapterInfo> {
        val rtts = mutableListOf<Long>()

        val atz = sendRawAt("ATZ", timeoutOverrideMs = 4000L, retriesOverride = 0)
        val elmIdentity = (atz as? ElmParseResult.AtSuccess)?.lines?.firstOrNull()
        if (atz is ElmParseResult.Error && atz.errorType == ElmErrorType.TIMEOUT) {
            _connectionStage.value = ConnectionStage.ERROR
            return Result.failure(IllegalStateException("Adapter did not respond to ATZ reset"))
        }

        val ati = sendRawAt("ATI")
        val resolvedIdentity = elmIdentity ?: (ati as? ElmParseResult.AtSuccess)?.lines?.firstOrNull()

        sendRawAt("ATE0")
        sendRawAt("ATL0")
        sendRawAt("ATS0")
        val ath1 = sendRawAt("ATH1")
        val atAl = sendRawAt("ATAL")
        val protoCmd = "ATSP${preferredProtocolCode.ifBlank { "0" }}"
        val atSp = sendRawAt(protoCmd)
        val atRv = sendRawAt("ATRV")

        val voltage = (atRv as? ElmParseResult.AtSuccess)?.lines?.firstOrNull()
        val signalQuality = activeTransport.readSignalQualityLabel()
        val avgRtt = _protocolLogs.value
            .takeLast(12)
            .mapNotNull { it.latencyMs }
            .takeIf { it.isNotEmpty() }
            ?.average()
            ?.toLong()

        val report: CompatibilityReport = AdapterCompatibilityAnalyzer.analyze(
            elmVersionLine = resolvedIdentity,
            atAlSupported = atAl is ElmParseResult.AtSuccess,
            atSp0Supported = atSp is ElmParseResult.AtSuccess,
            atH1Supported = ath1 is ElmParseResult.AtSuccess,
            averageRttMs = avgRtt
        )

        val info = AdapterInfo(
            endpoint = activeTransport.endpoint,
            elmVersion = resolvedIdentity,
            adapterDescription = activeTransport.endpoint.adapterType.displayName,
            batteryVoltageText = voltage,
            detectedProtocol = null,
            lastResponseTimeMs = avgRtt,
            averageLatencyMs = avgRtt,
            signalQualityLabel = signalQuality,
            compatibilityReport = report
        )
        _adapterInfo.value = info
        _connectionStage.value = ConnectionStage.ADAPTER_READY_NO_VEHICLE
        appendLog(LogDirection.INFO, "Adapter initialized (${resolvedIdentity ?: "Unknown ELM"}). Waiting for vehicle ECU probe.")
        return Result.success(info)
    }

    suspend fun runCompatibilityCheck(): Result<AdapterInfo> {
        val active = transport ?: return Result.failure(IllegalStateException("No active adapter transport"))
        if (!active.isConnected) return Result.failure(IllegalStateException("Adapter disconnected"))
        return initializeAdapterSequence(active, "0")
    }

    suspend fun probeVehicleConnection(): Result<String> {
        val active = transport ?: return Result.failure(IllegalStateException("No adapter connected"))
        if (!active.isConnected) {
            _connectionStage.value = ConnectionStage.DISCONNECTED
            return Result.failure(IllegalStateException("Adapter disconnected"))
        }

        _connectionStage.value = ConnectionStage.PROBING_VEHICLE
        val probe = sendObdCommand("0100")
        return when (probe) {
            is ElmParseResult.ObdFrames -> {
                val dp = sendRawAt("ATDP")
                val protoDesc = (dp as? ElmParseResult.AtSuccess)?.lines?.firstOrNull() ?: "Detected OBD-II"
                val signal = active.readSignalQualityLabel()
                _adapterInfo.value = _adapterInfo.value?.copy(
                    detectedProtocol = protoDesc,
                    signalQualityLabel = signal
                )
                _connectionStage.value = ConnectionStage.CONNECTED_VEHICLE
                appendLog(LogDirection.INFO, "Vehicle ECU responded! Protocol: $protoDesc")
                Result.success(protoDesc)
            }
            is ElmParseResult.Error -> {
                _connectionStage.value = ConnectionStage.ADAPTER_READY_NO_VEHICLE
                appendLog(LogDirection.ERROR, "Vehicle probe failed: ${probe.message}")
                Result.failure(IllegalStateException(probe.message))
            }
            is ElmParseResult.AtSuccess -> {
                _connectionStage.value = ConnectionStage.ADAPTER_READY_NO_VEHICLE
                Result.failure(IllegalStateException("Unexpected AT reply during vehicle probe"))
            }
        }
    }

    suspend fun refreshAdapterMetrics() {
        val active = transport ?: return
        if (!active.isConnected) return
        val rv = sendRawAt("ATRV", retriesOverride = 0)
        val voltage = (rv as? ElmParseResult.AtSuccess)?.lines?.firstOrNull()
        val signal = active.readSignalQualityLabel()
        _adapterInfo.value = _adapterInfo.value?.copy(
            batteryVoltageText = voltage ?: _adapterInfo.value?.batteryVoltageText,
            signalQualityLabel = signal
        )
    }

    suspend fun sendRawAt(
        command: String,
        timeoutOverrideMs: Long? = null,
        retriesOverride: Int? = null
    ): ElmParseResult {
        val raw = executeSingleFlight(
            command = command,
            timeoutMs = timeoutOverrideMs ?: commandTimeoutMs,
            retries = retriesOverride ?: maxRetries
        )
        return raw.fold(
            onSuccess = { ElmResponseParser.parseAtResponse(it, command) },
            onFailure = { mapTransportException(it) }
        )
    }

    suspend fun sendObdCommand(
        command: String,
        timeoutOverrideMs: Long? = null,
        retriesOverride: Int? = null
    ): ElmParseResult {
        val raw = executeSingleFlight(
            command = command,
            timeoutMs = timeoutOverrideMs ?: commandTimeoutMs,
            retries = retriesOverride ?: maxRetries
        )
        return raw.fold(
            onSuccess = { ElmResponseParser.parseObdResponse(it, command) },
            onFailure = { mapTransportException(it) }
        )
    }

    /**
     * Developer-only raw command passthrough; strictly rejects Mode 04 or write/coding prefixes
     * unless executed via normal diagnostic flows.
     */
    suspend fun sendDeveloperSafeCommand(command: String): Result<String> {
        val normalized = command.trim().uppercase().replace(" ", "")
        if (normalized.isEmpty()) return Result.failure(IllegalArgumentException("Empty command"))
        val allowedAtPrefixes = listOf("ATI", "AT@1", "ATRV", "ATDP", "ATDPN", "ATSP", "ATH", "ATS", "ATL", "ATE", "ATAL")
        val isSafeAt = allowedAtPrefixes.any { normalized.startsWith(it) }
        val isSafeReadObd = normalized.startsWith("01") || normalized.startsWith("02") ||
            normalized == "03" || normalized == "07" || normalized == "0A" ||
            normalized.startsWith("06") || normalized.startsWith("09")
        if (!isSafeAt && !isSafeReadObd) {
            return Result.failure(
                SecurityException("Blocked in read-only safety terminal. Only read-only OBD ($01/$02/$03/$06/$07/$09/$0A) and diagnostic AT info commands are allowed.")
            )
        }
        return executeSingleFlight(command.trim(), commandTimeoutMs, 0)
    }

    private suspend fun executeSingleFlight(
        command: String,
        timeoutMs: Long,
        retries: Int
    ): Result<String> = requestMutex.withLock {
        val active = transport
            ?: return@withLock Result.failure(IllegalStateException("Adapter not connected"))
        if (!active.isConnected) {
            _connectionStage.value = ConnectionStage.DISCONNECTED
            return@withLock Result.failure(IllegalStateException("Adapter disconnected"))
        }

        var lastError: Throwable? = null
        val attempts = (retries + 1).coerceAtLeast(1)
        for (attempt in 1..attempts) {
            val started = System.currentTimeMillis()
            appendLog(LogDirection.TX, command)
            val res = try {
                active.exchangeCommand(command, timeoutMs)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Result.failure(t)
            }

            val rtt = System.currentTimeMillis() - started
            if (res.isSuccess) {
                val reply = res.getOrThrow()
                val compactReply = reply.replace("\r", " ").replace("\n", " ").trim()
                appendLog(LogDirection.RX, compactReply, latencyMs = rtt)
                _adapterInfo.value = _adapterInfo.value?.copy(lastResponseTimeMs = rtt)
                return@withLock Result.success(reply)
            } else {
                lastError = res.exceptionOrNull()
                appendLog(LogDirection.ERROR, "Attempt $attempt/$attempts failed: ${lastError?.message}", latencyMs = rtt)
                if (!active.isConnected) {
                    _connectionStage.value = ConnectionStage.DISCONNECTED
                    break
                }
            }
        }
        Result.failure(lastError ?: IllegalStateException("Command failed"))
    }

    private fun mapTransportException(err: Throwable): ElmParseResult.Error {
        val msg = err.message.orEmpty()
        val type = when {
            msg.contains("Timed out", ignoreCase = true) -> ElmErrorType.TIMEOUT
            msg.contains("disconnected", ignoreCase = true) || msg.contains("closed", ignoreCase = true) ->
                ElmErrorType.ADAPTER_DISCONNECTED
            else -> ElmErrorType.ADAPTER_DISCONNECTED
        }
        return ElmParseResult.Error(type, msg.ifBlank { type.description }, "")
    }

    fun markVehicleDisconnectedByWatchdog() {
        if (_connectionStage.value == ConnectionStage.CONNECTED_VEHICLE) {
            _connectionStage.value = ConnectionStage.ADAPTER_READY_NO_VEHICLE
            appendLog(LogDirection.ERROR, "Watchdog: ECU stopped responding; transitioned to Adapter Ready (No Vehicle).")
        }
    }

    suspend fun disconnect() {
        runCatching { transport?.disconnect() }
        transport = null
        _connectionStage.value = ConnectionStage.DISCONNECTED
        _adapterInfo.value = null
        appendLog(LogDirection.INFO, "Disconnected from adapter.")
    }

    private fun appendLog(direction: LogDirection, payload: String, latencyMs: Long? = null) {
        if (!_loggingEnabled.value) return
        val entry = RawProtocolLogEntry(
            id = logIdSeq.getAndIncrement(),
            timestampMs = System.currentTimeMillis(),
            direction = direction,
            payload = payload,
            latencyMs = latencyMs
        )
        val current = _protocolLogs.value
        val updated = if (current.size >= 400) current.drop(1) + entry else current + entry
        _protocolLogs.value = updated
    }
}
