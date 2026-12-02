package com.ren42377.bimalaunch.ai.chat

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderAdaptersTest {
    @Test
    fun readsMultilineSseAndIgnoresControlFrames() {
        val received = mutableListOf<String>()
        val source = Buffer().writeUtf8(":comment\r\nevent: message\r\ndata: first\r\ndata: second\r\n\r\ndata: final")
        readSse(source) { received.add(it); true }
        assertEquals(listOf("first\nsecond", "final"), received)
    }

    @Test
    fun parsesOpenAiCompatibleStreamThinkingAndToolArguments() {
        val text = mutableListOf<String>()
        val thinking = mutableListOf<String>()
        val decoder = adapter(Protocol.OpenAiCompatible).decoder(onText = text::add, onThinking = thinking::add)
        decoder.accept(event("""{"choices":[{"delta":{"reasoning_content":"Cek dulu","content":"Halo","tool_calls":[{"index":0,"id":"call-1","function":{"name":"web_search","arguments":"{\"query\":"}}]}}]}"""))
        decoder.accept(event("""{"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":"\"soal fisika\"}"}}]},"finish_reason":"tool_calls"}]}"""))
        assertTrue(decoder.done)
        assertEquals(listOf("Cek dulu"), thinking)
        assertEquals(listOf("Halo"), text)
        val message = decoder.message()
        assertEquals("Cek dulu", message.thinking)
        val result = message.calls.single()
        assertEquals("call-1", result.id)
        assertEquals("web_search", result.name)
        assertEquals("soal fisika", result.arguments.string("query"))
    }

    @Test
    fun preservesOpenAiToolCallIdAndNameAcrossEmptyDeltaChunksAndNullContent() {
        val openAi = adapter(Protocol.OpenAiCompatible)
        val decoder = openAi.decoder(onText = {}, onThinking = {})
        decoder.accept(event("""{"choices":[{"delta":{"reasoning_content":"Cari dulu","tool_calls":[{"index":0,"id":"call_abc123","type":"function","function":{"name":"web_search","arguments":"{\"query\":"},"extra_content":{"google":{"thought_signature":"sig-xyz"}}}]}}]}"""))
        decoder.accept(event("""{"choices":[{"delta":{"tool_calls":[{"index":0,"id":"","function":{"name":"web_search","arguments":"\"cuaca\"}"}}]},"finish_reason":"tool_calls"}]}"""))
        val assistantMsg = decoder.message()
        val call = assistantMsg.calls.single()
        assertEquals("call_abc123", call.id)
        assertEquals("web_search", call.name)
        assertEquals("cuaca", call.arguments.string("query"))
        assertEquals("sig-xyz", call.extraContent?.child("google")?.string("thought_signature"))

        val round2 = openAi.request(
            resolved(Protocol.OpenAiCompatible),
            listOf(
                Message(Role.User, "Cari cuaca"),
                assistantMsg,
                Message(Role.Tool, "Cerah 30C", resultFor = call)
            ),
            emptyList()
        ) { ByteArray(0) }
        val wireMessages = round2.items("messages")
        val wireAssistant = wireMessages[1]
        assertEquals(JsonNull, wireAssistant["content"])
        assertEquals("Cari dulu", wireAssistant.string("reasoning_content"))
        val wireToolCall = wireAssistant.items("tool_calls").single()
        assertEquals("call_abc123", wireToolCall.string("id"))
        assertEquals("sig-xyz", wireToolCall.child("extra_content")?.child("google")?.string("thought_signature"))
        assertEquals("call_abc123", wireMessages[2].string("tool_call_id"))
    }

    @Test
    fun mergesAnthropicToolResultWithImageAttachmentAndDropsEmptyOrUnsignedBlocks() {
        val anthropic = adapter(Protocol.AnthropicCompatible)
        val decoder = anthropic.decoder(onText = {}, onThinking = {})
        decoder.accept(event("""{"type":"content_block_start","index":0,"content_block":{"type":"thinking","thinking":""}}"""))
        decoder.accept(event("""{"type":"content_block_delta","index":0,"delta":{"type":"thinking_delta","thinking":"No sig"}}"""))
        decoder.accept(event("""{"type":"content_block_stop","index":0}"""))
        decoder.accept(event("""{"type":"content_block_start","index":1,"content_block":{"type":"text","text":""}}"""))
        decoder.accept(event("""{"type":"content_block_stop","index":1}"""))
        decoder.accept(event("""{"type":"content_block_start","index":2,"content_block":{"type":"tool_use","id":"toolu_1","name":"capture_webview","input":{}}}"""))
        decoder.accept(event("""{"type":"content_block_stop","index":2}"""))
        decoder.accept(event("""{"type":"message_stop"}"""))

        val response = decoder.message()
        val call = response.calls.single()
        val screenshot = Attachment("att-1", "screen.jpg", "image/jpeg", 4)
        val payload = anthropic.request(
            resolved(Protocol.AnthropicCompatible),
            listOf(
                Message(Role.User, "Lihat layar"),
                response,
                Message(Role.Tool, "Tangkapan layar WebView dilampirkan.", resultFor = call),
                Message(Role.User, "Lampiran otomatis", attachments = listOf(screenshot))
            ),
            emptyList()
        ) { byteArrayOf(1, 2, 3, 4) }

        val wireMessages = payload.items("messages")
        assertEquals(listOf("user", "assistant", "user"), wireMessages.map { it.string("role") })
        assertEquals(listOf("tool_use"), wireMessages[1].items("content").map { it.string("type") })
        assertEquals(listOf("tool_result", "text", "image"), wireMessages[2].items("content").map { it.string("type") })
    }

    @Test
    fun keepsAnthropicToolResultsInSameUserTurnAndStreamsThinking() {
        val adapter = adapter(Protocol.AnthropicCompatible)
        val thinking = mutableListOf<String>()
        val decoder = adapter.decoder(onText = {}, onThinking = thinking::add)
        decoder.accept(event("""{"type":"content_block_start","index":0,"content_block":{"type":"thinking","thinking":""}}"""))
        decoder.accept(event("""{"type":"content_block_delta","index":0,"delta":{"type":"thinking_delta","thinking":"Menganalisis..."}}"""))
        decoder.accept(event("""{"type":"content_block_stop","index":0}"""))
        decoder.accept(event("""{"type":"content_block_start","index":1,"content_block":{"type":"tool_use","name":"web_search","id":"one","input":{}}}"""))
        decoder.accept(event("""{"type":"content_block_stop","index":1}"""))
        decoder.accept(event("""{"type":"content_block_start","index":2,"content_block":{"type":"tool_use","name":"read_web_page","id":"two","input":{}}}"""))
        decoder.accept(event("""{"type":"content_block_stop","index":2}"""))
        decoder.accept(event("""{"type":"message_stop"}"""))
        val response = decoder.message()
        assertEquals(listOf("Menganalisis..."), thinking)
        val results = response.calls.map { Message(Role.Tool, "Result", resultFor = it) }
        val payload = adapter.request(
            resolved(Protocol.AnthropicCompatible, effort = "high"),
            listOf(Message(Role.User, "Cari"), response) + results,
            emptyList()
        ) { ByteArray(0) }
        assertEquals("high", payload.child("output_config")?.string("effort"))
        assertEquals(
            listOf("one", "two"),
            payload.items("messages").last().items("content").map { it.string("tool_use_id") }
        )
    }

    @Test
    fun appliesCustomEffortRequestSpecsAcrossFormats() {
        val dotPathPayload = adapter(Protocol.OpenAiCompatible).request(
            resolved(Protocol.OpenAiCompatible, effort = "high", effortSpec = "reasoning.effort"),
            listOf(Message(Role.User, "Hi")),
            emptyList()
        ) { ByteArray(0) }
        assertEquals("high", dotPathPayload.child("reasoning")?.string("effort"))

        val suffixPayload = adapter(Protocol.OpenAiCompatible).request(
            resolved(Protocol.OpenAiCompatible, modelId = "gpt-5", effort = "xhigh", effortSpec = EffortRequestSpec.MODEL_SUFFIX),
            listOf(Message(Role.User, "Hi")),
            emptyList()
        ) { ByteArray(0) }
        assertEquals("gpt-5-xhigh", suffixPayload.string("model"))

        val budgetPayload = adapter(Protocol.AnthropicCompatible).request(
            resolved(Protocol.AnthropicCompatible, effort = "high", effortSpec = EffortRequestSpec.THINKING_BUDGET),
            listOf(Message(Role.User, "Hi")),
            emptyList()
        ) { ByteArray(0) }
        assertEquals("enabled", budgetPayload.child("thinking")?.string("type"))
        assertEquals(12288, (budgetPayload.child("thinking")?.get("budget_tokens") as? JsonPrimitive)?.intOrNull)

        val templatePayload = adapter(Protocol.OpenAiCompatible).request(
            resolved(
                Protocol.OpenAiCompatible,
                effort = "medium",
                effortSpec = """{"custom_reasoning":{"level":"{{effort}}"}}"""
            ),
            listOf(Message(Role.User, "Hi")),
            emptyList()
        ) { ByteArray(0) }
        assertEquals("medium", templatePayload.child("custom_reasoning")?.string("level"))
    }

    @Test
    fun collapsesEffortSuffixFamiliesFromDiscoveredModels() {
        val raw = listOf(
            event("""{"id":"gpt-5-low"}"""),
            event("""{"id":"gpt-5-high"}"""),
            event("""{"id":"gpt-5-medium"}"""),
            event("""{"id":"gpt-4o-mini"}""")
        )
        val discovered = collapseDiscoveredModels(raw, Protocol.OpenAiCompatible)
        assertEquals(2, discovered.size)
        val family = discovered.first { it.id == "gpt-5" }
        assertEquals(listOf("low", "medium", "high"), family.detectedEfforts)
        assertEquals(EffortRequestSpec.MODEL_SUFFIX, family.suggestedEffortSpec)
    }

    @Test
    fun splitsStreamedThinkTagsAndReasoningDetailsIntoThinkingUpdates() {
        val text = mutableListOf<String>()
        val thinking = mutableListOf<String>()
        val decoder = adapter(Protocol.OpenAiCompatible).decoder(onText = text::add, onThinking = thinking::add)
        decoder.accept(event("""{"choices":[{"delta":{"content":"<thi"}}]}"""))
        decoder.accept(event("""{"choices":[{"delta":{"content":"nk>Langkah 1"}}]}"""))
        decoder.accept(event("""{"choices":[{"delta":{"content":", langkah 2</th"}}]}"""))
        decoder.accept(event("""{"choices":[{"delta":{"content":"ink>\nJawaban akhir"}}]}"""))
        decoder.accept(event("""{"choices":[{"delta":{},"finish_reason":"stop"}]}"""))
        decoder.onStreamEnd()

        assertEquals("Langkah 1, langkah 2", thinking.joinToString(""))
        assertEquals("Jawaban akhir", text.joinToString(""))
        assertEquals("Langkah 1, langkah 2", decoder.message().thinking)
        assertEquals("Jawaban akhir", decoder.message().text)

        val detailsThinking = mutableListOf<String>()
        val detailsDecoder = adapter(Protocol.OpenAiCompatible).decoder(onText = {}, onThinking = detailsThinking::add)
        detailsDecoder.accept(event("""{"choices":[{"delta":{"reasoning_details":[{"type":"reasoning.text","text":"Ringkas"}]}}]}"""))
        assertEquals(listOf("Ringkas"), detailsThinking)
    }

    @Test
    fun rejectsNonHttpsAndCredentialBearingEndpoints() {
        assertEquals("https://example.test/v1", ProviderApi.validatedBaseUrl("https://example.test/v1/"))
        for (url in listOf("http://example.test", "https://user:password@example.test", "https://example.test?token=x")) {
            assertThrows(IllegalArgumentException::class.java) { ProviderApi.validatedBaseUrl(url) }
        }
    }

    private fun resolved(
        protocol: Protocol,
        modelId: String = "test",
        effort: String? = null,
        effortSpec: String = ""
    ): ResolvedModel {
        val model = ModelConfig(
            id = modelId,
            efforts = listOfNotNull(effort),
            defaultEffort = effort,
            effortRequestSpec = effortSpec
        )
        val provider = ProviderConfig(
            label = protocol.label,
            protocol = protocol,
            baseUrl = protocol.defaultUrl,
            models = listOf(model)
        )
        return ResolvedModel(provider, model, effort)
    }

    private fun event(value: String) = chatJson.parseToJsonElement(value).objectOrEmpty()
}
