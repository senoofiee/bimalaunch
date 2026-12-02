package com.ren42377.bimalaunch.ai.tools

import com.ren42377.bimalaunch.ai.chat.Attachment
import com.ren42377.bimalaunch.ai.chat.ModelConfig
import com.ren42377.bimalaunch.ai.chat.ToolCall
import com.ren42377.bimalaunch.ai.chat.obj
import com.ren42377.bimalaunch.ai.chat.str
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebViewToolsTest {
    @Test
    fun definitionsExposeOnlyVisualCaptureAndChatImageRecall() {
        val allNames = WebViewTools.definitionsFor(
            includeCaptureWebView = true,
            includeViewChatImages = true
        ).map { it.name }
        assertEquals(listOf("capture_webview", "view_chat_images"), allNames)
        assertFalse("read_webview_text" in allNames)
        assertFalse("capture_screen" in allNames)

        assertEquals(
            listOf("view_chat_images"),
            WebViewTools.definitionsFor(includeCaptureWebView = false, includeViewChatImages = true).map { it.name }
        )
        assertTrue(
            WebViewTools.definitionsFor(includeCaptureWebView = false, includeViewChatImages = false).isEmpty()
        )
    }

    @Test
    fun captureWebViewValidatesModelHostAndByteBudgetAndSavesAttachment() = runBlocking {
        var savedName: String? = null
        var savedBytes: ByteArray? = null
        val tools = WebViewTools { name, mime, bytes ->
            savedName = name
            savedBytes = bytes
            Attachment(id = "att-1", name = name, mime = mime, size = bytes.size)
        }
        val call = ToolCall(
            id = "call-1",
            name = WebViewTools.CAPTURE_WEBVIEW,
            arguments = obj("reason" to str("Periksa soal nomor 3"))
        )

        val noImageModel = ModelConfig(id = "text-only", supportsImages = false, supportsTools = true)
        val noImageOutcome = tools.runCaptureWebView(call, noImageModel, 1024, host = null)
        assertFalse(noImageOutcome.ok)
        assertNull(noImageOutcome.attachment)

        val imageModel = ModelConfig(id = "vision", supportsImages = true, supportsTools = true)
        val missingHostOutcome = tools.runCaptureWebView(call, imageModel, 1024, host = null)
        assertFalse(missingHostOutcome.ok)

        val nullHost = object : WebViewToolsHost {
            override suspend fun captureWebViewScreenshot(): WebViewCaptureResult? = null
        }
        assertFalse(tools.runCaptureWebView(call, imageModel, 1024, host = nullHost).ok)

        val sampleJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x01, 0x02, 0x03)
        val activeHost = object : WebViewToolsHost {
            override suspend fun captureWebViewScreenshot(): WebViewCaptureResult {
                return WebViewCaptureResult(
                    jpeg = sampleJpeg,
                    width = 1080,
                    height = 1920,
                    url = "https://cbt.example.sch.id/exam",
                    title = "Ujian Akhir"
                )
            }
        }

        val budgetExceeded = tools.runCaptureWebView(call, imageModel, remainingAttachmentBytes = 2, host = activeHost)
        assertFalse(budgetExceeded.ok)
        assertNull(budgetExceeded.attachment)

        val success = tools.runCaptureWebView(call, imageModel, remainingAttachmentBytes = 1024, host = activeHost)
        assertTrue(success.ok)
        assertNotNull(success.attachment)
        assertEquals("webview-capture.jpg", savedName)
        assertTrue(savedBytes.contentEquals(sampleJpeg))
        assertEquals("Periksa soal nomor 3", success.displayArgument)
        assertTrue(success.text.contains("Viewport size: 1080x1920 px"))
        assertTrue(success.text.contains("Page title: Ujian Akhir"))
        assertTrue(success.text.contains("Page URL: https://cbt.example.sch.id/exam"))
    }
}
