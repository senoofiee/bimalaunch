package com.ren42377.bimalaunch.ai.auto

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import androidx.compose.ui.geometry.Rect
import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.Tensor
import org.tensorflow.lite.gpu.CompatibilityList
import org.tensorflow.lite.gpu.GpuDelegate

/**
 * LiteRT on-device UI object detector for CBT question areas, multiple-choice buttons,
 * and navigation controls. Automatically falls back to CPU when GPU initialization fails.
 */
class AutoModelDetector(
    private val context: Context
) : Closeable {
    data class Detection(
        val labelKey: String,
        val confidence: Float,
        val rect: Rect
    )

    data class Result(
        val boxes: Map<String, Rect>,
        val detections: List<Detection>,
        val latencyMs: Long,
        val runtime: AutoRuntime,
        val usedCpuFallback: Boolean
    )

    private var holder: InterpreterHolder? = null
    private var inputBuffer: TensorBuffer? = null
    private var outputBuffer: TensorBuffer? = null

    @Synchronized
    fun detect(bitmap: Bitmap, config: AutoDetectorConfig = AutoDetectorConfig()): Result {
        val normalized = config.normalized()
        return runCatching {
            detectWithConfig(bitmap, normalized, false)
        }.getOrElse { error ->
            if (normalized.runtime != AutoRuntime.GPU) throw error
            closeInterpreter()
            detectWithConfig(bitmap, normalized.copy(runtime = AutoRuntime.CPU), true)
        }
    }

    @Synchronized
    override fun close() {
        closeInterpreter()
    }

    private fun detectWithConfig(
        bitmap: Bitmap,
        config: AutoDetectorConfig,
        fallback: Boolean
    ): Result {
        val startedAt = SystemClock.elapsedRealtime()
        val model = getInterpreter(config)
        val inputTensor = model.getInputTensor(0)
        val outputTensor = model.getOutputTensor(0)
        val inputLayout = TensorLayout.fromInputShape(inputTensor.shape())
        val outputLayout = TensorLayout.fromOutputShape(outputTensor.shape())
        val preparedInput = prepareInput(bitmap, inputLayout, inputTensor)
        val preparedOutput = outputBufferFor(outputTensor)
        model.run(preparedInput.buffer, preparedOutput.buffer)
        preparedOutput.buffer.rewind()
        val detections = decodeOutput(
            output = preparedOutput,
            outputLayout = outputLayout,
            sourceWidth = bitmap.width,
            sourceHeight = bitmap.height,
            letterbox = preparedInput.letterbox
        )
        val suppressed = detections.suppressGlobalDuplicates().keepSingleTargetLabels()
        val filtered = AutoLabelClasses.all.mapNotNull { label ->
            suppressed
                .filter { it.labelKey == label.key }
                .maxByOrNull { it.confidence }
                ?.let { label.key to it.rect }
        }.toMap()
        return Result(
            boxes = filtered,
            detections = suppressed,
            latencyMs = SystemClock.elapsedRealtime() - startedAt,
            runtime = config.runtime,
            usedCpuFallback = fallback
        )
    }

    private fun getInterpreter(config: AutoDetectorConfig): Interpreter {
        holder?.takeIf { it.config == config }?.let { return it.interpreter }
        closeInterpreter()
        val delegate = createGpuDelegate(config)
        val options = Interpreter.Options().apply {
            if (delegate != null) {
                addDelegate(delegate)
            } else {
                setNumThreads(config.cpuThreads)
                setUseXNNPACK(true)
            }
        }
        val interpreter = Interpreter(readModelBuffer(config.assetPath), options)
        runCatching { warmUp(interpreter) }.onFailure {
            delegate?.close()
            interpreter.close()
            throw it
        }
        holder = InterpreterHolder(config, interpreter, delegate)
        return interpreter
    }

    private fun createGpuDelegate(config: AutoDetectorConfig): GpuDelegate? {
        if (config.runtime != AutoRuntime.GPU) return null
        val compatibilityList = CompatibilityList()
        return try {
            if (compatibilityList.isDelegateSupportedOnThisDevice) {
                GpuDelegate(compatibilityList.bestOptionsForThisDevice)
            } else {
                null
            }
        } finally {
            compatibilityList.close()
        }
    }

    private fun warmUp(interpreter: Interpreter) {
        val inputTensor = interpreter.getInputTensor(0)
        val outputTensor = interpreter.getOutputTensor(0)
        val input = tensorBufferFor(inputTensor, true)
        val output = tensorBufferFor(outputTensor, false)
        zeroFill(input.buffer)
        interpreter.run(input.buffer, output.buffer)
        input.buffer.rewind()
        output.buffer.rewind()
    }

    private fun readModelBuffer(assetPath: String): ByteBuffer {
        val bytes = runCatching {
            context.assets.open(assetPath).use { it.readBytes() }
        }.getOrElse {
            context.assets.open(AutoDetectorConfig.DEFAULT_MODEL_ASSET).use { it.readBytes() }
        }
        val buffer = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
        buffer.put(bytes)
        buffer.rewind()
        return buffer
    }

    private fun prepareInput(
        bitmap: Bitmap,
        layout: TensorLayout,
        tensor: Tensor
    ): PreparedInput {
        val inputBitmap = Bitmap.createBitmap(layout.width, layout.height, Bitmap.Config.ARGB_8888)
        val scale = min(
            layout.width.toFloat() / bitmap.width.toFloat(),
            layout.height.toFloat() / bitmap.height.toFloat()
        )
        val scaledWidth = bitmap.width * scale
        val scaledHeight = bitmap.height * scale
        val padX = (layout.width - scaledWidth) / 2f
        val padY = (layout.height - scaledHeight) / 2f
        val canvas = Canvas(inputBitmap)
        canvas.drawColor(LETTERBOX_COLOR)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        canvas.drawBitmap(
            bitmap,
            null,
            RectF(padX, padY, padX + scaledWidth, padY + scaledHeight),
            paint
        )
        val pixels = IntArray(layout.width * layout.height)
        inputBitmap.getPixels(pixels, 0, layout.width, 0, 0, layout.width, layout.height)
        inputBitmap.recycle()
        val buffer = inputBufferFor(tensor)
        buffer.buffer.clear()
        if (layout.channelsFirst) {
            for (channel in 0 until CHANNEL_COUNT) {
                for (pixel in pixels) {
                    buffer.put(pixel.channelValue(channel))
                }
            }
        } else {
            for (pixel in pixels) {
                buffer.put(pixel.channelValue(0))
                buffer.put(pixel.channelValue(1))
                buffer.put(pixel.channelValue(2))
            }
        }
        buffer.buffer.rewind()
        return PreparedInput(buffer.buffer, Letterbox(layout.width, layout.height, scale, padX, padY))
    }

    private fun decodeOutput(
        output: TensorBuffer,
        outputLayout: TensorLayout,
        sourceWidth: Int,
        sourceHeight: Int,
        letterbox: Letterbox
    ): List<Detection> {
        val rawDetections = mutableListOf<Detection>()
        val classCount = AutoLabelClasses.all.size
        repeat(outputLayout.anchorCount) { anchor ->
            val box = outputLayout.readBox(output, anchor)
            val classScores = outputLayout.readClassScores(output, anchor, classCount)
            val classIndex = classScores.indices.maxByOrNull { classScores[it] } ?: return@repeat
            val confidence = classScores[classIndex]
            if (confidence < CONFIDENCE_THRESHOLD) return@repeat
            val label = AutoLabelClasses.all.getOrNull(classIndex) ?: return@repeat
            box.toSourceRect(sourceWidth, sourceHeight, letterbox)?.let { rect ->
                rawDetections += Detection(label.key, confidence, rect)
            }
        }
        return rawDetections
            .groupBy { it.labelKey }
            .values
            .flatMap { it.nms() }
    }

    private fun TensorLayout.readBox(output: TensorBuffer, anchor: Int): ModelBox {
        return if (channelsFirst) {
            ModelBox(
                centerX = output.valueAt(0, 0, anchor),
                centerY = output.valueAt(0, 1, anchor),
                width = output.valueAt(0, 2, anchor),
                height = output.valueAt(0, 3, anchor)
            )
        } else {
            ModelBox(
                centerX = output.valueAt(0, anchor, 0),
                centerY = output.valueAt(0, anchor, 1),
                width = output.valueAt(0, anchor, 2),
                height = output.valueAt(0, anchor, 3)
            )
        }
    }

    private fun TensorLayout.readClassScores(
        output: TensorBuffer,
        anchor: Int,
        classCount: Int
    ): FloatArray {
        return FloatArray(classCount) { index ->
            if (channelsFirst) {
                output.valueAt(0, index + 4, anchor)
            } else {
                output.valueAt(0, anchor, index + 4)
            }
        }
    }

    private fun ModelBox.toSourceRect(
        sourceWidth: Int,
        sourceHeight: Int,
        letterbox: Letterbox
    ): Rect? {
        val normalized = centerX <= NORMALIZED_COORDINATE_LIMIT &&
            centerY <= NORMALIZED_COORDINATE_LIMIT &&
            width <= NORMALIZED_COORDINATE_LIMIT &&
            height <= NORMALIZED_COORDINATE_LIMIT
        val scaledCenterX = if (normalized) centerX * letterbox.width else centerX
        val scaledCenterY = if (normalized) centerY * letterbox.height else centerY
        val scaledWidth = if (normalized) width * letterbox.width else width
        val scaledHeight = if (normalized) height * letterbox.height else height
        val left = ((scaledCenterX - scaledWidth / 2f) - letterbox.padX) / letterbox.scale
        val top = ((scaledCenterY - scaledHeight / 2f) - letterbox.padY) / letterbox.scale
        val right = ((scaledCenterX + scaledWidth / 2f) - letterbox.padX) / letterbox.scale
        val bottom = ((scaledCenterY + scaledHeight / 2f) - letterbox.padY) / letterbox.scale
        val rect = Rect(
            left = left.coerceIn(0f, sourceWidth.toFloat()),
            top = top.coerceIn(0f, sourceHeight.toFloat()),
            right = right.coerceIn(0f, sourceWidth.toFloat()),
            bottom = bottom.coerceIn(0f, sourceHeight.toFloat())
        )
        if (rect.width < MIN_BOX_SIZE || rect.height < MIN_BOX_SIZE) return null
        return rect
    }

    private fun List<Detection>.nms(): List<Detection> {
        val sorted = sortedByDescending { it.confidence }.toMutableList()
        val kept = mutableListOf<Detection>()
        while (sorted.isNotEmpty()) {
            val current = sorted.removeAt(0)
            kept += current
            sorted.removeAll { current.rect.iou(it.rect) > NMS_IOU_THRESHOLD }
        }
        return kept
    }

    private fun List<Detection>.keepSingleTargetLabels(): List<Detection> {
        val grouped = groupBy { it.labelKey }
        return grouped.flatMap { (labelKey, detections) ->
            if (labelKey in MULTI_TARGET_LABELS) {
                detections
            } else {
                listOfNotNull(detections.maxByOrNull { it.confidence })
            }
        }.sortedByDescending { it.confidence }
    }

    private fun List<Detection>.suppressGlobalDuplicates(): List<Detection> {
        val kept = mutableListOf<Detection>()
        sortedByDescending { it.confidence }.forEach { candidate ->
            if (kept.none {
                    it.rect.isNearlySameAs(candidate.rect) ||
                        it.rect.iou(candidate.rect) > GLOBAL_DUPLICATE_IOU_THRESHOLD
                }
            ) {
                kept += candidate
            }
        }
        return kept
    }

    private fun Rect.isNearlySameAs(other: Rect): Boolean {
        val centerDistanceX = abs(center.x - other.center.x)
        val centerDistanceY = abs(center.y - other.center.y)
        val maxWidth = max(width, other.width).coerceAtLeast(1f)
        val maxHeight = max(height, other.height).coerceAtLeast(1f)
        val widthDelta = abs(width - other.width) / maxWidth
        val heightDelta = abs(height - other.height) / maxHeight
        return centerDistanceX <= maxWidth * DUPLICATE_CENTER_FRACTION &&
            centerDistanceY <= maxHeight * DUPLICATE_CENTER_FRACTION &&
            widthDelta <= DUPLICATE_SIZE_FRACTION &&
            heightDelta <= DUPLICATE_SIZE_FRACTION
    }

    private fun Rect.iou(other: Rect): Float {
        val left = max(this.left, other.left)
        val top = max(this.top, other.top)
        val right = min(this.right, other.right)
        val bottom = min(this.bottom, other.bottom)
        val intersection = max(0f, right - left) * max(0f, bottom - top)
        val union = this.width * this.height + other.width * other.height - intersection
        if (union <= 0f) return 0f
        return intersection / union
    }

    private fun inputBufferFor(tensor: Tensor): TensorBuffer {
        val current = inputBuffer
        val quantization = tensor.quantizationParams().toQuantization()
        if (current != null && current.matches(tensor.shape(), tensor.dataType(), quantization)) {
            return current
        }
        return tensorBufferFor(tensor, true).also { inputBuffer = it }
    }

    private fun outputBufferFor(tensor: Tensor): TensorBuffer {
        val current = outputBuffer
        val quantization = tensor.quantizationParams().toQuantization()
        if (current != null && current.matches(tensor.shape(), tensor.dataType(), quantization)) {
            return current
        }
        return tensorBufferFor(tensor, false).also { outputBuffer = it }
    }

    private fun tensorBufferFor(tensor: Tensor, input: Boolean): TensorBuffer {
        return TensorBuffer(
            shape = tensor.shape(),
            dataType = tensor.dataType(),
            quantization = tensor.quantizationParams().toQuantization(),
            buffer = ByteBuffer
                .allocateDirect(tensor.numBytes())
                .order(ByteOrder.nativeOrder()),
            input = input
        )
    }

    private fun Tensor.QuantizationParams.toQuantization(): Quantization {
        return Quantization(scale, zeroPoint)
    }

    private fun zeroFill(buffer: ByteBuffer) {
        buffer.clear()
        while (buffer.hasRemaining()) {
            buffer.put(0)
        }
        buffer.rewind()
    }

    private fun closeInterpreter() {
        inputBuffer = null
        outputBuffer = null
        holder?.delegate?.close()
        holder?.interpreter?.close()
        holder = null
    }

    private fun Int.channelValue(channel: Int): Float {
        val value = when (channel) {
            0 -> Color.red(this)
            1 -> Color.green(this)
            else -> Color.blue(this)
        }
        return value / 255f
    }

    private data class InterpreterHolder(
        val config: AutoDetectorConfig,
        val interpreter: Interpreter,
        val delegate: GpuDelegate?
    )

    private data class PreparedInput(
        val buffer: ByteBuffer,
        val letterbox: Letterbox
    )

    private data class Letterbox(
        val width: Int,
        val height: Int,
        val scale: Float,
        val padX: Float,
        val padY: Float
    )

    private data class ModelBox(
        val centerX: Float,
        val centerY: Float,
        val width: Float,
        val height: Float
    )

    private data class Quantization(
        val scale: Float,
        val zeroPoint: Int
    )

    private data class TensorBuffer(
        val shape: IntArray,
        val dataType: DataType,
        val quantization: Quantization,
        val buffer: ByteBuffer,
        val input: Boolean
    ) {
        fun matches(
            nextShape: IntArray,
            nextDataType: DataType,
            nextQuantization: Quantization
        ): Boolean {
            return shape.contentEquals(nextShape) &&
                dataType == nextDataType &&
                quantization == nextQuantization
        }

        fun put(value: Float) {
            when (dataType) {
                DataType.FLOAT32 -> buffer.putFloat(value)
                DataType.UINT8 -> buffer.put(value.quantizeUnsigned())
                DataType.INT8 -> buffer.put(value.quantizeSigned())
                else -> buffer.putFloat(value)
            }
        }

        fun valueAt(index0: Int, index1: Int, index2: Int): Float {
            val index = ((index0 * shape[1] * shape[2]) + (index1 * shape[2]) + index2) *
                dataType.bytes()
            return when (dataType) {
                DataType.FLOAT32 -> buffer.getFloat(index)
                DataType.UINT8 -> ((buffer.get(index).toInt() and 0xFF) - quantization.zeroPoint) *
                    quantization.scale
                DataType.INT8 -> (buffer.get(index).toInt() - quantization.zeroPoint) *
                    quantization.scale
                else -> buffer.getFloat(index)
            }
        }

        private fun Float.quantizeUnsigned(): Byte {
            val scale = quantization.scale.takeIf { it > 0f } ?: 1f
            val raw = (this / scale + quantization.zeroPoint).toInt()
            return raw.coerceIn(0, 255).toByte()
        }

        private fun Float.quantizeSigned(): Byte {
            val scale = quantization.scale.takeIf { it > 0f } ?: 1f
            val raw = (this / scale + quantization.zeroPoint).toInt()
            return raw.coerceIn(-128, 127).toByte()
        }
    }

    private data class TensorLayout(
        val width: Int,
        val height: Int,
        val channelsFirst: Boolean,
        val anchorCount: Int = 0
    ) {
        companion object {
            fun fromInputShape(shape: IntArray): TensorLayout {
                require(shape.size == 4) { "Unsupported input tensor shape" }
                return if (shape[1] == CHANNEL_COUNT) {
                    TensorLayout(width = shape[3], height = shape[2], channelsFirst = true)
                } else {
                    TensorLayout(width = shape[2], height = shape[1], channelsFirst = false)
                }
            }

            fun fromOutputShape(shape: IntArray): TensorLayout {
                require(shape.size == 3) { "Unsupported output tensor shape" }
                val channelsFirst = shape[1] == AutoLabelClasses.all.size + 4
                val anchorCount = if (channelsFirst) shape[2] else shape[1]
                return TensorLayout(
                    width = 0,
                    height = 0,
                    channelsFirst = channelsFirst,
                    anchorCount = anchorCount
                )
            }
        }
    }

    private companion object {
        const val CHANNEL_COUNT = 3
        val LETTERBOX_COLOR: Int = Color.rgb(114, 114, 114)
        const val CONFIDENCE_THRESHOLD = 0.25f
        const val NMS_IOU_THRESHOLD = 0.45f
        const val GLOBAL_DUPLICATE_IOU_THRESHOLD = 0.38f
        const val DUPLICATE_CENTER_FRACTION = 0.12f
        const val DUPLICATE_SIZE_FRACTION = 0.24f
        const val MIN_BOX_SIZE = 2f
        const val NORMALIZED_COORDINATE_LIMIT = 2f
        val MULTI_TARGET_LABELS = setOf(
            "question_list_button",
            "question_number",
            "question_number_answered",
            "question_number_unanswered",
            "question_number_current"
        )
    }
}

private fun DataType.bytes(): Int {
    return when (this) {
        DataType.FLOAT32 -> 4
        DataType.INT32 -> 4
        DataType.UINT8 -> 1
        DataType.INT8 -> 1
        DataType.INT64 -> 8
        DataType.BOOL -> 1
        else -> 4
    }
}
