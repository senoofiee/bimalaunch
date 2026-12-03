package com.ren42377.bimalaunch.ui.exam

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.ren42377.bimalaunch.R
import com.ren42377.bimalaunch.ui.ai.Akar
import com.ren42377.bimalaunch.ui.strings.AppStrings
import com.ren42377.bimalaunch.ui.theme.BimaMotion
import com.ren42377.bimalaunch.ui.theme.BimaShape
import com.ren42377.bimalaunch.ui.theme.LocalBimaColors
import kotlin.math.roundToInt

internal enum class FloatMenuItemId {
    CHAT,
    GOOGLE,
    CHATGPT,
    AUTO,
    COPY,
    PINNING,
    EXIT,
    CLOSE_FLOAT;

    val opensToolPanel: Boolean
        get() = this == CHAT || this == GOOGLE || this == CHATGPT || this == AUTO
}

internal sealed interface FloatTutorialStage {
    data object None : FloatTutorialStage
    data object WaitingVolumeUp : FloatTutorialStage
    data object TapBubble : FloatTutorialStage
    data class MenuItemExplain(val index: Int) : FloatTutorialStage
    data class ToolOpening(val index: Int, val item: FloatMenuItemId) : FloatTutorialStage
    data class ToolOpenedExplain(val index: Int, val item: FloatMenuItemId) : FloatTutorialStage
}

internal fun buildFloatTutorialQueue(
    autoEnabled: Boolean,
    safeMode: Boolean
): List<FloatMenuItemId> = buildList {
    add(FloatMenuItemId.CHAT)
    add(FloatMenuItemId.GOOGLE)
    add(FloatMenuItemId.CHATGPT)
    if (autoEnabled) {
        add(FloatMenuItemId.AUTO)
    }
    add(FloatMenuItemId.COPY)
    if (!safeMode) {
        add(FloatMenuItemId.PINNING)
    }
    add(FloatMenuItemId.EXIT)
    add(FloatMenuItemId.CLOSE_FLOAT)
}

internal fun menuItemDescription(item: FloatMenuItemId, strings: AppStrings): String = when (item) {
    FloatMenuItemId.CHAT -> strings.tutorialMenuChatDesc
    FloatMenuItemId.GOOGLE -> strings.tutorialMenuGoogleDesc
    FloatMenuItemId.CHATGPT -> strings.tutorialMenuChatGptDesc
    FloatMenuItemId.AUTO -> strings.tutorialMenuAutoDesc
    FloatMenuItemId.COPY -> strings.tutorialMenuCopyDesc
    FloatMenuItemId.PINNING -> strings.tutorialMenuPinDesc
    FloatMenuItemId.EXIT -> strings.tutorialMenuExitDesc
    FloatMenuItemId.CLOSE_FLOAT -> strings.tutorialMenuCloseDesc
}

internal fun openedToolDescription(item: FloatMenuItemId, strings: AppStrings): String = when (item) {
    FloatMenuItemId.CHAT -> strings.tutorialOpenChatDesc
    FloatMenuItemId.GOOGLE -> strings.tutorialOpenGoogleDesc
    FloatMenuItemId.CHATGPT -> strings.tutorialOpenChatGptDesc
    FloatMenuItemId.AUTO -> strings.tutorialOpenAutoDesc
    else -> menuItemDescription(item, strings)
}

private enum class CalloutPointerSide {
    NONE,
    LEFT,
    RIGHT
}

/**
 * Initial modal shown on first entry into the exam WebView explaining that pressing physical
 * Volume Up reveals the Float overlay and dismisses the dialog.
 */
@Composable
internal fun VolumeUpTutorialDialog(
    visible: Boolean,
    strings: AppStrings
) {
    val colors = LocalBimaColors.current
    BackHandler(enabled = visible) {
        // Consume back while waiting for the required Volume Up press.
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(240, easing = BimaMotion.EaseOutSnappy)),
        exit = fadeOut(tween(180, easing = BimaMotion.EaseOutSnappy))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.46f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {}
                .systemBarsPadding()
                .imePadding()
                .padding(horizontal = 24.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = BimaShape.Large,
                color = colors.surfaceElevated,
                border = BorderStroke(1.dp, colors.borderSubtle),
                shadowElevation = 10.dp,
                modifier = Modifier
                    .widthIn(max = 360.dp)
                    .fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    AnimatedVolumeUpBadge()

                    Text(
                        text = strings.tutorialVolUpTitle,
                        style = MaterialTheme.typography.headlineMedium,
                        color = colors.textPrimary
                    )

                    Text(
                        text = strings.tutorialVolUpBody,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun AnimatedVolumeUpBadge() {
    val colors = LocalBimaColors.current
    val transition = rememberInfiniteTransition(label = "volUpTutorialBadge")
    val nudgeY by transition.animateFloat(
        initialValue = 0f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 1500
                0f at 0
                -8f at 220
                0f at 440
                -5f at 640
                0f at 860
                0f at 1500
            },
            repeatMode = RepeatMode.Restart
        ),
        label = "volUpNudgeY"
    )
    val scale by transition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "volUpScale"
    )

    Box(
        modifier = Modifier
            .size(64.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(colors.primary.copy(alpha = 0.12f))
            .border(1.5.dp, colors.primary.copy(alpha = 0.45f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(id = R.drawable.ic_akar_arrow_up),
            contentDescription = null,
            tint = colors.primary,
            modifier = Modifier
                .size(26.dp)
                .graphicsLayer {
                    translationY = nudgeY
                }
        )
    }
}

/**
 * Interactive speech-bubble guidance layer rendered over the Float overlay while first-time
 * tutorial stages (bubble tap, menu tool descriptions, and opened-tool hints) are active.
 */
@Composable
internal fun FloatTutorialOverlayLayer(
    stage: FloatTutorialStage,
    queue: List<FloatMenuItemId>,
    stageSize: IntSize,
    bubbleBounds: ScreenBounds,
    menuItemBounds: Map<FloatMenuItemId, ScreenBounds>,
    capturingHidden: Boolean,
    isMorphing: Boolean,
    isLeftEdge: Boolean,
    strings: AppStrings,
    onDismissActionStep: (Int) -> Unit,
    onCloseOpenedTool: () -> Unit
) {
    if (capturingHidden || isMorphing || stageSize.width <= 0 || stageSize.height <= 0) return

    val density = LocalDensity.current
    val paddingPx = with(density) { 14.dp.toPx() }
    val gapPx = with(density) { 10.dp.toPx() }

    // Place full-stage tap receiver behind menu item during non-panel MenuItemExplain so
    // tapping either the highlighted button OR anywhere else cleanly advances; during
    // ToolOpenedExplain place it on top so tapping anywhere closes the opened tool at once.
    if (stage is FloatTutorialStage.ToolOpenedExplain) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onCloseOpenedTool
                )
        )
    } else if (stage is FloatTutorialStage.MenuItemExplain &&
        queue.getOrNull(stage.index)?.opensToolPanel == false
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { onDismissActionStep(stage.index) }
                )
        )
    }

    var calloutSize by remember { mutableStateOf(IntSize.Zero) }
    val showCallout = stage is FloatTutorialStage.TapBubble ||
        stage is FloatTutorialStage.MenuItemExplain ||
        stage is FloatTutorialStage.ToolOpenedExplain

    AnimatedVisibility(
        visible = showCallout,
        enter = fadeIn(tween(200, easing = BimaMotion.EaseOutSnappy)) +
            scaleIn(initialScale = 0.92f, animationSpec = tween(220, easing = BimaMotion.EaseOutSnappy)),
        exit = fadeOut(tween(140, easing = BimaMotion.EaseOutSnappy)) +
            scaleOut(targetScale = 0.94f, animationSpec = tween(140, easing = BimaMotion.EaseOutSnappy))
    ) {
        val pointerSide: CalloutPointerSide
        val anchorRect: ScreenBounds
        var stepBadge: String? = null
        var title: String? = null
        var body: String = ""
        var footerHint: String? = null

        when (stage) {
            FloatTutorialStage.TapBubble -> {
                anchorRect = bubbleBounds
                pointerSide = if (isLeftEdge) CalloutPointerSide.LEFT else CalloutPointerSide.RIGHT
                title = strings.tutorialBubbleTitle
                body = strings.tutorialBubbleBody
            }
            is FloatTutorialStage.MenuItemExplain -> {
                val item = queue.getOrNull(stage.index)
                anchorRect = (item?.let { menuItemBounds[it] }) ?: bubbleBounds
                pointerSide = if (isLeftEdge) CalloutPointerSide.LEFT else CalloutPointerSide.RIGHT
                stepBadge = "${stage.index + 1}/${queue.size}"
                body = item?.let { menuItemDescription(it, strings) }.orEmpty()
                footerHint = if (item?.opensToolPanel == false) strings.tutorialTapAnywhereHint else null
            }
            is FloatTutorialStage.ToolOpenedExplain -> {
                anchorRect = bubbleBounds
                pointerSide = CalloutPointerSide.NONE
                stepBadge = "${stage.index + 1}/${queue.size}"
                body = openedToolDescription(stage.item, strings)
                footerHint = strings.tutorialTapAnywhereHint
            }
            else -> {
                anchorRect = bubbleBounds
                pointerSide = CalloutPointerSide.NONE
            }
        }

        val widthPx = calloutSize.width.toFloat().coerceAtLeast(1f)
        val heightPx = calloutSize.height.toFloat().coerceAtLeast(1f)
        val maxLeft = (stageSize.width - paddingPx - widthPx).coerceAtLeast(paddingPx)
        val maxTop = (stageSize.height - paddingPx - heightPx).coerceAtLeast(paddingPx)

        val offset = if (pointerSide == CalloutPointerSide.NONE) {
            val centeredX = ((stageSize.width - widthPx) * 0.5f).coerceIn(paddingPx, maxLeft)
            val spaceAbove = anchorRect.top - paddingPx
            val spaceBelow = stageSize.height - anchorRect.bottom - paddingPx
            val y = when {
                spaceAbove >= heightPx + gapPx -> anchorRect.top - heightPx - gapPx
                spaceBelow >= heightPx + gapPx -> anchorRect.bottom + gapPx
                else -> paddingPx
            }.coerceIn(paddingPx, maxTop)
            IntOffset(centeredX.roundToInt(), y.roundToInt())
        } else {
            val rawX = if (pointerSide == CalloutPointerSide.RIGHT) {
                anchorRect.left - gapPx - widthPx
            } else {
                anchorRect.right + gapPx
            }
            val clampedX = rawX.coerceIn(paddingPx, maxLeft)
            val clampedY = (anchorRect.centerY - heightPx * 0.5f).coerceIn(paddingPx, maxTop)
            IntOffset(clampedX.roundToInt(), clampedY.roundToInt())
        }

        val arrowOffsetFraction = if (heightPx > 1f) {
            ((anchorRect.centerY - offset.y) / heightPx).coerceIn(0.22f, 0.78f)
        } else {
            0.5f
        }

        Box(
            modifier = Modifier
                .offset { offset }
                .onSizeChanged { calloutSize = it }
        ) {
            SpeechCalloutBubble(
                stepBadge = stepBadge,
                title = title,
                body = body,
                footerHint = footerHint,
                pointerSide = pointerSide,
                arrowYFraction = arrowOffsetFraction
            )
        }
    }
}

@Composable
private fun SpeechCalloutBubble(
    stepBadge: String?,
    title: String?,
    body: String,
    footerHint: String?,
    pointerSide: CalloutPointerSide,
    arrowYFraction: Float
) {
    val colors = LocalBimaColors.current
    val bubbleMaxWidth = if (pointerSide == CalloutPointerSide.NONE) 280.dp else 224.dp

    Row(verticalAlignment = Alignment.CenterVertically) {
        if (pointerSide == CalloutPointerSide.LEFT) {
            CalloutPointerArrow(pointsLeft = true, yFraction = arrowYFraction)
        }

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colors.surfaceElevated,
            border = BorderStroke(1.5.dp, colors.primary.copy(alpha = 0.5f)),
            shadowElevation = 8.dp,
            modifier = Modifier.widthIn(max = bubbleMaxWidth)
        ) {
            AnimatedContent(
                targetState = Triple(title, body, footerHint),
                transitionSpec = {
                    (fadeIn(tween(180, easing = BimaMotion.EaseOutSnappy)) +
                        slideInVertically(
                            initialOffsetY = { it / 6 },
                            animationSpec = tween(180, easing = BimaMotion.EaseOutSnappy)
                        )) togetherWith fadeOut(tween(110, easing = BimaMotion.EaseOutSnappy))
                },
                label = "tutorialBubbleContent"
            ) { (currentTitle, currentBody, currentFooter) ->
                Column(
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 11.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(colors.primary.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Akar(
                                icon = R.drawable.ic_akar_chat_bubble,
                                tint = colors.primary,
                                size = 12.dp
                            )
                        }
                        if (!currentTitle.isNullOrBlank()) {
                            Text(
                                text = currentTitle,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.textPrimary,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                        }
                        if (!stepBadge.isNullOrBlank()) {
                            Spacer(modifier = Modifier.weight(1f))
                            Text(
                                text = stepBadge,
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.primary,
                                modifier = Modifier
                                    .clip(BimaShape.Pill)
                                    .background(colors.primary.copy(alpha = 0.12f))
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Text(
                        text = currentBody,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textPrimary
                    )

                    if (!currentFooter.isNullOrBlank()) {
                        Text(
                            text = currentFooter,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.primary
                        )
                    }
                }
            }
        }

        if (pointerSide == CalloutPointerSide.RIGHT) {
            CalloutPointerArrow(pointsLeft = false, yFraction = arrowYFraction)
        }
    }
}

@Composable
private fun CalloutPointerArrow(
    pointsLeft: Boolean,
    yFraction: Float
) {
    val fill = LocalBimaColors.current.surfaceElevated
    val stroke = LocalBimaColors.current.primary.copy(alpha = 0.5f)
    Canvas(modifier = Modifier.size(width = 8.dp, height = 36.dp)) {
        val midY = (size.height * yFraction).coerceIn(8f, size.height - 8f)
        val halfBase = 6.dp.toPx()
        val path = Path().apply {
            if (pointsLeft) {
                moveTo(size.width, midY - halfBase)
                lineTo(0f, midY)
                lineTo(size.width, midY + halfBase)
            } else {
                moveTo(0f, midY - halfBase)
                lineTo(size.width, midY)
                lineTo(0f, midY + halfBase)
            }
            close()
        }
        drawPath(path = path, color = fill)
        drawLine(
            color = stroke,
            start = androidx.compose.ui.geometry.Offset(if (pointsLeft) size.width else 0f, midY - halfBase),
            end = androidx.compose.ui.geometry.Offset(if (pointsLeft) 0f else size.width, midY),
            strokeWidth = 1.5.dp.toPx()
        )
        drawLine(
            color = stroke,
            start = androidx.compose.ui.geometry.Offset(if (pointsLeft) 0f else size.width, midY),
            end = androidx.compose.ui.geometry.Offset(if (pointsLeft) size.width else 0f, midY + halfBase),
            strokeWidth = 1.5.dp.toPx()
        )
    }
}
