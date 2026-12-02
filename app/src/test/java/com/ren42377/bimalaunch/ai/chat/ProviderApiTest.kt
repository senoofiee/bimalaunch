package com.ren42377.bimalaunch.ai.chat

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.net.InetAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class ProviderApiTest {
    @Test
    fun streamsFromConfiguredEndpointAndCancelsAfterFirstChunk() = runBlocking {
        withServer { server, client ->
            server.enqueue(
                MockResponse()
                    .setBody(
                        "data: {\"choices\":[{\"delta\":{\"content\":\"Halo\"}}]}\n\n" +
                            "data: {\"choices\":[{\"delta\":{\"content\":\" berikutnya\"}}]}\n\n"
                    )
                    .throttleBody(53, 1, TimeUnit.SECONDS)
            )
            val resolved = resolved(server)
            val events = withTimeout(8000) {
                ProviderApi({ ByteArray(0) }, client).stream(
                    resolved, "test-key", listOf(Message(Role.User, "Hai")), emptyList()
                ).take(1).toList()
            }

            val sent = server.takeRequest(1, TimeUnit.SECONDS)!!
            assertEquals("/v1/chat/completions", sent.path)
            assertEquals("Bearer test-key", sent.getHeader("Authorization"))
            assertEquals(StreamUpdate.Text("Halo"), events.single())
        }
    }

    @Test
    fun cancelsStalledStreamingResponseImmediately() = runBlocking {
        val certificate = HeldCertificate.Builder()
            .addSubjectAlternativeName("localhost")
            .addSubjectAlternativeName("127.0.0.1")
            .build()
        val serverTls = HandshakeCertificates.Builder().heldCertificate(certificate).build()
        val clientTls = HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
        val releaseServer = CountDownLatch(1)
        val serverSocket = serverTls.sslContext().serverSocketFactory
            .createServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val serverThread = Thread({
            runCatching {
                serverSocket.accept().use { socket ->
                    val input = BufferedInputStream(socket.getInputStream())
                    val headers = StringBuilder()
                    var contentLength = 0
                    while (true) {
                        val b = input.read()
                        if (b == -1) break
                        headers.append(b.toChar())
                        if (headers.length >= 4 && headers.endsWith("\r\n\r\n")) break
                    }
                    for (line in headers.toString().split("\r\n")) {
                        if (line.startsWith("Content-Length:", ignoreCase = true)) {
                            contentLength = line.substringAfter(':').trim().toIntOrNull() ?: 0
                        }
                    }
                    var remaining = contentLength
                    val discard = ByteArray(1024)
                    while (remaining > 0) {
                        val read = input.read(discard, 0, minOf(discard.size, remaining))
                        if (read == -1) break
                        remaining -= read
                    }
                    val response = "HTTP/1.1 200 OK\r\n" +
                        "Content-Type: text/event-stream\r\n" +
                        "Connection: close\r\n" +
                        "\r\n" +
                        "data: {\"choices\":[{\"delta\":{\"content\":\"Halo\"}}]}\n\n"
                    val out = socket.getOutputStream()
                    out.write(response.toByteArray(Charsets.UTF_8))
                    out.flush()
                    releaseServer.await(10, TimeUnit.SECONDS)
                }
            }
        }, "test-stalled-sse").apply { isDaemon = true }
        serverThread.start()

        val client = OkHttpClient.Builder()
            .sslSocketFactory(clientTls.sslSocketFactory(), clientTls.trustManager)
            .followRedirects(false)
            .retryOnConnectionFailure(false)
            .build()
        val model = ModelConfig(id = "demo")
        val resolved = ResolvedModel(
            provider = ProviderConfig(
                label = "Gateway",
                protocol = Protocol.OpenAiCompatible,
                baseUrl = "https://127.0.0.1:${serverSocket.localPort}/v1",
                models = listOf(model)
            ),
            model = model,
            effort = null
        )
        val firstEvent = CompletableDeferred<StreamUpdate>()
        val job = launch(Dispatchers.Default) {
            ProviderApi({ ByteArray(0) }, client).stream(
                resolved, "test-key", listOf(Message(Role.User, "Hai")), emptyList()
            ).collect { update ->
                if (!firstEvent.isCompleted) firstEvent.complete(update)
            }
        }
        try {
            assertEquals(StreamUpdate.Text("Halo"), withTimeout(4_000) { firstEvent.await() })
            val cancelStarted = System.nanoTime()
            withTimeout(3_000) { job.cancelAndJoin() }
            val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - cancelStarted)
            assertTrue("Expected immediate stream cancellation, took ${elapsedMs}ms", elapsedMs < 2_000L)
        } finally {
            job.cancel()
            releaseServer.countDown()
            runCatching { serverSocket.close() }
            client.dispatcher.executorService.shutdown()
            client.connectionPool.evictAll()
        }
    }

    @Test
    fun cancelsDelayedResponseHeadersImmediately() = runBlocking {
        withServer { server, client ->
            val requestReceived = CountDownLatch(1)
            val releaseServer = CountDownLatch(1)
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    requestReceived.countDown()
                    releaseServer.await(10, TimeUnit.SECONDS)
                    return MockResponse()
                        .setHeader("Content-Type", "text/event-stream")
                        .setBody("data: {\"choices\":[{\"delta\":{\"content\":\"Halo\"},\"finish_reason\":\"stop\"}]}\n\n")
                }
            }
            val target = resolved(server)
            val job = launch(Dispatchers.Default) {
                ProviderApi({ ByteArray(0) }, client).stream(
                    target, "test-key", listOf(Message(Role.User, "Hai")), emptyList()
                ).collect {}
            }
            try {
                assertTrue(requestReceived.await(4, TimeUnit.SECONDS))
                val cancelStarted = System.nanoTime()
                withTimeout(3_000) { job.cancelAndJoin() }
                val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - cancelStarted)
                assertTrue("Expected immediate header-wait cancellation, took ${elapsedMs}ms", elapsedMs < 2_000L)
            } finally {
                job.cancel()
                releaseServer.countDown()
            }
        }
    }

    @Test
    fun completesStreamingAndEmitsThinkingFromHttpsGateway() = runBlocking {
        withServer { server, client ->
            server.enqueue(
                MockResponse().setHeader("Content-Type", "text/event-stream")
                    .setBody(
                        "data: {\"choices\":[{\"delta\":{\"reasoning_content\":\"Hmm\"}}]}\n\n" +
                            "data: {\"choices\":[{\"delta\":{\"content\":\"Halo\"},\"finish_reason\":\"stop\"}]}\n\n"
                    )
            )
            val events = ProviderApi({ ByteArray(0) }, client).stream(
                resolved(server), "test-key", listOf(Message(Role.User, "Hai")), emptyList()
            ).toList()
            assertEquals(StreamUpdate.Thinking("Hmm"), events[0])
            assertEquals(StreamUpdate.Text("Halo"), events[1])
            assertTrue(events.last() is StreamUpdate.Done)
            assertEquals("Halo", (events.last() as StreamUpdate.Done).message.text)
        }
    }

    @Test
    fun discoversModelsAndDetectsEffortFamilies() = runBlocking {
        withServer { server, client ->
            server.enqueue(
                MockResponse().setHeader("Content-Type", "application/json")
                    .setBody("""{"data":[{"id":"demo-low"},{"id":"demo-high"},{"id":"plain"}]}""")
            )
            val models = ProviderApi({ ByteArray(0) }, client).discoverModels(
                Protocol.OpenAiCompatible,
                server.url("/v1").toString(),
                "test-key"
            )
            val family = models.first { it.id == "demo" }
            assertEquals(listOf("low", "high"), family.detectedEfforts)
            assertEquals(EffortRequestSpec.MODEL_SUFFIX, family.suggestedEffortSpec)
        }
    }

    private fun resolved(server: MockWebServer): ResolvedModel {
        val model = ModelConfig(id = "demo")
        val provider = ProviderConfig(
            label = "Gateway",
            protocol = Protocol.OpenAiCompatible,
            baseUrl = server.url("/v1").toString(),
            models = listOf(model)
        )
        return ResolvedModel(provider, model, null)
    }

    private suspend fun withServer(block: suspend (MockWebServer, OkHttpClient) -> Unit) {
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
