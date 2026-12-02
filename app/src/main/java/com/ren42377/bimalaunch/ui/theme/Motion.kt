package com.ren42377.bimalaunch.ui.theme

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.IntOffset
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

/**
 * Corner radius shapes shared across AI settings and overlay UI.
 */
object BimaShape {
    val Small = RoundedCornerShape(8.dp)
    val Medium = RoundedCornerShape(16.dp)
    val Large = RoundedCornerShape(24.dp)
    val Pill = RoundedCornerShape(50)
}

/**
 * Shared transition motion curves and specs used by the Float AI panels and editors.
 */
object FloatlyMotion {
    const val milliseconds = 500
    const val fadeOutMilliseconds = 200
    const val fadeInMilliseconds = 300
    val curve = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)

    fun <T> tween(): TweenSpec<T> = tween(durationMillis = milliseconds, easing = curve)

    fun <T> fadeOut(): TweenSpec<T> = tween(durationMillis = fadeOutMilliseconds, easing = curve)

    fun <T> fadeIn(): TweenSpec<T> =
        tween(durationMillis = fadeInMilliseconds, delayMillis = fadeOutMilliseconds, easing = curve)

    fun offsetTween(): TweenSpec<IntOffset> = tween()

    fun queuedFade(): androidx.compose.animation.ContentTransform =
        androidx.compose.animation.ContentTransform(
            targetContentEnter = fadeIn(animationSpec = fadeIn()),
            initialContentExit = fadeOut(animationSpec = fadeOut())
        )

    fun enter(offset: Int = 24): EnterTransition =
        fadeIn(animationSpec = fadeIn()) +
            scaleIn(initialScale = 0.94f, animationSpec = tween()) +
            slideInVertically(initialOffsetY = { offset }, animationSpec = offsetTween())

    fun exit(offset: Int = 24): ExitTransition =
        fadeOut(animationSpec = fadeOut()) +
            scaleOut(targetScale = 0.96f, animationSpec = tween()) +
            slideOutVertically(targetOffsetY = { -offset / 2 }, animationSpec = offsetTween())
}

