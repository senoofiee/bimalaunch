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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.ren42377.bimalaunch.bridge.WebAppInterface
import com.ren42377.bimalaunch.ui.strings.AppStrings
import com.ren42377.bimalaunch.ui.theme.BimaTheme
import org.json.JSONObject

/**
 * Fullscreen CBT exam WebView screen with JSBridge integration, custom User-Agent and
 * AppSignature support (including Cordova AppSignature shim), progress bar, and error fallback.
 *
 * While Safe Mode is off, a visibility spoof script is injected so the portal always
 * sees the user as present inside the app; while Safe Mode is on, nothing is injected.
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
    onWebViewCreated: (WebView) -> Unit,
    onExitExam: () -> Unit
) {
    val colors = BimaTheme.colors
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var loadProgress by remember { mutableIntStateOf(0) }
    var hasMainFrameError by remember { mutableStateOf(false) }
    var showExitDialog by remember { mutableStateOf(false) }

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

    val visibilitySpoofScript = remember(safeMode) {
        if (safeMode) null else VISIBILITY_SPOOF_SCRIPT
    }

    val documentStartScript = remember(visibilitySpoofScript, appSignatureShimScript) {
        listOfNotNull(visibilitySpoofScript, appSignatureShimScript)
            .joinToString(separator = "\n")
            .ifEmpty { null }
    }

    BackHandler {
        val currentWebView = webViewRef
        if (currentWebView != null && currentWebView.canGoBack()) {
            currentWebView.goBack()
        } else {
            showExitDialog = true
        }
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
                        override fun onPageStarted(
                            view: WebView?,
                            url: String?,
                            favicon: android.graphics.Bitmap?
                        ) {
                            hasMainFrameError = false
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
                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            loadProgress = newProgress
                        }
                    }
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

        if (loadProgress in 1..99 && !hasMainFrameError) {
            LinearProgressIndicator(
                progress = { loadProgress / 100f },
                color = colors.primary,
                trackColor = colors.surfaceCard,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .align(Alignment.TopCenter)
            )
        }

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
    }

    if (showExitDialog) {
        AlertDialog(
            onDismissRequest = { showExitDialog = false },
            containerColor = colors.surfaceElevated,
            title = {
                Text(
                    text = strings.examExitTitle,
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.textPrimary
                )
            },
            text = {
                Text(
                    text = strings.examExitMessage,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showExitDialog = false
                        onExitExam()
                    },
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary
                    )
                ) {
                    Text(strings.examExitConfirm)
                }
            },
            dismissButton = {
                TextButton(onClick = { showExitDialog = false }) {
                    Text(strings.buttonCancel, color = colors.textPrimary)
                }
            }
        )
    }
}

/**
 * Injected only while Safe Mode is off. Makes the exam portal believe the user never
 * leaves the app: visibility always reads "visible", focus checks always succeed, and
 * leave-detection events (visibilitychange, blur, pagehide, freeze) are filtered before
 * they reach portal handlers. The guard flag keeps re-injection idempotent.
 */
private val VISIBILITY_SPOOF_SCRIPT =
    """
    (function() {
      if (window.__bimaVisibilitySpoof) {
        return;
      }
      window.__bimaVisibilitySpoof = true;
      try {
        Object.defineProperty(document, "visibilityState", {
          configurable: true,
          get: function() { return "visible"; }
        });
        Object.defineProperty(document, "webkitVisibilityState", {
          configurable: true,
          get: function() { return "visible"; }
        });
        Object.defineProperty(document, "hidden", {
          configurable: true,
          get: function() { return false; }
        });
        Object.defineProperty(document, "webkitHidden", {
          configurable: true,
          get: function() { return false; }
        });
        document.hasFocus = function() { return true; };

        var filteredTypes = {
          visibilitychange: true,
          webkitvisibilitychange: true,
          blur: true,
          pagehide: true,
          freeze: true
        };
        [window, document].forEach(function(target) {
          var original = target.addEventListener;
          target.addEventListener = function(type, listener, options) {
            if (filteredTypes[String(type).toLowerCase()]) {
              return;
            }
            return original.call(target, type, listener, options);
          };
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
      } catch (e) {}
    })();
    """.trimIndent()
