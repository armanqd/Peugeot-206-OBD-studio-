package com.example.ui.navigation

import kotlinx.serialization.Serializable

@Serializable object OnboardingRoute
@Serializable object DashboardRoute
@Serializable object SensorsRoute
@Serializable data class SensorDetailRoute(val pidHex: String)
@Serializable object AdapterConnectRoute
@Serializable object VehicleProfileRoute
@Serializable object Al4TransmissionRoute
@Serializable object DiagnosticsRoute
@Serializable object DtcListRoute
@Serializable data class DtcDetailRoute(val code: String, val statusName: String)
@Serializable object FreezeFrameRoute
@Serializable object ReadinessRoute
@Serializable object SessionsRoute
@Serializable data class SessionDetailRoute(val sessionId: Long)
@Serializable object SettingsRoute
