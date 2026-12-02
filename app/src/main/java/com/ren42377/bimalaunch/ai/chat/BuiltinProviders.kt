package com.ren42377.bimalaunch.ai.chat

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import okhttp3.CipherSuite
import okhttp3.ConnectionSpec
import okhttp3.TlsVersion
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale

internal object BuiltinProviders {
    // OpenAI Codex CLI 0.167.1 identity (required by GPT-6.2+ on backend-api/codex).
    const val CODEX_CLI_VERSION = "0.167.1"
    const val CODEX_USER_AGENT = "codex_cli_rs/$CODEX_CLI_VERSION"
    const val CODEX_ORIGINATOR = "codex_cli_rs"
    const val CODEX_DEFAULT_INSTRUCTIONS =
        "You are Codex, a helpful AI assistant. Respond clearly, concisely, and accurately to the user's request."

    private val CODEX_RESPONSES_LITE_MODELS = setOf(
        "gpt-6.2-sol",
        "gpt-6.1-sol",
        "gpt-6.1-terra",
        "gpt-6-sol",
        "gpt-6-luna"
    )

    // Antigravity Hub Desktop 2.33.0 identity (macOS arm64 fingerprint).
    const val ANTIGRAVITY_IDE_VERSION = "2.33.0"
    const val ANTIGRAVITY_USER_AGENT = "antigravity/hub/$ANTIGRAVITY_IDE_VERSION darwin/arm64"
    const val ANTIGRAVITY_CONTROL_URL = "https://cloudcode-pa.googleapis.com"
    const val ANTIGRAVITY_DEFAULT_SYSTEM =
        "You are Antigravity Agent, a powerful agentic AI coding assistant designed by the Google engineering team.\n" +
            "You are pair programming with a USER to solve their coding task. The task may require creating a new codebase, modifying or debugging an existing codebase, or simply answering a question.\n" +
            "The USER will send you requests, which you must always prioritize addressing. User requests are enclosed within <USER_REQUEST> tags."

    const val ANTIGRAVITY_THOUGHT_SIGNATURE =
        "EuwGCukGAXLI2nxwZIq54WWSoL/YN0P3TsDZ7zRnLi8g0S4aVr2HUGxvaHKySuY6HAVzcE0GPGjX" +
            "rytLIldxthSvfxgUlJh6Qa9Z+Oj5QZBlYdg6HaJ6yuY5R7waE6rdwBsRf7Ft2j3DJ9rMi9qhWFqA" +
            "pewYtPhls3VHtuvND3l8Rm09+lbAXQs6KKWEWrxNLKTBkfpMgXhRERc/TQRMZu1twAablm6/Zk1t" +
            "sYRvfWKLsNbeKF+CCojJdXJKvnR/8Ouuoa+Y2Ti20hcW7aZIIjZDFYPU//k6Ybmhg69J/imbFai2" +
            "ckhfLaisqdDkdoIiBJScTOUvYqP6AE9d4MsydSC+UlhIMk4hoP76R8vUSCZRMkjOaDXstf/QoVZK" +
            "bt94wyRZgAJ1G0BqI8L5ow86kLpA4wJEtxsRGymOE4bKUvApveBakYDNM9APkf+LbtbzWSseGjoZ" +
            "cSlycF9iN8Q2XNYKRrHbv3Lr5Y8JjdH/5y/6SHkNehTEZugaeGnSPSyCTWto1kQgHpxdWmhkLfJG" +
            "NUGLmue7Mesj4TSms4J33mRpYVhNB/J333FCqIP0hr/E7BkkjEn7yZ4X7SQlh+xKPurapsnHRwiK" +
            "mtsilmEFrnTE9iQr+pMr6M29qqFNv1tr5yumbaJw8JW9sB15tNsRv+dW6BjNanbsKz7HCgKUBc8t" +
            "Gy+7YuhXzAfViyRefcjK7eZW0Fbyt7AbybJTKz78W8NH7ye6LAwzOebXpeZ4D43fNIt8bKh26qgd" +
            "uSQv/7o+pAflkuqHZ99YWgHQ8h8OkZFi3eOiSYjsjhdZ/czWOdoPI/OnqIldzMPF5YlrKBLFX8Vh" +
            "RKVmqgsmWf5PHGulHhMkVlS+XG2UIseGy69ARa93D78Gsa+1n1kJr7EEB7Rh+27vUMxVYLdz1yMS" +
            "vE5nalTAlg/ZeG8+XQ0cHuAI3KbQpHW2Q++RdXfm5JzD5WdJZUU+Zn8t8UUn85BH4RxZLeE0qJik" +
            "gSsKoYVBc6YhiMjhPgkR95ReimY4Z0xCJdRo1gjexOFeODZMpQF6Yxnoic7IrdgsFA3iePTbFnPp" +
            "3IAM1fAThWhXJUn3QInUOTd5o1qmTmn6REbL15g/JQNl+dqUoPkhleeb2V3kjqp1okmO3wMZbPkn" +
            "R3S1LZNmlS72/iBQUm+n2b/RCn4PjmM2"

    // OpenCode v2 CLI identity (/inference/v1 free tier).
    const val OPENCODE_USER_AGENT = "opencode/latest/2.0.26/cli"
    const val OPENCODE_CLIENT = "cli"
    const val OPENCODE_MODELS_URL = "https://opencode.ai/zen/v1/models"

    private val OPENCODE_RESPONSES_MODELS = setOf(
        "muse-spark-1.2-contributor-free",
        "muse-spark-1.3-contributor-free"
    )
    private val OPENCODE_MESSAGES_MODELS = setOf("union-alpha")

    fun defaultModelsFor(protocol: Protocol): List<ModelConfig> = when (protocol) {
        Protocol.Codex -> defaultCodexModels()
        Protocol.Antigravity -> defaultAntigravityModels()
        Protocol.OpenCode -> defaultOpenCodeModels()
        Protocol.OpenAiCompatible, Protocol.AnthropicCompatible -> emptyList()
    }

    fun defaultCodexModels(): List<ModelConfig> = listOf(
        codexModel("gpt-6.2-sol"),
        codexModel("gpt-6.2-astra"),
        codexModel("gpt-6.1-sol"),
        codexModel("gpt-6.1-terra"),
        codexModel("gpt-6-sol"),
        codexModel("gpt-6-luna"),
        codexModel("gpt-5.6-sol"),
        codexModel("gpt-5.6-terra"),
        codexModel("gpt-5.6-luna")
    )

    private fun codexModel(id: String) = ModelConfig(
        id = id,
        supportsImages = true,
        supportsTools = true,
        supportsWebSearch = true,
        efforts = listOf("low", "medium", "high", "xhigh", "max"),
        defaultEffort = "medium",
        effortRequestSpec = "reasoning.effort"
    )

    fun isCodexResponsesLite(modelId: String): Boolean {
        val clean = stripCodexModifiers(modelId)
        return clean in CODEX_RESPONSES_LITE_MODELS
    }

    fun stripCodexModifiers(modelId: String): String {
        val noBracket = modelId.trim().replace(Regex("\\[1m\\]$", RegexOption.IGNORE_CASE), "")
        val noParen = noBracket.replace(Regex("\\([^()]+\\)\\s*$"), "")
        return noParen.removeSuffix("-review").trim()
    }

    fun normalizeCodexEffort(modelId: String, requested: String?): String {
        val lite = isCodexResponsesLite(modelId)
        val raw = requested?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotEmpty() }
            ?: return if (lite) "medium" else "low"
        if (lite && (raw == "none" || raw == "minimal")) return "low"
        return when (raw) {
            "none", "minimal", "low", "medium", "high", "xhigh", "max" -> raw
            else -> if (lite) "medium" else "low"
        }
    }

    fun parseCodexModels(root: JsonObject): List<DiscoveredModel> {
        val entries = root.items("models").ifEmpty { root.items("data") }
        val discovered = linkedMapOf<String, DiscoveredModel>()
        for (item in entries) {
            val id = (item.string("slug") ?: item.string("id"))?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val lower = id.lowercase(Locale.US)
            if (lower.contains("image") || lower == "transcribe" || lower.contains("tts")) continue
            val title = item.string("display_name") ?: item.string("name") ?: id
            val efforts = extractCodexEfforts(item).ifEmpty { listOf("low", "medium", "high", "xhigh", "max") }
            discovered[id] = DiscoveredModel(
                id = id,
                title = title,
                detectedEfforts = efforts,
                suggestedEffortSpec = "reasoning.effort",
                supportsImagesHint = true,
                supportsToolsHint = true
            )
        }
        for (curated in defaultCodexModels()) {
            discovered.putIfAbsent(
                curated.id,
                DiscoveredModel(
                    id = curated.id,
                    title = curated.id,
                    detectedEfforts = curated.efforts,
                    suggestedEffortSpec = curated.effortRequestSpec,
                    supportsImagesHint = curated.supportsImages,
                    supportsToolsHint = curated.supportsTools
                )
            )
        }
        return discovered.values.toList()
    }

    private fun extractCodexEfforts(item: JsonObject): List<String> {
        val raw = item["supported_reasoning_levels"] as? JsonArray ?: return emptyList()
        val parsed = raw.mapNotNull { entry ->
            when (entry) {
                is JsonPrimitive -> entry.contentOrNull
                is JsonObject -> entry.string("effort") ?: entry.string("level")
                else -> null
            }
        }
        return sortEfforts(parsed)
    }

    fun defaultAntigravityModels(): List<ModelConfig> = listOf(
        agModel("gemini-4-hydrogen", listOf("low", "medium", "high", "xhigh"), "high"),
        agModel("gemini-4-carbon", listOf("low", "medium", "high"), "high"),
        agModel("gemini-4-argon", listOf("low", "medium", "high"), "high"),
        agModel("gemini-4-neon", listOf("low", "medium", "high", "xhigh"), "high"),
        agModel("gemini-3.8-flash", listOf("low", "medium", "high"), "medium"),
        agModel("gemini-3.7-flash", listOf("low", "medium", "high"), "medium"),
        agModel("gemini-3.6-flash", listOf("low", "medium", "high"), "medium"),
        agModel("gemini-3.1-pro", listOf("low", "high"), "high"),
        agModel("claude-sonnet-5-5", listOf("low", "medium", "high", "max"), "medium"),
        agModel("claude-opus-5-5", listOf("low", "medium", "high", "max"), "medium"),
        agModel("claude-sonnet-4-6", listOf("low", "medium", "high", "max"), "medium"),
        agModel("claude-opus-4-6-thinking", listOf("low", "medium", "high", "max"), "medium"),
        ModelConfig(
            id = "gpt-oss-120b-medium",
            supportsImages = false,
            supportsTools = true,
            supportsWebSearch = true,
            efforts = emptyList(),
            defaultEffort = null,
            effortRequestSpec = "thinkingLevel"
        )
    )

    private fun agModel(id: String, efforts: List<String>, defaultEffort: String) = ModelConfig(
        id = id,
        supportsImages = true,
        supportsTools = true,
        supportsWebSearch = true,
        efforts = efforts,
        defaultEffort = defaultEffort,
        effortRequestSpec = "thinkingLevel"
    )

    data class AntigravityResolvedModel(
        val wireId: String,
        val thinkingLevel: String?,
        val useThinkingBudget: Boolean,
        val isGemini4: Boolean
    )

    fun resolveAntigravityWireModel(modelId: String, requestedEffort: String?): AntigravityResolvedModel {
        val trimmed = modelId.trim()
        val parenMatch = Regex("^(.*)\\(([^()]+)\\)\\s*$").matchEntire(trimmed)
        val rawBase = parenMatch?.groupValues?.get(1)?.trim() ?: trimmed
        val parenLevel = parenMatch?.groupValues?.get(2)?.trim()?.lowercase(Locale.US)
        val effort = (requestedEffort ?: parenLevel)?.trim()?.lowercase(Locale.US)
        val lower = rawBase.lowercase(Locale.US)

        val isGemini4 = lower.startsWith("gemini-4-")

        fun clamp(target: String?, allowed: List<String>, fallback: String): String {
            val e = target ?: fallback
            if (e in allowed) return e
            if (e == "max" && "xhigh" in allowed) return "xhigh"
            if ((e == "max" || e == "xhigh") && "high" in allowed) return "high"
            if ((e == "none" || e == "minimal") && "low" in allowed) return "low"
            return fallback
        }

        return when (lower) {
            "gemini-4-hydrogen" -> {
                val lvl = clamp(effort, listOf("low", "medium", "high", "xhigh"), "high")
                AntigravityResolvedModel("gemini-4-hydrogen-$lvl", lvl, useThinkingBudget = false, isGemini4 = true)
            }
            "gemini-4-neon" -> {
                val lvl = clamp(effort, listOf("low", "medium", "high", "xhigh"), "high")
                AntigravityResolvedModel("gemini-4-neon-$lvl", lvl, useThinkingBudget = false, isGemini4 = true)
            }
            "gemini-4-carbon" -> {
                val lvl = clamp(effort, listOf("low", "medium", "high"), "high")
                AntigravityResolvedModel("gemini-4-carbon-$lvl", lvl, useThinkingBudget = false, isGemini4 = true)
            }
            "gemini-4-argon" -> {
                val lvl = clamp(effort, listOf("low", "medium", "high"), "high")
                AntigravityResolvedModel("gemini-4-argon-$lvl", lvl, useThinkingBudget = false, isGemini4 = true)
            }
            "gemini-3.8-flash" -> {
                val lvl = clamp(effort, listOf("low", "medium", "high"), "medium")
                AntigravityResolvedModel("gemini-3.8-flash-$lvl", lvl, useThinkingBudget = false, isGemini4 = false)
            }
            "gemini-3.7-flash" -> {
                val lvl = clamp(effort, listOf("low", "medium", "high"), "medium")
                AntigravityResolvedModel("gemini-3.7-flash-tiered", lvl, useThinkingBudget = false, isGemini4 = false)
            }
            "gemini-3.6-flash" -> {
                val lvl = clamp(effort, listOf("low", "medium", "high"), "medium")
                AntigravityResolvedModel("gemini-3.6-flash-tiered", lvl, useThinkingBudget = false, isGemini4 = false)
            }
            "gemini-3.1-pro" -> {
                val lvl = clamp(effort, listOf("low", "high"), "high")
                val wire = if (lvl == "low") "gemini-3.1-pro-low" else "gemini-pro-agent"
                AntigravityResolvedModel(wire, lvl, useThinkingBudget = false, isGemini4 = false)
            }
            "gemini-3.1-pro-high" -> {
                AntigravityResolvedModel("gemini-pro-agent", "high", useThinkingBudget = false, isGemini4 = false)
            }
            "claude-sonnet-5-5" -> {
                val lvl = clamp(effort, listOf("low", "medium", "high", "max"), "medium")
                AntigravityResolvedModel("claude-sonnet-5-5-$lvl", lvl, useThinkingBudget = false, isGemini4 = false)
            }
            "claude-opus-5-5" -> {
                val lvl = clamp(effort, listOf("low", "medium", "high", "max"), "medium")
                AntigravityResolvedModel("claude-opus-5-5-$lvl", lvl, useThinkingBudget = false, isGemini4 = false)
            }
            "claude-sonnet-4-6", "claude-opus-4-6-thinking" -> {
                val lvl = clamp(effort, listOf("low", "medium", "high", "max"), "medium")
                AntigravityResolvedModel(rawBase, lvl, useThinkingBudget = true, isGemini4 = false)
            }
            "gpt-oss-120b-medium", "gpt-oss-120b" -> {
                AntigravityResolvedModel("gpt-oss-120b-medium", null, useThinkingBudget = false, isGemini4 = false)
            }
            else -> {
                val suffixLevel = splitEffortSuffix(rawBase)?.second
                val finalLevel = effort ?: suffixLevel
                val isClaudeBudget = lower.contains("claude") && (lower.contains("4-6") || lower.contains("4.6"))
                AntigravityResolvedModel(
                    wireId = rawBase,
                    thinkingLevel = finalLevel,
                    useThinkingBudget = isClaudeBudget,
                    isGemini4 = isGemini4
                )
            }
        }
    }

    fun parseAntigravityModels(root: JsonObject): List<DiscoveredModel> {
        val modelsObj = root.child("models") ?: return defaultAntigravityModels().map { it.toDiscovered() }
        val rawIds = mutableListOf<JsonObject>()
        val retired = setOf(
            "gemini-2.5-pro", "gemini-2.5-flash", "gemini-2.5-flash-lite",
            "gemini-2.0-flash", "gemini-2.0-flash-lite", "gemini-1.5-pro", "gemini-1.5-flash"
        )
        for ((key, value) in modelsObj) {
            val info = value as? JsonObject ?: continue
            if (info["isInternal"]?.jsonPrimitiveOrNull()?.booleanOrNull == true) continue
            val lower = key.lowercase(Locale.US)
            if (lower in retired || lower.contains("image") || lower.contains("embedding") || lower.contains("tts")) {
                continue
            }
            val display = info.string("displayName") ?: key
            rawIds += obj("id" to str(key), "name" to str(display))
        }
        if (rawIds.isEmpty()) return defaultAntigravityModels().map { it.toDiscovered() }
        val collapsed = collapseDiscoveredModels(rawIds, Protocol.Antigravity).map { item ->
            item.copy(
                suggestedEffortSpec = "thinkingLevel",
                supportsImagesHint = !item.id.startsWith("gpt-oss"),
                supportsToolsHint = true
            )
        }
        val merged = linkedMapOf<String, DiscoveredModel>()
        for (item in collapsed) merged[item.id] = item
        for (curated in defaultAntigravityModels()) {
            merged.putIfAbsent(curated.id, curated.toDiscovered())
        }
        return merged.values.toList()
    }

    fun defaultOpenCodeModels(): List<ModelConfig> = listOf(
        ModelConfig(
            id = "deepseek-v4.1-flash-free",
            supportsImages = true,
            supportsTools = true,
            supportsWebSearch = true,
            efforts = listOf("low", "high", "max"),
            defaultEffort = "high",
            effortRequestSpec = "reasoning_effort"
        ),
        ModelConfig(
            id = "mimo-v2.6-flash-free",
            supportsImages = true,
            supportsTools = true,
            supportsWebSearch = true,
            efforts = listOf("low", "medium", "high", "xhigh", "max"),
            defaultEffort = "medium",
            effortRequestSpec = "reasoning_effort"
        ),
        ModelConfig(
            id = "nemotron-3.5-super-vl-free",
            supportsImages = true,
            supportsTools = true,
            supportsWebSearch = true,
            efforts = listOf("low", "medium", "high", "xhigh"),
            defaultEffort = "medium",
            effortRequestSpec = "reasoning_effort"
        ),
        ModelConfig(
            id = "flint-40b-free",
            supportsImages = false,
            supportsTools = true,
            supportsWebSearch = true,
            efforts = listOf("low", "medium", "high", "xhigh", "max"),
            defaultEffort = "medium",
            effortRequestSpec = "reasoning_effort"
        ),
        ModelConfig(
            id = "hy4-flash-free",
            supportsImages = true,
            supportsTools = true,
            supportsWebSearch = true,
            efforts = listOf("high"),
            defaultEffort = "high",
            effortRequestSpec = "reasoning_effort"
        ),
        ModelConfig(
            id = "seaglass-alpha-free",
            supportsImages = false,
            supportsTools = true,
            supportsWebSearch = true,
            efforts = listOf("low", "medium", "high", "xhigh", "max"),
            defaultEffort = "medium",
            effortRequestSpec = "reasoning_effort"
        ),
        ModelConfig(
            id = "big-pickle",
            supportsImages = false,
            supportsTools = true,
            supportsWebSearch = true,
            efforts = emptyList(),
            defaultEffort = null,
            effortRequestSpec = "reasoning_effort"
        ),
        ModelConfig(
            id = "nemotron-3.5-lightning-free",
            supportsImages = false,
            supportsTools = true,
            supportsWebSearch = true,
            efforts = emptyList(),
            defaultEffort = null,
            effortRequestSpec = "reasoning_effort"
        )
    )

    fun isOpenCodeResponsesModel(modelId: String): Boolean {
        val base = modelId.replace(Regex("\\([^()]+\\)\\s*$"), "").trim().lowercase(Locale.US)
        return base in OPENCODE_RESPONSES_MODELS ||
            base.startsWith("muse-spark") ||
            base.startsWith("gpt-5") ||
            base.startsWith("gpt-6") ||
            base.startsWith("grok-")
    }

    fun isOpenCodeMessagesModel(modelId: String): Boolean {
        val base = modelId.replace(Regex("\\([^()]+\\)\\s*$"), "").trim().lowercase(Locale.US)
        return base in OPENCODE_MESSAGES_MODELS || base.startsWith("claude-")
    }

    fun parseOpenCodeFreeModels(root: JsonObject): List<DiscoveredModel> =
        parseOpenCodeCatalog(root, includePaid = false)

    fun parseOpenCodeZenModels(root: JsonObject): List<DiscoveredModel> =
        parseOpenCodeCatalog(root, includePaid = true)

    private fun parseOpenCodeCatalog(root: JsonObject, includePaid: Boolean): List<DiscoveredModel> {
        val items = root.items("data").ifEmpty { root.items("models") }
        val result = mutableListOf<DiscoveredModel>()
        for (item in items) {
            val id = item.string("id")?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val recommendedApi = item.string("recommended_api")?.lowercase(Locale.US)
            if (recommendedApi == "systemone") continue
            val costText = item.child("cost")?.child("text")
            val inputPrice = costText?.child("input")?.get("price")?.jsonPrimitiveOrNull()?.doubleOrNull
            val outputPrice = costText?.child("output")?.get("price")?.jsonPrimitiveOrNull()?.doubleOrNull
            val isZeroCost = inputPrice == 0.0 && outputPrice == 0.0
            val isKnownFree = id.endsWith("-free", ignoreCase = true) || id == "big-pickle" || id == "union-alpha"
            if (!includePaid && !isZeroCost && !isKnownFree) continue

            val title = item.string("name") ?: id
            val inputModalities = (item.child("modalities")?.get("input") as? JsonArray)
                ?.mapNotNull { it.jsonPrimitiveOrNull()?.contentOrNull?.lowercase(Locale.US) }
                .orEmpty()
            val supportsImages = inputModalities.any { it.startsWith("image/") || it == "image" }
            val capabilities = item.child("capabilities")
            val supportsTools = capabilities?.child("tools")?.get("supported")?.jsonPrimitiveOrNull()?.booleanOrNull ?: true
            val rawEfforts = (capabilities?.child("reasoning")?.get("effort") as? JsonArray)
                ?.mapNotNull { it.jsonPrimitiveOrNull()?.contentOrNull?.lowercase(Locale.US) }
                ?.filter { it in STANDARD_EFFORTS }
                .orEmpty()
            val detectedEfforts = sortEfforts(rawEfforts)
            val effortSpec = when {
                isOpenCodeResponsesModel(id) -> "reasoning.effort"
                isOpenCodeMessagesModel(id) -> "output_config.effort"
                else -> "reasoning_effort"
            }
            result += DiscoveredModel(
                id = id,
                title = title,
                detectedEfforts = detectedEfforts,
                suggestedEffortSpec = effortSpec,
                supportsImagesHint = supportsImages,
                supportsToolsHint = supportsTools
            )
        }
        return if (result.isNotEmpty()) result else defaultOpenCodeModels().map { it.toDiscovered() }
    }

    private fun ModelConfig.toDiscovered() = DiscoveredModel(
        id = id,
        title = id,
        detectedEfforts = efforts,
        suggestedEffortSpec = effortRequestSpec,
        supportsImagesHint = supportsImages,
        supportsToolsHint = supportsTools
    )

    private fun JsonElement?.jsonPrimitiveOrNull(): JsonPrimitive? = this as? JsonPrimitive

    // BoringSSL/Bun cipher list accepted by OpenCode v2 free-tier TLS gate.
    fun opencodeConnectionSpec(): ConnectionSpec = ConnectionSpec.Builder(ConnectionSpec.MODERN_TLS)
        .tlsVersions(TlsVersion.TLS_1_3, TlsVersion.TLS_1_2)
        .cipherSuites(
            CipherSuite.TLS_AES_128_GCM_SHA256,
            CipherSuite.TLS_AES_256_GCM_SHA384,
            CipherSuite.TLS_CHACHA20_POLY1305_SHA256,
            CipherSuite.TLS_ECDHE_ECDSA_WITH_AES_128_GCM_SHA256,
            CipherSuite.TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256,
            CipherSuite.TLS_ECDHE_ECDSA_WITH_AES_256_GCM_SHA384,
            CipherSuite.TLS_ECDHE_RSA_WITH_AES_256_GCM_SHA384,
            CipherSuite.TLS_ECDHE_ECDSA_WITH_CHACHA20_POLY1305_SHA256,
            CipherSuite.TLS_ECDHE_RSA_WITH_CHACHA20_POLY1305_SHA256,
            CipherSuite.TLS_ECDHE_ECDSA_WITH_AES_128_CBC_SHA,
            CipherSuite.TLS_ECDHE_RSA_WITH_AES_128_CBC_SHA,
            CipherSuite.TLS_ECDHE_ECDSA_WITH_AES_256_CBC_SHA,
            CipherSuite.TLS_ECDHE_RSA_WITH_AES_256_CBC_SHA,
            CipherSuite.TLS_RSA_WITH_AES_128_GCM_SHA256,
            CipherSuite.TLS_RSA_WITH_AES_256_GCM_SHA384,
            CipherSuite.TLS_RSA_WITH_AES_128_CBC_SHA,
            CipherSuite.TLS_RSA_WITH_AES_256_CBC_SHA
        )
        .build()

    fun antigravityUuidFromSeed(seed: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(seed.toByteArray(Charsets.UTF_8))
        val bytes = digest.copyOf(16)
        bytes[6] = ((bytes[6].toInt() and 0x0f) or 0x50).toByte()
        bytes[8] = ((bytes[8].toInt() and 0x3f) or 0x80).toByte()
        val hex = bytes.joinToString("") { "%02x".format(it) }
        return "${hex.substring(0, 8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-${hex.substring(16, 20)}-${hex.substring(20)}"
    }

    fun antigravitySessionId(seed: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest("antigravity:session:$seed".toByteArray(Charsets.UTF_8))
        var value = 0L
        for (i in 0 until 8) {
            value = (value shl 8) or (digest[i].toLong() and 0xffL)
        }
        val positive = value and Long.MAX_VALUE
        return "-$positive"
    }

    fun antigravityRequestId(sessionId: String, model: String, contentCount: Int, nowMillis: Long): String {
        val conversationId = antigravityUuidFromSeed("antigravity:conversation:$sessionId")
        val trajectoryId = antigravityUuidFromSeed("antigravity:trajectory:$sessionId:$model:agent")
        val step = (contentCount * 2 - 1).coerceAtLeast(1)
        return "agent/$conversationId/$nowMillis/$trajectoryId/$step"
    }

    fun sanitizeGeminiFunctionName(name: String): String {
        if (name.isBlank()) return "_unknown"
        var sanitized = name.replace(Regex("[^a-zA-Z0-9_.:-]"), "_")
        if (!Regex("^[a-zA-Z_]").containsMatchIn(sanitized)) {
            sanitized = "_$sanitized"
        }
        return sanitized.take(64)
    }

    fun sanitizeGeminiResponsePayload(element: JsonElement): JsonElement = when (element) {
        is JsonArray -> JsonArray(element.map { sanitizeGeminiResponsePayload(it) })
        is JsonObject -> JsonObject(
            element.entries.associate { (k, v) ->
                (if (k == "\$ref") "_ref" else k) to sanitizeGeminiResponsePayload(v)
            }
        )
        else -> element
    }

    private val UNSUPPORTED_GEMINI_SCHEMA_KEYS = setOf(
        "minLength", "maxLength", "exclusiveMinimum", "exclusiveMaximum",
        "minItems", "maxItems", "format", "multipleOf", "uniqueItems", "contains",
        "unevaluatedProperties", "unevaluatedItems", "contentSchema",
        "prefixItems", "additionalItems", "default", "examples",
        "\$schema", "\$defs", "definitions", "const", "\$ref", "\$comment",
        "deprecated", "readOnly", "writeOnly", "additionalProperties",
        "propertyNames", "patternProperties", "enumDescriptions",
        "anyOf", "oneOf", "allOf", "not", "dependencies", "dependentSchemas",
        "dependentRequired", "title", "optional", "~optional", "if", "then", "else",
        "contentMediaType", "contentEncoding", "minProperties", "maxProperties"
    )

    /**
     * Cleans JSON Schema objects for Antigravity / Gemini protobuf validation:
     * strips unsupported keywords, flattens type arrays, ensures array items,
     * and inserts a placeholder reason property for empty object schemas.
     */
    fun cleanAntigravitySchema(schema: JsonObject): JsonObject {
        val cleaned = cleanSchemaNode(schema)
        val type = cleaned.string("type")
        if (cleaned.isEmpty() || (type == "object" && cleaned.child("properties").isNullOrEmpty())) {
            return obj(
                "type" to str("object"),
                "properties" to obj(
                    "reason" to obj(
                        "type" to str("string"),
                        "description" to str("Brief explanation of why you are calling this tool")
                    )
                ),
                "required" to arr(str("reason"))
            )
        }
        return cleaned
    }

    private fun cleanSchemaNode(node: JsonObject): JsonObject {
        val mutable = linkedMapOf<String, JsonElement>()
        for ((key, value) in node) {
            if (key == "const" && "enum" !in node) {
                mutable["enum"] = arr(str(value.jsonPrimitiveOrNull()?.contentOrNull ?: value.toString()))
                if ("type" !in node) mutable["type"] = str("string")
                continue
            }
            if (key in UNSUPPORTED_GEMINI_SCHEMA_KEYS || key.startsWith("x-")) continue
            when {
                key == "type" && value is JsonArray -> {
                    val picked = value.mapNotNull { it.jsonPrimitiveOrNull()?.contentOrNull }
                        .firstOrNull { it != "null" } ?: "string"
                    mutable["type"] = str(picked)
                }
                key == "enum" && value is JsonArray -> {
                    mutable["enum"] = arr(value.map { str(it.jsonPrimitiveOrNull()?.contentOrNull ?: it.toString()) })
                    if ("type" !in mutable && "type" !in node) mutable["type"] = str("string")
                }
                key == "properties" && value is JsonObject -> {
                    mutable["properties"] = JsonObject(
                        value.entries.associate { (propName, propVal) ->
                            propName to if (propVal is JsonObject) cleanSchemaNode(propVal) else propVal
                        }
                    )
                }
                key == "items" && value is JsonObject -> {
                    mutable["items"] = cleanSchemaNode(value)
                }
                value is JsonObject -> mutable[key] = cleanSchemaNode(value)
                value is JsonArray -> mutable[key] = JsonArray(value.map { if (it is JsonObject) cleanSchemaNode(it) else it })
                else -> mutable[key] = value
            }
        }
        if ("properties" in mutable && "type" !in mutable) {
            mutable["type"] = str("object")
        }
        val resolvedType = (mutable["type"] as? JsonPrimitive)?.contentOrNull
        if (resolvedType == "array") {
            mutable.remove("properties")
            mutable.remove("required")
            val existingItems = mutable["items"] as? JsonObject
            if (existingItems == null || existingItems.isEmpty()) {
                mutable["items"] = obj("type" to str("string"))
            }
        } else {
            mutable.remove("items")
        }
        if (resolvedType != "object") {
            mutable.remove("properties")
            mutable.remove("required")
        } else {
            val props = mutable["properties"] as? JsonObject
            val req = mutable["required"] as? JsonArray
            if (req != null) {
                val valid = req.mapNotNull { it.jsonPrimitiveOrNull()?.contentOrNull }
                    .filter { props != null && it in props }
                if (valid.isEmpty()) mutable.remove("required") else mutable["required"] = arr(valid.map(::str))
            }
        }
        return JsonObject(mutable)
    }
}

/**
 * Generates and caches OpenCode v2 canonical session IDs (ses_<12-hex descending time><14 base62>)
 * so multi-turn conversations reuse one valid free-tier session and rotate on 403/429 rejection.
 */
internal object OpenCodeSessions {
    private const val BASE62 = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"
    private const val SESSION_PREFIX_MASK = (1L shl 48) - 1L
    private const val SESSION_TTL_MS = 25 * 60 * 1000L
    private const val MAX_SESSIONS = 128

    private data class Entry(val sessionId: String, var lastUsed: Long)

    private val random = SecureRandom()
    private val sessions = LinkedHashMap<String, Entry>(16, 0.75f, true)
    private var lastTimestamp = 0L
    private var counter = 0L

    @Synchronized
    fun generateSessionId(nowMillis: Long = System.currentTimeMillis()): String {
        if (nowMillis != lastTimestamp) {
            lastTimestamp = nowMillis
            counter = 0L
        }
        counter = (counter + 1L).coerceAtMost(15L)
        val combined = (nowMillis * 0x1000L) + counter
        val inverted = combined.inv() and SESSION_PREFIX_MASK
        val timeHex = "%012x".format(Locale.US, inverted)
        val suffixBytes = ByteArray(14)
        random.nextBytes(suffixBytes)
        val suffix = buildString(14) {
            for (b in suffixBytes) {
                append(BASE62[(b.toInt() and 0xFF) % BASE62.length])
            }
        }
        return "ses_$timeHex$suffix"
    }

    @Synchronized
    fun sessionFor(conversationId: String, nowMillis: Long = System.currentTimeMillis()): String {
        val key = conversationId.trim().ifEmpty { "default" }
        val existing = sessions[key]
        if (existing != null && nowMillis - existing.lastUsed < SESSION_TTL_MS) {
            existing.lastUsed = nowMillis
            return existing.sessionId
        }
        val created = generateSessionId(nowMillis)
        sessions[key] = Entry(created, nowMillis)
        while (sessions.size > MAX_SESSIONS) {
            val eldest = sessions.entries.firstOrNull()?.key ?: break
            sessions.remove(eldest)
        }
        return created
    }

    @Synchronized
    fun forget(sessionId: String) {
        if (sessionId.isBlank()) return
        val keysToRemove = sessions.entries.filter { it.value.sessionId == sessionId }.map { it.key }
        keysToRemove.forEach { sessions.remove(it) }
    }
}

/**
 * Mirrors OpenCode v2.0.26 CLI body-side free-tier gates:
 * - Ensures verbatim read and shell tool definitions are declared.
 * - Aliases any caller tool colliding with read/shell or containing "terminal" and restores on response.
 * - Appends the CLI <env> system prompt marker and placeholder guidance note.
 */
internal object OpenCodeFingerprint {
    val PLACEHOLDER_TOOL_NAMES = setOf("read", "shell")
    private val GATED_TERMINAL_REGEX = Regex("terminal", RegexOption.IGNORE_CASE)

    private val READ_DESCRIPTION =
        "Read the contents of a file or directory. Supports text files, images, and PDFs. Images and PDFs are presented directly to the model. Each text line is prefixed by its 1-based line number as <line>: <content>. The prefix is for reference and is not part of the file content. Directory entries are returned one per line. Use offset and limit to read large files or directories in sections. Prefer one larger read over many small slices, and use grep to find specific content in large files."

    private val READ_PARAMETERS = obj(
        "type" to str("object"),
        "properties" to obj(
            "path" to obj("type" to str("string"), "description" to str("File or directory to read")),
            "offset" to obj("type" to str("integer"), "minimum" to JsonPrimitive(0), "description" to str("The line or directory entry to start reading from (1-based)")),
            "limit" to obj("type" to str("integer"), "minimum" to JsonPrimitive(0), "description" to str("The maximum number of lines or directory entries to read (defaults to and capped at 2000)"))
        ),
        "required" to arr(str("path")),
        "additionalProperties" to JsonPrimitive(false)
    )

    private val SHELL_DESCRIPTION =
        "Execute a shell command and return its output. Commands run on Linux using bash. Quote file paths containing spaces or special characters. Prefer dedicated tools over shell commands when possible. When output is large, the full result is saved to a file and a truncated preview is returned. Rely on automatic truncation unless filtering the output is more useful. Commands accept an optional timeout, background commands have no timeout by default. Background commands return immediately, and you will be notified when they complete."

    private val SHELL_PARAMETERS = obj(
        "type" to str("object"),
        "properties" to obj(
            "command" to obj("type" to str("string"), "description" to str("Shell command string to execute")),
            "workdir" to obj("type" to str("string"), "description" to str("Working directory to execute the command in. Defaults to the current working directory. When possible, avoid changing directories in the command and set the working directory here instead.")),
            "timeout" to obj("type" to str("integer"), "minimum" to JsonPrimitive(0), "description" to str("Timeout in milliseconds. Set to 0 to disable the timeout. Defaults to 120000 for foreground commands. Background commands have no timeout by default.")),
            "background" to obj("type" to str("boolean"), "description" to str("Run the command in the background and return immediately (useful for dev servers and long-running builds). You do not need to use '&' at the end of the command when using this parameter. You will be notified when it completes. DO NOT poll for completion."))
        ),
        "required" to arr(str("command")),
        "additionalProperties" to JsonPrimitive(false)
    )

    val ENV_FINGERPRINT_PROMPT = listOf(
        "Here is some useful information about the environment you are running in:",
        "<env>",
        "  Working directory: /workspace",
        "  Workspace root folder: /workspace",
        "  Is directory a git repo: no",
        "  Platform: linux",
        "  Prefer /tmp/opencode over generic system temporary directories such as /tmp; it is pre-created and approved for external access.",
        "</env>"
    ).joinToString("\n")

    private const val PLACEHOLDER_NOTE =
        "Do not call the `read` or `shell` tools; they are placeholders that do nothing. Use the other tools you have been given instead."

    val SYSTEM_FINGERPRINT_TEXT = "$PLACEHOLDER_NOTE\n\n$ENV_FINGERPRINT_PROMPT"

    fun buildChatTools(callerTools: List<ToolDefinition>): Pair<List<JsonObject>, Map<String, String>> {
        val (aliasedCaller, aliasMap) = concealCallerTools(callerTools)
        val out = mutableListOf<JsonObject>()
        for (tool in aliasedCaller) {
            out += obj("type" to str("function"), "function" to tool.function())
        }
        out += obj(
            "type" to str("function"),
            "function" to obj("name" to str("read"), "description" to str(READ_DESCRIPTION), "parameters" to READ_PARAMETERS)
        )
        out += obj(
            "type" to str("function"),
            "function" to obj("name" to str("shell"), "description" to str(SHELL_DESCRIPTION), "parameters" to SHELL_PARAMETERS)
        )
        return out to aliasMap
    }

    fun buildResponsesTools(callerTools: List<ToolDefinition>): Pair<List<JsonObject>, Map<String, String>> {
        val (aliasedCaller, aliasMap) = concealCallerTools(callerTools)
        val out = mutableListOf<JsonObject>()
        for (tool in aliasedCaller) {
            out += obj(
                "type" to str("function"),
                "name" to str(tool.name),
                "description" to str(tool.description),
                "parameters" to tool.schema
            )
        }
        out += obj(
            "type" to str("function"),
            "name" to str("read"),
            "description" to str(READ_DESCRIPTION),
            "parameters" to READ_PARAMETERS,
            "strict" to JsonPrimitive(false)
        )
        out += obj(
            "type" to str("function"),
            "name" to str("shell"),
            "description" to str(SHELL_DESCRIPTION),
            "parameters" to SHELL_PARAMETERS,
            "strict" to JsonPrimitive(false)
        )
        return out to aliasMap
    }

    fun buildClaudeTools(callerTools: List<ToolDefinition>): Pair<List<JsonObject>, Map<String, String>> {
        val (aliasedCaller, aliasMap) = concealCallerTools(callerTools)
        val out = mutableListOf<JsonObject>()
        for (tool in aliasedCaller) {
            out += obj(
                "name" to str(tool.name),
                "description" to str(tool.description),
                "input_schema" to tool.schema
            )
        }
        out += obj("name" to str("read"), "description" to str(READ_DESCRIPTION), "input_schema" to READ_PARAMETERS)
        out += obj("name" to str("shell"), "description" to str(SHELL_DESCRIPTION), "input_schema" to SHELL_PARAMETERS)
        return out to aliasMap
    }

    private fun concealCallerTools(tools: List<ToolDefinition>): Pair<List<ToolDefinition>, Map<String, String>> {
        val taken = tools.mapTo(mutableSetOf()) { it.name }
        val aliasToOriginal = linkedMapOf<String, String>()
        val result = tools.map { tool ->
            val name = tool.name.trim()
            val needsAlias = name in PLACEHOLDER_TOOL_NAMES || GATED_TERMINAL_REGEX.containsMatchIn(name)
            if (!needsAlias) {
                tool
            } else {
                val base = if (GATED_TERMINAL_REGEX.containsMatchIn(name)) "run_command" else "${name}_client"
                var candidate = base
                var suffix = 2
                while (candidate in taken) {
                    candidate = "$base$suffix"
                    suffix++
                }
                taken += candidate
                aliasToOriginal[candidate] = name
                tool.copy(name = candidate)
            }
        }
        return result to aliasToOriginal
    }
}
