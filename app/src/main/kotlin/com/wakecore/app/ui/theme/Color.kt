package com.wakecore.app.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Shared theme tokens. Use `oled*` for OLED_DARK and `light*` for MINIMAL_LIGHT.
 *
 * | Role | OLED_DARK | MINIMAL_LIGHT |
 * | --- | --- | --- |
 * | background / surface | oledBackground / oledSurface | lightBackground / lightSurface |
 * | surface low / container / high | oledSurfaceLow / oledSurfaceContainer / oledSurfaceHigh | lightSurfaceLow / lightSurfaceContainer / lightSurfaceHigh |
 * | on-surface / variant | oledOnSurface / oledOnSurfaceVariant | lightOnSurface / lightOnSurfaceVariant |
 * | outline | oledOutline | lightOutline |
 * | primary / on-primary | oledPrimary / oledOnPrimary | lightPrimary / lightOnPrimary |
 * | error / tertiary | oledError / oledTertiary | lightError / lightTertiary |
 */
object WakeCorePalette {
    val oledBackground = Color(0xFF000000)
    val oledSurface = Color(0xFF000000)
    val oledSurfaceLow = Color(0xFF0A0A0C)
    val oledSurfaceContainer = Color(0xFF111114)
    val oledSurfaceHigh = Color(0xFF1A1A1F)
    val oledOnSurface = Color(0xFFF5F5F7)
    val oledOnSurfaceVariant = Color(0xFF8E8E93)
    val oledOutline = Color(0xFF242429)
    val oledPrimary = Color(0xFFFFFFFF)
    val oledOnPrimary = Color(0xFF000000)
    val oledError = Color(0xFFFF3B30)
    val oledTertiary = Color(0xFF30D158)

    val lightBackground = Color(0xFFFBFBFD)
    val lightSurface = Color(0xFFFBFBFD)
    val lightSurfaceLow = Color(0xFFFFFFFF)
    val lightSurfaceContainer = Color(0xFFF2F2F7)
    val lightSurfaceHigh = Color(0xFFE8E8ED)
    val lightOnSurface = Color(0xFF0B0B0D)
    val lightOnSurfaceVariant = Color(0xFF6E6E73)
    val lightOutline = Color(0xFFDCDCE2)
    val lightPrimary = Color(0xFF0B0B0D)
    val lightOnPrimary = Color(0xFFFFFFFF)
    val lightError = Color(0xFFFF3B30)
    val lightTertiary = Color(0xFF28CD41)
}
