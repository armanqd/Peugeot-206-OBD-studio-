package com.example.obd.transport

import com.example.core.model.AdapterType
import com.example.core.model.TransportEndpoint
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Simulated ELM327 v1.5 + Peugeot 206 ECU (TU5JP4-like generic OBD-II subset) transport.
 * Exercises the full AT/OBD-II protocol parser, PID decoders, DTC decoders, readiness,
 * freeze-frame, and Mode 04 clear flow without faking Peugeot/AL4-specific PIDs.
 */
class DemoObdTransport(
    override val endpoint: TransportEndpoint = TransportEndpoint(
        id = "demo_elm327_peugeot206",
        name = "Demo ECU Simulator (ELM327 v1.5)",
        address = "SIMULATED://206-DEMO",
        adapterType = AdapterType.DEMO_SIMULATOR
    )
) : ObdTransport {

    @Volatile
    private var connected = false
    private var startTimeMs = System.currentTimeMillis()
    private var echoEnabled = true
    private var headersEnabled = false
    private var spacesEnabled = true
    private var protocolCode = "0"

    // Simulated fault state: can be cleared via Mode 04
    private var storedDtcs = mutableListOf(0x01 to 0x16) // P0116 Coolant range/performance
    private var pendingDtcs = mutableListOf(0x04 to 0x20) // P0420 Catalyst efficiency pending
    private var milOn = true
    private var readinessIncompleteMask = 0x01 // Catalyst monitor incomplete after recent check

    override val isConnected: Boolean get() = connected

    override suspend fun connect(timeoutMs: Long): Result<Unit> {
        delay(220L)
        connected = true
        startTimeMs = System.currentTimeMillis()
        echoEnabled = true
        headersEnabled = false
        spacesEnabled = true
        return Result.success(Unit)
    }

    override suspend fun disconnect() {
        connected = false
    }

    override suspend fun readSignalQualityLabel(): String = "Simulated (18 ms RTT)"

    override suspend fun exchangeCommand(command: String, timeoutMs: Long): Result<String> {
        if (!connected) {
            return Result.failure(IllegalStateException("Demo transport is not connected"))
        }
        delay(18L)
        val cmd = command.trim().uppercase()
        val replyBody = when {
            cmd == "ATZ" -> {
                echoEnabled = true
                headersEnabled = false
                spacesEnabled = true
                "ELM327 v1.5 (SIMULATED)"
            }
            cmd == "ATI" -> "ELM327 v1.5 (SIMULATED)"
            cmd == "AT@1" -> "206 OBD Studio Demo Adapter"
            cmd == "ATE0" -> {
                echoEnabled = false
                "OK"
            }
            cmd == "ATE1" -> {
                echoEnabled = true
                "OK"
            }
            cmd == "ATL0" || cmd == "ATL1" -> "OK"
            cmd == "ATS0" -> {
                spacesEnabled = false
                "OK"
            }
            cmd == "ATS1" -> {
                spacesEnabled = true
                "OK"
            }
            cmd == "ATH1" -> {
                headersEnabled = true
                "OK"
            }
            cmd == "ATH0" -> {
                headersEnabled = false
                "OK"
            }
            cmd == "ATAL" -> "OK"
            cmd.startsWith("ATST") -> "OK"
            cmd.startsWith("ATSP") -> {
                protocolCode = cmd.removePrefix("ATSP").ifEmpty { "0" }
                "OK"
            }
            cmd == "ATDP" -> "AUTO, ISO 15765-4 (CAN 11/500) [SIMULATED]"
            cmd == "ATDPN" -> "A6"
            cmd == "ATRV" -> {
                val t = (System.currentTimeMillis() - startTimeMs) / 1000.0
                val v = 13.8 + 0.15 * sin(t * 0.4)
                "%.1fV".format(java.util.Locale.US, v)
            }
            cmd.startsWith("AT") -> "?"
            else -> handleObdQuery(cmd.replace(" ", ""))
        }

        val echoPrefix = if (echoEnabled && cmd != "ATZ") "$cmd\r" else ""
        return Result.success("$echoPrefix$replyBody\r\r>")
    }

    private fun handleObdQuery(hexCmd: String): String {
        val elapsedSec = (System.currentTimeMillis() - startTimeMs) / 1000.0
        // Coherent driving wave simulation: gentle idle + periodic acceleration bursts
        val cycle = elapsedSec % 24.0
        val throttlePct = when {
            cycle < 6.0 -> 14.0
            cycle < 13.0 -> 14.0 + (cycle - 6.0) * 6.5
            cycle < 18.0 -> 42.0 - (cycle - 13.0) * 4.0
            else -> 15.0 + 3.0 * sin(elapsedSec * 1.3)
        }.coerceIn(11.0, 72.0)

        val rpm = (780.0 + (throttlePct - 11.0) * 58.0 + 35.0 * sin(elapsedSec * 4.5)).coerceIn(720.0, 5200.0)
        val speedKmh = if (cycle < 5.0) 0.0 else ((throttlePct - 12.0) * 1.75).coerceIn(0.0, 108.0)
        val coolantC = (74.0 + (elapsedSec * 0.25).coerceAtMost(17.0) + 1.2 * sin(elapsedSec * 0.15)).coerceIn(20.0, 95.0)
        val iatC = (28.0 + 3.0 * sin(elapsedSec * 0.2)).coerceIn(15.0, 48.0)
        val mapKpa = (31.0 + (throttlePct - 11.0) * 1.15).coerceIn(26.0, 99.0)
        val loadPct = (21.0 + (throttlePct - 11.0) * 1.1).coerceIn(18.0, 86.0)
        val stftPct = 2.4 * sin(elapsedSec * 1.7)
        val ltftPct = 1.6
        val timingDeg = (11.5 + (rpm - 780.0) / 180.0 - (mapKpa - 31.0) * 0.08).coerceIn(4.0, 36.0)
        val o2Voltage = (0.45 + 0.36 * sin(elapsedSec * 3.1)).coerceIn(0.08, 0.88)
        val ecuVolt = 13.95 + 0.12 * sin(elapsedSec * 0.5)

        return when (hexCmd) {
            // Mode 01 supported PIDs 0x01..0x20:
            // Supports 01, 03, 04, 05, 06, 07, 0B, 0C, 0D, 0E, 0F, 11, 14, 15, 1F, 20
            // Note: intentionally leaves MAF (0x10), Bank 2 trims (0x08/0x09), Fuel Pressure (0x0A) UNSUPPORTED
            // like a typical Peugeot 206 TU5JP4 MAP-based ECU!
            "0100" -> formatCanFrame("41 00 BE 3E A8 11")
            // Mode 01 supported PIDs 0x21..0x40: supports 21, 33, 40
            "0120" -> formatCanFrame("41 20 80 00 20 01")
            // Mode 01 supported PIDs 0x41..0x60: supports 42, 45, 46
            "0140" -> formatCanFrame("41 40 4C 00 00 00")
            "0160" -> "NO DATA"

            "0101" -> {
                val totalDtcs = storedDtcs.size
                val a = (if (milOn) 0x80 else 0x00) or (totalDtcs and 0x7F)
                val b = 0x07 // Misfire, Fuel, Components supported & complete
                val c = 0x65 // Catalyst, EVAP, O2 Sensor, O2 Heater supported
                val d = readinessIncompleteMask
                formatCanFrame("41 01 %02X %02X %02X %02X".format(a, b, c, d))
            }
            "0103" -> formatCanFrame("41 03 02 00") // Closed loop
            "0104" -> formatCanFrame("41 04 %02X".format((loadPct * 255.0 / 100.0).roundToInt().coerceIn(0, 255)))
            "0105" -> formatCanFrame("41 05 %02X".format((coolantC + 40.0).roundToInt().coerceIn(0, 255)))
            "0106" -> formatCanFrame("41 06 %02X".format(((stftPct * 128.0 / 100.0) + 128.0).roundToInt().coerceIn(0, 255)))
            "0107" -> formatCanFrame("41 07 %02X".format(((ltftPct * 128.0 / 100.0) + 128.0).roundToInt().coerceIn(0, 255)))
            "010B" -> formatCanFrame("41 0B %02X".format(mapKpa.roundToInt().coerceIn(0, 255)))
            "010C" -> {
                val raw = (rpm * 4.0).roundToInt().coerceIn(0, 65535)
                formatCanFrame("41 0C %02X %02X".format((raw ushr 8) and 0xFF, raw and 0xFF))
            }
            "010D" -> formatCanFrame("41 0D %02X".format(speedKmh.roundToInt().coerceIn(0, 255)))
            "010E" -> formatCanFrame("41 0E %02X".format(((timingDeg + 64.0) * 2.0).roundToInt().coerceIn(0, 255)))
            "010F" -> formatCanFrame("41 0F %02X".format((iatC + 40.0).roundToInt().coerceIn(0, 255)))
            "0111" -> formatCanFrame("41 11 %02X".format((throttlePct * 255.0 / 100.0).roundToInt().coerceIn(0, 255)))
            "0114" -> {
                val vByte = (o2Voltage * 200.0).roundToInt().coerceIn(0, 255)
                val trimByte = ((stftPct * 128.0 / 100.0) + 128.0).roundToInt().coerceIn(0, 255)
                formatCanFrame("41 14 %02X %02X".format(vByte, trimByte))
            }
            "0115" -> formatCanFrame("41 15 88 FF") // ~0.68V downstream
            "011F" -> {
                val sec = elapsedSec.roundToInt().coerceIn(0, 65535)
                formatCanFrame("41 1F %02X %02X".format((sec ushr 8) and 0xFF, sec and 0xFF))
            }
            "0121" -> {
                val dist = if (milOn) 42 else 0
                formatCanFrame("41 21 %02X %02X".format((dist ushr 8) and 0xFF, dist and 0xFF))
            }
            "0133" -> formatCanFrame("41 33 65") // 101 kPa baro
            "0142" -> {
                val mv = (ecuVolt * 1000.0).roundToInt()
                formatCanFrame("41 42 %02X %02X".format((mv ushr 8) and 0xFF, mv and 0xFF))
            }
            "0145" -> formatCanFrame("41 45 %02X".format(((throttlePct - 8.0).coerceAtLeast(0.0) * 255.0 / 100.0).roundToInt()))
            "0146" -> formatCanFrame("41 46 %02X".format(22 + 40)) // 22 °C ambient

            // Mode 02 Freeze Frame (Frame 00)
            "020200" -> if (storedDtcs.isNotEmpty()) {
                val (hi, lo) = storedDtcs.first()
                formatCanFrame("42 02 00 %02X %02X".format(hi, lo))
            } else {
                "NO DATA"
            }
            "020400" -> if (storedDtcs.isNotEmpty()) formatCanFrame("42 04 00 5C") else "NO DATA"
            "020500" -> if (storedDtcs.isNotEmpty()) formatCanFrame("42 05 00 73") else "NO DATA" // 75 °C
            "020B00" -> if (storedDtcs.isNotEmpty()) formatCanFrame("42 0B 00 32") else "NO DATA" // 50 kPa
            "020C00" -> if (storedDtcs.isNotEmpty()) formatCanFrame("42 0C 00 22 60") else "NO DATA" // 2200 rpm
            "020D00" -> if (storedDtcs.isNotEmpty()) formatCanFrame("42 0D 00 34") else "NO DATA" // 52 km/h
            "021100" -> if (storedDtcs.isNotEmpty()) formatCanFrame("42 11 00 3D") else "NO DATA" // ~24%

            // Mode 03 / 07 / 0A DTCs
            "03" -> buildDtcReply(0x43, storedDtcs)
            "07" -> buildDtcReply(0x47, pendingDtcs)
            "0A" -> "NO DATA" // Permanent DTCs unsupported on pre-2010 ECUs

            // Mode 04 Clear emissions diagnostic data
            "04" -> {
                storedDtcs.clear()
                pendingDtcs.clear()
                milOn = false
                readinessIncompleteMask = 0x65 // Clearing resets monitors to incomplete!
                formatCanFrame("44")
            }

            // Mode 06 Onboard monitors
            "0600" -> formatCanFrame("46 00 C0 00 00 01")
            "0601" -> formatCanFrame("46 01 07 0B 01 90 00 64 03 E8")

            // Mode 09 Vehicle info (Simulated VIN clearly non-production demo marker)
            "0900" -> formatCanFrame("49 00 54 00 00 00")
            "0902" -> {
                // "VF32ANFUDEMO00206" (17 chars)
                val vinHex = "56 46 33 32 41 4E 46 55 44 45 4D 4F 30 30 32 30 36"
                val hdr = if (headersEnabled) "7E8 " else ""
                val lines = listOf(
                    "${hdr}0: 49 02 01 56 46 33",
                    "${hdr}1: 32 41 4E 46 55 44 45",
                    "${hdr}2: 4D 4F 30 30 32 30 36"
                )
                lines.joinToString("\r")
            }

            else -> "NO DATA"
        }
    }

    private fun buildDtcReply(responseMode: Int, dtcs: List<Pair<Int, Int>>): String {
        val count = dtcs.size
        val bytes = mutableListOf(responseMode, count)
        for ((hi, lo) in dtcs) {
            bytes.add(hi)
            bytes.add(lo)
        }
        if (dtcs.isEmpty()) {
            bytes.add(0x00)
            bytes.add(0x00)
        }
        return formatCanFrame(bytes.joinToString(" ") { "%02X".format(it) })
    }

    private fun formatCanFrame(payloadWithSpaces: String): String {
        val cleaned = if (spacesEnabled) payloadWithSpaces else payloadWithSpaces.replace(" ", "")
        return if (headersEnabled) {
            val byteCount = payloadWithSpaces.split(" ").size
            val prefix = if (spacesEnabled) "7E8 %02X ".format(byteCount) else "7E8%02X".format(byteCount)
            "$prefix$cleaned"
        } else {
            cleaned
        }
    }
}
