package com.ren42377.bimalaunch.ui.exam

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.view.MotionEvent
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONObject

internal const val COMPACT_WEB_DPI_SCALE = 1.55f
internal const val CHATGPT_HOME = "https://chatgpt.com/"

sealed interface ChatGptPage {
    data object Loading : ChatGptPage
    data object Ready : ChatGptPage
    data class Failed(val message: String) : ChatGptPage
}

/**
 * Lays out an embedded WebView at a larger logical viewport and scales it down to fit
 * compact floating cards, raising effective DPI while keeping native touch mapping accurate.
 */
internal class ScaledWebContainer(
    context: Context,
    private val dpiScale: Float = COMPACT_WEB_DPI_SCALE
) : FrameLayout(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(width, height)
        val scaledWidth = (width * dpiScale).roundToInt().coerceAtLeast(1)
        val scaledHeight = (height * dpiScale).roundToInt().coerceAtLeast(1)
        val childWidthSpec = MeasureSpec.makeMeasureSpec(scaledWidth, MeasureSpec.EXACTLY)
        val childHeightSpec = MeasureSpec.makeMeasureSpec(scaledHeight, MeasureSpec.EXACTLY)
        for (index in 0 until childCount) {
            getChildAt(index).measure(childWidthSpec, childHeightSpec)
        }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val width = right - left
        val height = bottom - top
        val scaledWidth = (width * dpiScale).roundToInt().coerceAtLeast(1)
        val scaledHeight = (height * dpiScale).roundToInt().coerceAtLeast(1)
        val inverseScale = 1f / dpiScale
        for (index in 0 until childCount) {
            val child = getChildAt(index)
            child.pivotX = 0f
            child.pivotY = 0f
            child.scaleX = inverseScale
            child.scaleY = inverseScale
            child.layout(0, 0, scaledWidth, scaledHeight)
        }
    }
}

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
internal fun createCompactLightWebView(context: Context): WebView {
    return WebView(context).apply {
        // Keep compact floating WebView cards strictly light regardless of app/system dark mode.
        setBackgroundColor(android.graphics.Color.WHITE)
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.databaseEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.setSupportMultipleWindows(false)
        settings.useWideViewPort = false
        settings.loadWithOverviewMode = false
        settings.builtInZoomControls = false
        settings.displayZoomControls = false
        settings.textZoom = 100
        isFocusable = true
        isFocusableInTouchMode = true
        setOnTouchListener { view, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN && !view.hasFocus()) {
                view.requestFocus()
            }
            false
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(settings, false)
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.FORCE_DARK)) {
            @Suppress("DEPRECATION")
            WebSettingsCompat.setForceDark(settings, WebSettingsCompat.FORCE_DARK_OFF)
        }
        runCatching {
            val cookies = CookieManager.getInstance()
            cookies.setAcceptCookie(true)
            cookies.setAcceptThirdPartyCookies(this, true)
        }
    }
}

/**
 * Compact light-themed ChatGPT WebView hosted inside Float AI, matching Google Lens card sizing.
 */
@Composable
internal fun ChatGptWebView(
    initialUrl: String,
    reloadNonce: Int,
    handleBack: Boolean,
    errorText: String,
    pendingPromptNonce: Int,
    pendingPromptText: String?,
    onPromptInserted: (Int) -> Unit,
    onStateChange: (ChatGptPage) -> Unit,
    onUrlChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val currentStateChange by rememberUpdatedState(onStateChange)
    val currentUrlChange by rememberUpdatedState(onUrlChange)
    val currentErrorText by rememberUpdatedState(errorText)
    val currentPromptInserted by rememberUpdatedState(onPromptInserted)

    var hasCommittedOnce by remember { mutableStateOf(false) }
    var failedCurrentLoad by remember { mutableStateOf(false) }
    var canGoBack by remember { mutableStateOf(false) }
    var lastInsertedPromptNonce by remember { mutableStateOf(0) }

    val web = remember(context) {
        createCompactLightWebView(context).apply {
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    // Stay contained in-app by blocking non-HTTP schemes such as intent:// links.
                    return request.url.scheme !in setOf("https", "http")
                }

                override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                    failedCurrentLoad = false
                    canGoBack = view.canGoBack()
                    if (!hasCommittedOnce) {
                        currentStateChange(ChatGptPage.Loading)
                    }
                }

                override fun onPageCommitVisible(view: WebView, url: String) {
                    if (!failedCurrentLoad) {
                        hasCommittedOnce = true
                        currentStateChange(ChatGptPage.Ready)
                    }
                    canGoBack = view.canGoBack()
                }

                override fun onPageFinished(view: WebView, url: String) {
                    if (!failedCurrentLoad) {
                        hasCommittedOnce = true
                        currentStateChange(ChatGptPage.Ready)
                        if (isChatGptHost(url)) {
                            currentUrlChange(url)
                        }
                    }
                    canGoBack = view.canGoBack()
                    runCatching { CookieManager.getInstance().flush() }
                }

                override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                    if (url != null && !failedCurrentLoad && isChatGptHost(url)) {
                        currentUrlChange(url)
                    }
                    canGoBack = view.canGoBack()
                }

                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                    if (request.isForMainFrame) {
                        failedCurrentLoad = true
                        currentStateChange(ChatGptPage.Failed(currentErrorText))
                    }
                }
            }
        }
    }

    val container = remember(context, web) {
        ScaledWebContainer(context, COMPACT_WEB_DPI_SCALE).apply {
            addView(web)
        }
    }

    BackHandler(enabled = handleBack && canGoBack) {
        if (web.canGoBack()) {
            web.goBack()
        }
    }

    DisposableEffect(web) {
        onDispose {
            container.removeAllViews()
            web.stopLoading()
            web.destroy()
        }
    }

    LaunchedEffect(web, reloadNonce) {
        if (web.url.isNullOrEmpty()) {
            hasCommittedOnce = false
            failedCurrentLoad = false
            currentStateChange(ChatGptPage.Loading)
            web.loadUrl(initialUrl.ifBlank { CHATGPT_HOME })
        } else if (reloadNonce > 0) {
            hasCommittedOnce = false
            failedCurrentLoad = false
            currentStateChange(ChatGptPage.Loading)
            web.reload()
        }
    }

    LaunchedEffect(web, hasCommittedOnce, pendingPromptNonce, pendingPromptText) {
        val text = pendingPromptText?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        if (!hasCommittedOnce || pendingPromptNonce <= 0 || pendingPromptNonce <= lastInsertedPromptNonce) {
            return@LaunchedEffect
        }
        val script = buildChatGptPromptFillScript(text)
        for (attempt in 0 until 24) {
            if (!isActive) break
            val url = web.url.orEmpty()
            if (isChatGptHost(url)) {
                val result = suspendCancellableCoroutine<String?> { continuation ->
                    web.evaluateJavascript(script) { raw ->
                        if (continuation.isActive) {
                            continuation.resume(raw)
                        }
                    }
                }
                if (result == "\"FILLED\"") {
                    lastInsertedPromptNonce = pendingPromptNonce
                    currentPromptInserted(pendingPromptNonce)
                    break
                }
            }
            delay(300L)
        }
    }

    AndroidView(factory = { container }, modifier = modifier)
}

private fun buildChatGptPromptFillScript(promptText: String): String {
    val quotedPrompt = JSONObject.quote(promptText)
    return """
        (function() {
          var prompt = $quotedPrompt;
          var editor = document.querySelector('#prompt-textarea')
            || document.querySelector('div.ProseMirror[contenteditable="true"]')
            || document.querySelector('textarea[name="prompt-textarea"]');
          if (!editor) return "WAIT";
          var rect = editor.getBoundingClientRect();
          if (rect.width <= 0 && rect.height <= 0) return "WAIT";

          if (editor.tagName === 'TEXTAREA') {
            var setter = Object.getOwnPropertyDescriptor(window.HTMLTextAreaElement.prototype, 'value');
            if (setter && setter.set) {
              setter.set.call(editor, prompt);
            } else {
              editor.value = prompt;
            }
            editor.focus();
            editor.dispatchEvent(new InputEvent('input', { bubbles: true, data: prompt, inputType: 'insertText' }));
            editor.dispatchEvent(new Event('change', { bubbles: true }));
            return "FILLED";
          }

          editor.focus();
          try {
            document.execCommand('selectAll', false, null);
            document.execCommand('delete', false, null);
            document.execCommand('insertText', false, prompt);
          } catch (e) {}

          var current = (editor.innerText || editor.textContent || '').trim();
          if (!current) {
            editor.innerHTML = '';
            var lines = prompt.split('\n');
            for (var i = 0; i < lines.length; i++) {
              var p = document.createElement('p');
              p.textContent = lines[i] || '';
              editor.appendChild(p);
            }
            editor.dispatchEvent(new InputEvent('input', { bubbles: true, inputType: 'insertText', data: prompt }));
          }
          return "FILLED";
        })();
    """.trimIndent()
}

private fun isChatGptHost(url: String): Boolean {
    val host = runCatching { Uri.parse(url).host?.lowercase() }.getOrNull() ?: return false
    return host == "chatgpt.com" || host.endsWith(".chatgpt.com")
}
