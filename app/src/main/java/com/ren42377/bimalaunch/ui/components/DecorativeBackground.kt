package com.ren42377.bimalaunch.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.ren42377.bimalaunch.ui.theme.BimaTheme
import kotlin.math.ceil
import kotlin.math.floor

private const val TILE_LOOP_DURATION_MS = 44_000

private data class TileCircle(
    val cx: Float,
    val cy: Float,
    val radius: Float
)

private data class TileRing(
    val cx: Float,
    val cy: Float,
    val centerRadius: Float,
    val strokeWidth: Float
)

private data class TileDotGrid(
    val centerX: Float,
    val centerY: Float,
    val columns: Int,
    val rows: Int,
    val spacing: Float,
    val dotRadius: Float
)

private data class TileSparkle(
    val cx: Float,
    val cy: Float,
    val path: Path
)

private data class MotionTileGeometry(
    val tileWidth: Float,
    val tileHeight: Float,
    val maxOverhang: Float,
    val blobs: List<TileCircle>,
    val rings: List<TileRing>,
    val dotGrids: List<TileDotGrid>,
    val sparkles: List<TileSparkle>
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

private fun buildMotionTileGeometry(unit: Float): MotionTileGeometry {
    val tileWidth = unit * 1.66f
    val tileHeight = unit * 2.12f

    // Normalized positions guarantee non-overlapping breathing room across wrapped tile edges.
    val blobs = listOf(
        TileCircle(
            cx = unit * 0.04f,
            cy = unit * 0.02f,
            radius = unit * 0.39f
        ),
        TileCircle(
            cx = unit * 1.44f,
            cy = unit * 1.05f,
            radius = unit * 0.16f
        )
    )

    val rings = listOf(
        TileRing(
            cx = unit * 0.94f,
            cy = unit * 0.74f,
            centerRadius = unit * 0.315f,
            strokeWidth = unit * 0.15f
        ),
        TileRing(
            cx = unit * 0.94f,
            cy = unit * 1.84f,
            centerRadius = unit * 0.325f,
            strokeWidth = unit * 0.155f
        )
    )

    val dotSpacing = unit * 0.034f
    val dotRadius = unit * 0.0072f
    val dotGrids = listOf(
        TileDotGrid(
            centerX = unit * 0.135f,
            centerY = unit * 0.525f,
            columns = 5,
            rows = 3,
            spacing = dotSpacing,
            dotRadius = dotRadius
        ),
        TileDotGrid(
            centerX = unit * 1.34f,
            centerY = unit * 1.50f,
            columns = 5,
            rows = 3,
            spacing = dotSpacing,
            dotRadius = dotRadius
        )
    )

    val sparkles = listOf(
        TileSparkle(
            cx = unit * 0.57f,
            cy = unit * 0.48f,
            path = buildSparklePath(unit * 0.031f)
        ),
        TileSparkle(
            cx = unit * 0.27f,
            cy = unit * 1.75f,
            path = buildSparklePath(unit * 0.027f)
        ),
        TileSparkle(
            cx = unit * 1.36f,
            cy = unit * 0.48f,
            path = buildSparklePath(unit * 0.026f)
        ),
        TileSparkle(
            cx = unit * 1.06f,
            cy = unit * 1.29f,
            path = buildSparklePath(unit * 0.029f)
        )
    )

    return MotionTileGeometry(
        tileWidth = tileWidth,
        tileHeight = tileHeight,
        maxOverhang = unit * 0.42f,
        blobs = blobs,
        rings = rings,
        dotGrids = dotGrids,
        sparkles = sparkles
    )
}

private fun DrawScope.drawTileAt(
    originX: Float,
    originY: Float,
    geometry: MotionTileGeometry,
    blobColor: Color,
    ringColor: Color,
    dotColor: Color,
    sparkleColor: Color
) {
    for (blob in geometry.blobs) {
        drawCircle(
            color = blobColor,
            radius = blob.radius,
            center = Offset(originX + blob.cx, originY + blob.cy)
        )
    }

    for (ring in geometry.rings) {
        drawCircle(
            color = ringColor,
            radius = ring.centerRadius,
            center = Offset(originX + ring.cx, originY + ring.cy),
            style = Stroke(width = ring.strokeWidth)
        )
    }

    for (grid in geometry.dotGrids) {
        val startX = originX + grid.centerX - ((grid.columns - 1) * grid.spacing) * 0.5f
        val startY = originY + grid.centerY - ((grid.rows - 1) * grid.spacing) * 0.5f
        for (row in 0 until grid.rows) {
            val cy = startY + row * grid.spacing
            for (col in 0 until grid.columns) {
                val cx = startX + col * grid.spacing
                drawCircle(
                    color = dotColor,
                    radius = grid.dotRadius,
                    center = Offset(cx, cy)
                )
            }
        }
    }

    for (sparkle in geometry.sparkles) {
        translate(
            left = originX + sparkle.cx,
            top = originY + sparkle.cy
        ) {
            drawPath(
                path = sparkle.path,
                color = sparkleColor
            )
        }
    }
}

/**
 * Renders an infinitely tiling geometric background (blobs, thick rings, dot grids, and
 * sparkles) scrolling seamlessly like a motion-tile wallpaper across light and dark themes.
 */
@Composable
fun DecorativeBackground(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val colorsState = rememberUpdatedState(BimaTheme.colors)

    val infiniteTransition = rememberInfiniteTransition(label = "backgroundMotionTile")
    val tileProgress = infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = TILE_LOOP_DURATION_MS,
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "motionTileProgress"
    )

    Box(modifier = modifier.fillMaxSize()) {
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    if (size.width <= 0f || size.height <= 0f) {
                        return@drawWithCache onDrawBehind {}
                    }
                    val unit = minOf(size.width, 420.dp.toPx()).coerceAtLeast(260.dp.toPx())
                    val geometry = buildMotionTileGeometry(unit)

                    onDrawBehind {
                        val colors = colorsState.value
                        val backgroundColor = colors.background
                        val blobColor = lerp(colors.backgroundBlob, colors.textPrimary, 0.015f)
                        val ringColor = lerp(colors.backgroundBlob, colors.textPrimary, 0.028f)
                        val dotColor = colors.textPrimary.copy(alpha = 0.09f)
                        val sparkleColor = colors.textPrimary.copy(alpha = 0.22f)

                        drawRect(color = backgroundColor)

                        val progress = tileProgress.value
                        val scrollX = progress * geometry.tileWidth
                        val scrollY = progress * geometry.tileHeight

                        val minIx = floor(
                            (-geometry.maxOverhang - scrollX) / geometry.tileWidth
                        ).toInt()
                        val maxIx = ceil(
                            (size.width + geometry.maxOverhang - scrollX) / geometry.tileWidth
                        ).toInt()

                        val minIy = floor(
                            (-geometry.maxOverhang - scrollY) / geometry.tileHeight
                        ).toInt()
                        val maxIy = ceil(
                            (size.height + geometry.maxOverhang - scrollY) / geometry.tileHeight
                        ).toInt()

                        for (iy in minIy..maxIy) {
                            val originY = iy * geometry.tileHeight + scrollY
                            for (ix in minIx..maxIx) {
                                val originX = ix * geometry.tileWidth + scrollX
                                drawTileAt(
                                    originX = originX,
                                    originY = originY,
                                    geometry = geometry,
                                    blobColor = blobColor,
                                    ringColor = ringColor,
                                    dotColor = dotColor,
                                    sparkleColor = sparkleColor
                                )
                            }
                        }
                    }
                }
        )
        content()
    }
}
