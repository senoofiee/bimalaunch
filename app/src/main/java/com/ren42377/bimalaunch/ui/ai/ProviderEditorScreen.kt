package com.ren42377.bimalaunch.ui.ai

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ren42377.bimalaunch.R
import com.ren42377.bimalaunch.ai.chat.BuiltinProviders
import com.ren42377.bimalaunch.ai.chat.ChatController
import com.ren42377.bimalaunch.ai.chat.DiscoveredModel
import com.ren42377.bimalaunch.ai.chat.ModelConfig
import com.ren42377.bimalaunch.ai.chat.OAuthLoginState
import com.ren42377.bimalaunch.ai.chat.OAuthTokenBundle
import com.ren42377.bimalaunch.ai.chat.Protocol
import com.ren42377.bimalaunch.ai.chat.ProviderAuthType
import com.ren42377.bimalaunch.ai.chat.ProviderConfig
import com.ren42377.bimalaunch.ai.chat.STANDARD_EFFORTS
import com.ren42377.bimalaunch.ai.chat.effortLabel
import com.ren42377.bimalaunch.ai.chat.sortEfforts
import com.ren42377.bimalaunch.ui.theme.BimaMotion
import com.ren42377.bimalaunch.ui.theme.BimaShape
import com.ren42377.bimalaunch.ui.theme.LocalBimaColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Provider picker dialog letting the user choose between built-in OAuth/free providers
 * (OpenAI Codex, Antigravity, OpenCode Free) and custom API key protocols
 * (OpenAI Compatible, Anthropic Compatible).
 */
@Composable
fun ProtocolChooserDialog(
    visible: Boolean,
    onSelect: (Protocol) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalBimaColors.current
    BimaModalOverlay(
        visible = visible,
        onDismiss = onDismiss
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 620.dp)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
                Text(
                    text = "Pilih penyedia AI",
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.textPrimary
                )
                Text(
                    text = "Hubungkan lewat akun OAuth, jalur gratis OpenCode, atau API key Anda sendiri.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary
                )

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "OAUTH & GRATIS",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textSecondary,
                        modifier = Modifier.padding(start = 2.dp, top = 2.dp)
                    )

                    ProtocolOptionCard(
                        title = Protocol.Codex.label,
                        badge = "OAuth",
                        icon = R.drawable.ic_akar_shield,
                        subtitle = "Login akun ChatGPT (GPT-6, GPT-5.6). Mendukung gambar, tools, dan thinking.",
                        onClick = { onSelect(Protocol.Codex) }
                    )

                    ProtocolOptionCard(
                        title = Protocol.Antigravity.label,
                        badge = "OAuth",
                        icon = R.drawable.ic_akar_globe,
                        subtitle = "Login akun Google (Gemini 4, Gemini 3.8, Claude 5.5/4.6). Mendukung gambar, tools, dan thinking.",
                        onClick = { onSelect(Protocol.Antigravity) }
                    )

                    ProtocolOptionCard(
                        title = Protocol.OpenCode.label,
                        badge = "Gratis",
                        icon = R.drawable.ic_akar_chat_bubble,
                        subtitle = "Tanpa API key (DeepSeek V4.1 Flash, MiMo V2.6, Nemotron, dll.). Langsung siap pakai.",
                        onClick = { onSelect(Protocol.OpenCode) }
                    )

                    Text(
                        text = "API KEY",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textSecondary,
                        modifier = Modifier.padding(start = 2.dp, top = 6.dp)
                    )

                    ProtocolOptionCard(
                        title = Protocol.OpenAiCompatible.label,
                        badge = "API Key",
                        icon = R.drawable.ic_akar_key,
                        subtitle = "Endpoint /chat/completions untuk OpenAI, OpenRouter, Groq, dan proxy kompatibel OpenAI.",
                        onClick = { onSelect(Protocol.OpenAiCompatible) }
                    )

                    ProtocolOptionCard(
                        title = Protocol.AnthropicCompatible.label,
                        badge = "API Key",
                        icon = R.drawable.ic_akar_key,
                        subtitle = "Endpoint /messages untuk Anthropic Claude dan proxy kompatibel Anthropic.",
                        onClick = { onSelect(Protocol.AnthropicCompatible) }
                    )
                }

                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, colors.borderSubtle),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.textSecondary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                ) {
                    Text(
                        text = "Batal",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.textSecondary
                    )
                }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProtocolOptionCard(
    title: String,
    badge: String,
    icon: Int,
    subtitle: String,
    onClick: () -> Unit
) {
    val colors = LocalBimaColors.current
    Surface(
        shape = BimaShape.Medium,
        color = colors.surfaceCard,
        border = BorderStroke(1.dp, colors.borderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .clip(BimaShape.Medium)
            .clickable(role = Role.Button, onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(colors.surfaceElevated)
                    .border(1.dp, colors.borderSubtle, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Akar(icon, tint = colors.textPrimary, size = 18.dp)
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textSecondary,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier
                            .align(Alignment.CenterVertically)
                            .clip(BimaShape.Pill)
                            .background(colors.surfaceElevated)
                            .border(1.dp, colors.borderSubtle, BimaShape.Pill)
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary
                )
            }
            Akar(R.drawable.ic_akar_arrow_right, tint = colors.textSecondary, size = 18.dp)
        }
    }
}

/**
 * Full-page provider configuration screen supporting Add and Edit modes across
 * OAuth (Codex, Antigravity), no-auth free (OpenCode), and API-key protocols.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProviderEditorScreen(
    chat: ChatController,
    protocol: Protocol,
    existing: ProviderConfig?,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    onDeleted: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = LocalBimaColors.current
    val oauthState by chat.oauthLogin.collectAsState()
    val isEdit = existing != null
    val hasSavedKey = remember(existing?.id) { existing != null && chat.hasApiKey(existing.id) }
    val hasSavedOAuth = remember(existing?.id) { existing != null && chat.hasOAuthTokens(existing.id) }

    var label by rememberSaveable(existing?.id, protocol) { mutableStateOf(existing?.label ?: protocol.label) }
    var baseUrl by rememberSaveable(existing?.id, protocol) { mutableStateOf(existing?.baseUrl ?: protocol.defaultUrl) }
    var apiKey by rememberSaveable(existing?.id) { mutableStateOf("") }
    var clearSavedOptionalKey by rememberSaveable(existing?.id) { mutableStateOf(false) }
    var models by remember(existing?.id, protocol) {
        mutableStateOf(existing?.models ?: BuiltinProviders.defaultModelsFor(protocol))
    }
    var pendingOAuth by remember(existing?.id, protocol) { mutableStateOf<OAuthTokenBundle?>(null) }
    var refreshingFreeModels by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    var showModelDialog by remember { mutableStateOf(false) }
    var editingModelIndex by remember { mutableStateOf<Int?>(null) }
    var lastEditingModel by remember { mutableStateOf<ModelConfig?>(null) }
    var modelDialogSession by remember { mutableStateOf(0) }

    // Capture newly completed OAuth tokens from ChatController's application-scoped flow.
    LaunchedEffect(oauthState, protocol) {
        val current = oauthState
        if (current is OAuthLoginState.Connected && current.protocol == protocol) {
            pendingOAuth = current.bundle
            error = null
        }
    }

    DisposableEffect(protocol, existing?.id) {
        onDispose {
            // Clear finished or failed OAuth states when leaving the screen so stale tokens do not leak.
            val current = chat.oauthLogin.value
            if (current is OAuthLoginState.Connected || current is OAuthLoginState.Failed) {
                chat.clearOAuthLogin()
            }
        }
    }

    val isOAuthReady = pendingOAuth != null || hasSavedOAuth
    val canSave = !saving && models.isNotEmpty() && when (protocol.authType) {
        ProviderAuthType.ApiKey -> baseUrl.trim().isNotEmpty() && (apiKey.isNotBlank() || hasSavedKey)
        ProviderAuthType.OAuth -> isOAuthReady
        ProviderAuthType.None -> true
    }

    val protocolSubtitle = when (protocol.authType) {
        ProviderAuthType.OAuth -> "${protocol.label} · OAuth"
        ProviderAuthType.None -> "${protocol.label} · Gratis tanpa API key"
        ProviderAuthType.ApiKey -> protocol.label
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 24.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            IconAction(
                R.drawable.ic_akar_chevron_left,
                "Kembali",
                enabled = !saving,
                onClick = {
                    chat.cancelOAuthLogin()
                    onBack()
                }
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isEdit) "Edit penyedia" else "Tambah penyedia",
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.textPrimary
                )
                Text(
                    text = protocolSubtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary
                )
            }
        }

        BimaTextField(
            value = label,
            onValueChange = { label = it },
            label = "Nama penyedia",
            placeholder = protocol.label,
            enabled = !saving,
            modifier = Modifier.fillMaxWidth()
        )

        when (protocol.authType) {
            ProviderAuthType.ApiKey -> {
                BimaTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = "URL dasar HTTPS",
                    placeholder = protocol.defaultUrl,
                    enabled = !saving,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth()
                )

                BimaTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = "API key",
                    placeholder = if (hasSavedKey) "Tersimpan (isi hanya jika ingin ganti)" else "sk-...",
                    leadingIcon = R.drawable.ic_akar_key,
                    enabled = !saving,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            ProviderAuthType.OAuth -> {
                OAuthConnectionCard(
                    protocol = protocol,
                    oauthState = oauthState,
                    connectedEmail = pendingOAuth?.email ?: existing?.accountEmail,
                    connectedPlan = pendingOAuth?.planType ?: existing?.planType,
                    connectedProject = pendingOAuth?.projectId ?: existing?.projectId,
                    isConnected = isOAuthReady,
                    enabled = !saving,
                    onOpenUrl = { url -> openExternalBrowser(context, url) },
                    onCopyAndOpen = { code, url ->
                        copyToClipboard(context, "Kode Codex", code)
                        Toast.makeText(context, "Kode $code disalin", Toast.LENGTH_SHORT).show()
                        openExternalBrowser(context, url)
                    },
                    onStartPrimaryLogin = {
                        error = null
                        when (protocol) {
                            Protocol.Codex -> chat.startCodexBrowserLogin { url -> openExternalBrowser(context, url) }
                            Protocol.Antigravity -> chat.startAntigravityBrowserLogin { url -> openExternalBrowser(context, url) }
                            else -> Unit
                        }
                    },
                    onStartDeviceLogin = {
                        error = null
                        chat.startCodexDeviceLogin()
                    },
                    onSubmitManualCallback = { rawUrl ->
                        chat.submitManualOAuthCallback(rawUrl)
                    },
                    onCancelLogin = { chat.cancelOAuthLogin() }
                )
            }

            ProviderAuthType.None -> {
                val hasOptionalKeyActive = apiKey.isNotBlank() || (hasSavedKey && !clearSavedOptionalKey)
                Surface(
                    shape = BimaShape.Medium,
                    color = colors.surfaceCard,
                    border = BorderStroke(1.dp, colors.borderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Akar(R.drawable.ic_akar_check, tint = colors.textPrimary, size = 16.dp)
                            Text(
                                text = if (hasOptionalKeyActive) "Mode OpenCode Zen (API Key)" else "Gratis tanpa API key",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.textPrimary
                            )
                        }
                        Text(
                            text = if (hasOptionalKeyActive) {
                                "Menggunakan API key resmi OpenCode Zen (/zen/v1). Anda dapat memakai model gratis maupun berbayar tanpa batas free-tier publik."
                            } else {
                                "Menggunakan jalur gratis OpenCode (/inference/v1) yang mengikuti batas kuota harian dari OpenCode. Jika kuota gratis penuh, isi API key OpenCode Zen (opencode.ai/auth) di bawah."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary
                        )
                    }
                }

                BimaTextField(
                    value = apiKey,
                    onValueChange = {
                        apiKey = it
                        if (it.isNotBlank()) clearSavedOptionalKey = false
                    },
                    label = "API key OpenCode Zen (opsional)",
                    placeholder = if (hasSavedKey && !clearSavedOptionalKey) {
                        "Tersimpan (isi hanya jika ingin ganti)"
                    } else {
                        "Opsional, dapatkan di opencode.ai/auth"
                    },
                    leadingIcon = R.drawable.ic_akar_key,
                    enabled = !saving,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth()
                )

                if (hasSavedKey && !clearSavedOptionalKey && apiKey.isBlank()) {
                    Action(
                        label = "Hapus API key (kembali ke mode gratis)",
                        icon = R.drawable.ic_akar_trash,
                        enabled = !saving,
                        compact = true
                    ) { clearSavedOptionalKey = true }
                }
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "MODEL (${models.size})",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary
                )
                Text(
                    text = "Ketuk tag untuk edit",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textDisabled
                )
            }

            FloatlyTransition(
                target = models.isEmpty(),
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(tween(220, easing = BimaMotion.EaseOutSnappy))
            ) { empty ->
                if (empty) {
                    Surface(
                        shape = BimaShape.Medium,
                        color = colors.surfaceCard,
                        border = BorderStroke(1.dp, colors.borderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Belum ada model ditambahkan. Tekan tombol di bawah untuk menambah model.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                } else {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateContentSize(tween(220, easing = BimaMotion.EaseOutSnappy)),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        models.forEachIndexed { index, model ->
                            ModelTagChip(
                                model = model,
                                onEdit = {
                                    editingModelIndex = index
                                    lastEditingModel = model
                                    modelDialogSession += 1
                                    showModelDialog = true
                                },
                                onRemove = {
                                    models = models.filterIndexed { i, _ -> i != index }
                                }
                            )
                        }
                    }
                }
            }

            if (protocol == Protocol.OpenCode) {
                val usingKey = apiKey.isNotBlank() || (hasSavedKey && !clearSavedOptionalKey)
                Action(
                    label = when {
                        refreshingFreeModels -> "Memuat daftar model..."
                        usingKey -> "Segarkan daftar model OpenCode Zen"
                        else -> "Segarkan model gratis terbaru"
                    },
                    icon = R.drawable.ic_akar_arrow_clockwise,
                    enabled = !saving && !refreshingFreeModels,
                    compact = true,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    refreshingFreeModels = true
                    error = null
                    scope.launch {
                        try {
                            val live = chat.discoverModels(
                                protocol = Protocol.OpenCode,
                                baseUrl = Protocol.OpenCode.defaultUrl,
                                apiKey = apiKey.trim().takeIf { it.isNotEmpty() },
                                existingProviderId = if (clearSavedOptionalKey) null else existing?.id
                            )
                            if (live.isNotEmpty()) {
                                models = live.map { item ->
                                    ModelConfig(
                                        id = item.id,
                                        supportsImages = item.supportsImagesHint,
                                        supportsTools = item.supportsToolsHint,
                                        supportsWebSearch = true,
                                        efforts = item.detectedEfforts,
                                        defaultEffort = item.detectedEfforts.find { it == "high" || it == "medium" }
                                            ?: item.detectedEfforts.firstOrNull(),
                                        effortRequestSpec = item.suggestedEffortSpec.ifBlank { Protocol.OpenCode.defaultEffortSpec }
                                    )
                                }
                            }
                        } catch (exception: Exception) {
                            if (exception is CancellationException) throw exception
                            error = exception.message ?: "Gagal menyegarkan daftar model OpenCode."
                        } finally {
                            refreshingFreeModels = false
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = {
                    editingModelIndex = null
                    lastEditingModel = null
                    modelDialogSession += 1
                    showModelDialog = true
                },
                enabled = !saving,
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, colors.borderPrimary),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.textPrimary),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
            ) {
                Akar(R.drawable.ic_akar_plus, tint = colors.textPrimary, size = 16.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Tambah model",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.textPrimary
                )
            }
        }

        FloatlyVisible(error != null) {
            Text(
                text = error.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.error
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        Button(
            onClick = {
                when {
                    protocol.authType == ProviderAuthType.ApiKey && baseUrl.trim().isEmpty() -> {
                        error = "Masukkan URL dasar HTTPS."
                        return@Button
                    }
                    protocol.authType == ProviderAuthType.ApiKey && apiKey.isBlank() && !hasSavedKey -> {
                        error = "Masukkan API key."
                        return@Button
                    }
                    protocol.authType == ProviderAuthType.OAuth && !isOAuthReady -> {
                        error = "Login ke akun ${protocol.label} terlebih dahulu."
                        return@Button
                    }
                    models.isEmpty() -> {
                        error = "Tambahkan minimal 1 model terlebih dahulu."
                        return@Button
                    }
                }
                saving = true
                error = null
                scope.launch {
                    try {
                        val effectiveBaseUrl = if (protocol.authType == ProviderAuthType.ApiKey) {
                            baseUrl.trim()
                        } else {
                            protocol.defaultUrl
                        }
                        val candidate = if (existing != null) {
                            existing.copy(
                                label = label.trim().ifBlank { protocol.label },
                                baseUrl = effectiveBaseUrl,
                                models = models,
                                accountEmail = pendingOAuth?.email ?: existing.accountEmail,
                                accountId = pendingOAuth?.accountId ?: existing.accountId,
                                planType = pendingOAuth?.planType ?: existing.planType,
                                projectId = pendingOAuth?.projectId ?: existing.projectId
                            )
                        } else {
                            ProviderConfig(
                                label = label.trim().ifBlank { protocol.label },
                                protocol = protocol,
                                baseUrl = effectiveBaseUrl,
                                models = models,
                                accountEmail = pendingOAuth?.email,
                                accountId = pendingOAuth?.accountId,
                                planType = pendingOAuth?.planType,
                                projectId = pendingOAuth?.projectId
                            )
                        }
                        when (protocol.authType) {
                            ProviderAuthType.ApiKey -> {
                                if (existing != null) {
                                    chat.updateProvider(candidate, apiKey.trim().takeIf { it.isNotEmpty() })
                                } else {
                                    chat.saveProvider(candidate, apiKey.trim())
                                }
                            }
                            ProviderAuthType.OAuth -> {
                                if (existing != null) {
                                    chat.updateOAuthProvider(candidate, pendingOAuth)
                                } else {
                                    chat.saveOAuthProvider(candidate, checkNotNull(pendingOAuth))
                                }
                            }
                            ProviderAuthType.None -> {
                                chat.saveNoAuthProvider(
                                    provider = candidate,
                                    optionalApiKey = apiKey.trim().takeIf { it.isNotEmpty() },
                                    clearApiKey = clearSavedOptionalKey
                                )
                            }
                        }
                        apiKey = ""
                        chat.clearOAuthLogin()
                        onSaved()
                    } catch (exception: Exception) {
                        if (exception is CancellationException) throw exception
                        error = exception.message ?: "Penyedia tidak dapat disimpan."
                    } finally {
                        saving = false
                    }
                }
            },
            enabled = !saving,
            shape = RoundedCornerShape(50),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (canSave) colors.primary else colors.surfaceDisabled,
                contentColor = if (canSave) colors.onPrimary else colors.textSecondary,
                disabledContainerColor = colors.surfaceDisabled,
                disabledContentColor = colors.textDisabled
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
        ) {
            Text(
                text = if (saving) "Menyimpan..." else "Simpan penyedia",
                style = MaterialTheme.typography.labelLarge
            )
        }

        if (existing != null) {
            OutlinedButton(
                onClick = {
                    chat.cancelOAuthLogin()
                    chat.deleteProvider(existing.id)
                    onDeleted()
                },
                enabled = !saving,
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, colors.error),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.error),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
            ) {
                Akar(R.drawable.ic_akar_trash, tint = colors.error, size = 16.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Hapus penyedia",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.error
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }

        ModelConfigDialog(
            visible = showModelDialog,
            sessionKey = modelDialogSession,
            protocol = protocol,
            initial = lastEditingModel,
            discover = {
                chat.discoverModels(
                    protocol = protocol,
                    baseUrl = baseUrl.trim(),
                    apiKey = apiKey.trim().takeIf { it.isNotEmpty() },
                    existingProviderId = if (clearSavedOptionalKey) null else existing?.id,
                    pendingOAuth = pendingOAuth
                )
            },
            onDismiss = { showModelDialog = false },
            onSave = { savedModel ->
                val targetIndex = editingModelIndex
                models = if (targetIndex != null && targetIndex in models.indices) {
                    models.mapIndexed { idx, old -> if (idx == targetIndex) savedModel else old }
                } else {
                    models.filterNot { it.id.equals(savedModel.id, ignoreCase = true) } + savedModel
                }
                showModelDialog = false
            }
        )
    }
}

private enum class OAuthUiStage {
    IDLE,
    WORKING,
    WAITING_BROWSER,
    WAITING_DEVICE_CODE
}

@Composable
private fun OAuthConnectionCard(
    protocol: Protocol,
    oauthState: OAuthLoginState,
    connectedEmail: String?,
    connectedPlan: String?,
    connectedProject: String?,
    isConnected: Boolean,
    enabled: Boolean,
    onOpenUrl: (String) -> Unit,
    onCopyAndOpen: (code: String, url: String) -> Unit,
    onStartPrimaryLogin: () -> Unit,
    onStartDeviceLogin: () -> Unit,
    onSubmitManualCallback: (String) -> Unit,
    onCancelLogin: () -> Unit
) {
    val colors = LocalBimaColors.current
    val activeForProtocol = when (oauthState) {
        is OAuthLoginState.WaitingBrowser -> oauthState.protocol == protocol
        is OAuthLoginState.WaitingDeviceCode -> oauthState.protocol == protocol
        is OAuthLoginState.Working -> oauthState.protocol == protocol
        is OAuthLoginState.Failed -> oauthState.protocol == protocol
        else -> false
    }
    var manualUrl by remember { mutableStateOf("") }
    // Keep snapshots across OAuth state transitions so FloatlyTransition exits with valid text.
    var lastBrowserState by remember { mutableStateOf<OAuthLoginState.WaitingBrowser?>(null) }
    var lastDeviceState by remember { mutableStateOf<OAuthLoginState.WaitingDeviceCode?>(null) }
    var lastWorkingState by remember { mutableStateOf<OAuthLoginState.Working?>(null) }
    var lastFailedMessage by remember { mutableStateOf<String?>(null) }
    if (activeForProtocol) {
        when (oauthState) {
            is OAuthLoginState.WaitingBrowser -> lastBrowserState = oauthState
            is OAuthLoginState.WaitingDeviceCode -> lastDeviceState = oauthState
            is OAuthLoginState.Working -> lastWorkingState = oauthState
            is OAuthLoginState.Failed -> lastFailedMessage = oauthState.message
            else -> Unit
        }
    }
    val oauthStage = when {
        activeForProtocol && oauthState is OAuthLoginState.WaitingBrowser -> OAuthUiStage.WAITING_BROWSER
        activeForProtocol && oauthState is OAuthLoginState.WaitingDeviceCode -> OAuthUiStage.WAITING_DEVICE_CODE
        activeForProtocol && oauthState is OAuthLoginState.Working -> OAuthUiStage.WORKING
        else -> OAuthUiStage.IDLE
    }

    Surface(
        shape = BimaShape.Medium,
        color = colors.surfaceCard,
        border = BorderStroke(1.dp, colors.borderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(tween(240, easing = BimaMotion.EaseOutSnappy))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (protocol == Protocol.Codex) "AKUN OPENAI CODEX" else "AKUN GOOGLE ANTIGRAVITY",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary
                )
                AnimatedVisibility(
                    visible = isConnected,
                    enter = fadeIn(tween(180, easing = BimaMotion.EaseOutSnappy)) +
                        scaleIn(initialScale = 0.85f, animationSpec = tween(200, easing = BimaMotion.EaseOutSnappy)),
                    exit = fadeOut(tween(140, easing = BimaMotion.EaseOutSnappy)) +
                        scaleOut(targetScale = 0.85f, animationSpec = tween(140, easing = BimaMotion.EaseOutSnappy))
                ) {
                    Row(
                        modifier = Modifier
                            .clip(BimaShape.Pill)
                            .background(colors.surfaceElevated)
                            .border(1.dp, colors.borderSubtle, BimaShape.Pill)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Akar(R.drawable.ic_akar_check, tint = colors.textPrimary, size = 12.dp)
                        Text(
                            text = "Terhubung",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textPrimary
                        )
                    }
                }
            }

            FloatlyTransition(target = isConnected) { connected ->
                if (connected) {
                    val detailLines = buildList {
                        if (!connectedEmail.isNullOrBlank()) {
                            val suffix = connectedPlan?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                            add("Akun: $connectedEmail$suffix")
                        } else {
                            add("Token OAuth tersimpan dengan aman.")
                        }
                        if (!connectedProject.isNullOrBlank()) {
                            add("Proyek: $connectedProject")
                        }
                    }
                    Text(
                        text = detailLines.joinToString("\n"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textPrimary
                    )
                } else {
                    Text(
                        text = if (protocol == Protocol.Codex) {
                            "Masuk dengan akun ChatGPT Anda untuk mengakses model Codex tanpa API key terpisah."
                        } else {
                            "Masuk dengan akun Google Anda untuk mengakses Gemini 4, Gemini 3.8, dan Claude lewat Antigravity."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary
                    )
                }
            }

            FloatlyTransition(target = oauthStage) { stage ->
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    when (stage) {
                        OAuthUiStage.WAITING_BROWSER -> {
                            val browserState = lastBrowserState
                            if (browserState != null) {
                                Text(
                                    text = browserState.status,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textPrimary
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Action(
                                        label = "Buka browser",
                                        icon = R.drawable.ic_akar_globe,
                                        filled = true,
                                        compact = true,
                                        modifier = Modifier.weight(1f)
                                    ) { onOpenUrl(browserState.authorizeUrl) }
                                    Action(
                                        label = "Batal",
                                        icon = R.drawable.ic_akar_cross,
                                        compact = true
                                    ) { onCancelLogin() }
                                }
                                BimaTextField(
                                    value = manualUrl,
                                    onValueChange = { manualUrl = it },
                                    label = "Fallback: tempel URL callback jika tidak kembali otomatis",
                                    placeholder = "http://localhost:...",
                                    modifier = Modifier.fillMaxWidth()
                                )
                                FloatlyVisible(visible = manualUrl.isNotBlank()) {
                                    Action(
                                        label = "Gunakan URL callback",
                                        icon = R.drawable.ic_akar_check,
                                        compact = true,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        onSubmitManualCallback(manualUrl)
                                        manualUrl = ""
                                    }
                                }
                            }
                        }

                        OAuthUiStage.WAITING_DEVICE_CODE -> {
                            val deviceState = lastDeviceState
                            if (deviceState != null) {
                                Text(
                                    text = deviceState.status,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textSecondary
                                )
                                Surface(
                                    shape = BimaShape.Medium,
                                    color = colors.surfaceElevated,
                                    border = BorderStroke(1.dp, colors.borderPrimary),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = deviceState.userCode,
                                        style = MaterialTheme.typography.headlineMedium.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = colors.textPrimary,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Action(
                                        label = "Salin & buka tautan",
                                        icon = R.drawable.ic_akar_copy,
                                        filled = true,
                                        compact = true,
                                        modifier = Modifier.weight(1f)
                                    ) { onCopyAndOpen(deviceState.userCode, deviceState.verificationUrl) }
                                    Action(
                                        label = "Batal",
                                        icon = R.drawable.ic_akar_cross,
                                        compact = true
                                    ) { onCancelLogin() }
                                }
                            }
                        }

                        OAuthUiStage.WORKING -> {
                            val workingState = lastWorkingState
                            if (workingState != null) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = workingState.status,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.textPrimary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Action(
                                        label = "Batal",
                                        compact = true
                                    ) { onCancelLogin() }
                                }
                            }
                        }

                        OAuthUiStage.IDLE -> {
                            val hasError = activeForProtocol && oauthState is OAuthLoginState.Failed
                            FloatlyVisible(visible = hasError) {
                                Text(
                                    text = lastFailedMessage.orEmpty(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.error
                                )
                            }
                            Button(
                                onClick = onStartPrimaryLogin,
                                enabled = enabled,
                                shape = RoundedCornerShape(50),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.primary,
                                    contentColor = colors.onPrimary
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp)
                            ) {
                                Akar(R.drawable.ic_akar_globe, tint = colors.onPrimary, size = 16.dp)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = when {
                                        isConnected -> "Login ulang via browser"
                                        protocol == Protocol.Codex -> "Login dengan ChatGPT"
                                        else -> "Login dengan Google"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.onPrimary
                                )
                            }
                            if (protocol == Protocol.Codex) {
                                OutlinedButton(
                                    onClick = onStartDeviceLogin,
                                    enabled = enabled,
                                    shape = RoundedCornerShape(50),
                                    border = BorderStroke(1.dp, colors.borderPrimary),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.textPrimary),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(44.dp)
                                ) {
                                    Akar(R.drawable.ic_akar_key, tint = colors.textPrimary, size = 16.dp)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Login dengan kode perangkat",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = colors.textPrimary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun openExternalBrowser(context: Context, url: String) {
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }.onFailure {
        Toast.makeText(context, "Tidak ada browser yang tersedia di perangkat ini.", Toast.LENGTH_SHORT).show()
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    manager.setPrimaryClip(ClipData.newPlainText(label, text))
}

@Composable
private fun ModelTagChip(
    model: ModelConfig,
    onEdit: () -> Unit,
    onRemove: () -> Unit
) {
    val colors = LocalBimaColors.current
    Row(
        modifier = Modifier
            .clip(BimaShape.Pill)
            .background(colors.surfaceCard)
            .border(1.dp, colors.borderSubtle, BimaShape.Pill)
            .clickable(role = Role.Button, onClick = onEdit)
            .padding(start = 12.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = model.id,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (model.efforts.isNotEmpty()) {
            Text(
                text = "${model.efforts.size} effort",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary
            )
        }
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onRemove),
            contentAlignment = Alignment.Center
        ) {
            Akar(R.drawable.ic_akar_cross, label = "Hapus ${model.id}", tint = colors.textSecondary, size = 12.dp)
        }
    }
}

/**
 * Dialog for adding or editing a model under a provider, featuring model discovery with
 * effort auto-detection, multi-select effort levels, custom effort request format input,
 * and capability toggles (Images, Function Tools, Web Search).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModelConfigDialog(
    visible: Boolean,
    sessionKey: Int,
    protocol: Protocol,
    initial: ModelConfig?,
    discover: suspend () -> List<DiscoveredModel>,
    onDismiss: () -> Unit,
    onSave: (ModelConfig) -> Unit
) {
    val scope = rememberCoroutineScope()
    val colors = LocalBimaColors.current

    var modelId by remember(sessionKey, initial?.id) { mutableStateOf(initial?.id.orEmpty()) }
    var selectedEfforts by remember(sessionKey, initial?.id) { mutableStateOf(initial?.efforts?.toSet() ?: emptySet()) }
    var effortRequestSpec by remember(sessionKey, initial?.id) {
        mutableStateOf(initial?.effortRequestSpec?.ifBlank { protocol.defaultEffortSpec } ?: protocol.defaultEffortSpec)
    }
    var supportsImages by remember(sessionKey, initial?.id) {
        mutableStateOf(initial?.supportsImages ?: (protocol == Protocol.Codex || protocol == Protocol.Antigravity))
    }
    var supportsTools by remember(sessionKey, initial?.id) {
        mutableStateOf(initial?.supportsTools ?: (protocol.authType != ProviderAuthType.ApiKey))
    }
    var supportsWebSearch by remember(sessionKey, initial?.id) {
        mutableStateOf(initial?.supportsWebSearch ?: (protocol.authType != ProviderAuthType.ApiKey))
    }

    var discovered by remember(sessionKey) { mutableStateOf<List<DiscoveredModel>>(emptyList()) }
    var fetching by remember(sessionKey) { mutableStateOf(false) }
    var detectionNote by remember(sessionKey) { mutableStateOf<String?>(null) }
    var error by remember(sessionKey) { mutableStateOf<String?>(null) }
    var lastDetectionNote by remember(sessionKey) { mutableStateOf<String?>(null) }
    var lastError by remember(sessionKey) { mutableStateOf<String?>(null) }
    var lastFiltered by remember(sessionKey) { mutableStateOf<List<DiscoveredModel>>(emptyList()) }
    if (detectionNote != null) lastDetectionNote = detectionNote
    if (error != null) lastError = error

    fun applyDiscovered(choice: DiscoveredModel) {
        modelId = choice.id
        if (choice.detectedEfforts.isNotEmpty()) {
            selectedEfforts = choice.detectedEfforts.toSet()
            val spec = choice.suggestedEffortSpec.ifBlank { protocol.defaultEffortSpec }
            effortRequestSpec = spec
            detectionNote = "Terdeteksi: ${choice.detectedEfforts.joinToString(", ")}"
        } else {
            detectionNote = "Model dipilih. Anda tetap bisa memilih effort secara manual."
        }
        if (initial == null) {
            supportsImages = choice.supportsImagesHint
            supportsTools = choice.supportsToolsHint
        }
    }

    BimaModalOverlay(
        visible = visible,
        onDismiss = onDismiss,
        maxWidth = 480.dp,
        horizontalPadding = 18.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 620.dp)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
                Text(
                    text = if (initial == null) "Tambah model" else "Edit model",
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.textPrimary
                )

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .animateContentSize(tween(220, easing = BimaMotion.EaseOutSnappy))
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BimaTextField(
                        value = modelId,
                        onValueChange = { modelId = it },
                        label = "ID model",
                        placeholder = when (protocol) {
                            Protocol.AnthropicCompatible -> "Contoh: claude-sonnet-4-20250514"
                            Protocol.Codex -> "Contoh: gpt-6.2-sol"
                            Protocol.Antigravity -> "Contoh: gemini-4-hydrogen"
                            Protocol.OpenCode -> "Contoh: deepseek-v4.1-flash-free"
                            Protocol.OpenAiCompatible -> "Contoh: gpt-4o-mini"
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Action(
                        label = if (fetching) "Memuat daftar model..." else "Muat daftar model & deteksi effort",
                        icon = R.drawable.ic_akar_arrow_clockwise,
                        enabled = !fetching,
                        compact = true,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        fetching = true
                        error = null
                        detectionNote = null
                        scope.launch {
                            try {
                                val list = discover()
                                discovered = list
                                if (list.isEmpty()) {
                                    error = "Daftar model kosong. Masukkan ID model secara manual."
                                } else {
                                    val exactMatch = list.find { it.id.equals(modelId.trim(), ignoreCase = true) }
                                    if (exactMatch != null) applyDiscovered(exactMatch)
                                }
                            } catch (exception: Exception) {
                                if (exception is CancellationException) throw exception
                                error = "${exception.message ?: "Gagal memuat daftar model."} Masukkan ID model secara manual."
                            } finally {
                                fetching = false
                            }
                        }
                    }

                    FloatlyVisible(error != null) {
                        Text(
                            text = lastError.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.error
                        )
                    }

                    val filtered = discovered.filter {
                        modelId.isBlank() || it.id.contains(modelId, true) || it.title.contains(modelId, true)
                    }
                    if (filtered.isNotEmpty()) {
                        lastFiltered = filtered
                    }
                    FloatlyVisible(visible = filtered.isNotEmpty()) {
                        Surface(
                            shape = BimaShape.Medium,
                            color = colors.surfaceCard,
                            border = BorderStroke(1.dp, colors.borderSubtle),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .heightIn(max = 148.dp)
                                    .verticalScroll(rememberScrollState())
                            ) {
                                lastFiltered.take(60).forEachIndexed { index, choice ->
                                    if (index > 0) {
                                        HorizontalDivider(color = colors.borderSubtle)
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { applyDiscovered(choice) }
                                            .padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = choice.id,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = colors.textPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (choice.detectedEfforts.isNotEmpty()) {
                                                Text(
                                                    text = "Effort: ${choice.detectedEfforts.joinToString(", ")}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = colors.textSecondary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        if (choice.id.equals(modelId.trim(), ignoreCase = true)) {
                                            Akar(R.drawable.ic_akar_check, tint = colors.textPrimary, size = 16.dp)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    FloatlyVisible(detectionNote != null) {
                        Text(
                            text = lastDetectionNote.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "EFFORT (BISA PILIH BEBERAPA)",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textSecondary
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            STANDARD_EFFORTS.forEach { level ->
                                val active = level in selectedEfforts
                                Action(
                                    label = effortLabel(level),
                                    icon = if (active) R.drawable.ic_akar_check else null,
                                    filled = active,
                                    compact = true
                                ) {
                                    selectedEfforts = if (active) {
                                        selectedEfforts - level
                                    } else {
                                        selectedEfforts + level
                                    }
                                }
                            }
                        }
                    }

                    if (protocol.authType == ProviderAuthType.ApiKey) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            BimaTextField(
                                value = effortRequestSpec,
                                onValueChange = { effortRequestSpec = it },
                                label = "Format request effort",
                                placeholder = protocol.defaultEffortSpec,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = "Contoh: reasoning_effort, reasoning.effort, output_config.effort, thinking.budget_tokens, model_suffix, atau JSON {\"reasoning\":{\"effort\":\"{{effort}}\"}}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary
                            )
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "KEMAMPUAN MODEL",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textSecondary
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Action(
                                label = "Gambar",
                                icon = R.drawable.ic_akar_image,
                                filled = supportsImages,
                                compact = true
                            ) { supportsImages = !supportsImages }
                            Action(
                                label = "Function Tools",
                                icon = R.drawable.ic_akar_wrench,
                                filled = supportsTools,
                                compact = true
                            ) { supportsTools = !supportsTools }
                            Action(
                                label = "Web Search",
                                icon = R.drawable.ic_akar_globe,
                                filled = supportsWebSearch,
                                compact = true
                            ) { supportsWebSearch = !supportsWebSearch }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, colors.borderSubtle),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.textSecondary),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                    ) {
                        Text(
                            text = "Batal",
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.textSecondary
                        )
                    }
                    Button(
                        onClick = {
                            val trimmedId = modelId.trim()
                            if (trimmedId.isEmpty()) return@Button
                            val sorted = sortEfforts(selectedEfforts)
                            val nextDefault = initial?.defaultEffort?.takeIf { it in sorted }
                                ?: sorted.find { it == "medium" }
                                ?: sorted.firstOrNull()
                            onSave(
                                ModelConfig(
                                    id = trimmedId,
                                    supportsImages = supportsImages,
                                    supportsTools = supportsTools,
                                    supportsWebSearch = supportsWebSearch,
                                    efforts = sorted,
                                    defaultEffort = nextDefault,
                                    effortRequestSpec = effortRequestSpec.trim().ifBlank { protocol.defaultEffortSpec }
                                )
                            )
                        },
                        enabled = modelId.isNotBlank(),
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primary,
                            contentColor = colors.onPrimary,
                            disabledContainerColor = colors.surfaceDisabled,
                            disabledContentColor = colors.textDisabled
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                    ) {
                        Text(
                            text = "Simpan",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
        }
    }
}
