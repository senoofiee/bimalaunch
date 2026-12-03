package com.ren42377.bimalaunch.ai.chat

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.ConnectionSpec
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSource
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal fun obj(vararg values: Pair<String, JsonElement>) = JsonObject(values.toMap())
internal fun str(value: String) = JsonPrimitive(value)
internal fun arr(values: List<JsonElement>) = JsonArray(values)
internal fun arr(vararg items: JsonElement) = JsonArray(items.toList())
internal fun JsonObject.string(key: String): String? = (get(key) as? JsonPrimitive)?.contentOrNull
internal fun JsonObject.child(key: String): JsonObject? = get(key) as? JsonObject
internal fun JsonObject.items(key: String): List<JsonObject> = (get(key) as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
internal fun JsonElement?.objectOrEmpty() = this as? JsonObject ?: obj()

sealed interface StreamUpdate {
    data class Thinking(val value: String) : StreamUpdate
    data class Text(val value: String) : StreamUpdate
    data class Done(val message: Message) : StreamUpdate
}

class ProviderHttpException(
    val statusCode: Int,
    val rawBody: String,
    message: String
) : IllegalStateException(message)

class ProviderApi(
    private val attachmentBytes: (Attachment) -> ByteArray,
    private val http: OkHttpClient = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .callTimeout(4, TimeUnit.MINUTES)
        .readTimeout(65, TimeUnit.SECONDS)
        .build()
) {
    private val opencodeHttp: OkHttpClient by lazy {
        http.newBuilder()
            .connectionSpecs(listOf(BuiltinProviders.opencodeConnectionSpec(), ConnectionSpec.MODERN_TLS))
            .build()
    }

    internal fun sharedHttpClient(): OkHttpClient = http

    fun stream(
        resolved: ResolvedModel,
        key: String,
        messages: List<Message>,
        tools: List<ToolDefinition>
    ): Flow<StreamUpdate> = stream(
        resolved = resolved,
        context = ProviderRequestContext(apiKey = key),
        messages = messages,
        tools = tools
    )

    fun stream(
        resolved: ResolvedModel,
        context: ProviderRequestContext,
        messages: List<Message>,
        tools: List<ToolDefinition>
    ): Flow<StreamUpdate> = channelFlow {
        val adapter = adapter(resolved.provider.protocol)
        val url = endpoint(resolved.provider.baseUrl, adapter.route(resolved, context), adapter.queryParams(resolved))
        val prepared = withContext(Dispatchers.IO) {
            adapter.prepareRequest(resolved, messages, tools, attachmentBytes, context)
        }
        var currentPayload = prepared.payload
        var retriedAntigravityPrompt = false
        var opencodeOverloadAttempt = 0

        while (true) {
            val isOpenCodeFree = resolved.provider.protocol == Protocol.OpenCode && context.apiKey.isNullOrBlank()
            val opencodeSession = if (resolved.provider.protocol == Protocol.OpenCode) {
                OpenCodeSessions.sessionFor(context.conversationId)
            } else {
                null
            }
            val req = buildRequest(resolved, context, url, opencodeSession)
                .header("Accept", "text/event-stream")
                .post(currentPayload.toString().toRequestBody("application/json".toMediaType()))
                .build()
            val client = if (isOpenCodeFree) opencodeHttp else http

            when (val outcome = executeStreamingCall(client, req, adapter, resolved, prepared.toolAliases) { update ->
                isActive && runCatching { trySendBlocking(update).isSuccess }.getOrDefault(false)
            }) {
                is StreamCallOutcome.Done -> {
                    send(StreamUpdate.Done(outcome.message))
                    return@channelFlow
                }

                is StreamCallOutcome.Cancelled -> return@channelFlow

                is StreamCallOutcome.HttpError -> {
                    if (resolved.provider.protocol == Protocol.Antigravity &&
                        !retriedAntigravityPrompt &&
                        isAntigravityBarePromptRejection(outcome.code, outcome.rawBody)
                    ) {
                        val moved = AntigravityAdapter.moveSystemInstructionToContents(currentPayload)
                        if (moved != null) {
                            retriedAntigravityPrompt = true
                            currentPayload = moved
                            continue
                        }
                    }
                    if (isOpenCodeFree) {
                        val overloaded = outcome.code == 429 && outcome.rawBody.contains("overloaded", ignoreCase = true)
                        if (overloaded && opencodeOverloadAttempt < 3) {
                            opencodeOverloadAttempt++
                            delay(800L * opencodeOverloadAttempt)
                            continue
                        }
                        if (outcome.code == 403 || (outcome.code == 429 && !overloaded)) {
                            opencodeSession?.let(OpenCodeSessions::forget)
                        }
                    }
                    throw buildHttpException(outcome.code, outcome.rawBody, resolved.provider.protocol, isOpenCodeFree)
                }
            }
        }
    }

    private sealed interface StreamCallOutcome {
        data class Done(val message: Message) : StreamCallOutcome
        data class HttpError(val code: Int, val rawBody: String) : StreamCallOutcome
        data object Cancelled : StreamCallOutcome
    }

    private fun cancelCallAsync(client: OkHttpClient, call: Call, response: Response? = null) {
        val cleanup = Runnable {
            runCatching { call.cancel() }
            runCatching { response?.close() }
        }
        try {
            client.dispatcher.executorService.execute(cleanup)
        } catch (_: Exception) {
            Thread(cleanup, "bimalaunch-http-cancel").apply { isDaemon = true }.start()
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private suspend fun awaitResponse(client: OkHttpClient, call: Call): Response =
        suspendCancellableCoroutine { continuation ->
            val completed = AtomicBoolean(false)
            continuation.invokeOnCancellation {
                cancelCallAsync(client, call)
            }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (completed.compareAndSet(false, true) && continuation.isActive) {
                        continuation.resumeWithException(e)
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    if (completed.compareAndSet(false, true) && continuation.isActive) {
                        continuation.resume(response) { _ ->
                            cancelCallAsync(client, call, response)
                        }
                    } else {
                        cancelCallAsync(client, call, response)
                    }
                }
            })
        }

    private suspend fun executeStreamingCall(
        client: OkHttpClient,
        req: Request,
        adapter: Adapter,
        resolved: ResolvedModel,
        toolAliases: Map<String, String>,
        emit: (StreamUpdate) -> Boolean
    ): StreamCallOutcome {
        val call = client.newCall(req)
        val response = try {
            awaitResponse(client, call)
        } catch (error: CancellationException) {
            throw error
        } catch (error: IOException) {
            if (call.isCanceled()) return StreamCallOutcome.Cancelled
            throw connectionError(error)
        }

        return coroutineScope {
            val finished = AtomicBoolean(false)
            val cancelWatcher = launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
                try {
                    awaitCancellation()
                } finally {
                    // Fires immediately while reading is blocked on IO, and cancels off the main
                    // thread so HTTP/2 RST_STREAM never throws NetworkOnMainThreadException.
                    if (!finished.get()) {
                        cancelCallAsync(client, call, response)
                    }
                }
            }
            try {
                withContext(Dispatchers.IO) {
                    val job = currentCoroutineContext()[Job]
                    try {
                        response.use { res ->
                            if (!res.isSuccessful) {
                                val rawBody = runCatching { res.body?.string() }.getOrNull().orEmpty()
                                return@withContext StreamCallOutcome.HttpError(res.code, rawBody)
                            }
                            var consumerActive = true
                            val decoder = adapter.decoder(
                                resolved = resolved,
                                onText = { delta -> if (consumerActive) consumerActive = emit(StreamUpdate.Text(delta)) },
                                onThinking = { delta -> if (consumerActive) consumerActive = emit(StreamUpdate.Thinking(delta)) },
                                toolAliases = toolAliases
                            )
                            val source = res.body?.source() ?: error("Provider mengirim respons kosong.")
                            readSse(
                                source = source,
                                isActive = { consumerActive && job?.isActive != false && !call.isCanceled() }
                            ) { data ->
                                if (!consumerActive || job?.isActive == false || call.isCanceled()) return@readSse false
                                if (data == "[DONE]") {
                                    decoder.done = true
                                } else {
                                    decoder.accept(chatJson.parseToJsonElement(data).objectOrEmpty())
                                }
                                consumerActive && !decoder.done && job?.isActive != false
                            }
                            if (!consumerActive || job?.isActive == false || call.isCanceled()) {
                                return@withContext StreamCallOutcome.Cancelled
                            }
                            decoder.onStreamEnd()
                            check(decoder.done) { "Streaming terputus sebelum respons selesai." }
                            StreamCallOutcome.Done(decoder.message())
                        }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: IOException) {
                        if (call.isCanceled() || job?.isActive == false) return@withContext StreamCallOutcome.Cancelled
                        throw connectionError(error)
                    }
                }
            } finally {
                finished.set(true)
                cancelWatcher.cancel()
            }
        }
    }

    suspend fun discoverModels(
        protocol: Protocol,
        baseUrl: String,
        key: String
    ): List<DiscoveredModel> = discoverModels(
        protocol = protocol,
        baseUrl = baseUrl,
        context = ProviderRequestContext(apiKey = key)
    )

    suspend fun discoverModels(
        protocol: Protocol,
        baseUrl: String,
        context: ProviderRequestContext
    ): List<DiscoveredModel> = when (protocol) {
        Protocol.OpenAiCompatible, Protocol.AnthropicCompatible -> discoverStandardModels(protocol, baseUrl, context.apiKey.orEmpty())
        Protocol.Codex -> discoverCodexModels(baseUrl, context)
        Protocol.Antigravity -> discoverAntigravityModels(baseUrl, context)
        Protocol.OpenCode -> discoverOpenCodeModels(context.apiKey)
    }

    private suspend fun discoverStandardModels(
        protocol: Protocol,
        baseUrl: String,
        key: String
    ): List<DiscoveredModel> {
        val rawObjects = mutableListOf<JsonObject>()
        var cursor: String? = null
        repeat(10) {
            val url = endpoint(baseUrl, listOf("models")).newBuilder().apply {
                if (cursor != null && protocol == Protocol.AnthropicCompatible) {
                    addQueryParameter("after_id", cursor)
                }
            }.build()
            val page = executeJsonCall(http, standardAuthRequest(protocol, key, url).build())
            val pageItems = page.items("data").ifEmpty { page.items("models") }
            rawObjects.addAll(pageItems)
            cursor = if (protocol == Protocol.AnthropicCompatible && page["has_more"] == JsonPrimitive(true)) {
                page.string("last_id")
            } else {
                null
            }
            if (cursor == null) return collapseDiscoveredModels(rawObjects, protocol)
        }
        return collapseDiscoveredModels(rawObjects, protocol)
    }

    private suspend fun discoverCodexModels(
        baseUrl: String,
        context: ProviderRequestContext
    ): List<DiscoveredModel> {
        val oauth = context.oauth
        val token = oauth?.accessToken?.takeIf { it.isNotBlank() }
            ?: return BuiltinProviders.parseCodexModels(obj())
        val url = endpoint(baseUrl, listOf("models"), mapOf("client_version" to BuiltinProviders.CODEX_CLI_VERSION))
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("Authorization", "Bearer $token")
            .header("originator", BuiltinProviders.CODEX_ORIGINATOR)
            .header("User-Agent", BuiltinProviders.CODEX_USER_AGENT)
            .header("version", BuiltinProviders.CODEX_CLI_VERSION)
            .apply {
                oauth.accountId?.takeIf { it.isNotBlank() }?.let { header("ChatGPT-Account-ID", it) }
            }
            .build()
        val parsed = runCatching { executeJsonCall(http, req) }.getOrDefault(obj())
        return BuiltinProviders.parseCodexModels(parsed)
    }

    private suspend fun discoverAntigravityModels(
        baseUrl: String,
        context: ProviderRequestContext
    ): List<DiscoveredModel> {
        val oauth = context.oauth
        val token = oauth?.accessToken?.takeIf { it.isNotBlank() }
            ?: return BuiltinProviders.parseAntigravityModels(obj())
        val projectId = oauth.projectId?.takeIf { it.isNotBlank() }
        val url = endpoint(baseUrl, listOf("v1internal:fetchAvailableModels"))
        val bodyJson = if (projectId != null) obj("project" to str(projectId)).toString() else "{}"
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("Authorization", "Bearer $token")
            .header("User-Agent", BuiltinProviders.ANTIGRAVITY_USER_AGENT)
            .header("X-Client-Name", "antigravity")
            .header("X-Client-Version", BuiltinProviders.ANTIGRAVITY_IDE_VERSION)
            .post(bodyJson.toRequestBody("application/json".toMediaType()))
            .build()
        val parsed = runCatching { executeJsonCall(http, req) }.getOrDefault(obj())
        return BuiltinProviders.parseAntigravityModels(parsed)
    }

    private suspend fun discoverOpenCodeModels(apiKey: String?): List<DiscoveredModel> {
        val hasKey = !apiKey.isNullOrBlank()
        val req = Request.Builder()
            .url(BuiltinProviders.OPENCODE_MODELS_URL)
            .header("Accept", "application/json")
            .header("User-Agent", BuiltinProviders.OPENCODE_USER_AGENT)
            .apply {
                if (hasKey) header("Authorization", "Bearer ${apiKey.trim()}")
            }
            .build()
        val parsed = executeJsonCall(if (hasKey) http else opencodeHttp, req)
        return if (hasKey) {
            BuiltinProviders.parseOpenCodeZenModels(parsed)
        } else {
            BuiltinProviders.parseOpenCodeFreeModels(parsed)
        }
    }

    private suspend fun executeJsonCall(client: OkHttpClient, req: Request): JsonObject =
        suspendCancellableCoroutine { continuation ->
            val call = client.newCall(req)
            continuation.invokeOnCancellation { cancelCallAsync(client, call) }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) {
                        continuation.resumeWithException(connectionError(e))
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    try {
                        val parsed = response.use {
                            checkStatus(it)
                            chatJson.parseToJsonElement(it.body?.string() ?: "{}").objectOrEmpty()
                        }
                        if (continuation.isActive) continuation.resume(parsed)
                    } catch (error: Exception) {
                        if (continuation.isActive) continuation.resumeWithException(error)
                    }
                }
            })
        }

    private fun buildRequest(
        resolved: ResolvedModel,
        context: ProviderRequestContext,
        url: HttpUrl,
        opencodeSession: String?
    ): Request.Builder = when (resolved.provider.protocol) {
        Protocol.OpenAiCompatible, Protocol.AnthropicCompatible ->
            standardAuthRequest(resolved.provider.protocol, context.apiKey.orEmpty(), url)

        Protocol.Codex -> {
            val oauth = context.oauth
            val token = oauth?.accessToken?.takeIf { it.isNotBlank() }
                ?: error("Akun Codex belum terhubung.")
            val accountId = oauth.accountId ?: resolved.provider.accountId
            val upstreamModel = BuiltinProviders.stripCodexModifiers(resolved.model.id)
            Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .header("originator", BuiltinProviders.CODEX_ORIGINATOR)
                .header("User-Agent", BuiltinProviders.CODEX_USER_AGENT)
                .header("version", BuiltinProviders.CODEX_CLI_VERSION)
                .header("session_id", context.conversationId)
                .apply {
                    if (!accountId.isNullOrBlank()) header("ChatGPT-Account-ID", accountId)
                    if (BuiltinProviders.isCodexResponsesLite(upstreamModel)) {
                        header("x-openai-internal-codex-responses-lite", "true")
                    }
                }
        }

        Protocol.Antigravity -> {
            val token = context.oauth?.accessToken?.takeIf { it.isNotBlank() }
                ?: error("Akun Antigravity belum terhubung.")
            Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .header("User-Agent", BuiltinProviders.ANTIGRAVITY_USER_AGENT)
        }

        Protocol.OpenCode -> {
            val session = opencodeSession ?: OpenCodeSessions.sessionFor(context.conversationId)
            val userKey = context.apiKey?.trim()?.takeIf { it.isNotEmpty() }
            if (userKey != null) {
                Request.Builder()
                    .url(url)
                    .header("x-opencode-session", session)
                    .apply {
                        if (url.encodedPath.endsWith("/messages")) {
                            header("x-api-key", userKey)
                            header("anthropic-version", "2023-06-01")
                        } else {
                            header("Authorization", "Bearer $userKey")
                        }
                    }
            } else {
                Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer public")
                    .header("User-Agent", BuiltinProviders.OPENCODE_USER_AGENT)
                    .header("x-opencode-client", BuiltinProviders.OPENCODE_CLIENT)
                    .header("x-opencode-project", "global")
                    .header("x-opencode-session", session)
                    .header("x-opencode-session-id", session)
                    .header("x-session-affinity", session)
                    .header("x-session-id", session)
                    .apply {
                        if (url.encodedPath.endsWith("/messages")) {
                            header("anthropic-version", "2023-06-01")
                        }
                    }
            }
        }
    }

    private fun standardAuthRequest(protocol: Protocol, apiKey: String, url: HttpUrl): Request.Builder =
        Request.Builder().url(url).apply {
            when (protocol) {
                Protocol.OpenAiCompatible -> header("Authorization", "Bearer $apiKey")
                Protocol.AnthropicCompatible -> header("x-api-key", apiKey)
                    .header("anthropic-version", "2023-06-01")
                else -> Unit
            }
        }

    private fun checkStatus(response: Response) {
        if (response.isSuccessful) return
        val rawBody = runCatching { response.body?.string() }.getOrNull().orEmpty()
        throw buildHttpException(response.code, rawBody)
    }

    private fun buildHttpException(
        code: Int,
        rawBody: String,
        protocol: Protocol? = null,
        isOpenCodeFree: Boolean = false
    ): ProviderHttpException {
        if (protocol == Protocol.OpenCode && isOpenCodeFree && (code == 429 || code == 403)) {
            return ProviderHttpException(
                statusCode = code,
                rawBody = rawBody,
                message = "Batas kuota gratis OpenCode tercapai ($code). Tunggu reset harian, masukkan API key OpenCode Zen di Pengaturan, atau ganti penyedia lain."
            )
        }
        val serverMessage = extractErrorDetail(rawBody)
        val fallback = when (code) {
            401, 403 -> "Periksa autentikasi atau login ulang penyedia."
            404 -> "Periksa URL penyedia atau ID model."
            429 -> "Batas penggunaan provider tercapai. Coba lagi nanti."
            in 500..599 -> "Provider sedang mengalami gangguan."
            else -> "Periksa model, effort, dan format lampiran."
        }
        return ProviderHttpException(
            statusCode = code,
            rawBody = rawBody,
            message = "Provider menolak permintaan ($code). ${serverMessage ?: fallback}"
        )
    }

    private fun extractErrorDetail(rawBody: String): String? {
        val raw = rawBody.trim()
        if (raw.isEmpty()) return null
        val parsed = runCatching { chatJson.parseToJsonElement(raw) as? JsonObject }.getOrNull()
        val message = parsed?.child("error")?.string("message")
            ?: parsed?.string("message")
            ?: parsed?.string("detail")
            ?: parsed?.string("error")
            ?: raw
        val normalized = message.replace(Regex("\\s+"), " ").trim()
        if (normalized.isEmpty() || normalized.startsWith("<!doctype", ignoreCase = true) ||
            normalized.startsWith("<html", ignoreCase = true)
        ) {
            return null
        }
        return normalized.take(180)
    }

    private fun isAntigravityBarePromptRejection(status: Int, rawBody: String): Boolean {
        if (status != 429 || rawBody.isBlank()) return false
        val err = runCatching { chatJson.parseToJsonElement(rawBody) as? JsonObject }
            .getOrNull()?.child("error") ?: return false
        if (err.string("status") != "RESOURCE_EXHAUSTED") return false
        val msg = err.string("message")?.trim().orEmpty()
        if (!Regex("^Resource has been exhausted \\(e\\.g\\. check quota\\)\\.?$").matches(msg)) return false
        val details = err["details"] as? JsonArray
        return details.isNullOrEmpty()
    }

    private fun connectionError(error: IOException): Exception =
        IOException("Koneksi ke provider terputus atau tidak tersedia.", error)

    companion object {
        fun validatedBaseUrl(value: String): String {
            val url = value.trim().toHttpUrl()
            require(
                url.isHttps && url.username.isEmpty() && url.password.isEmpty() &&
                    url.fragment == null && url.query == null
            ) { "Gunakan URL dasar HTTPS tanpa kredensial, query, atau fragment." }
            return url.toString().trimEnd('/')
        }

        private fun endpoint(
            baseUrl: String,
            segments: List<String>,
            queryParams: Map<String, String> = emptyMap()
        ): HttpUrl {
            val url = validatedBaseUrl(baseUrl).toHttpUrl().newBuilder()
            url.apply {
                if (build().encodedPath.endsWith('/')) removePathSegment(build().pathSegments.lastIndex)
                segments.forEach { segment ->
                    if (':' in segment) addEncodedPathSegment(segment) else addPathSegment(segment)
                }
                queryParams.forEach { (k, v) -> addQueryParameter(k, v) }
            }
            return url.build()
        }
    }
}

internal fun readSse(
    source: BufferedSource,
    isActive: () -> Boolean = { true },
    event: (String) -> Boolean
) {
    val data = mutableListOf<String>()
    while (isActive()) {
        val line = source.readUtf8Line()
        if (!isActive()) return
        if (line.isNullOrEmpty()) {
            if (data.isNotEmpty() && !event(data.joinToString("\n"))) return
            data.clear()
            if (line == null) return
        } else if (line.startsWith("data:")) {
            data.add(line.removePrefix("data:").removePrefix(" "))
        }
    }
}

data class ToolDefinition(val name: String, val description: String, val schema: JsonObject) {
    fun function() = obj("name" to str(name), "description" to str(description), "parameters" to schema)
}
