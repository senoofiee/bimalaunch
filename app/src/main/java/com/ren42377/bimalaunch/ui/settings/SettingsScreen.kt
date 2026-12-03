package com.ren42377.bimalaunch.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ren42377.bimalaunch.R
import com.ren42377.bimalaunch.ai.auto.AutoDetectorConfig
import com.ren42377.bimalaunch.ai.auto.AutoMode
import com.ren42377.bimalaunch.ai.auto.AutoModelOption
import com.ren42377.bimalaunch.ai.auto.AutoRuntime
import com.ren42377.bimalaunch.ai.auto.AutoSettings
import com.ren42377.bimalaunch.ai.chat.Protocol
import com.ren42377.bimalaunch.ai.chat.ProviderConfig
import com.ren42377.bimalaunch.ui.ai.Akar
import com.ren42377.bimalaunch.ui.ai.ModelPickerSheet
import com.ren42377.bimalaunch.ui.ai.filteredProviders
import com.ren42377.bimalaunch.ui.strings.AppStrings
import com.ren42377.bimalaunch.ui.theme.BimaLaunchTheme
import com.ren42377.bimalaunch.ui.theme.BimaShape
import com.ren42377.bimalaunch.ui.theme.BimaTheme

private enum class SettingsAutoPicker {
    NONE,
    VISION,
    ANSWER
}

/**
 * Settings tab hosting user-configurable options such as Safe Mode and AI providers.
 */
@Composable
fun SettingsScreen(
    strings: AppStrings,
    isDarkTheme: Boolean,
    safeMode: Boolean,
    providers: List<ProviderConfig>,
    hasProviderApiKey: (String) -> Boolean,
    hasProviderCredentials: (ProviderConfig) -> Boolean,
    autoSettings: AutoSettings,
    resolvedAutoVisionModel: AutoModelOption?,
    resolvedAutoAnswerModel: AutoModelOption?,
    onToggleSafeMode: (Boolean) -> Unit,
    onAddProvider: () -> Unit,
    onEditProvider: (ProviderConfig) -> Unit,
    onSelectAutoMode: (AutoMode) -> Unit,
    onSelectAutoVisionModel: (String, String) -> Unit,
    onSelectAutoAnswerModel: (String, String) -> Unit,
    onSelectAutoRuntime: (AutoRuntime) -> Unit,
    onSelectAutoThreads: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = BimaTheme.colors
    var autoPickerName by rememberSaveable { mutableStateOf(SettingsAutoPicker.NONE.name) }
    val activePicker = SettingsAutoPicker.entries.find { it.name == autoPickerName }
        ?: SettingsAutoPicker.NONE
    val visionProviders = remember(providers) {
        filteredProviders(providers, hasProviderCredentials, requireImages = true)
    }
    val answerProviders = remember(providers) {
        filteredProviders(providers, hasProviderCredentials, requireImages = false)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp)
    ) {
        Text(
            text = strings.settingsTitle,
            style = MaterialTheme.typography.displayLarge,
            color = colors.textPrimary
        )

        Spacer(modifier = Modifier.height(18.dp))

        SettingsSwitchRow(
            title = strings.settingsSafeModeTitle,
            description = strings.settingsSafeModeDescription,
            checked = safeMode,
            onCheckedChange = onToggleSafeMode
        )

        Spacer(modifier = Modifier.height(22.dp))

        Text(
            text = strings.settingsAiProvidersLabel,
            style = MaterialTheme.typography.labelSmall,
            color = colors.textSecondary,
            modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
        )
        Text(
            text = strings.overlayVolumeUpHint,
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
            modifier = Modifier.padding(start = 4.dp, bottom = 10.dp)
        )

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (providers.isEmpty()) {
                Surface(
                    shape = BimaShape.Large,
                    color = colors.surfaceCard,
                    border = BorderStroke(1.dp, colors.borderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Akar(R.drawable.ic_akar_key, tint = colors.textSecondary, size = 20.dp)
                        Text(
                            text = strings.settingsAiProvidersEmpty,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary
                        )
                    }
                }
            } else {
                providers.forEach { provider ->
                    val openCodeKeyed = provider.protocol == Protocol.OpenCode &&
                        hasProviderApiKey(provider.id)
                    ProviderContainerCard(
                        provider = provider,
                        openCodeKeyed = openCodeKeyed,
                        hasCredentials = hasProviderCredentials(provider),
                        strings = strings,
                        onClick = { onEditProvider(provider) }
                    )
                }
            }

            Button(
                onClick = onAddProvider,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primary,
                    contentColor = colors.onPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Akar(R.drawable.ic_akar_plus, tint = colors.onPrimary, size = 18.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = strings.settingsAddProviderButton,
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onPrimary
                )
            }
        }

        // Keep scrollable settings clear of the floating bottom navigation bar.
        Spacer(modifier = Modifier.height(22.dp))

        Text(
            text = strings.settingsAutoLabel,
            style = MaterialTheme.typography.labelSmall,
            color = colors.textSecondary,
            modifier = Modifier.padding(start = 4.dp, bottom = 10.dp)
        )

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val modeDesc = buildString {
                append(
                    when (autoSettings.mode) {
                        AutoMode.STABLE -> strings.settingsAutoModeStableDesc
                        AutoMode.BALANCE -> strings.settingsAutoModeBalanceDesc
                        AutoMode.FAST -> strings.settingsAutoModeFastDesc
                    }
                )
                if (safeMode) {
                    append("\n")
                    append(strings.settingsAutoFastDisabledNotice)
                }
            }
            SettingsChoiceGroup(
                title = strings.settingsAutoModeTitle,
                description = modeDesc,
                options = AutoMode.entries.map { it.id to it.displayName },
                selectedId = autoSettings.mode.id,
                optionEnabled = { id -> AutoMode.fromId(id).isAvailable(safeMode) },
                onSelect = { onSelectAutoMode(AutoMode.fromId(it)) }
            )

            SettingsModelSelectorCard(
                title = strings.settingsAutoVisionModelTitle,
                value = resolvedAutoVisionModel?.let { "${it.provider.label} - ${it.model.id}" }
                    ?: strings.settingsAutoNoVisionModels,
                hasSelection = resolvedAutoVisionModel != null,
                onClick = { autoPickerName = SettingsAutoPicker.VISION.name }
            )

            if (autoSettings.mode == AutoMode.STABLE) {
                SettingsModelSelectorCard(
                    title = strings.settingsAutoAnswerModelTitle,
                    value = resolvedAutoAnswerModel?.let { "${it.provider.label} - ${it.model.id}" }
                        ?: strings.settingsAutoNoAnswerModels,
                    hasSelection = resolvedAutoAnswerModel != null,
                    onClick = { autoPickerName = SettingsAutoPicker.ANSWER.name }
                )
            }

            SettingsChoiceGroup(
                title = strings.settingsAutoRuntimeTitle,
                description = null,
                options = AutoRuntime.entries.map { it.id to it.displayName },
                selectedId = autoSettings.runtime.id,
                onSelect = { onSelectAutoRuntime(AutoRuntime.fromId(it)) }
            )

            if (autoSettings.runtime == AutoRuntime.CPU) {
                SettingsChoiceGroup(
                    title = strings.settingsAutoThreadsTitle,
                    description = null,
                    options = AutoDetectorConfig.availableThreadOptions().map { it.toString() to it.toString() },
                    selectedId = autoSettings.cpuThreads.toString(),
                    onSelect = {
                        onSelectAutoThreads(it.toIntOrNull() ?: AutoDetectorConfig.DEFAULT_CPU_THREADS)
                    }
                )
            }
        }

        // Keep scrollable settings clear of the floating bottom navigation bar.
        Spacer(modifier = Modifier.height(108.dp))
    }

    if (activePicker != SettingsAutoPicker.NONE) {
        val pickingVision = activePicker == SettingsAutoPicker.VISION
        val currentSelection = if (pickingVision) resolvedAutoVisionModel else resolvedAutoAnswerModel
        Dialog(
            onDismissRequest = { autoPickerName = SettingsAutoPicker.NONE.name },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            BimaLaunchTheme(darkTheme = isDarkTheme, updateSystemBars = false) {
                ModelPickerSheet(
                    providers = if (pickingVision) visionProviders else answerProviders,
                    active = currentSelection?.toResolvedModel(),
                    onSelectModel = { providerId, modelId ->
                        if (pickingVision) {
                            onSelectAutoVisionModel(providerId, modelId)
                        } else {
                            onSelectAutoAnswerModel(providerId, modelId)
                        }
                    },
                    onSelectEffort = {},
                    onDismiss = { autoPickerName = SettingsAutoPicker.NONE.name },
                    title = if (pickingVision) strings.settingsAutoPickVisionTitle else strings.settingsAutoPickAnswerTitle,
                    showEfforts = false,
                    emptyMessage = if (pickingVision) {
                        strings.settingsAutoNoVisionModels
                    } else {
                        strings.settingsAutoNoAnswerModels
                    }
                )
            }
        }
    }
}

@Composable
private fun SettingsChoiceGroup(
    title: String,
    description: String?,
    options: List<Pair<String, String>>,
    selectedId: String,
    optionEnabled: (String) -> Boolean = { true },
    onSelect: (String) -> Unit
) {
    val colors = BimaTheme.colors
    Surface(
        shape = BimaShape.Large,
        color = colors.surfaceCard,
        border = BorderStroke(1.dp, colors.borderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary
            )
            if (!description.isNullOrBlank()) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                options.forEach { (id, label) ->
                    val enabled = optionEnabled(id)
                    val selected = enabled && id == selectedId
                    val bgColor = when {
                        !enabled -> colors.surfaceDisabled
                        selected -> colors.primary
                        else -> colors.surfaceElevated
                    }
                    val borderColor = when {
                        !enabled -> colors.borderSubtle
                        selected -> colors.primary
                        else -> colors.borderSubtle
                    }
                    val textColor = when {
                        !enabled -> colors.textDisabled
                        selected -> colors.onPrimary
                        else -> colors.textPrimary
                    }
                    Surface(
                        shape = BimaShape.Medium,
                        color = bgColor,
                        border = BorderStroke(1.dp, borderColor),
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(BimaShape.Medium)
                            .clickable(enabled = enabled, role = Role.RadioButton) { onSelect(id) }
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 6.dp)
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                ),
                                color = textColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsModelSelectorCard(
    title: String,
    value: String,
    hasSelection: Boolean,
    onClick: () -> Unit
) {
    val colors = BimaTheme.colors
    Surface(
        shape = BimaShape.Large,
        color = colors.surfaceCard,
        border = BorderStroke(1.dp, colors.borderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .clip(BimaShape.Large)
            .clickable(role = Role.Button, onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 64.dp)
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Akar(R.drawable.ic_settings_auto_awesome, tint = colors.textPrimary, size = 20.dp)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (hasSelection) colors.textSecondary else colors.error,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Akar(R.drawable.ic_akar_arrow_right, tint = colors.textSecondary, size = 18.dp)
        }
    }
}

@Composable
private fun ProviderContainerCard(
    provider: ProviderConfig,
    openCodeKeyed: Boolean,
    hasCredentials: Boolean,
    strings: AppStrings,
    onClick: () -> Unit
) {
    val colors = BimaTheme.colors
    val modelSummary = when (provider.models.size) {
        0 -> "0 ${strings.settingsModelPlural}"
        1 -> provider.models.first().id
        else -> "${provider.models.size} ${strings.settingsModelPlural}: ${
            provider.models.take(2).joinToString(", ") { it.id }
        }"
    }
    val providerIcon = when (provider.protocol) {
        Protocol.Codex -> R.drawable.ic_akar_shield
        Protocol.Antigravity -> R.drawable.ic_akar_globe
        Protocol.OpenCode -> R.drawable.ic_akar_chat_bubble
        else -> R.drawable.ic_akar_key
    }
    val subtitlePrefix = when {
        !provider.accountEmail.isNullOrBlank() -> provider.accountEmail
        provider.protocol == Protocol.OpenCode && openCodeKeyed -> "OpenCode Zen (API Key)"
        provider.protocol == Protocol.OpenCode -> "${provider.protocol.label} (${strings.settingsNoAuthBadge})"
        else -> provider.protocol.label
    }
    val statusBadge = if (hasCredentials) strings.settingsReadyBadge else strings.settingsNeedsCredentialsBadge

    Surface(
        shape = BimaShape.Large,
        color = colors.surfaceCard,
        border = BorderStroke(1.dp, colors.borderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .clip(BimaShape.Large)
            .clickable(role = Role.Button, onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 64.dp)
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Akar(providerIcon, tint = colors.textPrimary, size = 20.dp)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = provider.label,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Text(
                        text = statusBadge,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (hasCredentials) colors.textSecondary else colors.error,
                        maxLines = 1
                    )
                }
                Text(
                    text = "$subtitlePrefix - $modelSummary",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Akar(R.drawable.ic_akar_arrow_right, tint = colors.textSecondary, size = 18.dp)
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = BimaTheme.colors

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(colors.surfaceCard)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary
            )
        }

        Spacer(modifier = Modifier.width(14.dp))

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
