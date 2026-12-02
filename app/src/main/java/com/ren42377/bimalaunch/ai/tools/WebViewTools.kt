package com.ren42377.bimalaunch.ai.tools

import com.ren42377.bimalaunch.ai.chat.Attachment
import com.ren42377.bimalaunch.ai.chat.ChatStorage
import com.ren42377.bimalaunch.ai.chat.ModelConfig
import com.ren42377.bimalaunch.ai.chat.ToolCall
import com.ren42377.bimalaunch.ai.chat.ToolDefinition
import com.ren42377.bimalaunch.ai.chat.obj
import com.ren42377.bimalaunch.ai.chat.str
import com.ren42377.bimalaunch.ai.chat.string
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ToolOutcome(
    val text: String,
    val attachment: Attachment? = null,
    val recalledAttachments: List<Attachment> = emptyList(),
    val displayArgument: String = "",
    val ok: Boolean = true
)

class WebViewCaptureResult(
    val jpeg: ByteArray,
    val width: Int,
    val height: Int,
    val url: String = "",
    val title: String = ""
)

/**
 * Host contract bound by ExamWebViewScreen so AI chat can request visual captures
 * of the active exam WebView without Android screen-capture or accessibility permissions.
 */
interface WebViewToolsHost {
    suspend fun captureWebViewScreenshot(): WebViewCaptureResult?
}

/**
 * Provides visual-only WebView tools and chat image recall for the in-WebView assistant.
 * Phone-use, device file management, and DOM text extraction are intentionally omitted.
 */
class WebViewTools internal constructor(
    private val saveImageAttachment: suspend (name: String, mime: String, bytes: ByteArray) -> Attachment
) {
    constructor(storage: ChatStorage) : this(storage::saveGeneratedAttachment)

    suspend fun runCaptureWebView(
        call: ToolCall,
        model: ModelConfig,
        remainingAttachmentBytes: Int,
        host: WebViewToolsHost?
    ): ToolOutcome = withContext(Dispatchers.IO) {
        val reason = call.arguments.string("reason")
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.take(80)
        val argLabel = reason ?: "Halaman WebView"
        if (!model.supportsImages) {
            return@withContext ToolOutcome(
                text = "Model ini tidak mendukung gambar sehingga tampilan WebView tidak dapat ditangkap.",
                displayArgument = argLabel,
                ok = false
            )
        }
        val activeHost = host
            ?: return@withContext ToolOutcome(
                text = "Tampilan WebView belum aktif untuk ditangkap.",
                displayArgument = argLabel,
                ok = false
            )
        val captured = activeHost.captureWebViewScreenshot()
            ?: return@withContext ToolOutcome(
                text = "Gagal mengambil tangkapan layar WebView.",
                displayArgument = argLabel,
                ok = false
            )
        if (captured.jpeg.size > remainingAttachmentBytes) {
            return@withContext ToolOutcome(
                text = "Ukuran tangkapan layar WebView melebihi batas lampiran percakapan.",
                displayArgument = argLabel,
                ok = false
            )
        }
        val attachment = saveImageAttachment("webview-capture.jpg", "image/jpeg", captured.jpeg)
        val summary = buildString {
            appendLine("WebView screenshot captured and attached.")
            appendLine("Viewport size: ${captured.width}x${captured.height} px")
            if (captured.title.isNotBlank()) {
                appendLine("Page title: ${captured.title}")
            }
            if (captured.url.isNotBlank()) {
                appendLine("Page URL: ${captured.url}")
            }
        }.trimEnd()
        ToolOutcome(
            text = summary,
            attachment = attachment,
            displayArgument = argLabel,
            ok = true
        )
    }

    companion object {
        const val CAPTURE_WEBVIEW = "capture_webview"
        const val VIEW_CHAT_IMAGES = "view_chat_images"

        val names = setOf(CAPTURE_WEBVIEW, VIEW_CHAT_IMAGES)

        val captureWebViewDefinition: ToolDefinition = ToolDefinition(
            name = CAPTURE_WEBVIEW,
            description = "Capture a visual screenshot of the current exam WebView page so you can inspect what is rendered on screen.",
            schema = obj(
                "type" to str("object"),
                "properties" to obj(
                    "reason" to obj(
                        "type" to str("string"),
                        "description" to str("Optional brief note explaining what you want to check in the WebView.")
                    )
                )
            )
        )

        val viewChatImagesDefinition: ToolDefinition = ToolDefinition(
            name = VIEW_CHAT_IMAGES,
            description = "Inspect older images stored in this chat whose full pixels were replaced with compact fingerprints (such as img_a1b2c3d4e5) to keep requests fast. Pass list_only=true to list all saved chat images with their fingerprints, or pass fingerprints=[...] with as many fingerprints as you want to view them inline.",
            schema = obj(
                "type" to str("object"),
                "properties" to obj(
                    "fingerprints" to obj(
                        "type" to str("array"),
                        "description" to str("List of one or more image fingerprints (for example ['img_a1b2c3d4e5']) to load inline."),
                        "items" to obj("type" to str("string"))
                    ),
                    "list_only" to obj(
                        "type" to str("boolean"),
                        "description" to str("Optional. If true, return a catalog of all saved images in this chat with their fingerprints and metadata without loading image pixels.")
                    ),
                    "comment" to obj(
                        "type" to str("string"),
                        "description" to str("Optional short label describing why the archived images are being reopened.")
                    )
                )
            )
        )

        fun definitionsFor(
            includeCaptureWebView: Boolean,
            includeViewChatImages: Boolean
        ): List<ToolDefinition> = buildList {
            if (includeCaptureWebView) {
                add(captureWebViewDefinition)
            }
            if (includeViewChatImages) {
                add(viewChatImagesDefinition)
            }
        }
    }
}
