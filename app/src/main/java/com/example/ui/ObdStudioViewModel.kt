package com.example.ui

import android.annotation.SuppressLint
import android.app.Application
import android.app.PendingIntent
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.model.AdapterInfo
import com.example.core.model.AdapterType
import com.example.core.model.AlertEvent
import com.example.core.model.AlertRule
import com.example.core.model.ConnectionStage
import com.example.core.model.DataQualityState
import com.example.core.model.RawProtocolLogEntry
import com.example.core.model.TransportEndpoint
import com.example.core.model.VehicleProfile
import com.example.data.export.SessionExporter
import com.example.data.local.AppDatabase
import com.example.data.local.DiagnosticSessionEntity
import com.example.data.local.DiagnosticsRepository
import com.example.data.local.SessionSampleEntity
import com.example.data.preferences.AppSettingsState
import com.example.data.preferences.SettingsDataStore
import com.example.obd.dtc.DecodedDtc
import com.example.obd.dtc.DtcStatusCategory
import com.example.obd.pid.PidReading
import com.example.obd.pid.PidRegistry
import com.example.obd.polling.PollingScheduler
import com.example.obd.protocol.DiagnosticScanResult
import com.example.obd.protocol.ElmAdapterClient
import com.example.obd.protocol.ObdService
import com.example.obd.transport.BleGattTransport
import com.example.obd.transport.BluetoothClassicTransport
import com.example.obd.transport.DemoObdTransport
import com.example.obd.transport.UsbSerialTransport
import com.example.obd.transport.WifiTcpTransport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class RecordingState {
    IDLE, RECORDING, PAUSED
}

data class ActiveRecordingStats(
    val state: RecordingState = RecordingState.IDLE,
    val sessionId: Long? = null,
    val title: String = "",
    val startedAtMs: Long = 0L,
    val sampleCount: Int = 0,
    val interruptions: Int = 0
)

data class DiagnosticScanProgress(
    val isRunning: Boolean = false,
    val stepLabel: String = "",
    val progressFraction: Float = 0f,
    val errorMessage: String? = null
)

data class TelemetryPoint(
    val timestampMs: Long,
    val rawMetric: Double,
    val smoothedMetric: Double
)

class ObdStudioViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        const val ACTION_USB_PERMISSION = "com.aistudio.peugeot206obd.USB_PERMISSION"
    }

    private val appContext = application.applicationContext
    private val db = AppDatabase.getInstance(appContext)
    private val repository = DiagnosticsRepository(db)
    private val settingsStore = SettingsDataStore(appContext)

    val adapterClient = ElmAdapterClient()
    private val obdService = ObdService(adapterClient)
    private val pollingScheduler = PollingScheduler(adapterClient, obdService)

    val settings: StateFlow<AppSettingsState> = settingsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettingsState())

    val vehicleProfiles: StateFlow<List<VehicleProfile>> = repository.vehicleProfiles
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeVehicle: StateFlow<VehicleProfile?> = combine(vehicleProfiles, settings) { list, cfg ->
        list.firstOrNull { it.id == cfg.activeVehicleId } ?: list.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val savedAdapters: StateFlow<List<TransportEndpoint>> = repository.savedAdapters
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val sessions: StateFlow<List<DiagnosticSessionEntity>> = repository.sessions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val dtcNotes: StateFlow<Map<String, String>> = repository.dtcNotes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val alertRules: StateFlow<List<AlertRule>> = repository.alertRules
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val alertEvents: StateFlow<List<AlertEvent>> = repository.alertEvents
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val connectionStage: StateFlow<ConnectionStage> = adapterClient.connectionStage
    val adapterInfo: StateFlow<AdapterInfo?> = adapterClient.adapterInfo
    val protocolLogs: StateFlow<List<RawProtocolLogEntry>> = adapterClient.protocolLogs
    val readings: StateFlow<Map<Int, PidReading>> = pollingScheduler.readings
    val measuredHz: StateFlow<Double> = pollingScheduler.measuredHz
    val isPolling: StateFlow<Boolean> = pollingScheduler.isPolling

    private val _isDemoMode = MutableStateFlow(false)
    val isDemoMode: StateFlow<Boolean> = _isDemoMode.asStateFlow()

    private val _discoveredAdapters = MutableStateFlow<List<TransportEndpoint>>(emptyList())
    val discoveredAdapters: StateFlow<List<TransportEndpoint>> = _discoveredAdapters.asStateFlow()

    private val _isScanningAdapters = MutableStateFlow(false)
    val isScanningAdapters: StateFlow<Boolean> = _isScanningAdapters.asStateFlow()

    private val _connectionError = MutableStateFlow<String?>(null)
    val connectionError: StateFlow<String?> = _connectionError.asStateFlow()

    private val _supportedPids = MutableStateFlow<Set<Int>>(emptySet())
    val supportedPids: StateFlow<Set<Int>> = _supportedPids.asStateFlow()

    private val _scanProgress = MutableStateFlow(DiagnosticScanProgress())
    val scanProgress: StateFlow<DiagnosticScanProgress> = _scanProgress.asStateFlow()

    private val _lastScanResult = MutableStateFlow<DiagnosticScanResult?>(null)
    val lastScanResult: StateFlow<DiagnosticScanResult?> = _lastScanResult.asStateFlow()

    private val _recordingStats = MutableStateFlow(ActiveRecordingStats())
    val recordingStats: StateFlow<ActiveRecordingStats> = _recordingStats.asStateFlow()

    private val _liveHistory = MutableStateFlow<Map<Int, List<TelemetryPoint>>>(emptyMap())
    val liveHistory: StateFlow<Map<Int, List<TelemetryPoint>>> = _liveHistory.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _developerTerminalOutput = MutableStateFlow<List<String>>(emptyList())
    val developerTerminalOutput: StateFlow<List<String>> = _developerTerminalOutput.asStateFlow()

    private var lastEndpointAttempted: TransportEndpoint? = null
    private val lastAlertTriggeredAt = mutableMapOf<String, Long>()
    private var lastSampleRecordedAtMs: Long = 0L
    private var sampleIntervalAccumMs: Long = 0L

    private var bleCallback: ScanCallback? = null
    private var btClassicReceiverRegistered = false
    private var usbReceiverRegistered = false

    private val btDiscoveryReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == BluetoothDevice.ACTION_FOUND) {
                val device = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                }
                val rssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE)
                    .takeIf { it != Short.MIN_VALUE }?.toInt()
                if (device != null && device.type != BluetoothDevice.DEVICE_TYPE_LE) {
                    val endpoint = TransportEndpoint(
                        id = "bt_${device.address}",
                        name = device.name ?: "BT Classic (${device.address})",
                        address = device.address,
                        adapterType = AdapterType.BLUETOOTH_CLASSIC,
                        rssiDbm = rssi
                    )
                    mergeDiscoveredEndpoint(endpoint)
                }
            }
        }
    }

    private val usbPermissionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == ACTION_USB_PERMISSION) {
                val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                val device = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
                }
                if (granted && device != null) {
                    val endpoint = TransportEndpoint(
                        id = "usb_${device.deviceName}",
                        name = device.productName ?: "USB Serial Adapter",
                        address = device.deviceName,
                        adapterType = AdapterType.USB_SERIAL,
                        usbVendorId = device.vendorId,
                        usbProductId = device.productId
                    )
                    connectToEndpoint(endpoint)
                } else {
                    _connectionError.value = "USB Host permission denied by user."
                }
            }
        }
    }

    init {
        viewModelScope.launch {
            repository.ensureDefaultsSeeded()
            val cfg = settingsStore.settingsFlow.first()
            repository.applyRetentionPolicy(cfg.retentionDays)
            adapterClient.setLoggingEnabled(cfg.protocolLoggingEnabled)
        }
        viewModelScope.launch {
            settings.collect { cfg ->
                adapterClient.setLoggingEnabled(cfg.protocolLoggingEnabled)
                pollingScheduler.updateConfiguration(
                    profile = cfg.pollingProfile,
                    staleMs = cfg.staleTimeoutMs,
                    smoothing = cfg.smoothingEnabled,
                    alpha = cfg.smoothingAlpha
                )
                val selectedPidInts = cfg.polledPidHexes.mapNotNull { it.toIntOrNull(16) }.toSet()
                if (_supportedPids.value.isNotEmpty()) {
                    pollingScheduler.updateSupportedAndSelectedPids(
                        supported = _supportedPids.value,
                        selected = selectedPidInts,
                        isDemo = _isDemoMode.value
                    )
                }
            }
        }
    }

    fun clearStatusBanner() {
        _statusBanner.value = null
    }

    fun clearConnectionError() {
        _connectionError.value = null
    }

    fun refreshStaticAdapterLists() {
        val bonded = BluetoothClassicTransport.getBondedDevices(appContext)
        val usb = UsbSerialTransport.listAttachedUsbAdapters(appContext)
        val currentCfg = settings.value
        val wifiPreset = TransportEndpoint(
            id = "wifi_${currentCfg.wifiDefaultIp}_${currentCfg.wifiDefaultPort}",
            name = "Wi-Fi ELM327 (${currentCfg.wifiDefaultIp}:${currentCfg.wifiDefaultPort})",
            address = "${currentCfg.wifiDefaultIp}:${currentCfg.wifiDefaultPort}",
            adapterType = AdapterType.WIFI_TCP,
            hostIp = currentCfg.wifiDefaultIp,
            port = currentCfg.wifiDefaultPort
        )
        val merged = (bonded + usb + wifiPreset).distinctBy { it.id }
        _discoveredAdapters.value = merged
    }

    @SuppressLint("MissingPermission")
    fun startAdapterScan(scanClassic: Boolean, scanBle: Boolean) {
        stopAdapterScan()
        refreshStaticAdapterLists()
        val manager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val btAdapter: BluetoothAdapter? = manager?.adapter
        if (btAdapter == null || !btAdapter.isEnabled) {
            _connectionError.value = "Bluetooth is unavailable or turned off."
            return
        }

        _isScanningAdapters.value = true
        if (scanClassic) {
            runCatching {
                if (!btClassicReceiverRegistered) {
                    val filter = IntentFilter(BluetoothDevice.ACTION_FOUND)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        appContext.registerReceiver(btDiscoveryReceiver, filter, Context.RECEIVER_EXPORTED)
                    } else {
                        appContext.registerReceiver(btDiscoveryReceiver, filter)
                    }
                    btClassicReceiverRegistered = true
                }
                btAdapter.startDiscovery()
            }
        }
        if (scanBle) {
            runCatching {
                val scanner = btAdapter.bluetoothLeScanner ?: return@runCatching
                val callback = object : ScanCallback() {
                    override fun onScanResult(callbackType: Int, result: ScanResult) {
                        val dev = result.device ?: return
                        val name = dev.name ?: result.scanRecord?.deviceName ?: return
                        mergeDiscoveredEndpoint(
                            TransportEndpoint(
                                id = "ble_${dev.address}",
                                name = name,
                                address = dev.address,
                                adapterType = AdapterType.BLUETOOTH_LE,
                                rssiDbm = result.rssi
                            )
                        )
                    }
                }
                bleCallback = callback
                val scanSettings = ScanSettings.Builder()
                    .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                    .build()
                scanner.startScan(null, scanSettings, callback)
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun stopAdapterScan() {
        _isScanningAdapters.value = false
        val manager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val btAdapter = manager?.adapter
        runCatching { btAdapter?.cancelDiscovery() }
        bleCallback?.let { cb ->
            runCatching { btAdapter?.bluetoothLeScanner?.stopScan(cb) }
        }
        bleCallback = null
        if (btClassicReceiverRegistered) {
            runCatching { appContext.unregisterReceiver(btDiscoveryReceiver) }
            btClassicReceiverRegistered = false
        }
    }

    private fun mergeDiscoveredEndpoint(endpoint: TransportEndpoint) {
        val current = _discoveredAdapters.value.toMutableList()
        val idx = current.indexOfFirst { it.id == endpoint.id }
        if (idx >= 0) current[idx] = endpoint else current.add(0, endpoint)
        _discoveredAdapters.value = current
    }

    fun startDemoMode() {
        val demoEndpoint = TransportEndpoint(
            id = "demo_elm327_peugeot206",
            name = "Demo ECU Simulator (ELM327 v1.5)",
            address = "SIMULATED://206-DEMO",
            adapterType = AdapterType.DEMO_SIMULATOR
        )
        connectToEndpoint(demoEndpoint)
    }

    fun connectWifi(ip: String, port: Int) {
        viewModelScope.launch {
            settingsStore.update { it.copy(wifiDefaultIp = ip, wifiDefaultPort = port) }
            val endpoint = TransportEndpoint(
                id = "wifi_${ip}_$port",
                name = "Wi-Fi ELM327 ($ip:$port)",
                address = "$ip:$port",
                adapterType = AdapterType.WIFI_TCP,
                hostIp = ip,
                port = port
            )
            connectToEndpoint(endpoint)
        }
    }

    fun connectUsbOrRequestPermission(endpoint: TransportEndpoint) {
        val usbManager = appContext.getSystemService(Context.USB_SERVICE) as? UsbManager
        val device = UsbSerialTransport.findUsbDevice(appContext, endpoint.address)
        if (usbManager == null || device == null) {
            _connectionError.value = "USB adapter is no longer attached."
            return
        }
        if (usbManager.hasPermission(device)) {
            connectToEndpoint(endpoint)
        } else {
            if (!usbReceiverRegistered) {
                val filter = IntentFilter(ACTION_USB_PERMISSION)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    appContext.registerReceiver(usbPermissionReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
                } else {
                    appContext.registerReceiver(usbPermissionReceiver, filter)
                }
                usbReceiverRegistered = true
            }
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_MUTABLE
            } else {
                0
            }
            val pi = PendingIntent.getBroadcast(appContext, 0, Intent(ACTION_USB_PERMISSION), flags)
            usbManager.requestPermission(device, pi)
        }
    }

    fun connectToEndpoint(endpoint: TransportEndpoint) {
        stopAdapterScan()
        lastEndpointAttempted = endpoint
        _connectionError.value = null

        viewModelScope.launch {
            pollingScheduler.stop()
            _supportedPids.value = emptySet()
            _liveHistory.value = emptyMap()

            val isDemo = endpoint.adapterType == AdapterType.DEMO_SIMULATOR
            _isDemoMode.value = isDemo

            val transport = when (endpoint.adapterType) {
                AdapterType.BLUETOOTH_CLASSIC -> BluetoothClassicTransport(appContext, endpoint)
                AdapterType.BLUETOOTH_LE -> BleGattTransport(appContext, endpoint)
                AdapterType.WIFI_TCP -> WifiTcpTransport(endpoint)
                AdapterType.USB_SERIAL -> UsbSerialTransport(appContext, endpoint)
                AdapterType.DEMO_SIMULATOR -> DemoObdTransport(endpoint)
            }

            val preferredProto = activeVehicle.value?.preferredProtocolCode ?: "0"
            val initResult = adapterClient.connectAndInitialize(transport, preferredProto)
            if (initResult.isFailure) {
                _connectionError.value = initResult.exceptionOrNull()?.message ?: "Adapter initialization failed"
                return@launch
            }

            if (!isDemo) {
                repository.saveAdapter(endpoint)
            }

            // Important: Adapter connected does NOT mean vehicle ECU connected. Probe vehicle explicitly!
            val probeResult = adapterClient.probeVehicleConnection()
            if (probeResult.isFailure) {
                _connectionError.value =
                    "Adapter connected, but vehicle ECU did not respond (${probeResult.exceptionOrNull()?.message}). Verify ignition is ON and OBD plug is seated."
                return@launch
            }

            // Step 1 after vehicle response: Discover supported PIDs before polling!
            val pidRes = obdService.discoverSupportedMode01Pids(isDemo)
            if (pidRes.isFailure) {
                _connectionError.value = pidRes.exceptionOrNull()?.message ?: "Supported PID discovery failed"
                return@launch
            }

            val discovered = pidRes.getOrThrow()
            _supportedPids.value = discovered
            val cfg = settings.value
            val selectedInts = cfg.polledPidHexes.mapNotNull { it.toIntOrNull(16) }.toSet()
            pollingScheduler.updateSupportedAndSelectedPids(discovered, selectedInts, isDemo)
            startPollingLoop()
            _statusBanner.value = if (isDemo) {
                "Demo Mode active — simulating Peugeot 206 generic J1979 ECU."
            } else {
                "Connected to vehicle ECU via ${endpoint.effectiveName}."
            }
        }
    }

    fun retryVehicleProbeAndStartPolling() {
        viewModelScope.launch {
            _connectionError.value = null
            val probe = adapterClient.probeVehicleConnection()
            if (probe.isFailure) {
                _connectionError.value = probe.exceptionOrNull()?.message ?: "ECU probe failed"
                return@launch
            }
            val pidRes = obdService.discoverSupportedMode01Pids(_isDemoMode.value)
            if (pidRes.isSuccess) {
                val discovered = pidRes.getOrThrow()
                _supportedPids.value = discovered
                val selectedInts = settings.value.polledPidHexes.mapNotNull { it.toIntOrNull(16) }.toSet()
                pollingScheduler.updateSupportedAndSelectedPids(discovered, selectedInts, _isDemoMode.value)
                startPollingLoop()
            }
        }
    }

    fun reconnectLastAdapter() {
        val last = lastEndpointAttempted ?: return
        connectToEndpoint(last)
    }

    fun runAdapterCompatibilityTest() {
        viewModelScope.launch {
            val wasPolling = pollingScheduler.isPolling.value
            pollingScheduler.stop()
            val res = adapterClient.runCompatibilityCheck()
            if (res.isFailure) {
                _connectionError.value = res.exceptionOrNull()?.message ?: "Compatibility check failed"
            } else {
                _statusBanner.value = "Adapter compatibility check finished."
                if (wasPolling && connectionStage.value == ConnectionStage.ADAPTER_READY_NO_VEHICLE) {
                    retryVehicleProbeAndStartPolling()
                }
            }
        }
    }

    private fun startPollingLoop() {
        pollingScheduler.start(
            scope = viewModelScope,
            onNewValidReading = { reading ->
                val now = reading.updatedAtMs
                val value = reading.metricValue ?: return@start
                val smoothed = reading.smoothedMetricValue ?: value

                // Append to live chart history (max 180 points per PID)
                val hist = _liveHistory.value.toMutableMap()
                val list = (hist[reading.pid].orEmpty() + TelemetryPoint(now, value, smoothed)).takeLast(180)
                hist[reading.pid] = list
                _liveHistory.value = hist

                // Evaluate user-configured alerts strictly on SUPPORTED_VALID readings
                evaluateAlertsForReading(reading)

                // Record raw + decoded sample if recording is active
                if (_recordingStats.value.state == RecordingState.RECORDING) {
                    persistSample(reading)
                }
            },
            onConnectionInterrupted = {
                if (_recordingStats.value.state == RecordingState.RECORDING) {
                    val cur = _recordingStats.value
                    _recordingStats.value = cur.copy(interruptions = cur.interruptions + 1)
                }
            }
        )
    }

    private suspend fun evaluateAlertsForReading(reading: PidReading) {
        if (settings.value.alertsMuted) return
        if (reading.qualityState != DataQualityState.SUPPORTED_VALID) return
        val valMetric = reading.metricValue ?: return
        val pidHex = "%02X".format(reading.pid)
        val rule = alertRules.value.firstOrNull { it.pidHex == pidHex && it.enabled } ?: return

        val crossed = if (rule.isUpperBound) {
            valMetric >= rule.thresholdMetric
        } else {
            valMetric <= rule.thresholdMetric
        }
        if (crossed) {
            val now = System.currentTimeMillis()
            val lastFired = lastAlertTriggeredAt[pidHex] ?: 0L
            if (now - lastFired >= 15_000L) {
                lastAlertTriggeredAt[pidHex] = now
                repository.logAlertEvent(
                    AlertEvent(
                        timestampMs = now,
                        pidHex = pidHex,
                        pidName = rule.pidName,
                        readingMetric = valMetric,
                        thresholdMetric = rule.thresholdMetric,
                        unitLabel = rule.unitMetric
                    )
                )
            }
        }
    }

    fun disconnectAdapter() {
        viewModelScope.launch {
            if (_recordingStats.value.state != RecordingState.IDLE) {
                stopRecordingSession()
            }
            pollingScheduler.stop()
            pollingScheduler.resetReadings()
            adapterClient.disconnect()
            _isDemoMode.value = false
            _supportedPids.value = emptySet()
            _liveHistory.value = emptyMap()
        }
    }

    fun runFullDiagnosticScan() {
        if (!connectionStage.value.isVehicleReady) {
            _scanProgress.value = DiagnosticScanProgress(
                isRunning = false,
                errorMessage = "Connect to a vehicle ECU (or enable Demo Mode) before running a diagnostic scan."
            )
            return
        }

        viewModelScope.launch {
            val wasPolling = isPolling.value
            pollingScheduler.stop()

            try {
                _scanProgress.value = DiagnosticScanProgress(true, "Discovering supported Mode $01 PIDs...", 0.14f)
                val supRes = obdService.discoverSupportedMode01Pids(_isDemoMode.value)
                val supported = supRes.getOrElse { _supportedPids.value }
                _supportedPids.value = supported

                _scanProgress.value = DiagnosticScanProgress(true, "Reading MIL & readiness monitors ($01 $01)...", 0.28f)
                val readiness = obdService.readReadiness().getOrNull()

                _scanProgress.value = DiagnosticScanProgress(true, "Reading stored DTCs (Mode $03)...", 0.42f)
                val stored = obdService.readDtcs(DtcStatusCategory.STORED).getOrDefault(emptyList())

                _scanProgress.value = DiagnosticScanProgress(true, "Reading pending DTCs (Mode $07)...", 0.56f)
                val pending = obdService.readDtcs(DtcStatusCategory.PENDING).getOrDefault(emptyList())

                _scanProgress.value = DiagnosticScanProgress(true, "Checking permanent DTCs (Mode $0A)...", 0.68f)
                val permResult = obdService.readDtcs(DtcStatusCategory.PERMANENT)
                val permanentSupported = permResult.isSuccess
                val permanent = permResult.getOrDefault(emptyList())

                _scanProgress.value = DiagnosticScanProgress(true, "Reading VIN & vehicle info (Mode $09)...", 0.80f)
                val vin = obdService.readVin().getOrNull()

                _scanProgress.value = DiagnosticScanProgress(true, "Checking onboard monitors (Mode $06)...", 0.90f)
                val mode06Res = obdService.readMode06Monitors()
                val mode06Supported = mode06Res.isSuccess
                val mode06List = mode06Res.getOrDefault(emptyList())

                _scanProgress.value = DiagnosticScanProgress(true, "Reading freeze frame #00 (Mode $02)...", 0.96f)
                val (ffDtc, ffReadings) = obdService.readFreezeFrame(0, _isDemoMode.value)

                _lastScanResult.value = DiagnosticScanResult(
                    timestampMs = System.currentTimeMillis(),
                    supportedMode01Pids = supported,
                    readiness = readiness,
                    storedDtcs = stored,
                    pendingDtcs = pending,
                    permanentDtcs = permanent,
                    permanentDtcSupported = permanentSupported,
                    vin = vin,
                    mode06Results = mode06List,
                    mode06Supported = mode06Supported,
                    freezeFrameTriggerDtc = ffDtc,
                    freezeFrameReadings = ffReadings
                )
                _scanProgress.value = DiagnosticScanProgress(false, "Diagnostic scan complete", 1f)
            } catch (e: Exception) {
                _scanProgress.value = DiagnosticScanProgress(false, errorMessage = e.message ?: "Scan error")
            } finally {
                if (wasPolling && connectionStage.value.isVehicleReady) {
                    val selectedInts = settings.value.polledPidHexes.mapNotNull { it.toIntOrNull(16) }.toSet()
                    pollingScheduler.updateSupportedAndSelectedPids(_supportedPids.value, selectedInts, _isDemoMode.value)
                    startPollingLoop()
                }
            }
        }
    }

    fun clearEmissionCodesConfirmed(confirmedVehicleId: String) {
        viewModelScope.launch {
            val activeVeh = activeVehicle.value
            if (activeVeh == null || activeVeh.id != confirmedVehicleId) {
                _statusBanner.value = "Clear aborted: selected vehicle profile mismatch."
                return@launch
            }
            val wasPolling = isPolling.value
            pollingScheduler.stop()

            val res = obdService.clearEmissionDtcsConfirmed("USER_CONFIRMED_MODE_04")
            if (res.isSuccess) {
                _statusBanner.value = "Mode $04 clear acknowledged by ECU. Readiness monitors have been reset."
                runFullDiagnosticScan()
            } else {
                _statusBanner.value = "Mode $04 clear failed: ${res.exceptionOrNull()?.message}"
                if (wasPolling && connectionStage.value.isVehicleReady) {
                    startPollingLoop()
                }
            }
        }
    }

    // Session Logging Controls
    fun startRecordingSession() {
        if (!connectionStage.value.isVehicleReady) {
            _statusBanner.value = "Connect to vehicle ECU (or Demo Mode) before starting a recording."
            return
        }
        viewModelScope.launch {
            val vehicle = activeVehicle.value
            val adapter = adapterInfo.value
            val now = System.currentTimeMillis()
            val dtcs = _lastScanResult.value?.let {
                "Stored: ${it.storedDtcs.joinToString { d -> d.code }.ifEmpty { "None" }} | Pending: ${it.pendingDtcs.joinToString { d -> d.code }.ifEmpty { "None" }}"
            } ?: "Not scanned yet"

            val title = buildString {
                append(vehicle?.displayName ?: "Peugeot 206")
                if (_isDemoMode.value) append(" [DEMO]")
            }
            val entity = DiagnosticSessionEntity(
                title = title,
                startedAtMs = now,
                endedAtMs = null,
                vehicleId = vehicle?.id ?: "unknown",
                vehicleSummary = "${vehicle?.make ?: "Peugeot"} ${vehicle?.model ?: "206"} | Engine: ${vehicle?.engineCode ?: "?"} (${if (vehicle?.engineConfirmed == true) "Confirmed" else "Unconfirmed"}) | ECU: ${vehicle?.ecuFamily ?: "?"}",
                adapterName = adapter?.endpoint?.effectiveName ?: "Unknown Adapter",
                adapterType = adapter?.endpoint?.adapterType?.displayName ?: "Unknown",
                protocolUsed = adapter?.detectedProtocol ?: "Unknown",
                isDemoSession = _isDemoMode.value,
                selectedPidsCsv = settings.value.polledPidHexes.joinToString(","),
                dtcSummary = dtcs
            )
            val newId = repository.startSession(entity)
            lastSampleRecordedAtMs = 0L
            sampleIntervalAccumMs = 0L
            _recordingStats.value = ActiveRecordingStats(
                state = RecordingState.RECORDING,
                sessionId = newId,
                title = title,
                startedAtMs = now,
                sampleCount = 0,
                interruptions = 0
            )
        }
    }

    fun pauseRecordingSession() {
        if (_recordingStats.value.state == RecordingState.RECORDING) {
            _recordingStats.value = _recordingStats.value.copy(state = RecordingState.PAUSED)
        }
    }

    fun resumeRecordingSession() {
        if (_recordingStats.value.state == RecordingState.PAUSED) {
            lastSampleRecordedAtMs = 0L
            _recordingStats.value = _recordingStats.value.copy(state = RecordingState.RECORDING)
        }
    }

    fun stopRecordingSession() {
        val stats = _recordingStats.value
        val sid = stats.sessionId ?: return
        viewModelScope.launch {
            val avgInt = if (stats.sampleCount > 1) sampleIntervalAccumMs / (stats.sampleCount - 1) else 0L
            val dtcs = _lastScanResult.value?.let {
                "Stored: ${it.storedDtcs.joinToString { d -> d.code }.ifEmpty { "None" }} | Pending: ${it.pendingDtcs.joinToString { d -> d.code }.ifEmpty { "None" }}"
            } ?: "Not scanned"
            repository.finishOrUpdateSession(
                sessionId = sid,
                endedAtMs = System.currentTimeMillis(),
                sampleCount = stats.sampleCount,
                avgIntervalMs = avgInt,
                interruptions = stats.interruptions,
                dtcSummary = dtcs
            )
            _recordingStats.value = ActiveRecordingStats()
            _statusBanner.value = "Session saved (${stats.sampleCount} raw samples)."
        }
    }

    private suspend fun persistSample(reading: PidReading) {
        val stats = _recordingStats.value
        val sid = stats.sessionId ?: return
        val def = PidRegistry.findByPid(reading.pid) ?: return
        val now = reading.updatedAtMs
        if (lastSampleRecordedAtMs > 0L) {
            sampleIntervalAccumMs += (now - lastSampleRecordedAtMs).coerceAtLeast(0L)
        }
        lastSampleRecordedAtMs = now

        repository.recordSample(
            SessionSampleEntity(
                sessionId = sid,
                timestampMs = now,
                pidHex = def.pidHex,
                pidName = def.name,
                rawHex = reading.rawHex,
                rawMetricValue = reading.metricValue,
                unitMetric = def.unitMetric,
                qualityState = reading.qualityState.name,
                provenance = reading.provenance.name,
                sourceEcu = reading.sourceEcu ?: "Unknown"
            )
        )
        val newCount = stats.sampleCount + 1
        _recordingStats.value = stats.copy(sampleCount = newCount)
        if (newCount % 20 == 0) {
            val avgInt = if (newCount > 1) sampleIntervalAccumMs / (newCount - 1) else 0L
            repository.finishOrUpdateSession(
                sessionId = sid,
                endedAtMs = null,
                sampleCount = newCount,
                avgIntervalMs = avgInt,
                interruptions = stats.interruptions,
                dtcSummary = "Recording in progress"
            )
        }
    }

    suspend fun buildSessionExportContent(sessionId: Long, asCsv: Boolean): Pair<String, String>? {
        val session = repository.getSessionById(sessionId) ?: return null
        val samples = repository.getSamplesForSession(sessionId)
        val appTitle = settings.value.projectName
        val safeBase = "206_obd_session_${session.id}"
        return if (asCsv) {
            "$safeBase.csv" to SessionExporter.toCsv(appTitle, session, samples)
        } else {
            "$safeBase.json" to SessionExporter.toJson(appTitle, session, samples)
        }
    }

    fun observeSessionSamples(sessionId: Long) = repository.observeSamplesForSession(sessionId)

    fun deleteSession(sessionId: Long) {
        viewModelScope.launch { repository.deleteSession(sessionId) }
    }

    // Vehicle Profile & Adapter Management
    fun saveVehicleProfile(profile: VehicleProfile) {
        viewModelScope.launch {
            repository.saveVehicleProfile(profile)
            settingsStore.update { it.copy(activeVehicleId = profile.id) }
            _statusBanner.value = "Vehicle profile saved."
        }
    }

    fun selectActiveVehicle(id: String) {
        viewModelScope.launch {
            settingsStore.update { it.copy(activeVehicleId = id) }
        }
    }

    fun renameSavedAdapter(endpoint: TransportEndpoint, newAlias: String) {
        viewModelScope.launch {
            repository.saveAdapter(endpoint.copy(customAlias = newAlias.trim().ifBlank { null }))
        }
    }

    fun deleteSavedAdapter(id: String) {
        viewModelScope.launch { repository.deleteAdapter(id) }
    }

    fun saveDtcNote(code: String, note: String) {
        viewModelScope.launch { repository.saveDtcNote(code, note) }
    }

    fun saveAlertRule(rule: AlertRule) {
        viewModelScope.launch { repository.saveAlertRule(rule) }
    }

    fun acknowledgeAlert(id: Long) {
        viewModelScope.launch { repository.acknowledgeAlert(id) }
    }

    fun clearAlertHistory() {
        viewModelScope.launch { repository.clearAlertHistory() }
    }

    fun updateSettings(transform: (AppSettingsState) -> AppSettingsState) {
        viewModelScope.launch { settingsStore.update(transform) }
    }

    fun togglePidPolling(pidHex: String) {
        viewModelScope.launch {
            settingsStore.update { s ->
                val next = s.polledPidHexes.toMutableSet()
                if (next.contains(pidHex)) next.remove(pidHex) else next.add(pidHex)
                s.copy(polledPidHexes = next)
            }
        }
    }

    fun toggleDashboardPid(pidHex: String) {
        viewModelScope.launch {
            settingsStore.update { s ->
                val next = s.dashboardPidHexes.toMutableList()
                if (next.contains(pidHex)) next.remove(pidHex) else next.add(pidHex)
                s.copy(dashboardPidHexes = next)
            }
        }
    }

    fun sendDeveloperCommand(cmd: String) {
        viewModelScope.launch {
            val res = adapterClient.sendDeveloperSafeCommand(cmd)
            val line = res.fold(
                onSuccess = { "> $cmd\n$it" },
                onFailure = { "> $cmd\nERROR: ${it.message}" }
            )
            _developerTerminalOutput.value = (_developerTerminalOutput.value + line).takeLast(40)
        }
    }

    fun clearProtocolLogs() {
        adapterClient.clearLogs()
    }

    fun applyRetentionNow(days: Int) {
        viewModelScope.launch {
            settingsStore.update { it.copy(retentionDays = days) }
            repository.applyRetentionPolicy(days)
            _statusBanner.value = "Retention policy applied ($days days)."
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopAdapterScan()
        if (usbReceiverRegistered) {
            runCatching { appContext.unregisterReceiver(usbPermissionReceiver) }
            usbReceiverRegistered = false
        }
        pollingScheduler.stop()
    }
}
