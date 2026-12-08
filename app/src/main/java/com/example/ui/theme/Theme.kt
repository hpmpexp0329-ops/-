package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val TacticalDarkColorScheme = darkColorScheme(
    primary = CyberCyan,
    onPrimary = Color(0xFF002026),
    primaryContainer = CyberCyanContainer,
    onPrimaryContainer = Color(0xFFB3F7FF),
    secondary = TacticalLime,
    onSecondary = Color(0xFF042412),
    secondaryContainer = TacticalLimeContainer,
    onSecondaryContainer = Color(0xFFB7F7CC),
    tertiary = AmberAlert,
    onTertiary = Color(0xFF2B1B00),
    tertiaryContainer = AmberAlertContainer,
    onTertiaryContainer = Color(0xFFFFDF9E),
    error = ThreatCoral,
    onError = Color(0xFF3E0010),
    errorContainer = ThreatCoralContainer,
    onErrorContainer = Color(0xFFFFD9DF),
    background = ObsidianBg,
    onBackground = TextPrimaryDark,
    surface = SlateSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = SlateSurfaceHigh,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = SlateSurface,
    surfaceContainer = SlateSurfaceHigh,
    surfaceContainerHigh = SlateSurfaceBright,
    outline = OutlineTactical
)

private val TacticalLightColorScheme = lightColorScheme(
    primary = DeepCyan,
    onPrimary = Color.White,
    primaryContainer = DeepCyanContainer,
    onPrimaryContainer = Color(0xFF001F25),
    secondary = DeepEmerald,
    onSecondary = Color.White,
    tertiary = AmberAlert,
    onTertiary = Color(0xFF2B1B00),
    error = DeepCrimson,
    onError = Color.White,
    background = DaylightBg,
    onBackground = Color(0xFF0F172A),
    surface = DaylightSurface,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = DaylightSurfaceHigh,
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFFCBD5E1)
)

@Composable
fun ApexPilotTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) TacticalDarkColorScheme else TacticalLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        content = content
    )
}
