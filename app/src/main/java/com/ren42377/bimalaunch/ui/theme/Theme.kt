package com.ren42377.bimalaunch.ui.theme

import android.app.Activity
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val LightMaterialScheme = lightColorScheme(
    primary = LightBimaColors.primary,
    onPrimary = LightBimaColors.onPrimary,
    background = LightBimaColors.background,
    onBackground = LightBimaColors.textPrimary,
    surface = LightBimaColors.surfaceElevated,
    onSurface = LightBimaColors.textPrimary,
    surfaceVariant = LightBimaColors.surfaceCard,
    onSurfaceVariant = LightBimaColors.textSecondary,
    outline = LightBimaColors.borderPrimary,
    outlineVariant = LightBimaColors.borderSubtle,
    error = LightBimaColors.error
)

private val DarkMaterialScheme = darkColorScheme(
    primary = DarkBimaColors.primary,
    onPrimary = DarkBimaColors.onPrimary,
    background = DarkBimaColors.background,
    onBackground = DarkBimaColors.textPrimary,
    surface = DarkBimaColors.surfaceElevated,
    onSurface = DarkBimaColors.textPrimary,
    surfaceVariant = DarkBimaColors.surfaceCard,
    onSurfaceVariant = DarkBimaColors.textSecondary,
    outline = DarkBimaColors.borderPrimary,
    outlineVariant = DarkBimaColors.borderSubtle,
    error = DarkBimaColors.error
)

val LocalBimaTextAlpha = compositionLocalOf<State<Float>> { mutableFloatStateOf(1f) }

/**
 * Modulates draw-phase opacity during language switches so localized text fades cleanly
 * without rebuilding layouts or disrupting icons, switches, and scroll positions.
 */
@Composable
fun Modifier.languageFade(): Modifier {
    val textAlpha = LocalBimaTextAlpha.current
    return graphicsLayer { alpha = textAlpha.value }
}

@Composable
fun BimaLaunchTheme(
    darkTheme: Boolean = false,
    updateSystemBars: Boolean = true,
    textAlphaState: State<Float>? = null,
    content: @Composable () -> Unit
) {
    val resolvedTextAlpha = textAlphaState ?: remember { mutableFloatStateOf(1f) }
    // Drives theme transitions with a single scalar animation and static Material colorScheme
    // to avoid per-frame full-subtree invalidation from MaterialTheme's static CompositionLocal.
    val themeFractionState = animateFloatAsState(
        targetValue = if (darkTheme) 1f else 0f,
        animationSpec = tween(durationMillis = 260, easing = BimaMotion.EaseOutSnappy),
        label = "themeTransition"
    )
    val animatedColors = lerpBimaColors(
        start = LightBimaColors,
        stop = DarkBimaColors,
        fraction = themeFractionState.value
    )
    val materialScheme = if (darkTheme) DarkMaterialScheme else LightMaterialScheme

    val view = LocalView.current
    if (updateSystemBars && !view.isInEditMode) {
        LaunchedEffect(darkTheme, view) {
            val window = (view.context as? Activity)?.window ?: return@LaunchedEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !darkTheme
            insetsController.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    CompositionLocalProvider(
        LocalBimaColors provides animatedColors,
        LocalBimaThemeFraction provides themeFractionState,
        LocalBimaTextAlpha provides resolvedTextAlpha
    ) {
        MaterialTheme(
            colorScheme = materialScheme,
            typography = BimaTypography
        ) {
            CompositionLocalProvider(
                LocalContentColor provides animatedColors.textPrimary,
                content = content
            )
        }
    }
}

object BimaTheme {
    val colors: BimaColors
        @Composable
        get() = LocalBimaColors.current
}
