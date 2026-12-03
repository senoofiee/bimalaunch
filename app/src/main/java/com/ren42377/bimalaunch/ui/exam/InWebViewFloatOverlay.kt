package com.ren42377.bimalaunch.ui.exam

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Bitmap
import android.os.Build
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.ren42377.bimalaunch.R
import com.ren42377.bimalaunch.ai.auto.AutoController
import com.ren42377.bimalaunch.ai.chat.ChatController
import com.ren42377.bimalaunch.ai.lens.GooglePage
import com.ren42377.bimalaunch.ai.lens.GoogleResults
import com.ren42377.bimalaunch.ai.lens.encodeScreenshot
import com.ren42377.bimalaunch.ui.ai.Action
import com.ren42377.bimalaunch.ui.ai.Akar
import com.ren42377.bimalaunch.ui.ai.AutoPanel
import com.ren42377.bimalaunch.ui.ai.ChatPanel
import com.ren42377.bimalaunch.ui.strings.AppStrings
import com.ren42377.bimalaunch.ui.theme.BimaLaunchTheme
import com.ren42377.bimalaunch.ui.theme.BimaMotion
import com.ren42377.bimalaunch.ui.theme.BimaShape
import com.ren42377.bimalaunch.ui.theme.FloatlyMotion
import com.ren42377.bimalaunch.ui.theme.LocalBimaColors
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private enum class EdgeSide {
    Left,
    Right
}

private const val MENU_HEIGHT_DP = 268f
private val BubbleSize = 60.dp
private val MenuHeight = MENU_HEIGHT_DP.dp
private val MenuRow = 48.dp
private const val IDLE_TUCK_DELAY_MS = 1_000L
private const val FAST_HIDE_MS = 160
private const val REVEAL_MS = 320
private const val EDGE_GAP_DP = 12f
private const val COMPACT_CARD_WIDTH_DP = 261f
private const val AUTO_CARD_WIDTH_DP = 248f
private const val AUTO_CARD_HEIGHT_DP = 376f
private const val CHAT_MIN_WIDTH_DP = 220f
private const val CHAT_MIN_HEIGHT_DP = 260f
private const val DISMISS_ENTER_RADIUS_DP = 78f
private const val DISMISS_EXIT_RADIUS_DP = 98f
private val FADE_SPLIT = FloatlyMotion.fadeOutMilliseconds.toFloat() / FloatlyMotion.milliseconds

@Stable
class InWebViewFloatOverlayState(
    internal val chat: ChatController,
    internal val auto: AutoController,
    private val scope: CoroutineScope
) {
    var visible by mutableStateOf(false)
        internal set

    internal var panel by mutableStateOf(Panel.Bubble)
    internal var bubbleTucked by mutableStateOf(false)
    internal var google by mutableStateOf<GooglePage>(GooglePage.Idle)
    internal var chatGpt by mutableStateOf<ChatGptPage>(ChatGptPage.Loading)
    internal var chatGptUrl by mutableStateOf(CHATGPT_HOME)
    internal var chatGptReloadNonce by mutableIntStateOf(0)
    internal var capturingHidden by mutableStateOf(false)
    internal var dismissTargetVisible by mutableStateOf(false)
    internal var bubbleOverDismiss by mutableStateOf(false)
    internal var dragging by mutableStateOf(false)
    internal var resizing by mutableStateOf(false)

    internal var activeMorph by mutableStateOf<StageMorph?>(null)
    internal val morphProgress = Animatable(0f)
    internal val revealAlpha = Animatable(1f)

    internal var stageSize by mutableStateOf(IntSize.Zero)
    internal var imeBottomPx by mutableIntStateOf(0)
    internal var densityValue by mutableFloatStateOf(1f)

    private var side = if (chat.isOverlayLeftSide()) EdgeSide.Left else EdgeSide.Right
    private var anchorY: Float? = null
    private var chatAnchorY: Float? = null
    private var autoAnchorY: Float? = null
    private var chatWidthPx: Float? = null
    private var chatHeightPx: Float? = null
    private var resumeChatOnBubbleTap = false
    private var capturedId = 0L
    private var morphId = 0L

    internal var currentBounds by mutableStateOf(ScreenBounds(0f, 0f, 0f, 0f))
    internal var currentRadiusDp by mutableFloatStateOf(16f)

    private var dragStartPointerStage = Offset.Zero
    private var dragStartBounds = ScreenBounds(0f, 0f, 0f, 0f)
    private var resizeStartPointerStage = Offset.Zero
    private var resizeStartBounds = ScreenBounds(0f, 0f, 0f, 0f)

    private var motionJob: Job? = null
    private var idleTuckJob: Job? = null
    private var dismissJob: Job? = null
    private var captureJob: Job? = null
    private var revealJob: Job? = null
    private var pendingShowFromHidden = false
    private var isCapturingGoogle = false

    fun updateLayoutMetrics(size: IntSize, imeBottom: Int, density: Density) {
        val sizeChanged = stageSize != size
        val imeChanged = imeBottomPx != imeBottom
        stageSize = size
        imeBottomPx = imeBottom
        densityValue = density.density
        if (size.width <= 0 || size.height <= 0) return

        if (anchorY == null) {
            anchorY = size.height / 3f
        }

        if (pendingShowFromHidden) {
            pendingShowFromHidden = false
            startShowAnimation()
            return
        }

        if (sizeChanged && visible) {
            idleTuckJob?.cancel()
            motionJob?.cancel()
            activeMorph = null
            dragging = false
            resizing = false
            dismissTargetVisible = false
            bubbleOverDismiss = false
            currentBounds = targetBounds(panel, bubbleTucked)
            currentRadiusDp = settledRadiusDp(panel, bubbleTucked)
        } else if (imeChanged && visible && !dragging && !resizing && activeMorph == null) {
            currentBounds = targetBounds(panel, bubbleTucked)
            currentRadiusDp = settledRadiusDp(panel, bubbleTucked)
        }
    }

    fun canSummonFromHidden(): Boolean = !visible || dismissJob?.isActive == true

    /**
     * Replaces any existing Float overlay (regardless of visibility or dragged state)
     * and spawns a clean Bubble at its default non-tucked edge position.
     */
    fun summonFreshDefault() {
        resetOverlayState(stopAi = false, resetToDefaultPlacement = true)
        if (stageSize.width <= 0 || stageSize.height <= 0) {
            visible = true
            pendingShowFromHidden = true
            return
        }
        startShowAnimation()
    }

    fun showFromHidden() {
        if (visible && dismissJob?.isActive != true) return
        resetOverlayState(stopAi = false, resetToDefaultPlacement = false)
        if (stageSize.width <= 0 || stageSize.height <= 0) {
            visible = true
            pendingShowFromHidden = true
            return
        }
        startShowAnimation()
    }

    private fun resetOverlayState(stopAi: Boolean, resetToDefaultPlacement: Boolean) {
        pendingShowFromHidden = false
        idleTuckJob?.cancel()
        motionJob?.cancel()
        dismissJob?.cancel()
        dismissJob = null
        captureJob?.cancel()
        revealJob?.cancel()
        isCapturingGoogle = false
        capturingHidden = false
        activeMorph = null
        dragging = false
        resizing = false
        dismissTargetVisible = false
        bubbleOverDismiss = false
        resumeChatOnBubbleTap = false
        if (stopAi) {
            chat.stop()
            auto.stopAll()
        }
        if (resetToDefaultPlacement) {
            chat.setOverlayLeftSide(false)
            side = EdgeSide.Right
            anchorY = if (stageSize.height > 0) stageSize.height / 3f else null
            chatAnchorY = null
            autoAnchorY = null
            chatWidthPx = null
            chatHeightPx = null
        } else {
            side = if (chat.isOverlayLeftSide()) EdgeSide.Left else EdgeSide.Right
        }
        panel = Panel.Bubble
        bubbleTucked = false
        google = GooglePage.Idle
        chatGpt = ChatGptPage.Loading
        chatGptUrl = CHATGPT_HOME
        chatGptReloadNonce = 0
        visible = false
    }

    private fun startShowAnimation() {
        val settled = targetBounds(Panel.Bubble, tucked = false)
        val initial = offscreenBoundsFor(settled)
        currentBounds = initial
        currentRadiusDp = settledRadiusDp(Panel.Bubble, tucked = false)
        visible = true
        motionJob = scope.launch {
            revealAlpha.snapTo(1f)
            runMorph(
                fromPanel = Panel.Bubble,
                toPanel = Panel.Bubble,
                start = initial,
                end = settled,
                startRadiusDp = settledRadiusDp(Panel.Bubble, tucked = false),
                endRadiusDp = settledRadiusDp(Panel.Bubble, tucked = false)
            )
            currentBounds = settled
            currentRadiusDp = settledRadiusDp(Panel.Bubble, tucked = false)
            scheduleBubbleTuck()
        }
    }

    fun dismissImmediate() {
        pendingShowFromHidden = false
        idleTuckJob?.cancel()
        motionJob?.cancel()
        dismissJob?.cancel()
        captureJob?.cancel()
        revealJob?.cancel()
        isCapturingGoogle = false
        capturingHidden = false
        activeMorph = null
        dragging = false
        resizing = false
        dismissTargetVisible = false
        bubbleOverDismiss = false
        chat.stop()
        auto.stopAll()
        panel = Panel.Bubble
        bubbleTucked = false
        resumeChatOnBubbleTap = false
        google = GooglePage.Idle
        chatGpt = ChatGptPage.Loading
        chatGptUrl = CHATGPT_HOME
        visible = false
    }

    private fun dismissFromTarget() {
        if (!visible || dismissJob?.isActive == true) return
        idleTuckJob?.cancel()
        motionJob?.cancel()
        captureJob?.cancel()
        revealJob?.cancel()
        isCapturingGoogle = false
        activeMorph = null
        dragging = false
        resizing = false
        dismissTargetVisible = false
        bubbleOverDismiss = false
        chat.stop()
        auto.stopAll()
        dismissJob = scope.launch {
            revealAlpha.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = FAST_HIDE_MS, easing = FloatlyMotion.curve)
            )
            visible = false
            panel = Panel.Bubble
            bubbleTucked = false
            resumeChatOnBubbleTap = false
            google = GooglePage.Idle
            chatGpt = ChatGptPage.Loading
            chatGptUrl = CHATGPT_HOME
            revealAlpha.snapTo(1f)
        }
    }

    internal fun handleBubbleTap() {
        if (!visible || capturingHidden || activeMorph != null || isCapturingGoogle) return
        if (resumeChatOnBubbleTap) {
            showPanel(Panel.Chat)
        } else {
            showPanel(Panel.Menu)
        }
    }

    internal fun handleBubbleLongPress() {
        if (!visible || capturingHidden || activeMorph != null || isCapturingGoogle) return
        resumeChatOnBubbleTap = false
        showPanel(Panel.Menu)
    }

    internal fun openPanel(next: Panel) {
        if (next != Panel.Chat) {
            resumeChatOnBubbleTap = false
        }
        showPanel(next)
    }

    internal fun dismissChatToBubble() {
        if (panel != Panel.Chat || !visible || capturingHidden || isCapturingGoogle || activeMorph != null) return
        resumeChatOnBubbleTap = true
        showPanel(Panel.Bubble)
    }

    internal fun handleChatBack(): Boolean {
        if (!visible || capturingHidden || panel == Panel.Bubble || activeMorph != null) return false
        when (panel) {
            Panel.Chat -> {
                resumeChatOnBubbleTap = false
                showPanel(Panel.Menu)
            }
            Panel.Google -> showPanel(Panel.Menu)
            Panel.ChatGpt -> showPanel(Panel.Menu)
            Panel.Auto -> showPanel(Panel.Menu)
            Panel.Menu -> {
                resumeChatOnBubbleTap = false
                showPanel(Panel.Bubble, tucked = true)
            }
            Panel.Bubble -> return false
        }
        return true
    }

    internal fun handleOutsideTap() {
        if (!visible || capturingHidden || activeMorph != null || isCapturingGoogle) return
        when (panel) {
            Panel.Chat -> dismissChatToBubble()
            Panel.Google, Panel.ChatGpt -> {
                resumeChatOnBubbleTap = false
                showPanel(Panel.Bubble, tucked = true)
            }
            Panel.Auto -> showPanel(Panel.Bubble)
            Panel.Menu -> {
                resumeChatOnBubbleTap = false
                showPanel(Panel.Bubble, tucked = true)
            }
            Panel.Bubble -> Unit
        }
    }

    private fun showPanel(next: Panel, tucked: Boolean = false) {
        if (!visible || isCapturingGoogle || activeMorph != null || next == panel) return
        val previous = panel
        val targetTucked = tucked && next == Panel.Bubble
        idleTuckJob?.cancel()
        dragging = false
        resizing = false
        bubbleOverDismiss = false
        dismissTargetVisible = false

        val start = if (currentBounds.width > 0f && currentBounds.height > 0f) {
            currentBounds
        } else {
            targetBounds(previous, bubbleTucked)
        }
        val end = targetBounds(next, tucked = targetTucked)
        val startRadius = currentRadiusDp
        val endRadius = settledRadiusDp(next, tucked = targetTucked)

        val morphStartAlpha = bubbleAlphaForIdle(bubbleTucked && previous == Panel.Bubble)
        val morphEndAlpha = bubbleAlphaForIdle(targetTucked)

        motionJob?.cancel()
        motionJob = scope.launch {
            runMorph(
                fromPanel = previous,
                toPanel = next,
                start = start,
                end = end,
                startRadiusDp = startRadius,
                endRadiusDp = endRadius,
                startAlpha = morphStartAlpha,
                endAlpha = morphEndAlpha
            ) {
                if (previous == Panel.Google) google = GooglePage.Idle
                if (previous == Panel.ChatGpt) chatGpt = ChatGptPage.Loading
                bubbleTucked = targetTucked
                panel = next
                currentBounds = end
                currentRadiusDp = endRadius
            }
            if (next == Panel.Bubble && !targetTucked) {
                scheduleBubbleTuck()
            }
        }
    }

    private fun scheduleBubbleTuck() {
        idleTuckJob?.cancel()
        if (!visible || panel != Panel.Bubble || dismissJob?.isActive == true) return
        idleTuckJob = scope.launch {
            delay(IDLE_TUCK_DELAY_MS)
            if (!visible || panel != Panel.Bubble || dragging || activeMorph != null || isCapturingGoogle) {
                return@launch
            }
            val start = currentBounds
            val end = targetBounds(Panel.Bubble, tucked = true)
            val startRadius = currentRadiusDp
            val endRadius = settledRadiusDp(Panel.Bubble, tucked = true)
            val startAlpha = bubbleAlphaForIdle(bubbleTucked)
            val endAlpha = bubbleAlphaForIdle(true)
            motionJob?.cancel()
            motionJob = scope.launch {
                runMorph(
                    fromPanel = Panel.Bubble,
                    toPanel = Panel.Bubble,
                    start = start,
                    end = end,
                    startRadiusDp = startRadius,
                    endRadiusDp = endRadius,
                    startAlpha = startAlpha,
                    endAlpha = endAlpha
                ) {
                    bubbleTucked = true
                    currentBounds = end
                    currentRadiusDp = endRadius
                }
            }
        }
    }

    private suspend fun runMorph(
        fromPanel: Panel,
        toPanel: Panel,
        start: ScreenBounds,
        end: ScreenBounds,
        startRadiusDp: Float,
        endRadiusDp: Float,
        startAlpha: Float = BUBBLE_REST_ALPHA,
        endAlpha: Float = BUBBLE_REST_ALPHA,
        onCommit: () -> Unit = {}
    ) {
        val id = ++morphId
        val morph = StageMorph(
            transitionId = id,
            fromPanel = fromPanel,
            toPanel = toPanel,
            start = start,
            end = end,
            startRadiusDp = startRadiusDp,
            endRadiusDp = endRadiusDp,
            startAlpha = startAlpha,
            endAlpha = endAlpha,
            animate = true
        )
        activeMorph = morph
        morphProgress.snapTo(0f)
        try {
            morphProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(FloatlyMotion.milliseconds, easing = LinearEasing)
            )
            onCommit()
        } finally {
            if (activeMorph?.transitionId == id) {
                activeMorph = null
            }
        }
    }

    suspend fun <T> withHiddenForCapture(block: suspend () -> T): T {
        val wasVisible = visible && !capturingHidden
        if (!wasVisible) {
            return block()
        }
        capturingHidden = true
        try {
            // Wait two UI frames so RenderThread commits the hidden overlay before PixelCopy runs.
            withTimeoutOrNull(250L) {
                WebViewCaptureHelper.awaitNextFrames(2)
            }
            return block()
        } finally {
            capturingHidden = false
        }
    }

    internal fun openGoogleLens(
        captureBitmap: suspend () -> Bitmap?,
        onFailureToast: (String) -> Unit
    ) {
        if (!visible || isCapturingGoogle || activeMorph != null || stageSize.width <= 0) return
        resumeChatOnBubbleTap = false
        idleTuckJob?.cancel()
        dragging = false
        resizing = false
        dismissTargetVisible = false
        captureJob?.cancel()
        captureJob = scope.launch {
            isCapturingGoogle = true
            motionJob?.cancel()
            revealJob?.cancel()
            var capturedBytes: ByteArray? = null
            try {
                revealAlpha.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = FAST_HIDE_MS, easing = FloatlyMotion.curve)
                )
                capturingHidden = true
                withTimeoutOrNull(250L) {
                    WebViewCaptureHelper.awaitNextFrames(2)
                }
                val bitmap = captureBitmap()
                if (bitmap != null) {
                    capturedBytes = try {
                        withContext(Dispatchers.Default) {
                            encodeScreenshot(bitmap)
                        }
                    } finally {
                        bitmap.recycle()
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                capturedBytes = null
            } finally {
                isCapturingGoogle = false
            }

            if (!visible) {
                capturingHidden = false
                revealAlpha.snapTo(1f)
                return@launch
            }

            val jpeg = capturedBytes
            if (jpeg == null) {
                capturingHidden = false
                revealAlpha.snapTo(0f)
                revealAlpha.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = REVEAL_MS, easing = FloatlyMotion.curve)
                )
                onFailureToast("Gagal mengambil tangkapan layar WebView.")
                return@launch
            }

            val googleBounds = targetBounds(Panel.Google, tucked = false)
            bubbleTucked = false
            panel = Panel.Google
            google = GooglePage.Upload(++capturedId, jpeg)
            currentBounds = googleBounds
            currentRadiusDp = settledRadiusDp(Panel.Google, tucked = false)
            revealAlpha.snapTo(0f)
            capturingHidden = false
            withTimeoutOrNull(150L) {
                WebViewCaptureHelper.awaitNextFrames(1)
            }
            revealAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = REVEAL_MS, easing = FloatlyMotion.curve)
            )
        }
    }

    internal fun finishUpload(id: Long, success: Boolean) {
        val upload = google as? GooglePage.Upload ?: return
        if (upload.id != id) return
        google = if (success) GooglePage.Results(id) else GooglePage.Failed("Gagal mengirim gambar ke Google.")
    }

    internal fun startDrag(stagePointer: Offset) {
        if (!visible || capturingHidden || isCapturingGoogle || activeMorph != null) return
        if (panel !in setOf(Panel.Bubble, Panel.Menu, Panel.Chat, Panel.Auto)) return
        idleTuckJob?.cancel()
        motionJob?.cancel()
        if (panel == Panel.Bubble) {
            bubbleTucked = false
            bubbleOverDismiss = false
            currentRadiusDp = settledRadiusDp(Panel.Bubble, tucked = false)
            dismissTargetVisible = true
        }
        val clamped = if (panel == Panel.Bubble) {
            clampBubble(currentBounds)
        } else {
            clampCard(currentBounds, panel)
        }
        resizing = false
        dragging = true
        dragStartPointerStage = stagePointer
        dragStartBounds = clamped
        currentBounds = clamped
    }

    internal fun dragTo(stagePointer: Offset, performClockTickHaptic: () -> Unit) {
        if (!visible || capturingHidden || isCapturingGoogle || activeMorph != null) return
        if (panel !in setOf(Panel.Bubble, Panel.Menu, Panel.Chat, Panel.Auto)) return
        if (!dragging) {
            startDrag(stagePointer)
            return
        }
        val dx = stagePointer.x - dragStartPointerStage.x
        val dy = stagePointer.y - dragStartPointerStage.y
        val moved = ScreenBounds(
            left = dragStartBounds.left + dx,
            top = dragStartBounds.top + dy,
            right = dragStartBounds.right + dx,
            bottom = dragStartBounds.bottom + dy
        )

        if (panel == Panel.Bubble) {
            val (targetX, targetY) = dismissTargetCenter()
            val inside = isInsideDismissZone(
                bubbleCenterX = moved.centerX,
                bubbleCenterY = moved.centerY,
                targetCenterX = targetX,
                targetCenterY = targetY,
                enterRadiusPx = dp(DISMISS_ENTER_RADIUS_DP),
                exitRadiusPx = dp(DISMISS_EXIT_RADIUS_DP),
                currentlyInside = bubbleOverDismiss
            )
            if (inside != bubbleOverDismiss) {
                bubbleOverDismiss = inside
                if (inside) {
                    performClockTickHaptic()
                }
            }
            if (inside) {
                val halfW = moved.width * 0.5f
                val halfH = moved.height * 0.5f
                currentBounds = ScreenBounds(
                    left = targetX - halfW,
                    top = targetY - halfH,
                    right = targetX + halfW,
                    bottom = targetY + halfH
                )
                return
            }
        }

        val clamped = if (panel == Panel.Bubble) clampBubble(moved) else clampCard(moved, panel)
        if (clamped.left != moved.left) {
            dragStartPointerStage = dragStartPointerStage.copy(
                x = dragStartPointerStage.x + (moved.left - clamped.left)
            )
        }
        if (clamped.top != moved.top) {
            dragStartPointerStage = dragStartPointerStage.copy(
                y = dragStartPointerStage.y + (moved.top - clamped.top)
            )
        }
        currentBounds = clamped
    }

    internal fun finishDrag() {
        val wasDragging = dragging
        dragging = false
        val shouldDismiss = wasDragging && panel == Panel.Bubble && bubbleOverDismiss
        bubbleOverDismiss = false
        if (panel == Panel.Bubble) {
            dismissTargetVisible = false
        }
        if (shouldDismiss) {
            dismissFromTarget()
            return
        }
        if (!visible || panel !in setOf(Panel.Bubble, Panel.Menu, Panel.Chat, Panel.Auto) || activeMorph != null) {
            return
        }
        val safe = safeBounds()
        val current = currentBounds
        side = if (current.centerX < safe.centerX) EdgeSide.Left else EdgeSide.Right
        chat.setOverlayLeftSide(side == EdgeSide.Left)
        when (panel) {
            Panel.Chat -> {
                chatAnchorY = current.top
                val bubblePx = dp(60f)
                anchorY = (current.centerY - bubblePx * 0.5f)
                    .coerceIn(safe.top, (safe.bottom - bubblePx).coerceAtLeast(safe.top))
            }
            Panel.Auto -> {
                autoAnchorY = current.top
                val bubblePx = dp(60f)
                anchorY = (current.centerY - bubblePx * 0.5f)
                    .coerceIn(safe.top, (safe.bottom - bubblePx).coerceAtLeast(safe.top))
            }
            else -> {
                anchorY = current.top
            }
        }
        if (panel == Panel.Bubble) {
            bubbleTucked = false
        }
        val destination = targetBounds(panel, tucked = false)
        if (current == destination) {
            if (panel == Panel.Bubble) scheduleBubbleTuck()
            return
        }
        motionJob?.cancel()
        motionJob = scope.launch {
            runMorph(
                fromPanel = panel,
                toPanel = panel,
                start = current,
                end = destination,
                startRadiusDp = currentRadiusDp,
                endRadiusDp = settledRadiusDp(panel, tucked = false)
            ) {
                currentBounds = destination
                currentRadiusDp = settledRadiusDp(panel, tucked = false)
            }
            if (panel == Panel.Bubble) scheduleBubbleTuck()
        }
    }

    internal fun startResize(stagePointer: Offset) {
        if (!visible || capturingHidden || isCapturingGoogle || activeMorph != null || panel != Panel.Chat) return
        idleTuckJob?.cancel()
        motionJob?.cancel()
        dragging = false
        resizing = true
        resizeStartPointerStage = stagePointer
        resizeStartBounds = currentBounds
    }

    internal fun resizeTo(stagePointer: Offset) {
        if (!visible || capturingHidden || isCapturingGoogle || activeMorph != null || panel != Panel.Chat) return
        if (!resizing) {
            startResize(stagePointer)
            return
        }
        val safe = safeBounds(includeIme = true)
        val gap = dp(EDGE_GAP_DP)
        val minW = dp(CHAT_MIN_WIDTH_DP).coerceAtMost(safe.width)
        val maxW = (safe.width - gap * 2f).coerceAtLeast(minW)
        val minH = dp(CHAT_MIN_HEIGHT_DP).coerceAtMost(safe.height)
        val maxH = (safe.height - gap * 2f).coerceAtLeast(minH)

        val dx = stagePointer.x - resizeStartPointerStage.x
        val dy = stagePointer.y - resizeStartPointerStage.y
        val nextWidth = (resizeStartBounds.width + dx).coerceIn(minW, maxW)
        val nextHeight = (resizeStartBounds.height + dy).coerceIn(minH, maxH)
        val nextLeft = resizeStartBounds.left.coerceIn(safe.left, (safe.right - nextWidth).coerceAtLeast(safe.left))
        val nextTop = resizeStartBounds.top.coerceIn(safe.top, (safe.bottom - nextHeight).coerceAtLeast(safe.top))
        currentBounds = ScreenBounds(nextLeft, nextTop, nextLeft + nextWidth, nextTop + nextHeight)
    }

    internal fun finishResize() {
        resizing = false
        if (!visible || panel != Panel.Chat || activeMorph != null) return
        val safe = safeBounds(includeIme = true)
        val current = currentBounds
        chatWidthPx = current.width
        chatHeightPx = current.height
        chatAnchorY = current.top
        side = if (current.centerX < safe.centerX) EdgeSide.Left else EdgeSide.Right
        chat.setOverlayLeftSide(side == EdgeSide.Left)
        val bubblePx = dp(60f)
        anchorY = (current.centerY - bubblePx * 0.5f)
            .coerceIn(safe.top, (safe.bottom - bubblePx).coerceAtLeast(safe.top))
        val destination = targetBounds(Panel.Chat, tucked = false)
        if (current == destination) return
        motionJob?.cancel()
        motionJob = scope.launch {
            runMorph(
                fromPanel = Panel.Chat,
                toPanel = Panel.Chat,
                start = current,
                end = destination,
                startRadiusDp = currentRadiusDp,
                endRadiusDp = settledRadiusDp(Panel.Chat, tucked = false)
            ) {
                currentBounds = destination
                currentRadiusDp = settledRadiusDp(Panel.Chat, tucked = false)
            }
        }
    }

    internal fun dismissTargetCenter(): Pair<Float, Float> {
        val safe = safeBounds(includeIme = false)
        val cx = safe.centerX
        val cy = (safe.bottom - dp(56f)).coerceAtLeast(safe.top + dp(44f))
        return cx to cy
    }

    private fun Panel.respectsIme(): Boolean = this == Panel.Chat || this == Panel.ChatGpt

    private fun safeBounds(includeIme: Boolean = panel.respectsIme()): ScreenBounds {
        val w = stageSize.width.coerceAtLeast(1).toFloat()
        val h = stageSize.height.coerceAtLeast(1).toFloat()
        val bottomCut = if (includeIme) imeBottomPx.toFloat() else 0f
        val safeBottom = (h - bottomCut).coerceAtLeast(1f)
        return ScreenBounds(left = 0f, top = 0f, right = w, bottom = safeBottom)
    }

    private fun targetBounds(target: Panel, tucked: Boolean): ScreenBounds {
        val safe = safeBounds(includeIme = target.respectsIme())
        val magnetized = true
        val gap = dp(EDGE_GAP_DP)
        val maxCompactWidth = (safe.width - gap * 2f).coerceAtLeast(1f)
        val maxCompactHeight = (safe.height - gap * 2f).coerceAtLeast(1f)
        val fullSafeHeight = stageSize.height.coerceAtLeast(1).toFloat()
        val defaultCompactWidth = minOf(maxCompactWidth, dp(COMPACT_CARD_WIDTH_DP), fullSafeHeight * 9f / 16f)
        val defaultCompactHeight = minOf(maxCompactHeight, defaultCompactWidth * 16f / 9f)
        val width = when (target) {
            Panel.Google, Panel.ChatGpt -> defaultCompactWidth
            Panel.Auto -> minOf(maxCompactWidth, dp(AUTO_CARD_WIDTH_DP))
            Panel.Chat -> {
                val minW = dp(CHAT_MIN_WIDTH_DP).coerceAtMost(maxCompactWidth)
                (chatWidthPx ?: defaultCompactWidth).coerceIn(minW, maxCompactWidth)
            }
            Panel.Bubble, Panel.Menu -> minOf(safe.width, dp(60f))
        }
        val height = when (target) {
            Panel.Google, Panel.ChatGpt -> defaultCompactHeight
            Panel.Auto -> minOf(maxCompactHeight, dp(AUTO_CARD_HEIGHT_DP))
            Panel.Chat -> {
                val minH = dp(CHAT_MIN_HEIGHT_DP).coerceAtMost(maxCompactHeight)
                (chatHeightPx ?: defaultCompactHeight).coerceIn(minH, maxCompactHeight)
            }
            Panel.Bubble -> minOf(safe.height, dp(60f))
            Panel.Menu -> minOf(safe.height, dp(MENU_HEIGHT_DP))
        }
        val edgeGap = if (tucked) 0f else gap
        val hidden = if (tucked) width * 0.75f else 0f
        val x = if (magnetized) {
            if (side == EdgeSide.Left) safe.left + edgeGap - hidden
            else safe.right - edgeGap - width + hidden
        } else {
            safe.centerX - width * 0.5f
        }
        val y = when (target) {
            Panel.Bubble, Panel.Menu -> anchorY ?: (safe.top + safe.height / 3f)
            Panel.Chat -> chatAnchorY ?: (safe.centerY - height * 0.5f)
            Panel.Auto -> autoAnchorY ?: (safe.centerY - height * 0.5f)
            Panel.Google, Panel.ChatGpt -> safe.centerY - height * 0.5f
        }
        val raw = ScreenBounds(x, y, x + width, y + height)
        return if (tucked) {
            val maxY = (safe.bottom - height).coerceAtLeast(safe.top)
            val clampedY = raw.top.coerceIn(safe.top, maxY)
            ScreenBounds(raw.left, clampedY, raw.left + width, clampedY + height)
        } else {
            clampCard(raw, target)
        }
    }

    private fun offscreenBoundsFor(settled: ScreenBounds): ScreenBounds {
        val safe = safeBounds(includeIme = false)
        val width = settled.width.coerceAtLeast(1f)
        val left = if (side == EdgeSide.Left) {
            safe.left - width - dp(EDGE_GAP_DP)
        } else {
            safe.right + dp(EDGE_GAP_DP)
        }
        return ScreenBounds(left, settled.top, left + width, settled.top + settled.height)
    }

    private fun clampCard(bounds: ScreenBounds, target: Panel): ScreenBounds {
        val safe = safeBounds(includeIme = target.respectsIme())
        val width = bounds.width.coerceIn(1f, safe.width)
        val height = bounds.height.coerceIn(1f, safe.height)
        val x = bounds.left.coerceIn(safe.left, (safe.right - width).coerceAtLeast(safe.left))
        val y = bounds.top.coerceIn(safe.top, (safe.bottom - height).coerceAtLeast(safe.top))
        return ScreenBounds(x, y, x + width, y + height)
    }

    private fun clampBubble(bounds: ScreenBounds): ScreenBounds {
        val safe = safeBounds(includeIme = false)
        val width = bounds.width.coerceIn(1f, safe.width)
        val height = bounds.height.coerceIn(1f, safe.height)
        val x = bounds.left.coerceIn(safe.left - width * 0.75f, safe.right - width * 0.25f)
        val y = bounds.top.coerceIn(safe.top, (safe.bottom - height).coerceAtLeast(safe.top))
        return ScreenBounds(x, y, x + width, y + height)
    }

    private fun settledRadiusDp(target: Panel, tucked: Boolean): Float = when {
        target == Panel.Bubble && tucked -> 12f
        target == Panel.Bubble -> 16f
        target == Panel.Menu -> 20f
        else -> 24f
    }

    private fun dp(dpValue: Float): Float = dpValue * densityValue
}

@Composable
fun rememberInWebViewFloatOverlayState(
    chatController: ChatController,
    autoController: AutoController
): InWebViewFloatOverlayState {
    val scope = rememberCoroutineScope()
    return remember(chatController, autoController, scope) {
        InWebViewFloatOverlayState(chatController, autoController, scope)
    }
}

/**
 * In-WebView Float AI assistant overlay rendered strictly inside [ExamWebViewScreen].
 * Always renders using light BimaLaunch colors regardless of the main app theme, and
 * lowers idle tucked bubble opacity to 0.5f while keeping active panels at 1f.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun InWebViewFloatOverlay(
    state: InWebViewFloatOverlayState,
    safeMode: Boolean,
    strings: AppStrings,
    captureWebViewBitmap: suspend () -> Bitmap?,
    onPickImages: () -> Unit,
    onExitToMainMenu: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Force light theme strictly inside Float AI without mutating system bar icon appearance.
    BimaLaunchTheme(darkTheme = false, updateSystemBars = false) {
        val context = LocalContext.current
        val density = LocalDensity.current
        val focusManager = LocalFocusManager.current
        val keyboardController = LocalSoftwareKeyboardController.current
        val view = LocalView.current
        val haptics = LocalHapticFeedback.current
        val colors = LocalBimaColors.current

        val currentCapture by rememberUpdatedState(captureWebViewBitmap)
        val currentPickImages by rememberUpdatedState(onPickImages)
        val currentExitToMainMenu by rememberUpdatedState(onExitToMainMenu)
        val currentCopiedToast by rememberUpdatedState(strings.overlayCopiedToast)

        fun copyText(value: String) {
            if (value.isBlank()) return
            val manager = context.getSystemService(ClipboardManager::class.java)
            manager?.setPrimaryClip(ClipData.newPlainText("BimaLaunch", value))
            Toast.makeText(context, currentCopiedToast, Toast.LENGTH_SHORT).show()
        }

        val imeBottomPx = WindowInsets.ime.exclude(WindowInsets.systemBars).getBottom(density).coerceAtLeast(0)

        BackHandler(enabled = state.visible && state.panel != Panel.Bubble && state.activeMorph == null) {
            keyboardController?.hide()
            focusManager.clearFocus()
            state.handleChatBack()
        }

        BoxWithConstraints(modifier = modifier.fillMaxSize()) {
            val widthPx = constraints.maxWidth
            val heightPx = constraints.maxHeight
            LaunchedEffect(widthPx, heightPx, imeBottomPx, density.density) {
                state.updateLayoutMetrics(IntSize(widthPx, heightPx), imeBottomPx, density)
            }

            if (!state.visible || state.stageSize.width <= 0 || state.stageSize.height <= 0) {
                return@BoxWithConstraints
            }

            var stageCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
            var cardCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
            var dragHandleCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
            var resizeHandleCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

            val activeMorph = state.activeMorph
            val frame = activeMorph?.evaluate(
                timeFraction = state.morphProgress.value,
                fadeSplit = FADE_SPLIT,
                ease = FloatlyMotion.curve::transform
            )
            val displayBounds = frame?.bounds ?: state.currentBounds
            if (displayBounds.width <= 0f || displayBounds.height <= 0f) {
                return@BoxWithConstraints
            }
            val displayRadiusDp = frame?.radiusDp ?: state.currentRadiusDp
            val displayPanel = activeMorph?.toPanel ?: state.panel
            val cardWidthPx = displayBounds.width.roundToInt().coerceAtLeast(1)
            val cardHeightPx = displayBounds.height.roundToInt().coerceAtLeast(1)
            val cardLeftPx = displayBounds.left.roundToInt()
            val cardTopPx = displayBounds.top.roundToInt()

            val cardAlpha = if (state.capturingHidden) {
                0f
            } else {
                val morphAlpha = frame?.cardAlpha ?: bubbleAlphaForIdle(state.bubbleTucked && state.panel == Panel.Bubble)
                morphAlpha * state.revealAlpha.value
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { stageCoords = it }
            ) {
                // Full-stage outside-tap receiver ONLY when an expanded panel is open (never for Bubble).
                if (state.panel != Panel.Bubble && activeMorph == null && !state.capturingHidden) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                keyboardController?.hide()
                                focusManager.clearFocus()
                                state.handleOutsideTap()
                            }
                    )
                }

                // Bottom-center circular X target displayed while dragging the Bubble; kept in a fixed offset Box
                // so enter and exit scale and slide animations run cleanly around the target center.
                val (targetCx, targetCy) = state.dismissTargetCenter()
                val targetBoxSizePx = with(density) { 88.dp.roundToPx() }
                Box(
                    modifier = Modifier.offset {
                        IntOffset(
                            x = (targetCx - targetBoxSizePx * 0.5f).roundToInt(),
                            y = (targetCy - targetBoxSizePx * 0.5f).roundToInt()
                        )
                    }
                ) {
                    val showDismissTarget = state.dismissTargetVisible && !state.capturingHidden
                    AnimatedVisibility(
                        visible = showDismissTarget,
                        enter = fadeIn(tween(180, easing = BimaMotion.EaseOutSnappy)) +
                            scaleIn(
                                initialScale = 0.72f,
                                animationSpec = tween(220, easing = BimaMotion.EaseOutSnappy)
                            ) +
                            slideInVertically(
                                initialOffsetY = { it / 2 },
                                animationSpec = tween(220, easing = BimaMotion.EaseOutSnappy)
                            ),
                        exit = fadeOut(tween(140, easing = BimaMotion.EaseOutSnappy)) +
                            scaleOut(
                                targetScale = 0.72f,
                                animationSpec = tween(140, easing = BimaMotion.EaseOutSnappy)
                            ) +
                            slideOutVertically(
                                targetOffsetY = { it / 2 },
                                animationSpec = tween(140, easing = BimaMotion.EaseOutSnappy)
                            )
                    ) {
                        BubbleDismissTarget(
                            visible = showDismissTarget,
                            hovered = state.bubbleOverDismiss
                        )
                    }
                }

                // Floating card (Bubble, Menu, Chat, or Google Lens).
                val cardShape = RoundedCornerShape(displayRadiusDp.dp)
                val gestureExclusion = if (displayPanel == Panel.Bubble) {
                    Modifier.systemGestureExclusion()
                } else {
                    Modifier
                }

                fun toStageOffset(handleCoords: LayoutCoordinates?, localOffset: Offset): Offset {
                    val stage = stageCoords
                    val target = handleCoords ?: cardCoords
                    return if (stage != null && target != null && stage.isAttached && target.isAttached) {
                        stage.localPositionOf(target, localOffset)
                    } else {
                        Offset(displayBounds.left + localOffset.x, displayBounds.top + localOffset.y)
                    }
                }

                val draggable = Modifier
                    .onGloballyPositioned { dragHandleCoords = it }
                    .pointerInput(displayPanel) {
                        detectDragGestures(
                            onDragStart = { startOffset ->
                                state.startDrag(toStageOffset(dragHandleCoords, startOffset))
                            },
                            onDragEnd = { state.finishDrag() },
                            onDragCancel = { state.finishDrag() },
                            onDrag = { change, _ ->
                                change.consume()
                                state.dragTo(toStageOffset(dragHandleCoords, change.position)) {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    } else {
                                        haptics.performHapticFeedback(
                                            androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove
                                        )
                                    }
                                }
                            }
                        )
                    }

                val resizable = Modifier
                    .onGloballyPositioned { resizeHandleCoords = it }
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { startOffset ->
                                state.startResize(toStageOffset(resizeHandleCoords, startOffset))
                            },
                            onDragEnd = { state.finishResize() },
                            onDragCancel = { state.finishResize() },
                            onDrag = { change, _ ->
                                change.consume()
                                state.resizeTo(toStageOffset(resizeHandleCoords, change.position))
                            }
                        )
                    }

                Box(
                    modifier = Modifier
                        .offset { IntOffset(cardLeftPx, cardTopPx) }
                        .size(
                            width = with(density) { cardWidthPx.toDp() },
                            height = with(density) { cardHeightPx.toDp() }
                        )
                        .onGloballyPositioned { cardCoords = it }
                        .then(gestureExclusion)
                        .graphicsLayer { alpha = cardAlpha }
                        .clip(cardShape)
                        .background(colors.surfaceElevated)
                        .border(1.dp, colors.borderSubtle, cardShape)
                ) {
                    if (activeMorph != null && !activeMorph.isSamePanel && frame != null) {
                        // Measure outgoing and incoming panels at their settled dimensions so
                        // ChatPanel and MenuContent never squish or reflow mid-morph.
                        Layout(
                            modifier = Modifier.fillMaxSize(),
                            content = {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer { alpha = frame.outgoingAlpha }
                                ) {
                                    PanelStaticContent(
                                        panel = activeMorph.fromPanel,
                                        google = state.google,
                                        chatGpt = state.chatGpt,
                                        chat = state.chat,
                                        auto = state.auto,
                                        safeMode = safeMode,
                                        strings = strings
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer { alpha = frame.incomingAlpha }
                                ) {
                                    PanelStaticContent(
                                        panel = activeMorph.toPanel,
                                        google = state.google,
                                        chatGpt = state.chatGpt,
                                        chat = state.chat,
                                        auto = state.auto,
                                        safeMode = safeMode,
                                        strings = strings
                                    )
                                }
                            }
                        ) { measurables, constraints ->
                            val startW = activeMorph.start.width.roundToInt().coerceAtLeast(1)
                            val startH = activeMorph.start.height.roundToInt().coerceAtLeast(1)
                            val endW = activeMorph.end.width.roundToInt().coerceAtLeast(1)
                            val endH = activeMorph.end.height.roundToInt().coerceAtLeast(1)
                            val outgoingPlaceable = measurables[0].measure(Constraints.fixed(startW, startH))
                            val incomingPlaceable = measurables[1].measure(Constraints.fixed(endW, endH))
                            layout(constraints.maxWidth, constraints.maxHeight) {
                                val outX = (activeMorph.start.left - displayBounds.left).roundToInt()
                                val outY = (activeMorph.start.top - displayBounds.top).roundToInt()
                                outgoingPlaceable.place(outX, outY)
                                val inX = (activeMorph.end.left - displayBounds.left).roundToInt()
                                val inY = (activeMorph.end.top - displayBounds.top).roundToInt()
                                incomingPlaceable.place(inX, inY)
                            }
                        }
                    } else {
                        when (state.panel) {
                            Panel.Bubble -> if (!state.capturingHidden) {
                                BubbleContent(
                                    modifier = draggable.combinedClickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        role = Role.Button,
                                        onClick = { state.handleBubbleTap() },
                                        onLongClick = { state.handleBubbleLongPress() }
                                    )
                                )
                            }
                            Panel.Menu -> if (!state.capturingHidden) {
                                MenuContent(
                                    modifier = draggable,
                                    enabled = true,
                                    open = { state.openPanel(it) },
                                    openGoogle = {
                                        state.openGoogleLens(
                                            captureBitmap = { currentCapture() },
                                            onFailureToast = { msg ->
                                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                            }
                                        )
                                    },
                                    exitToMainMenu = { currentExitToMainMenu() }
                                )
                            }
                            Panel.Chat -> ChatContainerContent(
                                chat = state.chat,
                                dragActive = state.dragging,
                                resizeActive = state.resizing,
                                handleBack = state.visible && state.panel == Panel.Chat && activeMorph == null,
                                dragModifier = draggable,
                                resizeModifier = resizable,
                                onPickImages = { currentPickImages() },
                                onCopyText = ::copyText,
                                onBack = {
                                    keyboardController?.hide()
                                    focusManager.clearFocus()
                                    state.handleChatBack()
                                }
                            )
                            Panel.Google -> GoogleContent(
                                google = state.google,
                                mountWebView = !state.capturingHidden && (
                                    state.google is GooglePage.Upload ||
                                        state.google is GooglePage.Results ||
                                        state.google is GooglePage.Failed
                                    ),
                                strings = strings,
                                uploadFinished = state::finishUpload,
                                retryCapture = {
                                    state.openGoogleLens(
                                        captureBitmap = { currentCapture() },
                                        onFailureToast = { msg ->
                                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                        }
                                    )
                                }
                            )
                            Panel.ChatGpt -> ChatGptContent(
                                page = state.chatGpt,
                                initialUrl = state.chatGptUrl,
                                reloadNonce = state.chatGptReloadNonce,
                                mountWebView = !state.capturingHidden,
                                handleBack = state.visible && state.panel == Panel.ChatGpt && activeMorph == null,
                                strings = strings,
                                onStateChange = { state.chatGpt = it },
                                onUrlChange = { state.chatGptUrl = it },
                                onRetry = {
                                    state.chatGpt = ChatGptPage.Loading
                                    state.chatGptReloadNonce += 1
                                }
                            )
                            Panel.Auto -> AutoContainerContent(
                                auto = state.auto,
                                chat = state.chat,
                                safeMode = safeMode,
                                strings = strings,
                                dragActive = state.dragging,
                                dragModifier = draggable,
                                onBack = { state.handleChatBack() }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PanelStaticContent(
    panel: Panel,
    google: GooglePage,
    chatGpt: ChatGptPage,
    chat: ChatController,
    auto: AutoController,
    safeMode: Boolean,
    strings: AppStrings
) {
    when (panel) {
        Panel.Bubble -> BubbleContent(Modifier)
        Panel.Menu -> MenuContent(Modifier, enabled = false, open = {}, openGoogle = {}, exitToMainMenu = {})
        Panel.Chat -> ChatContainerContent(
            chat = chat,
            dragActive = false,
            resizeActive = false,
            handleBack = false,
            dragModifier = Modifier,
            resizeModifier = Modifier,
            onPickImages = {},
            onCopyText = {},
            onBack = {}
        )
        Panel.Google -> GoogleContent(
            google = google,
            mountWebView = false,
            strings = strings,
            uploadFinished = { _, _ -> },
            retryCapture = {}
        )
        Panel.ChatGpt -> ChatGptContent(
            page = chatGpt,
            initialUrl = CHATGPT_HOME,
            reloadNonce = 0,
            mountWebView = false,
            handleBack = false,
            strings = strings,
            onStateChange = {},
            onUrlChange = {},
            onRetry = {}
        )
        Panel.Auto -> AutoContainerContent(
            auto = auto,
            chat = chat,
            safeMode = safeMode,
            strings = strings,
            dragActive = false,
            dragModifier = Modifier,
            onBack = {}
        )
    }
}

@Composable
private fun BubbleContent(modifier: Modifier) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(
            Modifier.size(BubbleSize).then(modifier),
            contentAlignment = Alignment.Center
        ) {
            Akar(R.drawable.ic_akar_miniplayer, "Buka Float AI")
        }
    }
}

@Composable
private fun MenuContent(
    modifier: Modifier,
    enabled: Boolean,
    open: (Panel) -> Unit,
    openGoogle: () -> Unit,
    exitToMainMenu: () -> Unit
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.size(BubbleSize, MenuHeight)
                .then(modifier)
                .padding(vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            MenuItem("Chat", R.drawable.ic_akar_chat_bubble, enabled) { open(Panel.Chat) }
            MenuItem("Google", R.drawable.ic_akar_search, enabled, openGoogle)
            MenuItem("ChatGPT", R.drawable.ic_chatgpt, enabled) { open(Panel.ChatGpt) }
            MenuItem("Auto", R.drawable.ic_settings_auto_awesome, enabled) { open(Panel.Auto) }
            MenuItem("Kembali ke menu utama", R.drawable.ic_akar_chevron_left, enabled, exitToMainMenu)
        }
    }
}

@Composable
private fun AutoContainerContent(
    auto: AutoController,
    chat: ChatController,
    safeMode: Boolean,
    strings: AppStrings,
    dragActive: Boolean,
    dragModifier: Modifier,
    onBack: () -> Unit
) {
    val colors = LocalBimaColors.current
    val pillColor by animateColorAsState(
        targetValue = if (dragActive) colors.primary else colors.textSecondary.copy(alpha = 0.45f),
        animationSpec = BimaMotion.fastTween(),
        label = "autoDragPillColor"
    )

    Column(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            AutoPanel(
                auto = auto,
                chat = chat,
                safeMode = safeMode,
                strings = strings,
                onBack = onBack
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(20.dp)
                .padding(horizontal = 40.dp)
                .semantics { contentDescription = "Geser panel auto" }
                .then(dragModifier),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .width(56.dp)
                    .height(4.dp)
                    .clip(BimaShape.Pill)
                    .background(pillColor)
            )
        }
    }
}

@Composable
private fun MenuItem(label: String, icon: Int, enabled: Boolean, onClick: () -> Unit) {
    val interaction = if (enabled) {
        Modifier.clickable(role = Role.Button, onClick = onClick)
    } else {
        Modifier
    }
    Box(
        Modifier.size(MenuRow).clip(BimaShape.Medium).then(interaction),
        contentAlignment = Alignment.Center
    ) {
        Akar(icon, label, size = 26.dp)
    }
}

@Composable
private fun ChatContainerContent(
    chat: ChatController,
    dragActive: Boolean,
    resizeActive: Boolean,
    handleBack: Boolean,
    dragModifier: Modifier,
    resizeModifier: Modifier,
    onPickImages: () -> Unit,
    onCopyText: (String) -> Unit,
    onBack: () -> Unit
) {
    val colors = LocalBimaColors.current
    val pillColor by animateColorAsState(
        targetValue = if (dragActive) colors.primary else colors.textSecondary.copy(alpha = 0.45f),
        animationSpec = BimaMotion.fastTween(),
        label = "chatDragPillColor"
    )
    val arcColor by animateColorAsState(
        targetValue = if (resizeActive) colors.primary else colors.textSecondary.copy(alpha = 0.55f),
        animationSpec = BimaMotion.fastTween(),
        label = "chatResizeArcColor"
    )

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                ChatPanel(
                    chat = chat,
                    handleBack = handleBack,
                    onPickImages = onPickImages,
                    onCopyText = onCopyText,
                    onBack = onBack
                )
            }
            // Centered horizontal drag pill inside the bottom edge of the Chat card.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(20.dp)
                    .padding(horizontal = 40.dp)
                    .semantics { contentDescription = "Geser kotak chat" }
                    .then(dragModifier),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(56.dp)
                        .height(4.dp)
                        .clip(BimaShape.Pill)
                        .background(pillColor)
                )
            }
        }

        // Curved resize pill hugging the bottom-right rounded corner inside the Chat container.
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .size(28.dp)
                .semantics { contentDescription = "Ubah ukuran kotak chat" }
                .then(resizeModifier)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val insetPx = 6.dp.toPx()
                val arcRadiusPx = 18.dp.toPx()
                val diameter = arcRadiusPx * 2f
                val topLeft = Offset(
                    x = size.width - insetPx - diameter,
                    y = size.height - insetPx - diameter
                )
                drawArc(
                    color = arcColor,
                    startAngle = 14f,
                    sweepAngle = 62f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = Size(diameter, diameter),
                    style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }
    }
}

@Composable
private fun GoogleContent(
    google: GooglePage,
    mountWebView: Boolean,
    strings: AppStrings,
    uploadFinished: (Long, Boolean) -> Unit,
    retryCapture: () -> Unit
) {
    Box(Modifier.fillMaxSize()) {
        if (mountWebView) {
            GoogleResults(google, uploadFinished, Modifier.fillMaxSize())
        }
        WebToolLoadingVeil(
            visible = google is GooglePage.Upload,
            label = strings.overlayUploadingGoogle
        )
        WebToolErrorBanner(
            errorMessage = (google as? GooglePage.Failed)?.message,
            retryLabel = strings.overlayRetryButton,
            retryIcon = R.drawable.ic_akar_camera,
            onRetry = retryCapture
        )
    }
}

@Composable
private fun ChatGptContent(
    page: ChatGptPage,
    initialUrl: String,
    reloadNonce: Int,
    mountWebView: Boolean,
    handleBack: Boolean,
    strings: AppStrings,
    onStateChange: (ChatGptPage) -> Unit,
    onUrlChange: (String) -> Unit,
    onRetry: () -> Unit
) {
    Box(Modifier.fillMaxSize()) {
        if (mountWebView) {
            ChatGptWebView(
                initialUrl = initialUrl,
                reloadNonce = reloadNonce,
                handleBack = handleBack,
                errorText = strings.overlayChatGptLoadError,
                onStateChange = onStateChange,
                onUrlChange = onUrlChange,
                modifier = Modifier.fillMaxSize()
            )
        }
        WebToolLoadingVeil(
            visible = page is ChatGptPage.Loading,
            label = strings.overlayLoadingChatGpt
        )
        WebToolErrorBanner(
            errorMessage = (page as? ChatGptPage.Failed)?.message,
            retryLabel = strings.overlayRetryButton,
            retryIcon = R.drawable.ic_akar_refresh,
            onRetry = onRetry
        )
    }
}

@Composable
private fun WebToolLoadingVeil(
    visible: Boolean,
    label: String
) {
    val colors = LocalBimaColors.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(FloatlyMotion.tween()),
        exit = fadeOut(FloatlyMotion.tween())
    ) {
        Box(
            Modifier.fillMaxSize().background(colors.surfaceElevated),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CircularProgressIndicator(color = colors.primary)
                Text(
                    text = label,
                    color = colors.textSecondary,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

@Composable
private fun BoxScope.WebToolErrorBanner(
    errorMessage: String?,
    retryLabel: String,
    retryIcon: Int,
    onRetry: () -> Unit
) {
    val colors = LocalBimaColors.current
    var lastMessage by remember { mutableStateOf<String?>(null) }
    if (errorMessage != null) {
        lastMessage = errorMessage
    }
    AnimatedVisibility(
        visible = errorMessage != null,
        modifier = Modifier.align(Alignment.BottomCenter),
        enter = fadeIn(tween(200, easing = BimaMotion.EaseOutSnappy)) +
            slideInVertically(
                initialOffsetY = { it / 2 },
                animationSpec = tween(220, easing = BimaMotion.EaseOutSnappy)
            ),
        exit = fadeOut(tween(160, easing = BimaMotion.EaseOutSnappy)) +
            slideOutVertically(
                targetOffsetY = { it / 2 },
                animationSpec = tween(160, easing = BimaMotion.EaseOutSnappy)
            )
    ) {
        lastMessage?.let { message ->
            Column(
                Modifier.fillMaxWidth()
                    .background(colors.surfaceElevated, BimaShape.Large).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(message, color = colors.error, style = MaterialTheme.typography.bodyMedium)
                Action(retryLabel, retryIcon, filled = true, onClick = onRetry)
            }
        }
    }
}

@Composable
private fun BubbleDismissTarget(
    visible: Boolean,
    hovered: Boolean
) {
    val colors = LocalBimaColors.current
    val appear by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = BimaMotion.fastTween(),
        label = "dismissTargetAppear"
    )
    val hoverScale by animateFloatAsState(
        targetValue = if (hovered) 1.18f else 1f,
        animationSpec = BimaMotion.fastTween(),
        label = "dismissTargetHoverScale"
    )
    val bgColor by animateColorAsState(
        targetValue = if (hovered) colors.error else colors.surfaceElevated,
        animationSpec = BimaMotion.fastTween(),
        label = "dismissTargetBg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (hovered) colors.error else colors.borderPrimary,
        animationSpec = BimaMotion.fastTween(),
        label = "dismissTargetBorder"
    )
    val iconTint by animateColorAsState(
        targetValue = if (hovered) colors.onPrimary else colors.textPrimary,
        animationSpec = BimaMotion.fastTween(),
        label = "dismissTargetIcon"
    )

    Box(
        modifier = Modifier.size(88.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(60.dp)
                .graphicsLayer {
                    val scale = (0.65f + 0.35f * appear) * hoverScale
                    alpha = appear
                    scaleX = scale
                    scaleY = scale
                    translationY = (1f - appear) * 28f
                }
                .clip(CircleShape)
                .background(bgColor)
                .border(1.5.dp, borderColor, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Akar(
                icon = R.drawable.ic_akar_cross,
                label = "Tutup Float AI",
                tint = iconTint,
                size = 22.dp
            )
        }
    }
}
