package com.ren42377.bimalaunch.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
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

@Composable
fun BimaLaunchTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val bimaColors = if (darkTheme) DarkBimaColors else LightBimaColors
    val materialScheme = if (darkTheme) DarkMaterialScheme else LightMaterialScheme

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !darkTheme
            insetsController.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    CompositionLocalProvider(LocalBimaColors provides bimaColors) {
        MaterialTheme(
            colorScheme = materialScheme,
            typography = BimaTypography,
            content = content
        )
    }
}

object BimaTheme {
    val colors: BimaColors
        @Composable
        get() = LocalBimaColors.current
}
