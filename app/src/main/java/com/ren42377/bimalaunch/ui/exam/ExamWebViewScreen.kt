package com.ren42377.bimalaunch.ui.exam

import android.annotation.SuppressLint
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.ren42377.bimalaunch.R
import com.ren42377.bimalaunch.ai.chat.ChatController
import com.ren42377.bimalaunch.ai.tools.WebViewCaptureResult
import com.ren42377.bimalaunch.ai.tools.WebViewToolsHost
import com.ren42377.bimalaunch.bridge.WebAppInterface
import com.ren42377.bimalaunch.ui.strings.AppStrings
import com.ren42377.bimalaunch.ui.theme.BimaTheme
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
    overlayState: InWebViewFloatOverlayState,
    onPickImages: () -> Unit,
    onWebViewCreated: (WebView) -> Unit,
    onExitExam: () -> Unit
) {
    val colors = BimaTheme.colors
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var hasMainFrameError by remember { mutableStateOf(false) }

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

    DisposableEffect(chatController, webViewHost) {
        chatController.webViewHost = webViewHost
        onDispose {
            if (chatController.webViewHost === webViewHost) {
                chatController.webViewHost = null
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

    val visibilitySpoofScript = remember(safeMode) {
        if (safeMode) null else VISIBILITY_SPOOF_SCRIPT
    }

    val documentStartScript = remember(visibilitySpoofScript, appSignatureShimScript) {
        listOfNotNull(TEXT_SELECTION_SCRIPT, visibilitySpoofScript, appSignatureShimScript)
            .joinToString(separator = "\n")
            .ifEmpty { null }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .systemBarsPadding()
    ) {
        AndroidView(
            factory = { context ->
                WebView(context).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    isLongClickable = true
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
                            view?.evaluateJavascript(TEXT_SELECTION_SCRIPT, null)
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
                    webViewRef = this
                    onWebViewCreated(this)
                }
            },
            modifier = Modifier.fillMaxSize()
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
            copiedToastText = strings.overlayCopiedToast,
            captureWebViewBitmap = {
                val webView = webViewRef ?: return@InWebViewFloatOverlay null
                WebViewCaptureHelper.captureBitmap(webView, activity.window)
            },
            onPickImages = onPickImages,
            modifier = Modifier.fillMaxSize()
        )
    }
}

private val TEXT_SELECTION_SCRIPT =
    """
    (function() {
      var styleId = "__bimalaunch_text_selection";
      var styleText = "html body, html body * { " +
        "-webkit-user-select: text !important; " +
        "user-select: text !important; " +
        "-webkit-touch-callout: default !important; }";

      function enableTextSelection() {
        var parent = document.head || document.documentElement;
        if (!parent) {
          return;
        }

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
