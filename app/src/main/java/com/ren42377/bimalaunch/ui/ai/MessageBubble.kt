package com.ren42377.bimalaunch.ui.ai

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ren42377.bimalaunch.R
import com.ren42377.bimalaunch.ai.chat.Attachment
import com.ren42377.bimalaunch.ai.chat.Message
import com.ren42377.bimalaunch.ai.chat.MessageSegment
import com.ren42377.bimalaunch.ai.chat.Role as ChatRole
import com.ren42377.bimalaunch.ui.theme.BimaMotion
import com.ren42377.bimalaunch.ui.theme.BimaShape
import com.ren42377.bimalaunch.ui.theme.LocalBimaColors
import kotlinx.coroutines.delay

private val UserBubbleShape = RoundedCornerShape(
    topStart = 18.dp,
    topEnd = 18.dp,
    bottomStart = 18.dp,
    bottomEnd = 6.dp
)

/**
 * Message bubble styled with BimaLaunch colors:
 * right-aligned filled bubble for user messages with long-press Copy/Edit actions,
 * and borderless assistant layout with collapsible Thinking stream, Tool rows,
 * live streaming text to Markdown, and copy/regenerate actions.
 */
@Composable
fun MessageBubble(
    message: Message,
    attachmentBytes: (Attachment) -> ByteArray?,
    userActionsOpen: Boolean,
    onToggleUserActions: () -> Unit,
    onDismissUserActions: () -> Unit,
    onCopy: (String) -> Unit,
    onEditUserMessage: ((String) -> Unit)?,
    onRegenerate: ((String) -> Unit)?,
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    if (message.role == ChatRole.User) {
        UserMessageBubble(
            message = message,
            attachmentBytes = attachmentBytes,
            actionsOpen = userActionsOpen,
            onToggleActions = onToggleUserActions,
            onDismissActions = onDismissUserActions,
            onCopy = onCopy,
            onEdit = onEditUserMessage?.let { edit -> { edit(message.id) } },
            modifier = modifier
        )
    } else {
        AssistantMessageContent(
            segments = message.displaySegments,
            plainText = message.text,
            streaming = false,
            onCopy = onCopy,
            onRegenerate = if (message.isError) null else onRegenerate?.let { regen -> { regen(message.id) } },
            onRetry = onRetry,
            modifier = modifier
        )
    }
}

@Composable
fun StreamingAssistantBubble(
    segments: List<MessageSegment>,
    modifier: Modifier = Modifier
) {
    val colors = LocalBimaColors.current
    if (segments.isEmpty()) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                strokeWidth = 1.6.dp,
                color = colors.textSecondary
            )
            Text(
                text = "Berpikir...",
                style = MaterialTheme.typography.labelMedium,
                color = colors.textSecondary
            )
        }
    } else {
        AssistantMessageContent(
            segments = segments,
            plainText = "",
            streaming = true,
            onCopy = {},
            onRegenerate = null,
            onRetry = null,
            modifier = modifier
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun UserMessageBubble(
    message: Message,
    attachmentBytes: (Attachment) -> ByteArray?,
    actionsOpen: Boolean,
    onToggleActions: () -> Unit,
    onDismissActions: () -> Unit,
    onCopy: (String) -> Unit,
    onEdit: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val colors = LocalBimaColors.current
    val haptics = LocalHapticFeedback.current
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (message.attachments.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                message.attachments.forEach { attachment ->
                    AttachmentPreviewThumb(
                        attachment = attachment,
                        attachmentBytes = attachmentBytes,
                        size = 76.dp
                    )
                }
            }
        }
        if (message.text.isNotBlank()) {
            Box(
                modifier = Modifier
                    .widthIn(max = 224.dp)
                    .clip(UserBubbleShape)
                    .background(colors.primary)
                    .combinedClickable(
                        onClick = { if (actionsOpen) onDismissActions() },
                        onLongClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onToggleActions()
                        }
                    )
                    .padding(horizontal = 13.dp, vertical = 9.dp)
            ) {
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onPrimary
                )
            }
        }

        AnimatedVisibility(
            visible = actionsOpen && message.text.isNotBlank(),
            enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(BimaMotion.fastTween()),
            exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(BimaMotion.fastTween())
        ) {
            Surface(
                shape = BimaShape.Medium,
                color = colors.surfaceCard,
                border = BorderStroke(1.dp, colors.borderSubtle),
                shadowElevation = 2.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BubbleActionButton(
                        icon = R.drawable.ic_akar_copy,
                        label = "Salin",
                        onClick = {
                            onCopy(message.text)
                            onDismissActions()
                        }
                    )
                    if (onEdit != null) {
                        BubbleActionButton(
                            icon = R.drawable.ic_akar_edit,
                            label = "Edit",
                            onClick = {
                                onDismissActions()
                                onEdit()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BubbleActionButton(
    icon: Int,
    label: String,
    onClick: () -> Unit
) {
    val colors = LocalBimaColors.current
    Row(
        modifier = Modifier
            .clip(BimaShape.Pill)
            .background(colors.surfaceElevated)
            .border(1.dp, colors.borderSubtle, BimaShape.Pill)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Akar(icon = icon, tint = colors.textPrimary, size = 14.dp)
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = colors.textPrimary
        )
    }
}

@Composable
private fun AssistantMessageContent(
    segments: List<MessageSegment>,
    plainText: String,
    streaming: Boolean,
    onCopy: (String) -> Unit,
    onRegenerate: (() -> Unit)?,
    onRetry: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val colors = LocalBimaColors.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        segments.forEach { segment ->
            when (segment) {
                is MessageSegment.Thinking -> ThinkingSegmentRow(segment = segment)
                is MessageSegment.Tool -> ToolSegmentRow(segment = segment)
                is MessageSegment.Prose -> if (segment.text.isNotBlank()) {
                    AnimatedContent(
                        targetState = streaming,
                        transitionSpec = {
                            fadeIn(BimaMotion.fastTween()) togetherWith fadeOut(BimaMotion.fastTween())
                        },
                        label = "proseRenderMode"
                    ) { isStreaming ->
                        if (isStreaming) {
                            Text(
                                text = segment.text,
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.textPrimary,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            MarkdownMessage(
                                content = segment.text,
                                onCopyCode = onCopy,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
                is MessageSegment.Error -> ErrorSegmentBubble(
                    segment = segment,
                    onRetry = if (!streaming && segment.retryable) onRetry else null
                )
            }
        }

        if (!streaming && plainText.isNotBlank()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconAction(
                    icon = R.drawable.ic_akar_copy,
                    label = "Salin balasan",
                    size = 30.dp,
                    iconSize = 14.dp
                ) { onCopy(plainText) }
                if (onRegenerate != null) {
                    IconAction(
                        icon = R.drawable.ic_akar_arrow_clockwise,
                        label = "Buat ulang balasan",
                        size = 30.dp,
                        iconSize = 14.dp,
                        onClick = onRegenerate
                    )
                }
            }
        }
    }
}

@Composable
private fun ErrorSegmentBubble(
    segment: MessageSegment.Error,
    onRetry: (() -> Unit)?
) {
    val colors = LocalBimaColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(BimaShape.Medium)
            .background(colors.error.copy(alpha = 0.08f))
            .border(1.dp, colors.error.copy(alpha = 0.35f), BimaShape.Medium)
            .padding(horizontal = 11.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Akar(
                icon = R.drawable.ic_akar_alert,
                label = "Kesalahan",
                tint = colors.error,
                size = 16.dp,
                modifier = Modifier.padding(top = 2.dp)
            )
            Text(
                text = segment.message,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.error,
                modifier = Modifier.weight(1f)
            )
        }
        if (onRetry != null) {
            Action(
                label = "Coba lagi",
                icon = R.drawable.ic_akar_arrow_clockwise,
                compact = true,
                onClick = onRetry
            )
        }
    }
}

/**
 * Displays live-streaming reasoning text expanded while the model is actively thinking,
 * auto-scrolling to the latest thought line and collapsing cleanly once thinking completes.
 */
@Composable
private fun ThinkingSegmentRow(segment: MessageSegment.Thinking) {
    val colors = LocalBimaColors.current
    var userToggled by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(!segment.done) }

    LaunchedEffect(segment.done) {
        if (!userToggled) {
            expanded = !segment.done
        }
    }

    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = BimaMotion.fastTween(),
        label = "thinkingChevron"
    )
    var liveMillis by remember(segment.done) { mutableLongStateOf(segment.millis) }
    LaunchedEffect(segment.done) {
        if (segment.done) {
            liveMillis = segment.millis
            return@LaunchedEffect
        }
        val started = System.currentTimeMillis() - segment.millis.coerceAtLeast(0L)
        while (true) {
            liveMillis = (System.currentTimeMillis() - started).coerceAtLeast(0L)
            delay(250L)
        }
    }

    val seconds = (liveMillis / 1000L).toInt()
    val label = when {
        !segment.done && seconds <= 0 -> "Sedang berpikir..."
        !segment.done -> "Berpikir ${seconds} dtk..."
        seconds <= 0 -> "Proses berpikir"
        else -> "Berpikir ${seconds} dtk"
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .clip(BimaShape.Small)
                .clickable {
                    userToggled = true
                    expanded = !expanded
                }
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (!segment.done) {
                CircularProgressIndicator(
                    modifier = Modifier.size(11.dp),
                    strokeWidth = 1.4.dp,
                    color = colors.textSecondary
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = colors.textSecondary
            )
            Akar(
                icon = R.drawable.ic_akar_chevron_down,
                tint = colors.textSecondary,
                size = 12.dp,
                modifier = Modifier.rotate(rotation)
            )
        }
        AnimatedVisibility(
            visible = expanded && segment.text.isNotBlank(),
            enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(BimaMotion.fastTween()),
            exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(BimaMotion.fastTween())
        ) {
            val streamScroll = rememberScrollState()
            LaunchedEffect(segment.text.length, segment.done) {
                if (!segment.done) {
                    streamScroll.scrollTo(streamScroll.maxValue)
                }
            }
            val bodyModifier = if (!segment.done) {
                Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 2.dp)
                    .clip(BimaShape.Small)
                    .background(colors.surfaceCard.copy(alpha = 0.72f))
                    .border(1.dp, colors.borderSubtle, BimaShape.Small)
                    .heightIn(max = 132.dp)
                    .verticalScroll(streamScroll)
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            } else {
                Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 2.dp)
                    .clip(BimaShape.Small)
                    .background(colors.surfaceCard.copy(alpha = 0.5f))
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            }
            Text(
                text = segment.text.trim(),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
                modifier = bodyModifier
            )
        }
    }
}

@Composable
private fun ToolSegmentRow(segment: MessageSegment.Tool) {
    val colors = LocalBimaColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (segment.running) {
            CircularProgressIndicator(
                modifier = Modifier.size(12.dp),
                strokeWidth = 1.5.dp,
                color = colors.textSecondary
            )
        } else {
            Akar(
                icon = if (segment.ok) R.drawable.ic_akar_check else R.drawable.ic_akar_cross,
                tint = if (segment.ok) colors.textSecondary else colors.error,
                size = 12.dp
            )
        }
        Text(
            text = toolDisplayName(segment.name),
            style = MaterialTheme.typography.labelMedium,
            color = colors.textSecondary,
            maxLines = 1
        )
        if (segment.argument.isNotBlank()) {
            Text(
                text = segment.argument,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textDisabled,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
        }
    }
}

@Composable
internal fun AttachmentPreviewThumb(
    attachment: Attachment,
    attachmentBytes: (Attachment) -> ByteArray?,
    size: Dp,
    modifier: Modifier = Modifier
) {
    val colors = LocalBimaColors.current
    val bitmap = remember(attachment.id) {
        if (!attachment.mime.startsWith("image/")) {
            null
        } else {
            attachmentBytes(attachment)?.let { data ->
                runCatching { BitmapFactory.decodeByteArray(data, 0, data.size)?.asImageBitmap() }.getOrNull()
            }
        }
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(BimaShape.Medium)
            .background(colors.surfaceCard)
            .border(1.dp, colors.borderSubtle, BimaShape.Medium),
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = attachment.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Akar(R.drawable.ic_akar_image, tint = colors.textSecondary, size = 20.dp)
        }
    }
}

private fun toolDisplayName(name: String): String = when (name) {
    "view_chat_images" -> "Membuka gambar riwayat"
    "capture_webview" -> "Menangkap halaman WebView"
    "web_search" -> "Mencari di web"
    "read_web_page" -> "Membaca halaman"
    else -> name
}
