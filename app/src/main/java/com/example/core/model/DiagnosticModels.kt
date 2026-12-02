package com.example.core.model

import kotlinx.serialization.Serializable

enum class AdapterType(val displayName: String, val shortLabel: String) {
    BLUETOOTH_CLASSIC("Bluetooth Classic (SPP)", "BT Classic"),
    BLUETOOTH_LE("Bluetooth Low Energy (GATT)", "BLE"),
    WIFI_TCP("Wi-Fi OBD (TCP/IP)", "Wi-Fi"),
    USB_SERIAL("USB Serial (OTG Host)", "USB"),
    DEMO_SIMULATOR("Simulated ECU (Demo Mode)", "DEMO")
}

enum class ConnectionStage(val label: String, val isVehicleReady: Boolean) {
    DISCONNECTED("Disconnected", false),
    CONNECTING_TRANSPORT("Connecting to Adapter...", false),
    INITIALIZING_ADAPTER("Initializing ELM/STN Adapter...", false),
    ADAPTER_READY_NO_VEHICLE("Adapter Ready — Waiting for Vehicle ECU", false),
    PROBING_VEHICLE("Probing Vehicle OBD-II Bus...", false),
    CONNECTED_VEHICLE("Vehicle ECU Connected", true),
    ERROR("Connection Error", false)
}

@Serializable
data class TransportEndpoint(
    val id: String,
    val name: String,
    val address: String,
    val adapterType: AdapterType,
    val rssiDbm: Int? = null,
    val hostIp: String = "192.168.0.10",
    val port: Int = 35000,
    val usbVendorId: Int? = null,
    val usbProductId: Int? = null,
    val customAlias: String? = null
) {
    val effectiveName: String
        get() = customAlias?.takeIf { it.isNotBlank() } ?: name
}

data class AdapterInfo(
    val endpoint: TransportEndpoint,
    val elmVersion: String? = null,
    val adapterDescription: String? = null,
    val batteryVoltageText: String? = null,
    val detectedProtocol: String? = null,
    val lastResponseTimeMs: Long? = null,
    val averageLatencyMs: Long? = null,
    val signalQualityLabel: String = "Unknown",
    val compatibilityReport: CompatibilityReport? = null
)

enum class CompatibilityLevel {
    VERIFIED_GOOD,
    CAUTION_LIMITED,
    INCOMPATIBLE_OR_CLONE_RISK,
    NOT_TESTED
}

data class CompatibilityReport(
    val level: CompatibilityLevel,
    val elmIdentity: String?,
    val supportsAtal: Boolean,
    val supportsAtsp0: Boolean,
    val supportsHeaders: Boolean,
    val averageRttMs: Long?,
    val advisories: List<String>
)

@Serializable
data class VehicleProfile(
    val id: String,
    val displayName: String,
    val make: String = "Peugeot",
    val model: String = "206",
    val modelYear: Int? = null,
    val engineCode: String = "TU5JP4",
    val engineConfirmed: Boolean = false,
    val transmissionCode: String = "AL4",
    val transmissionConfirmed: Boolean = false,
    val ecuFamily: String = "Bosch ME7.4.5",
    val ecuConfirmed: Boolean = false,
    val vin: String = "",
    val vinConfirmed: Boolean = false,
    val preferredProtocolCode: String = "0", // "0" = Auto detect (ATSP0)
    val manufacturerProfileId: String = ManufacturerProfileRegistry.GENERIC_ONLY_ID,
    val notes: String = ""
)

enum class ManufacturerProfileVerification {
    STANDARD_J1979_ONLY,
    UNVERIFIED_LOCKED_NO_FABRICATED_PIDS
}

data class ManufacturerProfile(
    val id: String,
    val version: String,
    val title: String,
    val targetVehicle: String,
    val targetEcu: String,
    val targetTransmission: String,
    val requiredProtocol: String,
    val verification: ManufacturerProfileVerification,
    val summary: String,
    val al4Supported: Boolean,
    val al4RequirementNote: String
)

object ManufacturerProfileRegistry {
    const val GENERIC_ONLY_ID = "generic_obd_j1979_v1"
    const val PEUGEOT_206_TU5JP4_PROFILE_ID = "peugeot_206_tu5jp4_me745_scaffold_v1"

    val profiles: List<ManufacturerProfile> = listOf(
        ManufacturerProfile(
            id = GENERIC_ONLY_ID,
            version = "1.0.0",
            title = "Generic OBD-II / SAE J1979 (Active)",
            targetVehicle = "Any OBD-II / EOBD Compliant Vehicle",
            targetEcu = "Standard Emissions ECU ($7E8 / ISO-9141 / KWP2000 / CAN)",
            targetTransmission = "Not exposed via generic Mode $01",
            requiredProtocol = "Auto (ATSP0)",
            verification = ManufacturerProfileVerification.STANDARD_J1979_ONLY,
            summary = "Uses only verified SAE J1979 emissions PIDs, DTCs, readiness, freeze-frame, and VIN queries reported as supported by the connected ECU.",
            al4Supported = false,
            al4RequirementNote = "Generic OBD-II does not expose Peugeot AL4 transmission oil temperature, line pressure, solenoid state, or gear/lockup parameters."
        ),
        ManufacturerProfile(
            id = PEUGEOT_206_TU5JP4_PROFILE_ID,
            version = "1.0.0-scaffold",
            title = "Peugeot 206 — TU5JP4 / Bosch ME7.4.5 + AL4 (Profile Scaffold)",
            targetVehicle = "Peugeot 206 (Confirm year & ECU before selection)",
            targetEcu = "Bosch ME7.4.5 (User-confirmed only)",
            targetTransmission = "PSA AL4 4-Speed Automatic (Separate ECU)",
            requiredProtocol = "PSA KWP2000 (K-Line Pin 7) / CAN depending on model year & MUX",
            verification = ManufacturerProfileVerification.UNVERIFIED_LOCKED_NO_FABRICATED_PIDS,
            summary = "Versioned profile scaffold for Peugeot 206. No manufacturer-specific local identifiers are included without verified PSA documentation; falls back cleanly to confirmed generic J1979 PIDs and shows 'Not available through this adapter/profile' for PSA/AL4 parameters.",
            al4Supported = false,
            al4RequirementNote = "AL4 transmission diagnostics on Peugeot 206 typically require addressing a dedicated transmission ECU over PSA K-Line/KWP2000 (or CAN on later multiplexed models) with verified PSA local identifiers and compatible adapter hardware."
        )
    )

    fun findById(id: String): ManufacturerProfile =
        profiles.firstOrNull { it.id == id } ?: profiles.first()
}

enum class DataQualityState(val label: String) {
    SUPPORTED_VALID("Live"),
    STALE("Stale"),
    UNAVAILABLE("Unavailable"),
    UNSUPPORTED("Unsupported"),
    INVALID_MALFORMED("Invalid"),
    NOT_CHECKED("Not Checked")
}

enum class DataSourceProvenance(val shortBadge: String, val description: String) {
    GENERIC_OBD_II("OBD-II", "Generic SAE J1979 Standard"),
    VERIFIED_MANUFACTURER_PROFILE("PSA Profile", "Verified Manufacturer Profile"),
    CALCULATED_ESTIMATE("Calc", "Calculated Estimate"),
    SIMULATED_DEMO("DEMO", "Simulated ECU (Demo Mode)")
}

enum class UnitSystem(val label: String) {
    METRIC("Metric (km/h, °C, kPa)"),
    IMPERIAL("Imperial (mph, °F, psi)")
}

enum class PollingRateProfile(
    val label: String,
    val baseDelayMs: Long,
    val description: String
) {
    LOW("Low (Battery & Bus Safe)", 450L, "Gentle polling (~2–4 req/s max), ideal for slow K-Line ECUs"),
    BALANCED("Balanced (Recommended)", 160L, "Adaptive polling prioritizing dashboard PIDs"),
    HIGH("High (Fast CAN / STN)", 40L, "Minimal inter-request delay; adapts automatically to adapter RTT")
}

enum class LogDirection { TX, RX, INFO, ERROR }

data class RawProtocolLogEntry(
    val id: Long,
    val timestampMs: Long,
    val direction: LogDirection,
    val payload: String,
    val latencyMs: Long? = null
)

data class AlertRule(
    val pidHex: String,
    val pidName: String,
    val enabled: Boolean,
    val thresholdMetric: Double,
    val isUpperBound: Boolean = true,
    val unitMetric: String
)

data class AlertEvent(
    val id: Long = 0L,
    val timestampMs: Long,
    val pidHex: String,
    val pidName: String,
    val readingMetric: Double,
    val thresholdMetric: Double,
    val unitLabel: String,
    val acknowledged: Boolean = false
)
