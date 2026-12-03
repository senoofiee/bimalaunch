package com.ren42377.bimalaunch.ai.auto

/**
 * Compact 32x32 ARGB sample used to detect whether the visible WebView frame changed.
 */
class VisualFrameFingerprint(
    val width: Int,
    val height: Int,
    private val pixels: IntArray
) {
    override fun equals(other: Any?): Boolean {
        return other is VisualFrameFingerprint &&
            width == other.width &&
            height == other.height &&
            pixels.contentEquals(other.pixels)
    }

    override fun hashCode(): Int {
        var result = width
        result = 31 * result + height
        result = 31 * result + pixels.contentHashCode()
        return result
    }
}

object VisualFrameFingerprintFactory {
    fun fromArgb(
        width: Int,
        height: Int,
        pixelAt: (x: Int, y: Int) -> Int
    ): VisualFrameFingerprint {
        val safeWidth = width.coerceAtLeast(1)
        val safeHeight = height.coerceAtLeast(1)
        val pixels = IntArray(safeWidth * safeHeight)
        var index = 0
        for (y in 0 until safeHeight) {
            for (x in 0 until safeWidth) {
                pixels[index] = pixelAt(x, y)
                index += 1
            }
        }
        return VisualFrameFingerprint(safeWidth, safeHeight, pixels)
    }

    fun isDifferent(
        previous: VisualFrameFingerprint,
        current: VisualFrameFingerprint
    ): Boolean {
        return previous != current
    }
}
