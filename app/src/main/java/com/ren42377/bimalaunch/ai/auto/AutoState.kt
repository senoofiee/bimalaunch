package com.ren42377.bimalaunch.ai.auto

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import kotlin.math.max
import kotlin.math.min

@Immutable
data class AutoLabelClass(
    val id: Int,
    val key: String,
    val color: Color
)

@Immutable
data class AutoDetectionBox(
    val labelKey: String,
    val confidence: Float,
    val rect: Rect
)

@Immutable
data class AutoScreenshotStatus(
    val name: String,
    val position: String,
    val labels: List<String>,
    val targets: List<String> = emptyList()
)

@Immutable
data class AutoPreview(
    val questionNumber: String,
    val question: String,
    val options: Map<String, String>,
    val visibleTargets: List<String>,
    val missingTargets: List<String>,
    val visualDescription: String = "",
    val notes: String,
    val updatedAt: Long
)

/**
 * Class table synchronized with assets/auto/classes.txt for TFLite UI object detection.
 */
object AutoLabelClasses {
    val all = listOf(
        AutoLabelClass(0, "question_area", Color(0xFF2563EB)),
        AutoLabelClass(1, "a", Color(0xFF059669)),
        AutoLabelClass(2, "b", Color(0xFF0284C7)),
        AutoLabelClass(3, "c", Color(0xFF9333EA)),
        AutoLabelClass(4, "d", Color(0xFFE11D48)),
        AutoLabelClass(5, "e", Color(0xFFCA8A04)),
        AutoLabelClass(6, "button_prev", Color(0xFF7C3AED)),
        AutoLabelClass(7, "button_next", Color(0xFFDB2777)),
        AutoLabelClass(8, "question_list_button", Color(0xFF4F46E5)),
        AutoLabelClass(9, "question_list_popup_close", Color(0xFFEA580C)),
        AutoLabelClass(10, "question_number", Color(0xFFF97316)),
        AutoLabelClass(11, "question_number_answered", Color(0xFF16A34A)),
        AutoLabelClass(12, "question_number_unanswered", Color(0xFF64748B)),
        AutoLabelClass(13, "question_number_current", Color(0xFFDC2626))
    )

    fun find(key: String): AutoLabelClass? {
        return all.firstOrNull { it.key == key }
    }
}

/**
 * Live observable state shared between ExamWebViewScreen, AutoController, and AutoPanel.
 */
@Stable
class AutoRuntimeState {
    var status by mutableStateOf("Siap mendeteksi elemen")
        internal set
    var detectRequestSerial by mutableIntStateOf(0)
        internal set
    var detectionBoxes by mutableStateOf(emptyList<AutoDetectionBox>())
        internal set
    var detectionLatencyMs by mutableLongStateOf(0L)
        internal set
    var detectionRuntime by mutableStateOf(AutoRuntime.CPU)
        internal set
    var alwaysOnEnabled by mutableStateOf(false)
        internal set
    var drawBoxEnabled by mutableStateOf(false)
        internal set
    var autoPlayRunning by mutableStateOf(false)
        internal set
    var autoErrorSerial by mutableIntStateOf(0)
        internal set
    var autoLogs by mutableStateOf(emptyList<String>())
        internal set
    var autoPreview by mutableStateOf<AutoPreview?>(null)
        internal set
    var autoScreenshotStatuses by mutableStateOf(emptyList<AutoScreenshotStatus>())
        internal set

    private var viewportWidth = 0f
    private var viewportHeight = 0f

    val latestLog: String?
        get() = autoLogs.lastOrNull()

    fun updateViewport(width: Float, height: Float) {
        if (width <= 0f || height <= 0f) return
        viewportWidth = width
        viewportHeight = height
    }

    fun requestManualDetect() {
        detectRequestSerial += 1
        status = "Mendeteksi elemen..."
    }

    fun setAlwaysOn(enabled: Boolean) {
        alwaysOnEnabled = enabled
        status = if (enabled) "Always On aktif" else "Always On nonaktif"
    }

    fun setDrawBox(enabled: Boolean) {
        drawBoxEnabled = enabled
        status = if (enabled) "Draw Box aktif" else "Draw Box nonaktif"
    }

    fun updateAutoPlayRunning(running: Boolean) {
        autoPlayRunning = running
        status = if (running) "Auto Play berjalan" else "Auto Play berhenti"
    }

    fun markAutoError() {
        autoErrorSerial += 1
    }

    fun clearAutoLogs() {
        autoLogs = emptyList()
    }

    fun clearAutoPreview() {
        autoPreview = null
        autoScreenshotStatuses = emptyList()
    }

    fun clearDetections() {
        detectionBoxes = emptyList()
        detectionLatencyMs = 0L
    }

    fun appendAutoLog(message: String) {
        val value = message.trim()
        if (value.isBlank()) return
        autoLogs = (autoLogs + value).takeLast(MAX_AUTO_LOGS)
        status = value
    }

    fun updateAutoPreview(preview: AutoPreview) {
        autoPreview = preview
    }

    fun updateAutoScreenshotStatuses(statuses: List<AutoScreenshotStatus>) {
        autoScreenshotStatuses = statuses
    }

    fun markError(message: String) {
        status = message
    }

    fun applyModelDetection(
        detections: List<AutoModelDetector.Detection>,
        latencyMs: Long = 0L,
        runtime: AutoRuntime = AutoRuntime.CPU
    ) {
        val width = currentWidth()
        val height = currentHeight()
        val nextDetections = detections.mapNotNull { detection ->
            detection.rect
                .normalized()
                .clamp(width, height)
                .takeIf { it.width >= MIN_BOX_SIZE && it.height >= MIN_BOX_SIZE }
                ?.let { AutoDetectionBox(detection.labelKey, detection.confidence, it) }
        }
        detectionBoxes = nextDetections
        detectionLatencyMs = latencyMs
        detectionRuntime = runtime
        val distinctCount = nextDetections.map { it.labelKey }.distinct().size
        status = if (distinctCount == 0) {
            "Tidak ada elemen terdeteksi"
        } else {
            "Terdeteksi $distinctCount label dalam ${latencyMs}ms"
        }
    }

    private fun currentWidth(): Float = viewportWidth.takeIf { it > 0f } ?: DEFAULT_VIEWPORT_WIDTH
    private fun currentHeight(): Float = viewportHeight.takeIf { it > 0f } ?: DEFAULT_VIEWPORT_HEIGHT

    private fun Rect.normalized(): Rect {
        return Rect(
            left = min(left, right),
            top = min(top, bottom),
            right = max(left, right),
            bottom = max(top, bottom)
        )
    }

    private fun Rect.clamp(canvasWidth: Float, canvasHeight: Float): Rect {
        return Rect(
            left = left.coerceIn(0f, canvasWidth),
            top = top.coerceIn(0f, canvasHeight),
            right = right.coerceIn(0f, canvasWidth),
            bottom = bottom.coerceIn(0f, canvasHeight)
        )
    }

    private companion object {
        const val MIN_BOX_SIZE = 8f
        const val DEFAULT_VIEWPORT_WIDTH = 1080f
        const val DEFAULT_VIEWPORT_HEIGHT = 1920f
        const val MAX_AUTO_LOGS = 80
    }
}

/**
 * Scales a detection rectangle from source bitmap pixels into WebView / overlay pixel coordinates.
 */
fun Rect.scaleToOverlay(
    bitmapWidth: Float,
    bitmapHeight: Float,
    overlayWidth: Float,
    overlayHeight: Float
): Rect {
    val scaleX = overlayWidth / bitmapWidth.coerceAtLeast(1f)
    val scaleY = overlayHeight / bitmapHeight.coerceAtLeast(1f)
    return Rect(
        left = left * scaleX,
        top = top * scaleY,
        right = right * scaleX,
        bottom = bottom * scaleY
    )
}
