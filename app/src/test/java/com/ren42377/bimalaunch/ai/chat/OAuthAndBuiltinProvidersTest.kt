package com.ren42377.bimalaunch.ai.chat

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64
import java.util.concurrent.TimeUnit

class OAuthAndBuiltinProvidersTest {
    @Test
    fun buildsCodexStandardAndResponsesLitePayloadsAndStreamsResponsesSse() = runBlocking {
        val codex = adapter(Protocol.Codex)
        val sampleTool = ToolDefinition(
            name = "web_search",
            description = "Search web",
            schema = obj("type" to str("object"), "properties" to obj("query" to obj("type" to str("string"))))
        )

        val liteResolved = resolved(Protocol.Codex, "gpt-6.2-sol", effort = "none")
        val litePayload = codex.prepareRequest(
            resolved = liteResolved,
            messages = listOf(Message(Role.User, "Halo")),
            tools = listOf(sampleTool),
            bytes = { ByteArray(0) },
            context = ProviderRequestContext(conversationId = "conv-1")
        ).payload

        assertEquals("gpt-6.2-sol", litePayload.string("model"))
        assertEquals("", litePayload.string("instructions"))
        assertEquals(JsonNull, litePayload["tools"])
        assertEquals("auto", litePayload.string("tool_choice"))
        assertEquals(false, (litePayload["parallel_tool_calls"] as? JsonPrimitive)?.booleanOrNull)
        assertEquals("low", litePayload.child("reasoning")?.string("effort"))
        assertEquals("all_turns", litePayload.child("reasoning")?.string("context"))
        val liteInput = litePayload.items("input")
        assertEquals("additional_tools", liteInput[0].string("type"))
        assertEquals("developer", liteInput[1].string("role"))
        assertEquals("user", liteInput[2].string("role"))

        withHttpsServer { server, client ->
            server.enqueue(
                MockResponse()
                    .setHeader("Content-Type", "text/event-stream")
                    .setBody(
                        "data: {\"type\":\"response.reasoning_summary_text.delta\",\"delta\":\"Mikir \"}\n\n" +
                            "data: {\"type\":\"response.output_text.delta\",\"delta\":\"Halo!\"}\n\n" +
                            "data: {\"type\":\"response.output_item.added\",\"output_index\":0,\"item\":{\"type\":\"function_call\",\"id\":\"fc_1\",\"call_id\":\"call_42\",\"name\":\"web_search\"}}\n\n" +
                            "data: {\"type\":\"response.function_call_arguments.delta\",\"item_id\":\"fc_1\",\"delta\":\"{\\\"query\\\":\\\"berita\\\"}\"}\n\n" +
                            "data: {\"type\":\"response.completed\"}\n\n"
                    )
            )
            val serverResolved = resolved(Protocol.Codex, "gpt-6.2-sol", effort = "high", baseUrl = server.url("/codex").toString())
            val ctx = ProviderRequestContext(
                oauth = OAuthTokenBundle(accessToken = "tok-codex", accountId = "acct-9"),
                conversationId = "conv-42"
            )
            val updates = ProviderApi({ ByteArray(0) }, client)
                .stream(serverResolved, ctx, listOf(Message(Role.User, "Cari berita")), listOf(sampleTool))
                .toList()

            val req = server.takeRequest(1, TimeUnit.SECONDS)!!
            assertEquals("/codex/responses", req.path)
            assertEquals("Bearer tok-codex", req.getHeader("Authorization"))
            assertEquals("acct-9", req.getHeader("ChatGPT-Account-ID"))
            assertEquals("true", req.getHeader("x-openai-internal-codex-responses-lite"))
            assertEquals(BuiltinProviders.CODEX_CLI_VERSION, req.getHeader("version"))

            assertEquals(StreamUpdate.Thinking("Mikir "), updates[0])
            assertEquals(StreamUpdate.Text("Halo!"), updates[1])
            val done = (updates.last() as StreamUpdate.Done).message
            assertEquals("Mikir ", done.thinking)
            assertEquals("Halo!", done.text)
            assertEquals("call_42", done.calls.single().id)
            assertEquals("web_search", done.calls.single().name)
            assertEquals("berita", done.calls.single().arguments.string("query"))
        }
    }

    @Test
    fun buildsAntigravityEnvelopeWithoutRequestTypeAndRetriesBarePromptRejection() = runBlocking {
        val ag = adapter(Protocol.Antigravity)
        val captureTool = ToolDefinition(
            name = "capture_webview",
            description = "Capture webview",
            schema = obj("type" to str("object"), "properties" to obj())
        )
        val call1 = ToolCall(id = "dup-1", name = "capture_webview", arguments = obj())
        val call2 = ToolCall(
            id = "dup-1",
            name = "capture_webview",
            arguments = obj(),
            extraContent = obj("thoughtSignature" to str("custom-sig-2"))
        )
        val screenshot = Attachment("att-1", "screen.png", "image/png", 3)
        val agResolved = resolved(Protocol.Antigravity, "gemini-4-hydrogen", effort = "xhigh")
        val payload = ag.prepareRequest(
            resolved = agResolved,
            messages = listOf(
                Message(Role.User, "Cek layar"),
                Message(Role.Assistant, "", calls = listOf(call1)),
                Message(Role.Tool, "OK", resultFor = call1),
                Message(Role.User, "Lampiran otomatis", attachments = listOf(screenshot)),
                Message(Role.Assistant, "", calls = listOf(call2)),
                Message(Role.Tool, """{"${'$'}ref":"#/defs/a"}""", resultFor = call2)
            ),
            tools = listOf(captureTool),
            bytes = { byteArrayOf(1, 2, 3) },
            context = ProviderRequestContext(oauth = OAuthTokenBundle(accessToken = "ag-tok", projectId = "proj-123"))
        ).payload

        assertEquals("proj-123", payload.string("project"))
        assertEquals("gemini-4-hydrogen-xhigh", payload.string("model"))
        assertNull(payload["requestType"])
        val reqNode = payload.child("request")!!
        assertNull(reqNode["safetySettings"])
        assertEquals("xhigh", reqNode.child("generationConfig")?.child("thinkingConfig")?.string("thinkingLevel"))
        assertTrue(
            reqNode.child("systemInstruction")?.items("parts")?.firstOrNull()?.string("text")
                ?.contains("You are Antigravity Agent") == true
        )
        val declaredParams = reqNode.items("tools").single().items("functionDeclarations").single().child("parameters")!!
        assertTrue(declaredParams.child("properties")?.containsKey("reason") == true)

        // Gemini 4 requires functionResponse parts last in merged user turns and uniquified duplicate call IDs.
        val contents = reqNode.items("contents")
        val mergedUserParts = contents[2].items("parts")
        assertTrue(mergedUserParts.last().child("functionResponse") != null)
        val secondCallPart = contents[3].items("parts").single()
        assertEquals("dup-1-2", secondCallPart.child("functionCall")?.string("id"))
        assertEquals("custom-sig-2", secondCallPart.string("thoughtSignature"))
        val secondRespPart = contents[4].items("parts").single().child("functionResponse")!!
        assertEquals("dup-1-2", secondRespPart.string("id"))
        assertEquals("#/defs/a", secondRespPart.child("response")?.child("result")?.string("_ref"))

        // Verify bare 429 RESOURCE_EXHAUSTED retry moves systemInstruction into contents.
        withHttpsServer { server, client ->
            server.enqueue(
                MockResponse()
                    .setResponseCode(429)
                    .setBody("""{"error":{"code":429,"status":"RESOURCE_EXHAUSTED","message":"Resource has been exhausted (e.g. check quota)."}}""")
            )
            server.enqueue(
                MockResponse()
                    .setHeader("Content-Type", "text/event-stream")
                    .setBody(
                        "data: {\"response\":{\"candidates\":[{\"content\":{\"parts\":[{\"thought\":true,\"text\":\"Pikir\"},{\"thoughtSignature\":\"sig-live\",\"functionCall\":{\"id\":\"fc-9\",\"name\":\"capture_webview\",\"args\":{}}}]}}]}}\n\n" +
                            "data: {\"response\":{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"Siap\"}]},\"finishReason\":\"STOP\"}]}}\n\n"
                    )
            )
            val serverResolved = resolved(Protocol.Antigravity, "gemini-3.8-flash", effort = "medium", baseUrl = server.url("/").toString())
            val ctx = ProviderRequestContext(oauth = OAuthTokenBundle(accessToken = "ag-tok", projectId = "proj-123"))
            val updates = ProviderApi({ ByteArray(0) }, client)
                .stream(serverResolved, ctx, listOf(Message(Role.User, "Halo")), emptyList())
                .toList()

            val firstReq = server.takeRequest(1, TimeUnit.SECONDS)!!
            val secondReq = server.takeRequest(1, TimeUnit.SECONDS)!!
            assertEquals("/v1internal:streamGenerateContent?alt=sse", firstReq.path)
            assertEquals(BuiltinProviders.ANTIGRAVITY_USER_AGENT, firstReq.getHeader("User-Agent"))
            val retryBody = chatJson.parseToJsonElement(secondReq.body.readUtf8()).objectOrEmpty()
            assertNull(retryBody.child("request")?.get("systemInstruction"))
            assertTrue(
                retryBody.child("request")?.items("contents")?.firstOrNull()?.items("parts")?.firstOrNull()
                    ?.string("text")?.contains("You are Antigravity Agent") == true
            )

            assertEquals(StreamUpdate.Thinking("Pikir"), updates[0])
            assertEquals(StreamUpdate.Text("Siap"), updates[1])
            val done = (updates.last() as StreamUpdate.Done).message
            assertEquals("sig-live", done.calls.single().extraContent?.string("thoughtSignature"))
        }
    }

    @Test
    fun appliesOpenCodeV2FingerprintHeadersSessionRotationAndParsesFreeModels() = runBlocking {
        val session1 = OpenCodeSessions.sessionFor("conv-oc-1")
        assertTrue(Regex("^ses_[0-9a-f]{12}[0-9A-Za-z]{14}$").matches(session1))
        assertEquals(session1, OpenCodeSessions.sessionFor("conv-oc-1"))
        OpenCodeSessions.forget(session1)
        val session2 = OpenCodeSessions.sessionFor("conv-oc-1")
        assertNotEquals(session1, session2)

        val openCode = adapter(Protocol.OpenCode)
        val webViewTool = ToolDefinition(
            name = "capture_webview",
            description = "Capture webview",
            schema = obj("type" to str("object"), "properties" to obj())
        )
        val prepared = openCode.prepareRequest(
            resolved = resolved(Protocol.OpenCode, "deepseek-v4.1-flash-free", effort = "high"),
            messages = listOf(
                Message(Role.User, "Mulai"),
                Message(Role.Assistant, "Oke"),
                Message(Role.User, "Lanjut")
            ),
            tools = listOf(webViewTool),
            bytes = { ByteArray(0) }
        )

        val wireToolNames = prepared.payload.items("tools").mapNotNull { it.child("function")?.string("name") }
        assertTrue("capture_webview" in wireToolNames)
        assertTrue("read" in wireToolNames)
        assertTrue("shell" in wireToolNames)

        val wireMessages = prepared.payload.items("messages")
        assertEquals("system", wireMessages[0].string("role"))
        assertTrue(wireMessages[0].string("content")?.contains("<env>") == true)
        assertEquals(" ", wireMessages[2].string("reasoning_content"))

        // Verify live model catalog parser skips systemone & paid models and extracts free efforts.
        val parsedModels = BuiltinProviders.parseOpenCodeFreeModels(
            chatJson.parseToJsonElement(
                """
                {
                  "data": [
                    {
                      "id": "deepseek-v4.1-flash-free",
                      "name": "DeepSeek V4.1 Flash Free",
                      "recommended_api": "chat-completions",
                      "modalities": {"input": ["text", "image/png"]},
                      "capabilities": {"tools": {"supported": true}, "reasoning": {"effort": ["low", "high", "max"]}},
                      "cost": {"text": {"input": {"price": 0}, "output": {"price": 0}}}
                    },
                    {
                      "id": "jev-1.13-free",
                      "recommended_api": "systemone",
                      "cost": {"text": {"input": {"price": 0}, "output": {"price": 0}}}
                    },
                    {
                      "id": "claude-opus-5",
                      "recommended_api": "messages",
                      "cost": {"text": {"input": {"price": 15}, "output": {"price": 75}}}
                    }
                  ]
                }
                """.trimIndent()
            ).objectOrEmpty()
        )
        assertEquals(1, parsedModels.size)
        assertEquals("deepseek-v4.1-flash-free", parsedModels.single().id)
        assertEquals(listOf("low", "high", "max"), parsedModels.single().detectedEfforts)
        assertTrue(parsedModels.single().supportsImagesHint)

        // Authenticated OpenCode Zen routes to /zen/v1 without placeholder tools and includes paid catalog models.
        val zenCtx = ProviderRequestContext(apiKey = "oc_sk_live_test")
        val claudeResolved = resolved(Protocol.OpenCode, "claude-opus-5", effort = "high")
        assertEquals(listOf("zen", "v1", "messages"), openCode.route(claudeResolved, zenCtx))
        val chatZenResolved = resolved(Protocol.OpenCode, "deepseek-v4.1-flash-free", effort = "high")
        assertEquals(listOf("zen", "v1", "chat", "completions"), openCode.route(chatZenResolved, zenCtx))
        val zenPrepared = openCode.prepareRequest(
            resolved = chatZenResolved,
            messages = listOf(Message(Role.User, "Halo")),
            tools = emptyList(),
            bytes = { ByteArray(0) },
            context = zenCtx
        )
        assertNull(zenPrepared.payload["tools"])
        assertEquals("user", zenPrepared.payload.items("messages").first().string("role"))
    }

    @Test
    fun seedsDefaultOpenCodeProviderOnceAndRespectsUserDeletion() {
        val seeded = ensureDefaultOpenCodeProvider(ChatState())
        assertTrue(seeded.defaultProviderSeeded)
        assertEquals(1, seeded.providers.size)
        assertEquals(Protocol.OpenCode, seeded.providers.single().protocol)
        assertTrue(seeded.providers.single().models.isNotEmpty())
        assertEquals(1, seeded.conversations.size)
        assertEquals(seeded.conversations.single().id, seeded.selectedId)
        assertEquals(seeded.providers.single().id, seeded.conversations.single().providerId)

        // Once marked seeded, deleting all providers must not re-seed OpenCode.
        val afterDelete = seeded.copy(providers = emptyList(), conversations = emptyList(), selectedId = null)
        val reloaded = ensureDefaultOpenCodeProvider(afterDelete)
        assertTrue(reloaded.providers.isEmpty())
        assertTrue(reloaded.defaultProviderSeeded)
    }

    @Test
    fun testsCodexAndAntigravityOAuthFlowsAndRefreshPolicy() = runBlocking {
        val pkce = PkceGenerator.generate()
        val codexAuthUrl = CodexOAuthClient().buildAuthorizeUrl("http://localhost:1455/auth/callback", pkce)
        assertTrue(codexAuthUrl.contains("scope=openid%20profile%20email%20offline_access"))
        assertTrue(codexAuthUrl.contains("codex_cli_simplified_flow=true"))
        assertTrue(codexAuthUrl.contains("code_challenge_method=S256"))

        // Verify masked Antigravity public secret decodes properly.
        val unmasked = AntigravityOAuthClient.unmaskPublicClientSecret()
        assertTrue(unmasked.startsWith("GOCSPX-"))
        assertEquals(35, unmasked.length)

        // Verify JWT extraction on Codex token exchange via MockWebServer.
        val header = Base64.getUrlEncoder().withoutPadding().encodeToString("""{"alg":"none"}""".toByteArray())
        val payload = Base64.getUrlEncoder().withoutPadding().encodeToString(
            """{"email":"dev@example.com","https://api.openai.com/auth":{"chatgpt_account_id":"acct_777","chatgpt_plan_type":"plus"}}""".toByteArray()
        )
        val fakeJwt = "$header.$payload.sig"

        MockWebServer().use { server ->
            server.enqueue(
                MockResponse().setBody(
                    """{"access_token":"acc-1","refresh_token":"ref-1","id_token":"$fakeJwt","expires_in":3600}"""
                )
            )
            server.start()

            val plainClient = OkHttpClient()
            val codexClient = CodexOAuthClient(
                http = plainClient,
                tokenUrl = server.url("/oauth/token").toString(),
                nowProvider = { 1_000_000L }
            )
            val codexBundle = codexClient.exchangeAuthorizationCode("code-1", "http://localhost:1455/auth/callback", "ver-1")
            assertEquals("acc-1", codexBundle.accessToken)
            assertEquals("ref-1", codexBundle.refreshToken)
            assertEquals("dev@example.com", codexBundle.email)
            assertEquals("acct_777", codexBundle.accountId)
            assertEquals("plus", codexBundle.planType)

            // Verify refresh lead policy: fresh token does not refresh; within 10m lead or >8d age does refresh.
            assertFalse(OAuthTokenManager.needsRefresh(Protocol.Codex, codexBundle, nowMillis = 1_000_000L + 60_000L))
            assertTrue(OAuthTokenManager.needsRefresh(Protocol.Codex, codexBundle, nowMillis = codexBundle.expiresAtMillis - 300_000L))
            assertTrue(
                OAuthTokenManager.needsRefresh(
                    Protocol.Codex,
                    codexBundle.copy(expiresAtMillis = Long.MAX_VALUE),
                    nowMillis = 1_000_000L + CodexOAuthClient.MAX_REFRESH_AGE_MS
                )
            )

            // Verify Antigravity project bootstrap (loadCodeAssist -> onboardUser).
            MockWebServer().use { agS ->
                agS.enqueue(MockResponse().setBody("""{"access_token":"g-acc","refresh_token":"g-ref","expires_in":3600}"""))
                agS.enqueue(MockResponse().setBody("""{"email":"user@gmail.com"}"""))
                agS.enqueue(MockResponse().setBody("""{"allowedTiers":[{"id":"legacy-tier","isDefault":true}]}"""))
                agS.enqueue(MockResponse().setBody("""{"done":true,"response":{"cloudaicompanionProject":"ag-proj-42"}}"""))
                agS.start()
                val agOAuth = AntigravityOAuthClient(
                    http = plainClient,
                    tokenUrl = agS.url("/token").toString(),
                    userInfoUrl = agS.url("/userinfo").toString(),
                    controlBaseUrl = agS.url("/").toString()
                )
                val agBundle = agOAuth.exchangeAndBootstrap("g-code", "http://127.0.0.1:1234/callback")
                assertEquals("g-acc", agBundle.accessToken)
                assertEquals("user@gmail.com", agBundle.email)
                assertEquals("ag-proj-42", agBundle.projectId)
            }
        }
    }

    private fun resolved(
        protocol: Protocol,
        modelId: String,
        effort: String? = null,
        baseUrl: String = protocol.defaultUrl
    ): ResolvedModel {
        val model = ModelConfig(
            id = modelId,
            supportsImages = true,
            supportsTools = true,
            supportsWebSearch = true,
            efforts = listOfNotNull(effort),
            defaultEffort = effort,
            effortRequestSpec = protocol.defaultEffortSpec
        )
        val provider = ProviderConfig(
            label = protocol.label,
            protocol = protocol,
            baseUrl = baseUrl,
            models = listOf(model)
        )
        return ResolvedModel(provider, model, effort)
    }

    private suspend fun withHttpsServer(block: suspend (MockWebServer, OkHttpClient) -> Unit) {
        val certificate = HeldCertificate.Builder()
            .addSubjectAlternativeName("localhost")
            .addSubjectAlternativeName("127.0.0.1")
            .build()
        val serverTls = HandshakeCertificates.Builder().heldCertificate(certificate).build()
        val clientTls = HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
        MockWebServer().use { server ->
            server.useHttps(serverTls.sslSocketFactory(), false)
            server.start()
            val client = OkHttpClient.Builder()
                .sslSocketFactory(clientTls.sslSocketFactory(), clientTls.trustManager)
                .followRedirects(false)
                .build()
            block(server, client)
        }
    }
}
