package com.example.obd.pid

import com.example.core.model.DataQualityState
import com.example.core.model.DataSourceProvenance
import com.example.core.model.UnitSystem
import java.util.Locale
import kotlin.math.roundToInt

enum class PidCategory(val label: String) {
    ENGINE("Engine & Air"),
    THERMAL("Temperatures"),
    FUEL("Fuel & Trims"),
    IGNITION_O2("Ignition & O2"),
    ELECTRICAL("Electrical & Misc")
}

data class PidDefinition(
    val pid: Int,
    val service: Int = 0x01,
    val name: String,
    val shortName: String,
    val description: String,
    val formulaDescription: String,
    val minBytes: Int,
    val unitMetric: String,
    val unitImperial: String,
    val precision: Int,
    val minRangeMetric: Double,
    val maxRangeMetric: Double,
    val category: PidCategory,
    val dashboardPriority: Int,
    val isPrimaryDashboardCandidate: Boolean = false,
    val defaultThresholdMetric: Double? = null,
    val decoder: (List<Int>) -> Double?,
    val toImperial: (Double) -> Double = { it },
    val discreteTextDecoder: ((List<Int>) -> String)? = null
) {
    val pidHex: String get() = "%02X".format(pid)
    val servicePidLabel: String get() = "$%02X / $%02X".format(service, pid)

    fun unitFor(unitSystem: UnitSystem): String =
        if (unitSystem == UnitSystem.IMPERIAL) unitImperial else unitMetric

    fun convertValue(metricValue: Double, unitSystem: UnitSystem): Double =
        if (unitSystem == UnitSystem.IMPERIAL) toImperial(metricValue) else metricValue

    fun minFor(unitSystem: UnitSystem): Double = convertValue(minRangeMetric, unitSystem)
    fun maxFor(unitSystem: UnitSystem): Double = convertValue(maxRangeMetric, unitSystem)

    fun formatValue(metricValue: Double?, unitSystem: UnitSystem): String {
        if (metricValue == null) return "—"
        val converted = convertValue(metricValue, unitSystem)
        return String.format(Locale.US, "%.${precision}f", converted)
    }
}

data class PidReading(
    val pid: Int,
    val rawBytes: List<Int> = emptyList(),
    val rawHex: String = "",
    val metricValue: Double? = null,
    val smoothedMetricValue: Double? = null,
    val discreteText: String? = null,
    val qualityState: DataQualityState = DataQualityState.NOT_CHECKED,
    val provenance: DataSourceProvenance = DataSourceProvenance.GENERIC_OBD_II,
    val sourceEcu: String? = null,
    val updatedAtMs: Long = 0L,
    val errorDetail: String? = null
)

object PidRegistry {

    private fun cToF(c: Double): Double = c * 9.0 / 5.0 + 32.0
    private fun kpaToPsi(kpa: Double): Double = kpa * 0.1450377377
    private fun kmhToMph(kmh: Double): Double = kmh * 0.6213711922
    private fun kmToMiles(km: Double): Double = km * 0.6213711922
    private fun gsToLbMin(gs: Double): Double = gs * 0.1322773573

    val standardPids: List<PidDefinition> = listOf(
        PidDefinition(
            pid = 0x0C,
            name = "Engine RPM",
            shortName = "RPM",
            description = "Crankshaft rotational speed measured by the engine speed sensor.",
            formulaDescription = "((A × 256) + B) / 4",
            minBytes = 2,
            unitMetric = "rpm",
            unitImperial = "rpm",
            precision = 0,
            minRangeMetric = 0.0,
            maxRangeMetric = 7500.0,
            category = PidCategory.ENGINE,
            dashboardPriority = 10,
            isPrimaryDashboardCandidate = true,
            defaultThresholdMetric = 6200.0,
            decoder = { b -> ((b[0] * 256) + b[1]) / 4.0 }
        ),
        PidDefinition(
            pid = 0x0D,
            name = "Vehicle Speed",
            shortName = "Speed",
            description = "Vehicle road speed reported by the ECU/ABS speed input.",
            formulaDescription = "A",
            minBytes = 1,
            unitMetric = "km/h",
            unitImperial = "mph",
            precision = 0,
            minRangeMetric = 0.0,
            maxRangeMetric = 220.0,
            category = PidCategory.ENGINE,
            dashboardPriority = 9,
            isPrimaryDashboardCandidate = true,
            decoder = { b -> b[0].toDouble() },
            toImperial = ::kmhToMph
        ),
        PidDefinition(
            pid = 0x05,
            name = "Engine Coolant Temperature",
            shortName = "Coolant",
            description = "Engine coolant temperature from the thermostat housing sensor.",
            formulaDescription = "A - 40",
            minBytes = 1,
            unitMetric = "°C",
            unitImperial = "°F",
            precision = 0,
            minRangeMetric = -40.0,
            maxRangeMetric = 130.0,
            category = PidCategory.THERMAL,
            dashboardPriority = 8,
            isPrimaryDashboardCandidate = true,
            defaultThresholdMetric = 105.0,
            decoder = { b -> (b[0] - 40).toDouble() },
            toImperial = ::cToF
        ),
        PidDefinition(
            pid = 0x11,
            name = "Throttle Position",
            shortName = "Throttle",
            description = "Absolute throttle plate position percentage.",
            formulaDescription = "A × 100 / 255",
            minBytes = 1,
            unitMetric = "%",
            unitImperial = "%",
            precision = 1,
            minRangeMetric = 0.0,
            maxRangeMetric = 100.0,
            category = PidCategory.ENGINE,
            dashboardPriority = 7,
            isPrimaryDashboardCandidate = true,
            decoder = { b -> b[0] * 100.0 / 255.0 }
        ),
        PidDefinition(
            pid = 0x0B,
            name = "Intake Manifold Pressure (MAP)",
            shortName = "MAP",
            description = "Absolute air pressure inside the intake manifold (common primary load sensor on TU5JP4).",
            formulaDescription = "A",
            minBytes = 1,
            unitMetric = "kPa",
            unitImperial = "psi",
            precision = 0,
            minRangeMetric = 10.0,
            maxRangeMetric = 115.0,
            category = PidCategory.ENGINE,
            dashboardPriority = 7,
            isPrimaryDashboardCandidate = true,
            decoder = { b -> b[0].toDouble() },
            toImperial = ::kpaToPsi
        ),
        PidDefinition(
            pid = 0x04,
            name = "Calculated Engine Load",
            shortName = "Load",
            description = "Percentage of peak available torque currently being produced.",
            formulaDescription = "A × 100 / 255",
            minBytes = 1,
            unitMetric = "%",
            unitImperial = "%",
            precision = 1,
            minRangeMetric = 0.0,
            maxRangeMetric = 100.0,
            category = PidCategory.ENGINE,
            dashboardPriority = 6,
            decoder = { b -> b[0] * 100.0 / 255.0 }
        ),
        PidDefinition(
            pid = 0x0F,
            name = "Intake Air Temperature",
            shortName = "IAT",
            description = "Temperature of air entering the intake manifold.",
            formulaDescription = "A - 40",
            minBytes = 1,
            unitMetric = "°C",
            unitImperial = "°F",
            precision = 0,
            minRangeMetric = -40.0,
            maxRangeMetric = 90.0,
            category = PidCategory.THERMAL,
            dashboardPriority = 5,
            decoder = { b -> (b[0] - 40).toDouble() },
            toImperial = ::cToF
        ),
        PidDefinition(
            pid = 0x06,
            name = "Short-Term Fuel Trim (Bank 1)",
            shortName = "STFT B1",
            description = "Immediate ECU fuel injection correction driven by upstream O2 sensor.",
            formulaDescription = "(A - 128) × 100 / 128",
            minBytes = 1,
            unitMetric = "%",
            unitImperial = "%",
            precision = 1,
            minRangeMetric = -30.0,
            maxRangeMetric = 30.0,
            category = PidCategory.FUEL,
            dashboardPriority = 5,
            decoder = { b -> (b[0] - 128) * 100.0 / 128.0 }
        ),
        PidDefinition(
            pid = 0x07,
            name = "Long-Term Fuel Trim (Bank 1)",
            shortName = "LTFT B1",
            description = "Learned adaptive fuel correction stored over driving cycles.",
            formulaDescription = "(A - 128) × 100 / 128",
            minBytes = 1,
            unitMetric = "%",
            unitImperial = "%",
            precision = 1,
            minRangeMetric = -30.0,
            maxRangeMetric = 30.0,
            category = PidCategory.FUEL,
            dashboardPriority = 4,
            decoder = { b -> (b[0] - 128) * 100.0 / 128.0 }
        ),
        PidDefinition(
            pid = 0x08,
            name = "Short-Term Fuel Trim (Bank 2)",
            shortName = "STFT B2",
            description = "Immediate Bank 2 fuel correction (only supported on dual-bank engines).",
            formulaDescription = "(A - 128) × 100 / 128",
            minBytes = 1,
            unitMetric = "%",
            unitImperial = "%",
            precision = 1,
            minRangeMetric = -30.0,
            maxRangeMetric = 30.0,
            category = PidCategory.FUEL,
            dashboardPriority = 2,
            decoder = { b -> (b[0] - 128) * 100.0 / 128.0 }
        ),
        PidDefinition(
            pid = 0x09,
            name = "Long-Term Fuel Trim (Bank 2)",
            shortName = "LTFT B2",
            description = "Learned Bank 2 fuel correction (only supported on dual-bank engines).",
            formulaDescription = "(A - 128) × 100 / 128",
            minBytes = 1,
            unitMetric = "%",
            unitImperial = "%",
            precision = 1,
            minRangeMetric = -30.0,
            maxRangeMetric = 30.0,
            category = PidCategory.FUEL,
            dashboardPriority = 2,
            decoder = { b -> (b[0] - 128) * 100.0 / 128.0 }
        ),
        PidDefinition(
            pid = 0x0E,
            name = "Ignition Timing Advance",
            shortName = "Timing",
            description = "Spark timing advance before top dead center (BTDC) for cylinder #1.",
            formulaDescription = "A / 2 - 64",
            minBytes = 1,
            unitMetric = "° BTDC",
            unitImperial = "° BTDC",
            precision = 1,
            minRangeMetric = -20.0,
            maxRangeMetric = 55.0,
            category = PidCategory.IGNITION_O2,
            dashboardPriority = 5,
            decoder = { b -> b[0] / 2.0 - 64.0 }
        ),
        PidDefinition(
            pid = 0x10,
            name = "Mass Air Flow Rate (MAF)",
            shortName = "MAF",
            description = "Air mass entering the engine (only present if vehicle uses a MAF sensor).",
            formulaDescription = "((A × 256) + B) / 100",
            minBytes = 2,
            unitMetric = "g/s",
            unitImperial = "lb/min",
            precision = 2,
            minRangeMetric = 0.0,
            maxRangeMetric = 180.0,
            category = PidCategory.ENGINE,
            dashboardPriority = 4,
            decoder = { b -> ((b[0] * 256) + b[1]) / 100.0 },
            toImperial = ::gsToLbMin
        ),
        PidDefinition(
            pid = 0x03,
            name = "Fuel System Status",
            shortName = "Fuel Loop",
            description = "Open-loop or closed-loop lambda fuel control state for Bank 1.",
            formulaDescription = "Bitmask A (Bank 1)",
            minBytes = 1,
            unitMetric = "state",
            unitImperial = "state",
            precision = 0,
            minRangeMetric = 0.0,
            maxRangeMetric = 16.0,
            category = PidCategory.FUEL,
            dashboardPriority = 4,
            decoder = { b -> b[0].toDouble() },
            discreteTextDecoder = { b -> decodeFuelSystemStatus(b[0]) }
        ),
        PidDefinition(
            pid = 0x14,
            name = "O2 Sensor 1 (Bank 1) Voltage",
            shortName = "O2 B1S1",
            description = "Upstream lambda sensor voltage (narrowband 0.1–0.9V) and associated STFT.",
            formulaDescription = "A / 200 (V)",
            minBytes = 2,
            unitMetric = "V",
            unitImperial = "V",
            precision = 3,
            minRangeMetric = 0.0,
            maxRangeMetric = 1.275,
            category = PidCategory.IGNITION_O2,
            dashboardPriority = 4,
            decoder = { b -> b[0] / 200.0 },
            discreteTextDecoder = { b ->
                val v = String.format(Locale.US, "%.3f V", b[0] / 200.0)
                if (b[1] == 0xFF) v else "$v (${((b[1] - 128) * 100.0 / 128.0).roundToInt()}%)"
            }
        ),
        PidDefinition(
            pid = 0x15,
            name = "O2 Sensor 2 (Bank 1) Voltage",
            shortName = "O2 B1S2",
            description = "Downstream post-catalyst lambda sensor voltage.",
            formulaDescription = "A / 200 (V)",
            minBytes = 2,
            unitMetric = "V",
            unitImperial = "V",
            precision = 3,
            minRangeMetric = 0.0,
            maxRangeMetric = 1.275,
            category = PidCategory.IGNITION_O2,
            dashboardPriority = 3,
            decoder = { b -> b[0] / 200.0 }
        ),
        PidDefinition(
            pid = 0x42,
            name = "Control Module Voltage",
            shortName = "ECU Volt",
            description = "Supply voltage measured internally at the engine ECU.",
            formulaDescription = "((A × 256) + B) / 1000",
            minBytes = 2,
            unitMetric = "V",
            unitImperial = "V",
            precision = 2,
            minRangeMetric = 9.0,
            maxRangeMetric = 16.0,
            category = PidCategory.ELECTRICAL,
            dashboardPriority = 6,
            defaultThresholdMetric = 15.2,
            decoder = { b -> ((b[0] * 256) + b[1]) / 1000.0 }
        ),
        PidDefinition(
            pid = 0x0A,
            name = "Fuel Rail Pressure (Gauge)",
            shortName = "Fuel Press",
            description = "Fuel pressure relative to atmospheric pressure (if supported).",
            formulaDescription = "A × 3",
            minBytes = 1,
            unitMetric = "kPa",
            unitImperial = "psi",
            precision = 0,
            minRangeMetric = 0.0,
            maxRangeMetric = 765.0,
            category = PidCategory.FUEL,
            dashboardPriority = 3,
            decoder = { b -> (b[0] * 3).toDouble() },
            toImperial = ::kpaToPsi
        ),
        PidDefinition(
            pid = 0x1F,
            name = "Run Time Since Engine Start",
            shortName = "Run Time",
            description = "Elapsed seconds since the engine was last started.",
            formulaDescription = "(A × 256) + B",
            minBytes = 2,
            unitMetric = "s",
            unitImperial = "s",
            precision = 0,
            minRangeMetric = 0.0,
            maxRangeMetric = 7200.0,
            category = PidCategory.ELECTRICAL,
            dashboardPriority = 2,
            decoder = { b -> ((b[0] * 256) + b[1]).toDouble() }
        ),
        PidDefinition(
            pid = 0x21,
            name = "Distance Traveled with MIL On",
            shortName = "MIL Dist",
            description = "Distance accumulated since the Check Engine Light (MIL) was illuminated.",
            formulaDescription = "(A × 256) + B",
            minBytes = 2,
            unitMetric = "km",
            unitImperial = "mi",
            precision = 0,
            minRangeMetric = 0.0,
            maxRangeMetric = 65535.0,
            category = PidCategory.ELECTRICAL,
            dashboardPriority = 2,
            decoder = { b -> ((b[0] * 256) + b[1]).toDouble() },
            toImperial = ::kmToMiles
        ),
        PidDefinition(
            pid = 0x2F,
            name = "Fuel Tank Level Input",
            shortName = "Fuel Lvl",
            description = "Fuel level reported to the powertrain ECU (if bridged via CAN/BSI).",
            formulaDescription = "A × 100 / 255",
            minBytes = 1,
            unitMetric = "%",
            unitImperial = "%",
            precision = 1,
            minRangeMetric = 0.0,
            maxRangeMetric = 100.0,
            category = PidCategory.FUEL,
            dashboardPriority = 2,
            decoder = { b -> b[0] * 100.0 / 255.0 }
        ),
        PidDefinition(
            pid = 0x33,
            name = "Absolute Barometric Pressure",
            shortName = "Baro",
            description = "Ambient atmospheric pressure used for altitude compensation.",
            formulaDescription = "A",
            minBytes = 1,
            unitMetric = "kPa",
            unitImperial = "psi",
            precision = 0,
            minRangeMetric = 60.0,
            maxRangeMetric = 110.0,
            category = PidCategory.ENGINE,
            dashboardPriority = 2,
            decoder = { b -> b[0].toDouble() },
            toImperial = ::kpaToPsi
        ),
        PidDefinition(
            pid = 0x45,
            name = "Relative Throttle Position",
            shortName = "Rel TPS",
            description = "Throttle position relative to learned closed-stop position.",
            formulaDescription = "A × 100 / 255",
            minBytes = 1,
            unitMetric = "%",
            unitImperial = "%",
            precision = 1,
            minRangeMetric = 0.0,
            maxRangeMetric = 100.0,
            category = PidCategory.ENGINE,
            dashboardPriority = 3,
            decoder = { b -> b[0] * 100.0 / 255.0 }
        ),
        PidDefinition(
            pid = 0x46,
            name = "Ambient Air Temperature",
            shortName = "Ambient",
            description = "Outside air temperature if available to the ECU.",
            formulaDescription = "A - 40",
            minBytes = 1,
            unitMetric = "°C",
            unitImperial = "°F",
            precision = 0,
            minRangeMetric = -40.0,
            maxRangeMetric = 65.0,
            category = PidCategory.THERMAL,
            dashboardPriority = 2,
            decoder = { b -> (b[0] - 40).toDouble() },
            toImperial = ::cToF
        ),
        PidDefinition(
            pid = 0x5C,
            name = "Engine Oil Temperature",
            shortName = "Oil Temp",
            description = "Engine oil temperature (only if ECU reports PID 0x5C supported).",
            formulaDescription = "A - 40",
            minBytes = 1,
            unitMetric = "°C",
            unitImperial = "°F",
            precision = 0,
            minRangeMetric = -40.0,
            maxRangeMetric = 150.0,
            category = PidCategory.THERMAL,
            dashboardPriority = 5,
            defaultThresholdMetric = 125.0,
            decoder = { b -> (b[0] - 40).toDouble() },
            toImperial = ::cToF
        )
    )

    private val byPidMap = standardPids.associateBy { it.pid }

    fun findByPid(pid: Int): PidDefinition? = byPidMap[pid]

    fun decodePid(pid: Int, dataBytes: List<Int>): Result<Double> {
        val def = byPidMap[pid]
            ?: return Result.failure(IllegalArgumentException("Unknown PID 0x%02X".format(pid)))
        if (dataBytes.size < def.minBytes) {
            return Result.failure(
                IllegalArgumentException(
                    "Insufficient bytes for PID 0x%02X: expected >= ${def.minBytes}, got ${dataBytes.size}".format(pid)
                )
            )
        }
        val value = def.decoder(dataBytes)
            ?: return Result.failure(IllegalStateException("Decoder returned null for PID 0x%02X".format(pid)))
        if (value.isNaN() || value.isInfinite()) {
            return Result.failure(IllegalStateException("Non-finite value decoded for PID 0x%02X".format(pid)))
        }
        return Result.success(value)
    }

    fun decodeFuelSystemStatus(byteA: Int): String = when (byteA) {
        0x00 -> "Off"
        0x01 -> "Open Loop (Cold/Insufficient Temp)"
        0x02 -> "Closed Loop (O2 Sensor Active)"
        0x04 -> "Open Loop (Engine Load / Decel Cut)"
        0x08 -> "Open Loop (System Fault)"
        0x10 -> "Closed Loop (O2 Fault Fallback)"
        else -> "Raw Status 0x%02X".format(byteA)
    }
}
