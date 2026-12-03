package com.ren42377.bimalaunch.ui.exam

import android.webkit.WebView
import java.io.File
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Extracts rendered text from the active exam [WebView] without evaluating JavaScript.
 * Uses Android WebView's native MHTML archive serializer ([WebView.saveWebArchive]) and
 * parses visible HTML text offline via [MhtmlTextExtractor].
 */
object WebViewTextExtractor {
    private const val ARCHIVE_TIMEOUT_MS = 4_000L

    suspend fun extractVisibleText(webView: WebView): String? {
        val cacheDir = webView.context.cacheDir
        val tempFile = File(cacheDir, "bima_page_${System.nanoTime()}.mht")
        return try {
            val savedPath = withTimeoutOrNull(ARCHIVE_TIMEOUT_MS) {
                withContext<String?>(Dispatchers.Main.immediate) {
                    if (webView.url.isNullOrBlank()) return@withContext null
                    suspendCancellableCoroutine<String?> { continuation ->
                        runCatching {
                            webView.saveWebArchive(tempFile.absolutePath, false) { resultPath ->
                                if (continuation.isActive) {
                                    continuation.resume(resultPath)
                                }
                            }
                        }.onFailure {
                            if (continuation.isActive) {
                                continuation.resume(null)
                            }
                        }
                    }
                }
            }

            val targetFile = savedPath?.let { path -> File(path) }?.takeIf { it.isFile }
                ?: return null
            val extracted = withContext(Dispatchers.IO) {
                val bytes = targetFile.readBytes()
                MhtmlTextExtractor.extractTextFromMhtml(bytes)
            }
            extracted.takeIf { it.isNotBlank() }
        } finally {
            runCatching { tempFile.delete() }
        }
    }
}
