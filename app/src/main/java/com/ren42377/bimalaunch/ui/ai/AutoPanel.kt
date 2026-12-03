package com.ren42377.bimalaunch.ui.ai

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ren42377.bimalaunch.R
import com.ren42377.bimalaunch.ai.auto.AutoController
import com.ren42377.bimalaunch.ai.auto.AutoMode
import com.ren42377.bimalaunch.ai.chat.ChatController
import com.ren42377.bimalaunch.ai.chat.ProviderConfig
import com.ren42377.bimalaunch.ui.strings.AppStrings
import com.ren42377.bimalaunch.ui.theme.BimaMotion
import com.ren42377.bimalaunch.ui.theme.BimaShape
import com.ren42377.bimalaunch.ui.theme.LocalBimaColors

private enum class AutoModelTarget {
    NONE,
    VISION,
    ANSWER
}

private val ModeContainerShape = RoundedCornerShape(12.dp)
private val ModeIndicatorShape = RoundedCornerShape(9.dp)

/**
 * Light-themed Float AI panel for Auto mode selection, model binding, and execution controls.
 */
@Composable
fun AutoPanel(
    auto: AutoController,
    chat: ChatController,
    safeMode: Boolean,
    strings: AppStrings,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalBimaColors.current
    val settings by auto.settings.collectAsState()
    val chatState by chat.state.collectAsState()
    val runtime = auto.runtimeState
    var pickerTarget by remember { mutableStateOf(AutoModelTarget.NONE) }

    val resolvedVision = remember(settings.visionModel, chatState) { auto.resolvedVisionModel() }
    val resolvedAnswer = remember(settings.answerModel, chatState) { auto.resolvedAnswerModel() }
    val visionProviders = remember(chatState) {
        filteredProviders(chatState.providers, chat::hasCredentials, requireImages = true)
    }
    val answerProviders = remember(chatState) {
        filteredProviders(chatState.providers, chat::hasCredentials, requireImages = false)
    }

    val autoRunning = runtime.autoPlayRunning
    val fastBlockedBySafeMode = auto.isModeBlocked(safeMode)

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconAction(
                    icon = R.drawable.ic_akar_chevron_left,
                    label = strings.autoBackToMenu,
                    size = 32.dp,
                    iconSize = 18.dp,
                    onClick = onBack
                )
                Text(
                    text = "Auto - ${strings.autoModeLabel(settings.mode)}",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                AnimatedVisibility(
                    visible = autoRunning,
                    enter = fadeIn(tween(180, easing = BimaMotion.EaseOutSnappy)) +
                        scaleIn(initialScale = 0.4f, animationSpec = tween(200, easing = BimaMotion.EaseOutSnappy)),
                    exit = fadeOut(tween(140, easing = BimaMotion.EaseOutSnappy)) +
                        scaleOut(targetScale = 0.4f, animationSpec = tween(140, easing = BimaMotion.EaseOutSnappy))
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(colors.primary)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(top = 6.dp, bottom = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AutoStartStopButton(
                    running = autoRunning,
                    enabled = !fastBlockedBySafeMode || autoRunning,
                    startLabel = strings.autoStartButton,
                    stopLabel = strings.autoStopButton,
                    onClick = { auto.toggleAutoPlay(safeMode = safeMode) }
                )

                AutoModeSelector(
                    selectedMode = settings.mode,
                    safeMode = safeMode,
                    enabled = !autoRunning,
                    labelFor = strings::autoModeLabel,
                    onSelectMode = { mode -> auto.setAutoMode(mode, safeMode = safeMode) }
                )

                AnimatedVisibility(
                    visible = fastBlockedBySafeMode,
                    enter = expandVertically(tween(180, easing = BimaMotion.EaseOutSnappy)) +
                        fadeIn(tween(180, easing = BimaMotion.EaseOutSnappy)),
                    exit = shrinkVertically(tween(140, easing = BimaMotion.EaseOutSnappy)) +
                        fadeOut(tween(140, easing = BimaMotion.EaseOutSnappy))
                ) {
                    Text(
                        text = strings.settingsAutoFastDisabledNotice,
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.sp),
                        color = colors.error,
                        modifier = Modifier.padding(horizontal = 2.dp)
                    )
                }

                AutoModelSelectorRow(
                    label = strings.autoVisionModelLabel,
                    value = resolvedVision?.let { "${it.provider.label} - ${it.displayLabel()}" }
                        ?: strings.settingsAutoModelNotSet,
                    enabled = !autoRunning,
                    onClick = { pickerTarget = AutoModelTarget.VISION }
                )

                AnimatedVisibility(
                    visible = settings.mode == AutoMode.STABLE,
                    enter = expandVertically(tween(200, easing = BimaMotion.EaseOutSnappy)) +
                        fadeIn(tween(180, easing = BimaMotion.EaseOutSnappy)),
                    exit = shrinkVertically(tween(160, easing = BimaMotion.EaseOutSnappy)) +
                        fadeOut(tween(140, easing = BimaMotion.EaseOutSnappy))
                ) {
                    AutoModelSelectorRow(
                        label = strings.autoAnswerModelLabel,
                        value = resolvedAnswer?.let { "${it.provider.label} - ${it.displayLabel()}" }
                            ?: strings.settingsAutoModelNotSet,
                        enabled = !autoRunning,
                        onClick = { pickerTarget = AutoModelTarget.ANSWER }
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    AutoSwitchRow(
                        label = strings.autoAlwaysOnLabel,
                        checked = runtime.alwaysOnEnabled,
                        onCheckedChange = { auto.setAlwaysOn(it) }
                    )
                    AutoSwitchRow(
                        label = strings.autoDrawBoxLabel,
                        checked = runtime.drawBoxEnabled,
                        onCheckedChange = { auto.setDrawBox(it) }
                    )
                }
            }
        }

        var lastPickerTarget by remember { mutableStateOf(AutoModelTarget.VISION) }
        if (pickerTarget != AutoModelTarget.NONE) {
            lastPickerTarget = pickerTarget
        }
        AnimatedVisibility(
            visible = pickerTarget != AutoModelTarget.NONE,
            enter = fadeIn(tween(200, easing = BimaMotion.EaseOutSnappy)),
            exit = fadeOut(tween(160, easing = BimaMotion.EaseOutSnappy)),
            modifier = Modifier.fillMaxSize()
        ) {
            val pickingVision = lastPickerTarget == AutoModelTarget.VISION
            val selectedOpt = if (pickingVision) resolvedVision else resolvedAnswer
            ModelPickerSheet(
                providers = if (pickingVision) visionProviders else answerProviders,
                active = selectedOpt?.toResolvedModel(),
                onSelectModel = { providerId, modelId ->
                    if (pickingVision) {
                        auto.setVisionModel(providerId, modelId)
                    } else {
                        auto.setAnswerModel(providerId, modelId)
                    }
                },
                onSelectEffort = { effort ->
                    if (pickingVision) {
                        auto.setVisionEffort(effort)
                    } else {
                        auto.setAnswerEffort(effort)
                    }
                },
                onDismiss = { pickerTarget = AutoModelTarget.NONE },
                title = if (pickingVision) strings.settingsAutoPickVisionTitle else strings.settingsAutoPickAnswerTitle,
                showEfforts = true,
                emptyMessage = if (pickingVision) {
                    strings.settingsAutoNoVisionModels
                } else {
                    strings.settingsAutoNoAnswerModels
                },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun AutoStartStopButton(
    running: Boolean,
    enabled: Boolean,
    startLabel: String,
    stopLabel: String,
    onClick: () -> Unit
) {
    val colors = LocalBimaColors.current
    val bgColor by animateColorAsState(
        targetValue = when {
            running -> colors.error
            enabled -> colors.primary
            else -> colors.surfaceDisabled
        },
        animationSpec = BimaMotion.baseTween(),
        label = "autoStartBg"
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            running -> Color.White
            enabled -> colors.onPrimary
            else -> colors.textDisabled
        },
        animationSpec = BimaMotion.baseTween(),
        label = "autoStartContent"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(BimaShape.Pill)
            .background(bgColor)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
    ) {
        Akar(
            icon = if (running) R.drawable.ic_bi_stop_fill else R.drawable.ic_solar_play,
            tint = contentColor,
            size = if (running) 16.dp else 15.dp
        )
        Text(
            text = if (running) stopLabel else startLabel,
            style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp),
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun AutoModeSelector(
    selectedMode: AutoMode,
    safeMode: Boolean,
    enabled: Boolean,
    labelFor: (AutoMode) -> String,
    onSelectMode: (AutoMode) -> Unit
) {
    val colors = LocalBimaColors.current
    val modes = AutoMode.entries
    val selectedIndex = modes.indexOf(selectedMode).coerceAtLeast(0)
    val blockedSelection = safeMode && selectedMode == AutoMode.FAST
    val pillColor by animateColorAsState(
        targetValue = when {
            blockedSelection -> colors.error
            enabled -> colors.primary
            else -> colors.textPrimary.copy(alpha = 0.65f)
        },
        animationSpec = BimaMotion.fastTween(),
        label = "autoModePillColor"
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ModeContainerShape)
            .background(colors.surfaceCard)
            .border(1.dp, colors.borderSubtle, ModeContainerShape)
            .padding(3.dp)
    ) {
        val slotWidth = maxWidth / modes.size
        val pillOffset by animateDpAsState(
            targetValue = slotWidth * selectedIndex,
            animationSpec = tween(220, easing = BimaMotion.EaseOutSnappy),
            label = "autoModePillOffset"
        )

        Box(
            modifier = Modifier
                .offset(x = pillOffset)
                .width(slotWidth)
                .height(32.dp)
                .clip(ModeIndicatorShape)
                .background(pillColor)
        )

        Row(modifier = Modifier.fillMaxWidth()) {
            modes.forEach { mode ->
                val available = mode.isAvailable(safeMode)
                val canClick = enabled && available
                val selected = mode == selectedMode
                val textColor by animateColorAsState(
                    targetValue = when {
                        selected -> if (blockedSelection) Color.White else colors.onPrimary
                        !canClick -> colors.textDisabled
                        else -> colors.textPrimary
                    },
                    animationSpec = BimaMotion.fastTween(),
                    label = "autoModeLabelColor_${mode.id}"
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(32.dp)
                        .clip(ModeIndicatorShape)
                        .clickable(
                            enabled = canClick,
                            role = Role.RadioButton,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onSelectMode(mode) }
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = labelFor(mode),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = textColor,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun AutoModelSelectorRow(
    label: String,
    value: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val colors = LocalBimaColors.current
    val bgColor by animateColorAsState(
        if (enabled) colors.surfaceCard else colors.surfaceDisabled,
        BimaMotion.fastTween(),
        label = "autoModelBg"
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(BimaShape.Medium)
            .background(bgColor)
            .border(1.dp, colors.borderSubtle, BimaShape.Medium)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.sp),
            color = colors.textSecondary
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                color = if (enabled) colors.textPrimary else colors.textDisabled,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Akar(
                icon = R.drawable.ic_akar_chevron_down,
                tint = if (enabled) colors.textSecondary else colors.textDisabled,
                size = 14.dp
            )
        }
    }
}

@Composable
private fun AutoSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = LocalBimaColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 36.dp)
            .clip(BimaShape.Medium)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Switch
            ) { onCheckedChange(!checked) }
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = colors.textPrimary
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedTrackColor = colors.primary,
                checkedThumbColor = colors.onPrimary,
                uncheckedTrackColor = colors.surfaceDisabled,
                uncheckedThumbColor = colors.surfaceElevated,
                uncheckedBorderColor = colors.borderSubtle
            )
        )
    }
}

internal fun filteredProviders(
    providers: List<ProviderConfig>,
    hasCredentials: (ProviderConfig) -> Boolean,
    requireImages: Boolean
): List<ProviderConfig> {
    return providers.mapNotNull { provider ->
        if (!hasCredentials(provider)) return@mapNotNull null
        val models = if (requireImages) {
            provider.models.filter { it.supportsImages }
        } else {
            provider.models
        }
        if (models.isEmpty()) null else provider.copy(models = models)
    }
}
