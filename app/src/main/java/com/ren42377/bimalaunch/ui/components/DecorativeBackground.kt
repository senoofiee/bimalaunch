package com.ren42377.bimalaunch.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import com.ren42377.bimalaunch.ui.theme.BimaTheme

/**
 * Renders subtle organic corner wave accents matching the reference layout
 * using the current theme's warm Anthropic blob tint.
 */
@Composable
fun DecorativeBackground(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val blobColor = BimaTheme.colors.backgroundBlob
    val backgroundColor = BimaTheme.colors.background

    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(color = backgroundColor)

            val topPath = Path().apply {
                moveTo(0f, 0f)
                lineTo(size.width * 0.56f, 0f)
                cubicTo(
                    size.width * 0.44f,
                    size.height * 0.08f,
                    size.width * 0.24f,
                    size.height * 0.14f,
                    0f,
                    size.height * 0.19f
                )
                close()
            }
            drawPath(path = topPath, color = blobColor)

            val bottomPath = Path().apply {
                moveTo(size.width, size.height)
                lineTo(size.width * 0.56f, size.height)
                cubicTo(
                    size.width * 0.64f,
                    size.height * 0.87f,
                    size.width * 0.78f,
                    size.height * 0.80f,
                    size.width,
                    size.height * 0.76f
                )
                close()
            }
            drawPath(path = bottomPath, color = blobColor)
        }
        content()
    }
}
