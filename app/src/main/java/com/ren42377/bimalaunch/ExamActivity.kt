package com.ren42377.bimalaunch

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.ren42377.bimalaunch.data.model.AppLanguage
import com.ren42377.bimalaunch.data.model.SchoolPortal
import com.ren42377.bimalaunch.security.UrlSanitizer
import com.ren42377.bimalaunch.ui.exam.ExamWebViewScreen
import com.ren42377.bimalaunch.ui.strings.AppStrings
import com.ren42377.bimalaunch.ui.theme.BimaLaunchTheme

/**
 * Isolated second activity dedicated to running the secure CBT exam WebView with
 * FLAG_SECURE, JSBridge, custom User-Agent, custom AppSignature, and window.selesaiTest() hooks.
 */
class ExamActivity : ComponentActivity() {

    private lateinit var webView: WebView

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        // Block screenshots and screen recording while the exam activity is active.
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )

        val baseUrl = intent.getStringExtra(EXTRA_PORTAL_URL).orEmpty()
        val customUserAgent = intent.getStringExtra(EXTRA_CUSTOM_USER_AGENT).orEmpty()
        val examKey = intent.getStringExtra(EXTRA_EXAM_KEY).orEmpty()
        val customAppSignature = intent.getStringExtra(EXTRA_CUSTOM_APP_SIGNATURE).orEmpty()
        val isDarkTheme = intent.getBooleanExtra(EXTRA_DARK_THEME, false)
        val language = AppLanguage.fromCode(intent.getStringExtra(EXTRA_LANGUAGE_CODE))

        val launchUrl = UrlSanitizer.buildExamLaunchUrl(baseUrl, examKey)
        if (launchUrl.isBlank()) {
            finish()
            return
        }

        val strings = AppStrings.forLanguage(language)

        setContent {
            BimaLaunchTheme(darkTheme = isDarkTheme) {
                ExamWebViewScreen(
                    activity = this@ExamActivity,
                    launchUrl = launchUrl,
                    customUserAgent = customUserAgent,
                    customAppSignature = customAppSignature,
                    strings = strings,
                    onWebViewCreated = { createdWebView ->
                        webView = createdWebView
                    },
                    onExitExam = {
                        try {
                            stopLockTask()
                        } catch (_: Exception) {
                        }
                        finish()
                    }
                )
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Invokes window.selesaiTest() on focus changes while the exam WebView is active.
        if (::webView.isInitialized) {
            webView.evaluateJavascript("window.selesaiTest();") {}
        }
    }

    companion object {
        private const val EXTRA_PORTAL_URL = "extra_portal_url"
        private const val EXTRA_CUSTOM_USER_AGENT = "extra_custom_user_agent"
        private const val EXTRA_EXAM_KEY = "extra_exam_key"
        private const val EXTRA_CUSTOM_APP_SIGNATURE = "extra_custom_app_signature"
        private const val EXTRA_DARK_THEME = "extra_dark_theme"
        private const val EXTRA_LANGUAGE_CODE = "extra_language_code"

        fun createIntent(
            context: Context,
            portal: SchoolPortal,
            isDarkTheme: Boolean,
            languageCode: String
        ): Intent {
            return Intent(context, ExamActivity::class.java).apply {
                putExtra(EXTRA_PORTAL_URL, portal.url)
                putExtra(EXTRA_CUSTOM_USER_AGENT, portal.customUserAgent)
                putExtra(EXTRA_EXAM_KEY, portal.examKey)
                putExtra(EXTRA_CUSTOM_APP_SIGNATURE, portal.customAppSignature)
                putExtra(EXTRA_DARK_THEME, isDarkTheme)
                putExtra(EXTRA_LANGUAGE_CODE, languageCode)
            }
        }
    }
}
