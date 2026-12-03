package com.ren42377.bimalaunch.ai.chat

import android.content.Context
import android.net.Uri
import com.ren42377.bimalaunch.ai.tools.ToolOutcome
import com.ren42377.bimalaunch.ai.tools.WebSearchTools
import com.ren42377.bimalaunch.ai.tools.WebViewTools
import com.ren42377.bimalaunch.ai.tools.WebViewToolsHost
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import java.security.MessageDigest
import java.util.Locale

sealed interface OAuthLoginState {
    data object Idle : OAuthLoginState
    data class WaitingBrowser(
        val protocol: Protocol,
        val authorizeUrl: String,
        val status: String
    ) : OAuthLoginState

    data class WaitingDeviceCode(
        val protocol: Protocol,
        val userCode: String,
        val verificationUrl: String,
        val status: String
    ) : OAuthLoginState

    data class Working(
        val protocol: Protocol,
        val status: String
    ) : OAuthLoginState

    data class Connected(
        val protocol: Protocol,
        val bundle: OAuthTokenBundle
    ) : OAuthLoginState

    data class Failed(
        val protocol: Protocol,
        val message: String
    ) : OAuthLoginState
}

class ChatController(private val context: Context, private val scope: CoroutineScope) {
    private val storage = ChatStorage(context)
    private val codexOAuth = CodexOAuthClient()
    private val antigravityOAuth = AntigravityOAuthClient()
    private val tokenManager = OAuthTokenManager(storage, codexOAuth, antigravityOAuth)
    private val api = ProviderApi(storage::attachmentBytes)
    private val webViewTools = WebViewTools(storage)
    private val webSearchTools = WebSearchTools()
    val state = storage.state

    /**
     * Bound by ExamWebViewScreen while the exam WebView is active so capture_webview
     * can capture visual WebView screenshots without extra Android permissions.
     */
    @Volatile
    var webViewHost: WebViewToolsHost? = null

    private val mutableDraft = MutableStateFlow("")
    val draft = mutableDraft.asStateFlow()
    private val mutableEditingMessageId = MutableStateFlow<String?>(null)
    val editingMessageId = mutableEditingMessageId.asStateFlow()
    private val mutableAttachments = MutableStateFlow<List<Attachment>>(emptyList())
    val attachments = mutableAttachments.asStateFlow()
    private val mutableStreamingSegments = MutableStateFlow<List<MessageSegment>>(emptyList())
    val streamingSegments = mutableStreamingSegments.asStateFlow()
    private val mutableBusy = MutableStateFlow(false)
    val busy = mutableBusy.asStateFlow()
    private val mutableLoadingAttachment = MutableStateFlow(false)
    val loadingAttachment = mutableLoadingAttachment.asStateFlow()
    private val mutableError = MutableStateFlow<String?>(null)
    val error = mutableError.asStateFlow()
    private val mutableOAuthLogin = MutableStateFlow<OAuthLoginState>(OAuthLoginState.Idle)
    val oauthLogin = mutableOAuthLogin.asStateFlow()
    private var sending: Job? = null
    private var runSequence = 0L
    private var activeRunId = 0L
    private var activeStopAction: (() -> Unit)? = null
    private var oauthJob: Job? = null
    private var activeLoopback: LoopbackOAuthServer? = null
    private var manualCallback: CompletableDeferred<String>? = null

    fun isOverlayLeftSide(): Boolean = storage.isOverlayLeftSide()

    fun setOverlayLeftSide(left: Boolean) = storage.setOverlayLeftSide(left)

    fun isFloatTutorialCompleted(): Boolean = storage.isFloatTutorialCompleted()

    fun setFloatTutorialCompleted(completed: Boolean) = storage.setFloatTutorialCompleted(completed)

    fun setDraft(text: String) {
        mutableDraft.value = text
    }

    fun beginEditMessage(messageId: String) {
        if (busy.value || loadingAttachment.value) return
        val thread = selected() ?: return
        val target = thread.messages.find { it.id == messageId && it.role == Role.User } ?: return
        mutableEditingMessageId.value = target.id
        mutableDraft.value = target.text
        showError(null)
    }

    fun cancelEdit() {
        mutableEditingMessageId.value = null
        mutableDraft.value = ""
    }

    fun showError(message: String?) {
        mutableError.value = message
    }

    fun hasApiKey(providerId: String): Boolean = storage.hasApiKey(providerId)

    fun hasOAuthTokens(providerId: String): Boolean = storage.hasOAuthTokens(providerId)

    fun hasCredentials(provider: ProviderConfig): Boolean = storage.hasCredentials(provider)

    internal fun createAutoProviderApi(attachmentBytes: (Attachment) -> ByteArray): ProviderApi =
        ProviderApi(attachmentBytes = attachmentBytes, http = api.sharedHttpClient())

    internal fun downloadHttpClient(): okhttp3.OkHttpClient = api.sharedHttpClient()

    internal suspend fun resolveAutoRequestContext(
        provider: ProviderConfig,
        conversationId: String,
        forceRefresh: Boolean = false,
        systemPromptOverride: String? = null
    ): ProviderRequestContext = tokenManager.resolveRequestContext(
        provider = provider,
        conversationId = conversationId,
        forceRefresh = forceRefresh
    ).copy(systemPromptOverride = systemPromptOverride)

    fun cancelOAuthLogin() {
        oauthJob?.cancel()
        oauthJob = null
        activeLoopback?.close()
        activeLoopback = null
        manualCallback?.cancel()
        manualCallback = null
        mutableOAuthLogin.value = OAuthLoginState.Idle
    }

    fun clearOAuthLogin() {
        if (oauthJob?.isActive == true) cancelOAuthLogin()
        else mutableOAuthLogin.value = OAuthLoginState.Idle
    }

    fun submitManualOAuthCallback(rawUrl: String) {
        val trimmed = rawUrl.trim()
        if (trimmed.isNotEmpty()) {
            manualCallback?.complete(trimmed)
        }
    }

    fun startCodexBrowserLogin(onOpenUrl: (String) -> Unit) {
        cancelOAuthLogin()
        oauthJob = scope.launch {
            var server: LoopbackOAuthServer? = null
            try {
                mutableOAuthLogin.value = OAuthLoginState.Working(Protocol.Codex, "Menyiapkan server login lokal...")
                server = withContext(Dispatchers.IO) {
                    LoopbackOAuthServer(
                        port = CodexOAuthClient.FIXED_PORT,
                        callbackHost = "localhost",
                        callbackPath = CodexOAuthClient.CALLBACK_PATH
                    )
                }
                activeLoopback = server
                val pkce = PkceGenerator.generate()
                val authorizeUrl = codexOAuth.buildAuthorizeUrl(server.redirectUri, pkce)
                val manual = CompletableDeferred<String>()
                manualCallback = manual
                mutableOAuthLogin.value = OAuthLoginState.WaitingBrowser(
                    protocol = Protocol.Codex,
                    authorizeUrl = authorizeUrl,
                    status = "Selesaikan login ChatGPT di browser, lalu kembali ke BimaLaunch."
                )
                withContext(Dispatchers.Main.immediate) { onOpenUrl(authorizeUrl) }

                val redirectTarget = awaitLoopbackOrManual(server, manual)
                server.close()
                activeLoopback = null

                val params = LoopbackOAuthServer.parseQueryParams(redirectTarget)
                params["error"]?.takeIf { it.isNotBlank() }?.let { err ->
                    val desc = params["error_description"]?.takeIf { it.isNotBlank() } ?: err
                    error("Login Codex ditolak: $desc")
                }
                if (params["state"] != pkce.state) {
                    error("State callback Codex tidak cocok. Silakan coba login lagi.")
                }
                val code = params["code"]?.takeIf { it.isNotBlank() }
                    ?: error("Kode otorisasi Codex tidak ditemukan pada callback.")

                mutableOAuthLogin.value = OAuthLoginState.Working(Protocol.Codex, "Menukar token Codex...")
                val bundle = codexOAuth.exchangeAuthorizationCode(code, server.redirectUri, pkce.codeVerifier)
                mutableOAuthLogin.value = OAuthLoginState.Connected(Protocol.Codex, bundle)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                mutableOAuthLogin.value = OAuthLoginState.Failed(
                    protocol = Protocol.Codex,
                    message = presentable(error, "Login browser Codex gagal. Coba login dengan kode perangkat.")
                )
            } finally {
                server?.close()
                if (activeLoopback === server) activeLoopback = null
                manualCallback = null
            }
        }
    }

    fun startCodexDeviceLogin() {
        cancelOAuthLogin()
        oauthJob = scope.launch {
            try {
                mutableOAuthLogin.value = OAuthLoginState.Working(Protocol.Codex, "Meminta kode perangkat Codex...")
                val session = codexOAuth.startDeviceCode()
                mutableOAuthLogin.value = OAuthLoginState.WaitingDeviceCode(
                    protocol = Protocol.Codex,
                    userCode = session.userCode,
                    verificationUrl = session.verificationUrl,
                    status = "Buka tautan verifikasi dan masukkan kode di atas. BimaLaunch menunggu otomatis..."
                )
                val bundle = codexOAuth.pollDeviceCode(session)
                mutableOAuthLogin.value = OAuthLoginState.Connected(Protocol.Codex, bundle)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                mutableOAuthLogin.value = OAuthLoginState.Failed(
                    protocol = Protocol.Codex,
                    message = presentable(error, "Login kode perangkat Codex gagal.")
                )
            }
        }
    }

    fun startAntigravityBrowserLogin(onOpenUrl: (String) -> Unit) {
        cancelOAuthLogin()
        oauthJob = scope.launch {
            var server: LoopbackOAuthServer? = null
            try {
                mutableOAuthLogin.value = OAuthLoginState.Working(Protocol.Antigravity, "Menyiapkan login Google...")
                server = withContext(Dispatchers.IO) {
                    LoopbackOAuthServer(
                        port = 0,
                        callbackHost = "127.0.0.1",
                        callbackPath = AntigravityOAuthClient.CALLBACK_PATH
                    )
                }
                activeLoopback = server
                val pkce = PkceGenerator.generate()
                val authorizeUrl = antigravityOAuth.buildAuthorizeUrl(server.redirectUri, pkce.state)
                val manual = CompletableDeferred<String>()
                manualCallback = manual
                mutableOAuthLogin.value = OAuthLoginState.WaitingBrowser(
                    protocol = Protocol.Antigravity,
                    authorizeUrl = authorizeUrl,
                    status = "Selesaikan login Google di browser, lalu kembali ke BimaLaunch."
                )
                withContext(Dispatchers.Main.immediate) { onOpenUrl(authorizeUrl) }

                val redirectTarget = awaitLoopbackOrManual(server, manual)
                server.close()
                activeLoopback = null

                val params = LoopbackOAuthServer.parseQueryParams(redirectTarget)
                params["error"]?.takeIf { it.isNotBlank() }?.let { err ->
                    val desc = params["error_description"]?.takeIf { it.isNotBlank() } ?: err
                    error("Login Google ditolak: $desc")
                }
                if (params["state"] != pkce.state) {
                    error("State callback Google tidak cocok. Silakan coba login lagi.")
                }
                val code = params["code"]?.takeIf { it.isNotBlank() }
                    ?: error("Kode otorisasi Google tidak ditemukan pada callback.")

                val bundle = antigravityOAuth.exchangeAndBootstrap(code, server.redirectUri) { status ->
                    mutableOAuthLogin.value = OAuthLoginState.Working(Protocol.Antigravity, status)
                }
                mutableOAuthLogin.value = OAuthLoginState.Connected(Protocol.Antigravity, bundle)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                mutableOAuthLogin.value = OAuthLoginState.Failed(
                    protocol = Protocol.Antigravity,
                    message = presentable(error, "Login Google Antigravity gagal.")
                )
            } finally {
                server?.close()
                if (activeLoopback === server) activeLoopback = null
                manualCallback = null
            }
        }
    }

    private suspend fun awaitLoopbackOrManual(
        server: LoopbackOAuthServer,
        manual: CompletableDeferred<String>
    ): String {
        val result = CompletableDeferred<String>()
        val loopbackJob = scope.launch(Dispatchers.IO) {
            try {
                result.complete(server.awaitCallback())
            } catch (error: Exception) {
                if (!result.isCompleted) result.completeExceptionally(error)
            }
        }
        val manualJob = scope.launch {
            try {
                result.complete(manual.await())
            } catch (_: CancellationException) {
                // Ignored when loopback completes first.
            }
        }
        return try {
            result.await()
        } finally {
            loopbackJob.cancel()
            manualJob.cancel()
        }
    }

    fun attachmentBytesOrNull(attachment: Attachment): ByteArray? =
        runCatching { storage.attachmentBytes(attachment) }.getOrNull()

    suspend fun saveProvider(provider: ProviderConfig, apiKey: String): ProviderConfig = withContext(Dispatchers.IO) {
        val validated = provider.copy(
            label = provider.label.trim().ifBlank { provider.protocol.label },
            baseUrl = ProviderApi.validatedBaseUrl(provider.baseUrl),
            models = provider.models.distinctBy { it.id }
        )
        require(apiKey.isNotBlank()) { "Masukkan API key." }
        storage.saveProvider(validated, apiKey)
        validated
    }

    suspend fun updateProvider(provider: ProviderConfig, newApiKey: String?): ProviderConfig = withContext(Dispatchers.IO) {
        val validated = provider.copy(
            label = provider.label.trim().ifBlank { provider.protocol.label },
            baseUrl = ProviderApi.validatedBaseUrl(provider.baseUrl),
            models = provider.models.distinctBy { it.id }
        )
        storage.updateProvider(validated, newApiKey)
        validated
    }

    suspend fun saveOAuthProvider(provider: ProviderConfig, bundle: OAuthTokenBundle): ProviderConfig =
        withContext(Dispatchers.IO) {
            val validated = provider.copy(
                label = provider.label.trim().ifBlank { provider.protocol.label },
                baseUrl = ProviderApi.validatedBaseUrl(provider.baseUrl.ifBlank { provider.protocol.defaultUrl }),
                models = provider.models.distinctBy { it.id },
                accountEmail = bundle.email ?: provider.accountEmail,
                accountId = bundle.accountId ?: provider.accountId,
                planType = bundle.planType ?: provider.planType,
                projectId = bundle.projectId ?: provider.projectId
            )
            storage.saveOAuthProvider(validated, bundle)
            validated
        }

    suspend fun updateOAuthProvider(provider: ProviderConfig, newBundle: OAuthTokenBundle?): ProviderConfig =
        withContext(Dispatchers.IO) {
            val validated = provider.copy(
                label = provider.label.trim().ifBlank { provider.protocol.label },
                baseUrl = ProviderApi.validatedBaseUrl(provider.baseUrl.ifBlank { provider.protocol.defaultUrl }),
                models = provider.models.distinctBy { it.id },
                accountEmail = newBundle?.email ?: provider.accountEmail,
                accountId = newBundle?.accountId ?: provider.accountId,
                planType = newBundle?.planType ?: provider.planType,
                projectId = newBundle?.projectId ?: provider.projectId
            )
            storage.updateOAuthProvider(validated, newBundle)
            validated
        }

    suspend fun saveNoAuthProvider(
        provider: ProviderConfig,
        optionalApiKey: String? = null,
        clearApiKey: Boolean = false
    ): ProviderConfig = withContext(Dispatchers.IO) {
        val validated = provider.copy(
            label = provider.label.trim().ifBlank { provider.protocol.label },
            baseUrl = ProviderApi.validatedBaseUrl(provider.baseUrl.ifBlank { provider.protocol.defaultUrl }),
            models = provider.models.distinctBy { it.id }
        )
        storage.saveNoAuthProvider(validated, optionalApiKey = optionalApiKey, clearApiKey = clearApiKey)
        validated
    }

    fun deleteProvider(providerId: String) {
        if (busy.value || loadingAttachment.value) return
        scope.launch(Dispatchers.IO) {
            storage.deleteProvider(providerId)
        }
    }

    suspend fun discoverModels(
        protocol: Protocol,
        baseUrl: String,
        apiKey: String?,
        existingProviderId: String? = null,
        pendingOAuth: OAuthTokenBundle? = null
    ): List<DiscoveredModel> {
        val resolvedBase = baseUrl.trim().ifBlank { protocol.defaultUrl }
        val context = when (protocol.authType) {
            ProviderAuthType.None -> {
                val optionalKey = apiKey?.trim()?.takeIf { it.isNotEmpty() }
                    ?: existingProviderId?.let { id -> withContext(Dispatchers.IO) { storage.apiKeyOrNull(id) } }
                ProviderRequestContext(apiKey = optionalKey)
            }
            ProviderAuthType.ApiKey -> {
                val credential = apiKey?.trim()?.takeIf { it.isNotEmpty() }
                    ?: existingProviderId?.let { id -> withContext(Dispatchers.IO) { storage.apiKey(id) } }
                    ?: error("Masukkan API key terlebih dahulu.")
                ProviderRequestContext(apiKey = credential)
            }
            ProviderAuthType.OAuth -> {
                val bundle = pendingOAuth
                    ?: existingProviderId?.let { id ->
                        val provider = state.value.providers.find { it.id == id }
                        if (provider != null) tokenManager.ensureValidTokens(provider) else null
                    }
                ProviderRequestContext(oauth = bundle)
            }
        }
        return api.discoverModels(protocol, resolvedBase, context)
    }

    fun ensureActiveConversation() {
        if (busy.value || loadingAttachment.value) return
        val current = state.value
        val existing = current.conversations.find { it.id == current.selectedId }
        if (existing != null) return
        val latest = current.conversations.firstOrNull()
        if (latest != null) {
            storage.update { it.copy(selectedId = latest.id) }
            return
        }
        val defaultModel = current.resolve(null) ?: return
        val thread = Conversation(
            providerId = defaultModel.provider.id,
            modelId = defaultModel.model.id,
            effort = defaultModel.effort
        )
        storage.update { it.copy(conversations = listOf(thread), selectedId = thread.id) }
    }

    fun newConversation() {
        if (busy.value || loadingAttachment.value) return
        val current = state.value
        val active = current.resolve(selected()) ?: current.resolve(null) ?: return
        resetDraft()
        val thread = Conversation(
            providerId = active.provider.id,
            modelId = active.model.id,
            effort = active.effort
        )
        storage.update { it.copy(conversations = listOf(thread) + it.conversations, selectedId = thread.id) }
    }

    fun openConversation(id: String) {
        if (busy.value || loadingAttachment.value || state.value.selectedId == id) return
        resetDraft()
        storage.update { it.copy(selectedId = id) }
    }

    fun selectModel(providerId: String, modelId: String, effort: String? = null) {
        if (busy.value) return
        val resolved = state.value.resolve(providerId, modelId, effort) ?: return
        val thread = selected()
        if (thread == null) {
            val next = Conversation(
                providerId = resolved.provider.id,
                modelId = resolved.model.id,
                effort = resolved.effort
            )
            storage.update { it.copy(conversations = listOf(next) + it.conversations, selectedId = next.id) }
        } else {
            updateThread(thread.id) {
                it.copy(
                    providerId = resolved.provider.id,
                    modelId = resolved.model.id,
                    effort = resolved.effort
                )
            }
        }
        showError(null)
    }

    fun selectEffort(effort: String) {
        if (busy.value) return
        val thread = selected() ?: return
        val resolved = state.value.resolve(thread) ?: return
        if (effort !in resolved.model.efforts) return
        updateThread(thread.id) { it.copy(effort = effort) }
    }

    fun importAttachments(uris: List<Uri>): Job = scope.launch {
        if (busy.value || loadingAttachment.value) return@launch
        ensureActiveConversation()
        val resolved = state.value.resolve(selected())
        if (resolved == null) {
            showError("Tambahkan penyedia dan model di Pengaturan terlebih dahulu.")
            return@launch
        }
        mutableLoadingAttachment.value = true
        showError(null)
        try {
            for (uri in uris) {
                val remaining = ChatStorage.ATTACHMENT_LIMIT - attachments.value.sumOf { it.size }
                val file = storage.import(context.contentResolver, uri, remaining)
                if (supports(resolved.model, file)) {
                    mutableAttachments.value += file
                } else {
                    storage.deleteAttachment(file)
                    showError("Model ${resolved.model.id} tidak mendukung lampiran gambar.")
                }
            }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            showError(presentable(error, "Tidak bisa menambahkan lampiran."))
        } finally {
            mutableLoadingAttachment.value = false
        }
    }

    fun removeAttachment(attachment: Attachment) {
        if (busy.value) return
        mutableAttachments.value -= attachment
        storage.deleteAttachment(attachment)
    }

    fun send() {
        ensureActiveConversation()
        val thread = selected()
        val resolved = state.value.resolve(thread)
        if (thread == null || resolved == null) {
            showError("Belum ada model aktif. Tambahkan penyedia dan model di Pengaturan.")
            return
        }
        val text = draft.value.trim()
        val files = attachments.value
        val editId = editingMessageId.value
        val editIndex = editId?.let { id -> thread.messages.indexOfFirst { it.id == id && it.role == Role.User } }
            ?.takeIf { it >= 0 }
        val baseMessages = if (editIndex != null) thread.messages.take(editIndex) else thread.messages
        val preservedFiles = if (editIndex != null) thread.messages[editIndex].attachments else emptyList()
        val effectiveFiles = preservedFiles + files
        if (busy.value || loadingAttachment.value || (text.isBlank() && effectiveFiles.isEmpty())) return
        if (!baseMessages.all { item -> item.attachments.all { supports(resolved.model, it) } } ||
            !effectiveFiles.all { supports(resolved.model, it) }
        ) {
            showError("Model ini tidak mendukung lampiran gambar pada percakapan ini. Pilih model yang mendukung gambar atau mulai chat baru.")
            return
        }
        if (effectiveFiles.sumOf { it.size } > ChatStorage.ATTACHMENT_LIMIT) {
            showError("Total lampiran dalam satu pesan melebihi 10 MB.")
            return
        }
        val storedWithNew = storedAttachmentBytes(baseMessages) + effectiveFiles.sumOf { it.size.toLong() }
        if (storedWithNew > STORED_ATTACHMENT_LIMIT) {
            showError("Total arsip lampiran percakapan melebihi 96 MB. Mulai chat baru untuk menambahkan gambar.")
            return
        }
        val message = Message(Role.User, text, attachments = effectiveFiles)
        updateThread(thread.id) {
            it.copy(
                providerId = resolved.provider.id,
                modelId = resolved.model.id,
                effort = resolved.effort,
                title = if (baseMessages.isEmpty()) text.take(48).ifBlank { effectiveFiles.first().name } else it.title,
                messages = baseMessages + message
            )
        }
        mutableEditingMessageId.value = null
        mutableDraft.value = ""
        mutableAttachments.value = emptyList()
        start(thread.id)
    }

    fun retry(errorMessageId: String? = null) {
        if (busy.value) return
        val thread = selected() ?: return
        val last = thread.messages.lastOrNull() ?: return
        if (last.role == Role.Assistant && !last.isError) return

        val preservedSegments: List<MessageSegment>
        val remainingMessages: List<Message>
        if (last.role == Role.Assistant && last.isError && (errorMessageId == null || last.id == errorMessageId)) {
            preservedSegments = last.segments.filterNot { it is MessageSegment.Error }
            remainingMessages = thread.messages.dropLast(1)
            updateThread(thread.id) { it.copy(messages = remainingMessages) }
        } else {
            if (errorMessageId != null) return
            preservedSegments = emptyList()
            remainingMessages = thread.messages
        }

        val synth = syntheticTurns(thread.copy(messages = remainingMessages))
        val hasUserTurn = remainingMessages.any { it.role == Role.User && it.id !in synth }
        if (!hasUserTurn) return
        start(thread.id, initialSegments = preservedSegments)
    }

    fun regenerate(assistantMessageId: String) {
        if (busy.value) return
        val thread = selected() ?: return
        val index = thread.messages.indexOfFirst { it.id == assistantMessageId }
        if (index <= 0) return
        val kept = thread.messages.take(index)
        val synth = syntheticTurns(thread)
        val hasUserTurn = kept.any { it.role == Role.User && it.id !in synth }
        if (!hasUserTurn) return
        updateThread(thread.id) { it.copy(messages = kept) }
        start(thread.id)
    }

    fun stop() {
        val stopNow = activeStopAction
        activeStopAction = null
        val runningJob = sending
        sending = null
        runningJob?.cancel()
        if (stopNow != null) {
            stopNow()
        } else if (mutableBusy.value) {
            mutableStreamingSegments.value = emptyList()
            mutableBusy.value = false
        }
    }

    private fun start(
        threadId: String,
        initialSegments: List<MessageSegment> = emptyList()
    ) {
        val runId = ++runSequence
        activeRunId = runId
        mutableBusy.value = true
        showError(null)
        val accumulatedSegments = initialSegments.toMutableList()
        mutableStreamingSegments.value = accumulatedSegments.toList()

        var finalized = false
        var activeThinking = StringBuilder()
        var activeProse = StringBuilder()
        var activeThinkingStartedAt: Long? = null
        var activeThinkingMillis = 0L
        var activeRunningToolIndex: Int? = null

        fun flushPartialStepIntoSegments() {
            activeRunningToolIndex?.let { idx ->
                val seg = accumulatedSegments.getOrNull(idx) as? MessageSegment.Tool
                if (seg != null && seg.running) {
                    accumulatedSegments[idx] = seg.copy(running = false, ok = false)
                }
                activeRunningToolIndex = null
            }
            if (activeThinking.isNotEmpty()) {
                val elapsed = if (activeThinkingMillis > 0L) {
                    activeThinkingMillis
                } else {
                    activeThinkingStartedAt?.let { System.currentTimeMillis() - it } ?: 0L
                }
                accumulatedSegments.add(MessageSegment.Thinking(activeThinking.toString(), elapsed, done = true))
                activeThinking = StringBuilder()
                activeThinkingStartedAt = null
                activeThinkingMillis = 0L
            }
            if (activeProse.isNotEmpty()) {
                accumulatedSegments.add(MessageSegment.Prose(activeProse.toString()))
                activeProse = StringBuilder()
            }
        }

        fun persistErrorBubble(message: String, retryable: Boolean = true) {
            if (finalized) return
            finalized = true
            flushPartialStepIntoSegments()
            accumulatedSegments.add(MessageSegment.Error(message = message, retryable = retryable))
            val errorBubble = Message(
                role = Role.Assistant,
                text = "",
                segments = accumulatedSegments.toList(),
                isError = true
            )
            updateThread(threadId) { it.copy(messages = it.messages + errorBubble) }
        }

        fun releaseUiState() {
            if (activeRunId != runId) return
            activeStopAction = null
            sending = null
            mutableStreamingSegments.value = emptyList()
            mutableBusy.value = false
        }

        // Allow stop() to finalize this turn and unlock the UI immediately without waiting for IO teardown.
        activeStopAction = {
            persistErrorBubble("Respons dihentikan.", retryable = true)
            releaseUiState()
        }

        val job = scope.launch {
            var toolRounds = 0

            fun checkStillActive() {
                ensureActive()
                if (finalized || activeRunId != runId) {
                    throw CancellationException("Run $runId was stopped.")
                }
            }

            try {
                val thread = conversation(threadId)
                val resolved = state.value.resolve(thread)
                    ?: error("Penyedia atau model tidak ditemukan. Periksa Pengaturan.")
                val definitions = buildList {
                    if (resolved.model.supportsTools) {
                        addAll(
                            WebViewTools.definitionsFor(
                                includeCaptureWebView = resolved.model.supportsImages,
                                includeViewChatImages = resolved.model.supportsImages
                            )
                        )
                    }
                    if (resolved.model.supportsWebSearch) addAll(WebSearchTools.definitions)
                }

                while (true) {
                    checkStillActive()
                    if (toolRounds >= MAX_TOOL_ROUNDS) {
                        persistErrorBubble("Batas langkah tool tercapai. Lanjutkan lewat pesan baru.", retryable = false)
                        return@launch
                    }

                    activeThinking = StringBuilder()
                    activeProse = StringBuilder()
                    activeThinkingStartedAt = null
                    activeThinkingMillis = 0L
                    var final: Message? = null

                    fun publishLive(thinkingDone: Boolean) {
                        if (finalized || activeRunId != runId) return
                        val live = mutableListOf<MessageSegment>()
                        live.addAll(accumulatedSegments)
                        if (activeThinking.isNotEmpty()) {
                            val elapsed = if (thinkingDone) {
                                activeThinkingMillis
                            } else {
                                activeThinkingStartedAt?.let { System.currentTimeMillis() - it } ?: 0L
                            }
                            live.add(MessageSegment.Thinking(activeThinking.toString(), elapsed, done = thinkingDone))
                        }
                        if (activeProse.isNotEmpty()) {
                            live.add(MessageSegment.Prose(activeProse.toString()))
                        }
                        mutableStreamingSegments.value = live
                    }

                    suspend fun collectStream(forceRefresh: Boolean) {
                        val requestContext = tokenManager.resolveRequestContext(
                            provider = resolved.provider,
                            conversationId = threadId,
                            forceRefresh = forceRefresh
                        )
                        checkStillActive()
                        val wireMessages = compactChatImages(
                            messages = conversation(threadId).messages,
                            maxInlineImages = MAX_INLINE_CHAT_IMAGES
                        )
                        api.stream(resolved, requestContext, wireMessages, definitions).collect { update ->
                            if (finalized || activeRunId != runId) return@collect
                            when (update) {
                                is StreamUpdate.Thinking -> {
                                    if (activeThinkingStartedAt == null) activeThinkingStartedAt = System.currentTimeMillis()
                                    activeThinking.append(update.value)
                                    publishLive(thinkingDone = false)
                                }

                                is StreamUpdate.Text -> {
                                    val started = activeThinkingStartedAt
                                    if (started != null && activeThinkingMillis == 0L) {
                                        activeThinkingMillis = (System.currentTimeMillis() - started).coerceAtLeast(0L)
                                    }
                                    activeProse.append(update.value)
                                    publishLive(thinkingDone = true)
                                }

                                is StreamUpdate.Done -> {
                                    val started = activeThinkingStartedAt
                                    if (started != null && activeThinkingMillis == 0L) {
                                        activeThinkingMillis = (System.currentTimeMillis() - started).coerceAtLeast(0L)
                                    }
                                    final = update.message
                                }
                            }
                        }
                    }

                    try {
                        collectStream(forceRefresh = false)
                    } catch (httpError: ProviderHttpException) {
                        if (httpError.statusCode == 401 &&
                            resolved.provider.protocol.authType == ProviderAuthType.OAuth &&
                            activeProse.isEmpty() && activeThinking.isEmpty()
                        ) {
                            checkStillActive()
                            collectStream(forceRefresh = true)
                        } else {
                            throw httpError
                        }
                    }

                    checkStillActive()
                    val response = checkNotNull(final) { "Streaming terputus sebelum respons selesai." }
                    val stepSegments = buildList {
                        val thinkingText = response.thinking.ifBlank { activeThinking.toString() }
                        if (thinkingText.isNotBlank()) {
                            add(MessageSegment.Thinking(thinkingText, activeThinkingMillis, done = true))
                        }
                        if (response.text.isNotBlank()) {
                            add(MessageSegment.Prose(response.text))
                        }
                    }
                    activeThinking = StringBuilder()
                    activeProse = StringBuilder()
                    activeThinkingStartedAt = null
                    activeThinkingMillis = 0L
                    accumulatedSegments.addAll(stepSegments)

                    if (response.calls.isEmpty()) {
                        checkStillActive()
                        finalized = true
                        val completed = response.copy(segments = accumulatedSegments.toList())
                        updateThread(threadId) { it.copy(messages = it.messages + completed) }
                        return@launch
                    }

                    toolRounds++
                    val replies = mutableListOf<Message>()
                    val generatedAttachments = mutableListOf<Attachment>()
                    val recalledAttachments = mutableListOf<Attachment>()
                    var saved = false
                    try {
                        for (call in response.calls.take(MAX_CALLS_PER_RESPONSE)) {
                            checkStillActive()
                            if (call.name == WebViewTools.CAPTURE_WEBVIEW) {
                                pruneStoredToolAttachmentsIfNeeded(threadId)
                            }

                            val runningIndex = accumulatedSegments.size
                            activeRunningToolIndex = runningIndex
                            accumulatedSegments.add(
                                MessageSegment.Tool(
                                    name = call.name,
                                    argument = previewArgumentOf(call),
                                    running = true,
                                    ok = true
                                )
                            )
                            mutableStreamingSegments.value = accumulatedSegments.toList()

                            val usage = storedAttachmentBytes(conversation(threadId).messages)
                            val remainingBytes = (STORED_ATTACHMENT_LIMIT - usage - generatedAttachments.sumOf { it.size.toLong() })
                                .coerceIn(0L, ChatStorage.ATTACHMENT_LIMIT.toLong())
                                .toInt()
                            val outcome = executeToolCall(
                                call = call,
                                resolved = resolved,
                                threadId = threadId,
                                remainingAttachmentBytes = remainingBytes
                            )
                            checkStillActive()
                            activeRunningToolIndex = null
                            accumulatedSegments[runningIndex] = MessageSegment.Tool(
                                name = call.name,
                                argument = outcome.displayArgument.ifBlank { previewArgumentOf(call) },
                                running = false,
                                ok = outcome.ok
                            )
                            mutableStreamingSegments.value = accumulatedSegments.toList()

                            replies.add(Message(Role.Tool, outcome.text, resultFor = call))
                            outcome.attachment?.let(generatedAttachments::add)
                            for (recalled in outcome.recalledAttachments) {
                                if (recalledAttachments.none { it.id == recalled.id }) {
                                    recalledAttachments.add(recalled)
                                }
                            }
                        }
                        for (call in response.calls.drop(MAX_CALLS_PER_RESPONSE)) {
                            replies.add(Message(Role.Tool, "Terlalu banyak operasi tool dalam satu respons.", resultFor = call))
                        }
                        val content = buildList {
                            if (generatedAttachments.isNotEmpty()) {
                                add(Message(Role.User, TOOL_CONTEXT, attachments = generatedAttachments))
                            }
                            if (recalledAttachments.isNotEmpty()) {
                                val caption = buildString {
                                    appendLine(RECALLED_IMAGES_CONTEXT)
                                    recalledAttachments.forEachIndexed { idx, att ->
                                        appendLine("${idx + 1}. ${imageFingerprintOf(att)} (${att.name}, ${formatBytesShort(att.size)})")
                                    }
                                }.trimEnd()
                                add(Message(Role.User, caption, attachments = recalledAttachments))
                            }
                        }
                        checkStillActive()
                        // Persist intermediate assistant turn without duplicating cumulative segments;
                        // final assistant or error bubble carries the unified display segments for the turn.
                        updateThread(threadId) { it.copy(messages = it.messages + response + replies + content) }
                        saved = true
                    } finally {
                        // Only delete newly generated files on rollback; never delete archived originals recalled via view_chat_images.
                        if (!saved) generatedAttachments.forEach(storage::deleteAttachment)
                    }
                }
            } catch (error: CancellationException) {
                persistErrorBubble("Respons dihentikan.", retryable = true)
                throw error
            } catch (error: Exception) {
                persistErrorBubble(presentable(error, "Respons tidak dapat diselesaikan."), retryable = true)
            } finally {
                releaseUiState()
            }
        }
        if (activeRunId == runId && job.isActive) {
            sending = job
        }
    }

    private fun storedAttachmentBytes(messages: List<Message>): Long =
        messages.asSequence()
            .flatMap { it.attachments.asSequence() }
            .distinctBy { it.id }
            .sumOf { it.size.toLong() }

    private fun pruneStoredToolAttachmentsIfNeeded(threadId: String) {
        val thread = conversation(threadId)
        val usage = storedAttachmentBytes(thread.messages)
        val threshold = STORED_ATTACHMENT_LIMIT - SCREENSHOT_HEADROOM_BYTES
        if (usage <= threshold) return

        var freed = 0L
        val targetToFree = usage - threshold
        val updatedMessages = thread.messages.map { msg ->
            if (freed < targetToFree &&
                msg.role == Role.User &&
                msg.text == TOOL_CONTEXT &&
                msg.attachments.isNotEmpty()
            ) {
                msg.attachments.forEach { att ->
                    freed += att.size.toLong()
                    storage.deleteAttachment(att)
                }
                msg.copy(text = PRUNED_TOOL_IMAGE_NOTE, attachments = emptyList())
            } else {
                msg
            }
        }
        if (freed > 0L) {
            updateThread(threadId) { it.copy(messages = updatedMessages) }
        }
    }

    private data class StoredChatImage(
        val index: Int,
        val fingerprint: String,
        val attachment: Attachment,
        val source: String,
        val contextPreview: String,
        val existsOnDisk: Boolean
    )

    private fun buildChatImageCatalog(messages: List<Message>): List<StoredChatImage> {
        val seenIds = mutableSetOf<String>()
        val catalog = mutableListOf<StoredChatImage>()
        for (msg in messages) {
            if (msg.role == Role.User && msg.text.startsWith(RECALLED_IMAGES_CONTEXT)) continue
            val source = if (msg.role == Role.User && msg.text == TOOL_CONTEXT) "tool" else "user"
            val preview = if (source == "tool") {
                "Tangkapan layar WebView"
            } else {
                msg.text.replace(Regex("\\s+"), " ").trim().take(60).ifBlank { "(tanpa teks)" }
            }
            for (att in msg.attachments) {
                if (!att.mime.startsWith("image/")) continue
                if (!seenIds.add(att.id)) continue
                catalog += StoredChatImage(
                    index = catalog.size + 1,
                    fingerprint = imageFingerprintOf(att),
                    attachment = att,
                    source = source,
                    contextPreview = preview,
                    existsOnDisk = storage.attachmentExists(att)
                )
            }
        }
        return catalog
    }

    private fun formatChatImageCatalog(catalog: List<StoredChatImage>): String = buildString {
        appendLine("Daftar gambar tersimpan di percakapan ini (${catalog.size} gambar):")
        for (entry in catalog) {
            val status = if (entry.existsOnDisk) "" else " [file tidak tersedia]"
            appendLine(
                "${entry.index}. ${entry.fingerprint} | nama=\"${entry.attachment.name}\" | sumber=${entry.source} | ukuran=${formatBytesShort(entry.attachment.size)} | konteks=\"${entry.contextPreview}\"$status"
            )
        }
        append("Panggil view_chat_images(fingerprints=[\"img_...\", ...]) dengan sidik jari gambar mana saja yang ingin Anda lihat secara penuh.")
    }.trimEnd()

    private fun runViewChatImages(
        args: JsonObject,
        threadId: String,
        resolved: ResolvedModel
    ): ToolOutcome {
        val thread = conversation(threadId)
        val catalog = buildChatImageCatalog(thread.messages)
        if (catalog.isEmpty()) {
            return ToolOutcome(
                text = "Belum ada gambar tersimpan di percakapan ini.",
                displayArgument = "0 gambar",
                ok = true
            )
        }
        val listOnly = (args["list_only"] as? JsonPrimitive)?.booleanOrNull ?: false
        val requested = (args["fingerprints"] as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { s -> s.isNotEmpty() } }
            ?.distinct()
            .orEmpty()

        if (listOnly || requested.isEmpty()) {
            return ToolOutcome(
                text = formatChatImageCatalog(catalog),
                displayArgument = "Daftar ${catalog.size} gambar",
                ok = true
            )
        }
        if (!resolved.model.supportsImages) {
            return ToolOutcome(
                text = "Model ini tidak mendukung gambar sehingga gambar riwayat tidak dapat dibuka.",
                displayArgument = "${requested.size} gambar",
                ok = false
            )
        }

        val loaded = mutableListOf<StoredChatImage>()
        val notFound = mutableListOf<String>()
        val missingOnDisk = mutableListOf<String>()
        val skippedForSize = mutableListOf<String>()
        var accumulatedBytes = 0L

        for (req in requested) {
            val entry = catalog.firstOrNull {
                it.fingerprint.equals(req, ignoreCase = true) || it.attachment.id.equals(req, ignoreCase = true)
            }
            if (entry == null) {
                notFound += req
                continue
            }
            if (!entry.existsOnDisk) {
                missingOnDisk += entry.fingerprint
                continue
            }
            if (loaded.any { it.attachment.id == entry.attachment.id }) continue
            if (accumulatedBytes + entry.attachment.size > MAX_RECALLED_IMAGES_BYTES && loaded.isNotEmpty()) {
                skippedForSize += entry.fingerprint
                continue
            }
            loaded += entry
            accumulatedBytes += entry.attachment.size.toLong()
        }

        if (loaded.isEmpty()) {
            val detail = buildString {
                if (notFound.isNotEmpty()) {
                    appendLine("Sidik jari tidak ditemukan: ${notFound.joinToString(", ")}.")
                }
                if (missingOnDisk.isNotEmpty()) {
                    appendLine("File gambar sudah tidak ada di penyimpanan: ${missingOnDisk.joinToString(", ")}.")
                }
                appendLine()
                append(formatChatImageCatalog(catalog))
            }.trimEnd()
            return ToolOutcome(
                text = detail,
                displayArgument = requested.take(2).joinToString(", "),
                ok = false
            )
        }

        val summary = buildString {
            appendLine("Berhasil membuka ${loaded.size} gambar riwayat untuk dilihat secara penuh:")
            loaded.forEachIndexed { idx, entry ->
                appendLine(
                    "${idx + 1}. ${entry.fingerprint} | nama=\"${entry.attachment.name}\" | sumber=${entry.source} | ukuran=${formatBytesShort(entry.attachment.size)}"
                )
            }
            if (notFound.isNotEmpty()) {
                appendLine("Sidik jari tidak ditemukan: ${notFound.joinToString(", ")}.")
            }
            if (missingOnDisk.isNotEmpty()) {
                appendLine("Gambar tidak tersedia di disk: ${missingOnDisk.joinToString(", ")}.")
            }
            if (skippedForSize.isNotEmpty()) {
                appendLine("Ditunda karena batas ukuran muatan 18 MB per permintaan (panggil lagi jika masih perlu): ${skippedForSize.joinToString(", ")}.")
            }
        }.trimEnd()

        val previewFps = loaded.take(2).joinToString(", ") { it.fingerprint }
        val previewSuffix = if (loaded.size > 2) ", +${loaded.size - 2}" else ""
        return ToolOutcome(
            text = summary,
            recalledAttachments = loaded.map { it.attachment },
            displayArgument = "${loaded.size} gambar ($previewFps$previewSuffix)",
            ok = true
        )
    }

    private suspend fun executeToolCall(
        call: ToolCall,
        resolved: ResolvedModel,
        threadId: String,
        remainingAttachmentBytes: Int
    ): ToolOutcome {
        return try {
            when {
                call.name in WebSearchTools.names -> {
                    if (!resolved.model.supportsWebSearch) {
                        ToolOutcome("Web search tidak diaktifkan untuk model ini.", ok = false)
                    } else {
                        webSearchTools.run(call)
                    }
                }

                call.name == WebViewTools.VIEW_CHAT_IMAGES -> {
                    if (!resolved.model.supportsTools) {
                        ToolOutcome("Function tools tidak diaktifkan untuk model ini.", ok = false)
                    } else {
                        runViewChatImages(call.arguments, threadId, resolved)
                    }
                }

                call.name == WebViewTools.CAPTURE_WEBVIEW -> {
                    if (!resolved.model.supportsTools) {
                        ToolOutcome("Function tools tidak diaktifkan untuk model ini.", ok = false)
                    } else {
                        webViewTools.runCaptureWebView(
                            call = call,
                            model = resolved.model,
                            remainingAttachmentBytes = remainingAttachmentBytes,
                            host = webViewHost
                        )
                    }
                }

                call.name in OpenCodeFingerprint.PLACEHOLDER_TOOL_NAMES -> {
                    ToolOutcome(
                        "Tool ${call.name} tidak tersedia di perangkat ini. Gunakan tool lain yang tersedia (capture_webview, web_search, read_web_page, view_chat_images).",
                        displayArgument = call.name,
                        ok = false
                    )
                }

                else -> ToolOutcome("Tool tidak tersedia: ${call.name}", ok = false)
            }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            ToolOutcome(presentable(error, "Operasi tool gagal."), displayArgument = previewArgumentOf(call), ok = false)
        }
    }

    private fun previewArgumentOf(call: ToolCall): String {
        val args = call.arguments
        return when (call.name) {
            WebViewTools.VIEW_CHAT_IMAGES -> {
                val comment = args.string("comment")?.replace(Regex("\\s+"), " ")?.trim()?.takeIf { it.isNotEmpty() }
                if (comment != null) return comment.take(36)
                val fps = (args["fingerprints"] as? JsonArray)?.size ?: 0
                if (fps > 0) "$fps gambar" else "Daftar gambar"
            }
            WebViewTools.CAPTURE_WEBVIEW -> {
                args.string("reason")?.replace(Regex("\\s+"), " ")?.trim()?.takeIf { it.isNotEmpty() }?.take(36)
                    ?: "Halaman WebView"
            }
            else -> args.string("query") ?: args.string("url") ?: ""
        }
    }

    private fun resetDraft() {
        mutableEditingMessageId.value = null
        mutableDraft.value = ""
        mutableAttachments.value.forEach(storage::deleteAttachment)
        mutableAttachments.value = emptyList()
        showError(null)
    }

    private fun selected(): Conversation? = state.value.conversations.find { it.id == state.value.selectedId }
    private fun conversation(id: String): Conversation = state.value.conversations.first { it.id == id }

    private fun updateThread(id: String, transform: (Conversation) -> Conversation) {
        storage.update { value ->
            value.copy(conversations = value.conversations.map { if (it.id == id) transform(it) else it })
        }
    }

    private fun supports(model: ModelConfig, file: Attachment): Boolean = when {
        file.mime.startsWith("image/") -> model.supportsImages
        else -> ChatStorage.isText(file.mime)
    }

    private fun syntheticTurns(thread: Conversation): Set<String> = thread.messages
        .filter(::isSyntheticUserMessage)
        .mapTo(mutableSetOf()) { it.id }

    private fun presentable(error: Exception, fallback: String): String =
        error.message?.takeUnless { it.isBlank() || it.length > 260 || it.contains("content://") } ?: fallback

    companion object {
        internal const val TOOL_CONTEXT = "Lampiran otomatis dari hasil tool"
        internal const val PRUNED_TOOL_IMAGE_NOTE = "Tangkapan layar tool sebelumnya diringkas."
        internal const val RECALLED_IMAGES_CONTEXT = "Lampiran gambar riwayat dari sidik jari"
        private const val STORED_ATTACHMENT_LIMIT = 96L * 1024L * 1024L
        private const val SCREENSHOT_HEADROOM_BYTES = 2L * 1024L * 1024L
        private const val MAX_RECALLED_IMAGES_BYTES = 18L * 1024L * 1024L
        private const val MAX_TOOL_ROUNDS = 24
        private const val MAX_CALLS_PER_RESPONSE = 20
        private const val MAX_INLINE_CHAT_IMAGES = 2

        internal fun isSyntheticUserMessage(message: Message): Boolean =
            message.role == Role.User && (
                message.text == TOOL_CONTEXT ||
                    message.text == PRUNED_TOOL_IMAGE_NOTE ||
                    message.text.startsWith(RECALLED_IMAGES_CONTEXT)
                )
    }
}

/**
 * Generates a short deterministic fingerprint (e.g. img_a1b2c3d4e5) for any stored image
 * attachment so older images can be referenced compactly and reopened via view_chat_images.
 */
internal fun imageFingerprintOf(attachment: Attachment): String {
    val digest = MessageDigest.getInstance("SHA-256")
        .digest("${attachment.id}:${attachment.name}:${attachment.size}".encodeToByteArray())
    val hex = digest.take(5).joinToString("") { byte -> "%02x".format(Locale.US, byte) }
    return "img_$hex"
}

private fun formatBytesShort(bytes: Int): String = when {
    bytes >= 1024 * 1024 -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024 -> "${(bytes + 512) / 1024} KB"
    else -> "$bytes B"
}

/**
 * Replaces older image attachments (from both user messages and tool captures) with compact
 * text fingerprints when building outbound LLM payloads, while keeping the most recent images,
 * any images in the current pending user turn, and all images freshly recalled via view_chat_images
 * inline. Stored Conversation messages and image files on disk remain completely untouched.
 */
internal fun compactChatImages(
    messages: List<Message>,
    maxInlineImages: Int = 2
): List<Message> {
    val originalOccurrences = mutableListOf<Pair<Int, Int>>()
    for (msgIdx in messages.indices) {
        val msg = messages[msgIdx]
        if (msg.role == Role.User && msg.text.startsWith(ChatController.RECALLED_IMAGES_CONTEXT)) continue
        msg.attachments.forEachIndexed { attIdx, att ->
            if (att.mime.startsWith("image/")) {
                originalOccurrences += msgIdx to attIdx
            }
        }
    }

    val keepInline = mutableSetOf<Pair<Int, Int>>()
    if (maxInlineImages > 0) {
        keepInline.addAll(originalOccurrences.takeLast(maxInlineImages))
    }

    // Preserve all images attached to the latest real user message if it has not yet received
    // a non-error assistant reply, so multi-photo prompts are sent completely on their initial turn.
    val latestRealUserIdx = messages.indexOfLast {
        it.role == Role.User && !ChatController.isSyntheticUserMessage(it)
    }
    if (latestRealUserIdx >= 0) {
        val answered = messages.drop(latestRealUserIdx + 1).any { it.role == Role.Assistant && !it.isError }
        if (!answered) {
            messages[latestRealUserIdx].attachments.forEachIndexed { attIdx, att ->
                if (att.mime.startsWith("image/")) {
                    keepInline += latestRealUserIdx to attIdx
                }
            }
        }
    }

    return messages.mapIndexed { msgIdx, msg ->
        if (msg.role == Role.User && msg.text.startsWith(ChatController.RECALLED_IMAGES_CONTEXT)) {
            val alreadyProcessed = messages.drop(msgIdx + 1).any { it.role == Role.Assistant && !it.isError }
            if (!alreadyProcessed) {
                msg
            } else {
                val fps = msg.attachments
                    .filter { it.mime.startsWith("image/") }
                    .map(::imageFingerprintOf)
                val note = if (fps.isNotEmpty()) {
                    "[Gambar riwayat yang sebelumnya dibuka: ${fps.joinToString(", ")}]"
                } else {
                    "[Gambar riwayat yang sebelumnya dibuka diringkas]"
                }
                msg.copy(
                    text = note,
                    attachments = msg.attachments.filterNot { it.mime.startsWith("image/") }
                )
            }
        } else {
            val archived = mutableListOf<Attachment>()
            val kept = mutableListOf<Attachment>()
            msg.attachments.forEachIndexed { attIdx, att ->
                if (att.mime.startsWith("image/") && (msgIdx to attIdx) !in keepInline) {
                    archived += att
                } else {
                    kept += att
                }
            }
            if (archived.isEmpty()) {
                msg
            } else {
                val source = if (msg.role == Role.User && msg.text == ChatController.TOOL_CONTEXT) "tool" else "user"
                val header = if (source == "tool") {
                    "[Arsip gambar hasil tool (sidik jari) - panggil view_chat_images(fingerprints=[...]) untuk melihat kembali:]"
                } else {
                    "[Arsip gambar chat (sidik jari) - panggil view_chat_images(fingerprints=[...]) untuk melihat kembali:]"
                }
                val lines = archived.joinToString("\n") { att ->
                    "- ${imageFingerprintOf(att)} | nama=\"${att.name}\" | sumber=$source | ukuran=${formatBytesShort(att.size)}"
                }
                val nextText = when {
                    msg.role == Role.User && msg.text == ChatController.TOOL_CONTEXT && kept.isEmpty() ->
                        "$header\n$lines"
                    msg.text.isBlank() ->
                        "$header\n$lines"
                    else ->
                        "${msg.text}\n\n$header\n$lines"
                }
                msg.copy(text = nextText, attachments = kept)
            }
        }
    }
}
