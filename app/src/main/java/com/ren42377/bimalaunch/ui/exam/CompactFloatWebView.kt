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
import kotlin.math.roundToInt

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
    onStateChange: (ChatGptPage) -> Unit,
    onUrlChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val currentStateChange by rememberUpdatedState(onStateChange)
    val currentUrlChange by rememberUpdatedState(onUrlChange)
    val currentErrorText by rememberUpdatedState(errorText)

    var hasCommittedOnce by remember { mutableStateOf(false) }
    var failedCurrentLoad by remember { mutableStateOf(false) }
    var canGoBack by remember { mutableStateOf(false) }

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

    AndroidView(factory = { container }, modifier = modifier)
}

private fun isChatGptHost(url: String): Boolean {
    val host = runCatching { Uri.parse(url).host?.lowercase() }.getOrNull() ?: return false
    return host == "chatgpt.com" || host.endsWith(".chatgpt.com")
}
