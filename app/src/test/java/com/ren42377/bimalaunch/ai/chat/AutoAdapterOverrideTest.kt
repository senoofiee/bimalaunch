package com.ren42377.bimalaunch.ai.chat

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoAdapterOverrideTest {
    @Test
    fun systemPromptOverrideMergesSafelyAcrossCodexAntigravityAndOpenCode() {
        val sampleMessages = listOf(Message(Role.User, "Solve Q1"))
        val override = "AUTO_OVERRIDE_MARKER"

        val codex = adapter(Protocol.Codex)
        val codexPayload = codex.prepareRequest(
            resolved = ResolvedModel(
                provider = ProviderConfig(
                    label = "Codex",
                    protocol = Protocol.Codex,
                    baseUrl = Protocol.Codex.defaultUrl
                ),
                model = ModelConfig(id = "gpt-5.3-codex", supportsImages = true, supportsTools = true),
                effort = "medium"
            ),
            messages = sampleMessages,
            tools = emptyList(),
            bytes = { ByteArray(0) },
            context = ProviderRequestContext(conversationId = "c", systemPromptOverride = override)
        ).payload
        val codexInstructions = codexPayload.string("instructions").orEmpty()
        assertTrue(codexInstructions.contains(BuiltinProviders.CODEX_DEFAULT_INSTRUCTIONS))
        assertTrue(codexInstructions.contains(override))

        val antigravity = adapter(Protocol.Antigravity)
        val agPayload = antigravity.prepareRequest(
            resolved = ResolvedModel(
                provider = ProviderConfig(
                    label = "AG",
                    protocol = Protocol.Antigravity,
                    baseUrl = Protocol.Antigravity.defaultUrl,
                    projectId = "proj-1"
                ),
                model = ModelConfig(id = "gemini-3-flash", supportsImages = true, supportsTools = true),
                effort = "low"
            ),
            messages = sampleMessages,
            tools = emptyList(),
            bytes = { ByteArray(0) },
            context = ProviderRequestContext(
                oauth = OAuthTokenBundle(accessToken = "tok", projectId = "proj-1"),
                systemPromptOverride = override
            )
        ).payload
        val agSystemParts = agPayload.child("request")?.child("systemInstruction")?.items("parts")
            .orEmpty()
            .joinToString("\n") { it.string("text").orEmpty() }
        assertTrue(agSystemParts.contains(BuiltinProviders.ANTIGRAVITY_DEFAULT_SYSTEM))
        assertTrue(agSystemParts.contains(override))

        val opencode = adapter(Protocol.OpenCode)
        val ocPayload = opencode.prepareRequest(
            resolved = ResolvedModel(
                provider = ProviderConfig(
                    label = "OpenCode",
                    protocol = Protocol.OpenCode,
                    baseUrl = Protocol.OpenCode.defaultUrl
                ),
                model = ModelConfig(id = "minimax-m2.5-free", supportsImages = false, supportsTools = true),
                effort = null
            ),
            messages = sampleMessages,
            tools = emptyList(),
            bytes = { ByteArray(0) },
            context = ProviderRequestContext(apiKey = null, systemPromptOverride = override)
        ).payload
        val firstSysMsg = (ocPayload["messages"] as? JsonArray)
            ?.firstOrNull()
            ?.let { it as? JsonObject }
            ?.string("content")
            .orEmpty()
        assertTrue(firstSysMsg.contains(OpenCodeFingerprint.SYSTEM_FINGERPRINT_TEXT))
        assertTrue(firstSysMsg.contains(override))
    }
}
