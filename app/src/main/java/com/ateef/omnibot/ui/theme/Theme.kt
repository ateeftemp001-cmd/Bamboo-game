package com.ateef.omnibot.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val OmniBotDarkColorScheme = darkColorScheme(
    primary = CyanNeon,
    onPrimary = ObsidianBg,
    primaryContainer = CyanMuted,
    onPrimaryContainer = CyanNeon,
    secondary = GoldBeacon,
    onSecondary = ObsidianBg,
    secondaryContainer = GoldMuted,
    onSecondaryContainer = GoldBeacon,
    tertiary = EmeraldActive,
    onTertiary = ObsidianBg,
    tertiaryContainer = EmeraldMuted,
    onTertiaryContainer = EmeraldActive,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = ObsidianSurface,
    onSurface = TextPrimary,
    surfaceVariant = ObsidianSurfaceElevated,
    onSurfaceVariant = TextSecondary,
    outline = ObsidianBorder,
    error = CoralAlert,
    onError = ObsidianBg,
    errorContainer = CoralMuted,
    onErrorContainer = CoralAlert,
)

@Composable
fun OmniBotTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = OmniBotDarkColorScheme,
        typography = OmniBotTypography,
        content = content,
    )
}
