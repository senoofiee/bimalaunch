package com.ren42377.bimalaunch

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.ren42377.bimalaunch.bridge.ExamPinningState
import com.ren42377.bimalaunch.data.model.AppLanguage
import com.ren42377.bimalaunch.data.model.SchoolPortal
import com.ren42377.bimalaunch.security.UrlSanitizer
import com.ren42377.bimalaunch.ui.exam.ExamWebViewScreen
import com.ren42377.bimalaunch.ui.strings.AppStrings
import com.ren42377.bimalaunch.ui.theme.BimaLaunchTheme

/**
 * Isolated second activity dedicated to running the CBT exam WebView with JSBridge,
 * custom User-Agent, and custom AppSignature support.
 */
class ExamActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        // A fresh exam session starts unpinned. Configuration changes keep the
        // current pin request so immersive fullscreen survives recreation.
        if (savedInstanceState == null) {
            ExamPinningState.reset()
        }

        val baseUrl = intent.getStringExtra(EXTRA_PORTAL_URL).orEmpty()
        val customUserAgent = intent.getStringExtra(EXTRA_CUSTOM_USER_AGENT).orEmpty()
        val examKey = intent.getStringExtra(EXTRA_EXAM_KEY).orEmpty()
        val customAppSignature = intent.getStringExtra(EXTRA_CUSTOM_APP_SIGNATURE).orEmpty()
        val isDarkTheme = intent.getBooleanExtra(EXTRA_DARK_THEME, false)
        val language = AppLanguage.fromCode(intent.getStringExtra(EXTRA_LANGUAGE_CODE))
        val safeMode = intent.getBooleanExtra(EXTRA_SAFE_MODE, false)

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
                    safeMode = safeMode,
                    strings = strings,
                    onWebViewCreated = { },
                    onExitExam = {
                        ExamPinningState.unpin(this@ExamActivity, safeMode)
                        finish()
                    }
                )
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Re-apply the immersive fullscreen state when the window regains focus
        // (for example after switching apps) so fullscreen persists while pinned.
        if (hasFocus) {
            ExamPinningState.applyImmersiveMode(this)
        }
    }

    companion object {
        private const val EXTRA_PORTAL_URL = "extra_portal_url"
        private const val EXTRA_CUSTOM_USER_AGENT = "extra_custom_user_agent"
        private const val EXTRA_EXAM_KEY = "extra_exam_key"
        private const val EXTRA_CUSTOM_APP_SIGNATURE = "extra_custom_app_signature"
        private const val EXTRA_DARK_THEME = "extra_dark_theme"
        private const val EXTRA_LANGUAGE_CODE = "extra_language_code"
        private const val EXTRA_SAFE_MODE = "extra_safe_mode"

        fun createIntent(
            context: Context,
            portal: SchoolPortal,
            isDarkTheme: Boolean,
            languageCode: String,
            safeMode: Boolean
        ): Intent {
            return Intent(context, ExamActivity::class.java).apply {
                putExtra(EXTRA_PORTAL_URL, portal.url)
                putExtra(EXTRA_CUSTOM_USER_AGENT, portal.customUserAgent)
                putExtra(EXTRA_EXAM_KEY, portal.examKey)
                putExtra(EXTRA_CUSTOM_APP_SIGNATURE, portal.customAppSignature)
                putExtra(EXTRA_DARK_THEME, isDarkTheme)
                putExtra(EXTRA_LANGUAGE_CODE, languageCode)
                putExtra(EXTRA_SAFE_MODE, safeMode)
            }
        }
    }
}
