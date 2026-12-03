package com.ren42377.bimalaunch.ai.chat

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import java.util.Base64

internal data class PreparedWireRequest(
    val payload: JsonObject,
    val toolAliases: Map<String, String> = emptyMap()
)

internal interface Adapter {
    fun route(resolved: ResolvedModel): List<String>
    fun route(resolved: ResolvedModel, context: ProviderRequestContext): List<String> = route(resolved)
    fun queryParams(resolved: ResolvedModel): Map<String, String> = emptyMap()

    fun request(
        resolved: ResolvedModel,
        messages: List<Message>,
        tools: List<ToolDefinition>,
        bytes: (Attachment) -> ByteArray
    ): JsonObject = prepareRequest(resolved, messages, tools, bytes, ProviderRequestContext()).payload

    fun prepareRequest(
        resolved: ResolvedModel,
        messages: List<Message>,
        tools: List<ToolDefinition>,
        bytes: (Attachment) -> ByteArray,
        context: ProviderRequestContext = ProviderRequestContext()
    ): PreparedWireRequest

    fun decoder(
        onText: (String) -> Unit,
        onThinking: (String) -> Unit = {}
    ): StreamDecoder = decoder(null, onText, onThinking, emptyMap())

    fun decoder(
        resolved: ResolvedModel?,
        onText: (String) -> Unit,
        onThinking: (String) -> Unit,
        toolAliases: Map<String, String> = emptyMap()
    ): StreamDecoder
}

internal fun adapter(protocol: Protocol): Adapter = when (protocol) {
    Protocol.OpenAiCompatible -> OpenAiCompatibleAdapter
    Protocol.AnthropicCompatible -> AnthropicCompatibleAdapter
    Protocol.Codex -> CodexAdapter
    Protocol.Antigravity -> AntigravityAdapter
    Protocol.OpenCode -> OpenCodeAdapter
}

internal abstract class StreamDecoder(
    private val onText: (String) -> Unit,
    private val onThinking: (String) -> Unit,
    private val toolAliases: Map<String, String> = emptyMap()
) {
    protected val response = StringBuilder()
    protected val reasoning = StringBuilder()
    protected var reasoningField: String? = null
    protected val native = mutableListOf<JsonObject>()
    protected val calls = linkedMapOf<String, PendingCall>()
    var done = false

    abstract fun accept(event: JsonObject)

    open fun onStreamEnd() {}

    protected fun appendText(text: String?) {
        if (text.isNullOrEmpty()) return
        response.append(text)
        onText(text)
    }

    protected fun appendThinking(text: String?, sourceField: String? = null) {
        if (text.isNullOrEmpty()) return
        if (reasoningField == null && sourceField != null) {
            reasoningField = sourceField
        }
        reasoning.append(text)
        onThinking(text)
    }

    protected fun call(index: String): PendingCall = calls.getOrPut(index) { PendingCall() }

    protected fun restoreToolName(raw: String): String {
        val trimmed = raw.trim()
        return toolAliases[trimmed] ?: trimmed
    }

    fun message() = Message(
        role = Role.Assistant,
        text = response.toString(),
        thinking = reasoning.toString(),
        reasoningField = reasoningField,
        calls = calls.values
            .filter { it.name.isNotBlank() }
            .map {
                val rawArgs = it.arguments.toString().trim().ifBlank { "{}" }
                val args = runCatching { chatJson.parseToJsonElement(rawArgs) as? JsonObject }.getOrNull() ?: obj()
                val safeId = it.id.trim().ifEmpty { "call_${newId().replace("-", "").take(24)}" }
                ToolCall(
                    id = safeId,
                    name = restoreToolName(it.name),
                    arguments = args,
                    providerId = it.id.trim().ifEmpty { null },
                    extraContent = it.extraContent
                )
            },
        nativeParts = native.toList()
    )
}

internal class PendingCall(
    var id: String = "",
    var name: String = "",
    val arguments: StringBuilder = StringBuilder(),
    var extraContent: JsonObject? = null
)

private fun Attachment.encoded(bytes: (Attachment) -> ByteArray) =
    Base64.getEncoder().encodeToString(bytes(this))

private fun Attachment.dataUrl(bytes: (Attachment) -> ByteArray) = "data:$mime;base64,${encoded(bytes)}"
private val Message.wireRole: String get() = if (role == Role.User) "user" else "assistant"

private fun Message.parts(
    bytes: (Attachment) -> ByteArray,
    textPart: (String) -> JsonObject,
    imagePart: (Attachment) -> JsonObject
): List<JsonObject> = buildList {
    if (text.isNotBlank()) add(textPart(text))
    for (file in attachments) {
        if (ChatStorage.isText(file.mime)) {
            add(textPart("Lampiran ${file.name}\n${bytes(file).decodeToString(throwOnInvalidSequence = true)}"))
        } else if (file.mime.startsWith("image/")) {
            add(imagePart(file))
        }
    }
}

/**
 * Ensures every assistant tool_calls message is paired with matching tool results and drops
 * any orphaned tool_result messages left over from interrupted turns.
 */
private fun sanitizeToolHistory(messages: List<Message>): List<Message> {
    val cleaned = mutableListOf<Message>()
    var index = 0
    while (index < messages.size) {
        val current = messages[index]
        when {
            current.isError -> {
                index++
            }

            current.role == Role.Tool -> {
                index++
            }

            current.role == Role.Assistant && current.calls.isNotEmpty() -> {
                val expectedIds = current.calls.map { it.id }.toSet()
                val followingTools = mutableListOf<Message>()
                var scan = index + 1
                while (scan < messages.size && messages[scan].role == Role.Tool) {
                    followingTools += messages[scan]
                    scan++
                }
                val matchedById = followingTools.associateBy { it.resultFor?.id }
                if (expectedIds.all { it in matchedById }) {
                    cleaned += current
                    current.calls.forEach { call ->
                        matchedById[call.id]?.let { cleaned += it }
                    }
                } else if (current.text.isNotBlank()) {
                    cleaned += current.copy(calls = emptyList(), nativeParts = emptyList())
                }
                index = scan
            }

            else -> {
                cleaned += current
                index++
            }
        }
    }
    return cleaned
}

private object OpenAiCompatibleAdapter : Adapter {
    override fun route(resolved: ResolvedModel) = listOf("chat", "completions")

    override fun prepareRequest(
        resolved: ResolvedModel,
        messages: List<Message>,
        tools: List<ToolDefinition>,
        bytes: (Attachment) -> ByteArray,
        context: ProviderRequestContext
    ): PreparedWireRequest {
        val payload = buildOpenAiChatPayload(
            resolved = resolved,
            messages = messages,
            wireTools = tools.map { obj("type" to str("function"), "function" to it.function()) },
            bytes = bytes,
            systemPrompt = context.systemPromptOverride?.trim()?.takeIf { it.isNotEmpty() },
            injectEmptyReasoning = false,
            aliasByOriginal = emptyMap()
        )
        return PreparedWireRequest(payload)
    }

    override fun decoder(
        resolved: ResolvedModel?,
        onText: (String) -> Unit,
        onThinking: (String) -> Unit,
        toolAliases: Map<String, String>
    ): StreamDecoder = OpenAiChatStreamDecoder(onText, onThinking, toolAliases)
}

private fun buildOpenAiChatPayload(
    resolved: ResolvedModel,
    messages: List<Message>,
    wireTools: List<JsonObject>,
    bytes: (Attachment) -> ByteArray,
    systemPrompt: String?,
    injectEmptyReasoning: Boolean,
    aliasByOriginal: Map<String, String>
): JsonObject {
    val sanitized = sanitizeToolHistory(messages)
    val body = linkedMapOf<String, JsonElement>(
        "model" to str(resolved.model.id),
        "stream" to JsonPrimitive(true)
    )
    if (wireTools.isNotEmpty()) {
        body["tools"] = arr(wireTools)
    }
    val wireMessages = buildList<JsonObject> {
        if (!systemPrompt.isNullOrBlank()) {
            add(obj("role" to str("system"), "content" to str(systemPrompt)))
        }
        sanitized.forEach { message ->
            add(
                when (message.role) {
                    Role.Tool -> obj(
                        "role" to str("tool"),
                        "tool_call_id" to str(checkNotNull(message.resultFor).id),
                        "content" to str(message.text.ifEmpty { "OK" })
                    )

                    Role.User, Role.Assistant -> JsonObject(buildMap {
                        put("role", str(message.wireRole))
                        if (message.role == Role.Assistant && message.calls.isNotEmpty() &&
                            message.text.isEmpty() && message.attachments.isEmpty()
                        ) {
                            // OpenAI Chat Completions and translating proxies expect null content
                            // (rather than empty string) on tool-calling assistant turns without text.
                            put("content", JsonNull)
                        } else if (message.attachments.isEmpty()) {
                            put("content", str(message.text))
                        } else {
                            put(
                                "content",
                                arr(
                                    message.parts(
                                        bytes = bytes,
                                        textPart = { obj("type" to str("text"), "text" to str(it)) },
                                        imagePart = {
                                            obj(
                                                "type" to str("image_url"),
                                                "image_url" to obj("url" to str(it.dataUrl(bytes)))
                                            )
                                        }
                                    )
                                )
                            )
                        }
                        if (message.role == Role.Assistant) {
                            val reasoningKey = message.reasoningField ?: if (injectEmptyReasoning) "reasoning_content" else null
                            if (!reasoningKey.isNullOrBlank()) {
                                if (message.thinking.isNotEmpty() && (message.calls.isNotEmpty() || injectEmptyReasoning)) {
                                    put(reasoningKey, str(message.thinking))
                                } else if (injectEmptyReasoning) {
                                    // OpenCode Zen reasoning models reject multi-turn history without reasoning_content.
                                    put("reasoning_content", str(" "))
                                }
                            }
                        }
                        if (message.role == Role.Assistant && message.calls.isNotEmpty()) {
                            put(
                                "tool_calls",
                                arr(message.calls.map { call ->
                                    val wireName = aliasByOriginal[call.name] ?: call.name
                                    JsonObject(buildMap {
                                        put("id", str(call.id))
                                        put("type", str("function"))
                                        put(
                                            "function",
                                            obj(
                                                "name" to str(wireName),
                                                "arguments" to str(call.arguments.toString())
                                            )
                                        )
                                        call.extraContent?.let { put("extra_content", it) }
                                    })
                                })
                            )
                        }
                    })
                }
            )
        }
    }
    body["messages"] = arr(wireMessages)
    EffortRequestSpec.apply(
        body = body,
        protocol = resolved.provider.protocol,
        modelId = resolved.model.id,
        effort = resolved.effort,
        rawSpec = resolved.model.effortRequestSpec
    )
    if (body["reasoning_effort"] == str("auto")) {
        body.remove("reasoning_effort")
    }
    return JsonObject(body)
}

private class OpenAiChatStreamDecoder(
    onText: (String) -> Unit,
    onThinking: (String) -> Unit,
    toolAliases: Map<String, String> = emptyMap()
) : StreamDecoder(onText, onThinking, toolAliases) {
    private val thinkSplitter = ThinkTagSplitter(
        onProse = { appendText(it) },
        onThink = { appendThinking(it) }
    )

    override fun accept(event: JsonObject) {
        event["error"]?.let { err ->
            val msg = (err as? JsonObject)?.string("message")?.takeIf { it.isNotBlank() }
            error(msg ?: "Provider menghentikan streaming.")
        }
        val choice = event.items("choices").firstOrNull() ?: return
        val part = choice.child("delta") ?: choice.child("message")
        val reasoningContent = part?.string("reasoning_content")
        val reasoningPlain = part?.string("reasoning")
        val reasoningDetails = part?.items("reasoning_details")
            .orEmpty()
            .mapNotNull { detail -> detail.string("text") ?: detail.string("summary") }
            .joinToString("")
        when {
            !reasoningContent.isNullOrEmpty() -> appendThinking(reasoningContent, "reasoning_content")
            !reasoningPlain.isNullOrEmpty() -> appendThinking(reasoningPlain, "reasoning")
            reasoningDetails.isNotEmpty() -> appendThinking(reasoningDetails)
        }
        part?.string("content")?.let { thinkSplitter.feed(it) }
        part?.items("tool_calls").orEmpty().forEachIndexed { position, fragment ->
            val function = fragment.child("function")
            val slotKey = fragment.string("index")?.takeIf { it.isNotBlank() } ?: position.toString()
            call(slotKey).apply {
                // Only accept non-blank IDs so later chunks with empty "" do not wipe out the call ID.
                fragment.string("id")?.trim()?.takeIf { it.isNotEmpty() }?.let { id = it }
                val incomingName = function?.string("name").orEmpty()
                if (incomingName.isNotEmpty()) {
                    name = when {
                        name.isEmpty() || name == incomingName -> incomingName
                        else -> name + incomingName
                    }
                }
                val rawArgs = function?.get("arguments")
                when (rawArgs) {
                    is JsonPrimitive -> rawArgs.content.takeIf { it.isNotEmpty() }?.let { arguments.append(it) }
                    is JsonObject -> {
                        arguments.setLength(0)
                        arguments.append(rawArgs.toString())
                    }
                    else -> Unit
                }
                fragment.child("extra_content")?.let { extraContent = it }
            }
        }
        choice.string("finish_reason")?.let { reason ->
            check(reason != "content_filter") { "Provider memblokir respons." }
            thinkSplitter.flush()
            done = true
        }
    }

    override fun onStreamEnd() {
        thinkSplitter.flush()
    }
}

/**
 * Incrementally splits inline <think>...</think> reasoning blocks out of streamed content
 * tokens so models emitting tag-wrapped thoughts stream into the Thinking UI cleanly.
 */
private class ThinkTagSplitter(
    private val onProse: (String) -> Unit,
    private val onThink: (String) -> Unit
) {
    private val pending = StringBuilder()
    private var insideThink = false
    private var seenContent = false

    fun feed(chunk: String) {
        if (chunk.isEmpty()) return
        pending.append(chunk)
        drain(finalFlush = false)
    }

    fun flush() {
        drain(finalFlush = true)
    }

    private fun drain(finalFlush: Boolean) {
        while (pending.isNotEmpty()) {
            if (insideThink) {
                val closeIdx = pending.indexOf(CLOSE_TAG)
                if (closeIdx >= 0) {
                    if (closeIdx > 0) onThink(pending.substring(0, closeIdx))
                    pending.delete(0, closeIdx + CLOSE_TAG.length)
                    insideThink = false
                    continue
                }
                if (finalFlush) {
                    onThink(pending.toString())
                    pending.setLength(0)
                    return
                }
                val safeLen = safeEmitLength(pending, CLOSE_TAG)
                if (safeLen > 0) {
                    onThink(pending.substring(0, safeLen))
                    pending.delete(0, safeLen)
                }
                return
            } else {
                val openIdx = pending.indexOf(OPEN_TAG)
                if (openIdx >= 0) {
                    val before = pending.substring(0, openIdx)
                    if (before.isNotEmpty()) {
                        seenContent = true
                        onProse(before)
                    }
                    pending.delete(0, openIdx + OPEN_TAG.length)
                    insideThink = true
                    continue
                }
                if (finalFlush) {
                    val tail = pending.toString()
                    if (tail.isNotEmpty()) {
                        val trimmed = if (!seenContent) tail.trimStart('\n', '\r') else tail
                        if (trimmed.isNotEmpty()) {
                            seenContent = true
                            onProse(trimmed)
                        }
                    }
                    pending.setLength(0)
                    return
                }
                val safeLen = safeEmitLength(pending, OPEN_TAG)
                if (safeLen > 0) {
                    val emit = pending.substring(0, safeLen)
                    val cleaned = if (!seenContent) emit.trimStart('\n', '\r') else emit
                    if (cleaned.isNotEmpty()) {
                        seenContent = true
                        onProse(cleaned)
                    }
                    pending.delete(0, safeLen)
                }
                return
            }
        }
    }

    private fun safeEmitLength(buffer: CharSequence, tag: String): Int {
        val maxPrefix = minOf(buffer.length, tag.length - 1)
        for (len in maxPrefix downTo 1) {
            if (buffer.endsWith(tag.substring(0, len))) {
                return buffer.length - len
            }
        }
        return buffer.length
    }

    private companion object {
        const val OPEN_TAG = "<think>"
        const val CLOSE_TAG = "</think>"
    }
}

private object AnthropicCompatibleAdapter : Adapter {
    override fun route(resolved: ResolvedModel) = listOf("messages")

    override fun prepareRequest(
        resolved: ResolvedModel,
        messages: List<Message>,
        tools: List<ToolDefinition>,
        bytes: (Attachment) -> ByteArray,
        context: ProviderRequestContext
    ): PreparedWireRequest {
        val wireTools = tools.map {
            obj("name" to str(it.name), "description" to str(it.description), "input_schema" to it.schema)
        }
        val payload = buildAnthropicPayload(
            resolved = resolved,
            messages = messages,
            wireTools = wireTools,
            bytes = bytes,
            systemPrompt = context.systemPromptOverride?.trim()?.takeIf { it.isNotEmpty() },
            aliasByOriginal = emptyMap()
        )
        return PreparedWireRequest(payload)
    }

    override fun decoder(
        resolved: ResolvedModel?,
        onText: (String) -> Unit,
        onThinking: (String) -> Unit,
        toolAliases: Map<String, String>
    ): StreamDecoder = AnthropicStreamDecoder(onText, onThinking, toolAliases)
}

private fun buildAnthropicPayload(
    resolved: ResolvedModel,
    messages: List<Message>,
    wireTools: List<JsonObject>,
    bytes: (Attachment) -> ByteArray,
    systemPrompt: String?,
    aliasByOriginal: Map<String, String>
): JsonObject {
    val sanitized = sanitizeToolHistory(messages)
    val rawTurns = mutableListOf<Pair<String, MutableList<JsonObject>>>()

    fun addTurn(role: String, blocks: List<JsonObject>) {
        if (blocks.isEmpty()) return
        val last = rawTurns.lastOrNull()
        // Anthropic strictly requires alternating user/assistant turns; merge adjacent same-role blocks.
        if (last != null && last.first == role) {
            last.second.addAll(blocks)
        } else {
            rawTurns += role to blocks.toMutableList()
        }
    }

    var index = 0
    while (index < sanitized.size) {
        val message = sanitized[index]
        when (message.role) {
            Role.User -> {
                val parts = message.parts(
                    bytes = bytes,
                    textPart = { obj("type" to str("text"), "text" to str(it)) },
                    imagePart = {
                        obj(
                            "type" to str("image"),
                            "source" to obj(
                                "type" to str("base64"),
                                "media_type" to str(it.mime),
                                "data" to str(it.encoded(bytes))
                            )
                        )
                    }
                )
                addTurn("user", parts)
            }

            Role.Assistant -> {
                val validNative = sanitizeAnthropicNativeParts(message.nativeParts, aliasByOriginal)
                val parts = validNative.ifEmpty {
                    buildList {
                        if (message.text.isNotBlank()) add(obj("type" to str("text"), "text" to str(message.text)))
                        message.calls.forEach {
                            val wireName = aliasByOriginal[it.name] ?: it.name
                            add(
                                obj(
                                    "type" to str("tool_use"),
                                    "id" to str(it.id),
                                    "name" to str(wireName),
                                    "input" to it.arguments
                                )
                            )
                        }
                    }
                }
                addTurn("assistant", parts)
            }

            Role.Tool -> {
                val toolBlocks = mutableListOf<JsonObject>()
                while (index < sanitized.size && sanitized[index].role == Role.Tool) {
                    val result = sanitized[index++]
                    toolBlocks += obj(
                        "type" to str("tool_result"),
                        "tool_use_id" to str(checkNotNull(result.resultFor).id),
                        "content" to str(result.text.ifEmpty { "OK" })
                    )
                }
                index--
                addTurn("user", toolBlocks)
            }
        }
        index++
    }

    val contents = rawTurns.map { (role, parts) ->
        obj("role" to str(role), "content" to arr(parts))
    }
    val body = linkedMapOf<String, JsonElement>(
        "model" to str(resolved.model.id),
        "max_tokens" to JsonPrimitive(8192),
        "stream" to JsonPrimitive(true),
        "messages" to arr(contents)
    )
    if (!systemPrompt.isNullOrBlank()) {
        body["system"] = str(systemPrompt)
    }
    if (wireTools.isNotEmpty()) {
        body["tools"] = arr(wireTools)
    }
    EffortRequestSpec.apply(
        body = body,
        protocol = resolved.provider.protocol,
        modelId = resolved.model.id,
        effort = resolved.effort,
        rawSpec = resolved.model.effortRequestSpec
    )
    return JsonObject(body)
}

private fun sanitizeAnthropicNativeParts(
    parts: List<JsonObject>,
    aliasByOriginal: Map<String, String>
): List<JsonObject> = parts.mapNotNull { part ->
    when (part.string("type")) {
        "text" -> {
            val value = part.string("text").orEmpty()
            if (value.isEmpty()) null else obj("type" to str("text"), "text" to str(value))
        }

        "thinking" -> {
            val thinkingText = part.string("thinking").orEmpty()
            val sig = part.string("signature").orEmpty()
            // Anthropic rejects thinking blocks with missing or empty signatures.
            if (sig.isEmpty()) null else obj(
                "type" to str("thinking"),
                "thinking" to str(thinkingText),
                "signature" to str(sig)
            )
        }

        "redacted_thinking" -> {
            val data = part.string("data").orEmpty()
            if (data.isEmpty()) null else obj("type" to str("redacted_thinking"), "data" to str(data))
        }

        "tool_use" -> {
            val id = part.string("id").orEmpty()
            val rawName = part.string("name").orEmpty()
            if (id.isEmpty() || rawName.isEmpty()) {
                null
            } else {
                val wireName = aliasByOriginal[rawName] ?: rawName
                obj(
                    "type" to str("tool_use"),
                    "id" to str(id),
                    "name" to str(wireName),
                    "input" to (part.child("input") ?: obj())
                )
            }
        }

        else -> null
    }
}

private class AnthropicStreamDecoder(
    onText: (String) -> Unit,
    onThinking: (String) -> Unit,
    toolAliases: Map<String, String> = emptyMap()
) : StreamDecoder(onText, onThinking, toolAliases) {
    private val blocks = linkedMapOf<String, JsonObject>()
    private val text = mutableMapOf<String, StringBuilder>()
    private val signatures = mutableMapOf<String, StringBuilder>()

    override fun accept(event: JsonObject) {
        val index = event.string("index") ?: "0"
        when (event.string("type")) {
            "content_block_start" -> {
                val block = event.child("content_block") ?: return
                blocks[index] = block
                when (block.string("type")) {
                    "tool_use" -> call(index).apply {
                        block.string("id")?.trim()?.takeIf { it.isNotEmpty() }?.let { id = it }
                        block.string("name")?.trim()?.takeIf { it.isNotEmpty() }?.let { name = it }
                    }

                    "text" -> {
                        val start = block.string("text").orEmpty()
                        text[index] = StringBuilder(start)
                        appendText(start)
                    }

                    "thinking" -> {
                        val start = block.string("thinking").orEmpty()
                        text[index] = StringBuilder(start)
                        block.string("signature")?.takeIf { it.isNotEmpty() }?.let {
                            signatures.getOrPut(index, ::StringBuilder).append(it)
                        }
                        appendThinking(start)
                    }
                }
            }

            "content_block_delta" -> when (val part = event.child("delta")) {
                null -> Unit
                else -> when (part.string("type")) {
                    "text_delta" -> part.string("text")?.let {
                        text.getOrPut(index, ::StringBuilder).append(it)
                        appendText(it)
                    }

                    "input_json_delta" -> call(index).arguments.append(part.string("partial_json").orEmpty())

                    "thinking_delta" -> part.string("thinking")?.let {
                        text.getOrPut(index, ::StringBuilder).append(it)
                        appendThinking(it)
                    }

                    "signature_delta" -> part.string("signature")?.let {
                        signatures.getOrPut(index, ::StringBuilder).append(it)
                    }
                }
            }

            "content_block_stop" -> {
                val block = blocks[index] ?: return
                when (block.string("type")) {
                    "tool_use" -> {
                        val pending = call(index)
                        val rawArgs = pending.arguments.toString().trim()
                        val input = if (rawArgs.isEmpty()) {
                            block.child("input") ?: obj()
                        } else {
                            runCatching { chatJson.parseToJsonElement(rawArgs).objectOrEmpty() }
                                .getOrDefault(obj())
                        }
                        if (rawArgs.isEmpty()) pending.arguments.append(input.toString())
                        val callId = pending.id.ifBlank { block.string("id").orEmpty() }
                        val callName = restoreToolName(pending.name.ifBlank { block.string("name").orEmpty() })
                        if (callId.isNotEmpty() && callName.isNotEmpty()) {
                            native.add(
                                obj(
                                    "type" to str("tool_use"),
                                    "id" to str(callId),
                                    "name" to str(callName),
                                    "input" to input
                                )
                            )
                        }
                    }

                    "text" -> {
                        val blockText = text[index]?.toString().orEmpty()
                        if (blockText.isNotEmpty()) {
                            native.add(obj("type" to str("text"), "text" to str(blockText)))
                        }
                    }

                    "thinking" -> {
                        val sig = signatures[index]?.toString().orEmpty()
                        if (sig.isNotEmpty()) {
                            native.add(
                                obj(
                                    "type" to str("thinking"),
                                    "thinking" to str(text[index]?.toString().orEmpty()),
                                    "signature" to str(sig)
                                )
                            )
                        }
                    }

                    "redacted_thinking" -> {
                        val data = block.string("data").orEmpty()
                        if (data.isNotEmpty()) {
                            native.add(obj("type" to str("redacted_thinking"), "data" to str(data)))
                        }
                    }
                }
            }

            "message_stop" -> done = true
            "error" -> {
                val msg = event.child("error")?.string("message")?.takeIf { it.isNotBlank() }
                error(msg ?: "Anthropic tidak menyelesaikan respons.")
            }
        }
    }
}

/**
 * OpenAI Codex Responses API adapter updated to Codex CLI 0.167.1:
 * supports standard Responses API and Codex Responses Lite (GPT-6.2/6.1/6 Sol & Luna).
 */
private object CodexAdapter : Adapter {
    override fun route(resolved: ResolvedModel) = listOf("responses")

    override fun prepareRequest(
        resolved: ResolvedModel,
        messages: List<Message>,
        tools: List<ToolDefinition>,
        bytes: (Attachment) -> ByteArray,
        context: ProviderRequestContext
    ): PreparedWireRequest {
        val upstreamModel = BuiltinProviders.stripCodexModifiers(resolved.model.id)
        val responsesLite = BuiltinProviders.isCodexResponsesLite(upstreamModel)
        val flatTools = tools.map {
            obj(
                "type" to str("function"),
                "name" to str(it.name.take(128)),
                "description" to str(it.description),
                "parameters" to ensureObjectSchemaProperties(it.schema)
            )
        }
        val inputItems = buildResponsesInputItems(
            messages = messages,
            bytes = bytes,
            aliasByOriginal = emptyMap()
        ).toMutableList()

        val codexInstructions = mergedSystemPrompt(
            base = BuiltinProviders.CODEX_DEFAULT_INSTRUCTIONS,
            override = context.systemPromptOverride
        ).orEmpty()
        if (responsesLite) {
            val prefix = listOf(
                obj(
                    "type" to str("additional_tools"),
                    "role" to str("developer"),
                    "tools" to arr(flatTools)
                ),
                obj(
                    "type" to str("message"),
                    "role" to str("developer"),
                    "content" to arr(obj("type" to str("input_text"), "text" to str(codexInstructions)))
                )
            )
            inputItems.addAll(0, prefix)
        }

        val effort = BuiltinProviders.normalizeCodexEffort(upstreamModel, resolved.effort)
        val body = linkedMapOf<String, JsonElement>(
            "model" to str(upstreamModel),
            "input" to arr(inputItems),
            "stream" to JsonPrimitive(true),
            "store" to JsonPrimitive(false),
            "prompt_cache_key" to str(context.conversationId)
        )

        if (responsesLite) {
            body["instructions"] = str("")
            body["tools"] = JsonNull
            body["tool_choice"] = str("auto")
            body["parallel_tool_calls"] = JsonPrimitive(false)
            body["reasoning"] = obj(
                "effort" to str(effort),
                "context" to str("all_turns")
            )
        } else {
            body["instructions"] = str(codexInstructions)
            if (flatTools.isNotEmpty()) {
                body["tools"] = arr(flatTools)
            }
            body["reasoning"] = obj(
                "effort" to str(effort),
                "summary" to str("auto")
            )
        }

        if (effort != "none") {
            body["include"] = arr(str("reasoning.encrypted_content"))
        }

        return PreparedWireRequest(JsonObject(body))
    }

    override fun decoder(
        resolved: ResolvedModel?,
        onText: (String) -> Unit,
        onThinking: (String) -> Unit,
        toolAliases: Map<String, String>
    ): StreamDecoder = OpenAiResponsesStreamDecoder(onText, onThinking, toolAliases)
}

private fun ensureObjectSchemaProperties(schema: JsonObject): JsonObject {
    if (schema.string("type") == "object" && schema["properties"] == null) {
        return JsonObject(schema.toMutableMap().apply { put("properties", obj()) })
    }
    return schema
}

private fun buildResponsesInputItems(
    messages: List<Message>,
    bytes: (Attachment) -> ByteArray,
    aliasByOriginal: Map<String, String>
): List<JsonObject> {
    val sanitized = sanitizeToolHistory(messages)
    val items = mutableListOf<JsonObject>()
    for (message in sanitized) {
        when (message.role) {
            Role.User -> {
                val parts = message.parts(
                    bytes = bytes,
                    textPart = { obj("type" to str("input_text"), "text" to str(it)) },
                    imagePart = {
                        obj(
                            "type" to str("input_image"),
                            "image_url" to str(it.dataUrl(bytes)),
                            "detail" to str("auto")
                        )
                    }
                )
                if (parts.isNotEmpty()) {
                    items += obj(
                        "type" to str("message"),
                        "role" to str("user"),
                        "content" to arr(parts)
                    )
                }
            }

            Role.Assistant -> {
                if (message.text.isNotBlank()) {
                    items += obj(
                        "type" to str("message"),
                        "role" to str("assistant"),
                        "content" to arr(obj("type" to str("output_text"), "text" to str(message.text)))
                    )
                }
                for (call in message.calls) {
                    val wireName = (aliasByOriginal[call.name] ?: call.name).take(128)
                    items += obj(
                        "type" to str("function_call"),
                        "call_id" to str(call.id.take(64)),
                        "name" to str(wireName),
                        "arguments" to str(call.arguments.toString())
                    )
                }
            }

            Role.Tool -> {
                val callId = checkNotNull(message.resultFor).id.take(64)
                items += obj(
                    "type" to str("function_call_output"),
                    "call_id" to str(callId),
                    "output" to str(message.text.ifEmpty { "OK" })
                )
            }
        }
    }
    if (items.isEmpty()) {
        items += obj(
            "type" to str("message"),
            "role" to str("user"),
            "content" to arr(obj("type" to str("input_text"), "text" to str("...")))
        )
    }
    return items
}

private class OpenAiResponsesStreamDecoder(
    onText: (String) -> Unit,
    onThinking: (String) -> Unit,
    toolAliases: Map<String, String> = emptyMap()
) : StreamDecoder(onText, onThinking, toolAliases) {
    private val itemIdToSlot = mutableMapOf<String, String>()

    override fun accept(event: JsonObject) {
        val type = event.string("type").orEmpty()
        val errorObj = event.child("error") ?: event.child("response")?.child("error")
        if (errorObj != null || type == "error" || type == "response.failed") {
            val msg = errorObj?.string("message")?.takeIf { it.isNotBlank() }
                ?: event.string("message")?.takeIf { it.isNotBlank() }
                ?: "Respons Codex gagal diselesaikan."
            error(msg)
        }

        when (type) {
            "response.output_text.delta" -> appendText(event.string("delta"))

            "response.reasoning_summary_text.delta",
            "response.reasoning_text.delta" -> appendThinking(event.string("delta"))

            "response.output_item.added" -> {
                val item = event.child("item") ?: return
                if (item.string("type") == "function_call") {
                    val slot = slotFor(event, item)
                    item.string("id")?.takeIf { it.isNotBlank() }?.let { itemIdToSlot[it] = slot }
                    call(slot).apply {
                        val callId = item.string("call_id")?.takeIf { it.isNotBlank() }
                            ?: item.string("id")?.takeIf { it.isNotBlank() }
                        if (callId != null) id = callId
                        item.string("name")?.takeIf { it.isNotBlank() }?.let { name = it }
                        item.string("arguments")?.takeIf { it.isNotEmpty() }?.let { arguments.append(it) }
                    }
                }
            }

            "response.function_call_arguments.delta" -> {
                val slot = resolveSlot(event)
                event.string("delta")?.takeIf { it.isNotEmpty() }?.let { call(slot).arguments.append(it) }
            }

            "response.function_call_arguments.done" -> {
                val slot = resolveSlot(event)
                val full = event.string("arguments")
                if (!full.isNullOrEmpty()) {
                    call(slot).apply {
                        arguments.setLength(0)
                        arguments.append(full)
                    }
                }
            }

            "response.output_item.done" -> {
                val item = event.child("item") ?: return
                if (item.string("type") == "function_call") {
                    val slot = slotFor(event, item)
                    val full = item.string("arguments")
                    call(slot).apply {
                        val callId = item.string("call_id")?.takeIf { it.isNotBlank() }
                            ?: item.string("id")?.takeIf { it.isNotBlank() }
                        if (id.isBlank() && callId != null) id = callId
                        item.string("name")?.takeIf { it.isNotBlank() && name.isBlank() }?.let { name = it }
                        if (arguments.isEmpty() && !full.isNullOrEmpty()) {
                            arguments.append(full)
                        }
                    }
                }
            }

            "response.completed", "response.done" -> done = true
        }
    }

    private fun slotFor(event: JsonObject, item: JsonObject): String =
        event.string("output_index")
            ?: item.string("id")
            ?: item.string("call_id")
            ?: calls.size.toString()

    private fun resolveSlot(event: JsonObject): String {
        event.string("item_id")?.let { itemId ->
            itemIdToSlot[itemId]?.let { return it }
        }
        return event.string("output_index")
            ?: event.string("item_id")
            ?: calls.keys.lastOrNull()
            ?: "0"
    }
}

/**
 * Antigravity Hub Desktop 2.33.0 Cloud Code adapter:
 * omits requestType on chat requests, prefixes official Antigravity system identity,
 * preserves/backfills thoughtSignature on functionCall parts, and handles Gemini 4 ordering.
 */
internal object AntigravityAdapter : Adapter {
    override fun route(resolved: ResolvedModel) = listOf("v1internal:streamGenerateContent")
    override fun queryParams(resolved: ResolvedModel) = mapOf("alt" to "sse")

    override fun prepareRequest(
        resolved: ResolvedModel,
        messages: List<Message>,
        tools: List<ToolDefinition>,
        bytes: (Attachment) -> ByteArray,
        context: ProviderRequestContext
    ): PreparedWireRequest {
        val agModel = BuiltinProviders.resolveAntigravityWireModel(resolved.model.id, resolved.effort)
        val projectId = context.oauth?.projectId?.takeIf { it.isNotBlank() }
            ?: resolved.provider.projectId?.takeIf { it.isNotBlank() }
            ?: error("Proyek Antigravity belum terhubung. Silakan login ulang di Pengaturan.")

        val sessionId = BuiltinProviders.antigravitySessionId(context.conversationId)
        val sanitized = sanitizeToolHistory(messages)
        val usedCallIds = mutableSetOf<String>()
        val callIdRemapQueue = mutableMapOf<String, ArrayDeque<Pair<String, String>>>()

        fun uniquifyCallId(original: String): String {
            if (original !in usedCallIds) {
                usedCallIds += original
                return original
            }
            var n = 2
            var candidate = "$original-$n"
            while (candidate in usedCallIds) {
                n++
                candidate = "$original-$n"
            }
            usedCallIds += candidate
            return candidate
        }

        val rawTurns = mutableListOf<Pair<String, MutableList<JsonObject>>>()

        fun appendTurn(role: String, parts: List<JsonObject>) {
            if (parts.isEmpty()) return
            val last = rawTurns.lastOrNull()
            if (last != null && last.first == role) {
                last.second.addAll(parts)
                if (agModel.isGemini4 && role == "user") {
                    val nonResponses = last.second.filter { it["functionResponse"] == null }
                    val responses = last.second.filter { it["functionResponse"] != null }
                    if (responses.isNotEmpty()) {
                        last.second.clear()
                        last.second.addAll(nonResponses)
                        last.second.addAll(responses)
                    }
                }
            } else {
                rawTurns += role to parts.toMutableList()
            }
        }

        for (message in sanitized) {
            when (message.role) {
                Role.User -> {
                    val parts = message.parts(
                        bytes = bytes,
                        textPart = { obj("text" to str(it)) },
                        imagePart = {
                            obj(
                                "inlineData" to obj(
                                    "mimeType" to str(it.mime),
                                    "data" to str(it.encoded(bytes))
                                )
                            )
                        }
                    )
                    appendTurn("user", parts)
                }

                Role.Assistant -> {
                    val parts = mutableListOf<JsonObject>()
                    if (message.text.isNotBlank()) {
                        parts += obj("text" to str(message.text))
                    }
                    var firstCallSeen = false
                    for (call in message.calls) {
                        val emitId = uniquifyCallId(call.id)
                        val safeName = BuiltinProviders.sanitizeGeminiFunctionName(call.name)
                        callIdRemapQueue.getOrPut(call.id, ::ArrayDeque).addLast(emitId to safeName)

                        val savedSig = call.extraContent?.string("thoughtSignature")?.takeIf { it.isNotBlank() }
                        val sig = savedSig ?: if (!firstCallSeen) BuiltinProviders.ANTIGRAVITY_THOUGHT_SIGNATURE else null
                        firstCallSeen = true

                        parts += JsonObject(buildMap {
                            if (sig != null) put("thoughtSignature", str(sig))
                            put(
                                "functionCall",
                                obj(
                                    "id" to str(emitId),
                                    "name" to str(safeName),
                                    "args" to call.arguments
                                )
                            )
                        })
                    }
                    appendTurn("model", parts)
                }

                Role.Tool -> {
                    val ref = checkNotNull(message.resultFor)
                    val mapped = callIdRemapQueue[ref.id]?.removeFirstOrNull()
                    val emitId = mapped?.first ?: ref.id
                    val safeName = mapped?.second ?: BuiltinProviders.sanitizeGeminiFunctionName(ref.name)
                    val parsedResult = runCatching {
                        chatJson.parseToJsonElement(message.text)
                    }.getOrNull()?.let { BuiltinProviders.sanitizeGeminiResponsePayload(it) }
                        ?: str(message.text.ifEmpty { "OK" })
                    val part = obj(
                        "functionResponse" to obj(
                            "id" to str(emitId),
                            "name" to str(safeName),
                            "response" to obj("result" to parsedResult)
                        )
                    )
                    appendTurn("user", listOf(part))
                }
            }
        }

        if (rawTurns.isEmpty() || rawTurns.first().first != "user") {
            rawTurns.add(0, "user" to mutableListOf(obj("text" to str("..."))))
        }
        val contents = rawTurns.map { (role, parts) ->
            obj("role" to str(role), "parts" to arr(parts))
        }

        val maxOutputTokens = when (agModel.thinkingLevel) {
            "minimal" -> 4096
            "low" -> 8192
            "medium" -> 16384
            "high", "xhigh", "max" -> 64000
            else -> 16384
        }
        val generationConfig = linkedMapOf<String, JsonElement>(
            "maxOutputTokens" to JsonPrimitive(maxOutputTokens)
        )
        agModel.thinkingLevel?.let { level ->
            generationConfig["thinkingConfig"] = if (agModel.useThinkingBudget) {
                obj(
                    "thinkingBudget" to JsonPrimitive(EffortRequestSpec.budgetForEffort(level)),
                    "includeThoughts" to JsonPrimitive(true)
                )
            } else {
                obj(
                    "thinkingLevel" to str(level),
                    "includeThoughts" to JsonPrimitive(level != "minimal")
                )
            }
        }

        val antigravitySystem = mergedSystemPrompt(
            base = BuiltinProviders.ANTIGRAVITY_DEFAULT_SYSTEM,
            override = context.systemPromptOverride
        ).orEmpty()
        val innerRequest = linkedMapOf<String, JsonElement>(
            "sessionId" to str(sessionId),
            "systemInstruction" to obj(
                "role" to str("user"),
                "parts" to arr(obj("text" to str(antigravitySystem)))
            ),
            "contents" to arr(contents),
            "generationConfig" to JsonObject(generationConfig)
        )
        if (tools.isNotEmpty()) {
            val declarations = tools.map { tool ->
                obj(
                    "name" to str(BuiltinProviders.sanitizeGeminiFunctionName(tool.name)),
                    "description" to str(tool.description),
                    "parameters" to BuiltinProviders.cleanAntigravitySchema(tool.schema)
                )
            }
            innerRequest["tools"] = arr(obj("functionDeclarations" to arr(declarations)))
            innerRequest["toolConfig"] = obj(
                "functionCallingConfig" to obj("mode" to str("VALIDATED"))
            )
        }

        val envelope = obj(
            "project" to str(projectId),
            "model" to str(agModel.wireId),
            "userAgent" to str("antigravity"),
            "requestId" to str(
                BuiltinProviders.antigravityRequestId(
                    sessionId = sessionId,
                    model = agModel.wireId,
                    contentCount = contents.size,
                    nowMillis = System.currentTimeMillis()
                )
            ),
            "request" to JsonObject(innerRequest)
        )
        return PreparedWireRequest(envelope)
    }

    override fun decoder(
        resolved: ResolvedModel?,
        onText: (String) -> Unit,
        onThinking: (String) -> Unit,
        toolAliases: Map<String, String>
    ): StreamDecoder = AntigravityStreamDecoder(onText, onThinking, toolAliases)

    /**
     * Moves systemInstruction parts into the first user turn when Antigravity responds with
     * a bare detail-free 429 RESOURCE_EXHAUSTED prompt rejection.
     */
    fun moveSystemInstructionToContents(envelope: JsonObject): JsonObject? {
        val req = envelope.child("request") ?: return null
        val sysParts = req.child("systemInstruction")?.items("parts")
            ?.filter { !it.string("text").isNullOrBlank() }
            .orEmpty()
        if (sysParts.isEmpty()) return null
        val existingContents = req.items("contents").toMutableList()
        if (existingContents.isNotEmpty() && existingContents.first().string("role") == "user") {
            val first = existingContents.first()
            val mergedParts = sysParts + first.items("parts")
            existingContents[0] = obj("role" to str("user"), "parts" to arr(mergedParts))
        } else {
            existingContents.add(0, obj("role" to str("user"), "parts" to arr(sysParts)))
        }
        val nextReq = req.toMutableMap().apply {
            remove("systemInstruction")
            put("contents", arr(existingContents))
        }
        val nextEnvelope = envelope.toMutableMap().apply {
            put("request", JsonObject(nextReq))
        }
        return JsonObject(nextEnvelope)
    }
}

private class AntigravityStreamDecoder(
    onText: (String) -> Unit,
    onThinking: (String) -> Unit,
    toolAliases: Map<String, String> = emptyMap()
) : StreamDecoder(onText, onThinking, toolAliases) {
    private var pendingThoughtSignature: String? = null
    private var receivedCandidate = false

    override fun accept(event: JsonObject) {
        val root = event.child("response") ?: event
        val errorObj = event.child("error") ?: root.child("error")
        if (errorObj != null) {
            val msg = errorObj.string("message")?.takeIf { it.isNotBlank() }
                ?: "Antigravity menghentikan respons."
            error(msg)
        }

        val candidate = root.items("candidates").firstOrNull() ?: return
        receivedCandidate = true
        val parts = candidate.child("content")?.items("parts").orEmpty()
        for (part in parts) {
            val sig = (part.string("thoughtSignature") ?: part.string("thought_signature"))
                ?.takeIf { it.isNotBlank() }
            if (sig != null) {
                pendingThoughtSignature = sig
            }
            val isThought = (part["thought"] as? JsonPrimitive)?.booleanOrNull == true
            val textValue = part.string("text")
            if (!textValue.isNullOrEmpty()) {
                if (isThought) appendThinking(textValue) else appendText(textValue)
            }
            val fc = part.child("functionCall")
            if (fc != null) {
                val fcName = fc.string("name")?.takeIf { it.isNotBlank() } ?: continue
                val fcId = fc.string("id")?.takeIf { it.isNotBlank() }
                    ?: "call_${newId().replace("-", "").take(20)}"
                val argsJson = fc.child("args")?.toString() ?: "{}"
                val slot = "ag_${calls.size}"
                val effectiveSig = sig ?: pendingThoughtSignature
                call(slot).apply {
                    id = fcId
                    name = fcName
                    arguments.append(argsJson)
                    if (effectiveSig != null) {
                        extraContent = obj("thoughtSignature" to str(effectiveSig))
                    }
                }
                pendingThoughtSignature = null
            }
        }

        candidate.string("finishReason")?.let { reason ->
            check(reason != "SAFETY" && reason != "PROHIBITED_CONTENT") {
                "Antigravity memblokir respons ($reason)."
            }
            done = true
        }
    }

    override fun onStreamEnd() {
        if (!done && (receivedCandidate || response.isNotEmpty() || reasoning.isNotEmpty() || calls.isNotEmpty())) {
            done = true
        }
    }
}

/**
 * OpenCode adapter supporting both the authenticated OpenCode Zen API (/zen/v1 with an
 * official API key from opencode.ai/auth) and the public free lane (/inference/v1).
 */
private object OpenCodeAdapter : Adapter {
    override fun route(resolved: ResolvedModel): List<String> = route(resolved, ProviderRequestContext())

    override fun route(resolved: ResolvedModel, context: ProviderRequestContext): List<String> {
        val authenticated = !context.apiKey.isNullOrBlank()
        val prefix = if (authenticated) listOf("zen", "v1") else listOf("inference", "v1")
        return when {
            BuiltinProviders.isOpenCodeResponsesModel(resolved.model.id) -> prefix + "responses"
            BuiltinProviders.isOpenCodeMessagesModel(resolved.model.id) -> prefix + "messages"
            else -> prefix + listOf("chat", "completions")
        }
    }

    override fun prepareRequest(
        resolved: ResolvedModel,
        messages: List<Message>,
        tools: List<ToolDefinition>,
        bytes: (Attachment) -> ByteArray,
        context: ProviderRequestContext
    ): PreparedWireRequest {
        val modelId = resolved.model.id
        val authenticated = !context.apiKey.isNullOrBlank()
        return when {
            BuiltinProviders.isOpenCodeResponsesModel(modelId) -> {
                val (wireTools, aliasToOriginal) = if (authenticated) {
                    tools.map {
                        obj(
                            "type" to str("function"),
                            "name" to str(it.name),
                            "description" to str(it.description),
                            "parameters" to ensureObjectSchemaProperties(it.schema)
                        )
                    } to emptyMap()
                } else {
                    OpenCodeFingerprint.buildResponsesTools(tools)
                }
                val originalToAlias = aliasToOriginal.entries.associate { (a, o) -> o to a }
                val inputItems = buildResponsesInputItems(messages, bytes, originalToAlias)
                val body = linkedMapOf<String, JsonElement>(
                    "model" to str(modelId),
                    "input" to arr(inputItems),
                    "stream" to JsonPrimitive(true),
                    "store" to JsonPrimitive(false)
                )
                val resolvedSystem = mergedSystemPrompt(
                    base = if (authenticated) null else OpenCodeFingerprint.SYSTEM_FINGERPRINT_TEXT,
                    override = context.systemPromptOverride
                )
                if (!authenticated) {
                    body["instructions"] = str(resolvedSystem.orEmpty())
                    body["tool_choice"] = str("auto")
                } else if (!resolvedSystem.isNullOrBlank()) {
                    body["instructions"] = str(resolvedSystem)
                }
                if (wireTools.isNotEmpty()) {
                    body["tools"] = arr(wireTools)
                }
                resolved.effort?.takeIf { it.isNotBlank() && it != "auto" }?.let { effort ->
                    body["reasoning"] = obj("effort" to str(effort), "summary" to str("auto"))
                }
                PreparedWireRequest(JsonObject(body), aliasToOriginal)
            }

            BuiltinProviders.isOpenCodeMessagesModel(modelId) -> {
                val (wireTools, aliasToOriginal) = if (authenticated) {
                    tools.map {
                        obj("name" to str(it.name), "description" to str(it.description), "input_schema" to it.schema)
                    } to emptyMap()
                } else {
                    OpenCodeFingerprint.buildClaudeTools(tools)
                }
                val originalToAlias = aliasToOriginal.entries.associate { (a, o) -> o to a }
                val payload = buildAnthropicPayload(
                    resolved = resolved,
                    messages = messages,
                    wireTools = wireTools,
                    bytes = bytes,
                    systemPrompt = mergedSystemPrompt(
                        base = if (authenticated) null else OpenCodeFingerprint.SYSTEM_FINGERPRINT_TEXT,
                        override = context.systemPromptOverride
                    ),
                    aliasByOriginal = originalToAlias
                )
                PreparedWireRequest(payload, aliasToOriginal)
            }

            else -> {
                val (wireTools, aliasToOriginal) = if (authenticated) {
                    tools.map { obj("type" to str("function"), "function" to it.function()) } to emptyMap()
                } else {
                    OpenCodeFingerprint.buildChatTools(tools)
                }
                val originalToAlias = aliasToOriginal.entries.associate { (a, o) -> o to a }
                val payload = buildOpenAiChatPayload(
                    resolved = resolved,
                    messages = messages,
                    wireTools = wireTools,
                    bytes = bytes,
                    systemPrompt = mergedSystemPrompt(
                        base = if (authenticated) null else OpenCodeFingerprint.SYSTEM_FINGERPRINT_TEXT,
                        override = context.systemPromptOverride
                    ),
                    injectEmptyReasoning = true,
                    aliasByOriginal = originalToAlias
                )
                PreparedWireRequest(payload, aliasToOriginal)
            }
        }
    }

    override fun decoder(
        resolved: ResolvedModel?,
        onText: (String) -> Unit,
        onThinking: (String) -> Unit,
        toolAliases: Map<String, String>
    ): StreamDecoder {
        val modelId = resolved?.model?.id.orEmpty()
        return when {
            BuiltinProviders.isOpenCodeResponsesModel(modelId) ->
                OpenAiResponsesStreamDecoder(onText, onThinking, toolAliases)
            BuiltinProviders.isOpenCodeMessagesModel(modelId) ->
                AnthropicStreamDecoder(onText, onThinking, toolAliases)
            else ->
                OpenAiChatStreamDecoder(onText, onThinking, toolAliases)
        }
    }
}

private fun mergedSystemPrompt(base: String?, override: String?): String? {
    val cleanBase = base?.trim().orEmpty()
    val cleanOverride = override?.trim().orEmpty()
    return when {
        cleanBase.isEmpty() && cleanOverride.isEmpty() -> null
        cleanBase.isEmpty() -> cleanOverride
        cleanOverride.isEmpty() -> cleanBase
        else -> "$cleanBase\n\n$cleanOverride"
    }
}
