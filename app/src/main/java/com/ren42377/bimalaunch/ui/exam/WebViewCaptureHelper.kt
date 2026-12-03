package com.ren42377.bimalaunch.ui.exam

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.PixelCopy
import android.view.Window
import android.webkit.WebView
import com.ren42377.bimalaunch.ai.auto.AutoCapturedFrame
import com.ren42377.bimalaunch.ai.tools.WebViewCaptureResult
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * Captures the currently visible exam WebView viewport without extra Android permissions.
 * Prefers [PixelCopy] for hardware-accelerated / Canvas-rendered WebGL content and falls back
 * to direct [WebView.draw] when a window surface cannot be copied.
 */
object WebViewCaptureHelper {
    private const val MAX_CAPTURE_EDGE_PX = 1440
    private const val JPEG_QUALITY = 85

    /**
     * Suspends for [count] Choreographer VSync frames without requiring a Compose
     * MonotonicFrameClock in the caller's CoroutineContext.
     */
    suspend fun awaitNextFrames(count: Int = 2) {
        withContext(Dispatchers.Main.immediate) {
            repeat(count.coerceAtLeast(1)) {
                suspendCancellableCoroutine<Unit> { continuation ->
                    val choreographer = Choreographer.getInstance()
                    val callback = Choreographer.FrameCallback {
                        if (continuation.isActive) {
                            continuation.resume(Unit)
                        }
                    }
                    choreographer.postFrameCallback(callback)
                    continuation.invokeOnCancellation {
                        choreographer.removeFrameCallback(callback)
                    }
                }
            }
        }
    }

    suspend fun captureBitmap(webView: WebView, window: Window? = webView.context.findActivityWindow()): Bitmap? {
        return withContext(Dispatchers.Main.immediate) {
            val width = webView.width
            val height = webView.height
            if (width <= 0 || height <= 0 || !webView.isAttachedToWindow) {
                return@withContext null
            }
            val (targetWidth, targetHeight) = scaledDimensions(width, height, MAX_CAPTURE_EDGE_PX)
            val copied = if (window != null) {
                tryPixelCopy(webView, window, width, height, targetWidth, targetHeight)
            } else {
                null
            }
            copied ?: fallbackCanvasCapture(webView, width, height, targetWidth, targetHeight)
        }
    }

    /**
     * Captures the WebView directly via [WebView.draw] so continuous Always On detection
     * never includes in-app Float panels or detection bounding boxes and needs no UI hiding.
     */
    suspend fun captureDirectFrame(webView: WebView): AutoCapturedFrame? {
        return withContext(Dispatchers.Main.immediate) {
            val width = webView.width
            val height = webView.height
            if (width <= 0 || height <= 0 || !webView.isAttachedToWindow) {
                return@withContext null
            }
            val (targetWidth, targetHeight) = scaledDimensions(width, height, MAX_CAPTURE_EDGE_PX)
            val bitmap = fallbackCanvasCapture(webView, width, height, targetWidth, targetHeight)
                ?: return@withContext null
            AutoCapturedFrame(
                bitmap = bitmap,
                overlayWidth = width.toFloat(),
                overlayHeight = height.toFloat()
            )
        }
    }

    suspend fun captureJpeg(
        webView: WebView,
        window: Window? = webView.context.findActivityWindow()
    ): WebViewCaptureResult? {
        val pageMeta = withContext(Dispatchers.Main.immediate) {
            (webView.url.orEmpty()) to (webView.title.orEmpty())
        }
        val bitmap = captureBitmap(webView, window) ?: return null
        return try {
            withContext(Dispatchers.Default) {
                val output = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)
                WebViewCaptureResult(
                    jpeg = output.toByteArray(),
                    width = bitmap.width,
                    height = bitmap.height,
                    url = pageMeta.first,
                    title = pageMeta.second
                )
            }
        } finally {
            bitmap.recycle()
        }
    }

    private suspend fun tryPixelCopy(
        webView: WebView,
        window: Window,
        sourceWidth: Int,
        sourceHeight: Int,
        targetWidth: Int,
        targetHeight: Int
    ): Bitmap? {
        val location = IntArray(2)
        webView.getLocationInWindow(location)
        val decor = window.decorView
        val left = location[0].coerceAtLeast(0)
        val top = location[1].coerceAtLeast(0)
        val right = (location[0] + sourceWidth).coerceAtMost(decor.width.takeIf { it > 0 } ?: (location[0] + sourceWidth))
        val bottom = (location[1] + sourceHeight).coerceAtMost(decor.height.takeIf { it > 0 } ?: (location[1] + sourceHeight))
        if (right <= left || bottom <= top) return null

        val destBitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
        val srcRect = Rect(left, top, right, bottom)
        val resultCode = suspendCancellableCoroutine<Int> { continuation ->
            runCatching {
                PixelCopy.request(
                    window,
                    srcRect,
                    destBitmap,
                    { code ->
                        if (continuation.isActive) {
                            continuation.resume(code)
                        } else {
                            destBitmap.recycle()
                        }
                    },
                    Handler(Looper.getMainLooper())
                )
            }.onFailure {
                if (continuation.isActive) {
                    continuation.resume(PixelCopy.ERROR_UNKNOWN)
                }
            }
        }
        return if (resultCode == PixelCopy.SUCCESS) {
            destBitmap
        } else {
            destBitmap.recycle()
            null
        }
    }

    private fun fallbackCanvasCapture(
        webView: WebView,
        sourceWidth: Int,
        sourceHeight: Int,
        targetWidth: Int,
        targetHeight: Int
    ): Bitmap? {
        return runCatching {
            val bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.scale(targetWidth.toFloat() / sourceWidth, targetHeight.toFloat() / sourceHeight)
            canvas.translate(-webView.scrollX.toFloat(), -webView.scrollY.toFloat())
            webView.draw(canvas)
            bitmap
        }.getOrNull()
    }

    private fun scaledDimensions(width: Int, height: Int, maxEdge: Int): Pair<Int, Int> {
        val maxDim = max(width, height)
        if (maxDim <= maxEdge) return width to height
        val scale = maxEdge.toFloat() / maxDim.toFloat()
        return (width * scale).roundToInt().coerceAtLeast(1) to
            (height * scale).roundToInt().coerceAtLeast(1)
    }

    private tailrec fun Context.findActivityWindow(): Window? = when (this) {
        is Activity -> window
        is ContextWrapper -> baseContext.findActivityWindow()
        else -> null
    }
}
