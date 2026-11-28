package com.ren42377.bimalaunch.ui.theme

import android.app.Activity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

@Composable
private fun animateThemeColor(target: Color, label: String): Color {
    val animated by animateColorAsState(
        targetValue = target,
        animationSpec = tween(durationMillis = 360, easing = BimaMotion.EaseOutSnappy),
        label = label
    )
    return animated
}

@Composable
fun BimaLaunchTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val targetColors = if (darkTheme) DarkBimaColors else LightBimaColors

    val animatedColors = BimaColors(
        background = animateThemeColor(targetColors.background, "bg"),
        backgroundBlob = animateThemeColor(targetColors.backgroundBlob, "bgBlob"),
        primary = animateThemeColor(targetColors.primary, "primary"),
        onPrimary = animateThemeColor(targetColors.onPrimary, "onPrimary"),
        surfaceCard = animateThemeColor(targetColors.surfaceCard, "surfaceCard"),
        surfaceElevated = animateThemeColor(targetColors.surfaceElevated, "surfaceElevated"),
        surfaceDisabled = animateThemeColor(targetColors.surfaceDisabled, "surfaceDisabled"),
        textPrimary = animateThemeColor(targetColors.textPrimary, "textPrimary"),
        textSecondary = animateThemeColor(targetColors.textSecondary, "textSecondary"),
        textDisabled = animateThemeColor(targetColors.textDisabled, "textDisabled"),
        borderPrimary = animateThemeColor(targetColors.borderPrimary, "borderPrimary"),
        borderSubtle = animateThemeColor(targetColors.borderSubtle, "borderSubtle"),
        error = animateThemeColor(targetColors.error, "error")
    )

    val materialScheme = if (darkTheme) {
        darkColorScheme(
            primary = animatedColors.primary,
            onPrimary = animatedColors.onPrimary,
            background = animatedColors.background,
            onBackground = animatedColors.textPrimary,
            surface = animatedColors.surfaceElevated,
            onSurface = animatedColors.textPrimary,
            surfaceVariant = animatedColors.surfaceCard,
            onSurfaceVariant = animatedColors.textSecondary,
            outline = animatedColors.borderPrimary,
            outlineVariant = animatedColors.borderSubtle,
            error = animatedColors.error
        )
    } else {
        lightColorScheme(
            primary = animatedColors.primary,
            onPrimary = animatedColors.onPrimary,
            background = animatedColors.background,
            onBackground = animatedColors.textPrimary,
            surface = animatedColors.surfaceElevated,
            onSurface = animatedColors.textPrimary,
            surfaceVariant = animatedColors.surfaceCard,
            onSurfaceVariant = animatedColors.textSecondary,
            outline = animatedColors.borderPrimary,
            outlineVariant = animatedColors.borderSubtle,
            error = animatedColors.error
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !darkTheme
            insetsController.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    CompositionLocalProvider(LocalBimaColors provides animatedColors) {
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
