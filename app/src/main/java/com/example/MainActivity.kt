package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.ui.ObdStudioViewModel
import com.example.ui.navigation.AdapterConnectRoute
import com.example.ui.navigation.Al4TransmissionRoute
import com.example.ui.navigation.DashboardRoute
import com.example.ui.navigation.DiagnosticsRoute
import com.example.ui.navigation.DtcDetailRoute
import com.example.ui.navigation.DtcListRoute
import com.example.ui.navigation.FreezeFrameRoute
import com.example.ui.navigation.OnboardingRoute
import com.example.ui.navigation.ReadinessRoute
import com.example.ui.navigation.SensorDetailRoute
import com.example.ui.navigation.SensorsRoute
import com.example.ui.navigation.SessionDetailRoute
import com.example.ui.navigation.SessionsRoute
import com.example.ui.navigation.SettingsRoute
import com.example.ui.navigation.VehicleProfileRoute
import com.example.ui.screens.AdapterConnectScreen
import com.example.ui.screens.Al4TransmissionScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.DiagnosticsSummaryScreen
import com.example.ui.screens.DtcDetailScreen
import com.example.ui.screens.DtcListScreen
import com.example.ui.screens.FreezeFrameScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.ReadinessScreen
import com.example.ui.screens.SensorDetailScreen
import com.example.ui.screens.SensorsScreen
import com.example.ui.screens.SessionDetailScreen
import com.example.ui.screens.SessionsListScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.VehicleProfileScreen
import com.example.ui.theme.AccentPreset
import com.example.ui.theme.ObdStudioTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ObdStudioRoot()
        }
    }
}

private data class TopLevelTab(
    val route: Any,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

@Composable
fun ObdStudioRoot(viewModel: ObdStudioViewModel = viewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val vehicles by viewModel.vehicleProfiles.collectAsStateWithLifecycle()
    val activeVehicle by viewModel.activeVehicle.collectAsStateWithLifecycle()
    val savedAdapters by viewModel.savedAdapters.collectAsStateWithLifecycle()
    val discoveredAdapters by viewModel.discoveredAdapters.collectAsStateWithLifecycle()
    val isScanningAdapters by viewModel.isScanningAdapters.collectAsStateWithLifecycle()
    val connectionStage by viewModel.connectionStage.collectAsStateWithLifecycle()
    val adapterInfo by viewModel.adapterInfo.collectAsStateWithLifecycle()
    val protocolLogs by viewModel.protocolLogs.collectAsStateWithLifecycle()
    val connectionError by viewModel.connectionError.collectAsStateWithLifecycle()
    val isDemoMode by viewModel.isDemoMode.collectAsStateWithLifecycle()
    val readings by viewModel.readings.collectAsStateWithLifecycle()
    val supportedPids by viewModel.supportedPids.collectAsStateWithLifecycle()
    val measuredHz by viewModel.measuredHz.collectAsStateWithLifecycle()
    val scanProgress by viewModel.scanProgress.collectAsStateWithLifecycle()
    val lastScanResult by viewModel.lastScanResult.collectAsStateWithLifecycle()
    val recordingStats by viewModel.recordingStats.collectAsStateWithLifecycle()
    val sessions by viewModel.sessions.collectAsStateWithLifecycle()
    val liveHistory by viewModel.liveHistory.collectAsStateWithLifecycle()
    val dtcNotes by viewModel.dtcNotes.collectAsStateWithLifecycle()
    val alertRules by viewModel.alertRules.collectAsStateWithLifecycle()
    val alertEvents by viewModel.alertEvents.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
    val developerTerminalOutput by viewModel.developerTerminalOutput.collectAsStateWithLifecycle()

    val accent = AccentPreset.fromKey(settings.accentColorKey)
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = backStackEntry?.destination
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(statusBanner) {
        val msg = statusBanner
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusBanner()
        }
    }

    val topLevelTabs = remember {
        listOf(
            TopLevelTab(DashboardRoute, "Cockpit", Icons.Filled.Speed, Icons.Outlined.Speed),
            TopLevelTab(SensorsRoute, "Sensors", Icons.Filled.Sensors, Icons.Outlined.Sensors),
            TopLevelTab(DiagnosticsRoute, "Diag", Icons.Filled.Build, Icons.Outlined.Build),
            TopLevelTab(SessionsRoute, "Logs", Icons.Filled.History, Icons.Outlined.History),
            TopLevelTab(SettingsRoute, "Settings", Icons.Filled.Settings, Icons.Outlined.Settings)
        )
    }

    val showChromeNavigation = currentDest?.let { dest ->
        topLevelTabs.any { dest.hasRoute(it.route::class) }
    } ?: false

    val startDestination: Any = if (settings.onboardingCompleted) DashboardRoute else OnboardingRoute

    ObdStudioTheme(accentPreset = accent) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp

            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) },
                contentWindowInsets = WindowInsets.safeDrawing,
                bottomBar = {
                    if (showChromeNavigation && !useRail) {
                        NavigationBar(
                            windowInsets = WindowInsets.navigationBars
                        ) {
                            topLevelTabs.forEach { tab ->
                                val selected = currentDest?.hasRoute(tab.route::class) == true
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = {
                                        navController.navigate(tab.route) {
                                            popUpTo(navController.graph.findStartDestination().id) {
                                                saveState = true
                                            }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label
                                        )
                                    },
                                    label = { Text(tab.label) }
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (showChromeNavigation && useRail) {
                        NavigationRail(
                            modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                        ) {
                            topLevelTabs.forEach { tab ->
                                val selected = currentDest?.hasRoute(tab.route::class) == true
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = {
                                        navController.navigate(tab.route) {
                                            popUpTo(navController.graph.findStartDestination().id) {
                                                saveState = true
                                            }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label
                                        )
                                    },
                                    label = { Text(tab.label) }
                                )
                            }
                        }
                    }

                    NavHost(
                        navController = navController,
                        startDestination = startDestination,
                        modifier = Modifier.weight(1f).fillMaxSize()
                    ) {
                        composable<OnboardingRoute> {
                            OnboardingScreen(
                                projectName = settings.projectName,
                                onContinueToAdapterSetup = {
                                    viewModel.updateSettings { it.copy(onboardingCompleted = true) }
                                    navController.navigate(DashboardRoute) {
                                        popUpTo<OnboardingRoute> { inclusive = true }
                                    }
                                    navController.navigate(AdapterConnectRoute)
                                },
                                onStartDemoMode = {
                                    viewModel.updateSettings { it.copy(onboardingCompleted = true) }
                                    viewModel.startDemoMode()
                                    navController.navigate(DashboardRoute) {
                                        popUpTo<OnboardingRoute> { inclusive = true }
                                    }
                                }
                            )
                        }

                        composable<DashboardRoute> {
                            DashboardScreen(
                                settings = settings,
                                activeVehicle = activeVehicle,
                                connectionStage = connectionStage,
                                isDemoMode = isDemoMode,
                                readings = readings,
                                supportedPids = supportedPids,
                                measuredHz = measuredHz,
                                recordingStats = recordingStats,
                                unacknowledgedAlerts = alertEvents.filter { !it.acknowledged },
                                onAcknowledgeAlert = viewModel::acknowledgeAlert,
                                onOpenAdapterConnect = { navController.navigate(AdapterConnectRoute) },
                                onOpenVehicleProfile = { navController.navigate(VehicleProfileRoute) },
                                onOpenDiagnostics = { navController.navigate(DiagnosticsRoute) },
                                onOpenSessions = { navController.navigate(SessionsRoute) },
                                onOpenSensorDetail = { pidHex -> navController.navigate(SensorDetailRoute(pidHex)) },
                                onStartDemoMode = viewModel::startDemoMode,
                                onStartRecording = viewModel::startRecordingSession,
                                onPauseRecording = viewModel::pauseRecordingSession,
                                onResumeRecording = viewModel::resumeRecordingSession,
                                onStopRecording = viewModel::stopRecordingSession,
                                onToggleCompactMode = {
                                    viewModel.updateSettings { it.copy(compactDashboard = !it.compactDashboard) }
                                },
                                onToggleGaugeStyle = {
                                    viewModel.updateSettings { it.copy(useGaugeCards = !it.useGaugeCards) }
                                },
                                onToggleDashboardPid = viewModel::toggleDashboardPid
                            )
                        }

                        composable<SensorsRoute> {
                            SensorsScreen(
                                settings = settings,
                                isDemoMode = isDemoMode,
                                supportedPids = supportedPids,
                                readings = readings,
                                onTogglePollPid = viewModel::togglePidPolling,
                                onOpenSensorDetail = { pidHex -> navController.navigate(SensorDetailRoute(pidHex)) }
                            )
                        }

                        composable<SensorDetailRoute> { entry ->
                            val route = entry.toRoute<SensorDetailRoute>()
                            val pidInt = route.pidHex.toIntOrNull(16) ?: 0x0C
                            SensorDetailScreen(
                                pidHex = route.pidHex,
                                settings = settings,
                                isDemoMode = isDemoMode,
                                reading = readings[pidInt],
                                historyPoints = liveHistory[pidInt].orEmpty(),
                                onTogglePollPid = viewModel::togglePidPolling,
                                onOpenAlertSettings = { navController.navigate(SettingsRoute) },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable<AdapterConnectRoute> {
                            AdapterConnectScreen(
                                connectionStage = connectionStage,
                                adapterInfo = adapterInfo,
                                isDemoMode = isDemoMode,
                                isScanning = isScanningAdapters,
                                discoveredAdapters = discoveredAdapters,
                                savedAdapters = savedAdapters,
                                protocolLogs = protocolLogs,
                                connectionError = connectionError,
                                defaultWifiIp = settings.wifiDefaultIp,
                                defaultWifiPort = settings.wifiDefaultPort,
                                onRefreshLists = viewModel::refreshStaticAdapterLists,
                                onStartScan = viewModel::startAdapterScan,
                                onStopScan = viewModel::stopAdapterScan,
                                onConnectEndpoint = viewModel::connectToEndpoint,
                                onConnectUsb = viewModel::connectUsbOrRequestPermission,
                                onConnectWifi = viewModel::connectWifi,
                                onStartDemoMode = viewModel::startDemoMode,
                                onRetryVehicleProbe = viewModel::retryVehicleProbeAndStartPolling,
                                onRunCompatibilityTest = viewModel::runAdapterCompatibilityTest,
                                onDisconnect = viewModel::disconnectAdapter,
                                onRenameAdapter = viewModel::renameSavedAdapter,
                                onDeleteSavedAdapter = viewModel::deleteSavedAdapter,
                                onClearLogs = viewModel::clearProtocolLogs,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable<VehicleProfileRoute> {
                            VehicleProfileScreen(
                                activeVehicle = activeVehicle,
                                scannedVin = lastScanResult?.vin,
                                onSaveVehicle = viewModel::saveVehicleProfile,
                                onOpenAl4Page = { navController.navigate(Al4TransmissionRoute) },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable<Al4TransmissionRoute> {
                            Al4TransmissionScreen(
                                activeVehicle = activeVehicle,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable<DiagnosticsRoute> {
                            DiagnosticsSummaryScreen(
                                connectionStage = connectionStage,
                                isDemoMode = isDemoMode,
                                scanProgress = scanProgress,
                                scanResult = lastScanResult,
                                onRunScan = viewModel::runFullDiagnosticScan,
                                onOpenDtcList = { navController.navigate(DtcListRoute) },
                                onOpenReadiness = { navController.navigate(ReadinessRoute) },
                                onOpenFreezeFrame = { navController.navigate(FreezeFrameRoute) },
                                onOpenAl4Page = { navController.navigate(Al4TransmissionRoute) }
                            )
                        }

                        composable<DtcListRoute> {
                            DtcListScreen(
                                connectionStage = connectionStage,
                                isDemoMode = isDemoMode,
                                scanResult = lastScanResult,
                                vehicles = vehicles,
                                activeVehicle = activeVehicle,
                                onOpenDtcDetail = { dtc ->
                                    navController.navigate(DtcDetailRoute(dtc.code, dtc.status.name))
                                },
                                onClearCodesConfirmed = viewModel::clearEmissionCodesConfirmed,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable<DtcDetailRoute> { entry ->
                            val route = entry.toRoute<DtcDetailRoute>()
                            DtcDetailScreen(
                                code = route.code,
                                statusName = route.statusName,
                                scanResult = lastScanResult,
                                dtcNotes = dtcNotes,
                                settings = settings,
                                onSaveNote = viewModel::saveDtcNote,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable<FreezeFrameRoute> {
                            FreezeFrameScreen(
                                scanResult = lastScanResult,
                                settings = settings,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable<ReadinessRoute> {
                            ReadinessScreen(
                                scanResult = lastScanResult,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable<SessionsRoute> {
                            SessionsListScreen(
                                sessions = sessions,
                                connectionStage = connectionStage,
                                recordingStats = recordingStats,
                                onStartRecording = viewModel::startRecordingSession,
                                onPauseRecording = viewModel::pauseRecordingSession,
                                onResumeRecording = viewModel::resumeRecordingSession,
                                onStopRecording = viewModel::stopRecordingSession,
                                onOpenSessionDetail = { id -> navController.navigate(SessionDetailRoute(id)) },
                                onDeleteSession = viewModel::deleteSession
                            )
                        }

                        composable<SessionDetailRoute> { entry ->
                            val route = entry.toRoute<SessionDetailRoute>()
                            val session = sessions.firstOrNull { it.id == route.sessionId }
                            val samples by viewModel.observeSessionSamples(route.sessionId)
                                .collectAsStateWithLifecycle(initialValue = emptyList())
                            SessionDetailScreen(
                                session = session,
                                samples = samples,
                                settings = settings,
                                buildExport = viewModel::buildSessionExportContent,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable<SettingsRoute> {
                            SettingsScreen(
                                settings = settings,
                                alertRules = alertRules,
                                alertEvents = alertEvents,
                                developerTerminalOutput = developerTerminalOutput,
                                onUpdateSettings = viewModel::updateSettings,
                                onSaveAlertRule = viewModel::saveAlertRule,
                                onClearAlertHistory = viewModel::clearAlertHistory,
                                onApplyRetentionNow = viewModel::applyRetentionNow,
                                onSendDeveloperCommand = viewModel::sendDeveloperCommand
                            )
                        }
                    }
                }
            }
        }
    }
}
