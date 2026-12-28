package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val VoltLinkDarkColors = darkColorScheme(
    primary = VoltCyan,
    onPrimary = Color(0xFF00211C),
    primaryContainer = VoltCyanContainerDark,
    onPrimaryContainer = Color(0xFF7FF5E2),
    secondary = VoltAmber,
    onSecondary = Color(0xFF281900),
    secondaryContainer = VoltAmberContainerDark,
    onSecondaryContainer = Color(0xFFFFD88B),
    tertiary = VoltCyan,
    error = VoltCoral,
    onError = Color(0xFF2E0406),
    errorContainer = VoltCoralContainerDark,
    onErrorContainer = Color(0xFFFFB3B4),
    background = ObsidianBg,
    onBackground = ObsidianText,
    surface = ObsidianSurface,
    onSurface = ObsidianText,
    surfaceVariant = ObsidianSurfaceHigh,
    onSurfaceVariant = ObsidianMuted,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceHigh,
    surfaceContainerHigh = ObsidianSurfaceHighest,
    surfaceContainerHighest = Color(0xFF2B394D),
    outline = ObsidianBorder,
    outlineVariant = Color(0xFF1B2635),
)

private val VoltLinkLightColors = lightColorScheme(
    primary = VoltCyanDark,
    onPrimary = Color.White,
    primaryContainer = VoltCyanContainerLight,
    onPrimaryContainer = Color(0xFF002923),
    secondary = VoltAmberDark,
    onSecondary = Color.White,
    secondaryContainer = VoltAmberContainerLight,
    onSecondaryContainer = Color(0xFF311B00),
    tertiary = VoltCyanDark,
    error = VoltCoralDark,
    onError = Color.White,
    errorContainer = VoltCoralContainerLight,
    onErrorContainer = Color(0xFF410002),
    background = PorcelainBg,
    onBackground = PorcelainText,
    surface = PorcelainSurface,
    onSurface = PorcelainText,
    surfaceVariant = PorcelainSurfaceHigh,
    onSurfaceVariant = PorcelainMuted,
    surfaceContainerLowest = PorcelainSurface,
    surfaceContainerLow = Color(0xFFF8FAFC),
    surfaceContainer = PorcelainSurfaceHigh,
    surfaceContainerHigh = PorcelainSurfaceHighest,
    surfaceContainerHighest = Color(0xFFD5DDE7),
    outline = PorcelainBorder,
    outlineVariant = Color(0xFFE7EDF3),
)

private val VoltLinkShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun VoltLinkTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) VoltLinkDarkColors else VoltLinkLightColors

    MaterialTheme(
        colorScheme = colorScheme,
        typography = VoltLinkTypography,
        shapes = VoltLinkShapes,
        content = content,
    )
}

@Composable
fun batteryStatusColor(level: Int, threshold: Int): Color {
    val isDark = MaterialTheme.colorScheme.background == ObsidianBg
    return when {
        level < 0 -> MaterialTheme.colorScheme.onSurfaceVariant
        level < threshold -> if (isDark) VoltCoral else VoltCoralDark
        level < threshold + 15 -> if (isDark) VoltAmber else VoltAmberDark
        else -> if (isDark) VoltCyan else VoltCyanDark
    }
}
