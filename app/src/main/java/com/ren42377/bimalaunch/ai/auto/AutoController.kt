package com.ren42377.bimalaunch.ai.auto

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.geometry.Rect
import com.ren42377.bimalaunch.ai.chat.Attachment
import com.ren42377.bimalaunch.ai.chat.ChatController
import com.ren42377.bimalaunch.ai.chat.Message
import com.ren42377.bimalaunch.ai.chat.ProviderHttpException
import com.ren42377.bimalaunch.ai.chat.ProviderRequestContext
import com.ren42377.bimalaunch.ai.chat.Role
import com.ren42377.bimalaunch.ai.chat.StreamUpdate
import com.ren42377.bimalaunch.ai.chat.ToolCall
import com.ren42377.bimalaunch.ai.chat.ToolDefinition
import com.ren42377.bimalaunch.ai.chat.arr
import com.ren42377.bimalaunch.ai.chat.obj
import com.ren42377.bimalaunch.ai.chat.str
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

enum class AutoScrollPosition {
    TOP,
    MIDDLE,
    BOTTOM
}

data class AutoCapturedFrame(
    val bitmap: Bitmap,
    val overlayWidth: Float,
    val overlayHeight: Float
)

/**
 * WebView interaction contract implemented by [com.ren42377.bimalaunch.ui.exam.ExamWebViewScreen].
 * Keeps Auto detection, vision capture, scroll, touch clicks, and DOM scraping scoped strictly
 * to the active in-app exam WebView with zero extra Android permissions.
 */
interface AutoWebViewHost {
    suspend fun captureDetectorFrame(): AutoCapturedFrame?
    suspend fun captureVisionFrame(): AutoCapturedFrame?
    suspend fun clickAt(x: Float, y: Float): Boolean
    suspend fun scrollTo(position: AutoScrollPosition): Boolean
    suspend fun evaluateJavascript(script: String): String?
    fun userAgentString(): String?
    fun cookieForUrl(url: String): String?
}

/**
 * Coordinates persistent Auto settings, TFLite UI object detection, and the Stable,
 * Balance, and Fast Auto Play execution engines using BimaLaunch's dynamic AI providers.
 */
class AutoController(
    context: Context,
    private val chat: ChatController,
    private val scope: CoroutineScope
) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val detector = AutoModelDetector(appContext)
    private val ephemeralImages = ConcurrentHashMap<String, ByteArray>()
    private val autoApi = chat.createAutoProviderApi { att ->
        ephemeralImages[att.id] ?: ByteArray(0)
    }
    private val imageDownloadClient by lazy {
        chat.downloadHttpClient().newBuilder()
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(FAST_IMAGE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .readTimeout(FAST_IMAGE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .build()
    }

    private val mutableSettings = MutableStateFlow(loadSettings())
    val settings: StateFlow<AutoSettings> = mutableSettings.asStateFlow()

    val runtimeState = AutoRuntimeState()

    @Volatile
    var webViewHost: AutoWebViewHost? = null

    private var autoPlayJob: Job? = null
    private var autoExamContext: List<AutoExamScreenshot> = emptyList()

    private fun loadSettings(): AutoSettings {
        return AutoSettings(
            mode = AutoMode.fromId(prefs.getString(KEY_AUTO_MODE, null)),
            runtime = AutoRuntime.fromId(prefs.getString(KEY_RUNTIME, null)),
            cpuThreads = AutoDetectorConfig.normalizeThreads(
                prefs.getInt(KEY_CPU_THREADS, AutoDetectorConfig.DEFAULT_CPU_THREADS)
            ),
            visionModel = AutoModelRef(
                providerId = prefs.getString(KEY_VISION_PROVIDER_ID, "").orEmpty(),
                modelId = prefs.getString(KEY_VISION_MODEL_ID, "").orEmpty(),
                effort = prefs.getString(KEY_VISION_EFFORT, null)?.takeIf { it.isNotBlank() }
            ),
            answerModel = AutoModelRef(
                providerId = prefs.getString(KEY_ANSWER_PROVIDER_ID, "").orEmpty(),
                modelId = prefs.getString(KEY_ANSWER_MODEL_ID, "").orEmpty(),
                effort = prefs.getString(KEY_ANSWER_EFFORT, null)?.takeIf { it.isNotBlank() }
            )
        )
    }

    private fun updateSettings(transform: (AutoSettings) -> AutoSettings) {
        val next = transform(mutableSettings.value)
        mutableSettings.value = next
        prefs.edit()
            .putString(KEY_AUTO_MODE, next.mode.id)
            .putString(KEY_RUNTIME, next.runtime.id)
            .putInt(KEY_CPU_THREADS, AutoDetectorConfig.normalizeThreads(next.cpuThreads))
            .putString(KEY_VISION_PROVIDER_ID, next.visionModel.providerId)
            .putString(KEY_VISION_MODEL_ID, next.visionModel.modelId)
            .putString(KEY_VISION_EFFORT, next.visionModel.effort)
            .putString(KEY_ANSWER_PROVIDER_ID, next.answerModel.providerId)
            .putString(KEY_ANSWER_MODEL_ID, next.answerModel.modelId)
            .putString(KEY_ANSWER_EFFORT, next.answerModel.effort)
            .apply()
    }

    fun setAutoMode(mode: AutoMode, safeMode: Boolean = false) {
        if (!mode.isAvailable(safeMode)) return
        updateSettings { it.copy(mode = mode) }
    }

    fun isModeBlocked(safeMode: Boolean): Boolean =
        !settings.value.mode.isAvailable(safeMode)

    fun setRuntime(runtime: AutoRuntime) {
        updateSettings { it.copy(runtime = runtime) }
    }

    fun setCpuThreads(threads: Int) {
        val normalized = AutoDetectorConfig.normalizeThreads(threads)
        updateSettings { it.copy(cpuThreads = normalized) }
    }

    fun setVisionModel(providerId: String, modelId: String, effort: String? = null) {
        updateModelRef(
            providerId = providerId,
            modelId = modelId,
            requestedEffort = effort,
            current = settings.value.visionModel,
            options = availableVisionModels()
        ) { nextRef -> copy(visionModel = nextRef) }
    }

    fun setAnswerModel(providerId: String, modelId: String, effort: String? = null) {
        updateModelRef(
            providerId = providerId,
            modelId = modelId,
            requestedEffort = effort,
            current = settings.value.answerModel,
            options = availableAnswerModels()
        ) { nextRef -> copy(answerModel = nextRef) }
    }

    fun setVisionEffort(effort: String) {
        val resolved = resolvedVisionModel() ?: return
        if (effort !in resolved.model.efforts) return
        updateSettings {
            it.copy(
                visionModel = AutoModelRef(
                    providerId = resolved.provider.id,
                    modelId = resolved.model.id,
                    effort = effort
                )
            )
        }
    }

    fun setAnswerEffort(effort: String) {
        val resolved = resolvedAnswerModel() ?: return
        if (effort !in resolved.model.efforts) return
        updateSettings {
            it.copy(
                answerModel = AutoModelRef(
                    providerId = resolved.provider.id,
                    modelId = resolved.model.id,
                    effort = effort
                )
            )
        }
    }

    private fun updateModelRef(
        providerId: String,
        modelId: String,
        requestedEffort: String?,
        current: AutoModelRef,
        options: List<AutoModelOption>,
        apply: AutoSettings.(AutoModelRef) -> AutoSettings
    ) {
        val candidate = options.firstOrNull {
            it.provider.id == providerId && it.model.id == modelId
        }
        val preserved = if (current.providerId == providerId && current.modelId == modelId) {
            current.effort
        } else {
            null
        }
        val nextEffort = candidate?.model?.effectiveEffort(requestedEffort ?: preserved)
            ?: (requestedEffort ?: preserved)
        val nextRef = AutoModelRef(providerId = providerId, modelId = modelId, effort = nextEffort)
        updateSettings { it.apply(nextRef) }
    }

    fun availableVisionModels(): List<AutoModelOption> =
        AutoModelResolver.availableVisionModels(chat.state.value, chat::hasCredentials)

    fun availableAnswerModels(): List<AutoModelOption> =
        AutoModelResolver.availableAnswerModels(chat.state.value, chat::hasCredentials)

    fun resolvedVisionModel(): AutoModelOption? =
        AutoModelResolver.resolveVisionModel(
            preferred = settings.value.visionModel,
            chatState = chat.state.value,
            hasCredentials = chat::hasCredentials
        )

    fun resolvedAnswerModel(): AutoModelOption? =
        AutoModelResolver.resolveAnswerModel(
            preferred = settings.value.answerModel,
            chatState = chat.state.value,
            hasCredentials = chat::hasCredentials
        )

    fun requestManualDetect() {
        runtimeState.requestManualDetect()
    }

    fun setAlwaysOn(enabled: Boolean) {
        runtimeState.setAlwaysOn(enabled)
    }

    fun setDrawBox(enabled: Boolean) {
        runtimeState.setDrawBox(enabled)
    }

    fun toggleAutoPlay(safeMode: Boolean = false) {
        if (runtimeState.autoPlayRunning) {
            stopAutoPlay()
        } else {
            startAutoPlay(safeMode = safeMode)
        }
    }

    fun isAutoEnabled(): Boolean =
        isAutoFeatureActive(chat.state.value.providers, chat::hasCredentials)

    fun startAutoPlay(safeMode: Boolean = false) {
        if (autoPlayJob?.isActive == true || runtimeState.autoPlayRunning) return
        if (!isAutoEnabled()) {
            runtimeState.markError("Hubungkan penyedia AI selain OpenCode untuk mengaktifkan Auto")
            runtimeState.markAutoError()
            return
        }
        val mode = settings.value.mode
        if (!mode.isAvailable(safeMode)) {
            runtimeState.markError("Mode Fast dinonaktifkan saat Safe Mode aktif")
            runtimeState.markAutoError()
            return
        }
        autoPlayJob?.cancel()
        runtimeState.clearAutoLogs()
        runtimeState.clearAutoPreview()
        resetAutoContext()
        runtimeState.appendAutoLog("Auto dimulai")
        runtimeState.updateAutoPlayRunning(true)

        autoPlayJob = scope.launch {
            try {
                when (mode) {
                    AutoMode.STABLE -> runStableLoop()
                    AutoMode.BALANCE -> runBalanceLoop()
                    AutoMode.FAST -> {
                        if (safeMode) {
                            stopWithErrorLog("Stop: Mode Fast dinonaktifkan saat Safe Mode aktif")
                            return@launch
                        }
                        runFastRun(safeMode)
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                val msg = error.message?.takeIf { it.isNotBlank() } ?: "Terjadi kesalahan Auto"
                stopWithErrorLog("Stop: $msg")
            } finally {
                if (runtimeState.autoPlayRunning) {
                    runtimeState.updateAutoPlayRunning(false)
                }
                resetAutoContext()
            }
        }
    }

    fun stopAutoPlay() {
        autoPlayJob?.cancel()
        autoPlayJob = null
        resetAutoContext()
        if (runtimeState.autoPlayRunning) {
            runtimeState.appendAutoLog("Auto dijeda")
            runtimeState.updateAutoPlayRunning(false)
        }
    }

    fun stopAll() {
        stopAutoPlay()
        runtimeState.setAlwaysOn(false)
        runtimeState.setDrawBox(false)
        runtimeState.clearDetections()
        runtimeState.clearAutoPreview()
    }

    fun closeDetector() {
        runCatching { detector.close() }
    }

    /**
     * Runs TFLite UI detection on [frame], scales all rectangles to [frame] overlay bounds,
     * recycles the bitmap, and optionally updates [runtimeState].
     */
    suspend fun detectFrame(
        frame: AutoCapturedFrame,
        updateOverlayState: Boolean = true
    ): Result<AutoModelDetector.Result> {
        val bitmapWidth = frame.bitmap.width.toFloat().coerceAtLeast(1f)
        val bitmapHeight = frame.bitmap.height.toFloat().coerceAtLeast(1f)
        val overlayWidth = frame.overlayWidth.takeIf { it > 0f } ?: bitmapWidth
        val overlayHeight = frame.overlayHeight.takeIf { it > 0f } ?: bitmapHeight
        val config = settings.value.detectorConfig()

        val result = try {
            runCatching {
                withContext(Dispatchers.Default) {
                    detector.detect(frame.bitmap, config)
                }
            }
        } finally {
            frame.bitmap.recycle()
        }

        return result.map { detection ->
            if (detection.usedCpuFallback) {
                setRuntime(AutoRuntime.CPU)
            }
            val scaledDetections = detection.detections.map { item ->
                item.copy(
                    rect = item.rect.scaleToOverlay(
                        bitmapWidth = bitmapWidth,
                        bitmapHeight = bitmapHeight,
                        overlayWidth = overlayWidth,
                        overlayHeight = overlayHeight
                    )
                )
            }
            val scaledBoxes = detection.boxes.mapValues { (_, rect) ->
                rect.scaleToOverlay(
                    bitmapWidth = bitmapWidth,
                    bitmapHeight = bitmapHeight,
                    overlayWidth = overlayWidth,
                    overlayHeight = overlayHeight
                )
            }
            if (updateOverlayState) {
                runtimeState.applyModelDetection(
                    detections = scaledDetections,
                    latencyMs = detection.latencyMs,
                    runtime = detection.runtime
                )
            }
            detection.copy(boxes = scaledBoxes, detections = scaledDetections)
        }
    }

    private suspend fun runStableLoop() {
        while (coroutineContextActive()) {
            val visionOpt = resolvedVisionModel()
            val answerOpt = resolvedAnswerModel()
            if (visionOpt == null || !visionOpt.model.supportsImages) {
                stopWithErrorLog("Stop: Model Vision tidak tersedia")
                return
            }
            if (answerOpt == null) {
                stopWithErrorLog("Stop: Model Jawaban tidak tersedia")
                return
            }

            runtimeState.appendAutoLog("Capture: atas, tengah, bawah")
            val screenshots = captureScrollScreenshots(stopWhenComplete = false)
            if (screenshots == null) {
                stopWithErrorLog("Stop: gagal mengambil screenshot WebView")
                return
            }
            autoExamContext = screenshots
            runtimeState.updateAutoScreenshotStatuses(screenshots.map { it.toStatus() })

            var preview: AutoPreview? = null
            var answered = false
            for (retry in 0..AUTO_MAX_VISION_RETRIES) {
                currentCoroutineContext().ensureActive()
                runtimeState.appendAutoLog(
                    if (retry == 0) "Vision: membaca soal" else "Retry vision ($retry/$AUTO_MAX_VISION_RETRIES)"
                )
                val nextPreview = requestVisionPreview(visionOpt, screenshots, retry)
                if (nextPreview == null) {
                    if (retry == AUTO_MAX_VISION_RETRIES) {
                        stopWithErrorLog("Stop: Vision tidak mengembalikan JSON")
                        return
                    }
                    continue
                }
                preview = nextPreview
                runtimeState.updateAutoPreview(nextPreview)
                runtimeState.appendAutoLog("Preview diperbarui")

                val clearPreview = nextPreview.notes.lineSequence().firstOrNull() ==
                    AutoParsers.AUTO_PREVIEW_CLEAR_MARKER
                if (!clearPreview) {
                    if (retry == AUTO_MAX_VISION_RETRIES) {
                        stopWithErrorLog("Stop: preview soal belum jelas")
                        return
                    }
                    continue
                }

                runtimeState.appendAutoLog("Answer: menganalisis soal")
                val decision = requestAnswerDecision(answerOpt, nextPreview, screenshots)
                if (decision == null) {
                    stopWithErrorLog("Stop: JSON jawaban tidak valid")
                    return
                }
                if (decision.action == "retry_vision") {
                    if (retry == AUTO_MAX_VISION_RETRIES) {
                        stopWithErrorLog("Stop: preview masih belum jelas setelah retry")
                        return
                    }
                    continue
                }
                if (decision.action == "stop" || decision.confidence < AUTO_CONFIDENCE_THRESHOLD) {
                    stopWithErrorLog("Stop: jawaban kurang yakin")
                    return
                }
                val option = decision.option.orEmpty().lowercase()
                if (option !in AutoParsers.VALID_OPTIONS) {
                    stopWithErrorLog("Stop: opsi jawaban tidak ditemukan")
                    return
                }
                if (!clickOptionAndAdvance(option, preferBottomNext = true)) {
                    return
                }
                answered = true
                break
            }

            if (!answered || preview == null) {
                return
            }
            runtimeState.clearAutoPreview()
            resetAutoContext()
            delay(AUTO_STEP_DELAY_MS)
        }
    }

    private suspend fun runBalanceLoop() {
        while (coroutineContextActive()) {
            val visionOpt = resolvedVisionModel()
            if (visionOpt == null || !visionOpt.model.supportsImages) {
                stopWithErrorLog("Stop: Model Vision tidak tersedia")
                return
            }

            runtimeState.appendAutoLog("Balance: capture konteks")
            val screenshots = captureScrollScreenshots(stopWhenComplete = true)
            if (screenshots == null) {
                stopWithErrorLog("Stop: gagal mengambil konteks WebView")
                return
            }
            autoExamContext = screenshots
            runtimeState.updateAutoScreenshotStatuses(screenshots.map { it.toStatus() })

            runtimeState.appendAutoLog("Balance: menjawab soal")
            val decision = requestBalanceDecision(visionOpt, screenshots)
            if (decision == null) {
                stopWithErrorLog("Stop: respons Balance tidak valid")
                return
            }
            if (decision.action == "retry_vision") {
                stopWithErrorLog("Stop: Balance meminta ulang gambar")
                return
            }
            if (decision.action == "stop" || decision.confidence < AUTO_CONFIDENCE_THRESHOLD) {
                stopWithErrorLog("Stop: jawaban kurang yakin")
                return
            }
            val option = decision.option.orEmpty().lowercase()
            if (option !in AutoParsers.VALID_OPTIONS) {
                stopWithErrorLog("Stop: opsi tidak valid")
                return
            }
            if (!clickOptionAndAdvance(option, preferBottomNext = false)) {
                return
            }
            runtimeState.clearAutoPreview()
            resetAutoContext()
            delay(AUTO_STEP_DELAY_MS)
        }
    }

    private suspend fun runFastRun(safeMode: Boolean) {
        if (safeMode) {
            stopWithErrorLog("Stop: Mode Fast dinonaktifkan saat Safe Mode aktif")
            return
        }
        val visionOpt = resolvedVisionModel()
        if (visionOpt == null || !visionOpt.model.supportsImages) {
            stopWithErrorLog("Stop: Model Vision untuk Fast mode tidak tersedia")
            return
        }
        val host = webViewHost
        if (host == null) {
            stopWithErrorLog("Stop: WebView ujian belum siap")
            return
        }

        runtimeState.appendAutoLog("Fast: mengambil daftar soal")
        val rawScriptResult = host.evaluateJavascript(AutoParsers.FAST_AUTO_SCRAPE_SCRIPT)
        val scraped = AutoParsers.decodeEvaluatedText(rawScriptResult).trim()
        if (scraped.isBlank() || scraped == "NOT_TEST_PAGE" || scraped.startsWith("ERROR:")) {
            stopWithErrorLog("Stop: halaman soal Bimasoft tidak terdeteksi")
            return
        }

        val imageRefs = AutoParsers.fastAutoImageRefsFromScrape(scraped)
        val imageAttachments = downloadFastImages(host, imageRefs)
        val batches = AutoParsers.fastAutoBatchesFromScrape(scraped)
        if (batches.isEmpty()) {
            stopWithErrorLog("Stop: data soal JSON kosong")
            return
        }

        runtimeState.appendAutoLog("Fast: menjawab ${batches.size} batch")
        val semaphore = Semaphore(FAST_AUTO_MAX_PARALLEL_REQUESTS)
        val batchAnswers = coroutineScope {
            batches.map { batch ->
                async {
                    semaphore.withPermit {
                        val batchImgs = imageAttachments.filter { it.ref.imageKey in batch.imageKeys }
                        val rawAnswers = requestFastBatchWithRetry(visionOpt, batch, batchImgs)
                        val validated = rawAnswers?.let {
                            AutoParsers.validateFastAutoBatchAnswers(batch, it)
                        } ?: error("Batch ${batch.index} tidak lengkap")
                        runtimeState.appendAutoLog("Fast: batch ${batch.index}/${batches.size} siap")
                        batch.index to validated
                    }
                }
            }.awaitAll()
        }

        val merged = batchAnswers
            .sortedBy { it.first }
            .flatMap { it.second }
            .sortedBy { it.number }

        for (answer in merged) {
            currentCoroutineContext().ensureActive()
            runtimeState.appendAutoLog("Fast: terapkan no ${answer.number} -> ${answer.option.uppercase()}")
            val optionClicked = clickDirectAutoTarget(answer.option)
            if (!optionClicked) {
                stopWithErrorLog("Stop: tombol opsi ${answer.option.uppercase()} tidak ditemukan")
                return
            }
            delay(AUTO_AFTER_ANSWER_DELAY_MS)
            val nextClicked = clickDirectAutoNext()
            if (!nextClicked) {
                stopWithErrorLog("Stop: tombol Next tidak ditemukan")
                return
            }
            runtimeState.appendAutoLog("Next diklik")
            runtimeState.clearAutoPreview()
            resetAutoContext()
            delay(AUTO_STEP_DELAY_MS)
        }

        runtimeState.appendAutoLog("Fast: selesai (${merged.size} soal)")
        runtimeState.updateAutoPlayRunning(false)
    }

    private suspend fun clickOptionAndAdvance(
        option: String,
        preferBottomNext: Boolean
    ): Boolean {
        val optionTarget = findAutoTarget(option)
        if (optionTarget == null) {
            stopWithErrorLog("Stop: target opsi ${option.uppercase()} tidak ditemukan")
            return false
        }
        runtimeState.appendAutoLog("Jawaban: ${option.uppercase()}")
        if (!clickStoredAutoTarget(optionTarget)) {
            stopWithErrorLog("Stop: gagal mengetuk opsi ${option.uppercase()}")
            return false
        }
        delay(AUTO_AFTER_ANSWER_DELAY_MS)

        val nextTarget = if (preferBottomNext) {
            findAutoTarget("button_next", preferredScreenshot = "screenshot_3")
        } else {
            findAutoTarget("button_next", preferredScreenshot = "screenshot_3")
                ?: findAutoTarget("button_next")
        }
        if (nextTarget == null) {
            stopWithErrorLog("Stop: tombol Next tidak ditemukan")
            return false
        }
        if (!clickStoredAutoTarget(nextTarget)) {
            stopWithErrorLog("Stop: gagal mengetuk tombol Next")
            return false
        }
        runtimeState.appendAutoLog("Next diklik")
        return true
    }

    private suspend fun captureScrollScreenshots(
        stopWhenComplete: Boolean
    ): List<AutoExamScreenshot>? {
        val host = webViewHost ?: return null
        val positions = listOf(
            "screenshot_1" to AutoScrollPosition.TOP,
            "screenshot_2" to AutoScrollPosition.MIDDLE,
            "screenshot_3" to AutoScrollPosition.BOTTOM
        )
        val collected = mutableListOf<AutoExamScreenshot>()
        for ((index, entry) in positions.withIndex()) {
            currentCoroutineContext().ensureActive()
            val (name, pos) = entry
            if (!host.scrollTo(pos)) return null
            delay(AUTO_CONTEXT_SCROLL_SETTLE_MS)
            val shot = captureSingleExamScreenshot(host, name, pos) ?: return null
            collected += shot
            if (stopWhenComplete && hasCompleteAutoLabels(shot)) {
                return listOf(shot)
            }
            if (index == positions.lastIndex) {
                return collected
            }
        }
        return collected
    }

    private suspend fun captureSingleExamScreenshot(
        host: AutoWebViewHost,
        name: String,
        position: AutoScrollPosition
    ): AutoExamScreenshot? {
        val frame = host.captureVisionFrame() ?: return null
        val jpegBytes = try {
            withContext(Dispatchers.Default) {
                val out = ByteArrayOutputStream()
                frame.bitmap.compress(Bitmap.CompressFormat.JPEG, VISION_JPEG_QUALITY, out)
                out.toByteArray()
            }
        } catch (error: Exception) {
            frame.bitmap.recycle()
            throw error
        }

        // Run detection on the same bitmap (detectFrame recycles frame.bitmap in finally).
        val detectedResult = detectFrame(frame, updateOverlayState = true).getOrNull() ?: return null
        val attachment = registerEphemeralImage(name = "$name.jpg", mime = "image/jpeg", bytes = jpegBytes)
        val targets = detectedResult.detections.map { item ->
            AutoScreenTarget(
                screenshotName = name,
                position = position,
                labelKey = item.labelKey,
                confidence = item.confidence,
                rect = item.rect
            )
        }.ifEmpty {
            detectedResult.boxes.map { (label, rect) ->
                AutoScreenTarget(
                    screenshotName = name,
                    position = position,
                    labelKey = label,
                    confidence = 0f,
                    rect = rect
                )
            }
        }
        return AutoExamScreenshot(
            name = name,
            position = position,
            attachment = attachment,
            targets = targets
        )
    }

    private suspend fun requestVisionPreview(
        visionOpt: AutoModelOption,
        screenshots: List<AutoExamScreenshot>,
        retryCount: Int
    ): AutoPreview? {
        val prompt = AutoParsers.autoVisionPrompt(autoScreenshotsStatusJson(screenshots), retryCount)
        val message = Message(
            role = Role.User,
            text = prompt,
            attachments = screenshots.map { it.attachment }
        )
        val response = executeOneShot(
            option = visionOpt,
            systemPrompt = AutoParsers.AUTO_VISION_SYSTEM_PROMPT,
            messages = listOf(message),
            tools = emptyList(),
            conversationId = "auto-vision"
        )
        val visibleTargets = screenshots.flatMap { it.labels }.distinct()
        val missingTargets = AUTO_EXPECTED_LABELS.filterNot { it in visibleTargets }
        return AutoParsers.parseAutoVisionPreview(
            text = response.text,
            visibleTargets = visibleTargets,
            missingTargets = missingTargets
        )
    }

    private suspend fun requestAnswerDecision(
        answerOpt: AutoModelOption,
        preview: AutoPreview,
        screenshots: List<AutoExamScreenshot>
    ): AutoDecisionAnswer? {
        val supportsTools = answerOpt.model.supportsTools
        val prompt = AutoParsers.autoAnswerPrompt(
            preview = preview,
            targetsJson = autoTargetsJson(screenshots),
            supportsTools = supportsTools
        )
        val tools = if (supportsTools) autoAnswerTools(includeRetryVision = true) else emptyList()
        val response = executeOneShot(
            option = answerOpt,
            systemPrompt = AutoParsers.AUTO_ANSWER_SYSTEM_PROMPT,
            messages = listOf(Message(role = Role.User, text = prompt)),
            tools = tools,
            conversationId = "auto-answer"
        )
        val toolCall = response.calls.firstOrNull()
        if (toolCall != null) {
            return decisionFromToolCall(toolCall)
        }
        return AutoParsers.parseAutoAnswerDecision(response.text)
    }

    private suspend fun requestBalanceDecision(
        visionOpt: AutoModelOption,
        screenshots: List<AutoExamScreenshot>
    ): AutoDecisionAnswer? {
        val supportsTools = visionOpt.model.supportsTools
        val prompt = AutoParsers.balanceAutoPrompt(
            screenshotsStatusJson = autoScreenshotsStatusJson(screenshots),
            supportsTools = supportsTools
        )
        val tools = if (supportsTools) autoAnswerTools(includeRetryVision = false) else emptyList()
        val message = Message(
            role = Role.User,
            text = prompt,
            attachments = screenshots.map { it.attachment }
        )
        val response = executeOneShot(
            option = visionOpt,
            systemPrompt = AutoParsers.AUTO_BALANCE_SYSTEM_PROMPT,
            messages = listOf(message),
            tools = tools,
            conversationId = "auto-balance"
        )
        val toolCall = response.calls.firstOrNull()
        if (toolCall != null) {
            return decisionFromToolCall(toolCall)
        }
        return AutoParsers.parseAutoAnswerDecision(response.text)
    }

    private suspend fun requestFastBatchWithRetry(
        visionOpt: AutoModelOption,
        batch: FastAutoBatch,
        images: List<FastAutoImageAttachment>
    ): List<FastAutoAnswer>? {
        var previousOutput: String? = null
        for (attempt in 0..FAST_AUTO_BATCH_RETRY_LIMIT) {
            currentCoroutineContext().ensureActive()
            val prompt = if (attempt == 0) {
                AutoParsers.fastAutoPrompt(
                    questionJson = batch.questionJson,
                    imageRefs = images.map { it.ref },
                    questionNumbers = batch.questionNumbers
                )
            } else {
                AutoParsers.fastAutoRepairPrompt(
                    questionJson = batch.questionJson,
                    previousOutput = previousOutput.orEmpty(),
                    questionNumbers = batch.questionNumbers
                )
            }
            val message = Message(
                role = Role.User,
                text = prompt,
                attachments = images.map { it.attachment }
            )
            val response = executeOneShot(
                option = visionOpt,
                systemPrompt = AutoParsers.AUTO_FAST_SYSTEM_PROMPT,
                messages = listOf(message),
                tools = emptyList(),
                conversationId = "auto-fast-batch-${batch.index}"
            )
            val parsed = AutoParsers.parseFastAutoAnswers(response.text)
            if (parsed.isNotEmpty() && AutoParsers.validateFastAutoBatchAnswers(batch, parsed) != null) {
                return parsed
            }
            previousOutput = response.text
        }
        return null
    }

    private suspend fun executeOneShot(
        option: AutoModelOption,
        systemPrompt: String,
        messages: List<Message>,
        tools: List<ToolDefinition>,
        conversationId: String
    ): Message {
        val resolved = option.toResolvedModel()

        suspend fun runOnce(forceRefresh: Boolean): Message {
            val requestContext: ProviderRequestContext = chat.resolveAutoRequestContext(
                provider = option.provider,
                conversationId = conversationId,
                forceRefresh = forceRefresh,
                systemPromptOverride = systemPrompt
            )
            var doneMessage: Message? = null
            autoApi.stream(resolved, requestContext, messages, tools).collect { update ->
                when (update) {
                    is StreamUpdate.Thinking -> {
                        val snippet = update.value.replace(Regex("\\s+"), " ").trim()
                        if (snippet.isNotBlank()) runtimeState.appendAutoLog(snippet.take(AUTO_LOG_TEXT_LIMIT))
                    }
                    is StreamUpdate.Text -> {
                        val snippet = update.value.replace(Regex("\\s+"), " ").trim()
                        if (snippet.isNotBlank()) runtimeState.appendAutoLog(snippet.take(AUTO_LOG_TEXT_LIMIT))
                    }
                    is StreamUpdate.Done -> {
                        doneMessage = update.message
                    }
                }
            }
            return checkNotNull(doneMessage) { "Respons Auto kosong sebelum selesai" }
        }

        return try {
            runOnce(forceRefresh = false)
        } catch (httpError: ProviderHttpException) {
            if (httpError.statusCode == 401 &&
                option.provider.protocol.authType == com.ren42377.bimalaunch.ai.chat.ProviderAuthType.OAuth
            ) {
                runOnce(forceRefresh = true)
            } else {
                throw httpError
            }
        }
    }

    private suspend fun downloadFastImages(
        host: AutoWebViewHost,
        refs: List<FastAutoImageRef>
    ): List<FastAutoImageAttachment> {
        if (refs.isEmpty()) return emptyList()
        runtimeState.appendAutoLog("Fast: mengunduh ${refs.size} gambar")
        val ua = host.userAgentString()
        val semaphore = Semaphore(4)
        return coroutineScope {
            refs.map { ref ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        val cookie = runCatching {
                            withContext(Dispatchers.Main.immediate) { host.cookieForUrl(ref.url) }
                        }.getOrNull()
                        val downloaded = downloadSingleImage(ref.url, ua, cookie) ?: return@withPermit null
                        val attachment = registerEphemeralImage(
                            name = "${ref.imageKey}.jpg",
                            mime = downloaded.first,
                            bytes = downloaded.second
                        )
                        FastAutoImageAttachment(ref, attachment)
                    }
                }
            }.awaitAll().filterNotNull()
        }
    }

    private fun downloadSingleImage(
        url: String,
        userAgent: String?,
        cookie: String?
    ): Pair<String, ByteArray>? {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return null
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "image/*,*/*;q=0.8")
                .apply {
                    if (!userAgent.isNullOrBlank()) header("User-Agent", userAgent)
                    if (!cookie.isNullOrBlank()) header("Cookie", cookie)
                }
                .build()
            imageDownloadClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@runCatching null
                val bytes = res.body?.bytes() ?: return@runCatching null
                if (bytes.isEmpty() || bytes.size > MAX_IMAGE_DOWNLOAD_BYTES) return@runCatching null
                val rawType = res.header("Content-Type")?.substringBefore(';')?.trim()?.lowercase()
                val mime = when {
                    rawType in SUPPORTED_IMAGE_MIMES -> rawType!!
                    url.lowercase().endsWith(".png") -> "image/png"
                    url.lowercase().endsWith(".webp") -> "image/webp"
                    url.lowercase().endsWith(".gif") -> "image/gif"
                    else -> "image/jpeg"
                }
                mime to bytes
            }
        }.getOrNull()
    }

    private suspend fun clickDirectAutoTarget(labelKey: String): Boolean {
        val stored = findAutoTarget(labelKey)
        if (stored != null) {
            return clickStoredAutoTarget(stored)
        }
        return clickLabelWithScrollRetry(
            labelKey = labelKey,
            positions = listOf(AutoScrollPosition.MIDDLE, AutoScrollPosition.BOTTOM),
            delayMs = AUTO_FAST_TARGET_SETTLE_MS
        )
    }

    private suspend fun clickDirectAutoNext(): Boolean {
        val stored = findAutoTarget("button_next", preferredScreenshot = "screenshot_3")
            ?: findAutoTarget("button_next")
        if (stored != null) {
            return clickStoredAutoTarget(stored)
        }
        val host = webViewHost ?: return false
        if (host.scrollTo(AutoScrollPosition.BOTTOM)) {
            delay(AUTO_RETRY_DETECTION_DELAY_MS)
        }
        return clickLabelWithScrollRetry(
            labelKey = "button_next",
            positions = listOf(
                AutoScrollPosition.MIDDLE,
                AutoScrollPosition.BOTTOM,
                AutoScrollPosition.TOP
            ),
            delayMs = AUTO_RETRY_DETECTION_DELAY_MS
        )
    }

    private suspend fun clickLabelWithScrollRetry(
        labelKey: String,
        positions: List<AutoScrollPosition>,
        delayMs: Long
    ): Boolean {
        val host = webViewHost ?: return false
        val immediateFrame = host.captureDetectorFrame()
        if (immediateFrame != null) {
            val detection = detectFrame(immediateFrame, updateOverlayState = true).getOrNull()
            val target = detection?.detections?.firstOrNull { it.labelKey == labelKey }
            if (target != null) {
                return host.clickAt(target.rect.center.x, target.rect.center.y)
            }
        }
        for (position in positions) {
            currentCoroutineContext().ensureActive()
            runtimeState.appendAutoLog("Retry scroll ${position.name.lowercase()} untuk $labelKey")
            if (!host.scrollTo(position)) continue
            delay(delayMs)
            val frame = host.captureDetectorFrame() ?: continue
            val detection = detectFrame(frame, updateOverlayState = true).getOrNull() ?: continue
            val target = detection.detections.firstOrNull { it.labelKey == labelKey }
            if (target != null) {
                return host.clickAt(target.rect.center.x, target.rect.center.y)
            }
        }
        return false
    }

    private suspend fun clickStoredAutoTarget(target: AutoScreenTarget): Boolean {
        val host = webViewHost ?: return false
        if (!host.scrollTo(target.position)) return false
        delay(AUTO_CLICK_DELAY_MS)
        return host.clickAt(target.rect.center.x, target.rect.center.y)
    }

    private fun findAutoTarget(
        labelKey: String,
        preferredScreenshot: String? = null
    ): AutoScreenTarget? {
        return autoExamContext
            .flatMap { it.targets }
            .filter { it.labelKey == labelKey }
            .filter { preferredScreenshot == null || it.screenshotName == preferredScreenshot }
            .sortedWith(
                compareByDescending<AutoScreenTarget> { positionPriority(it.position) }
                    .thenByDescending { it.confidence }
            )
            .firstOrNull()
    }

    private fun decisionFromToolCall(call: ToolCall): AutoDecisionAnswer {
        val args = call.arguments
        return when (call.name) {
            SELECT_AUTO_ANSWER -> {
                val option = (args["option"] as? JsonPrimitive)?.contentOrNull?.lowercase()
                val confidence = (args["confidence"] as? JsonPrimitive)?.doubleOrNull?.toFloat() ?: 1f
                val reason = (args["reason"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                AutoDecisionAnswer(
                    action = "answer",
                    option = option,
                    confidence = confidence,
                    reason = reason
                )
            }
            RETRY_AUTO_VISION -> {
                val reason = (args["reason"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                AutoDecisionAnswer(
                    action = "retry_vision",
                    option = null,
                    confidence = 0f,
                    reason = reason
                )
            }
            else -> AutoDecisionAnswer(action = "stop", option = null, confidence = 0f, reason = "unknown_tool")
        }
    }

    private fun autoAnswerTools(includeRetryVision: Boolean): List<ToolDefinition> = buildList {
        add(
            ToolDefinition(
                name = SELECT_AUTO_ANSWER,
                description = "Select one multiple-choice answer option",
                schema = obj(
                    "type" to str("object"),
                    "properties" to obj(
                        "option" to obj(
                            "type" to str("string"),
                            "enum" to arr(str("a"), str("b"), str("c"), str("d"), str("e"))
                        ),
                        "confidence" to obj("type" to str("number")),
                        "reason" to obj("type" to str("string"))
                    ),
                    "required" to arr(str("option"))
                )
            )
        )
        if (includeRetryVision) {
            add(
                ToolDefinition(
                    name = RETRY_AUTO_VISION,
                    description = "Request a fresh vision read when the current preview is incomplete or unclear",
                    schema = obj(
                        "type" to str("object"),
                        "properties" to obj(
                            "reason" to obj("type" to str("string"))
                        )
                    )
                )
            )
        }
    }

    private fun registerEphemeralImage(name: String, mime: String, bytes: ByteArray): Attachment {
        val id = "auto-${UUID.randomUUID()}"
        ephemeralImages[id] = bytes
        return Attachment(id = id, name = name, mime = mime, size = bytes.size)
    }

    private fun resetAutoContext() {
        autoExamContext = emptyList()
        ephemeralImages.clear()
        runtimeState.updateAutoScreenshotStatuses(emptyList())
    }

    private fun stopWithErrorLog(message: String) {
        runtimeState.appendAutoLog(message)
        runtimeState.markAutoError()
        autoPlayJob?.cancel()
        autoPlayJob = null
        resetAutoContext()
        runtimeState.updateAutoPlayRunning(false)
    }

    private fun hasCompleteAutoLabels(screenshot: AutoExamScreenshot): Boolean {
        val labels = screenshot.labels.toSet()
        return AUTO_BALANCE_COMPLETE_LABELS.all { it in labels }
    }

    private fun autoScreenshotsStatusJson(screenshots: List<AutoExamScreenshot>): JSONArray {
        return JSONArray().apply {
            screenshots.forEach { shot ->
                put(
                    JSONObject()
                        .put("name", shot.name)
                        .put("position", shot.position.name.lowercase())
                        .put("labels", JSONArray().apply { shot.labels.forEach { put(it) } })
                )
            }
        }
    }

    private fun autoTargetsJson(screenshots: List<AutoExamScreenshot>): JSONArray {
        return JSONArray().apply {
            screenshots.flatMap { it.targets }.forEach { target ->
                put(
                    JSONObject()
                        .put("screenshot", target.screenshotName)
                        .put("position", target.position.name.lowercase())
                        .put("label", target.labelKey)
                        .put("confidence", target.confidence)
                        .put("centerX", target.rect.center.x)
                        .put("centerY", target.rect.center.y)
                )
            }
        }
    }

    private fun AutoExamScreenshot.toStatus(): AutoScreenshotStatus {
        return AutoScreenshotStatus(
            name = name,
            position = position.name.lowercase(),
            labels = labels,
            targets = targets.map {
                val conf = String.format(Locale.US, "%.2f", it.confidence)
                "${it.labelKey} $conf (${it.rect.center.x.toInt()}, ${it.rect.center.y.toInt()})"
            }
        )
    }

    private fun positionPriority(position: AutoScrollPosition): Int {
        return when (position) {
            AutoScrollPosition.TOP -> 0
            AutoScrollPosition.MIDDLE -> 1
            AutoScrollPosition.BOTTOM -> 2
        }
    }

    private suspend fun coroutineContextActive(): Boolean =
        currentCoroutineContext().isActive && runtimeState.autoPlayRunning

    private data class AutoExamScreenshot(
        val name: String,
        val position: AutoScrollPosition,
        val attachment: Attachment,
        val targets: List<AutoScreenTarget>
    ) {
        val labels: List<String>
            get() = targets.map { it.labelKey }.distinct()
    }

    private data class AutoScreenTarget(
        val screenshotName: String,
        val position: AutoScrollPosition,
        val labelKey: String,
        val confidence: Float,
        val rect: Rect
    )

    private data class FastAutoImageAttachment(
        val ref: FastAutoImageRef,
        val attachment: Attachment
    )

    companion object {
        private const val PREFS_NAME = "bimalaunch_auto_prefs"
        private const val KEY_AUTO_MODE = "auto_mode"
        private const val KEY_RUNTIME = "auto_runtime"
        private const val KEY_CPU_THREADS = "auto_cpu_threads"
        private const val KEY_VISION_PROVIDER_ID = "auto_vision_provider_id"
        private const val KEY_VISION_MODEL_ID = "auto_vision_model_id"
        private const val KEY_VISION_EFFORT = "auto_vision_effort"
        private const val KEY_ANSWER_PROVIDER_ID = "auto_answer_provider_id"
        private const val KEY_ANSWER_MODEL_ID = "auto_answer_model_id"
        private const val KEY_ANSWER_EFFORT = "auto_answer_effort"

        private const val SELECT_AUTO_ANSWER = "select_auto_answer"
        private const val RETRY_AUTO_VISION = "retry_auto_vision"

        private const val VISION_JPEG_QUALITY = 85
        private const val MAX_IMAGE_DOWNLOAD_BYTES = 10 * 1024 * 1024
        private const val FAST_IMAGE_TIMEOUT_MS = 10_000L
        private const val AUTO_CONFIDENCE_THRESHOLD = 0.72f
        private const val AUTO_STEP_DELAY_MS = 900L
        private const val AUTO_CLICK_DELAY_MS = 350L
        private const val AUTO_AFTER_ANSWER_DELAY_MS = 500L
        private const val AUTO_RETRY_DETECTION_DELAY_MS = 650L
        private const val AUTO_CONTEXT_SCROLL_SETTLE_MS = 500L
        private const val AUTO_FAST_TARGET_SETTLE_MS = 1_000L
        private const val AUTO_MAX_VISION_RETRIES = 2
        private const val FAST_AUTO_BATCH_RETRY_LIMIT = 1
        private const val FAST_AUTO_MAX_PARALLEL_REQUESTS = 4
        private const val AUTO_LOG_TEXT_LIMIT = 160

        private val SUPPORTED_IMAGE_MIMES = setOf(
            "image/jpeg",
            "image/png",
            "image/webp",
            "image/gif"
        )

        private val AUTO_EXPECTED_LABELS = listOf(
            "question_area",
            "a",
            "b",
            "c",
            "d",
            "e",
            "button_next",
            "question_number",
            "question_list_button"
        )

        private val AUTO_BALANCE_COMPLETE_LABELS = listOf(
            "question_area",
            "a",
            "b",
            "c",
            "d",
            "e",
            "button_prev",
            "button_next",
            "question_number",
            "question_list_button"
        )
    }
}
