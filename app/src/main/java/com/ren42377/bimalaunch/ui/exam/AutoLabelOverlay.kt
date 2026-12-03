package com.ren42377.bimalaunch.ui.exam

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ren42377.bimalaunch.ai.auto.AutoDetectionBox
import com.ren42377.bimalaunch.ai.auto.AutoLabelClasses
import com.ren42377.bimalaunch.ai.auto.AutoRuntimeState
import kotlin.math.roundToInt

/**
 * Draws read-only TFLite detection boxes on top of the exam WebView when Draw Box is enabled.
 */
@Composable
fun AutoLabelOverlay(
    state: AutoRuntimeState,
    modifier: Modifier = Modifier
) {
    if (!state.drawBoxEnabled || state.detectionBoxes.isEmpty()) return
    BoxWithConstraints(modifier = modifier) {
        LaunchedEffect(constraints.maxWidth, constraints.maxHeight) {
            state.updateViewport(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        }
        state.detectionBoxes.forEachIndexed { index, box ->
            key("${box.labelKey}:$index") {
                AutoReadOnlyBox(box)
            }
        }
    }
}

@Composable
private fun AutoReadOnlyBox(box: AutoDetectionBox) {
    val label = AutoLabelClasses.find(box.labelKey) ?: return
    val density = LocalDensity.current
    val rect = box.rect
    Box(
        modifier = Modifier
            .offset {
                IntOffset(rect.left.roundToInt(), rect.top.roundToInt())
            }
            .requiredSize(
                width = with(density) { rect.width.coerceAtLeast(1f).toDp() },
                height = with(density) { rect.height.coerceAtLeast(1f).toDp() }
            )
            .background(label.color.copy(alpha = 0.12f))
            .border(
                width = 2.dp,
                color = label.color,
                shape = RoundedCornerShape(4.dp)
            )
    ) {
        Text(
            text = box.labelKey,
            color = Color.White,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            modifier = Modifier
                .align(Alignment.TopStart)
                .background(label.color, RoundedCornerShape(bottomEnd = 4.dp))
                .padding(horizontal = 4.dp, vertical = 1.dp)
        )
    }
}
