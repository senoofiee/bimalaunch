package com.ren42377.bimalaunch.ui.exam

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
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
import com.ren42377.bimalaunch.bridge.ExamPinningState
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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private enum class EdgeSide {
    Left,
    Right
}

private val BubbleSize = 60.dp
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
    internal var chatGptPromptText by mutableStateOf<String?>(null)
    internal var chatGptPromptNonce by mutableIntStateOf(0)
    internal var autoEnabled by mutableStateOf(auto.isAutoEnabled())
    internal var safeModeEnabled by mutableStateOf(false)
    internal var capturingHidden by mutableStateOf(false)
    internal var copyInProgress by mutableStateOf(false)
    internal var dragging by mutableStateOf(false)
    internal var resizing by mutableStateOf(false)
    internal var tutorialStage by mutableStateOf<FloatTutorialStage>(
        if (chat.isFloatTutorialCompleted()) FloatTutorialStage.None else FloatTutorialStage.WaitingVolumeUp
    )

    internal val isTutorialActive: Boolean
        get() = tutorialStage !is FloatTutorialStage.None

    internal val isLeftEdge: Boolean
        get() = side == EdgeSide.Left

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
    private var resumePanelOnBubbleTap: Panel? = null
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
    private var chatGptExtractJob: Job? = null
    private var copyPageJob: Job? = null
    private var pendingShowFromHidden = false
    private var isCapturingGoogle = false

    fun updateRuntimeConfig(safeMode: Boolean, autoAvailable: Boolean) {
        val changed = safeModeEnabled != safeMode || autoEnabled != autoAvailable
        safeModeEnabled = safeMode
        autoEnabled = autoAvailable
        if (!autoAvailable) {
            auto.stopAll()
            if (resumePanelOnBubbleTap == Panel.Auto) {
                resumePanelOnBubbleTap = null
            }
            if (panel == Panel.Auto) {
                panel = Panel.Bubble
                bubbleTucked = true
                if (visible) {
                    currentBounds = targetBounds(Panel.Bubble, tucked = true)
                    currentRadiusDp = settledRadiusDp(Panel.Bubble, tucked = true)
                }
            }
        }
        if (changed && visible && panel == Panel.Menu && !dragging && !resizing && activeMorph == null && stageSize.width > 0) {
            currentBounds = targetBounds(Panel.Menu, tucked = false)
            currentRadiusDp = settledRadiusDp(Panel.Menu, tucked = false)
        }
    }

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
            currentBounds = targetBounds(panel, bubbleTucked)
            currentRadiusDp = settledRadiusDp(panel, bubbleTucked)
        } else if (imeChanged && visible && !dragging && !resizing && activeMorph == null) {
            currentBounds = targetBounds(panel, bubbleTucked)
            currentRadiusDp = settledRadiusDp(panel, bubbleTucked)
        }
    }

    /**
     * Handles the hardware Volume Up trigger: advances past the initial tutorial dialog on
     * first use, keeps the tutorial focused if already running, or spawns a clean default Float.
     */
    fun onVolumeUpPressed() {
        when (val stage = tutorialStage) {
            FloatTutorialStage.WaitingVolumeUp -> {
                tutorialStage = FloatTutorialStage.TapBubble
                summonFreshDefault()
            }
            FloatTutorialStage.TapBubble -> {
                summonFreshDefault()
            }
            is FloatTutorialStage.MenuItemExplain,
            is FloatTutorialStage.ToolOpening,
            is FloatTutorialStage.ToolOpenedExplain -> {
                val index = when (stage) {
                    is FloatTutorialStage.MenuItemExplain -> stage.index
                    is FloatTutorialStage.ToolOpening -> stage.index
                    is FloatTutorialStage.ToolOpenedExplain -> stage.index
                    else -> 0
                }
                if (!visible) {
                    summonFreshDefault()
                }
                if (panel != Panel.Menu && activeMorph == null) {
                    captureJob?.cancel()
                    isCapturingGoogle = false
                    capturingHidden = false
                    showPanel(Panel.Menu)
                }
                tutorialStage = FloatTutorialStage.MenuItemExplain(index)
            }
            FloatTutorialStage.FinalVolumeUpReminder -> {
                chat.setFloatTutorialCompleted(true)
                tutorialStage = FloatTutorialStage.None
                summonFreshDefault()
            }
            FloatTutorialStage.None -> summonFreshDefault()
        }
    }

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

    private fun resetOverlayState(stopAi: Boolean, resetToDefaultPlacement: Boolean) {
        pendingShowFromHidden = false
        idleTuckJob?.cancel()
        motionJob?.cancel()
        dismissJob?.cancel()
        dismissJob = null
        captureJob?.cancel()
        chatGptExtractJob?.cancel()
        copyPageJob?.cancel()
        isCapturingGoogle = false
        capturingHidden = false
        copyInProgress = false
        activeMorph = null
        dragging = false
        resizing = false
        resumePanelOnBubbleTap = null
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
        chatGptPromptText = null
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
        chatGptExtractJob?.cancel()
        copyPageJob?.cancel()
        isCapturingGoogle = false
        capturingHidden = false
        copyInProgress = false
        activeMorph = null
        dragging = false
        resizing = false
        chat.stop()
        auto.stopAll()
        panel = Panel.Bubble
        bubbleTucked = false
        resumePanelOnBubbleTap = null
        google = GooglePage.Idle
        chatGpt = ChatGptPage.Loading
        chatGptUrl = CHATGPT_HOME
        chatGptPromptText = null
        visible = false
    }

    internal fun dismissFloatOverlay() {
        if (!visible || dismissJob?.isActive == true || isTutorialActive) return
        idleTuckJob?.cancel()
        motionJob?.cancel()
        captureJob?.cancel()
        chatGptExtractJob?.cancel()
        copyPageJob?.cancel()
        isCapturingGoogle = false
        copyInProgress = false
        activeMorph = null
        dragging = false
        resizing = false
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
            resumePanelOnBubbleTap = null
            google = GooglePage.Idle
            chatGpt = ChatGptPage.Loading
            chatGptUrl = CHATGPT_HOME
            chatGptPromptText = null
            revealAlpha.snapTo(1f)
        }
    }

    internal fun handleBubbleTap() {
        if (!visible || capturingHidden || activeMorph != null || isCapturingGoogle) return
        if (tutorialStage == FloatTutorialStage.TapBubble) {
            resumePanelOnBubbleTap = null
            tutorialStage = FloatTutorialStage.MenuItemExplain(0)
            showPanel(Panel.Menu)
            return
        }
        if (isTutorialActive) return
        when (resumePanelOnBubbleTap) {
            Panel.Chat -> showPanel(Panel.Chat)
            Panel.Auto -> if (autoEnabled) showPanel(Panel.Auto) else {
                resumePanelOnBubbleTap = null
                showPanel(Panel.Menu)
            }
            else -> showPanel(Panel.Menu)
        }
    }

    internal fun handleBubbleLongPress() {
        if (!visible || capturingHidden || activeMorph != null || isCapturingGoogle || isTutorialActive) return
        resumePanelOnBubbleTap = null
        showPanel(Panel.Menu)
    }

    internal fun openPanel(next: Panel) {
        if (next == Panel.Auto && !autoEnabled) return
        if (next != Panel.Chat && next != Panel.Auto) {
            resumePanelOnBubbleTap = null
        }
        showPanel(next)
    }

    internal fun openChatGpt(
        extractPageText: suspend () -> String?,
        copyToClipboard: (String) -> Unit
    ) {
        if (!visible || isCapturingGoogle || activeMorph != null) return
        resumePanelOnBubbleTap = null
        chatGptExtractJob?.cancel()
        showPanel(Panel.ChatGpt)
        chatGptExtractJob = scope.launch {
            val extracted = extractPageText()?.trim().orEmpty()
            if (extracted.isNotBlank()) {
                copyToClipboard(extracted)
                chatGptPromptText = extracted
                chatGptPromptNonce += 1
            }
        }
    }

    internal fun copyCurrentPageText(
        extractPageText: suspend () -> String?,
        onCopied: (String) -> Unit,
        onEmpty: () -> Unit
    ) {
        if (copyInProgress) return
        copyPageJob?.cancel()
        copyPageJob = scope.launch {
            copyInProgress = true
            try {
                val extracted = extractPageText()?.trim().orEmpty()
                if (extracted.isNotBlank()) {
                    onCopied(extracted)
                } else {
                    onEmpty()
                }
            } finally {
                copyInProgress = false
            }
        }
    }

    internal fun syncTutorialToolOpenedIfReady() {
        val current = tutorialStage as? FloatTutorialStage.ToolOpening ?: return
        val expectedPanel = when (current.item) {
            FloatMenuItemId.CHAT -> Panel.Chat
            FloatMenuItemId.GOOGLE -> Panel.Google
            FloatMenuItemId.CHATGPT -> Panel.ChatGpt
            FloatMenuItemId.AUTO -> Panel.Auto
            else -> return
        }
        if (panel == expectedPanel && activeMorph == null && !capturingHidden) {
            tutorialStage = FloatTutorialStage.ToolOpenedExplain(current.index, current.item)
        }
    }

    internal fun handleTutorialMenuItemTap(
        item: FloatMenuItemId,
        openGoogle: () -> Unit,
        openChatGpt: () -> Unit,
        copyPage: () -> Unit,
        togglePinning: () -> Unit
    ) {
        val current = tutorialStage as? FloatTutorialStage.MenuItemExplain ?: return
        val queue = buildFloatTutorialQueue(autoEnabled = autoEnabled, safeMode = safeModeEnabled)
        val expected = queue.getOrNull(current.index) ?: return
        if (item != expected) return

        when (item) {
            FloatMenuItemId.CHAT -> {
                // Hide the menu callout right when the tool button is pressed.
                tutorialStage = FloatTutorialStage.ToolOpening(current.index, item)
                openPanel(Panel.Chat)
            }
            FloatMenuItemId.GOOGLE -> {
                tutorialStage = FloatTutorialStage.ToolOpening(current.index, item)
                openGoogle()
            }
            FloatMenuItemId.CHATGPT -> {
                tutorialStage = FloatTutorialStage.ToolOpening(current.index, item)
                openChatGpt()
            }
            FloatMenuItemId.AUTO -> {
                tutorialStage = FloatTutorialStage.ToolOpening(current.index, item)
                openPanel(Panel.Auto)
            }
            FloatMenuItemId.COPY -> {
                copyPage()
                advanceTutorialMenuIndex(current.index)
            }
            FloatMenuItemId.PINNING -> {
                togglePinning()
                advanceTutorialMenuIndex(current.index)
            }
            FloatMenuItemId.EXIT -> {
                advanceTutorialMenuIndex(current.index)
            }
            FloatMenuItemId.CLOSE_FLOAT -> {
                enterFinalVolumeUpTutorial()
            }
        }
    }

    internal fun advanceTutorialMenuIndex(completedIndex: Int) {
        val queue = buildFloatTutorialQueue(autoEnabled = autoEnabled, safeMode = safeModeEnabled)
        val completedItem = queue.getOrNull(completedIndex)
        if (completedItem == FloatMenuItemId.CLOSE_FLOAT || completedIndex + 1 >= queue.size) {
            enterFinalVolumeUpTutorial()
        } else {
            tutorialStage = FloatTutorialStage.MenuItemExplain(completedIndex + 1)
        }
    }

    internal fun handleTutorialOpenedScreenTap() {
        val current = tutorialStage as? FloatTutorialStage.ToolOpenedExplain ?: return
        captureJob?.cancel()
        isCapturingGoogle = false
        capturingHidden = false
        scope.launch {
            if (revealAlpha.value < 1f) {
                revealAlpha.snapTo(1f)
            }
        }
        val queue = buildFloatTutorialQueue(autoEnabled = autoEnabled, safeMode = safeModeEnabled)
        val next = current.index + 1
        if (next >= queue.size) {
            enterFinalVolumeUpTutorial()
        } else {
            tutorialStage = FloatTutorialStage.MenuItemExplain(next)
            showPanel(Panel.Menu)
        }
    }

    private fun enterFinalVolumeUpTutorial() {
        if (tutorialStage == FloatTutorialStage.FinalVolumeUpReminder || dismissJob?.isActive == true) return
        if (!visible) {
            tutorialStage = FloatTutorialStage.FinalVolumeUpReminder
            return
        }
        idleTuckJob?.cancel()
        motionJob?.cancel()
        captureJob?.cancel()
        chatGptExtractJob?.cancel()
        copyPageJob?.cancel()
        isCapturingGoogle = false
        copyInProgress = false
        activeMorph = null
        dragging = false
        resizing = false
        resumePanelOnBubbleTap = null
        dismissJob?.cancel()
        dismissJob = scope.launch {
            revealAlpha.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = FAST_HIDE_MS, easing = FloatlyMotion.curve)
            )
            visible = false
            panel = Panel.Bubble
            bubbleTucked = false
            google = GooglePage.Idle
            chatGpt = ChatGptPage.Loading
            chatGptUrl = CHATGPT_HOME
            chatGptPromptText = null
            revealAlpha.snapTo(1f)
            tutorialStage = FloatTutorialStage.FinalVolumeUpReminder
        }
    }

    internal fun handleChatBack(): Boolean {
        if (!visible || capturingHidden || panel == Panel.Bubble || activeMorph != null) return false
        if (isTutorialActive) {
            if (tutorialStage is FloatTutorialStage.ToolOpenedExplain) {
                handleTutorialOpenedScreenTap()
            }
            return true
        }
        when (panel) {
            Panel.Chat -> {
                resumePanelOnBubbleTap = null
                showPanel(Panel.Menu)
            }
            Panel.Google -> showPanel(Panel.Menu)
            Panel.ChatGpt -> showPanel(Panel.Menu)
            Panel.Auto -> {
                resumePanelOnBubbleTap = null
                showPanel(Panel.Menu)
            }
            Panel.Menu -> {
                resumePanelOnBubbleTap = null
                showPanel(Panel.Bubble, tucked = true)
            }
            Panel.Bubble -> return false
        }
        return true
    }

    internal fun handleOutsideTap() {
        if (!visible || capturingHidden || activeMorph != null || isCapturingGoogle) return
        if (isTutorialActive) {
            if (tutorialStage is FloatTutorialStage.ToolOpenedExplain) {
                handleTutorialOpenedScreenTap()
            }
            return
        }
        when (panel) {
            Panel.Chat -> {
                resumePanelOnBubbleTap = Panel.Chat
                showPanel(Panel.Bubble, tucked = true)
            }
            Panel.Auto -> {
                resumePanelOnBubbleTap = Panel.Auto
                showPanel(Panel.Bubble, tucked = true)
            }
            Panel.Google, Panel.ChatGpt, Panel.Menu -> {
                resumePanelOnBubbleTap = null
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
                if (previous == Panel.ChatGpt) {
                    chatGptExtractJob?.cancel()
                    chatGpt = ChatGptPage.Loading
                    chatGptPromptText = null
                }
                bubbleTucked = targetTucked
                panel = next
                currentBounds = end
                currentRadiusDp = endRadius
            }
            syncTutorialToolOpenedIfReady()
            if (next == Panel.Bubble && !targetTucked) {
                scheduleBubbleTuck()
            }
        }
    }

    private fun scheduleBubbleTuck() {
        idleTuckJob?.cancel()
        if (!visible || panel != Panel.Bubble || dismissJob?.isActive == true || isTutorialActive) return
        idleTuckJob = scope.launch {
            delay(IDLE_TUCK_DELAY_MS)
            if (!visible || panel != Panel.Bubble || dragging || activeMorph != null ||
                isCapturingGoogle || isTutorialActive
            ) {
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
        resumePanelOnBubbleTap = null
        idleTuckJob?.cancel()
        dragging = false
        resizing = false
        captureJob?.cancel()
        captureJob = scope.launch {
            isCapturingGoogle = true
            motionJob?.cancel()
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
            syncTutorialToolOpenedIfReady()
        }
    }

    internal fun finishUpload(id: Long, success: Boolean) {
        val upload = google as? GooglePage.Upload ?: return
        if (upload.id != id) return
        google = if (success) GooglePage.Results(id) else GooglePage.Failed("Gagal mengirim gambar ke Google.")
    }

    internal fun startDrag(stagePointer: Offset) {
        if (!visible || capturingHidden || isCapturingGoogle || activeMorph != null || isTutorialActive) return
        if (panel !in setOf(Panel.Bubble, Panel.Chat, Panel.Auto)) return
        idleTuckJob?.cancel()
        motionJob?.cancel()
        if (panel == Panel.Bubble) {
            bubbleTucked = false
            currentRadiusDp = settledRadiusDp(Panel.Bubble, tucked = false)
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

    internal fun dragTo(stagePointer: Offset) {
        if (!visible || capturingHidden || isCapturingGoogle || activeMorph != null || isTutorialActive) return
        if (panel !in setOf(Panel.Bubble, Panel.Chat, Panel.Auto)) return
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
        dragging = false
        if (!visible || panel !in setOf(Panel.Bubble, Panel.Chat, Panel.Auto) || activeMorph != null) {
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
        if (!visible || capturingHidden || isCapturingGoogle || activeMorph != null ||
            panel != Panel.Chat || isTutorialActive
        ) return
        idleTuckJob?.cancel()
        motionJob?.cancel()
        dragging = false
        resizing = true
        resizeStartPointerStage = stagePointer
        resizeStartBounds = currentBounds
    }

    internal fun resizeTo(stagePointer: Offset) {
        if (!visible || capturingHidden || isCapturingGoogle || activeMorph != null ||
            panel != Panel.Chat || isTutorialActive
        ) return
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
            Panel.Menu -> {
                val menuHeight = computeFloatMenuHeightDp(
                    autoEnabled = autoEnabled,
                    showPinning = !safeModeEnabled
                )
                minOf(safe.height, dp(menuHeight))
            }
        }
        val edgeGap = if (tucked) 0f else gap
        val hidden = if (tucked) width * 0.75f else 0f
        val x = if (side == EdgeSide.Left) {
            safe.left + edgeGap - hidden
        } else {
            safe.right - edgeGap - width + hidden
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
    extractWebViewText: suspend () -> String?,
    onTogglePinning: () -> Boolean,
    onPickImages: () -> Unit,
    onExitToMainMenu: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Force light theme strictly inside Float AI without mutating system bar icon appearance.
    BimaLaunchTheme(darkTheme = false, updateSystemBars = false) {
        val context = LocalContext.current
        val hostActivity = remember(context) { context.findComponentActivity() }
        val coroutineScope = rememberCoroutineScope()
        val density = LocalDensity.current
        val focusManager = LocalFocusManager.current
        val keyboardController = LocalSoftwareKeyboardController.current
        val colors = LocalBimaColors.current

        val chatState by state.chat.state.collectAsState()
        val autoAvailable = remember(chatState) { state.auto.isAutoEnabled() }
        LaunchedEffect(safeMode, autoAvailable) {
            state.updateRuntimeConfig(safeMode = safeMode, autoAvailable = autoAvailable)
        }
        LaunchedEffect(state.visible, state.panel, safeMode, hostActivity) {
            if (!safeMode && hostActivity != null && state.visible && state.panel == Panel.Menu) {
                while (isActive) {
                    ExamPinningState.syncDevicePinState(hostActivity, safeMode)
                    delay(250L)
                }
            }
        }

        val currentCapture by rememberUpdatedState(captureWebViewBitmap)
        val currentExtractText by rememberUpdatedState(extractWebViewText)
        val currentTogglePinning by rememberUpdatedState(onTogglePinning)
        val currentPickImages by rememberUpdatedState(onPickImages)
        val currentExitToMainMenu by rememberUpdatedState(onExitToMainMenu)
        val currentCopiedToast by rememberUpdatedState(strings.overlayCopiedToast)
        val currentEmptyCopyToast by rememberUpdatedState(strings.overlayCopyEmptyToast)
        val currentPinOnToast by rememberUpdatedState(strings.overlayPinningActiveToast)
        val currentPinOffToast by rememberUpdatedState(strings.overlayPinningInactiveToast)

        fun copyText(value: String, showToast: Boolean = true) {
            if (value.isBlank()) return
            val manager = context.getSystemService(ClipboardManager::class.java)
            manager?.setPrimaryClip(ClipData.newPlainText("BimaLaunch", value))
            if (showToast) {
                Toast.makeText(context, currentCopiedToast, Toast.LENGTH_SHORT).show()
            }
        }

        val showPinning = !safeMode
        val devicePinned = ExamPinningState.isDevicePinned
        val tutorialQueue = remember(autoAvailable, safeMode) {
            buildFloatTutorialQueue(autoEnabled = autoAvailable, safeMode = safeMode)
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

            val showRecoveryTutorial = state.tutorialStage == FloatTutorialStage.FinalVolumeUpReminder
            val showVolumeUpTutorial = state.tutorialStage == FloatTutorialStage.WaitingVolumeUp || showRecoveryTutorial
            VolumeUpTutorialDialog(
                visible = showVolumeUpTutorial,
                title = if (showRecoveryTutorial) strings.tutorialRecoveryTitle else strings.tutorialVolUpTitle,
                body = if (showRecoveryTutorial) strings.tutorialRecoveryBody else strings.tutorialVolUpBody
            )

            if (!state.visible || state.stageSize.width <= 0 || state.stageSize.height <= 0) {
                return@BoxWithConstraints
            }

            var stageCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
            var cardCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
            var dragHandleCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
            var resizeHandleCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
            val menuItemBounds = remember { mutableStateMapOf<FloatMenuItemId, ScreenBounds>() }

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
                // Full-stage outside-tap receiver ONLY when an expanded panel is open outside tutorial.
                if (state.panel != Panel.Bubble &&
                    activeMorph == null &&
                    !state.capturingHidden &&
                    !state.isTutorialActive
                ) {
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

                // Floating card (Bubble, Menu, Chat, Google Lens, ChatGPT, or Auto).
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

                val draggable = if (state.isTutorialActive) {
                    Modifier
                } else {
                    Modifier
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
                                    state.dragTo(toStageOffset(dragHandleCoords, change.position))
                                }
                            )
                        }
                }

                val resizable = if (state.isTutorialActive) {
                    Modifier
                } else {
                    Modifier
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
                }

                val currentTutorialStage = state.tutorialStage
                val highlightedMenuItem = (currentTutorialStage as? FloatTutorialStage.MenuItemExplain)?.let {
                    tutorialQueue.getOrNull(it.index)
                }

                val runCopyPage: () -> Unit = {
                    state.copyCurrentPageText(
                        extractPageText = { currentExtractText() },
                        onCopied = { text -> copyText(text, showToast = true) },
                        onEmpty = {
                            Toast.makeText(context, currentEmptyCopyToast, Toast.LENGTH_SHORT).show()
                        }
                    )
                }
                val runTogglePinning: () -> Unit = {
                    val requestedPin = currentTogglePinning()
                    Toast.makeText(
                        context,
                        if (requestedPin) currentPinOnToast else currentPinOffToast,
                        Toast.LENGTH_SHORT
                    ).show()
                    if (hostActivity != null) {
                        coroutineScope.launch {
                            delay(120L)
                            ExamPinningState.syncDevicePinState(hostActivity, safeMode)
                            delay(350L)
                            ExamPinningState.syncDevicePinState(hostActivity, safeMode)
                        }
                    }
                }
                val runOpenGoogle: () -> Unit = {
                    state.openGoogleLens(
                        captureBitmap = { currentCapture() },
                        onFailureToast = { msg ->
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                    )
                }
                val runOpenChatGpt: () -> Unit = {
                    state.openChatGpt(
                        extractPageText = { currentExtractText() },
                        copyToClipboard = { text -> copyText(text, showToast = false) }
                    )
                }

                // Render TapBubble and MenuItemExplain behind the Float card so menu buttons stay clickable;
                // ToolOpenedExplain is rendered above the Float card below.
                if (state.isTutorialActive && currentTutorialStage !is FloatTutorialStage.ToolOpenedExplain) {
                    FloatTutorialOverlayLayer(
                        stage = currentTutorialStage,
                        queue = tutorialQueue,
                        stageSize = state.stageSize,
                        bubbleBounds = displayBounds,
                        menuItemBounds = menuItemBounds,
                        capturingHidden = state.capturingHidden,
                        isMorphing = activeMorph != null,
                        isLeftEdge = state.isLeftEdge,
                        strings = strings,
                        onDismissActionStep = { idx ->
                            state.advanceTutorialMenuIndex(idx)
                        },
                        onCloseOpenedTool = {}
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
                                        autoEnabled = autoAvailable,
                                        showPinning = showPinning,
                                        isDevicePinned = devicePinned,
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
                                        autoEnabled = autoAvailable,
                                        showPinning = showPinning,
                                        isDevicePinned = devicePinned,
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
                                    pulsePrompt = currentTutorialStage == FloatTutorialStage.TapBubble,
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
                                    enabled = true,
                                    autoEnabled = autoAvailable,
                                    showPinning = showPinning,
                                    isDevicePinned = devicePinned,
                                    copyBusy = state.copyInProgress,
                                    highlightedTutorialItem = highlightedMenuItem,
                                    tutorialMode = state.isTutorialActive,
                                    strings = strings,
                                    onItemPositioned = { itemId, coords ->
                                        val stage = stageCoords
                                        if (stage != null && stage.isAttached && coords.isAttached) {
                                            val topLeft = stage.localPositionOf(coords, Offset.Zero)
                                            menuItemBounds[itemId] = ScreenBounds(
                                                left = topLeft.x,
                                                top = topLeft.y,
                                                right = topLeft.x + coords.size.width.toFloat(),
                                                bottom = topLeft.y + coords.size.height.toFloat()
                                            )
                                        }
                                    },
                                    onSelectItem = { itemId ->
                                        if (state.isTutorialActive) {
                                            state.handleTutorialMenuItemTap(
                                                item = itemId,
                                                openGoogle = runOpenGoogle,
                                                openChatGpt = runOpenChatGpt,
                                                copyPage = runCopyPage,
                                                togglePinning = runTogglePinning
                                            )
                                        } else {
                                            when (itemId) {
                                                FloatMenuItemId.CHAT -> state.openPanel(Panel.Chat)
                                                FloatMenuItemId.GOOGLE -> runOpenGoogle()
                                                FloatMenuItemId.CHATGPT -> runOpenChatGpt()
                                                FloatMenuItemId.AUTO -> state.openPanel(Panel.Auto)
                                                FloatMenuItemId.COPY -> runCopyPage()
                                                FloatMenuItemId.PINNING -> runTogglePinning()
                                                FloatMenuItemId.EXIT -> currentExitToMainMenu()
                                                FloatMenuItemId.CLOSE_FLOAT -> state.dismissFloatOverlay()
                                            }
                                        }
                                    }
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
                                onCopyText = { text -> copyText(text, showToast = true) },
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
                                retryCapture = runOpenGoogle
                            )
                            Panel.ChatGpt -> ChatGptContent(
                                page = state.chatGpt,
                                initialUrl = state.chatGptUrl,
                                reloadNonce = state.chatGptReloadNonce,
                                mountWebView = !state.capturingHidden,
                                handleBack = state.visible && state.panel == Panel.ChatGpt && activeMorph == null,
                                pendingPromptNonce = state.chatGptPromptNonce,
                                pendingPromptText = state.chatGptPromptText,
                                onPromptInserted = { insertedNonce ->
                                    if (state.chatGptPromptNonce == insertedNonce) {
                                        state.chatGptPromptText = null
                                    }
                                },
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

                    // Prevent accidental interaction with opened tool panel contents during tutorial walkthrough;
                    // tapping anywhere on the tool closes back to the menu and moves to the next tool.
                    if (currentTutorialStage is FloatTutorialStage.ToolOpenedExplain && !state.capturingHidden) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) { state.handleTutorialOpenedScreenTap() }
                        )
                    }
                }

                // Render the opened-tool tutorial speech bubble ABOVE the opened Float card.
                if (currentTutorialStage is FloatTutorialStage.ToolOpenedExplain) {
                    FloatTutorialOverlayLayer(
                        stage = currentTutorialStage,
                        queue = tutorialQueue,
                        stageSize = state.stageSize,
                        bubbleBounds = displayBounds,
                        menuItemBounds = menuItemBounds,
                        capturingHidden = state.capturingHidden,
                        isMorphing = activeMorph != null,
                        isLeftEdge = state.isLeftEdge,
                        strings = strings,
                        onDismissActionStep = {},
                        onCloseOpenedTool = { state.handleTutorialOpenedScreenTap() }
                    )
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
    autoEnabled: Boolean,
    showPinning: Boolean,
    isDevicePinned: Boolean,
    safeMode: Boolean,
    strings: AppStrings
) {
    when (panel) {
        Panel.Bubble -> BubbleContent(pulsePrompt = false, modifier = Modifier)
        Panel.Menu -> MenuContent(
            enabled = false,
            autoEnabled = autoEnabled,
            showPinning = showPinning,
            isDevicePinned = isDevicePinned,
            copyBusy = false,
            highlightedTutorialItem = null,
            tutorialMode = false,
            strings = strings,
            onItemPositioned = { _, _ -> },
            onSelectItem = {}
        )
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
            pendingPromptNonce = 0,
            pendingPromptText = null,
            onPromptInserted = {},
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
private fun BubbleContent(
    pulsePrompt: Boolean,
    modifier: Modifier
) {
    val pulseScale = if (pulsePrompt) {
        val transition = rememberInfiniteTransition(label = "bubbleTutorialPulse")
        val value by transition.animateFloat(
            initialValue = 0.88f,
            targetValue = 1.15f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "bubblePulseScale"
        )
        value
    } else {
        1f
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(
            Modifier
                .size(BubbleSize)
                .graphicsLayer {
                    scaleX = pulseScale
                    scaleY = pulseScale
                }
                .then(modifier),
            contentAlignment = Alignment.Center
        ) {
            Akar(R.drawable.ic_akar_miniplayer, "Buka Float AI")
        }
    }
}

@Composable
private fun MenuContent(
    enabled: Boolean,
    autoEnabled: Boolean,
    showPinning: Boolean,
    isDevicePinned: Boolean,
    copyBusy: Boolean,
    highlightedTutorialItem: FloatMenuItemId?,
    tutorialMode: Boolean,
    strings: AppStrings,
    onItemPositioned: (FloatMenuItemId, LayoutCoordinates) -> Unit,
    onSelectItem: (FloatMenuItemId) -> Unit
) {
    val scrollState = rememberScrollState()
    var viewportHeightPx by remember { mutableIntStateOf(0) }
    val itemParentMetrics = remember { mutableStateMapOf<FloatMenuItemId, Pair<Float, Float>>() }

    val highlightedMetrics = highlightedTutorialItem?.let { itemParentMetrics[it] }
    LaunchedEffect(highlightedTutorialItem, enabled, viewportHeightPx, scrollState.maxValue, highlightedMetrics) {
        if (!enabled || highlightedTutorialItem == null) return@LaunchedEffect
        val (itemTop, itemHeight) = highlightedMetrics ?: return@LaunchedEffect
        if (viewportHeightPx <= 0 || scrollState.maxValue <= 0) return@LaunchedEffect
        val targetScroll = (itemTop - (viewportHeightPx - itemHeight) * 0.5f)
            .roundToInt()
            .coerceIn(0, scrollState.maxValue)
        if (kotlin.math.abs(scrollState.value - targetScroll) > 4) {
            scrollState.animateScrollTo(
                value = targetScroll,
                animationSpec = tween(durationMillis = 240, easing = BimaMotion.EaseOutSnappy)
            )
        }
    }

    val trackPositioned: (FloatMenuItemId, LayoutCoordinates) -> Unit = { itemId, coords ->
        if (coords.isAttached) {
            itemParentMetrics[itemId] = coords.positionInParent().y to coords.size.height.toFloat()
            onItemPositioned(itemId, coords)
        }
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .width(BubbleSize)
                .fillMaxHeight()
                .onSizeChanged { viewportHeightPx = it.height }
                .verticalScroll(scrollState)
                .padding(vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            MenuItem(
                itemId = FloatMenuItemId.CHAT,
                label = "Chat",
                icon = R.drawable.ic_akar_chat_bubble,
                enabled = enabled,
                highlightedTutorialItem = highlightedTutorialItem,
                tutorialMode = tutorialMode,
                onPositioned = trackPositioned
            ) { onSelectItem(FloatMenuItemId.CHAT) }

            MenuItem(
                itemId = FloatMenuItemId.GOOGLE,
                label = "Google",
                icon = R.drawable.ic_akar_search,
                enabled = enabled,
                highlightedTutorialItem = highlightedTutorialItem,
                tutorialMode = tutorialMode,
                onPositioned = trackPositioned
            ) { onSelectItem(FloatMenuItemId.GOOGLE) }

            MenuItem(
                itemId = FloatMenuItemId.CHATGPT,
                label = "ChatGPT",
                icon = R.drawable.ic_chatgpt,
                enabled = enabled,
                highlightedTutorialItem = highlightedTutorialItem,
                tutorialMode = tutorialMode,
                onPositioned = trackPositioned
            ) { onSelectItem(FloatMenuItemId.CHATGPT) }

            if (autoEnabled) {
                MenuItem(
                    itemId = FloatMenuItemId.AUTO,
                    label = "Auto",
                    icon = R.drawable.ic_settings_auto_awesome,
                    enabled = enabled,
                    highlightedTutorialItem = highlightedTutorialItem,
                    tutorialMode = tutorialMode,
                    onPositioned = trackPositioned
                ) { onSelectItem(FloatMenuItemId.AUTO) }
            }

            MenuItem(
                itemId = FloatMenuItemId.COPY,
                label = strings.overlayCopyPageAction,
                icon = R.drawable.ic_akar_copy,
                enabled = enabled && !copyBusy,
                highlightedTutorialItem = highlightedTutorialItem,
                tutorialMode = tutorialMode,
                onPositioned = trackPositioned
            ) { onSelectItem(FloatMenuItemId.COPY) }

            if (showPinning) {
                MenuItem(
                    itemId = FloatMenuItemId.PINNING,
                    label = strings.overlayPinningAction,
                    icon = if (isDevicePinned) R.drawable.ic_akar_pin_off else R.drawable.ic_akar_pin,
                    enabled = enabled,
                    highlightedTutorialItem = highlightedTutorialItem,
                    tutorialMode = tutorialMode,
                    onPositioned = trackPositioned
                ) { onSelectItem(FloatMenuItemId.PINNING) }
            }

            MenuItem(
                itemId = FloatMenuItemId.EXIT,
                label = "Kembali ke menu utama",
                icon = R.drawable.ic_akar_chevron_left,
                enabled = enabled,
                highlightedTutorialItem = highlightedTutorialItem,
                tutorialMode = tutorialMode,
                onPositioned = trackPositioned
            ) { onSelectItem(FloatMenuItemId.EXIT) }

            MenuItem(
                itemId = FloatMenuItemId.CLOSE_FLOAT,
                label = strings.overlayCloseFloatAction,
                icon = R.drawable.ic_akar_cross,
                enabled = enabled,
                highlightedTutorialItem = highlightedTutorialItem,
                tutorialMode = tutorialMode,
                onPositioned = trackPositioned
            ) { onSelectItem(FloatMenuItemId.CLOSE_FLOAT) }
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
private fun MenuItem(
    itemId: FloatMenuItemId,
    label: String,
    icon: Int,
    enabled: Boolean,
    highlightedTutorialItem: FloatMenuItemId?,
    tutorialMode: Boolean,
    onPositioned: (FloatMenuItemId, LayoutCoordinates) -> Unit,
    onClick: () -> Unit
) {
    val colors = LocalBimaColors.current
    val isHighlighted = highlightedTutorialItem == itemId
    val itemAlpha = when {
        highlightedTutorialItem == null -> 1f
        isHighlighted -> 1f
        else -> 0.36f
    }
    val allowClick = enabled && (!tutorialMode || isHighlighted)
    val interaction = if (allowClick) {
        Modifier.clickable(role = Role.Button, onClick = onClick)
    } else {
        Modifier
    }
    val ringModifier = if (isHighlighted) {
        Modifier
            .background(colors.primary.copy(alpha = 0.12f))
            .border(1.5.dp, colors.primary, BimaShape.Medium)
    } else {
        Modifier
    }
    val tint = if (isHighlighted) colors.primary else colors.textPrimary

    Box(
        Modifier
            .size(MenuRow)
            .onGloballyPositioned { coords -> onPositioned(itemId, coords) }
            .graphicsLayer { alpha = itemAlpha }
            .clip(BimaShape.Medium)
            .then(ringModifier)
            .then(interaction),
        contentAlignment = Alignment.Center
    ) {
        Akar(icon, label, tint = tint, size = 26.dp)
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
    pendingPromptNonce: Int,
    pendingPromptText: String?,
    onPromptInserted: (Int) -> Unit,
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
                pendingPromptNonce = pendingPromptNonce,
                pendingPromptText = pendingPromptText,
                onPromptInserted = onPromptInserted,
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

private tailrec fun Context.findComponentActivity(): ComponentActivity? = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> baseContext.findComponentActivity()
    else -> null
}
