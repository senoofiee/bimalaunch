package com.ren42377.bimalaunch.ai.lens

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

sealed interface GooglePage {
    data object Idle : GooglePage
    data class Failed(val message: String) : GooglePage
    data class Upload(val id: Long, val jpeg: ByteArray) : GooglePage
    data class Results(val id: Long) : GooglePage
}

internal suspend fun encodeScreenshot(source: Bitmap): ByteArray = withContext(Dispatchers.Default) {
    val divisor = maxOf(1.0, maxOf(source.width, source.height) / 1600.0)
    val width = (source.width / divisor).toInt().coerceAtLeast(1)
    val height = (source.height / divisor).toInt().coerceAtLeast(1)
    val bitmap = Bitmap.createScaledBitmap(source, width, height, true)
    try {
        ByteArrayOutputStream().use { output ->
            check(bitmap.compress(Bitmap.CompressFormat.JPEG, 82, output))
            output.toByteArray()
        }
    } finally {
        if (bitmap !== source) bitmap.recycle()
        source.recycle()
    }
}

/**
 * Direct multipart uploader for Google Lens that bypasses WebView form injection,
 * resolves lightweight HTTP redirect hops via OkHttp, and synchronizes cookies with WebView.
 */
internal class GoogleLensUploader(
    private val client: OkHttpClient,
    private val uploadEndpoint: String = LENS_UPLOAD_ENDPOINT,
    private val htmlFallbackPattern: Regex = LENS_URL_PATTERN
) {
    suspend fun upload(
        jpeg: ByteArray,
        userAgent: String,
        acceptLanguage: String = DEFAULT_ACCEPT_LANGUAGE,
        timestampMs: Long = System.currentTimeMillis()
    ): String? = withContext(Dispatchers.IO) {
        val uploadUrl = uploadEndpoint.toHttpUrl().newBuilder()
            .addQueryParameter("hl", "id")
            .addQueryParameter("re", "df")
            .addQueryParameter("st", timestampMs.toString())
            .addQueryParameter("ep", "gisbubb")
            .build()
        val multipart = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                name = "encoded_image",
                filename = "image.jpg",
                body = jpeg.toRequestBody(JPEG_MEDIA_TYPE)
            )
            .build()
        val postRequest = Request.Builder()
            .url(uploadUrl)
            .post(multipart)
            .header("User-Agent", userAgent)
            .header("Accept-Language", acceptLanguage)
            .build()

        val firstLocation = executeWithRetry(attempts = POST_ATTEMPTS, initialDelayMs = POST_RETRY_MS) {
            client.newCall(postRequest).execute().use { response ->
                val headerLocation = response.header("Location")
                if (!headerLocation.isNullOrBlank()) {
                    resolveLocation(response.request.url, headerLocation)
                } else {
                    val body = response.body?.string().orEmpty()
                    htmlFallbackPattern.find(body)?.value
                }
            }
        }
        var currentUrl: String = firstLocation?.takeIf { it.isNotBlank() } ?: return@withContext null
        repeat(MAX_REDIRECT_HOPS) {
            val getRequest = Request.Builder()
                .url(currentUrl)
                .get()
                .header("User-Agent", userAgent)
                .header("Accept-Language", acceptLanguage)
                .build()
            val nextLocation = executeWithRetry(attempts = HOP_ATTEMPTS, initialDelayMs = HOP_RETRY_MS) {
                client.newCall(getRequest).execute().use { response ->
                    val location = response.header("Location")
                    if (location.isNullOrBlank()) {
                        ""
                    } else {
                        resolveLocation(response.request.url, location)
                    }
                }
            }
            val resolvedNext = nextLocation?.takeIf { it.isNotEmpty() } ?: return@withContext currentUrl
            currentUrl = resolvedNext
        }
        currentUrl
    }

    private suspend fun executeWithRetry(
        attempts: Int,
        initialDelayMs: Long,
        block: () -> String?
    ): String? {
        var backoff = initialDelayMs
        repeat(attempts) { attempt ->
            try {
                return block()
            } catch (error: CancellationException) {
                throw error
            } catch (_: IOException) {
                if (attempt == attempts - 1) return null
                delay(backoff)
                backoff = (backoff * 2L).coerceAtMost(MAX_BACKOFF_MS)
            } catch (_: IllegalArgumentException) {
                return null
            }
        }
        return null
    }

    private fun resolveLocation(base: HttpUrl, location: String): String {
        val trimmed = location.trim()
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) return trimmed
        return base.resolve(trimmed)?.toString()
            ?: if (trimmed.startsWith("/")) {
                "${base.scheme}://${base.host}$trimmed"
            } else {
                "${base.scheme}://${base.host}/$trimmed"
            }
    }

    companion object {
        const val LENS_UPLOAD_ENDPOINT = "https://lens.google.com/upload"
        const val DEFAULT_ACCEPT_LANGUAGE = "id-ID,id;q=0.9,en-US;q=0.8,en;q=0.7"
        private val JPEG_MEDIA_TYPE = "image/jpeg".toMediaType()
        private val LENS_URL_PATTERN = Regex("https://lens\\.google\\.com[^\"'\\s<>]+")
        private const val POST_ATTEMPTS = 3
        private const val POST_RETRY_MS = 350L
        private const val HOP_ATTEMPTS = 3
        private const val HOP_RETRY_MS = 250L
        private const val MAX_REDIRECT_HOPS = 6
        private const val MAX_BACKOFF_MS = 1_500L

        fun createClient(cookieJar: CookieJar): OkHttpClient = OkHttpClient.Builder()
            .cookieJar(cookieJar)
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .callTimeout(35, TimeUnit.SECONDS)
            .build()
    }
}

private class WebViewCookieJar : CookieJar {
    private val manager: CookieManager get() = CookieManager.getInstance()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val target = url.toString()
        cookies.forEach { cookie ->
            runCatching { manager.setCookie(target, cookie.toString()) }
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val raw = runCatching { manager.getCookie(url.toString()) }.getOrNull().orEmpty()
        if (raw.isBlank()) return emptyList()
        return raw.split(';').mapNotNull { segment ->
            val trimmed = segment.trim()
            val eq = trimmed.indexOf('=')
            if (eq <= 0) return@mapNotNull null
            val name = trimmed.substring(0, eq).trim()
            val value = trimmed.substring(eq + 1).trim()
            if (name.isEmpty()) return@mapNotNull null
            runCatching {
                Cookie.Builder()
                    .name(name)
                    .value(value)
                    .domain(url.host)
                    .build()
            }.getOrNull()
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun GoogleResults(page: GooglePage, onFinished: (Long, Boolean) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val web = remember(context) {
        WebView(context).apply {
            // Keep the Google Lens results card strictly light regardless of app/system dark mode.
            setBackgroundColor(android.graphics.Color.WHITE)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.useWideViewPort = false
            settings.loadWithOverviewMode = false
            settings.builtInZoomControls = false
            settings.displayZoomControls = false
            settings.textZoom = 100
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
    val container = remember(context, web) {
        ScaledWebContainer(context, WEB_DPI_SCALE).apply {
            addView(web)
        }
    }
    val uploader = remember {
        GoogleLensUploader(GoogleLensUploader.createClient(WebViewCookieJar()))
    }
    val mobileUserAgent = remember(web) { web.settings.userAgentString }
    DisposableEffect(web) {
        onDispose {
            container.removeAllViews()
            web.stopLoading()
            web.destroy()
        }
    }

    AndroidView(factory = { container }, modifier = modifier)
    LaunchedEffect(page) {
        if (page !is GooglePage.Upload) {
            if (page is GooglePage.Idle && web.url.isNullOrEmpty()) web.loadUrl(LENS_HOME)
            return@LaunchedEffect
        }
        val requestId = page.id

        val resultUrl = try {
            uploader.upload(jpeg = page.jpeg, userAgent = mobileUserAgent)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        }
        runCatching { CookieManager.getInstance().flush() }

        if (resultUrl.isNullOrBlank()) {
            onFinished(requestId, false)
            return@LaunchedEffect
        }

        var notified = false
        fun finish(success: Boolean) {
            if (notified) return
            notified = true
            onFinished(requestId, success)
        }

        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                request.isForMainFrame && !googleHost(request.url)

            override fun onPageCommitVisible(view: WebView, url: String) {
                finish(true)
            }

            override fun onPageFinished(view: WebView, url: String) {
                finish(true)
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) finish(false)
            }

            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                if (request.isForMainFrame && response.statusCode >= 400) {
                    finish(false)
                }
            }
        }
        web.loadUrl(resultUrl)
    }
}

// Lays out the WebView at a larger logical viewport and scales it down to fit the compact
// floating card, raising effective DPI while keeping native touch mapping accurate.
private class ScaledWebContainer(
    context: Context,
    private val dpiScale: Float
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

private const val LENS_HOME = "https://lens.google.com/"
private const val WEB_DPI_SCALE = 1.55f

private fun googleHost(uri: Uri): Boolean = uri.scheme == "https" && uri.host in setOf(
    "www.google.com",
    "google.com",
    "www.google.co.id",
    "google.co.id",
    "lens.google.com",
    "consent.google.com"
)
