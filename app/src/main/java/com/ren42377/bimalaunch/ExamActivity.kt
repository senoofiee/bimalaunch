package com.ren42377.bimalaunch

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.SideEffect
import com.ren42377.bimalaunch.ai.auto.AutoController
import com.ren42377.bimalaunch.ai.chat.ChatController
import com.ren42377.bimalaunch.bridge.ExamPinningState
import com.ren42377.bimalaunch.data.model.AppLanguage
import com.ren42377.bimalaunch.data.model.SchoolPortal
import com.ren42377.bimalaunch.security.UrlSanitizer
import com.ren42377.bimalaunch.ui.exam.ExamWebViewScreen
import com.ren42377.bimalaunch.ui.exam.InWebViewFloatOverlayState
import com.ren42377.bimalaunch.ui.exam.rememberInWebViewFloatOverlayState
import com.ren42377.bimalaunch.ui.strings.AppStrings
import com.ren42377.bimalaunch.ui.theme.BimaLaunchTheme

/**
 * Isolated second activity dedicated to running the CBT exam WebView with JSBridge,
 * custom User-Agent, custom AppSignature support, and the Volume Up-activated Float AI overlay.
 */
class ExamActivity : ComponentActivity() {

    private val chatController: ChatController by lazy {
        (application as BimaLaunchApplication).container.chatController
    }

    private val autoController: AutoController by lazy {
        (application as BimaLaunchApplication).container.autoController
    }

    private var floatOverlayState: InWebViewFloatOverlayState? = null
    private var consumeNextVolumeUpRelease = false
    private var unavailablePickerMessage = ""
    private var currentSafeMode = false

    private val photoPickerLauncher = registerForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(8)
    ) { uris ->
        if (uris.isNotEmpty()) {
            chatController.importAttachments(uris)
        }
    }

    private val legacyImagePickerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val uris = extractUrisFromIntent(result.data)
            if (uris.isNotEmpty()) {
                chatController.importAttachments(uris)
            }
        }
    }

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
        currentSafeMode = safeMode

        val launchUrl = UrlSanitizer.buildExamLaunchUrl(baseUrl, examKey)
        if (launchUrl.isBlank()) {
            finish()
            return
        }

        val strings = AppStrings.forLanguage(language)
        unavailablePickerMessage = strings.overlayPhotoPickerError

        setContent {
            val overlayState = rememberInWebViewFloatOverlayState(chatController, autoController)
            SideEffect {
                floatOverlayState = overlayState
                unavailablePickerMessage = strings.overlayPhotoPickerError
            }

            BimaLaunchTheme(darkTheme = isDarkTheme) {
                ExamWebViewScreen(
                    activity = this@ExamActivity,
                    launchUrl = launchUrl,
                    customUserAgent = customUserAgent,
                    customAppSignature = customAppSignature,
                    safeMode = safeMode,
                    strings = strings,
                    chatController = chatController,
                    autoController = autoController,
                    overlayState = overlayState,
                    onPickImages = ::launchImagePicker,
                    onWebViewCreated = { },
                    onExitExam = {
                        overlayState.dismissImmediate()
                        ExamPinningState.exitSession(this@ExamActivity)
                        finish()
                    }
                )
            }
        }

        lowerAllDeviceAudioStreams()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            val state = floatOverlayState
            if (event.action == KeyEvent.ACTION_DOWN) {
                if (event.repeatCount == 0 && state != null) {
                    consumeNextVolumeUpRelease = true
                    state.onVolumeUpPressed()
                    return true
                }
                if (consumeNextVolumeUpRelease) {
                    return true
                }
            } else if (event.action == KeyEvent.ACTION_UP) {
                if (consumeNextVolumeUpRelease) {
                    consumeNextVolumeUpRelease = false
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onResume() {
        super.onResume()
        lowerAllDeviceAudioStreams()
        if (!currentSafeMode) {
            ExamPinningState.syncDevicePinState(this, currentSafeMode)
        }
    }

    override fun onPause() {
        consumeNextVolumeUpRelease = false
        super.onPause()
    }

    override fun onDestroy() {
        if (isFinishing) {
            autoController.stopAll()
            autoController.closeDetector()
            chatController.stop()
        }
        floatOverlayState = null
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Sync live pinning status and re-apply immersive fullscreen whenever window focus settles.
        if (hasFocus) {
            if (!currentSafeMode) {
                ExamPinningState.syncDevicePinState(this, currentSafeMode)
            }
            ExamPinningState.applyImmersiveMode(this)
        }
    }

    private fun lowerAllDeviceAudioStreams() {
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val streams = buildList {
            add(AudioManager.STREAM_MUSIC)
            add(AudioManager.STREAM_RING)
            add(AudioManager.STREAM_NOTIFICATION)
            add(AudioManager.STREAM_ALARM)
            add(AudioManager.STREAM_SYSTEM)
            add(AudioManager.STREAM_VOICE_CALL)
            add(AudioManager.STREAM_DTMF)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                add(AudioManager.STREAM_ACCESSIBILITY)
            }
        }
        for (stream in streams) {
            val minVolume = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                runCatching { audioManager.getStreamMinVolume(stream) }.getOrDefault(0).coerceAtLeast(0)
            } else {
                0
            }
            val loweredToMin = runCatching {
                audioManager.setStreamVolume(stream, minVolume, 0)
                true
            }.getOrDefault(false)
            if (!loweredToMin && minVolume == 0) {
                // Streams protected by Do Not Disturb allow volume 1 without special policy permission.
                runCatching { audioManager.setStreamVolume(stream, 1, 0) }
            }
            runCatching {
                audioManager.adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, 0)
            }
        }
    }

    private fun launchImagePicker() {
        try {
            photoPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        } catch (_: Exception) {
            try {
                val fallback = Intent(Intent.ACTION_GET_CONTENT).apply {
                    type = "image/*"
                    addCategory(Intent.CATEGORY_OPENABLE)
                    putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                }
                legacyImagePickerLauncher.launch(fallback)
            } catch (_: Exception) {
                Toast.makeText(this, unavailablePickerMessage, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun extractUrisFromIntent(data: Intent?): List<Uri> {
        if (data == null) return emptyList()
        val collected = linkedSetOf<Uri>()
        data.clipData?.let { clip ->
            for (index in 0 until clip.itemCount) {
                clip.getItemAt(index)?.uri?.let { collected += it }
            }
        }
        data.data?.let { collected += it }
        return collected.toList()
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
