package com.ren42377.bimalaunch.ui.ai

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ren42377.bimalaunch.R
import com.ren42377.bimalaunch.ai.auto.AutoController
import com.ren42377.bimalaunch.ai.chat.ChatController
import com.ren42377.bimalaunch.ai.chat.ProviderConfig
import com.ren42377.bimalaunch.ui.theme.BimaMotion
import com.ren42377.bimalaunch.ui.theme.BimaShape
import com.ren42377.bimalaunch.ui.theme.LocalBimaColors

private enum class AutoModelTarget {
    NONE,
    VISION,
    ANSWER
}

/**
 * Light-themed Float AI panel for Auto exam detection and Auto Play controls without a mascot.
 */
@Composable
fun AutoPanel(
    auto: AutoController,
    chat: ChatController,
    safeMode: Boolean,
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
                    label = "Kembali ke menu",
                    size = 32.dp,
                    iconSize = 18.dp,
                    onClick = onBack
                )
                Text(
                    text = "Auto - ${settings.mode.displayName}",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (autoRunning) {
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
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = BimaShape.Medium,
                    color = colors.surfaceCard,
                    border = BorderStroke(1.dp, colors.borderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = if (fastBlockedBySafeMode) {
                                "Mode Fast dinonaktifkan saat Safe Mode aktif"
                            } else {
                                runtime.status
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (fastBlockedBySafeMode) colors.error else colors.textPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        val metrics = buildList {
                            if (runtime.detectionLatencyMs > 0L) {
                                add("${runtime.detectionRuntime.displayName} ${runtime.detectionLatencyMs}ms")
                            }
                            runtime.autoPreview?.questionNumber?.takeIf { it.isNotBlank() }?.let { no ->
                                add("Soal $no")
                            }
                        }
                        if (metrics.isNotEmpty()) {
                            Text(
                                text = metrics.joinToString(" | "),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Action(
                        label = if (autoRunning) "Pause Auto" else "Play Auto",
                        icon = if (autoRunning) R.drawable.ic_solar_pause else R.drawable.ic_solar_play,
                        filled = autoRunning,
                        enabled = !fastBlockedBySafeMode || autoRunning,
                        compact = true,
                        modifier = Modifier.weight(1f),
                        onClick = { auto.toggleAutoPlay(safeMode = safeMode) }
                    )
                    Action(
                        label = "Detect",
                        icon = R.drawable.ic_akar_search,
                        filled = false,
                        enabled = !autoRunning,
                        compact = true,
                        modifier = Modifier.weight(1f),
                        onClick = { auto.requestManualDetect() }
                    )
                }

                AutoModelSelectorRow(
                    label = "Model Vision",
                    value = resolvedVision?.let { "${it.provider.label} - ${it.model.id}" }
                        ?: "Belum ada model vision",
                    enabled = !autoRunning,
                    onClick = { pickerTarget = AutoModelTarget.VISION }
                )

                AutoModelSelectorRow(
                    label = "Model Jawaban",
                    value = resolvedAnswer?.let { "${it.provider.label} - ${it.model.id}" }
                        ?: "Belum ada model aktif",
                    enabled = !autoRunning,
                    onClick = { pickerTarget = AutoModelTarget.ANSWER }
                )

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AutoSwitchRow(
                        label = "Always On",
                        checked = runtime.alwaysOnEnabled,
                        onCheckedChange = { auto.setAlwaysOn(it) }
                    )
                    AutoSwitchRow(
                        label = "Draw Box",
                        checked = runtime.drawBoxEnabled,
                        onCheckedChange = { auto.setDrawBox(it) }
                    )
                }
            }
        }

        if (pickerTarget != AutoModelTarget.NONE) {
            val pickingVision = pickerTarget == AutoModelTarget.VISION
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
                onSelectEffort = {},
                onDismiss = { pickerTarget = AutoModelTarget.NONE },
                title = if (pickingVision) "Pilih Model Vision" else "Pilih Model Jawaban",
                showEfforts = false,
                emptyMessage = if (pickingVision) {
                    "Belum ada model vision dengan kredensial aktif di Pengaturan."
                } else {
                    "Belum ada model aktif di Pengaturan."
                },
                modifier = Modifier.fillMaxSize()
            )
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
            style = MaterialTheme.typography.labelSmall,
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
            .defaultMinSize(minHeight = 40.dp)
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
