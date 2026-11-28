package com.ren42377.bimalaunch.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Semantic color palette derived from anthropic-DESIGN.md for light and dark surfaces.
 */
@Immutable
data class BimaColors(
    val background: Color,
    val backgroundBlob: Color,
    val primary: Color,
    val onPrimary: Color,
    val surfaceCard: Color,
    val surfaceElevated: Color,
    val surfaceDisabled: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textDisabled: Color,
    val borderPrimary: Color,
    val borderSubtle: Color,
    val error: Color
)

val LightBimaColors = BimaColors(
    background = Color(0xFFFAF9F5),
    backgroundBlob = Color(0xFFF2F0EA),
    primary = Color(0xFF141413),
    onPrimary = Color(0xFFFFFFFF),
    surfaceCard = Color(0xFFF2F0EA),
    surfaceElevated = Color(0xFFFFFFFF),
    surfaceDisabled = Color(0xFFE6E4DD),
    textPrimary = Color(0xFF141413),
    textSecondary = Color(0xFF141413).copy(alpha = 0.65f),
    textDisabled = Color(0xFF141413).copy(alpha = 0.40f),
    borderPrimary = Color(0xFF141413),
    borderSubtle = Color(0xFF141413).copy(alpha = 0.12f),
    error = Color(0xFFB33A2B)
)

val DarkBimaColors = BimaColors(
    background = Color(0xFF141413),
    backgroundBlob = Color(0xFF1D1D1B),
    primary = Color(0xFFFAF9F5),
    onPrimary = Color(0xFF141413),
    surfaceCard = Color(0xFF1F1F1D),
    surfaceElevated = Color(0xFF242422),
    surfaceDisabled = Color(0xFF282825),
    textPrimary = Color(0xFFFAF9F5),
    textSecondary = Color(0xFFFAF9F5).copy(alpha = 0.68f),
    textDisabled = Color(0xFFFAF9F5).copy(alpha = 0.38f),
    borderPrimary = Color(0xFFFAF9F5),
    borderSubtle = Color(0xFFFAF9F5).copy(alpha = 0.14f),
    error = Color(0xFFE57368)
)

val LocalBimaColors = staticCompositionLocalOf { LightBimaColors }
