package com.ren42377.bimalaunch.ui.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.InfiniteTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.StartOffsetType
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp
import com.ren42377.bimalaunch.ui.theme.DarkBimaColors
import com.ren42377.bimalaunch.ui.theme.LightBimaColors
import com.ren42377.bimalaunch.ui.theme.LocalBimaThemeFraction
import com.ren42377.bimalaunch.ui.theme.fastLerpColor
import kotlin.math.PI
import kotlin.math.sin

// Asymmetric J-shaped curve (slow anticipation tail into a steep whip turn) for 4-point sparkles.
private val StarJCurve: Easing = CubicBezierEasing(0.85f, 0.0f, 0.58f, 1.0f)

private const val TWO_PI = (2.0 * PI).toFloat()

private data class BackgroundPaths(
    val topBlobRx: Float,
    val topBlobRy: Float,
    val bottomBlobRx: Float,
    val bottomBlobRy: Float,
    val midRingPath: Path,
    val bottomRingPath: Path,
    val dotSpacing: Float,
    val baseDotRadius: Float,
    val topSparklePath: Path,
    val bottomSparklePath: Path
)

private fun buildSparklePath(radius: Float): Path {
    val handle = radius * 0.20f
    return Path().apply {
        moveTo(0f, -radius)
        cubicTo(0f, -handle, handle, 0f, radius, 0f)
        cubicTo(handle, 0f, 0f, handle, 0f, radius)
        cubicTo(0f, handle, -handle, 0f, -radius, 0f)
        cubicTo(-handle, 0f, 0f, -handle, 0f, -radius)
        close()
    }
}

private fun buildEccentricRingPath(
    outerRadius: Float,
    innerRadius: Float,
    eccentricOffsetX: Float
): Path {
    return Path().apply {
        fillType = PathFillType.EvenOdd
        addOval(Rect(center = Offset.Zero, radius = outerRadius))
        addOval(Rect(center = Offset(eccentricOffsetX, 0f), radius = innerRadius))
    }
}

private fun buildBackgroundPaths(unit: Float): BackgroundPaths {
    return BackgroundPaths(
        topBlobRx = unit * 0.41f,
        topBlobRy = unit * 0.37f,
        bottomBlobRx = unit * 0.38f,
        bottomBlobRy = unit * 0.35f,
        midRingPath = buildEccentricRingPath(
            outerRadius = unit * 0.42f,
            innerRadius = unit * 0.315f,
            eccentricOffsetX = unit * 0.026f
        ),
        bottomRingPath = buildEccentricRingPath(
            outerRadius = unit * 0.42f,
            innerRadius = unit * 0.315f,
            eccentricOffsetX = unit * 0.026f
        ),
        dotSpacing = unit * 0.036f,
        baseDotRadius = unit * 0.0082f,
        topSparklePath = buildSparklePath(unit * 0.032f),
        bottomSparklePath = buildSparklePath(unit * 0.029f)
    )
}

@Composable
private fun InfiniteTransition.rememberLoopingFloat(
    targetValue: Float,
    durationMillis: Int,
    easing: Easing,
    phaseOffsetMillis: Int,
    label: String
): State<Float> {
    return animateFloat(
        initialValue = 0f,
        targetValue = targetValue,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = durationMillis,
                easing = easing
            ),
            repeatMode = RepeatMode.Restart,
            initialStartOffset = StartOffset(
                offsetMillis = phaseOffsetMillis,
                offsetType = StartOffsetType.FastForward
            )
        ),
        label = label
    )
}

private fun DrawScope.drawRotatedOvalBlob(
    center: Offset,
    rx: Float,
    ry: Float,
    angleDegrees: Float,
    color: Color
) {
    withTransform({
        translate(left = center.x, top = center.y)
        rotate(degrees = angleDegrees, pivot = Offset.Zero)
    }) {
        drawOval(
            color = color,
            topLeft = Offset(-rx, -ry),
            size = Size(rx * 2f, ry * 2f)
        )
    }
}

private fun DrawScope.drawRotatedPath(
    center: Offset,
    path: Path,
    angleDegrees: Float,
    color: Color
) {
    withTransform({
        translate(left = center.x, top = center.y)
        rotate(degrees = angleDegrees, pivot = Offset.Zero)
    }) {
        drawPath(
            path = path,
            color = color
        )
    }
}

private fun DrawScope.drawPulsingDotGrid(
    center: Offset,
    columns: Int,
    rows: Int,
    spacing: Float,
    baseRadius: Float,
    pulseProgress: Float,
    color: Color
) {
    val startX = center.x - ((columns - 1) * spacing) * 0.5f
    val startY = center.y - ((rows - 1) * spacing) * 0.5f
    val cycleRadians = TWO_PI * pulseProgress

    for (row in 0 until rows) {
        val cy = startY + row * spacing
        for (col in 0 until columns) {
            val cx = startX + col * spacing
            val dotPhase = col * 0.55f + row * 0.75f
            val wave = 0.5f + 0.5f * sin(cycleRadians - dotPhase)
            val radius = baseRadius * (0.56f + 0.62f * wave)
            drawCircle(
                color = color,
                radius = radius,
                center = Offset(cx, cy)
            )
        }
    }
}

/**
 * Renders stationary background motifs positioned with mutual clearance:
 * - Soft corner blobs and large hollow rings rotating smoothly with linear speed
 * - A 5x3 dot matrix whose individual dots breathe bigger and smaller in a staggered wave
 * - Two 4-point sparkles rotating in place with an asymmetric J-curve
 */
@Composable
fun DecorativeBackground(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    // Reading themeFraction only inside onDrawBehind keeps background transitions zero-recomposition.
    val themeFraction = LocalBimaThemeFraction.current
    val transition = rememberInfiniteTransition(label = "decorativeBackground")

    // Blobs and rings use constant linear rotation so cycles flow continuously without pausing.
    val topBlobAngle = transition.rememberLoopingFloat(
        targetValue = 180f,
        durationMillis = 12_000,
        easing = LinearEasing,
        phaseOffsetMillis = 0,
        label = "topBlob"
    )
    val bottomBlobAngle = transition.rememberLoopingFloat(
        targetValue = -180f,
        durationMillis = 15_500,
        easing = LinearEasing,
        phaseOffsetMillis = 3_400,
        label = "bottomBlob"
    )
    val midRingAngle = transition.rememberLoopingFloat(
        targetValue = -360f,
        durationMillis = 10_000,
        easing = LinearEasing,
        phaseOffsetMillis = 1_800,
        label = "midRing"
    )
    val bottomRingAngle = transition.rememberLoopingFloat(
        targetValue = 360f,
        durationMillis = 13_000,
        easing = LinearEasing,
        phaseOffsetMillis = 5_100,
        label = "bottomRing"
    )

    val dotPulseProgress = transition.rememberLoopingFloat(
        targetValue = 1f,
        durationMillis = 2_800,
        easing = LinearEasing,
        phaseOffsetMillis = 0,
        label = "dotPulse"
    )

    val topSparkleAngle = transition.rememberLoopingFloat(
        targetValue = 90f,
        durationMillis = 2_600,
        easing = StarJCurve,
        phaseOffsetMillis = 0,
        label = "topSparkle"
    )
    val bottomSparkleAngle = transition.rememberLoopingFloat(
        targetValue = -90f,
        durationMillis = 3_400,
        easing = StarJCurve,
        phaseOffsetMillis = 1_150,
        label = "bottomSparkle"
    )

    Box(modifier = modifier.fillMaxSize()) {
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    if (size.width <= 0f || size.height <= 0f) {
                        return@drawWithCache onDrawBehind {}
                    }
                    val unit = minOf(size.width, 440.dp.toPx()).coerceAtLeast(260.dp.toPx())
                    val paths = buildBackgroundPaths(unit)

                    onDrawBehind {
                        val t = themeFraction.value
                        val backgroundColor = fastLerpColor(
                            LightBimaColors.background,
                            DarkBimaColors.background,
                            t
                        )
                        val baseBlob = fastLerpColor(
                            LightBimaColors.backgroundBlob,
                            DarkBimaColors.backgroundBlob,
                            t
                        )
                        val textPrimary = fastLerpColor(
                            LightBimaColors.textPrimary,
                            DarkBimaColors.textPrimary,
                            t
                        )
                        val blobColor = fastLerpColor(baseBlob, textPrimary, 0.015f)
                        val ringColor = fastLerpColor(baseBlob, textPrimary, 0.028f)
                        val dotColor = textPrimary.copy(alpha = 0.09f)
                        val sparkleColor = textPrimary.copy(alpha = 0.24f)

                        drawRect(color = backgroundColor)

                        drawRotatedOvalBlob(
                            center = Offset(size.width * 0.04f, 0f),
                            rx = paths.topBlobRx,
                            ry = paths.topBlobRy,
                            angleDegrees = topBlobAngle.value,
                            color = blobColor
                        )

                        drawRotatedOvalBlob(
                            center = Offset(size.width * -0.02f, size.height * 0.945f),
                            rx = paths.bottomBlobRx,
                            ry = paths.bottomBlobRy,
                            angleDegrees = bottomBlobAngle.value,
                            color = blobColor
                        )

                        drawRotatedPath(
                            center = Offset(size.width * 0.93f, size.height * 0.34f),
                            path = paths.midRingPath,
                            angleDegrees = midRingAngle.value,
                            color = ringColor
                        )

                        drawRotatedPath(
                            center = Offset(size.width * 0.93f, size.height * 0.855f),
                            path = paths.bottomRingPath,
                            angleDegrees = bottomRingAngle.value,
                            color = ringColor
                        )

                        drawPulsingDotGrid(
                            center = Offset(
                                x = size.width * 0.145f,
                                y = maxOf(size.height * 0.255f, unit * 0.53f)
                            ),
                            columns = 5,
                            rows = 3,
                            spacing = paths.dotSpacing,
                            baseRadius = paths.baseDotRadius,
                            pulseProgress = dotPulseProgress.value,
                            color = dotColor
                        )

                        drawRotatedPath(
                            center = Offset(size.width * 0.50f, size.height * 0.195f),
                            path = paths.topSparklePath,
                            angleDegrees = topSparkleAngle.value,
                            color = sparkleColor
                        )

                        drawRotatedPath(
                            center = Offset(size.width * 0.36f, size.height * 0.775f),
                            path = paths.bottomSparklePath,
                            angleDegrees = bottomSparkleAngle.value,
                            color = sparkleColor
                        )
                    }
                }
        )
        content()
    }
}
