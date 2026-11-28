package com.ren42377.bimalaunch.ui.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.InfiniteTransition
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
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.ren42377.bimalaunch.ui.theme.BimaTheme

// Standard symmetrical ease-in-out curve for ambient blobs, rings, and dot matrix.
private val NormalRotationCurve: Easing = CubicBezierEasing(0.42f, 0.0f, 0.58f, 1.0f)

// Asymmetric J-shaped curve (slow anticipation tail into a steep whip turn) for sparkles.
private val StarJCurve: Easing = CubicBezierEasing(0.85f, 0.0f, 0.58f, 1.0f)

private data class BackgroundPaths(
    val topBlobRx: Float,
    val topBlobRy: Float,
    val bottomBlobRx: Float,
    val bottomBlobRy: Float,
    val midRingPath: Path,
    val bottomRingPath: Path,
    val dotSpacing: Float,
    val dotRadius: Float,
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
        topBlobRx = unit * 0.43f,
        topBlobRy = unit * 0.39f,
        bottomBlobRx = unit * 0.41f,
        bottomBlobRy = unit * 0.37f,
        midRingPath = buildEccentricRingPath(
            outerRadius = unit * 0.41f,
            innerRadius = unit * 0.24f,
            eccentricOffsetX = unit * 0.032f
        ),
        bottomRingPath = buildEccentricRingPath(
            outerRadius = unit * 0.42f,
            innerRadius = unit * 0.25f,
            eccentricOffsetX = unit * 0.032f
        ),
        dotSpacing = unit * 0.036f,
        dotRadius = unit * 0.0085f,
        topSparklePath = buildSparklePath(unit * 0.033f),
        bottomSparklePath = buildSparklePath(unit * 0.030f)
    )
}

@Composable
private fun InfiniteTransition.rememberLoopingAngle(
    targetDegrees: Float,
    durationMillis: Int,
    easing: Easing,
    phaseOffsetMillis: Int,
    label: String
): State<Float> {
    return animateFloat(
        initialValue = 0f,
        targetValue = targetDegrees,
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

private fun DrawScope.drawRotatedDotGrid(
    center: Offset,
    columns: Int,
    rows: Int,
    spacing: Float,
    dotRadius: Float,
    angleDegrees: Float,
    color: Color
) {
    withTransform({
        translate(left = center.x, top = center.y)
        rotate(degrees = angleDegrees, pivot = Offset.Zero)
    }) {
        val startX = -((columns - 1) * spacing) * 0.5f
        val startY = -((rows - 1) * spacing) * 0.5f
        for (row in 0 until rows) {
            val cy = startY + row * spacing
            for (col in 0 until columns) {
                val cx = startX + col * spacing
                drawCircle(
                    color = color,
                    radius = dotRadius,
                    center = Offset(cx, cy)
                )
            }
        }
    }
}

/**
 * Renders stationary geometric background elements (soft corner blobs, hollow rings,
 * dot grid, and 4-point sparkles) that rotate infinitely in place with staggered phases.
 * Sparkles use an asymmetric J-curve while all other motifs use a smooth ease-in-out curve.
 */
@Composable
fun DecorativeBackground(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val colorsState = rememberUpdatedState(BimaTheme.colors)
    val transition = rememberInfiniteTransition(label = "decorativeBackground")

    // Symmetric angles (180 deg for ovals/5x3 grid, 360 deg for eccentric rings, 90 deg for
    // 4-point stars) align identically at cycle boundaries so Restart loops seamlessly forever.
    val topBlobAngle = transition.rememberLoopingAngle(
        targetDegrees = 180f,
        durationMillis = 11_000,
        easing = NormalRotationCurve,
        phaseOffsetMillis = 0,
        label = "topBlob"
    )
    val bottomBlobAngle = transition.rememberLoopingAngle(
        targetDegrees = -180f,
        durationMillis = 14_500,
        easing = NormalRotationCurve,
        phaseOffsetMillis = 3_200,
        label = "bottomBlob"
    )
    val midRingAngle = transition.rememberLoopingAngle(
        targetDegrees = -360f,
        durationMillis = 10_500,
        easing = NormalRotationCurve,
        phaseOffsetMillis = 1_800,
        label = "midRing"
    )
    val bottomRingAngle = transition.rememberLoopingAngle(
        targetDegrees = 360f,
        durationMillis = 13_000,
        easing = NormalRotationCurve,
        phaseOffsetMillis = 4_900,
        label = "bottomRing"
    )
    val dotGridAngle = transition.rememberLoopingAngle(
        targetDegrees = 180f,
        durationMillis = 12_000,
        easing = NormalRotationCurve,
        phaseOffsetMillis = 2_400,
        label = "dotGrid"
    )
    val topSparkleAngle = transition.rememberLoopingAngle(
        targetDegrees = 90f,
        durationMillis = 2_600,
        easing = StarJCurve,
        phaseOffsetMillis = 0,
        label = "topSparkle"
    )
    val bottomSparkleAngle = transition.rememberLoopingAngle(
        targetDegrees = -90f,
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
                        val colors = colorsState.value
                        val backgroundColor = colors.background
                        val blobColor = lerp(colors.backgroundBlob, colors.textPrimary, 0.015f)
                        val ringColor = lerp(colors.backgroundBlob, colors.textPrimary, 0.028f)
                        val dotColor = colors.textPrimary.copy(alpha = 0.09f)
                        val sparkleColor = colors.textPrimary.copy(alpha = 0.24f)

                        drawRect(color = backgroundColor)

                        drawRotatedOvalBlob(
                            center = Offset(size.width * 0.05f, size.height * 0.01f),
                            rx = paths.topBlobRx,
                            ry = paths.topBlobRy,
                            angleDegrees = topBlobAngle.value,
                            color = blobColor
                        )

                        drawRotatedOvalBlob(
                            center = Offset(size.width * -0.03f, size.height * 0.95f),
                            rx = paths.bottomBlobRx,
                            ry = paths.bottomBlobRy,
                            angleDegrees = bottomBlobAngle.value,
                            color = blobColor
                        )

                        drawRotatedPath(
                            center = Offset(size.width * 0.95f, size.height * 0.33f),
                            path = paths.midRingPath,
                            angleDegrees = midRingAngle.value,
                            color = ringColor
                        )

                        drawRotatedPath(
                            center = Offset(size.width * 0.96f, size.height * 0.85f),
                            path = paths.bottomRingPath,
                            angleDegrees = bottomRingAngle.value,
                            color = ringColor
                        )

                        drawRotatedDotGrid(
                            center = Offset(size.width * 0.135f, size.height * 0.242f),
                            columns = 5,
                            rows = 3,
                            spacing = paths.dotSpacing,
                            dotRadius = paths.dotRadius,
                            angleDegrees = dotGridAngle.value,
                            color = dotColor
                        )

                        drawRotatedPath(
                            center = Offset(size.width * 0.59f, size.height * 0.232f),
                            path = paths.topSparklePath,
                            angleDegrees = topSparkleAngle.value,
                            color = sparkleColor
                        )

                        drawRotatedPath(
                            center = Offset(size.width * 0.26f, size.height * 0.805f),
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
