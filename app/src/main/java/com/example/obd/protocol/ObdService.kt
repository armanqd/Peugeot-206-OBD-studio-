package com.example.obd.protocol

import com.example.core.model.DataQualityState
import com.example.core.model.DataSourceProvenance
import com.example.obd.dtc.DecodedDtc
import com.example.obd.dtc.DtcDecoder
import com.example.obd.dtc.DtcStatusCategory
import com.example.obd.pid.PidReading
import com.example.obd.pid.PidRegistry

data class DiagnosticScanResult(
    val timestampMs: Long,
    val supportedMode01Pids: Set<Int>,
    val readiness: ReadinessStatus?,
    val storedDtcs: List<DecodedDtc>,
    val pendingDtcs: List<DecodedDtc>,
    val permanentDtcs: List<DecodedDtc>,
    val permanentDtcSupported: Boolean,
    val vin: String?,
    val mode06Results: List<Mode06MonitorResult>,
    val mode06Supported: Boolean,
    val freezeFrameTriggerDtc: String?,
    val freezeFrameReadings: List<PidReading>
)

class ObdService(
    private val adapterClient: ElmAdapterClient
) {

    /**
     * Discovers all supported Mode $01 PIDs reported by the vehicle ECU via $00, $20, $40, $60.
     * Never probes higher blocks unless the previous block's continuation bit (base + 0x20) is set.
     */
    suspend fun discoverSupportedMode01Pids(isDemo: Boolean): Result<Set<Int>> {
        val supported = linkedSetOf<Int>()
        val bases = listOf(0x00, 0x20, 0x40, 0x60)

        for (base in bases) {
            val cmd = "01%02X".format(base)
            when (val res = adapterClient.sendObdCommand(cmd)) {
                is ElmParseResult.ObdFrames -> {
                    val frame = res.frames.firstOrNull { it.serviceByte == 0x41 && it.pidByte == base }
                        ?: return Result.failure(IllegalStateException("Unexpected frame in $cmd response"))
                    val decoded = ElmResponseParser.decodeSupportedPidBitmap(base, frame.dataBytes)
                        ?: return Result.failure(IllegalStateException("Invalid 4-byte PID bitmap for $cmd"))
                    supported.addAll(decoded)
                    if (!decoded.contains(base + 0x20)) {
                        break
                    }
                }
                is ElmParseResult.Error -> {
                    if (base == 0x00) {
                        return Result.failure(IllegalStateException("Supported PID discovery failed ($cmd): ${res.message}"))
                    }
                    break
                }
                is ElmParseResult.AtSuccess -> break
            }
        }
        return Result.success(supported)
    }

    suspend fun readLivePid(
        pid: Int,
        isDemo: Boolean
    ): PidReading {
        val now = System.currentTimeMillis()
        val def = PidRegistry.findByPid(pid)
            ?: return PidReading(pid = pid, qualityState = DataQualityState.UNSUPPORTED, updatedAtMs = now)

        val cmd = "01%02X".format(pid)
        return when (val res = adapterClient.sendObdCommand(cmd)) {
            is ElmParseResult.ObdFrames -> {
                val frame = res.frames.firstOrNull { it.serviceByte == 0x41 && it.pidByte == pid }
                    ?: return PidReading(
                        pid = pid,
                        qualityState = DataQualityState.INVALID_MALFORMED,
                        updatedAtMs = now,
                        errorDetail = "Mismatched service/PID frame"
                    )
                val decoded = PidRegistry.decodePid(pid, frame.dataBytes)
                val rawHex = frame.dataBytes.joinToString(" ") { "%02X".format(it) }
                if (decoded.isSuccess) {
                    PidReading(
                        pid = pid,
                        rawBytes = frame.dataBytes,
                        rawHex = rawHex,
                        metricValue = decoded.getOrThrow(),
                        discreteText = def.discreteTextDecoder?.invoke(frame.dataBytes),
                        qualityState = DataQualityState.SUPPORTED_VALID,
                        provenance = if (isDemo) DataSourceProvenance.SIMULATED_DEMO else DataSourceProvenance.GENERIC_OBD_II,
                        sourceEcu = frame.sourceHeader ?: "Default ECU",
                        updatedAtMs = now
                    )
                } else {
                    PidReading(
                        pid = pid,
                        rawBytes = frame.dataBytes,
                        rawHex = rawHex,
                        qualityState = DataQualityState.INVALID_MALFORMED,
                        sourceEcu = frame.sourceHeader,
                        updatedAtMs = now,
                        errorDetail = decoded.exceptionOrNull()?.message
                    )
                }
            }
            is ElmParseResult.Error -> {
                val quality = when (res.errorType) {
                    ElmErrorType.NO_DATA, ElmErrorType.UNSUPPORTED_COMMAND -> DataQualityState.UNAVAILABLE
                    ElmErrorType.MALFORMED_FRAME -> DataQualityState.INVALID_MALFORMED
                    else -> DataQualityState.UNAVAILABLE
                }
                PidReading(
                    pid = pid,
                    qualityState = quality,
                    updatedAtMs = now,
                    errorDetail = res.message
                )
            }
            is ElmParseResult.AtSuccess -> PidReading(
                pid = pid,
                qualityState = DataQualityState.INVALID_MALFORMED,
                updatedAtMs = now
            )
        }
    }

    suspend fun readReadiness(): Result<ReadinessStatus> {
        return when (val res = adapterClient.sendObdCommand("0101")) {
            is ElmParseResult.ObdFrames -> {
                val frame = res.frames.firstOrNull { it.serviceByte == 0x41 && it.pidByte == 0x01 }
                    ?: return Result.failure(IllegalStateException("No Mode 01 PID 01 frame"))
                val status = ElmResponseParser.decodeReadinessStatus(frame.dataBytes)
                    ?: return Result.failure(IllegalStateException("Malformed Mode 01 PID 01 readiness bytes"))
                Result.success(status)
            }
            is ElmParseResult.Error -> Result.failure(IllegalStateException(res.message))
            is ElmParseResult.AtSuccess -> Result.failure(IllegalStateException("Unexpected AT response"))
        }
    }

    suspend fun readDtcs(category: DtcStatusCategory): Result<List<DecodedDtc>> {
        val cmd = when (category) {
            DtcStatusCategory.STORED -> "03"
            DtcStatusCategory.PENDING -> "07"
            DtcStatusCategory.PERMANENT -> "0A"
        }
        val expectedResp = when (category) {
            DtcStatusCategory.STORED -> 0x43
            DtcStatusCategory.PENDING -> 0x47
            DtcStatusCategory.PERMANENT -> 0x4A
        }

        return when (val res = adapterClient.sendObdCommand(cmd)) {
            is ElmParseResult.ObdFrames -> {
                val allDtcs = res.frames
                    .filter { it.serviceByte == expectedResp }
                    .flatMap { frame ->
                        DtcDecoder.decodeDtcList(frame.dataBytes, category, frame.sourceHeader)
                    }
                    .distinctBy { "${it.code}_${it.status.name}_${it.sourceEcu}" }
                Result.success(allDtcs)
            }
            is ElmParseResult.Error -> {
                if (res.errorType == ElmErrorType.NO_DATA) {
                    if (category == DtcStatusCategory.PERMANENT) {
                        Result.failure(UnsupportedOperationException("Mode $0A Permanent DTCs not supported by this ECU"))
                    } else {
                        Result.success(emptyList())
                    }
                } else {
                    Result.failure(IllegalStateException(res.message))
                }
            }
            is ElmParseResult.AtSuccess -> Result.failure(IllegalStateException("Unexpected AT response"))
        }
    }

    suspend fun readVin(): Result<String?> {
        val supportCheck = adapterClient.sendObdCommand("0900")
        if (supportCheck is ElmParseResult.Error) {
            return if (supportCheck.errorType == ElmErrorType.NO_DATA) {
                Result.success(null)
            } else {
                Result.failure(IllegalStateException(supportCheck.message))
            }
        }
        val supported09 = (supportCheck as? ElmParseResult.ObdFrames)
            ?.frames?.firstOrNull { it.serviceByte == 0x49 && it.pidByte == 0x00 }
            ?.let { ElmResponseParser.decodeSupportedPidBitmap(0x00, it.dataBytes) }
            ?: emptySet()

        if (!supported09.contains(0x02)) {
            return Result.success(null)
        }

        return when (val vinRes = adapterClient.sendObdCommand("0902", timeoutOverrideMs = 4500L)) {
            is ElmParseResult.ObdFrames -> {
                val frame = vinRes.frames.firstOrNull { it.serviceByte == 0x49 && it.pidByte == 0x02 }
                Result.success(frame?.let { ElmResponseParser.decodeVinFromDataBytes(it.dataBytes) })
            }
            is ElmParseResult.Error -> {
                if (vinRes.errorType == ElmErrorType.NO_DATA) Result.success(null)
                else Result.failure(IllegalStateException(vinRes.message))
            }
            is ElmParseResult.AtSuccess -> Result.success(null)
        }
    }

    suspend fun readFreezeFrame(frameNumber: Int, isDemo: Boolean): Pair<String?, List<PidReading>> {
        val frameHex = "%02X".format(frameNumber.coerceIn(0, 255))
        var triggerDtc: String? = null
        val triggerRes = adapterClient.sendObdCommand("0202$frameHex")
        if (triggerRes is ElmParseResult.ObdFrames) {
            val f = triggerRes.frames.firstOrNull { it.serviceByte == 0x42 && it.pidByte == 0x02 }
            if (f != null && f.dataBytes.size >= 2) {
                triggerDtc = DtcDecoder.decodeTwoBytes(f.dataBytes[0], f.dataBytes[1])
            }
        }

        val candidatePids = listOf(0x04, 0x05, 0x06, 0x07, 0x0B, 0x0C, 0x0D, 0x0E, 0x0F, 0x11)
        val readings = mutableListOf<PidReading>()
        val now = System.currentTimeMillis()
        for (pid in candidatePids) {
            val cmd = "02%02X$frameHex".format(pid)
            val res = adapterClient.sendObdCommand(cmd)
            if (res is ElmParseResult.ObdFrames) {
                val frame = res.frames.firstOrNull { it.serviceByte == 0x42 && it.pidByte == pid } ?: continue
                val decoded = PidRegistry.decodePid(pid, frame.dataBytes)
                if (decoded.isSuccess) {
                    readings.add(
                        PidReading(
                            pid = pid,
                            rawBytes = frame.dataBytes,
                            rawHex = frame.dataBytes.joinToString(" ") { "%02X".format(it) },
                            metricValue = decoded.getOrThrow(),
                            qualityState = DataQualityState.SUPPORTED_VALID,
                            provenance = if (isDemo) DataSourceProvenance.SIMULATED_DEMO else DataSourceProvenance.GENERIC_OBD_II,
                            sourceEcu = frame.sourceHeader ?: "Freeze Frame #$frameNumber",
                            updatedAtMs = now
                        )
                    )
                }
            }
        }
        return triggerDtc to readings
    }

    suspend fun readMode06Monitors(): Result<List<Mode06MonitorResult>> {
        val supRes = adapterClient.sendObdCommand("0600")
        if (supRes is ElmParseResult.Error) {
            return if (supRes.errorType == ElmErrorType.NO_DATA || supRes.errorType == ElmErrorType.UNSUPPORTED_COMMAND) {
                Result.failure(UnsupportedOperationException("Mode $06 onboard monitoring unsupported"))
            } else {
                Result.failure(IllegalStateException(supRes.message))
            }
        }
        val frame00 = (supRes as? ElmParseResult.ObdFrames)
            ?.frames?.firstOrNull { it.serviceByte == 0x46 && it.pidByte == 0x00 }
            ?: return Result.failure(UnsupportedOperationException("Mode $06 bitmap missing"))
        val mids = ElmResponseParser.decodeSupportedPidBitmap(0x00, frame00.dataBytes)
            ?.filter { it != 0x20 }
            ?.take(6)
            ?: emptyList()

        val allResults = mutableListOf<Mode06MonitorResult>()
        for (mid in mids) {
            val res = adapterClient.sendObdCommand("06%02X".format(mid))
            if (res is ElmParseResult.ObdFrames) {
                res.frames
                    .filter { it.serviceByte == 0x46 && it.pidByte == mid }
                    .forEach { f -> allResults.addAll(ElmResponseParser.decodeMode06Results(mid, f.dataBytes)) }
            }
        }
        return Result.success(allResults)
    }

    /**
     * Mode $04: Clear emissions-related diagnostic trouble codes, freeze-frame data, and reset readiness monitors.
     * Must ONLY be called after explicit user vehicle selection and warning confirmation.
     */
    suspend fun clearEmissionDtcsConfirmed(confirmationToken: String): Result<Unit> {
        require(confirmationToken == "USER_CONFIRMED_MODE_04") {
            "Mode 04 clear refused without explicit confirmation token"
        }
        return when (val res = adapterClient.sendObdCommand("04", timeoutOverrideMs = 5000L, retriesOverride = 0)) {
            is ElmParseResult.ObdFrames -> {
                if (res.frames.any { it.serviceByte == 0x44 }) {
                    Result.success(Unit)
                } else {
                    Result.failure(IllegalStateException("Unexpected response to Mode 04 clear"))
                }
            }
            is ElmParseResult.Error -> Result.failure(IllegalStateException(res.message))
            is ElmParseResult.AtSuccess -> Result.failure(IllegalStateException("Unexpected AT reply to Mode 04"))
        }
    }
}
