package com.ren42377.bimalaunch.ui.exam

import androidx.compose.ui.graphics.ImageBitmap

internal enum class Panel {
    Bubble,
    Menu,
    Chat,
    Google,
    ChatGpt,
    Auto
}

internal const val BUBBLE_REST_ALPHA = 1f
internal const val BUBBLE_IDLE_ALPHA = 0.5f

internal fun bubbleAlphaForIdle(idle: Boolean): Float =
    if (idle) BUBBLE_IDLE_ALPHA else BUBBLE_REST_ALPHA

internal data class ScreenBounds(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f

    fun lerpTo(target: ScreenBounds, fraction: Float): ScreenBounds {
        val t = fraction.coerceIn(0f, 1f)
        return ScreenBounds(
            left = left + (target.left - left) * t,
            top = top + (target.top - top) * t,
            right = right + (target.right - right) * t,
            bottom = bottom + (target.bottom - bottom) * t
        )
    }
}

internal data class IntBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)

    fun toScreenBounds(): ScreenBounds = ScreenBounds(
        left = left.toFloat(),
        top = top.toFloat(),
        right = right.toFloat(),
        bottom = bottom.toFloat()
    )
}

internal fun computeStageBounds(start: IntBounds, destination: IntBounds): IntBounds = IntBounds(
    left = minOf(start.left, destination.left),
    top = minOf(start.top, destination.top),
    right = maxOf(start.right, destination.right),
    bottom = maxOf(start.bottom, destination.bottom)
)

internal fun isInsideDismissZone(
    bubbleCenterX: Float,
    bubbleCenterY: Float,
    targetCenterX: Float,
    targetCenterY: Float,
    enterRadiusPx: Float,
    exitRadiusPx: Float,
    currentlyInside: Boolean
): Boolean {
    val dx = bubbleCenterX - targetCenterX
    val dy = bubbleCenterY - targetCenterY
    val threshold = if (currentlyInside) exitRadiusPx else enterRadiusPx
    return dx * dx + dy * dy <= threshold * threshold
}

internal data class MorphVisualFrame(
    val bounds: ScreenBounds,
    val radiusDp: Float,
    val cardAlpha: Float,
    val outgoingAlpha: Float,
    val incomingAlpha: Float
)

internal class StageMorph(
    val transitionId: Long,
    val fromPanel: Panel,
    val toPanel: Panel,
    val start: ScreenBounds,
    val end: ScreenBounds,
    val startRadiusDp: Float,
    val endRadiusDp: Float,
    val startAlpha: Float,
    val endAlpha: Float,
    val outgoingSnapshot: ImageBitmap? = null,
    val animate: Boolean,
    private val onFinished: () -> Unit = {}
) {
    val isSamePanel: Boolean get() = fromPanel == toPanel

    fun evaluate(
        timeFraction: Float,
        fadeSplit: Float,
        ease: (Float) -> Float
    ): MorphVisualFrame {
        if (!animate) {
            return MorphVisualFrame(
                bounds = start,
                radiusDp = startRadiusDp,
                cardAlpha = startAlpha,
                outgoingAlpha = 1f,
                incomingAlpha = if (isSamePanel) 1f else 0f
            )
        }
        val t = timeFraction.coerceIn(0f, 1f)
        val eased = ease(t)
        val split = fadeSplit.coerceIn(0.01f, 0.99f)
        val outgoing = if (isSamePanel) 1f else 1f - ease((t / split).coerceIn(0f, 1f))
        val incoming = if (isSamePanel) 1f else ease(((t - split) / (1f - split)).coerceIn(0f, 1f))
        return MorphVisualFrame(
            bounds = start.lerpTo(end, eased),
            radiusDp = startRadiusDp + (endRadiusDp - startRadiusDp) * eased,
            cardAlpha = startAlpha + (endAlpha - startAlpha) * eased,
            outgoingAlpha = outgoing,
            incomingAlpha = incoming
        )
    }

    fun finish() {
        onFinished()
    }
}
