package com.example.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.model.PollingRateProfile
import com.example.core.model.UnitSystem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "obd_studio_settings")

data class AppSettingsState(
    val projectName: String = "206 OBD Studio",
    val onboardingCompleted: Boolean = false,
    val activeVehicleId: String = "peugeot_206_default",
    val accentColorKey: String = "cyan",
    val unitSystem: UnitSystem = UnitSystem.METRIC,
    val pollingProfile: PollingRateProfile = PollingRateProfile.BALANCED,
    val staleTimeoutMs: Long = 3500L,
    val smoothingEnabled: Boolean = true,
    val smoothingAlpha: Double = 0.35,
    val compactDashboard: Boolean = false,
    val useGaugeCards: Boolean = true,
    val dashboardPidHexes: List<String> = listOf("0C", "0D", "05", "11", "0B", "04", "0F", "06", "42"),
    val polledPidHexes: Set<String> = setOf("0C", "0D", "05", "11", "0B", "04", "0F", "06", "07", "0E", "10", "14", "42"),
    val alertsMuted: Boolean = false,
    val retentionDays: Int = 90,
    val protocolLoggingEnabled: Boolean = true,
    val developerModeEnabled: Boolean = false,
    val developerWarningAccepted: Boolean = false,
    val wifiDefaultIp: String = "192.168.0.10",
    val wifiDefaultPort: Int = 35000
)

class SettingsDataStore(private val context: Context) {

    private object Keys {
        val PROJECT_NAME = stringPreferencesKey("project_name")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val ACTIVE_VEHICLE_ID = stringPreferencesKey("active_vehicle_id")
        val ACCENT_COLOR = stringPreferencesKey("accent_color")
        val UNIT_SYSTEM = stringPreferencesKey("unit_system")
        val POLLING_PROFILE = stringPreferencesKey("polling_profile")
        val STALE_TIMEOUT_MS = longPreferencesKey("stale_timeout_ms")
        val SMOOTHING_ENABLED = booleanPreferencesKey("smoothing_enabled")
        val SMOOTHING_ALPHA = doublePreferencesKey("smoothing_alpha")
        val COMPACT_DASHBOARD = booleanPreferencesKey("compact_dashboard")
        val USE_GAUGE_CARDS = booleanPreferencesKey("use_gauge_cards")
        val DASHBOARD_PIDS = stringPreferencesKey("dashboard_pids")
        val POLLED_PIDS = stringPreferencesKey("polled_pids")
        val ALERTS_MUTED = booleanPreferencesKey("alerts_muted")
        val RETENTION_DAYS = intPreferencesKey("retention_days")
        val PROTOCOL_LOGGING = booleanPreferencesKey("protocol_logging")
        val DEVELOPER_MODE = booleanPreferencesKey("developer_mode")
        val DEVELOPER_WARNING_ACCEPTED = booleanPreferencesKey("developer_warning_accepted")
        val WIFI_IP = stringPreferencesKey("wifi_ip")
        val WIFI_PORT = intPreferencesKey("wifi_port")
    }

    val settingsFlow: Flow<AppSettingsState> = context.dataStore.data.map { prefs ->
        val default = AppSettingsState()
        AppSettingsState(
            projectName = prefs[Keys.PROJECT_NAME]?.takeIf { it.isNotBlank() } ?: default.projectName,
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: default.onboardingCompleted,
            activeVehicleId = prefs[Keys.ACTIVE_VEHICLE_ID] ?: default.activeVehicleId,
            accentColorKey = prefs[Keys.ACCENT_COLOR] ?: default.accentColorKey,
            unitSystem = prefs[Keys.UNIT_SYSTEM]?.let { runCatching { UnitSystem.valueOf(it) }.getOrNull() } ?: default.unitSystem,
            pollingProfile = prefs[Keys.POLLING_PROFILE]?.let { runCatching { PollingRateProfile.valueOf(it) }.getOrNull() } ?: default.pollingProfile,
            staleTimeoutMs = prefs[Keys.STALE_TIMEOUT_MS] ?: default.staleTimeoutMs,
            smoothingEnabled = prefs[Keys.SMOOTHING_ENABLED] ?: default.smoothingEnabled,
            smoothingAlpha = prefs[Keys.SMOOTHING_ALPHA] ?: default.smoothingAlpha,
            compactDashboard = prefs[Keys.COMPACT_DASHBOARD] ?: default.compactDashboard,
            useGaugeCards = prefs[Keys.USE_GAUGE_CARDS] ?: default.useGaugeCards,
            dashboardPidHexes = prefs[Keys.DASHBOARD_PIDS]?.split(",")?.filter { it.isNotBlank() } ?: default.dashboardPidHexes,
            polledPidHexes = prefs[Keys.POLLED_PIDS]?.split(",")?.filter { it.isNotBlank() }?.toSet() ?: default.polledPidHexes,
            alertsMuted = prefs[Keys.ALERTS_MUTED] ?: default.alertsMuted,
            retentionDays = prefs[Keys.RETENTION_DAYS] ?: default.retentionDays,
            protocolLoggingEnabled = prefs[Keys.PROTOCOL_LOGGING] ?: default.protocolLoggingEnabled,
            developerModeEnabled = prefs[Keys.DEVELOPER_MODE] ?: default.developerModeEnabled,
            developerWarningAccepted = prefs[Keys.DEVELOPER_WARNING_ACCEPTED] ?: default.developerWarningAccepted,
            wifiDefaultIp = prefs[Keys.WIFI_IP] ?: default.wifiDefaultIp,
            wifiDefaultPort = prefs[Keys.WIFI_PORT] ?: default.wifiDefaultPort
        )
    }

    suspend fun update(transform: (AppSettingsState) -> AppSettingsState) {
        context.dataStore.edit { prefs ->
            val current = AppSettingsState(
                projectName = prefs[Keys.PROJECT_NAME] ?: "206 OBD Studio",
                onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
                activeVehicleId = prefs[Keys.ACTIVE_VEHICLE_ID] ?: "peugeot_206_default",
                accentColorKey = prefs[Keys.ACCENT_COLOR] ?: "cyan",
                unitSystem = prefs[Keys.UNIT_SYSTEM]?.let { runCatching { UnitSystem.valueOf(it) }.getOrNull() } ?: UnitSystem.METRIC,
                pollingProfile = prefs[Keys.POLLING_PROFILE]?.let { runCatching { PollingRateProfile.valueOf(it) }.getOrNull() } ?: PollingRateProfile.BALANCED,
                staleTimeoutMs = prefs[Keys.STALE_TIMEOUT_MS] ?: 3500L,
                smoothingEnabled = prefs[Keys.SMOOTHING_ENABLED] ?: true,
                smoothingAlpha = prefs[Keys.SMOOTHING_ALPHA] ?: 0.35,
                compactDashboard = prefs[Keys.COMPACT_DASHBOARD] ?: false,
                useGaugeCards = prefs[Keys.USE_GAUGE_CARDS] ?: true,
                dashboardPidHexes = prefs[Keys.DASHBOARD_PIDS]?.split(",")?.filter { it.isNotBlank() } ?: AppSettingsState().dashboardPidHexes,
                polledPidHexes = prefs[Keys.POLLED_PIDS]?.split(",")?.filter { it.isNotBlank() }?.toSet() ?: AppSettingsState().polledPidHexes,
                alertsMuted = prefs[Keys.ALERTS_MUTED] ?: false,
                retentionDays = prefs[Keys.RETENTION_DAYS] ?: 90,
                protocolLoggingEnabled = prefs[Keys.PROTOCOL_LOGGING] ?: true,
                developerModeEnabled = prefs[Keys.DEVELOPER_MODE] ?: false,
                developerWarningAccepted = prefs[Keys.DEVELOPER_WARNING_ACCEPTED] ?: false,
                wifiDefaultIp = prefs[Keys.WIFI_IP] ?: "192.168.0.10",
                wifiDefaultPort = prefs[Keys.WIFI_PORT] ?: 35000
            )
            val next = transform(current)
            prefs[Keys.PROJECT_NAME] = next.projectName
            prefs[Keys.ONBOARDING_COMPLETED] = next.onboardingCompleted
            prefs[Keys.ACTIVE_VEHICLE_ID] = next.activeVehicleId
            prefs[Keys.ACCENT_COLOR] = next.accentColorKey
            prefs[Keys.UNIT_SYSTEM] = next.unitSystem.name
            prefs[Keys.POLLING_PROFILE] = next.pollingProfile.name
            prefs[Keys.STALE_TIMEOUT_MS] = next.staleTimeoutMs
            prefs[Keys.SMOOTHING_ENABLED] = next.smoothingEnabled
            prefs[Keys.SMOOTHING_ALPHA] = next.smoothingAlpha
            prefs[Keys.COMPACT_DASHBOARD] = next.compactDashboard
            prefs[Keys.USE_GAUGE_CARDS] = next.useGaugeCards
            prefs[Keys.DASHBOARD_PIDS] = next.dashboardPidHexes.joinToString(",")
            prefs[Keys.POLLED_PIDS] = next.polledPidHexes.joinToString(",")
            prefs[Keys.ALERTS_MUTED] = next.alertsMuted
            prefs[Keys.RETENTION_DAYS] = next.retentionDays
            prefs[Keys.PROTOCOL_LOGGING] = next.protocolLoggingEnabled
            prefs[Keys.DEVELOPER_MODE] = next.developerModeEnabled
            prefs[Keys.DEVELOPER_WARNING_ACCEPTED] = next.developerWarningAccepted
            prefs[Keys.WIFI_IP] = next.wifiDefaultIp
            prefs[Keys.WIFI_PORT] = next.wifiDefaultPort
        }
    }
}
