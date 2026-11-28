package com.ren42377.bimalaunch.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import com.ren42377.bimalaunch.ui.theme.BimaTheme

/**
 * Renders softly drifting rounded background blobs using the current theme's warm tint.
 */
@Composable
fun DecorativeBackground(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val blobColor = BimaTheme.colors.backgroundBlob
    val backgroundColor = BimaTheme.colors.background

    val infiniteTransition = rememberInfiniteTransition(label = "backgroundBlobs")

    val primaryDrift by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 9000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "primaryBlobDrift"
    )

    val secondaryDrift by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "secondaryBlobDrift"
    )

    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(color = backgroundColor)

            // Top-left large floating circle blob.
            val topBaseRadius = size.width * 0.56f
            val topScale = 0.95f + (0.09f * primaryDrift)
            val topCenter = Offset(
                x = size.width * (0.08f + 0.08f * primaryDrift),
                y = size.height * (-0.02f + 0.045f * secondaryDrift)
            )
            drawCircle(
                color = blobColor,
                radius = topBaseRadius * topScale,
                center = topCenter
            )

            // Bottom-right large counter-drifting circle blob.
            val bottomBaseRadius = size.width * 0.52f
            val bottomScale = 1.04f - (0.08f * secondaryDrift)
            val bottomCenter = Offset(
                x = size.width * (0.94f - 0.07f * secondaryDrift),
                y = size.height * (0.98f - 0.045f * primaryDrift)
            )
            drawCircle(
                color = blobColor,
                radius = bottomBaseRadius * bottomScale,
                center = bottomCenter
            )

            // Subtle mid-right accent circle adding gentle ambient depth.
            val accentRadius = size.width * 0.24f * (0.94f + 0.10f * primaryDrift)
            val accentCenter = Offset(
                x = size.width * (0.88f - 0.06f * primaryDrift),
                y = size.height * (0.34f + 0.05f * secondaryDrift)
            )
            drawCircle(
                color = blobColor.copy(alpha = blobColor.alpha * 0.72f),
                radius = accentRadius,
                center = accentCenter
            )
        }
        content()
    }
}
