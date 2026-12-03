package com.ren42377.bimalaunch.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ren42377.bimalaunch.R
import com.ren42377.bimalaunch.ai.auto.AutoDetectorConfig
import com.ren42377.bimalaunch.ai.auto.AutoMode
import com.ren42377.bimalaunch.ai.auto.AutoModelOption
import com.ren42377.bimalaunch.ai.auto.AutoRuntime
import com.ren42377.bimalaunch.ai.auto.AutoSettings
import com.ren42377.bimalaunch.ai.auto.isAutoFeatureActive
import com.ren42377.bimalaunch.ai.chat.Protocol
import com.ren42377.bimalaunch.ai.chat.ProviderConfig
import com.ren42377.bimalaunch.ui.ai.Akar
import com.ren42377.bimalaunch.ui.strings.AppStrings
import com.ren42377.bimalaunch.ui.theme.BimaMotion
import com.ren42377.bimalaunch.ui.theme.BimaTheme
import com.ren42377.bimalaunch.ui.theme.languageFade

private enum class GroupPosition {
    SINGLE,
    TOP,
    MIDDLE,
    BOTTOM
}

private data class DropdownOption(
    val id: String,
    val label: String,
    val enabled: Boolean = true,
    val disabledHint: String? = null
)

/**
 * Settings tab hosting grouped security, AI provider, and Auto configuration containers.
 */
@Composable
fun SettingsScreen(
    strings: AppStrings,
    safeMode: Boolean,
    providers: List<ProviderConfig>,
    hasProviderCredentials: (ProviderConfig) -> Boolean,
    autoSettings: AutoSettings,
    resolvedAutoVisionModel: AutoModelOption?,
    resolvedAutoAnswerModel: AutoModelOption?,
    onToggleSafeMode: (Boolean) -> Unit,
    onAddProvider: () -> Unit,
    onEditProvider: (ProviderConfig) -> Unit,
    onOpenAutoVisionPicker: () -> Unit,
    onOpenAutoAnswerPicker: () -> Unit,
    onSelectAutoMode: (AutoMode) -> Unit,
    onSelectAutoRuntime: (AutoRuntime) -> Unit,
    onSelectAutoThreads: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = BimaTheme.colors
    var expandedDropdownKey by rememberSaveable { mutableStateOf<String?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp)
    ) {
        Text(
            text = strings.settingsTitle,
            style = MaterialTheme.typography.displayLarge,
            color = colors.textPrimary,
            modifier = Modifier
                .padding(horizontal = 4.dp)
                .languageFade()
        )

        Spacer(modifier = Modifier.height(18.dp))

        SettingsSectionLabel(strings.settingsSecurityLabel)
        SettingsSwitchGroupRow(
            position = GroupPosition.SINGLE,
            icon = R.drawable.ic_akar_shield,
            title = strings.settingsSafeModeTitle,
            checked = safeMode,
            onCheckedChange = onToggleSafeMode
        )

        Spacer(modifier = Modifier.height(22.dp))

        SettingsSectionLabel(strings.settingsAiProvidersLabel)
        val totalProviderRows = providers.size + 1
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            providers.forEachIndexed { index, provider ->
                val providerIcon = when (provider.protocol) {
                    Protocol.Codex -> R.drawable.ic_akar_shield
                    Protocol.Antigravity -> R.drawable.ic_akar_globe
                    Protocol.OpenCode -> R.drawable.ic_akar_chat_bubble
                    else -> R.drawable.ic_akar_key
                }
                val needsCreds = !hasProviderCredentials(provider)
                SettingsGroupRow(
                    position = groupPositionFor(index, totalProviderRows),
                    icon = providerIcon,
                    title = provider.label,
                    value = if (needsCreds) strings.settingsNeedsCredentialsBadge else null,
                    valueIsError = needsCreds,
                    onClick = {
                        expandedDropdownKey = null
                        onEditProvider(provider)
                    }
                )
            }
            SettingsGroupRow(
                position = groupPositionFor(providers.size, totalProviderRows),
                icon = R.drawable.ic_akar_plus,
                title = strings.settingsAddProviderButton,
                onClick = {
                    expandedDropdownKey = null
                    onAddProvider()
                }
            )
        }

        Spacer(modifier = Modifier.height(22.dp))

        SettingsSectionLabel(strings.settingsAutoLabel)
        val autoActive = isAutoFeatureActive(providers, hasProviderCredentials)
        AnimatedVisibility(
            visible = !autoActive,
            enter = expandVertically(
                animationSpec = tween(durationMillis = 220, easing = BimaMotion.EaseOutSnappy)
            ) + fadeIn(
                animationSpec = tween(durationMillis = 180, easing = BimaMotion.EaseOutSnappy)
            ),
            exit = shrinkVertically(
                animationSpec = tween(durationMillis = 180, easing = BimaMotion.EaseOutSnappy)
            ) + fadeOut(
                animationSpec = tween(durationMillis = 120, easing = BimaMotion.EaseOutSnappy)
            )
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colors.surfaceCard,
                border = BorderStroke(1.dp, colors.borderSubtle),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            ) {
                Text(
                    text = strings.settingsAutoRequiresOtherProvider,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .languageFade()
                )
            }
        }
        Column(modifier = Modifier.fillMaxWidth()) {
            val modeOptions = AutoMode.entries.map { mode ->
                val enabled = mode.isAvailable(safeMode)
                DropdownOption(
                    id = mode.id,
                    label = strings.autoModeLabel(mode),
                    enabled = enabled,
                    disabledHint = if (!enabled) strings.settingsSafeModeTitle else null
                )
            }
            SettingsMorphingDropdownRow(
                position = GroupPosition.TOP,
                icon = R.drawable.ic_settings_auto_awesome,
                title = strings.settingsAutoModeTitle,
                selectedId = autoSettings.mode.id,
                selectedLabel = strings.autoModeLabel(autoSettings.mode),
                options = modeOptions,
                expanded = expandedDropdownKey == DROPDOWN_KEY_MODE,
                onExpandedChange = { open ->
                    expandedDropdownKey = if (open) DROPDOWN_KEY_MODE else null
                },
                onSelect = { onSelectAutoMode(AutoMode.fromId(it)) }
            )

            SettingsGroupRow(
                position = GroupPosition.MIDDLE,
                icon = R.drawable.ic_akar_image,
                title = strings.settingsAutoVisionModelTitle,
                value = resolvedAutoVisionModel?.displayLabel() ?: strings.settingsAutoModelNotSet,
                valueIsError = resolvedAutoVisionModel == null,
                onClick = {
                    expandedDropdownKey = null
                    onOpenAutoVisionPicker()
                },
                modifier = Modifier.padding(top = 3.dp)
            )

            AnimatedVisibility(
                visible = autoSettings.mode == AutoMode.STABLE,
                enter = expandVertically(
                    animationSpec = tween(durationMillis = 240, easing = BimaMotion.EaseOutSnappy)
                ) + fadeIn(
                    animationSpec = tween(durationMillis = 200, easing = BimaMotion.EaseOutSnappy)
                ),
                exit = shrinkVertically(
                    animationSpec = tween(durationMillis = 200, easing = BimaMotion.EaseOutSnappy)
                ) + fadeOut(
                    animationSpec = tween(durationMillis = 140, easing = BimaMotion.EaseOutSnappy)
                )
            ) {
                SettingsGroupRow(
                    position = GroupPosition.MIDDLE,
                    icon = R.drawable.ic_akar_chat_bubble,
                    title = strings.settingsAutoAnswerModelTitle,
                    value = resolvedAutoAnswerModel?.displayLabel() ?: strings.settingsAutoModelNotSet,
                    valueIsError = resolvedAutoAnswerModel == null,
                    onClick = {
                        expandedDropdownKey = null
                        onOpenAutoAnswerPicker()
                    },
                    modifier = Modifier.padding(top = 3.dp)
                )
            }

            val runtimePosition = if (autoSettings.runtime == AutoRuntime.CPU) {
                GroupPosition.MIDDLE
            } else {
                GroupPosition.BOTTOM
            }
            val runtimeOptions = AutoRuntime.entries.map { runtime ->
                DropdownOption(id = runtime.id, label = runtime.displayName)
            }
            SettingsMorphingDropdownRow(
                position = runtimePosition,
                icon = R.drawable.ic_akar_wrench,
                title = strings.settingsAutoRuntimeTitle,
                selectedId = autoSettings.runtime.id,
                selectedLabel = autoSettings.runtime.displayName,
                options = runtimeOptions,
                expanded = expandedDropdownKey == DROPDOWN_KEY_RUNTIME,
                onExpandedChange = { open ->
                    expandedDropdownKey = if (open) DROPDOWN_KEY_RUNTIME else null
                },
                onSelect = { onSelectAutoRuntime(AutoRuntime.fromId(it)) },
                modifier = Modifier.padding(top = 3.dp)
            )

            AnimatedVisibility(
                visible = autoSettings.runtime == AutoRuntime.CPU,
                enter = expandVertically(
                    animationSpec = tween(durationMillis = 240, easing = BimaMotion.EaseOutSnappy)
                ) + fadeIn(
                    animationSpec = tween(durationMillis = 200, easing = BimaMotion.EaseOutSnappy)
                ),
                exit = shrinkVertically(
                    animationSpec = tween(durationMillis = 200, easing = BimaMotion.EaseOutSnappy)
                ) + fadeOut(
                    animationSpec = tween(durationMillis = 140, easing = BimaMotion.EaseOutSnappy)
                )
            ) {
                val threadOptions = AutoDetectorConfig.availableThreadOptions().map { count ->
                    DropdownOption(id = count.toString(), label = count.toString())
                }
                SettingsMorphingDropdownRow(
                    position = GroupPosition.BOTTOM,
                    icon = R.drawable.ic_akar_gear,
                    title = strings.settingsAutoThreadsTitle,
                    selectedId = autoSettings.cpuThreads.toString(),
                    selectedLabel = autoSettings.cpuThreads.toString(),
                    options = threadOptions,
                    expanded = expandedDropdownKey == DROPDOWN_KEY_THREADS,
                    onExpandedChange = { open ->
                        expandedDropdownKey = if (open) DROPDOWN_KEY_THREADS else null
                    },
                    onSelect = { selected ->
                        onSelectAutoThreads(
                            selected.toIntOrNull() ?: AutoDetectorConfig.DEFAULT_CPU_THREADS
                        )
                    },
                    modifier = Modifier.padding(top = 3.dp)
                )
            }
        }

        // Keep scrollable settings clear of the floating bottom navigation bar.
        Spacer(modifier = Modifier.height(116.dp))
    }
}

@Composable
private fun SettingsSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = BimaTheme.colors.textSecondary,
        modifier = Modifier
            .padding(start = 6.dp, bottom = 8.dp)
            .languageFade()
    )
}

private fun groupPositionFor(index: Int, count: Int): GroupPosition = when {
    count <= 1 -> GroupPosition.SINGLE
    index <= 0 -> GroupPosition.TOP
    index >= count - 1 -> GroupPosition.BOTTOM
    else -> GroupPosition.MIDDLE
}

@Composable
private fun animatedGroupShape(position: GroupPosition, isolated: Boolean = false): Shape {
    val outer = 22.dp
    val inner = 6.dp
    val topTarget = if (isolated || position == GroupPosition.SINGLE || position == GroupPosition.TOP) {
        outer
    } else {
        inner
    }
    val bottomTarget = if (isolated || position == GroupPosition.SINGLE || position == GroupPosition.BOTTOM) {
        outer
    } else {
        inner
    }
    val topCorner by animateDpAsState(
        targetValue = topTarget,
        animationSpec = tween(durationMillis = 260, easing = BimaMotion.EaseOutSnappy),
        label = "groupTopCorner"
    )
    val bottomCorner by animateDpAsState(
        targetValue = bottomTarget,
        animationSpec = tween(durationMillis = 260, easing = BimaMotion.EaseOutSnappy),
        label = "groupBottomCorner"
    )
    return RoundedCornerShape(
        topStart = topCorner,
        topEnd = topCorner,
        bottomStart = bottomCorner,
        bottomEnd = bottomCorner
    )
}

@Composable
private fun SettingsGroupRow(
    position: GroupPosition,
    icon: Int,
    title: String,
    value: String? = null,
    valueIsError: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = BimaTheme.colors
    val shape = animatedGroupShape(position)
    Surface(
        shape = shape,
        color = colors.surfaceCard,
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(role = Role.Button, onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 56.dp)
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Akar(icon, tint = colors.textPrimary, size = 20.dp)
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .languageFade()
            )
            if (!value.isNullOrBlank()) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (valueIsError) colors.error else colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .widthIn(max = 156.dp)
                        .languageFade()
                )
            }
            Akar(
                icon = R.drawable.ic_akar_chevron_left,
                tint = colors.textSecondary,
                size = 14.dp,
                modifier = Modifier.graphicsLayer { rotationZ = 180f }
            )
        }
    }
}

@Composable
private fun SettingsSwitchGroupRow(
    position: GroupPosition,
    icon: Int,
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = BimaTheme.colors
    val shape = animatedGroupShape(position)
    Surface(
        shape = shape,
        color = colors.surfaceCard,
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(role = Role.Switch) { onCheckedChange(!checked) }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 56.dp)
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Akar(icon, tint = colors.textPrimary, size = 20.dp)
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .languageFade()
            )
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedTrackColor = colors.primary,
                    checkedThumbColor = colors.onPrimary
                )
            )
        }
    }
}

@Composable
private fun SettingsMorphingDropdownRow(
    position: GroupPosition,
    icon: Int,
    title: String,
    selectedId: String,
    selectedLabel: String,
    options: List<DropdownOption>,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = BimaTheme.colors
    val shape = animatedGroupShape(position = position, isolated = expanded)
    val cardColor by animateColorAsState(
        targetValue = if (expanded) colors.surfaceElevated else colors.surfaceCard,
        animationSpec = tween(durationMillis = 240, easing = BimaMotion.EaseOutSnappy),
        label = "dropdownCardColor"
    )
    val borderColor by animateColorAsState(
        targetValue = if (expanded) colors.borderSubtle else Color.Transparent,
        animationSpec = tween(durationMillis = 240, easing = BimaMotion.EaseOutSnappy),
        label = "dropdownBorderColor"
    )
    val outerVerticalBreath by animateDpAsState(
        targetValue = if (expanded) 5.dp else 0.dp,
        animationSpec = tween(durationMillis = 260, easing = BimaMotion.EaseOutSnappy),
        label = "dropdownVerticalBreath"
    )
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(durationMillis = 280, easing = BimaMotion.EaseOutSnappy),
        label = "dropdownChevronRotation"
    )

    Surface(
        shape = shape,
        color = cardColor,
        border = if (borderColor.alpha > 0.005f) BorderStroke(1.dp, borderColor) else null,
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = outerVerticalBreath)
            .clip(shape)
            .animateContentSize(
                animationSpec = tween(durationMillis = 280, easing = BimaMotion.EaseOutSnappy)
            )
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 56.dp)
                    .clickable(role = Role.Button) { onExpandedChange(!expanded) }
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Akar(icon, tint = colors.textPrimary, size = 20.dp)
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .languageFade()
                )
                Text(
                    text = selectedLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.languageFade()
                )
                Akar(
                    icon = R.drawable.ic_akar_chevron_down,
                    tint = colors.textSecondary,
                    size = 14.dp,
                    modifier = Modifier.graphicsLayer { rotationZ = chevronRotation }
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(
                    animationSpec = tween(durationMillis = 280, easing = BimaMotion.EaseOutSnappy),
                    expandFrom = Alignment.Top
                ) + fadeIn(
                    animationSpec = tween(
                        durationMillis = 220,
                        delayMillis = 40,
                        easing = BimaMotion.EaseOutSnappy
                    )
                ),
                exit = shrinkVertically(
                    animationSpec = tween(durationMillis = 220, easing = BimaMotion.EaseOutSnappy),
                    shrinkTowards = Alignment.Top
                ) + fadeOut(
                    animationSpec = tween(durationMillis = 140, easing = BimaMotion.EaseOutSnappy)
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    HorizontalDivider(
                        color = colors.borderSubtle,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                    options.forEach { option ->
                        val selected = option.enabled && option.id == selectedId
                        val itemColor by animateColorAsState(
                            targetValue = when {
                                !option.enabled -> colors.surfaceDisabled
                                selected -> colors.primary
                                else -> colors.surfaceCard
                            },
                            animationSpec = tween(durationMillis = 180, easing = BimaMotion.EaseOutSnappy),
                            label = "dropdownOptionColor"
                        )
                        val itemTextColor = when {
                            !option.enabled -> colors.textDisabled
                            selected -> colors.onPrimary
                            else -> colors.textPrimary
                        }
                        val optionShape = RoundedCornerShape(14.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 44.dp)
                                .clip(optionShape)
                                .background(itemColor)
                                .clickable(
                                    enabled = option.enabled,
                                    role = Role.RadioButton
                                ) {
                                    onSelect(option.id)
                                    onExpandedChange(false)
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = option.label,
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                ),
                                color = itemTextColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .languageFade()
                            )
                            if (selected) {
                                Akar(
                                    icon = R.drawable.ic_akar_check,
                                    tint = colors.onPrimary,
                                    size = 15.dp
                                )
                            } else if (!option.enabled && !option.disabledHint.isNullOrBlank()) {
                                Text(
                                    text = option.disabledHint,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.textDisabled,
                                    modifier = Modifier.languageFade()
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private const val DROPDOWN_KEY_MODE = "mode"
private const val DROPDOWN_KEY_RUNTIME = "runtime"
private const val DROPDOWN_KEY_THREADS = "threads"
