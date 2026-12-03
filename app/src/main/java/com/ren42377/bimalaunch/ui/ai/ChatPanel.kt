package com.ren42377.bimalaunch.ui.ai

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ren42377.bimalaunch.R
import com.ren42377.bimalaunch.ai.chat.Attachment
import com.ren42377.bimalaunch.ai.chat.ChatController
import com.ren42377.bimalaunch.ai.chat.Message
import com.ren42377.bimalaunch.ai.chat.Role as ChatRole
import com.ren42377.bimalaunch.ui.theme.BimaMotion
import com.ren42377.bimalaunch.ui.theme.BimaShape
import com.ren42377.bimalaunch.ui.theme.LocalBimaColors

private val ComposerShape = RoundedCornerShape(22.dp)

@Composable
fun ChatPanel(
    chat: ChatController,
    handleBack: Boolean = true,
    onPickImages: () -> Unit,
    onCopyText: (String) -> Unit,
    onBack: () -> Unit
) {
    val state by chat.state.collectAsState()
    val draft by chat.draft.collectAsState()
    val editingMessageId by chat.editingMessageId.collectAsState()
    val attachments by chat.attachments.collectAsState()
    val streamingSegments by chat.streamingSegments.collectAsState()
    val busy by chat.busy.collectAsState()
    val importing by chat.loadingAttachment.collectAsState()
    val error by chat.error.collectAsState()
    val conversation = state.conversations.find { it.id == state.selectedId }
    val activeModel = state.resolve(conversation)
    var showHistory by remember { mutableStateOf(false) }
    var showModelPicker by remember { mutableStateOf(false) }
    var activeUserActionsId by remember { mutableStateOf<String?>(null) }
    val colors = LocalBimaColors.current

    BackHandler(enabled = handleBack && showHistory && !showModelPicker) {
        showHistory = false
    }
    BackHandler(enabled = handleBack && showModelPicker) {
        showModelPicker = false
    }

    // Auto-select or start a conversation whenever a configured model exists so chat opens ready to type.
    LaunchedEffect(state.providers, state.conversations.size, state.selectedId) {
        chat.ensureActiveConversation()
        activeUserActionsId = null
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconAction(
                    icon = R.drawable.ic_akar_chevron_left,
                    label = "Kembali",
                    size = 34.dp,
                    iconSize = 18.dp
                ) {
                    if (showHistory) showHistory = false else onBack()
                }
                Text(
                    text = if (showHistory) "Riwayat" else "Chat",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp)
                )
                IconAction(
                    icon = R.drawable.ic_akar_clock,
                    label = "Riwayat",
                    enabled = !busy && !importing,
                    size = 34.dp,
                    iconSize = 17.dp
                ) { showHistory = !showHistory }
                IconAction(
                    icon = R.drawable.ic_akar_plus,
                    label = "Chat baru",
                    enabled = !busy && !importing && activeModel != null,
                    size = 34.dp,
                    iconSize = 17.dp
                ) {
                    chat.newConversation()
                    showHistory = false
                }
            }

            FloatlyTransition(
                target = showHistory,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) { viewingHistory ->
                if (viewingHistory) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(state.conversations, key = { it.id }) { thread ->
                            val isCurrent = thread.id == state.selectedId
                            val providerName = state.providers.find { it.id == thread.providerId }?.label
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(BimaShape.Medium)
                                    .background(colors.surfaceCard)
                                    .border(
                                        1.dp,
                                        if (isCurrent) colors.borderPrimary else colors.borderSubtle,
                                        BimaShape.Medium
                                    )
                                    .clickable {
                                        chat.openConversation(thread.id)
                                        showHistory = false
                                    }
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Akar(R.drawable.ic_akar_chat_bubble, tint = colors.textPrimary, size = 17.dp)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = thread.title,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = colors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val sub = listOfNotNull(providerName, thread.modelId.takeIf { it.isNotBlank() })
                                        .joinToString(" · ")
                                    if (sub.isNotBlank()) {
                                        Text(
                                            text = sub,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = colors.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                        if (state.conversations.isEmpty()) {
                            item {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 24.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Belum ada riwayat chat.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.textSecondary
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val visibleMessages = remember(conversation?.messages) {
                            filterVisibleMessages(conversation?.messages.orEmpty())
                        }
                        val listState = rememberLazyListState()
                        LaunchedEffect(
                            conversation?.id,
                            visibleMessages.size,
                            busy,
                            streamingSegments.size,
                            streamingSegments.lastOrNull()
                        ) {
                            val totalItems = visibleMessages.size + if (busy) 1 else 0
                            if (totalItems > 0) {
                                listState.scrollToItem(totalItems - 1)
                            }
                        }

                        FloatlyTransition(
                            target = visibleMessages.isEmpty() && !busy,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        ) { isEmpty ->
                            if (isEmpty) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 14.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Akar(R.drawable.ic_akar_chat_bubble, tint = colors.textSecondary, size = 24.dp)
                                        Text(
                                            text = "Tanya apa saja",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = colors.textPrimary,
                                            textAlign = TextAlign.Center
                                        )
                                        Text(
                                            text = if (activeModel != null) {
                                                "Ketik pesan di bawah untuk mulai mengobrol."
                                            } else {
                                                "Tambahkan penyedia dan model di Pengaturan BimaLaunch untuk mulai chat."
                                            },
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = colors.textSecondary,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            } else {
                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 2.dp),
                                    state = listState,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    val lastVisibleId = visibleMessages.lastOrNull()?.id
                                    items(visibleMessages, key = { it.id }) { item ->
                                        MessageBubble(
                                            message = item,
                                            attachmentBytes = chat::attachmentBytesOrNull,
                                            userActionsOpen = activeUserActionsId == item.id,
                                            onToggleUserActions = {
                                                activeUserActionsId = if (activeUserActionsId == item.id) null else item.id
                                            },
                                            onDismissUserActions = {
                                                if (activeUserActionsId == item.id) activeUserActionsId = null
                                            },
                                            onCopy = onCopyText,
                                            onEditUserMessage = if (!busy) chat::beginEditMessage else null,
                                            onRegenerate = if (!busy) chat::regenerate else null,
                                            onRetry = if (!busy && item.isError && item.id == lastVisibleId) {
                                                { chat.retry(item.id) }
                                            } else {
                                                null
                                            }
                                        )
                                    }
                                    if (busy) {
                                        item(key = "streaming_live") {
                                            StreamingAssistantBubble(segments = streamingSegments)
                                        }
                                    }
                                }
                            }
                        }

                        var lastError by remember { mutableStateOf<String?>(null) }
                        if (error != null) lastError = error
                        FloatlyVisible(error != null) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = lastError.orEmpty(),
                                    color = colors.error,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                if (conversation != null && conversation.messages.isNotEmpty() &&
                                    conversation.messages.last().role != ChatRole.Assistant
                                ) {
                                    Action(
                                        label = "Coba lagi",
                                        icon = R.drawable.ic_akar_arrow_clockwise,
                                        enabled = !busy,
                                        compact = true
                                    ) { chat.retry() }
                                }
                            }
                        }

                        FloatlyVisible(editingMessageId != null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(BimaShape.Pill)
                                    .background(colors.surfaceCard)
                                    .border(1.dp, colors.borderSubtle, BimaShape.Pill)
                                    .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Akar(R.drawable.ic_akar_edit, tint = colors.textSecondary, size = 14.dp)
                                Text(
                                    text = "Mengedit pesan",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.textSecondary,
                                    modifier = Modifier.weight(1f)
                                )
                                IconAction(
                                    icon = R.drawable.ic_akar_cross,
                                    label = "Batal edit",
                                    size = 26.dp,
                                    iconSize = 12.dp,
                                    onClick = chat::cancelEdit
                                )
                            }
                        }

                        ChatComposerCard(
                            draft = draft,
                            onDraftChange = chat::setDraft,
                            attachments = attachments,
                            attachmentBytes = chat::attachmentBytesOrNull,
                            onRemoveAttachment = chat::removeAttachment,
                            canAttachImages = !busy && !importing && activeModel?.model?.supportsImages == true,
                            onPickImages = onPickImages,
                            modelLabel = activeModel?.model?.id ?: "Pilih model",
                            canPickModel = !busy && !importing,
                            onOpenModelPicker = {
                                activeUserActionsId = null
                                showModelPicker = true
                            },
                            busy = busy,
                            importing = importing,
                            canSend = !importing && activeModel != null && (draft.isNotBlank() || attachments.isNotEmpty()),
                            onSend = {
                                activeUserActionsId = null
                                chat.send()
                            },
                            onStop = chat::stop
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = showModelPicker,
            enter = fadeIn(BimaMotion.fastTween()),
            exit = fadeOut(BimaMotion.fastTween())
        ) {
            ModelPickerSheet(
                providers = state.providers,
                active = activeModel,
                onSelectModel = { providerId, modelId ->
                    chat.selectModel(providerId, modelId)
                },
                onSelectEffort = chat::selectEffort,
                onDismiss = { showModelPicker = false }
            )
        }
    }
}

/**
 * Rounded chat composer layout (input field on top, image attach icon on bottom-left,
 * model picker pill and circular send/stop button on bottom-right) themed with BimaLaunch colors.
 */
@Composable
private fun ChatComposerCard(
    draft: String,
    onDraftChange: (String) -> Unit,
    attachments: List<Attachment>,
    attachmentBytes: (Attachment) -> ByteArray?,
    onRemoveAttachment: (Attachment) -> Unit,
    canAttachImages: Boolean,
    onPickImages: () -> Unit,
    modelLabel: String,
    canPickModel: Boolean,
    onOpenModelPicker: () -> Unit,
    busy: Boolean,
    importing: Boolean,
    canSend: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit
) {
    val colors = LocalBimaColors.current
    val trailingEnabled = busy || canSend
    var lastAttachments by remember { mutableStateOf<List<Attachment>>(emptyList()) }
    if (attachments.isNotEmpty()) {
        lastAttachments = attachments
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ComposerShape)
            .background(colors.surfaceCard)
            .border(1.dp, colors.borderSubtle, ComposerShape)
            .animateContentSize(tween(220, easing = BimaMotion.EaseOutSnappy))
            .padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        AnimatedVisibility(
            visible = attachments.isNotEmpty(),
            enter = expandVertically(tween(200, easing = BimaMotion.EaseOutSnappy)) +
                fadeIn(tween(180, easing = BimaMotion.EaseOutSnappy)),
            exit = shrinkVertically(tween(160, easing = BimaMotion.EaseOutSnappy)) +
                fadeOut(tween(140, easing = BimaMotion.EaseOutSnappy))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                lastAttachments.forEach { attachment ->
                    Box {
                        AttachmentPreviewThumb(
                            attachment = attachment,
                            attachmentBytes = attachmentBytes,
                            size = 52.dp
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(colors.primary)
                                .clickable(enabled = !busy, role = Role.Button) {
                                    onRemoveAttachment(attachment)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Akar(
                                icon = R.drawable.ic_akar_cross,
                                label = "Lepas ${attachment.name}",
                                tint = colors.onPrimary,
                                size = 10.dp
                            )
                        }
                    }
                }
            }
        }

        BasicTextField(
            value = draft,
            onValueChange = onDraftChange,
            enabled = !busy,
            minLines = 1,
            maxLines = 4,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.textPrimary),
            cursorBrush = SolidColor(colors.primary),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Send
            ),
            keyboardActions = KeyboardActions(onSend = { if (canSend) onSend() }),
            decorationBox = { inner ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 4.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (draft.isEmpty()) {
                        Text(
                            text = if (importing) "Menyiapkan gambar..." else "Tanya AI",
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.textDisabled
                        )
                    }
                    inner()
                }
            },
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .clickable(enabled = canAttachImages, role = Role.Button, onClick = onPickImages),
                contentAlignment = Alignment.Center
            ) {
                Akar(
                    icon = R.drawable.ic_akar_image,
                    label = "Lampirkan gambar",
                    tint = if (canAttachImages) colors.textPrimary else colors.textDisabled,
                    size = 19.dp
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            Row(
                modifier = Modifier
                    .widthIn(max = 152.dp)
                    .height(34.dp)
                    .clip(BimaShape.Pill)
                    .background(colors.surfaceElevated)
                    .border(1.dp, colors.borderSubtle, BimaShape.Pill)
                    .clickable(enabled = canPickModel, role = Role.Button, onClick = onOpenModelPicker)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = modelLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Akar(
                    icon = R.drawable.ic_akar_chevron_down,
                    tint = colors.textSecondary,
                    size = 12.dp
                )
            }

            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (trailingEnabled) colors.primary else colors.surfaceDisabled)
                    .clickable(enabled = trailingEnabled, role = Role.Button) {
                        if (busy) onStop() else onSend()
                    },
                contentAlignment = Alignment.Center
            ) {
                Akar(
                    icon = if (busy) R.drawable.ic_bi_stop_fill else R.drawable.ic_akar_arrow_up,
                    label = if (busy) "Hentikan" else "Kirim",
                    tint = if (trailingEnabled) colors.onPrimary else colors.textDisabled,
                    size = if (busy) 18.dp else 16.dp
                )
            }
        }
    }
}

private fun filterVisibleMessages(messages: List<Message>): List<Message> {
    val visible = mutableListOf<Message>()
    for (index in messages.indices) {
        val message = messages[index]
        if (message.role == ChatRole.Tool) continue
        if (ChatController.isSyntheticUserMessage(message)) continue
        if (message.role == ChatRole.Assistant && message.calls.isNotEmpty() && message.segments.isEmpty()) {
            // Skip intermediate tool-calling assistant messages when a later assistant message
            // in the same turn holds the unified segments.
            val hasLaterAssistantInTurn = messages.drop(index + 1)
                .takeWhile { !(it.role == ChatRole.User && !ChatController.isSyntheticUserMessage(it)) }
                .any { it.role == ChatRole.Assistant }
            if (hasLaterAssistantInTurn) continue
        }
        if (message.displaySegments.isNotEmpty() || message.text.isNotBlank() || message.attachments.isNotEmpty()) {
            visible += message
        }
    }
    return visible
}
