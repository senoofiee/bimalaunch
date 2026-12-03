package com.ren42377.bimalaunch.ai.auto

import com.ren42377.bimalaunch.ai.chat.ChatState
import com.ren42377.bimalaunch.ai.chat.ModelConfig
import com.ren42377.bimalaunch.ai.chat.Protocol
import com.ren42377.bimalaunch.ai.chat.ProviderConfig
import com.ren42377.bimalaunch.ai.chat.ResolvedModel
import com.ren42377.bimalaunch.ai.chat.effortLabel

/**
 * Execution strategies supported by the Auto exam runner.
 */
enum class AutoMode(
    val id: String,
    val displayName: String
) {
    STABLE("stable", "Stable"),
    BALANCE("balance", "Balance"),
    FAST("fast", "Fast");

    fun isAvailable(safeMode: Boolean): Boolean = !safeMode || this != FAST

    companion object {
        fun fromId(value: String?): AutoMode {
            return entries.firstOrNull { it.id == value } ?: STABLE
        }
    }
}

/**
 * On-device inference backend used by [AutoModelDetector].
 */
enum class AutoRuntime(
    val id: String,
    val displayName: String
) {
    CPU("cpu", "CPU"),
    GPU("gpu", "GPU");

    companion object {
        fun fromId(value: String?): AutoRuntime {
            return entries.firstOrNull { it.id == value } ?: CPU
        }
    }
}

/**
 * Immutable detector runtime settings passed to [AutoModelDetector].
 */
data class AutoDetectorConfig(
    val assetPath: String = DEFAULT_MODEL_ASSET,
    val runtime: AutoRuntime = AutoRuntime.CPU,
    val cpuThreads: Int = DEFAULT_CPU_THREADS
) {
    fun normalized(): AutoDetectorConfig {
        return copy(cpuThreads = normalizeThreads(cpuThreads))
    }

    companion object {
        const val DEFAULT_MODEL_ASSET = "auto/auto_v2_f16.tflite"
        const val DEFAULT_CPU_THREADS = 2
        val threadOptions = listOf(1, 2, 4, 6, 8)

        fun availableThreadOptions(
            availableProcessors: Int = Runtime.getRuntime().availableProcessors()
        ): List<Int> {
            val cores = availableProcessors.coerceAtLeast(1)
            return threadOptions.filter { it <= cores }.ifEmpty { listOf(1) }
        }

        fun normalizeThreads(
            value: Int,
            availableProcessors: Int = Runtime.getRuntime().availableProcessors()
        ): Int {
            val available = availableThreadOptions(availableProcessors)
            if (value in available) return value
            return if (DEFAULT_CPU_THREADS in available) DEFAULT_CPU_THREADS else available.first()
        }
    }
}

/**
 * Pointer to a configured provider and model entry inside [ChatState].
 */
data class AutoModelRef(
    val providerId: String = "",
    val modelId: String = "",
    val effort: String? = null
) {
    val isSpecified: Boolean
        get() = providerId.isNotBlank() && modelId.isNotBlank()
}

/**
 * Persistent user settings for Auto execution and TFLite UI detection.
 */
data class AutoSettings(
    val mode: AutoMode = AutoMode.STABLE,
    val runtime: AutoRuntime = AutoRuntime.CPU,
    val cpuThreads: Int = AutoDetectorConfig.DEFAULT_CPU_THREADS,
    val visionModel: AutoModelRef = AutoModelRef(),
    val answerModel: AutoModelRef = AutoModelRef()
) {
    fun detectorConfig(): AutoDetectorConfig {
        return AutoDetectorConfig(
            runtime = runtime,
            cpuThreads = cpuThreads
        ).normalized()
    }
}

/**
 * Selected provider and model pair ready for Auto inference.
 */
data class AutoModelOption(
    val provider: ProviderConfig,
    val model: ModelConfig,
    val effort: String? = null
) {
    fun toRef(): AutoModelRef = AutoModelRef(
        providerId = provider.id,
        modelId = model.id,
        effort = effort
    )

    fun toResolvedModel(conversationEffort: String? = null): ResolvedModel {
        return ResolvedModel(
            provider = provider,
            model = model,
            effort = model.effectiveEffort(effort ?: conversationEffort)
        )
    }

    fun displayLabel(): String {
        val activeEffort = effort?.takeIf { it.isNotBlank() && model.efforts.size >= 2 }
        val badge = activeEffort?.let(::effortLabel)
        return if (badge != null) "${model.id} ($badge)" else model.id
    }
}

/**
 * Resolves eligible Vision and Answer models from dynamic user-configured providers.
 */
object AutoModelResolver {
    fun availableVisionModels(
        chatState: ChatState,
        hasCredentials: (ProviderConfig) -> Boolean
    ): List<AutoModelOption> {
        return buildList {
            for (provider in chatState.providers) {
                if (!hasCredentials(provider)) continue
                for (model in provider.models) {
                    if (model.supportsImages) {
                        add(AutoModelOption(provider, model))
                    }
                }
            }
        }
    }

    fun availableAnswerModels(
        chatState: ChatState,
        hasCredentials: (ProviderConfig) -> Boolean
    ): List<AutoModelOption> {
        return buildList {
            for (provider in chatState.providers) {
                if (!hasCredentials(provider)) continue
                for (model in provider.models) {
                    add(AutoModelOption(provider, model))
                }
            }
        }
    }

    fun resolveVisionModel(
        preferred: AutoModelRef,
        chatState: ChatState,
        hasCredentials: (ProviderConfig) -> Boolean
    ): AutoModelOption? = resolveModelOption(
        options = availableVisionModels(chatState, hasCredentials),
        preferred = preferred,
        chatState = chatState
    )

    fun resolveAnswerModel(
        preferred: AutoModelRef,
        chatState: ChatState,
        hasCredentials: (ProviderConfig) -> Boolean
    ): AutoModelOption? = resolveModelOption(
        options = availableAnswerModels(chatState, hasCredentials),
        preferred = preferred,
        chatState = chatState
    )

    private fun resolveModelOption(
        options: List<AutoModelOption>,
        preferred: AutoModelRef,
        chatState: ChatState
    ): AutoModelOption? {
        if (options.isEmpty()) return null
        if (preferred.isSpecified) {
            options.firstOrNull {
                it.provider.id == preferred.providerId && it.model.id == preferred.modelId
            }?.let { match ->
                return match.copy(effort = match.model.effectiveEffort(preferred.effort))
            }
        }
        val activeConv = chatState.conversations.find { it.id == chatState.selectedId }
        if (activeConv != null) {
            options.firstOrNull {
                it.provider.id == activeConv.providerId && it.model.id == activeConv.modelId
            }?.let { match ->
                return match.copy(effort = match.model.effectiveEffort(activeConv.effort))
            }
        }
        val fallback = options.first()
        return fallback.copy(effort = fallback.model.effectiveEffort(null))
    }
}

/**
 * Auto is only enabled when at least one configured non-OpenCode provider
 * has valid credentials and at least one model available.
 */
fun isAutoFeatureActive(
    providers: List<ProviderConfig>,
    hasCredentials: (ProviderConfig) -> Boolean
): Boolean {
    return providers.any { provider ->
        provider.protocol != Protocol.OpenCode &&
            provider.models.isNotEmpty() &&
            hasCredentials(provider)
    }
}
