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
import androidx.compose.runtime.mutableIntStateOf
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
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
    var pageReadyTick by remember { mutableIntStateOf(0) }
    var lastInsertedPromptNonce by remember { mutableIntStateOf(0) }
    var urlPrefillTriedNonce by remember { mutableIntStateOf(0) }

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
                        pageReadyTick += 1
                        currentStateChange(ChatGptPage.Ready)
                    }
                    canGoBack = view.canGoBack()
                }

                override fun onPageFinished(view: WebView, url: String) {
                    if (!failedCurrentLoad) {
                        hasCommittedOnce = true
                        pageReadyTick += 1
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

    LaunchedEffect(web, hasCommittedOnce, pageReadyTick, pendingPromptNonce, pendingPromptText) {
        val text = pendingPromptText?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        if (!hasCommittedOnce || pendingPromptNonce <= 0 || pendingPromptNonce <= lastInsertedPromptNonce) {
            return@LaunchedEffect
        }
        val fillScript = buildChatGptPromptFillScript(text)
        val verifyScript = buildChatGptPromptVerifyScript(text)
        for (attempt in 0 until 36) {
            if (!isActive || pendingPromptNonce <= lastInsertedPromptNonce) break
            val url = withContext(Dispatchers.Main.immediate) { web.url.orEmpty() }
            if (isChatGptHost(url)) {
                val fillResult = withContext(Dispatchers.Main.immediate) {
                    if (!web.hasFocus()) {
                        web.requestFocus()
                    }
                    suspendCancellableCoroutine<String?> { continuation ->
                        web.evaluateJavascript(fillScript) { raw ->
                            if (continuation.isActive) {
                                continuation.resume(raw)
                            }
                        }
                    }
                }
                if (fillResult == "\"ALREADY_FILLED\"") {
                    lastInsertedPromptNonce = pendingPromptNonce
                    currentPromptInserted(pendingPromptNonce)
                    break
                }
                if (fillResult == "\"TRIED\"") {
                    // Wait one React/ProseMirror commit cycle and confirm the prompt text actually persisted.
                    delay(420L)
                    val verified = withContext(Dispatchers.Main.immediate) {
                        suspendCancellableCoroutine<String?> { continuation ->
                            web.evaluateJavascript(verifyScript) { raw ->
                                if (continuation.isActive) {
                                    continuation.resume(raw)
                                }
                            }
                        }
                    }
                    if (verified == "\"VERIFIED\"") {
                        lastInsertedPromptNonce = pendingPromptNonce
                        currentPromptInserted(pendingPromptNonce)
                        break
                    }
                }
                // If direct DOM insertion is wiped by hydration on the home screen, fall back once to ?prompt=.
                if (attempt == 8 &&
                    urlPrefillTriedNonce < pendingPromptNonce &&
                    isChatGptCleanHome(url) &&
                    text.length <= 1800
                ) {
                    urlPrefillTriedNonce = pendingPromptNonce
                    val encoded = Uri.encode(text)
                    withContext(Dispatchers.Main.immediate) {
                        web.loadUrl("https://chatgpt.com/?prompt=$encoded")
                    }
                }
            }
            delay(350L)
        }
    }

    AndroidView(factory = { container }, modifier = modifier)
}

private fun buildChatGptPromptFillScript(promptText: String): String {
    val quotedPrompt = JSONObject.quote(promptText)
    return """
        (function() {
          var prompt = $quotedPrompt;
          function isVisible(el) {
            if (!el) return false;
            var r = el.getBoundingClientRect();
            return r.width > 0 && r.height > 0;
          }
          var candidates = document.querySelectorAll(
            '#prompt-textarea, div.ProseMirror[contenteditable="true"], textarea[name="prompt-textarea"], form [contenteditable="true"], form textarea'
          );
          var editor = null;
          for (var i = 0; i < candidates.length; i++) {
            if (isVisible(candidates[i])) {
              editor = candidates[i];
              break;
            }
          }
          if (!editor) return "WAIT";

          var existing = (editor.tagName === 'TEXTAREA' ? editor.value : (editor.innerText || editor.textContent || '')).trim();
          var probe = prompt.trim().slice(0, 24);
          if (probe && existing.indexOf(probe) !== -1) {
            return "ALREADY_FILLED";
          }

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
            return "TRIED";
          }

          editor.focus();
          var targetNode = editor.querySelector('p') || editor;
          try {
            var sel = window.getSelection();
            if (sel) {
              var range = document.createRange();
              range.selectNodeContents(targetNode);
              sel.removeAllRanges();
              sel.addRange(range);
            }
          } catch (e) {}

          try {
            var dt = new DataTransfer();
            dt.setData('text/plain', prompt);
            editor.dispatchEvent(new ClipboardEvent('paste', {
              bubbles: true,
              cancelable: true,
              clipboardData: dt
            }));
          } catch (e) {}

          var afterPaste = (editor.innerText || editor.textContent || '').trim();
          if (!afterPaste) {
            try {
              document.execCommand('insertText', false, prompt);
            } catch (e) {}
          }

          var afterExec = (editor.innerText || editor.textContent || '').trim();
          if (!afterExec) {
            var p = editor.querySelector('p');
            if (!p) {
              p = document.createElement('p');
              editor.appendChild(p);
            }
            p.textContent = prompt;
            try {
              editor.dispatchEvent(new InputEvent('beforeinput', {
                bubbles: true,
                cancelable: true,
                inputType: 'insertText',
                data: prompt
              }));
            } catch (e) {}
            editor.dispatchEvent(new InputEvent('input', {
              bubbles: true,
              inputType: 'insertText',
              data: prompt
            }));
          }

          var nowText = (editor.innerText || editor.textContent || '').trim();
          return nowText.length > 0 ? "TRIED" : "WAIT";
        })();
    """.trimIndent()
}

private fun buildChatGptPromptVerifyScript(promptText: String): String {
    val probe = JSONObject.quote(promptText.trim().take(24))
    return """
        (function() {
          var probe = $probe;
          var candidates = document.querySelectorAll(
            '#prompt-textarea, div.ProseMirror[contenteditable="true"], textarea[name="prompt-textarea"], form [contenteditable="true"], form textarea'
          );
          for (var i = 0; i < candidates.length; i++) {
            var el = candidates[i];
            var r = el.getBoundingClientRect();
            if (r.width <= 0 || r.height <= 0) continue;
            var text = (el.tagName === 'TEXTAREA' ? el.value : (el.innerText || el.textContent || '')).trim();
            if (text.length > 0 && (!probe || text.indexOf(probe) !== -1)) {
              return "VERIFIED";
            }
          }
          return "EMPTY";
        })();
    """.trimIndent()
}

private fun isChatGptHost(url: String): Boolean {
    val host = runCatching { Uri.parse(url).host?.lowercase() }.getOrNull() ?: return false
    return host == "chatgpt.com" || host.endsWith(".chatgpt.com")
}

private fun isChatGptCleanHome(url: String): Boolean {
    val parsed = runCatching { Uri.parse(url) }.getOrNull() ?: return false
    val path = parsed.path.orEmpty()
    return isChatGptHost(url) && (path.isEmpty() || path == "/") && parsed.getQueryParameter("prompt") == null
}
