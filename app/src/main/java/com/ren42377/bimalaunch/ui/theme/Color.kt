package com.ren42377.bimalaunch.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableFloatStateOf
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

fun fastLerpColor(start: Color, stop: Color, fraction: Float): Color {
    if (fraction <= 0f) return start
    if (fraction >= 1f) return stop
    return Color(
        red = start.red + (stop.red - start.red) * fraction,
        green = start.green + (stop.green - start.green) * fraction,
        blue = start.blue + (stop.blue - start.blue) * fraction,
        alpha = start.alpha + (stop.alpha - start.alpha) * fraction
    )
}

fun lerpBimaColors(start: BimaColors, stop: BimaColors, fraction: Float): BimaColors {
    if (fraction <= 0.001f) return start
    if (fraction >= 0.999f) return stop
    return BimaColors(
        background = fastLerpColor(start.background, stop.background, fraction),
        backgroundBlob = fastLerpColor(start.backgroundBlob, stop.backgroundBlob, fraction),
        primary = fastLerpColor(start.primary, stop.primary, fraction),
        onPrimary = fastLerpColor(start.onPrimary, stop.onPrimary, fraction),
        surfaceCard = fastLerpColor(start.surfaceCard, stop.surfaceCard, fraction),
        surfaceElevated = fastLerpColor(start.surfaceElevated, stop.surfaceElevated, fraction),
        surfaceDisabled = fastLerpColor(start.surfaceDisabled, stop.surfaceDisabled, fraction),
        textPrimary = fastLerpColor(start.textPrimary, stop.textPrimary, fraction),
        textSecondary = fastLerpColor(start.textSecondary, stop.textSecondary, fraction),
        textDisabled = fastLerpColor(start.textDisabled, stop.textDisabled, fraction),
        borderPrimary = fastLerpColor(start.borderPrimary, stop.borderPrimary, fraction),
        borderSubtle = fastLerpColor(start.borderSubtle, stop.borderSubtle, fraction),
        error = fastLerpColor(start.error, stop.error, fraction)
    )
}

val LocalBimaColors = compositionLocalOf { LightBimaColors }

val LocalBimaThemeFraction = compositionLocalOf<State<Float>> { mutableFloatStateOf(0f) }
