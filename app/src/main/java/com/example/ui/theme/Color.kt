package com.example.ui.theme

import androidx.compose.ui.graphics.Color

val CockpitVoid = Color(0xFF0A0D12)
val CockpitSurface = Color(0xFF121720)
val CockpitSurfaceHigh = Color(0xFF1A212E)
val CockpitSurfaceHighest = Color(0xFF232C3C)
val CockpitBorder = Color(0xFF2D384A)

val TextPrimary = Color(0xFFF1F5F9)
val TextSecondary = Color(0xFF94A3B8)
val TextMuted = Color(0xFF64748B)

// Semantic diagnostic statuses (non-flashing, high contrast)
val StatusValid = Color(0xFF2EE59D)
val StatusStale = Color(0xFFFFB020)
val StatusFault = Color(0xFFFF5C5C)
val StatusUnsupported = Color(0xFF64748B)
val StatusDemo = Color(0xFFA78BFA)
val StatusWarningBg = Color(0xFF2B2010)
val StatusFaultBg = Color(0xFF2E1418)
val StatusDemoBg = Color(0xFF1F1836)
val StatusValidBg = Color(0xFF0E2920)

enum class AccentPreset(
    val key: String,
    val label: String,
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val secondary: Color
) {
    ELECTRIC_CYAN(
        key = "cyan",
        label = "Electric Cyan",
        primary = Color(0xFF00D1FF),
        onPrimary = Color(0xFF002029),
        primaryContainer = Color(0xFF0A3646),
        onPrimaryContainer = Color(0xFF9BEFFF),
        secondary = Color(0xFF38BDF8)
    ),
    RALLY_AMBER(
        key = "amber",
        label = "206 Rally Amber",
        primary = Color(0xFFFFB020),
        onPrimary = Color(0xFF2A1800),
        primaryContainer = Color(0xFF422800),
        onPrimaryContainer = Color(0xFFFFDDA3),
        secondary = Color(0xFFF59E0B)
    ),
    EMERALD_TELEMETRY(
        key = "emerald",
        label = "Emerald Telemetry",
        primary = Color(0xFF2EE59D),
        onPrimary = Color(0xFF002918),
        primaryContainer = Color(0xFF0B3B28),
        onPrimaryContainer = Color(0xFFA6F7D5),
        secondary = Color(0xFF34D399)
    ),
    TRACK_CRIMSON(
        key = "crimson",
        label = "Sport Crimson",
        primary = Color(0xFFFF4D6A),
        onPrimary = Color(0xFF2F000B),
        primaryContainer = Color(0xFF4A101E),
        onPrimaryContainer = Color(0xFFFFB3BE),
        secondary = Color(0xFFFB7185)
    );

    companion object {
        fun fromKey(key: String?): AccentPreset =
            entries.firstOrNull { it.key == key } ?: ELECTRIC_CYAN
    }
}
