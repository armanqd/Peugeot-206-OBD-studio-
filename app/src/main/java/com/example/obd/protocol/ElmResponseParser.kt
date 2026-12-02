package com.example.obd.protocol

enum class ElmErrorType(val description: String) {
    TIMEOUT("Timed out waiting for adapter prompt"),
    NO_DATA("ECU returned NO DATA (PID unsupported or no response)"),
    UNABLE_TO_CONNECT("Adapter unable to connect to vehicle ECU bus"),
    BUS_INIT_ERROR("OBD bus initialization failed (check ignition ON)"),
    CAN_ERROR("CAN bus communication error"),
    STOPPED("Adapter command stopped or interrupted"),
    UNSUPPORTED_COMMAND("Adapter rejected AT/OBD command (?)"),
    MALFORMED_FRAME("Malformed or truncated hex frame received"),
    ADAPTER_DISCONNECTED("Adapter transport disconnected")
}

sealed class ElmParseResult {
    data class AtSuccess(val lines: List<String>, val raw: String) : ElmParseResult()
    data class ObdFrames(val frames: List<ParsedObdFrame>, val raw: String) : ElmParseResult()
    data class Error(val errorType: ElmErrorType, val message: String, val raw: String) : ElmParseResult()
}

data class ParsedObdFrame(
    val sourceHeader: String?,
    val serviceByte: Int,
    val pidByte: Int?,
    val dataBytes: List<Int>,
    val rawLine: String
)

data class ReadinessMonitorItem(
    val id: String,
    val name: String,
    val plainExplanation: String,
    val supported: Boolean,
    val ready: Boolean
)

data class ReadinessStatus(
    val milOn: Boolean,
    val dtcCount: Int,
    val isCompressionIgnition: Boolean,
    val monitors: List<ReadinessMonitorItem>,
    val rawBytesHex: String
)

data class Mode06MonitorResult(
    val midHex: String,
    val tidHex: String,
    val uasHex: String,
    val rawValue: Int,
    val minLimit: Int,
    val maxLimit: Int,
    val passed: Boolean,
    val rawHex: String
)

object ElmResponseParser {

    private val hexTokenRegex = Regex("^[0-9A-Fa-f]{2}$")
    private val can11BitHeaderRegex = Regex("^(7[0-9A-Fa-f]{2})$")
    private val can29BitHeaderRegex = Regex("^([0-9A-Fa-f]{8})$")
    private val isoTpFrameIndexRegex = Regex("^([0-9A-Fa-f]):$")

    fun parseAtResponse(rawResponse: String, sentCommand: String): ElmParseResult {
        val lines = normalizeLines(rawResponse, sentCommand)
        if (lines.isEmpty()) {
            return ElmParseResult.Error(ElmErrorType.MALFORMED_FRAME, "Empty adapter reply", rawResponse)
        }
        val joinedUpper = lines.joinToString("\n").uppercase()
        detectErrorString(joinedUpper, rawResponse)?.let { return it }
        return ElmParseResult.AtSuccess(lines = lines, raw = rawResponse)
    }

    fun parseObdResponse(rawResponse: String, sentCommand: String): ElmParseResult {
        val lines = normalizeLines(rawResponse, sentCommand)
            .filterNot { line ->
                val up = line.uppercase()
                up.startsWith("SEARCHING") ||
                    up.startsWith("BUS INIT") && up.endsWith("OK")
            }

        if (lines.isEmpty()) {
            return ElmParseResult.Error(ElmErrorType.NO_DATA, "No response lines from ECU", rawResponse)
        }

        val joinedUpper = lines.joinToString("\n").uppercase()
        detectErrorString(joinedUpper, rawResponse)?.let { return it }

        val cleanCommandHex = sentCommand.replace(" ", "").uppercase()
        val expectedRequestMode = cleanCommandHex.take(2).toIntOrNull(16)
        val expectedResponseMode = expectedRequestMode?.plus(0x40)

        // Check for ISO-TP multi-frame response lines like:
        // "7E8 10 14 49 02 01 56 46 33" or "0: 49 02 01 56 46 33" followed by "1: 32 41 ..."
        val hasColonIsoTp = lines.any { it.contains(":") }
        val parsedFrames = if (hasColonIsoTp) {
            parseIsoTpColonFrames(lines, expectedResponseMode)
        } else {
            parseStandardLines(lines, expectedResponseMode)
        }

        if (parsedFrames.isEmpty()) {
            return ElmParseResult.Error(
                ElmErrorType.MALFORMED_FRAME,
                "Could not decode valid OBD-II hex bytes from: ${lines.joinToString(" | ")}",
                rawResponse
            )
        }

        // Handle negative response (0x7F <reqService> <NRC>)
        val negativeFrame = parsedFrames.firstOrNull { it.serviceByte == 0x7F }
        if (negativeFrame != null) {
            val nrc = negativeFrame.dataBytes.getOrNull(1)
            val errType = if (nrc == 0x11 || nrc == 0x12) {
                ElmErrorType.NO_DATA
            } else {
                ElmErrorType.UNSUPPORTED_COMMAND
            }
            return ElmParseResult.Error(
                errType,
                "ECU negative response (0x7F, NRC=0x${nrc?.toString(16)?.uppercase() ?: "??"})",
                rawResponse
            )
        }

        return ElmParseResult.ObdFrames(frames = parsedFrames, raw = rawResponse)
    }

    private fun detectErrorString(joinedUpper: String, raw: String): ElmParseResult.Error? {
        return when {
            joinedUpper.contains("NO DATA") ->
                ElmParseResult.Error(ElmErrorType.NO_DATA, "NO DATA", raw)
            joinedUpper.contains("UNABLE TO CONNECT") ->
                ElmParseResult.Error(ElmErrorType.UNABLE_TO_CONNECT, "UNABLE TO CONNECT", raw)
            joinedUpper.contains("BUS INIT") && (joinedUpper.contains("ERROR") || joinedUpper.contains("FAIL")) ->
                ElmParseResult.Error(ElmErrorType.BUS_INIT_ERROR, "BUS INIT ERROR", raw)
            joinedUpper.contains("CAN ERROR") || joinedUpper.contains("FB ERROR") || joinedUpper.contains("BUS ERROR") ->
                ElmParseResult.Error(ElmErrorType.CAN_ERROR, "Bus/CAN communication error", raw)
            joinedUpper.contains("STOPPED") ->
                ElmParseResult.Error(ElmErrorType.STOPPED, "Adapter reported STOPPED", raw)
            joinedUpper.contains("DATA ERROR") || joinedUpper.contains("BUFFER FULL") ->
                ElmParseResult.Error(ElmErrorType.MALFORMED_FRAME, "Adapter reported DATA ERROR / BUFFER FULL", raw)
            joinedUpper.trim() == "?" ->
                ElmParseResult.Error(ElmErrorType.UNSUPPORTED_COMMAND, "Adapter returned '?'", raw)
            else -> null
        }
    }

    fun normalizeLines(rawResponse: String, sentCommand: String): List<String> {
        val cleanedSent = sentCommand.trim().replace(" ", "").uppercase()
        return rawResponse
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .split('\n')
            .map { it.replace(">", "").trim() }
            .filter { it.isNotBlank() }
            .filterNot { line ->
                cleanedSent.isNotEmpty() && line.replace(" ", "").uppercase() == cleanedSent
            }
    }

    private fun parseStandardLines(lines: List<String>, expectedResponseMode: Int?): List<ParsedObdFrame> {
        val results = mutableListOf<ParsedObdFrame>()
        for (line in lines) {
            val tokens = splitTokens(line) ?: continue
            var header: String? = null
            var payloadStart = 0

            // Detect CAN 11-bit header (e.g., 7E8 ...)
            if (tokens.size >= 3 && can11BitHeaderRegex.matches(tokens[0])) {
                header = tokens[0].uppercase()
                payloadStart = 1
                // Check if next byte is PCI length byte in raw CAN with ATH1 (e.g., 7E8 04 41 0C 1A F8)
                val maybePci = tokens[payloadStart].toIntOrNull(16)
                val maybeMode = tokens.getOrNull(payloadStart + 1)?.toIntOrNull(16)
                if (maybePci != null && maybePci in 1..7 &&
                    (expectedResponseMode == null || maybeMode == expectedResponseMode || maybeMode == 0x7F)
                ) {
                    payloadStart += 1
                }
            } else if (tokens.size >= 4 && can29BitHeaderRegex.matches(tokens[0])) {
                header = tokens[0].uppercase()
                payloadStart = 1
                val maybePci = tokens[payloadStart].toIntOrNull(16)
                val maybeMode = tokens.getOrNull(payloadStart + 1)?.toIntOrNull(16)
                if (maybePci != null && maybePci in 1..7 &&
                    (expectedResponseMode == null || maybeMode == expectedResponseMode || maybeMode == 0x7F)
                ) {
                    payloadStart += 1
                }
            } else if (tokens.size >= 5 && isIso9141Header(tokens, expectedResponseMode)) {
                // ISO-9141 / KWP2000 3-byte header: e.g. 48 6B 10 41 0C 1A F8 [checksum]
                header = tokens.subList(0, 3).joinToString(" ").uppercase()
                payloadStart = 3
            }

            val payloadTokens = tokens.subList(payloadStart, tokens.size)
            // Strip trailing ISO-9141 checksum byte if header was 3-byte ISO-9141/KWP2000
            val effectiveTokens = if (header != null && header.contains(" ") && payloadTokens.size > 2) {
                val allBytes = tokens.mapNotNull { it.toIntOrNull(16) }
                if (allBytes.size == tokens.size && isValidIsoChecksum(allBytes)) {
                    payloadTokens.dropLast(1)
                } else {
                    payloadTokens
                }
            } else {
                payloadTokens
            }

            if (effectiveTokens.isEmpty()) continue
            val bytes = parseHexByteList(effectiveTokens) ?: continue
            val serviceByte = bytes[0]
            if (expectedResponseMode != null && serviceByte != expectedResponseMode && serviceByte != 0x7F) {
                continue
            }

            val hasPidByte = serviceByte in setOf(0x41, 0x42, 0x46, 0x49)
            val pidByte = if (hasPidByte && bytes.size >= 2) bytes[1] else null
            val dataOffset = when {
                serviceByte == 0x42 && bytes.size >= 3 -> 3 // Mode 02 includes PID + Freeze Frame #
                hasPidByte && bytes.size >= 2 -> 2
                else -> 1
            }
            val dataBytes = if (dataOffset <= bytes.size) bytes.subList(dataOffset, bytes.size) else emptyList()

            results.add(
                ParsedObdFrame(
                    sourceHeader = header,
                    serviceByte = serviceByte,
                    pidByte = pidByte,
                    dataBytes = dataBytes,
                    rawLine = line
                )
            )
        }
        return results
    }

    private fun parseIsoTpColonFrames(lines: List<String>, expectedResponseMode: Int?): List<ParsedObdFrame> {
        // Group consecutive ISO-TP lines by optional header prefix (e.g., "7E8 0: 49 02 ..." or "0: 49 02 ...")
        val assembledBytesByHeader = linkedMapOf<String, MutableList<Int>>()
        var currentHeader = "DEFAULT"

        for (line in lines) {
            val parts = line.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
            if (parts.isEmpty()) continue
            val colonIdx = parts.indexOfFirst { isoTpFrameIndexRegex.matches(it) }
            if (colonIdx == -1) continue

            if (colonIdx > 0) {
                currentHeader = parts.subList(0, colonIdx).joinToString(" ").uppercase()
            }
            val hexParts = parts.subList(colonIdx + 1, parts.size)
            val bytes = parseHexByteList(hexParts) ?: return emptyList()
            val bucket = assembledBytesByHeader.getOrPut(currentHeader) { mutableListOf() }
            bucket.addAll(bytes)
        }

        val frames = mutableListOf<ParsedObdFrame>()
        for ((hdr, bytes) in assembledBytesByHeader) {
            if (bytes.isEmpty()) continue
            val serviceByte = bytes[0]
            if (expectedResponseMode != null && serviceByte != expectedResponseMode && serviceByte != 0x7F) {
                continue
            }
            val hasPidByte = serviceByte in setOf(0x41, 0x42, 0x46, 0x49)
            val pidByte = if (hasPidByte && bytes.size >= 2) bytes[1] else null
            val dataStart = if (hasPidByte && bytes.size >= 2) 2 else 1
            frames.add(
                ParsedObdFrame(
                    sourceHeader = hdr.takeIf { it != "DEFAULT" },
                    serviceByte = serviceByte,
                    pidByte = pidByte,
                    dataBytes = bytes.subList(dataStart, bytes.size),
                    rawLine = lines.joinToString("\n")
                )
            )
        }
        return frames
    }

    private fun isIso9141Header(tokens: List<String>, expectedResponseMode: Int?): Boolean {
        if (tokens.size < 5) return false
        val b0 = tokens[0].toIntOrNull(16) ?: return false
        val b1 = tokens[1].toIntOrNull(16) ?: return false
        val b3 = tokens[3].toIntOrNull(16) ?: return false
        val looksLikeHeader = (b0 in listOf(0x48, 0x80..0x8F) || (b0 and 0xF0) == 0x80 || (b0 == 0x48 && b1 == 0x6B))
        val modeMatches = expectedResponseMode == null || b3 == expectedResponseMode || b3 == 0x7F
        return looksLikeHeader && modeMatches
    }

    private fun isValidIsoChecksum(allBytes: List<Int>): Boolean {
        if (allBytes.size < 2) return false
        val sum = allBytes.dropLast(1).sum() and 0xFF
        return sum == (allBytes.last() and 0xFF)
    }

    private fun splitTokens(line: String): List<String>? {
        val compact = line.trim()
        if (compact.isEmpty()) return null
        return if (compact.contains(" ")) {
            compact.split(Regex("\\s+")).filter { it.isNotBlank() }
        } else {
            val allHex = compact.all { it.isDigit() || it in 'A'..'F' || it in 'a'..'f' }
            if (!allHex) return null
            // With ATH1 + ATS0, an 11-bit CAN frame has a 3-nibble header (e.g. 7E8) + N*2 data nibbles = odd length!
            if (compact.length % 2 == 1 && compact.length >= 5 && compact[0] == '7') {
                listOf(compact.substring(0, 3)) + compact.substring(3).chunked(2)
            } else if (compact.length % 2 == 0) {
                compact.chunked(2)
            } else {
                null
            }
        }
    }

    private fun parseHexByteList(tokens: List<String>): List<Int>? {
        if (tokens.isEmpty()) return null
        val out = ArrayList<Int>(tokens.size)
        for (token in tokens) {
            if (!hexTokenRegex.matches(token)) return null
            out.add(token.toInt(16))
        }
        return out
    }

    /**
     * Decodes a 4-byte supported PID bitmap (e.g. from Mode 01 PID 00/20/40/60) into a set of PID ints.
     * Bit 31 (MSB of byte A) corresponds to basePid + 1; bit 0 (LSB of byte D) corresponds to basePid + 32.
     */
    fun decodeSupportedPidBitmap(basePid: Int, dataBytes: List<Int>): Set<Int>? {
        if (dataBytes.size < 4) return null
        val supported = linkedSetOf<Int>()
        for (byteIndex in 0 until 4) {
            val byteVal = dataBytes[byteIndex]
            for (bit in 7 downTo 0) {
                val offset = byteIndex * 8 + (7 - bit) + 1
                if ((byteVal and (1 shl bit)) != 0) {
                    supported.add(basePid + offset)
                }
            }
        }
        return supported
    }

    /**
     * Decodes Mode $09 PID $02 VIN bytes into a clean 17-character ASCII VIN when valid.
     */
    fun decodeVinFromDataBytes(dataBytes: List<Int>): String? {
        if (dataBytes.isEmpty()) return null
        // Mode 09 02 usually begins with a 1-byte message count (e.g., 0x01) followed by 17 ASCII bytes
        val asciiCandidates = if (dataBytes.size >= 18 && dataBytes[0] in 1..5) {
            dataBytes.drop(1)
        } else {
            dataBytes
        }
        val chars = asciiCandidates
            .filter { it in 0x20..0x7E }
            .map { it.toChar() }
            .joinToString("")
            .trim()
        return chars.takeIf { it.length >= 11 && it.any { c -> c.isLetterOrDigit() } }
    }

    /**
     * Decodes Mode $01 PID $01 MIL status, DTC count, and readiness monitors per SAE J1979.
     */
    fun decodeReadinessStatus(dataBytes: List<Int>): ReadinessStatus? {
        if (dataBytes.size < 4) return null
        val a = dataBytes[0]
        val b = dataBytes[1]
        val c = dataBytes[2]
        val d = dataBytes[3]

        val milOn = (a and 0x80) != 0
        val dtcCount = a and 0x7F
        val isCompression = (b and 0x08) != 0

        val monitors = mutableListOf<ReadinessMonitorItem>()

        fun addMonitor(id: String, name: String, explanation: String, supported: Boolean, incomplete: Boolean) {
            monitors.add(
                ReadinessMonitorItem(
                    id = id,
                    name = name,
                    plainExplanation = explanation,
                    supported = supported,
                    ready = supported && !incomplete
                )
            )
        }

        // Continuous monitors (Byte B bits 0..2 supported, bits 4..6 incomplete)
        addMonitor(
            id = "misfire",
            name = "Misfire Monitoring",
            explanation = "Continuously monitors engine crankshaft/combustion variations for cylinder misfires.",
            supported = (b and 0x01) != 0,
            incomplete = (b and 0x10) != 0
        )
        addMonitor(
            id = "fuel_system",
            name = "Fuel System Monitoring",
            explanation = "Continuously tracks short- and long-term fuel trim corrections to keep air-fuel ratio in range.",
            supported = (b and 0x02) != 0,
            incomplete = (b and 0x20) != 0
        )
        addMonitor(
            id = "components",
            name = "Comprehensive Components",
            explanation = "Continuously checks emissions-related sensors and actuators (coolant, IAT, throttle, MAP).",
            supported = (b and 0x04) != 0,
            incomplete = (b and 0x40) != 0
        )

        if (!isCompression) {
            // Spark ignition (petrol — e.g. Peugeot 206 TU5JP4)
            addMonitor(
                id = "catalyst",
                name = "Catalyst Monitor",
                explanation = "Evaluates catalytic converter oxygen storage efficiency using upstream and downstream O2 sensors.",
                supported = (c and 0x01) != 0,
                incomplete = (d and 0x01) != 0
            )
            addMonitor(
                id = "heated_catalyst",
                name = "Heated Catalyst",
                explanation = "Checks electrically heated catalyst efficiency if equipped on the vehicle.",
                supported = (c and 0x02) != 0,
                incomplete = (d and 0x02) != 0
            )
            addMonitor(
                id = "evap",
                name = "Evaporative System (EVAP)",
                explanation = "Checks fuel tank vapor containment and purge valve sealing for hydrocarbon leaks.",
                supported = (c and 0x04) != 0,
                incomplete = (d and 0x04) != 0
            )
            addMonitor(
                id = "secondary_air",
                name = "Secondary Air System",
                explanation = "Verifies secondary air injection pump/valve operation during cold-start warm-up.",
                supported = (c and 0x08) != 0,
                incomplete = (d and 0x08) != 0
            )
            addMonitor(
                id = "ac_refrigerant",
                name = "A/C Refrigerant",
                explanation = "Legacy monitor for A/C refrigerant leaks (rarely used on post-2000 vehicles).",
                supported = (c and 0x10) != 0,
                incomplete = (d and 0x10) != 0
            )
            addMonitor(
                id = "o2_sensor",
                name = "Oxygen (O2) Sensor",
                explanation = "Tests response speed and voltage switching of upstream and downstream lambda probes.",
                supported = (c and 0x20) != 0,
                incomplete = (d and 0x20) != 0
            )
            addMonitor(
                id = "o2_heater",
                name = "Oxygen Sensor Heater",
                explanation = "Verifies internal electric heater circuit on lambda probes reaches operating temperature.",
                supported = (c and 0x40) != 0,
                incomplete = (d and 0x40) != 0
            )
            addMonitor(
                id = "egr_vvt",
                name = "EGR / VVT System",
                explanation = "Checks exhaust gas recirculation flow or variable valve timing response if fitted.",
                supported = (c and 0x80) != 0,
                incomplete = (d and 0x80) != 0
            )
        } else {
            // Compression ignition (diesel — e.g. Peugeot 206 HDi)
            addMonitor("nmhc_cat", "NMHC Catalyst", "Diesel oxidation catalyst conversion efficiency.", (c and 0x01) != 0, (d and 0x01) != 0)
            addMonitor("nox_scr", "NOx / SCR Aftertreatment", "Diesel NOx reduction catalyst or SCR system.", (c and 0x02) != 0, (d and 0x02) != 0)
            addMonitor("boost_pressure", "Boost Pressure System", "Turbocharger boost control and wastegate/VGT response.", (c and 0x08) != 0, (d and 0x08) != 0)
            addMonitor("exhaust_gas_sensor", "Exhaust Gas Sensor", "Wideband O2 / NOx / exhaust temperature sensors.", (c and 0x20) != 0, (d and 0x20) != 0)
            addMonitor("pm_filter", "DPF / PM Filter", "Diesel particulate filter soot loading and regeneration check.", (c and 0x40) != 0, (d and 0x40) != 0)
            addMonitor("egr_vvt", "EGR / VVT System", "Diesel EGR valve flow and position control.", (c and 0x80) != 0, (d and 0x80) != 0)
        }

        val rawHex = dataBytes.take(4).joinToString(" ") { "%02X".format(it) }
        return ReadinessStatus(
            milOn = milOn,
            dtcCount = dtcCount,
            isCompressionIgnition = isCompression,
            monitors = monitors,
            rawBytesHex = rawHex
        )
    }

    /**
     * Decodes CAN ISO 15765-4 Mode $06 records (9 bytes per record: TID, UAS, ValH, ValL, MinH, MinL, MaxH, MaxL).
     */
    fun decodeMode06Results(midByte: Int, dataBytes: List<Int>): List<Mode06MonitorResult> {
        if (dataBytes.size < 8) return emptyList()
        val results = mutableListOf<Mode06MonitorResult>()
        val chunkSize = 8
        var idx = 0
        while (idx + chunkSize <= dataBytes.size) {
            val chunk = dataBytes.subList(idx, idx + chunkSize)
            val tid = chunk[0]
            val uas = chunk[1]
            val rawVal = (chunk[2] shl 8) or chunk[3]
            val minVal = (chunk[4] shl 8) or chunk[5]
            val maxVal = (chunk[6] shl 8) or chunk[7]
            val passed = rawVal in minVal..maxVal
            results.add(
                Mode06MonitorResult(
                    midHex = "%02X".format(midByte),
                    tidHex = "%02X".format(tid),
                    uasHex = "%02X".format(uas),
                    rawValue = rawVal,
                    minLimit = minVal,
                    maxLimit = maxVal,
                    passed = passed,
                    rawHex = chunk.joinToString(" ") { "%02X".format(it) }
                )
            )
            idx += chunkSize
        }
        return results
    }
}
