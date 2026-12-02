package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

val ObdShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun ObdStudioTheme(
    accentPreset: AccentPreset = AccentPreset.ELECTRIC_CYAN,
    content: @Composable () -> Unit
) {
    val colorScheme = darkColorScheme(
        primary = accentPreset.primary,
        onPrimary = accentPreset.onPrimary,
        primaryContainer = accentPreset.primaryContainer,
        onPrimaryContainer = accentPreset.onPrimaryContainer,
        secondary = accentPreset.secondary,
        onSecondary = CockpitVoid,
        secondaryContainer = CockpitSurfaceHigh,
        onSecondaryContainer = TextPrimary,
        tertiary = StatusStale,
        onTertiary = CockpitVoid,
        background = CockpitVoid,
        onBackground = TextPrimary,
        surface = CockpitSurface,
        onSurface = TextPrimary,
        surfaceVariant = CockpitSurfaceHigh,
        onSurfaceVariant = TextSecondary,
        surfaceContainerLowest = CockpitVoid,
        surfaceContainerLow = CockpitSurface,
        surfaceContainer = CockpitSurfaceHigh,
        surfaceContainerHigh = CockpitSurfaceHighest,
        outline = CockpitBorder,
        outlineVariant = CockpitBorder.copy(alpha = 0.6f),
        error = StatusFault,
        onError = CockpitVoid,
        errorContainer = StatusFaultBg,
        onErrorContainer = StatusFault
    )

    MaterialTheme(
        colorScheme = colorScheme,
        typography = ObdTypography,
        shapes = ObdShapes,
        content = content
    )
}
