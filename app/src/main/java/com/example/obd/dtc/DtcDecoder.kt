package com.example.obd.dtc

enum class DtcStatusCategory(val label: String, val serviceCode: String) {
    STORED("Stored", "Mode $03"),
    PENDING("Pending", "Mode $07"),
    PERMANENT("Permanent", "Mode $0A")
}

enum class DtcScope(val label: String) {
    GENERIC_SAE("Generic OBD-II (SAE J2012)"),
    MANUFACTURER_SPECIFIC("Manufacturer-Specific (Verify PSA Docs)")
}

data class DecodedDtc(
    val code: String,
    val systemCategory: String,
    val scope: DtcScope,
    val status: DtcStatusCategory,
    val description: String,
    val notesHint: String,
    val rawHex: String,
    val sourceEcu: String? = null
)

data class DtcReferenceEntry(
    val code: String,
    val system: String,
    val scope: DtcScope,
    val title: String,
    val details: String
)

object DtcDecoder {

    private val systemLetters = arrayOf('P', 'C', 'B', 'U')

    /**
     * Decodes a pair of OBD-II DTC bytes (per SAE J2012 / ISO 15031-6) into a 5-character code.
     * Returns null for 0x0000 padding bytes.
     */
    fun decodeTwoBytes(highByte: Int, lowByte: Int): String? {
        if (highByte == 0 && lowByte == 0) return null
        val letterIdx = (highByte ushr 6) and 0x03
        val secondDigit = (highByte ushr 4) and 0x03
        val thirdDigit = highByte and 0x0F
        val fourthDigit = (lowByte ushr 4) and 0x0F
        val fifthDigit = lowByte and 0x0F

        val letter = systemLetters[letterIdx]
        return "$letter$secondDigit" +
            Integer.toHexString(thirdDigit).uppercase() +
            Integer.toHexString(fourthDigit).uppercase() +
            Integer.toHexString(fifthDigit).uppercase()
    }

    /**
     * Decodes all DTC pairs from a Mode 03/07/0A response payload.
     * Note: On CAN (ISO 15765-4), the first byte may be a DTC count byte if payload length is odd.
     */
    fun decodeDtcList(
        dataBytes: List<Int>,
        status: DtcStatusCategory,
        sourceEcu: String? = null
    ): List<DecodedDtc> {
        if (dataBytes.isEmpty()) return emptyList()
        // CAN Mode 03/07/0A responses start with a 1-byte DTC count when total bytes is odd (1 + 2*N),
        // whereas ISO-9141/KWP2000 responses contain 2*N bytes directly (often padded to 6 bytes with 00 00).
        val dtcPayload = if (dataBytes.size % 2 == 1) {
            dataBytes.drop(1)
        } else {
            dataBytes
        }

        val out = mutableListOf<DecodedDtc>()
        var idx = 0
        while (idx + 1 < dtcPayload.size) {
            val hi = dtcPayload[idx]
            val lo = dtcPayload[idx + 1]
            val code = decodeTwoBytes(hi, lo)
            if (code != null) {
                val entry = DtcDatabase.lookup(code)
                val scope = classifyScope(code)
                out.add(
                    DecodedDtc(
                        code = code,
                        systemCategory = classifySystem(code),
                        scope = scope,
                        status = status,
                        description = entry?.title ?: fallbackDescription(code, scope),
                        notesHint = entry?.details ?: fallbackDetails(scope),
                        rawHex = "%02X %02X".format(hi, lo),
                        sourceEcu = sourceEcu
                    )
                )
            }
            idx += 2
        }
        return out
    }

    fun classifySystem(code: String): String = when (code.firstOrNull()) {
        'P' -> "Powertrain (Engine / Transmission)"
        'C' -> "Chassis (ABS / ESP / Steering)"
        'B' -> "Body (Airbag / BSI / Comfort)"
        'U' -> "Network (CAN / Multiplexing)"
        else -> "Unknown System"
    }

    fun classifyScope(code: String): DtcScope {
        val digit2 = code.getOrNull(1)
        // Per SAE J2012: 0 = Generic SAE, 2 = Generic (P2xxx), 3 = Mixed (P34xx-P39xx generic, P30xx-P33xx mfr),
        // 1 = Manufacturer-specific.
        return when (digit2) {
            '0', '2' -> DtcScope.GENERIC_SAE
            '3' -> {
                val sub = code.substring(2).toIntOrNull(16) ?: 0
                if (sub >= 0x400) DtcScope.GENERIC_SAE else DtcScope.MANUFACTURER_SPECIFIC
            }
            else -> DtcScope.MANUFACTURER_SPECIFIC
        }
    }

    private fun fallbackDescription(code: String, scope: DtcScope): String =
        if (scope == DtcScope.GENERIC_SAE) {
            "Standard SAE J2012 code ($code) — not in local summary index"
        } else {
            "Manufacturer-specific code ($code) — verify against Peugeot/PSA ECU documentation"
        }

    private fun fallbackDetails(scope: DtcScope): String =
        if (scope == DtcScope.GENERIC_SAE) {
            "Generic OBD-II code. Consult factory service documentation and freeze-frame data to verify root cause."
        } else {
            "This code falls in the manufacturer-specific range (e.g., P1xxx). Exact meaning depends on ECU family and calibration (such as Bosch ME7.4.5, Magneti Marelli, or Siemens)."
        }
}

object DtcDatabase {
    const val DATABASE_VERSION = "v2026.1-SAE-J2012-Core"
    const val SOURCE_ATTRIBUTION = "SAE J2012 / ISO 15031-6 Standard Generic Definitions (Informational Offline Index)"

    val entries: List<DtcReferenceEntry> = listOf(
        DtcReferenceEntry("P0105", "Powertrain", DtcScope.GENERIC_SAE, "Manifold Absolute Pressure (MAP) / Barometric Circuit", "Check MAP sensor electrical circuit, connector pins, and vacuum/manifold seal."),
        DtcReferenceEntry("P0106", "Powertrain", DtcScope.GENERIC_SAE, "MAP / Barometric Pressure Circuit Range/Performance", "Measured manifold pressure disagrees with throttle/RPM model; inspect vacuum leaks or fouled MAP sensor."),
        DtcReferenceEntry("P0107", "Powertrain", DtcScope.GENERIC_SAE, "MAP / Barometric Circuit Low Input", "Low voltage on MAP signal line (open 5V reference, short to ground, or sensor fault)."),
        DtcReferenceEntry("P0108", "Powertrain", DtcScope.GENERIC_SAE, "MAP / Barometric Circuit High Input", "High voltage on MAP signal line (open sensor ground or short to supply)."),
        DtcReferenceEntry("P0110", "Powertrain", DtcScope.GENERIC_SAE, "Intake Air Temperature (IAT) Sensor 1 Circuit", "Inspect IAT wiring harness and connector (integrated into MAP on many TU5JP4 manifolds)."),
        DtcReferenceEntry("P0115", "Powertrain", DtcScope.GENERIC_SAE, "Engine Coolant Temperature (ECT) Sensor 1 Circuit", "Check ECT sensor resistance, wiring harness, and green/blue connector at thermostat housing."),
        DtcReferenceEntry("P0116", "Powertrain", DtcScope.GENERIC_SAE, "Engine Coolant Temperature Circuit Range/Performance", "Plausibility error during warm-up (often stuck-open thermostat or drifting ECT sensor)."),
        DtcReferenceEntry("P0117", "Powertrain", DtcScope.GENERIC_SAE, "Engine Coolant Temperature Circuit Low", "High temperature / low resistance reading; inspect for shorted harness."),
        DtcReferenceEntry("P0118", "Powertrain", DtcScope.GENERIC_SAE, "Engine Coolant Temperature Circuit High", "Very cold reading (-40 °C); check for unplugged ECT connector or broken wire."),
        DtcReferenceEntry("P0120", "Powertrain", DtcScope.GENERIC_SAE, "Throttle/Pedal Position Sensor A Circuit", "Inspect throttle body connector and dual-track potentiometer plausibility."),
        DtcReferenceEntry("P0121", "Powertrain", DtcScope.GENERIC_SAE, "Throttle/Pedal Position Sensor A Range/Performance", "Track 1 vs Track 2 correlation or idle-stop adaptation mismatch."),
        DtcReferenceEntry("P0128", "Powertrain", DtcScope.GENERIC_SAE, "Coolant Thermostat Below Regulating Temperature", "Coolant failed to reach expected operating temperature within ECU warm-up time."),
        DtcReferenceEntry("P0130", "Powertrain", DtcScope.GENERIC_SAE, "O2 Sensor Circuit (Bank 1 Sensor 1)", "Upstream pre-cat oxygen sensor signal fault or exhaust leak ahead of probe."),
        DtcReferenceEntry("P0131", "Powertrain", DtcScope.GENERIC_SAE, "O2 Sensor Circuit Low Voltage (Bank 1 Sensor 1)", "Persistent lean reading or shorted signal wire on upstream lambda probe."),
        DtcReferenceEntry("P0133", "Powertrain", DtcScope.GENERIC_SAE, "O2 Sensor Circuit Slow Response (Bank 1 Sensor 1)", "Aged upstream lambda probe switching too slowly between rich and lean."),
        DtcReferenceEntry("P0134", "Powertrain", DtcScope.GENERIC_SAE, "O2 Sensor Circuit No Activity Detected (Bank 1 Sensor 1)", "Open heater/signal or unresponsive upstream lambda sensor."),
        DtcReferenceEntry("P0135", "Powertrain", DtcScope.GENERIC_SAE, "O2 Sensor Heater Circuit (Bank 1 Sensor 1)", "Check lambda sensor heater resistance, fuse, and ECU heater driver."),
        DtcReferenceEntry("P0136", "Powertrain", DtcScope.GENERIC_SAE, "O2 Sensor Circuit (Bank 1 Sensor 2)", "Downstream post-catalyst oxygen sensor signal fault."),
        DtcReferenceEntry("P0141", "Powertrain", DtcScope.GENERIC_SAE, "O2 Sensor Heater Circuit (Bank 1 Sensor 2)", "Downstream oxygen sensor heater element open/short or blown heater fuse."),
        DtcReferenceEntry("P0170", "Powertrain", DtcScope.GENERIC_SAE, "Fuel Trim (Bank 1)", "Long-term fuel trim reached adaptive limit; inspect vacuum leaks, fuel pressure, injectors, or O2 sensor."),
        DtcReferenceEntry("P0171", "Powertrain", DtcScope.GENERIC_SAE, "System Too Lean (Bank 1)", "Unmetered air leak, weak fuel pump/pressure, clogged injectors, or exhaust leak before O2 sensor."),
        DtcReferenceEntry("P0172", "Powertrain", DtcScope.GENERIC_SAE, "System Too Rich (Bank 1)", "Leaking injector, stuck EVAP purge valve, high fuel pressure, or skewed coolant/MAP reading."),
        DtcReferenceEntry("P0201", "Powertrain", DtcScope.GENERIC_SAE, "Injector Circuit / Open - Cylinder 1", "Check cylinder 1 fuel injector coil resistance and wiring to ECU."),
        DtcReferenceEntry("P0202", "Powertrain", DtcScope.GENERIC_SAE, "Injector Circuit / Open - Cylinder 2", "Check cylinder 2 fuel injector coil resistance and wiring to ECU."),
        DtcReferenceEntry("P0203", "Powertrain", DtcScope.GENERIC_SAE, "Injector Circuit / Open - Cylinder 3", "Check cylinder 3 fuel injector coil resistance and wiring to ECU."),
        DtcReferenceEntry("P0204", "Powertrain", DtcScope.GENERIC_SAE, "Injector Circuit / Open - Cylinder 4", "Check cylinder 4 fuel injector coil resistance and wiring to ECU."),
        DtcReferenceEntry("P0300", "Powertrain", DtcScope.GENERIC_SAE, "Random / Multiple Cylinder Misfire Detected", "Inspect coil pack, spark plugs, fuel delivery, compression, and intake vacuum leaks."),
        DtcReferenceEntry("P0301", "Powertrain", DtcScope.GENERIC_SAE, "Cylinder 1 Misfire Detected", "Check spark plug, ignition coil rail, injector #1, and cylinder compression."),
        DtcReferenceEntry("P0302", "Powertrain", DtcScope.GENERIC_SAE, "Cylinder 2 Misfire Detected", "Check spark plug, ignition coil rail, injector #2, and cylinder compression."),
        DtcReferenceEntry("P0303", "Powertrain", DtcScope.GENERIC_SAE, "Cylinder 3 Misfire Detected", "Check spark plug, ignition coil rail, injector #3, and cylinder compression."),
        DtcReferenceEntry("P0304", "Powertrain", DtcScope.GENERIC_SAE, "Cylinder 4 Misfire Detected", "Check spark plug, ignition coil rail, injector #4, and cylinder compression."),
        DtcReferenceEntry("P0325", "Powertrain", DtcScope.GENERIC_SAE, "Knock Sensor 1 Circuit (Bank 1)", "Inspect knock sensor torque, connector, and shielded wiring on engine block."),
        DtcReferenceEntry("P0335", "Powertrain", DtcScope.GENERIC_SAE, "Crankshaft Position Sensor A Circuit", "Inspect crank sensor air gap, tone ring, and wiring; often causes no-start or stalling."),
        DtcReferenceEntry("P0340", "Powertrain", DtcScope.GENERIC_SAE, "Camshaft Position Sensor A Circuit", "Check cam phase sensor / coil-pack phase detection and timing belt alignment."),
        DtcReferenceEntry("P0351", "Powertrain", DtcScope.GENERIC_SAE, "Ignition Coil A Primary/Secondary Circuit", "Inspect ignition coil pack connector, primary wiring, and coil cassette."),
        DtcReferenceEntry("P0352", "Powertrain", DtcScope.GENERIC_SAE, "Ignition Coil B Primary/Secondary Circuit", "Inspect paired ignition coil bank primary/secondary circuit."),
        DtcReferenceEntry("P0401", "Powertrain", DtcScope.GENERIC_SAE, "Exhaust Gas Recirculation (EGR) Flow Insufficient", "Inspect EGR valve carbon buildup, passages, and position feedback if equipped."),
        DtcReferenceEntry("P0410", "Powertrain", DtcScope.GENERIC_SAE, "Secondary Air Injection System", "Check secondary air pump, relay, fuse, and combi valve."),
        DtcReferenceEntry("P0420", "Powertrain", DtcScope.GENERIC_SAE, "Catalyst System Efficiency Below Threshold (Bank 1)", "Downstream O2 signal mirrors upstream too closely; check exhaust leaks before blaming converter."),
        DtcReferenceEntry("P0443", "Powertrain", DtcScope.GENERIC_SAE, "Evaporative Emission System Purge Control Valve Circuit", "Check canister purge solenoid resistance and power feed."),
        DtcReferenceEntry("P0444", "Powertrain", DtcScope.GENERIC_SAE, "EVAP Purge Control Valve Circuit Open", "Open circuit or disconnected canister purge solenoid."),
        DtcReferenceEntry("P0500", "Powertrain", DtcScope.GENERIC_SAE, "Vehicle Speed Sensor (VSS) A", "Check gearbox VSS sensor or ABS wheel speed feed depending on vehicle equipment."),
        DtcReferenceEntry("P0505", "Powertrain", DtcScope.GENERIC_SAE, "Idle Air Control System", "Throttle body carbon buildup or idle actuator regulation fault."),
        DtcReferenceEntry("P0562", "Powertrain", DtcScope.GENERIC_SAE, "System Voltage Low", "Check battery health, alternator charging output, and main ground straps."),
        DtcReferenceEntry("P0563", "Powertrain", DtcScope.GENERIC_SAE, "System Voltage High", "Check alternator voltage regulator output."),
        DtcReferenceEntry("P0606", "Powertrain", DtcScope.GENERIC_SAE, "ECM / PCM Processor Fault", "Internal ECU processor/watchdog fault; verify battery voltage stability before replacing ECU."),
        DtcReferenceEntry("P0700", "Powertrain", DtcScope.GENERIC_SAE, "Transmission Control System (MIL Request)", "Generic alert indicating the transmission control module requested MIL illumination; requires transmission-capable diagnostics for TCM sub-codes."),
        DtcReferenceEntry("P0705", "Powertrain", DtcScope.GENERIC_SAE, "Transmission Range Sensor Circuit (PRNDL Input)", "Gearbox multifunction switch alignment or wiring issue."),
        DtcReferenceEntry("P0715", "Powertrain", DtcScope.GENERIC_SAE, "Input / Turbine Speed Sensor A Circuit", "Transmission input speed sensor signal fault."),
        DtcReferenceEntry("P0720", "Powertrain", DtcScope.GENERIC_SAE, "Output Speed Sensor Circuit", "Transmission output speed sensor signal fault."),
        DtcReferenceEntry("P2100", "Powertrain", DtcScope.GENERIC_SAE, "Throttle Actuator A Control Motor Circuit/Open", "Motorized throttle body actuator wiring or H-bridge drive fault."),
        DtcReferenceEntry("P2101", "Powertrain", DtcScope.GENERIC_SAE, "Throttle Actuator A Control Motor Range/Performance", "Motorized throttle blade sticking or failing return-spring check."),
        DtcReferenceEntry("P2120", "Powertrain", DtcScope.GENERIC_SAE, "Throttle/Pedal Position Sensor/Switch D Circuit", "Accelerator pedal dual-track sensor circuit fault."),
        DtcReferenceEntry("U0100", "Network", DtcScope.GENERIC_SAE, "Lost Communication With ECM/PCM A", "CAN bus communication dropout with engine control unit."),
        DtcReferenceEntry("U0101", "Network", DtcScope.GENERIC_SAE, "Lost Communication With TCM", "CAN bus communication dropout with automatic transmission control unit.")
    )

    private val byCode = entries.associateBy { it.code }

    fun lookup(code: String): DtcReferenceEntry? = byCode[code.uppercase()]

    fun search(query: String): List<DtcReferenceEntry> {
        val q = query.trim().uppercase()
        if (q.isEmpty()) return entries
        return entries.filter {
            it.code.contains(q) ||
                it.title.uppercase().contains(q) ||
                it.details.uppercase().contains(q) ||
                it.system.uppercase().contains(q)
        }
    }
}
