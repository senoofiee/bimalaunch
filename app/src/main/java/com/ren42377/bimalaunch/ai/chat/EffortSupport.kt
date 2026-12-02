package com.ren42377.bimalaunch.ai.chat

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import java.util.Locale

val STANDARD_EFFORTS = listOf("low", "medium", "high", "xhigh", "max")

private val EFFORT_RANK = STANDARD_EFFORTS.withIndex().associate { (index, value) -> value to index }

fun sortEfforts(values: Collection<String>): List<String> =
    values.map { it.trim().lowercase(Locale.US) }
        .filter { it.isNotEmpty() }
        .distinct()
        .sortedWith(compareBy({ EFFORT_RANK[it] ?: Int.MAX_VALUE }, { it }))

fun effortLabel(effort: String): String = when (effort.trim().lowercase(Locale.US)) {
    "low" -> "Low"
    "medium" -> "Medium"
    "high" -> "High"
    "xhigh" -> "Extra High"
    "max" -> "Max"
    else -> effort.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
}

data class DiscoveredModel(
    val id: String,
    val title: String,
    val detectedEfforts: List<String> = emptyList(),
    val suggestedEffortSpec: String = "",
    val supportsImagesHint: Boolean = false,
    val supportsToolsHint: Boolean = false
)

internal fun splitEffortSuffix(modelId: String): Pair<String, String>? {
    val dash = modelId.lastIndexOf('-')
    if (dash <= 0 || dash == modelId.lastIndex) return null
    val suffix = modelId.substring(dash + 1).lowercase(Locale.US)
    if (suffix !in EFFORT_RANK) return null
    return modelId.substring(0, dash) to suffix
}

/**
 * Collapses raw /models objects into deduplicated model entries, detecting effort suffix
 * families (for example model-low, model-high) and inspecting API metadata for reasoning
 * effort hints and capability signals.
 */
internal fun collapseDiscoveredModels(
    rawObjects: List<JsonObject>,
    protocol: Protocol
): List<DiscoveredModel> {
    if (rawObjects.isEmpty()) return emptyList()

    val byId = linkedMapOf<String, JsonObject>()
    for (item in rawObjects) {
        val id = item.string("id")?.trim()?.takeIf { it.isNotEmpty() } ?: continue
        byId.putIfAbsent(id, item)
    }

    val suffixBuckets = linkedMapOf<String, MutableList<Pair<String, JsonObject>>>()
    for ((id, item) in byId) {
        val split = splitEffortSuffix(id) ?: continue
        suffixBuckets.getOrPut(split.first) { mutableListOf() }.add(split.second to item)
    }

    val suffixFamilyBases = suffixBuckets.filterValues { variants ->
        variants.map { it.first }.distinct().size >= 2
    }
    val consumedVariantIds = mutableSetOf<String>()
    val result = linkedMapOf<String, DiscoveredModel>()

    for ((baseId, variants) in suffixFamilyBases) {
        val efforts = sortEfforts(variants.map { it.first })
        val representative = byId[baseId] ?: variants.first().second
        variants.forEach { (effort, _) -> consumedVariantIds += "$baseId-$effort" }
        val baseTitle = representative.string("display_name")
            ?: representative.string("name")
            ?: baseId
        result[baseId] = DiscoveredModel(
            id = baseId,
            title = baseTitle.ifBlank { baseId },
            detectedEfforts = efforts,
            suggestedEffortSpec = EffortRequestSpec.MODEL_SUFFIX,
            supportsImagesHint = detectImagesHint(baseId, representative),
            supportsToolsHint = detectToolsHint(baseId, representative)
        )
    }

    for ((id, item) in byId) {
        if (id in consumedVariantIds || id in result) continue
        val title = item.string("display_name") ?: item.string("name") ?: id
        val (efforts, spec) = detectMetadataEfforts(id, item, protocol)
        result[id] = DiscoveredModel(
            id = id,
            title = title.ifBlank { id },
            detectedEfforts = efforts,
            suggestedEffortSpec = spec,
            supportsImagesHint = detectImagesHint(id, item),
            supportsToolsHint = detectToolsHint(id, item)
        )
    }

    return result.values.sortedBy { it.id.lowercase(Locale.US) }
}

private fun detectMetadataEfforts(
    modelId: String,
    item: JsonObject,
    protocol: Protocol
): Pair<List<String>, String> {
    val supportedParams = (item["supported_parameters"] as? JsonArray)
        ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.lowercase(Locale.US) }
        .orEmpty()
    val explicitEfforts = extractExplicitEfforts(item)
    if (explicitEfforts.isNotEmpty()) {
        val spec = when {
            "reasoning_effort" in supportedParams -> "reasoning_effort"
            "reasoning" in supportedParams -> "reasoning.effort"
            protocol == Protocol.AnthropicCompatible -> protocol.defaultEffortSpec
            else -> protocol.defaultEffortSpec
        }
        return explicitEfforts to spec
    }

    if ("reasoning_effort" in supportedParams) {
        return listOf("low", "medium", "high") to "reasoning_effort"
    }
    if ("reasoning" in supportedParams || "include_reasoning" in supportedParams) {
        return listOf("low", "medium", "high") to "reasoning.effort"
    }
    val capabilities = item.child("capabilities")
    if (capabilities?.get("thinking") != null || capabilities?.get("reasoning") != null) {
        val defaultEfforts = if (protocol == Protocol.AnthropicCompatible) {
            listOf("low", "medium", "high", "max")
        } else {
            listOf("low", "medium", "high")
        }
        return defaultEfforts to protocol.defaultEffortSpec
    }

    val lower = modelId.lowercase(Locale.US)
    return when {
        protocol == Protocol.AnthropicCompatible &&
            (lower.contains("claude-sonnet-4") || lower.contains("claude-opus-4") ||
                lower.contains("claude-3-7") || lower.contains("claude-3.7") ||
                lower.contains("claude-haiku-4")) ->
            listOf("low", "medium", "high", "max") to "output_config.effort"

        lower.contains("gpt-5") || lower.contains("codex") || lower.startsWith("o3") ||
            lower.startsWith("o4") || lower.contains("/o3") || lower.contains("/o4") ->
            listOf("low", "medium", "high", "xhigh") to "reasoning_effort"

        lower.startsWith("o1") || lower.contains("/o1") ||
            lower.contains("deepseek-r1") || lower.contains("deepseek-reasoner") ||
            lower.contains("qwq") || lower.contains("qwen3") ->
            listOf("low", "medium", "high") to "reasoning_effort"

        else -> emptyList<String>() to protocol.defaultEffortSpec
    }
}

private fun extractExplicitEfforts(item: JsonObject): List<String> {
    val candidates = listOf(
        item["reasoning_efforts"],
        item["efforts"],
        item.child("reasoning")?.get("efforts"),
        item.child("capabilities")?.get("efforts")
    )
    for (candidate in candidates) {
        val array = candidate as? JsonArray ?: continue
        val parsed = array.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        val sorted = sortEfforts(parsed)
        if (sorted.isNotEmpty()) return sorted
    }
    return emptyList()
}

private fun detectImagesHint(modelId: String, item: JsonObject): Boolean {
    val modalities = (item.child("architecture")?.get("input_modalities") as? JsonArray)
        ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.lowercase(Locale.US) }
        .orEmpty()
    if ("image" in modalities) return true
    val modality = item.child("architecture")?.string("modality")?.lowercase(Locale.US).orEmpty()
    if (modality.contains("image")) return true
    val lower = modelId.lowercase(Locale.US)
    return lower.contains("gpt-4o") || lower.contains("gpt-4.1") || lower.contains("gpt-5") ||
        lower.contains("claude-3") || lower.contains("claude-sonnet-4") ||
        lower.contains("claude-opus-4") || lower.contains("claude-haiku-4") ||
        lower.contains("gemini") || lower.contains("vision") || lower.contains("vl")
}

private fun detectToolsHint(modelId: String, item: JsonObject): Boolean {
    val supportedParams = (item["supported_parameters"] as? JsonArray)
        ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.lowercase(Locale.US) }
        .orEmpty()
    if ("tools" in supportedParams) return true
    val lower = modelId.lowercase(Locale.US)
    return lower.contains("gpt-4") || lower.contains("gpt-5") || lower.startsWith("o3") ||
        lower.startsWith("o4") || lower.contains("claude") || lower.contains("gemini") ||
        lower.contains("deepseek") || lower.contains("qwen")
}

/**
 * Applies a configured effort value to an outgoing API request payload.
 * Supports:
 * - "model_suffix": appends "-<effort>" to the wire model ID
 * - "thinking.budget_tokens": sets Anthropic thinking object with budget per effort level
 * - JSON template containing "{{effort}}" (or "{{budget}}"), merged into the root body
 * - Dot-separated JSON key path (for example "reasoning_effort", "reasoning.effort", "output_config.effort")
 */
internal object EffortRequestSpec {
    const val MODEL_SUFFIX = "model_suffix"
    const val THINKING_BUDGET = "thinking.budget_tokens"

    fun apply(
        body: MutableMap<String, JsonElement>,
        protocol: Protocol,
        modelId: String,
        effort: String?,
        rawSpec: String
    ) {
        val activeEffort = effort?.trim()?.takeIf { it.isNotEmpty() } ?: return
        val spec = rawSpec.trim().ifEmpty { protocol.defaultEffortSpec }

        when {
            spec.equals(MODEL_SUFFIX, ignoreCase = true) || spec.equals("suffix", ignoreCase = true) -> {
                body["model"] = str("$modelId-$activeEffort")
            }

            spec.equals(THINKING_BUDGET, ignoreCase = true) -> {
                val budget = budgetForEffort(activeEffort)
                body["thinking"] = obj(
                    "type" to str("enabled"),
                    "budget_tokens" to JsonPrimitive(budget)
                )
                val existingMax = (body["max_tokens"] as? JsonPrimitive)?.intOrNull ?: 0
                if (existingMax <= budget) {
                    body["max_tokens"] = JsonPrimitive(budget + 4096)
                }
            }

            spec.startsWith("{") && spec.endsWith("}") -> {
                val rendered = spec
                    .replace("{{effort}}", escapeJson(activeEffort))
                    .replace("{{budget}}", budgetForEffort(activeEffort).toString())
                val parsed = runCatching {
                    chatJson.parseToJsonElement(rendered) as? JsonObject
                }.getOrNull()
                if (parsed != null) {
                    mergeObjects(body, parsed)
                } else {
                    setDotPath(body, protocol.defaultEffortSpec, str(activeEffort))
                }
            }

            else -> {
                setDotPath(body, spec, str(activeEffort))
            }
        }
    }

    fun budgetForEffort(effort: String): Int = when (effort.trim().lowercase(Locale.US)) {
        "low" -> 2048
        "medium" -> 6144
        "high" -> 12288
        "xhigh" -> 20480
        "max" -> 32768
        else -> 6144
    }

    private fun setDotPath(
        target: MutableMap<String, JsonElement>,
        path: String,
        value: JsonElement
    ) {
        val segments = path.split('.').map { it.trim() }.filter { it.isNotEmpty() }
        if (segments.isEmpty()) return
        if (segments.size == 1) {
            target[segments[0]] = value
            return
        }
        val key = segments[0]
        val existing = (target[key] as? JsonObject)?.toMutableMap() ?: linkedMapOf()
        setDotPath(existing, segments.drop(1).joinToString("."), value)
        target[key] = JsonObject(existing)
    }

    private fun mergeObjects(
        target: MutableMap<String, JsonElement>,
        overlay: JsonObject
    ) {
        for ((key, value) in overlay) {
            val current = target[key]
            if (current is JsonObject && value is JsonObject) {
                val merged = current.toMutableMap()
                mergeObjects(merged, value)
                target[key] = JsonObject(merged)
            } else {
                target[key] = value
            }
        }
    }

    private fun escapeJson(value: String): String =
        value.replace("\\", "\\\\").replace("\"", "\\\"")
}
