package com.ren42377.bimalaunch.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween
import androidx.compose.ui.unit.dp

/**
 * Motion, spacing, and corner-radius constants matching anthropic-DESIGN.md.
 */
object BimaMotion {
    const val DURATION_FAST_MS = 100
    const val DURATION_BASE_MS = 200
    const val DURATION_SLOW_MS = 800

    val EaseOutSnappy = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

    fun <T> fastTween(): TweenSpec<T> = tween(
        durationMillis = DURATION_FAST_MS,
        easing = EaseOutSnappy
    )

    fun <T> baseTween(): TweenSpec<T> = tween(
        durationMillis = DURATION_BASE_MS,
        easing = EaseOutSnappy
    )

    val RadiusSm = 8.dp
    val RadiusMd = 16.dp
    val RadiusLg = 24.dp
}
