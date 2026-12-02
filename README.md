# 206 OBD Studio

An Android-first native OBD-II diagnostics, live telemetry, DTC analysis, and local session-logging application built in Kotlin + Jetpack Compose with a Peugeot 206 workflow focus.

---

## Key Architecture & Accuracy Guarantees

1. **Two-Tier Connection Verification**
   - Distinguishes **Phone → Adapter** (`DISCONNECTED` → `CONNECTING_TRANSPORT` → `INITIALIZING_ADAPTER` → `ADAPTER_READY_NO_VEHICLE`) from **Adapter → Vehicle ECU** (`PROBING_VEHICLE` → `CONNECTED_VEHICLE`).
   - Never displays a successful vehicle connection merely because Bluetooth/Wi-Fi/USB connected to the adapter.
2. **No Fabricated Vehicle or Manufacturer Data**
   - Discovers supported Mode `$01` PIDs via bitmaps (`$00`, `$20`, `$40`, `$60`) before polling.
   - Unsupported, unavailable, invalid/malformed, and stale values are displayed distinctly — never as `0`.
   - Generic SAE J1979 OBD-II data is separated from versioned manufacturer profiles (`ManufacturerProfileRegistry`).
   - Peugeot 206 (`TU5JP4`, `Bosch ME7.4.5`) and `AL4` automatic transmission identifiers require explicit user confirmation; AL4-specific internal PIDs (oil temperature, hydraulic pressure, lockup) are **not** fabricated and remain clearly marked *"Not available through this adapter/profile"* until a verified PSA profile is installed.
3. **Read-Only Safety**
   - No ECU coding, key programming, immobilizer actions, adaptation resets, or actuator tests.
   - Mode `$04` emissions code clearing requires a parked-only warning, vehicle selection, and explicit confirmation checkbox.
4. **Demo Mode**
   - `DemoObdTransport` simulates an ELM327 v1.5 + generic J1979 ECU through the exact same parser, PID decoder, DTC decoder, polling scheduler, and Room logger used for physical hardware, with a persistent `DEMO MODE — SIMULATED ECU DATA` banner.

---

## Supported Adapter Transports

- **Bluetooth Classic (SPP):** RFCOMM `00001101-0000-1000-8000-00805F9B34FB` (`BluetoothClassicTransport`).
- **Bluetooth Low Energy (BLE GATT):** Multi-profile GATT discovery (`FFF0/FFF1/FFF2`, `FFE0/FFE1`, Nordic UART `6E400001-...`, ISSC `49535343-...`) (`BleGattTransport`).
- **Wi-Fi OBD (TCP/IP):** Configurable IP & TCP port, default `192.168.0.10:35000` (`WifiTcpTransport`).
- **USB Serial (OTG Host):** Native Android `UsbManager` host mode for CDC-ACM, FTDI, CP210x, and CH340 adapters (`UsbSerialTransport`).
- **Simulated ECU (Demo Mode):** Built-in offline simulator (`DemoObdTransport`).

---

## Permissions & Play Policy Compliance

- **Android 12+ (API 31+):** Requests `BLUETOOTH_SCAN` (`neverForLocation`) and `BLUETOOTH_CONNECT` at runtime with rationale.
- **Android 11 and below (API <= 30):** Requests `BLUETOOTH`, `BLUETOOTH_ADMIN`, and `ACCESS_FINE_LOCATION` (only for BT/BLE discovery on legacy OS versions, with `maxSdkVersion="30"`).
- **Wi-Fi:** `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE` (install-time).
- **USB Host:** Uses `UsbManager.requestPermission(...)` per attached USB device.
- **CSV / JSON Exports:** Uses Android Storage Access Framework (`ActivityResultContracts.CreateDocument`) and `FileProvider` share intents — no broad storage permissions requested.

---

## Building & Running Tests

Run local JVM unit tests, parser tests, and Robolectric tests:

```bash
gradle :app:testDebugUnitTest
```

Build the debug APK:

```bash
gradle :app:assembleDebug
```

---

## Adding a Verified Peugeot / AL4 Manufacturer Profile

1. Locate `ManufacturerProfileRegistry` in `app/src/main/java/com/example/core/model/DiagnosticModels.kt` (or extend it with a versioned JSON loader).
2. Only add local identifiers (`$21` / `$22` / KWP2000 `ReadDataByLocalIdentifier`) and scaling formulas verified against factory PSA / Peugeot documentation or logged bench captures for the exact ECU hardware/software version.
3. Keep `Generic OBD-II / SAE J1979` intact as the fallback profile.
4. Expose verified AL4 transmission parameters exclusively in `Al4TransmissionScreen` with protocol and adapter requirements clearly stated.

---

## Manual Hardware Test Checklist (ELM327 / STN)

1. Park safely with handbrake engaged and turn ignition ON.
2. Insert adapter into the Peugeot 206 OBD-II diagnostic port.
3. Open **Adapter & Connection**, grant requested permissions, and connect via BT Classic, BLE, Wi-Fi, or USB OTG.
4. Confirm Stage 1 (**Phone → Adapter**) succeeds and check **Comms Test** for `ATZ`, `ATAL`, `ATH1`, `ATSP0`, and latency.
5. Confirm Stage 2 (**Adapter → Vehicle ECU**) succeeds (`0100` + `ATDP`).
6. Open **Peugeot 206 Vehicle Profile** to confirm model year, engine, transmission, ECU family, and VIN (from Mode `$09`).
7. Verify live dashboard gauges, run a full diagnostic scan, test session logging, and export CSV/JSON.

---

## Environment Notes & Limitations

- Because this project was generated in a cloud Android build environment without a physical vehicle or Bluetooth/USB OBD-II dongle attached, live RFCOMM/BLE/USB hardware exchanges were verified at compile-time against Android SDK APIs while full end-to-end protocol, parser, polling, fault-clear, and export flows were verified via automated unit, parser, and Robolectric tests plus `DemoObdTransport`.
- Peugeot-specific PSA KWP2000/CAN local identifiers and AL4 transmission PIDs are intentionally omitted (not fabricated) pending verified factory documentation for the user's exact vehicle calibration.
