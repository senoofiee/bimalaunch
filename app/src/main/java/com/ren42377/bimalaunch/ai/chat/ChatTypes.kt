package com.ren42377.bimalaunch.ai.chat

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.util.UUID

internal val chatJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

internal fun newId(): String = UUID.randomUUID().toString()

enum class ProviderAuthType { ApiKey, OAuth, None }

@Serializable
enum class Protocol(
    val label: String,
    val defaultUrl: String,
    val defaultEffortSpec: String,
    val authType: ProviderAuthType
) {
    OpenAiCompatible(
        label = "OpenAI Compatible",
        defaultUrl = "https://api.openai.com/v1",
        defaultEffortSpec = "reasoning_effort",
        authType = ProviderAuthType.ApiKey
    ),
    AnthropicCompatible(
        label = "Anthropic Compatible",
        defaultUrl = "https://api.anthropic.com/v1",
        defaultEffortSpec = "output_config.effort",
        authType = ProviderAuthType.ApiKey
    ),
    Codex(
        label = "OpenAI Codex",
        defaultUrl = "https://chatgpt.com/backend-api/codex",
        defaultEffortSpec = "reasoning.effort",
        authType = ProviderAuthType.OAuth
    ),
    Antigravity(
        label = "Antigravity",
        defaultUrl = "https://daily-cloudcode-pa.googleapis.com",
        defaultEffortSpec = "thinkingLevel",
        authType = ProviderAuthType.OAuth
    ),
    OpenCode(
        label = "OpenCode Free",
        defaultUrl = "https://opencode.ai",
        defaultEffortSpec = "reasoning_effort",
        authType = ProviderAuthType.None
    )
}

@Serializable
data class OAuthTokenBundle(
    val accessToken: String,
    val refreshToken: String? = null,
    val idToken: String? = null,
    val expiresAtMillis: Long = 0L,
    val lastRefreshAtMillis: Long = 0L,
    val email: String? = null,
    val accountId: String? = null,
    val planType: String? = null,
    val projectId: String? = null
)

data class ProviderRequestContext(
    val apiKey: String? = null,
    val oauth: OAuthTokenBundle? = null,
    val conversationId: String = "default",
    val systemPromptOverride: String? = null
)

@Serializable
data class ModelConfig(
    val id: String,
    val supportsImages: Boolean = false,
    val supportsTools: Boolean = false,
    val supportsWebSearch: Boolean = false,
    val efforts: List<String> = emptyList(),
    val defaultEffort: String? = null,
    val effortRequestSpec: String = ""
) {
    fun effectiveEffort(selected: String?): String? {
        if (efforts.isEmpty()) return null
        if (selected != null && selected in efforts) return selected
        if (defaultEffort != null && defaultEffort in efforts) return defaultEffort
        return efforts.first()
    }
}

@Serializable
data class ProviderConfig(
    val id: String = newId(),
    val label: String,
    val protocol: Protocol,
    val baseUrl: String,
    val models: List<ModelConfig> = emptyList(),
    val accountEmail: String? = null,
    val accountId: String? = null,
    val planType: String? = null,
    val projectId: String? = null
)

data class ResolvedModel(
    val provider: ProviderConfig,
    val model: ModelConfig,
    val effort: String?
)

@Serializable
data class Attachment(val id: String, val name: String, val mime: String, val size: Int)

@Serializable
enum class Role { User, Assistant, Tool }

@Serializable
data class ToolCall(
    val id: String,
    val name: String,
    val arguments: JsonObject,
    val providerId: String? = null,
    val extraContent: JsonObject? = null
)

@Serializable
sealed interface MessageSegment {
    @Serializable
    @SerialName("thinking")
    data class Thinking(
        val text: String,
        val millis: Long = 0L,
        val done: Boolean = true
    ) : MessageSegment

    @Serializable
    @SerialName("tool")
    data class Tool(
        val name: String,
        val argument: String = "",
        val running: Boolean = false,
        val ok: Boolean = true
    ) : MessageSegment

    @Serializable
    @SerialName("prose")
    data class Prose(
        val text: String
    ) : MessageSegment

    @Serializable
    @SerialName("error")
    data class Error(
        val message: String,
        val retryable: Boolean = true
    ) : MessageSegment
}

@Serializable
data class Message(
    val role: Role,
    val text: String = "",
    val thinking: String = "",
    val reasoningField: String? = null,
    val attachments: List<Attachment> = emptyList(),
    val calls: List<ToolCall> = emptyList(),
    val resultFor: ToolCall? = null,
    val nativeParts: List<JsonObject> = emptyList(),
    val segments: List<MessageSegment> = emptyList(),
    val isError: Boolean = false,
    val id: String = newId()
) {
    val displaySegments: List<MessageSegment>
        get() = if (segments.isNotEmpty()) {
            segments
        } else {
            buildList {
                if (thinking.isNotBlank()) add(MessageSegment.Thinking(thinking, done = true))
                if (text.isNotBlank()) add(MessageSegment.Prose(text))
            }
        }
}

@Serializable
data class Conversation(
    val id: String = newId(),
    val providerId: String,
    val modelId: String,
    val effort: String? = null,
    val title: String = "Percakapan baru",
    val messages: List<Message> = emptyList()
)

@Serializable
data class ChatState(
    val providers: List<ProviderConfig> = emptyList(),
    val conversations: List<Conversation> = emptyList(),
    val selectedId: String? = null,
    val operationResults: Map<String, String> = emptyMap(),
    val defaultProviderSeeded: Boolean = false
) {
    fun resolve(providerId: String, modelId: String, requestedEffort: String?): ResolvedModel? {
        val provider = providers.find { it.id == providerId }
            ?: providers.firstOrNull { it.models.isNotEmpty() }
            ?: return null
        val model = provider.models.find { it.id == modelId }
            ?: provider.models.firstOrNull()
            ?: return null
        return ResolvedModel(provider, model, model.effectiveEffort(requestedEffort))
    }

    fun resolve(conversation: Conversation?): ResolvedModel? {
        if (conversation != null) {
            resolve(conversation.providerId, conversation.modelId, conversation.effort)?.let { return it }
        }
        val firstProvider = providers.firstOrNull { it.models.isNotEmpty() } ?: return null
        val firstModel = firstProvider.models.first()
        return ResolvedModel(firstProvider, firstModel, firstModel.effectiveEffort(null))
    }
}
