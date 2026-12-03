package com.ren42377.bimalaunch.ai.auto

import com.ren42377.bimalaunch.ai.chat.ChatState
import com.ren42377.bimalaunch.ai.chat.Conversation
import com.ren42377.bimalaunch.ai.chat.ModelConfig
import com.ren42377.bimalaunch.ai.chat.Protocol
import com.ren42377.bimalaunch.ai.chat.ProviderConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoConfigTest {
    @Test
    fun autoModeAndRuntimeParseWithSafeFallbacks() {
        assertEquals(AutoMode.STABLE, AutoMode.fromId(null))
        assertEquals(AutoMode.BALANCE, AutoMode.fromId("balance"))
        assertEquals(AutoMode.FAST, AutoMode.fromId("fast"))
        assertEquals(AutoMode.STABLE, AutoMode.fromId("unknown"))

        assertEquals(AutoRuntime.CPU, AutoRuntime.fromId(null))
        assertEquals(AutoRuntime.GPU, AutoRuntime.fromId("gpu"))
        assertEquals(AutoRuntime.CPU, AutoRuntime.fromId("npu"))

        assertTrue(AutoMode.STABLE.isAvailable(safeMode = false))
        assertTrue(AutoMode.BALANCE.isAvailable(safeMode = false))
        assertTrue(AutoMode.FAST.isAvailable(safeMode = false))
        assertTrue(AutoMode.STABLE.isAvailable(safeMode = true))
        assertTrue(AutoMode.BALANCE.isAvailable(safeMode = true))
        assertFalse(AutoMode.FAST.isAvailable(safeMode = true))
    }

    @Test
    fun cpuThreadOptionsRespectDeviceProcessorCount() {
        assertEquals(listOf(1), AutoDetectorConfig.availableThreadOptions(1))
        assertEquals(listOf(1, 2), AutoDetectorConfig.availableThreadOptions(2))
        assertEquals(listOf(1, 2, 4), AutoDetectorConfig.availableThreadOptions(4))
        assertEquals(listOf(1, 2, 4, 6, 8), AutoDetectorConfig.availableThreadOptions(8))

        assertEquals(2, AutoDetectorConfig.normalizeThreads(8, availableProcessors = 4))
        assertEquals(4, AutoDetectorConfig.normalizeThreads(4, availableProcessors = 4))
        assertEquals(1, AutoDetectorConfig.normalizeThreads(4, availableProcessors = 1))
    }

    @Test
    fun visualFrameFingerprintDetectsIdenticalAndChangedFrames() {
        val frameA = VisualFrameFingerprintFactory.fromArgb(4, 4) { x, y -> x * 10 + y }
        val frameB = VisualFrameFingerprintFactory.fromArgb(4, 4) { x, y -> x * 10 + y }
        val frameChanged = VisualFrameFingerprintFactory.fromArgb(4, 4) { x, y ->
            if (x == 3 && y == 3) 999999 else x * 10 + y
        }

        assertFalse(VisualFrameFingerprintFactory.isDifferent(frameA, frameB))
        assertTrue(VisualFrameFingerprintFactory.isDifferent(frameA, frameChanged))
    }

    @Test
    fun modelResolverFiltersVisionModelsAndRespectsCredentials() {
        val unauthedProvider = ProviderConfig(
            id = "p-openai",
            label = "OpenAI",
            protocol = Protocol.OpenAiCompatible,
            baseUrl = Protocol.OpenAiCompatible.defaultUrl,
            models = listOf(ModelConfig(id = "gpt-4o", supportsImages = true, supportsTools = true))
        )
        val authedProvider = ProviderConfig(
            id = "p-opencode",
            label = "OpenCode",
            protocol = Protocol.OpenCode,
            baseUrl = Protocol.OpenCode.defaultUrl,
            models = listOf(
                ModelConfig(id = "text-only", supportsImages = false, supportsTools = false),
                ModelConfig(id = "vision-model", supportsImages = true, supportsTools = true)
            )
        )
        val state = ChatState(
            providers = listOf(unauthedProvider, authedProvider),
            conversations = listOf(
                Conversation(
                    id = "c1",
                    providerId = authedProvider.id,
                    modelId = "text-only"
                )
            ),
            selectedId = "c1"
        )
        val hasCreds: (ProviderConfig) -> Boolean = { it.protocol == Protocol.OpenCode }

        val vision = AutoModelResolver.availableVisionModels(state, hasCreds)
        assertEquals(1, vision.size)
        assertEquals("vision-model", vision.single().model.id)

        val resolvedVision = AutoModelResolver.resolveVisionModel(
            preferred = AutoModelRef(unauthedProvider.id, "gpt-4o"),
            chatState = state,
            hasCredentials = hasCreds
        )
        assertNotNull(resolvedVision)
        assertEquals("vision-model", resolvedVision?.model?.id)

        val resolvedAnswer = AutoModelResolver.resolveAnswerModel(
            preferred = AutoModelRef(),
            chatState = state,
            hasCredentials = hasCreds
        )
        assertEquals("text-only", resolvedAnswer?.model?.id)

        val emptyVision = AutoModelResolver.resolveVisionModel(
            preferred = AutoModelRef(),
            chatState = state,
            hasCredentials = { false }
        )
        assertNull(emptyVision)
    }

    @Test
    fun modelResolverPreservesAndValidatesSelectedEffort() {
        val modelWithEfforts = ModelConfig(
            id = "reasoning-vision",
            supportsImages = true,
            efforts = listOf("low", "medium", "high"),
            defaultEffort = "medium"
        )
        val provider = ProviderConfig(
            id = "p-codex",
            label = "Codex",
            protocol = Protocol.Codex,
            baseUrl = Protocol.Codex.defaultUrl,
            models = listOf(modelWithEfforts)
        )
        val state = ChatState(providers = listOf(provider))
        val resolvedHigh = AutoModelResolver.resolveVisionModel(
            preferred = AutoModelRef(provider.id, modelWithEfforts.id, effort = "high"),
            chatState = state,
            hasCredentials = { true }
        )
        assertEquals("high", resolvedHigh?.effort)
        assertEquals("high", resolvedHigh?.toResolvedModel()?.effort)
        assertEquals("reasoning-vision (High)", resolvedHigh?.displayLabel())

        val resolvedInvalid = AutoModelResolver.resolveAnswerModel(
            preferred = AutoModelRef(provider.id, modelWithEfforts.id, effort = "bogus"),
            chatState = state,
            hasCredentials = { true }
        )
        assertEquals("medium", resolvedInvalid?.effort)
    }

    @Test
    fun autoFeatureActivatesOnlyWhenNonOpenCodeProviderIsConnected() {
        val openCode = ProviderConfig(
            id = "default-opencode",
            label = "OpenCode Free",
            protocol = Protocol.OpenCode,
            baseUrl = Protocol.OpenCode.defaultUrl,
            models = listOf(ModelConfig(id = "deepseek-v4.1-flash-free", supportsImages = true))
        )
        val codex = ProviderConfig(
            id = "codex-1",
            label = "OpenAI Codex",
            protocol = Protocol.Codex,
            baseUrl = Protocol.Codex.defaultUrl,
            models = listOf(ModelConfig(id = "gpt-6.2-sol", supportsImages = true))
        )

        assertFalse(isAutoFeatureActive(emptyList()) { true })
        assertFalse(isAutoFeatureActive(listOf(openCode)) { true })
        assertFalse(isAutoFeatureActive(listOf(openCode, codex)) { it.protocol == Protocol.OpenCode })
        assertTrue(isAutoFeatureActive(listOf(openCode, codex)) { true })
    }
}
