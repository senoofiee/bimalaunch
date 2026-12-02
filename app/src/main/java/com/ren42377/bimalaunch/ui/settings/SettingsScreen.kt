package com.ren42377.bimalaunch.ui.settings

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ren42377.bimalaunch.R
import com.ren42377.bimalaunch.ai.chat.Protocol
import com.ren42377.bimalaunch.ai.chat.ProviderConfig
import com.ren42377.bimalaunch.ui.ai.Akar
import com.ren42377.bimalaunch.ui.strings.AppStrings
import com.ren42377.bimalaunch.ui.theme.BimaShape
import com.ren42377.bimalaunch.ui.theme.BimaTheme

/**
 * Settings tab hosting user-configurable options such as Safe Mode and AI providers.
 */
@Composable
fun SettingsScreen(
    strings: AppStrings,
    safeMode: Boolean,
    providers: List<ProviderConfig>,
    hasProviderApiKey: (String) -> Boolean,
    hasProviderCredentials: (ProviderConfig) -> Boolean,
    onToggleSafeMode: (Boolean) -> Unit,
    onAddProvider: () -> Unit,
    onEditProvider: (ProviderConfig) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = BimaTheme.colors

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
        Spacer(modifier = Modifier.height(108.dp))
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
