package com.wakecore.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import com.wakecore.app.domain.model.ThemeMode

private val OledColors = darkColorScheme(
    primary = WakeCorePalette.oledPrimary, onPrimary = WakeCorePalette.oledOnPrimary,
    secondary = WakeCorePalette.oledOnSurface, onSecondary = WakeCorePalette.oledOnPrimary,
    secondaryContainer = WakeCorePalette.oledSurfaceLow, onSecondaryContainer = WakeCorePalette.oledOnSurface,
    background = WakeCorePalette.oledBackground, onBackground = WakeCorePalette.oledOnSurface,
    surface = WakeCorePalette.oledSurface, onSurface = WakeCorePalette.oledOnSurface,
    surfaceContainerLow = WakeCorePalette.oledSurfaceLow,
    surfaceContainer = WakeCorePalette.oledSurfaceContainer,
    surfaceContainerHigh = WakeCorePalette.oledSurfaceHigh,
    surfaceContainerHighest = WakeCorePalette.oledSurfaceHigh,
    surfaceVariant = WakeCorePalette.oledSurfaceContainer, onSurfaceVariant = WakeCorePalette.oledOnSurfaceVariant,
    primaryContainer = WakeCorePalette.oledSurfaceHigh, onPrimaryContainer = WakeCorePalette.oledOnSurface,
    outline = WakeCorePalette.oledOutline, outlineVariant = WakeCorePalette.oledOutline,
    error = WakeCorePalette.oledError, tertiary = WakeCorePalette.oledTertiary,
)
private val MinimalLightColors = lightColorScheme(
    primary = WakeCorePalette.lightPrimary, onPrimary = WakeCorePalette.lightOnPrimary,
    secondary = WakeCorePalette.lightOnSurface, onSecondary = WakeCorePalette.lightOnPrimary,
    secondaryContainer = WakeCorePalette.lightSurfaceLow, onSecondaryContainer = WakeCorePalette.lightOnSurface,
    background = WakeCorePalette.lightBackground, onBackground = WakeCorePalette.lightOnSurface,
    surface = WakeCorePalette.lightSurface, onSurface = WakeCorePalette.lightOnSurface,
    surfaceContainerLow = WakeCorePalette.lightSurfaceLow,
    surfaceContainer = WakeCorePalette.lightSurfaceContainer,
    surfaceContainerHigh = WakeCorePalette.lightSurfaceHigh,
    surfaceContainerHighest = WakeCorePalette.lightSurfaceHigh,
    surfaceVariant = WakeCorePalette.lightSurfaceContainer, onSurfaceVariant = WakeCorePalette.lightOnSurfaceVariant,
    primaryContainer = WakeCorePalette.lightSurfaceHigh, onPrimaryContainer = WakeCorePalette.lightOnSurface,
    outline = WakeCorePalette.lightOutline, outlineVariant = WakeCorePalette.lightOutline,
    error = WakeCorePalette.lightError, tertiary = WakeCorePalette.lightTertiary,
)

/** Use OLED_DARK for a true #000000 canvas, MINIMAL_LIGHT for the light palette, or SYSTEM. */
@Composable
fun WakeCoreTheme(mode: ThemeMode = ThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.OLED_DARK -> true
        ThemeMode.MINIMAL_LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    MaterialTheme(colorScheme = if (dark) OledColors else MinimalLightColors, typography = Typography, content = content)
}
