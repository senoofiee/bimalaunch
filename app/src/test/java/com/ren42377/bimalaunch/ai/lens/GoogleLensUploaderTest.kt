package com.ren42377.bimalaunch.ai.lens

import kotlinx.coroutines.runBlocking
import okhttp3.CookieJar
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleLensUploaderTest {
    @Test
    fun postsMultipartImageAndFollowsRedirectChain() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "/hop1"))
            server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "/search?vsrid=abc123"))
            server.enqueue(MockResponse().setResponseCode(200).setBody("<html>results</html>"))
            server.start()

            val uploader = GoogleLensUploader(
                client = GoogleLensUploader.createClient(CookieJar.NO_COOKIES),
                uploadEndpoint = server.url("/upload").toString()
            )
            val result = uploader.upload(
                jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x01, 0x02),
                userAgent = "TestAgent/1.0",
                timestampMs = 123456L
            )

            assertEquals(server.url("/search?vsrid=abc123").toString(), result)
            val firstRequest = server.takeRequest()
            assertEquals("POST", firstRequest.method)
            assertTrue(firstRequest.path.orEmpty().startsWith("/upload?hl=id&re=df&st=123456&ep=gisbubb"))
            assertEquals("TestAgent/1.0", firstRequest.getHeader("User-Agent"))
            assertTrue(firstRequest.body.readUtf8().contains("name=\"encoded_image\""))
        }
    }

    @Test
    fun fallsBackToHtmlUrlWhenLocationHeaderIsAbsent() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val targetUrl = server.url("/search?p=htmlfallback").toString()
            server.enqueue(MockResponse().setResponseCode(200).setBody("""<meta content="0;url=$targetUrl">"""))
            server.enqueue(MockResponse().setResponseCode(200).setBody("<html>final</html>"))

            val uploader = GoogleLensUploader(
                client = GoogleLensUploader.createClient(CookieJar.NO_COOKIES),
                uploadEndpoint = server.url("/upload").toString(),
                htmlFallbackPattern = Regex("http://[^\"'\\s<>]+/search[^\"'\\s<>]*")
            )
            val result = uploader.upload(
                jpeg = byteArrayOf(1, 2, 3),
                userAgent = "TestAgent/1.0"
            )
            assertEquals(targetUrl, result)
        }
    }
}
