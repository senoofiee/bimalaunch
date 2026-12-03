package com.ren42377.bimalaunch.ui.exam

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.SystemClock
import android.view.ActionMode
import android.view.MotionEvent
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.ren42377.bimalaunch.R
import com.ren42377.bimalaunch.ai.auto.AutoCapturedFrame
import com.ren42377.bimalaunch.ai.auto.AutoController
import com.ren42377.bimalaunch.ai.auto.AutoDetectorConfig
import com.ren42377.bimalaunch.ai.auto.AutoScrollPosition
import com.ren42377.bimalaunch.ai.auto.AutoWebViewHost
import com.ren42377.bimalaunch.ai.auto.VisualFrameFingerprint
import com.ren42377.bimalaunch.ai.auto.VisualFrameFingerprintFactory
import com.ren42377.bimalaunch.ai.chat.ChatController
import com.ren42377.bimalaunch.ai.tools.WebViewCaptureResult
import com.ren42377.bimalaunch.ai.tools.WebViewToolsHost
import com.ren42377.bimalaunch.bridge.ExamPinningState
import com.ren42377.bimalaunch.bridge.WebAppInterface
import com.ren42377.bimalaunch.ui.ai.BimaModalOverlay
import com.ren42377.bimalaunch.ui.strings.AppStrings
import com.ren42377.bimalaunch.ui.theme.BimaTheme
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Fullscreen CBT exam WebView screen with JSBridge integration, custom User-Agent and
 * AppSignature support (including Cordova AppSignature shim), and error fallback.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ExamWebViewScreen(
    activity: ComponentActivity,
    launchUrl: String,
    customUserAgent: String,
    customAppSignature: String,
    safeMode: Boolean,
    strings: AppStrings,
    chatController: ChatController,
    autoController: AutoController,
    overlayState: InWebViewFloatOverlayState,
    onPickImages: () -> Unit,
    onWebViewCreated: (WebView) -> Unit,
    onExitExam: () -> Unit
) {
    val colors = BimaTheme.colors
    val autoState = autoController.runtimeState
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var webViewUserAgent by remember { mutableStateOf<String?>(null) }
    var overlaySize by remember { mutableStateOf(IntSize.Zero) }
    var hasMainFrameError by remember { mutableStateOf(false) }
    var showExitConfirmDialog by remember { mutableStateOf(false) }

    val webViewHost = remember(overlayState, activity) {
        object : WebViewToolsHost {
            override suspend fun captureWebViewScreenshot(): WebViewCaptureResult? {
                val webView = webViewRef ?: return null
                return overlayState.withHiddenForCapture {
                    WebViewCaptureHelper.captureJpeg(webView, activity.window)
                }
            }
        }
    }

    val autoHost = remember(overlayState, activity, autoController, safeMode) {
        object : AutoWebViewHost {
            override suspend fun captureDetectorFrame(): AutoCapturedFrame? {
                val webView = webViewRef ?: return null
                awaitWebViewFrame(webView)
                return WebViewCaptureHelper.captureDirectFrame(webView)
            }

            override suspend fun captureVisionFrame(): AutoCapturedFrame? {
                val webView = webViewRef ?: return null
                awaitWebViewFrame(webView)
                val bitmap = overlayState.withHiddenForCapture {
                    WebViewCaptureHelper.captureBitmap(webView, activity.window)
                } ?: return null
                val ow = overlaySize.width.takeIf { it > 0 }?.toFloat()
                    ?: webView.width.toFloat().coerceAtLeast(1f)
                val oh = overlaySize.height.takeIf { it > 0 }?.toFloat()
                    ?: webView.height.toFloat().coerceAtLeast(1f)
                return AutoCapturedFrame(bitmap = bitmap, overlayWidth = ow, overlayHeight = oh)
            }

            override suspend fun clickAt(x: Float, y: Float): Boolean {
                return withContext(Dispatchers.Main.immediate) {
                    val view = webViewRef ?: return@withContext false
                    val now = SystemClock.uptimeMillis()
                    val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0)
                    val up = MotionEvent.obtain(now, now + 60, MotionEvent.ACTION_UP, x, y, 0)
                    try {
                        view.dispatchTouchEvent(down)
                        view.dispatchTouchEvent(up)
                        true
                    } finally {
                        down.recycle()
                        up.recycle()
                    }
                }
            }

            override suspend fun scrollTo(position: AutoScrollPosition): Boolean {
                return withContext(Dispatchers.Main.immediate) {
                    val view = webViewRef ?: return@withContext false
                    @Suppress("DEPRECATION")
                    val maxScroll = ((view.contentHeight * view.scale).toInt() - view.height)
                        .coerceAtLeast(0)
                    val target = when (position) {
                        AutoScrollPosition.TOP -> 0
                        AutoScrollPosition.MIDDLE -> maxScroll / 2
                        AutoScrollPosition.BOTTOM -> maxScroll
                    }
                    view.scrollTo(view.scrollX, target)
                    true
                }
            }

            override suspend fun evaluateJavascript(script: String): String? {
                if (safeMode) return null
                return withContext(Dispatchers.Main.immediate) {
                    val view = webViewRef ?: return@withContext null
                    suspendCancellableCoroutine { continuation ->
                        view.evaluateJavascript(script) { value ->
                            if (continuation.isActive) {
                                continuation.resume(value)
                            }
                        }
                    }
                }
            }

            override fun userAgentString(): String? = webViewUserAgent

            override fun cookieForUrl(url: String): String? =
                runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull()
        }
    }

    DisposableEffect(chatController, webViewHost, autoController, autoHost) {
        chatController.webViewHost = webViewHost
        autoController.webViewHost = autoHost
        onDispose {
            if (chatController.webViewHost === webViewHost) {
                chatController.webViewHost = null
            }
            if (autoController.webViewHost === autoHost) {
                autoController.webViewHost = null
            }
        }
    }

    LaunchedEffect(autoState.detectRequestSerial) {
        if (autoState.detectRequestSerial == 0) return@LaunchedEffect
        val webView = webViewRef
        if (webView == null) {
            autoState.markError("WebView belum siap")
            return@LaunchedEffect
        }
        awaitWebViewFrame(webView)
        val frame = WebViewCaptureHelper.captureDirectFrame(webView)
        if (frame == null) {
            autoState.markError("Gagal menangkap WebView")
            return@LaunchedEffect
        }
        autoController.detectFrame(frame, updateOverlayState = true).onFailure {
            autoState.markError("Deteksi model gagal")
        }
    }

    LaunchedEffect(webViewRef, autoState.alwaysOnEnabled) {
        val webView = webViewRef ?: return@LaunchedEffect
        if (!autoState.alwaysOnEnabled) return@LaunchedEffect

        var lastFingerprint: VisualFrameFingerprint? = null
        var lastConfig: AutoDetectorConfig? = null

        while (isActive && autoState.alwaysOnEnabled) {
            awaitWebViewFrame(webView)
            val frame = WebViewCaptureHelper.captureDirectFrame(webView)
            if (frame == null) {
                autoState.markError("Gagal menangkap WebView")
                delay(CAPTURE_RETRY_DELAY_MS)
                continue
            }

            val currentFingerprint = runCatching {
                withContext(Dispatchers.Default) {
                    frame.bitmap.createVisualFingerprint()
                }
            }.getOrNull()

            if (currentFingerprint == null) {
                frame.bitmap.recycle()
                autoState.markError("Gagal memeriksa frame")
                delay(CAPTURE_RETRY_DELAY_MS)
                continue
            }

            val currentConfig = autoController.settings.value.detectorConfig()
            val frameChanged = lastFingerprint?.let { prev ->
                VisualFrameFingerprintFactory.isDifferent(prev, currentFingerprint)
            } ?: true
            val configChanged = currentConfig != lastConfig

            if (!frameChanged && !configChanged) {
                frame.bitmap.recycle()
                delay(ALWAYS_ON_POLL_DELAY_MS)
                continue
            }

            val succeeded = autoController.detectFrame(frame, updateOverlayState = true).isSuccess
            if (succeeded) {
                lastFingerprint = currentFingerprint
                lastConfig = currentConfig
            } else {
                autoState.markError("Deteksi model gagal")
                delay(CAPTURE_RETRY_DELAY_MS)
            }
        }
    }

    val trimmedAppSignature = customAppSignature.trim()
    val appSignatureShimScript = remember(trimmedAppSignature) {
        if (trimmedAppSignature.isEmpty()) {
            null
        } else {
            val quotedSig = JSONObject.quote(trimmedAppSignature)
            """
            (function() {
                var sig = $quotedSig;
                window.cordova = window.cordova || {};
                window.cordova.plugins = window.cordova.plugins || {};
                window.cordova.plugins.AppSignature = {
                    getAppSignature: function(successCallback) {
                        if (typeof successCallback === "function") {
                            successCallback(sig);
                        }
                    }
                };
            })();
            """.trimIndent()
        }
    }

    BackHandler(enabled = true) {
        // Consume system back button and gestures so navigating back has no effect in exam mode.
    }

    val textSelectionScript = remember(safeMode) {
        if (safeMode) null else TEXT_SELECTION_SCRIPT
    }

    val visibilitySpoofScript = remember(safeMode) {
        if (safeMode) null else VISIBILITY_SPOOF_SCRIPT
    }

    val documentStartScript = remember(
        textSelectionScript,
        visibilitySpoofScript,
        appSignatureShimScript
    ) {
        listOfNotNull(textSelectionScript, visibilitySpoofScript, appSignatureShimScript)
            .joinToString(separator = "\n")
            .ifEmpty { null }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
        ) {
        AndroidView(
            factory = { _ ->
                val examWebView = ExamWebView(activity).apply {
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    isFocusable = true
                    isFocusableInTouchMode = true
                    isLongClickable = true
                    setOnTouchListener { view, event ->
                        if (event.actionMasked == MotionEvent.ACTION_DOWN && !view.hasFocus()) {
                            view.requestFocus()
                        }
                        false
                    }
                    val trimmedUa = customUserAgent.trim()
                    if (trimmedUa.isNotEmpty()) {
                        settings.userAgentString = if (
                            trimmedUa.startsWith("Mozilla/", ignoreCase = true)
                        ) {
                            trimmedUa
                        } else {
                            "${settings.userAgentString} $trimmedUa"
                        }
                    }

                    if (documentStartScript != null &&
                        WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
                    ) {
                        WebViewCompat.addDocumentStartJavaScript(
                            this,
                            documentStartScript,
                            setOf("*")
                        )
                    }

                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView?, url: String?) {
                            textSelectionScript?.let { script ->
                                view?.evaluateJavascript(script, null)
                            }
                        }

                        override fun onPageStarted(
                            view: WebView?,
                            url: String?,
                            favicon: android.graphics.Bitmap?
                        ) {
                            hasMainFrameError = false
                            // DOCUMENT_START_SCRIPT is the reliable early injection point.
                            // This fallback is best effort for WebView providers without it
                            // and may run after the page has registered its own listeners.
                            documentStartScript?.let { script ->
                                view?.evaluateJavascript(script, null)
                            }
                        }

                        override fun onReceivedError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            error: WebResourceError?
                        ) {
                            if (request?.isForMainFrame == true) {
                                hasMainFrameError = true
                            }
                        }
                    }
                    webChromeClient = WebChromeClient()
                    addJavascriptInterface(
                        WebAppInterface(
                            activity = activity,
                            customAppSignature = trimmedAppSignature,
                            safeMode = safeMode
                        ),
                        "JSBridge"
                    )
                    loadUrl(launchUrl)
                    webViewUserAgent = settings.userAgentString
                    webViewRef = this
                    onWebViewCreated(this)
                }
                FrameLayout(activity).apply {
                    addView(examWebView)
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .onSizeChanged { size ->
                    overlaySize = size
                    autoState.updateViewport(size.width.toFloat(), size.height.toFloat())
                }
        )

        AutoLabelOverlay(
            state = autoState,
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
        )

        if (hasMainFrameError) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.background)
                    .padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .clip(CircleShape)
                        .background(colors.surfaceCard),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_akar_alert),
                        contentDescription = null,
                        tint = colors.textPrimary,
                        modifier = Modifier.size(32.dp)
                    )
                }

                Spacer(modifier = Modifier.height(22.dp))

                Text(
                    text = strings.examLoadErrorTitle,
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.textPrimary,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = strings.examLoadErrorSubtitle,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.textSecondary,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(28.dp))

                Button(
                    onClick = {
                        hasMainFrameError = false
                        webViewRef?.reload()
                    },
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_akar_refresh),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = strings.examReloadButton,
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedButton(
                    onClick = onExitExam,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, colors.borderPrimary),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = colors.textPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    Text(
                        text = strings.examBackHomeButton,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }

        InWebViewFloatOverlay(
            state = overlayState,
            safeMode = safeMode,
            strings = strings,
            captureWebViewBitmap = {
                val webView = webViewRef ?: return@InWebViewFloatOverlay null
                WebViewCaptureHelper.captureBitmap(webView, activity.window)
            },
            extractWebViewText = {
                val webView = webViewRef ?: return@InWebViewFloatOverlay null
                WebViewTextExtractor.extractVisibleText(webView)
            },
            onTogglePinning = {
                ExamPinningState.toggleDevicePinning(activity, safeMode)
            },
            onPickImages = onPickImages,
            onExitToMainMenu = { showExitConfirmDialog = true },
            modifier = Modifier.fillMaxSize()
        )
        }

        ExamExitConfirmDialog(
            visible = showExitConfirmDialog,
            strings = strings,
            onDismiss = { showExitConfirmDialog = false },
            onConfirmExit = {
                showExitConfirmDialog = false
                onExitExam()
            }
        )
    }
}

/**
 * Confirmation modal shown when the user triggers exit from the floating menu
 * so exam sessions are not abandoned accidentally.
 */
@Composable
private fun ExamExitConfirmDialog(
    visible: Boolean,
    strings: AppStrings,
    onDismiss: () -> Unit,
    onConfirmExit: () -> Unit
) {
    val colors = BimaTheme.colors
    BimaModalOverlay(
        visible = visible,
        onDismiss = onDismiss,
        maxWidth = 380.dp,
        horizontalPadding = 24.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(colors.surfaceCard)
                        .border(1.dp, colors.borderSubtle, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_akar_alert),
                        contentDescription = null,
                        tint = colors.error,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = strings.examExitTitle,
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f)
                )
            }

            Text(
                text = strings.examExitMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, colors.borderSubtle),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.textSecondary),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                ) {
                    Text(
                        text = strings.buttonCancel,
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.textSecondary
                    )
                }

                Button(
                    onClick = onConfirmExit,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                ) {
                    Text(
                        text = strings.examExitConfirm,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

private val TEXT_SELECTION_SCRIPT =
    """
    (function() {
      var styleId = "__bimalaunch_text_selection";
      var styleText = "html, html body, html body *, html body *::before, html body *::after { " +
        "-webkit-user-select: text !important; " +
        "user-select: text !important; " +
        "-webkit-touch-callout: default !important; }";

      function clearInlineBlocks(node) {
        if (!node) return;
        try {
          node.oncontextmenu = null;
          node.onselectstart = null;
          node.oncopy = null;
        } catch (e) {}
      }

      function enableTextSelection() {
        var parent = document.head || document.documentElement;
        if (parent) {
          var style = document.getElementById(styleId);
          if (!style) {
            style = document.createElement("style");
            style.id = styleId;
            style.textContent = styleText;
          }
          if (style.parentNode !== parent ||
              (document.readyState !== "loading" && parent.lastElementChild !== style)) {
            parent.appendChild(style);
          }
        }

        clearInlineBlocks(window);
        clearInlineBlocks(document);
        clearInlineBlocks(document.documentElement);
        clearInlineBlocks(document.body);
      }

      if (!window.__bimaSelectionEventsUnlocked) {
        window.__bimaSelectionEventsUnlocked = true;
        ["contextmenu", "selectstart", "copy"].forEach(function(evt) {
          window.addEventListener(evt, function(e) {
            e.stopImmediatePropagation();
          }, true);
          document.addEventListener(evt, function(e) {
            e.stopImmediatePropagation();
          }, true);
        });
      }

      enableTextSelection();
      document.addEventListener("DOMContentLoaded", enableTextSelection, { once: true });
    })();
    """.trimIndent()

/**
 * Injected only while Safe Mode is off. Makes the exam portal believe the user never
 * leaves the app: visibility always reads "visible", focus checks always succeed, and
 * leave-detection events are filtered before they reach portal handlers.
 *
 * Each override is isolated so one failure does not skip the others. The guard flag is
 * set only after all attempts, keeping re-injection idempotent without suppressing the
 * remaining overrides. Only window-level blur is filtered, so element-level focus
 * handlers such as form validation keep working.
 */
private val VISIBILITY_SPOOF_SCRIPT =
    """
    (function() {
      if (window.__bimaVisibilitySpoof) {
        return;
      }

      try {
        Object.defineProperty(document, "visibilityState", {
          configurable: true,
          get: function() { return "visible"; }
        });
      } catch (e) {}
      try {
        Object.defineProperty(document, "webkitVisibilityState", {
          configurable: true,
          get: function() { return "visible"; }
        });
      } catch (e) {}
      try {
        Object.defineProperty(document, "hidden", {
          configurable: true,
          get: function() { return false; }
        });
      } catch (e) {}
      try {
        Object.defineProperty(document, "webkitHidden", {
          configurable: true,
          get: function() { return false; }
        });
      } catch (e) {}
      try {
        document.hasFocus = function() { return true; };
      } catch (e) {}

      function filterEvents(target, filteredTypes) {
        try {
          var original = target.addEventListener;
          target.addEventListener = function(type, listener, options) {
            if (filteredTypes[String(type).toLowerCase()]) {
              return;
            }
            return original.call(target, type, listener, options);
          };
        } catch (e) {}
      }

      filterEvents(window, {
        visibilitychange: true,
        webkitvisibilitychange: true,
        blur: true,
        pagehide: true,
        freeze: true
      });
      filterEvents(document, {
        visibilitychange: true,
        webkitvisibilitychange: true,
        freeze: true
      });

      try {
        Object.defineProperty(window, "onblur", {
          configurable: true,
          get: function() { return null; },
          set: function() {}
        });
      } catch (e) {}
      try {
        Object.defineProperty(window, "onpagehide", {
          configurable: true,
          get: function() { return null; },
          set: function() {}
        });
      } catch (e) {}
      try {
        Object.defineProperty(document, "onvisibilitychange", {
          configurable: true,
          get: function() { return null; },
          set: function() {}
        });
      } catch (e) {}

      window.__bimaVisibilitySpoof = true;
    })();
    """.trimIndent()

/**
 * Ensures floating text selection ActionMode is prioritized and can fall back directly to
 * the host Activity's decor view if Compose interop containers drop the request.
 */
private class ExamWebView(
    private val hostActivity: ComponentActivity
) : WebView(hostActivity) {
    override fun startActionMode(callback: ActionMode.Callback?): ActionMode? {
        return startActionMode(callback, ActionMode.TYPE_FLOATING)
    }

    override fun startActionMode(callback: ActionMode.Callback?, type: Int): ActionMode? {
        val decorGroup = hostActivity.window?.decorView as? ViewGroup
        return super.startActionMode(callback, type)
            ?: decorGroup?.startActionModeForChild(this, callback, type)
    }
}

private suspend fun awaitWebViewFrame(webView: WebView) {
    withContext(Dispatchers.Main.immediate) {
        webView.postInvalidateOnAnimation()
    }
    WebViewCaptureHelper.awaitNextFrames(2)
}

private fun Bitmap.createVisualFingerprint(): VisualFrameFingerprint {
    val sampleWidth = width.coerceIn(1, FRAME_FINGERPRINT_WIDTH)
    val sampleHeight = height.coerceIn(1, FRAME_FINGERPRINT_HEIGHT)
    val sampledBitmap = if (width == sampleWidth && height == sampleHeight) {
        this
    } else {
        Bitmap.createScaledBitmap(this, sampleWidth, sampleHeight, true)
    }

    return try {
        val pixels = IntArray(sampleWidth * sampleHeight)
        sampledBitmap.getPixels(pixels, 0, sampleWidth, 0, 0, sampleWidth, sampleHeight)
        VisualFrameFingerprintFactory.fromArgb(sampleWidth, sampleHeight) { x, y ->
            pixels[(y * sampleWidth) + x]
        }
    } finally {
        if (sampledBitmap !== this) {
            sampledBitmap.recycle()
        }
    }
}

private const val FRAME_FINGERPRINT_WIDTH = 32
private const val FRAME_FINGERPRINT_HEIGHT = 32
private const val CAPTURE_RETRY_DELAY_MS = 100L
private const val ALWAYS_ON_POLL_DELAY_MS = 80L
