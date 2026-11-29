package com.ren42377.bimalaunch.bridge

import android.content.pm.PackageManager
import android.os.Build
import android.webkit.JavascriptInterface
import androidx.activity.ComponentActivity
import com.ren42377.bimalaunch.security.CryptoUtils

/**
 * JavaScript bridge exposed to the CBT WebView under the "JSBridge" global name.
 *
 * Device probes and screen pinning are simulated so the exam portal keeps its session
 * alive even when the user leaves and re-enters the app:
 * - [isDevice] always reports a genuine device. Note the original bridge semantics:
 *   it returned true when an emulator or missing Play Store was detected, so the
 *   "clean" answer is false.
 * - [isForbidden] always reports no forbidden packages installed.
 * - [startPinningApp] / [stopPinningApp] toggle the virtual pin state read back by
 *   [isAppPinned], and also switch the exam screen between immersive fullscreen and
 *   normal system bars. No real lock task is engaged.
 */
class WebAppInterface(
    private val activity: ComponentActivity,
    private val customAppSignature: String = ""
) {

    @JavascriptInterface
    fun isDevice(): Boolean {
        return false
    }

    @JavascriptInterface
    fun isForbidden(): Boolean {
        return false
    }

    @JavascriptInterface
    fun isAppPinned(): Boolean {
        return ExamPinningState.isPinned
    }

    @JavascriptInterface
    fun startPinningApp() {
        // Simulated pinning: remember the portal's request and enter immersive
        // fullscreen, but never engage the real lock task.
        ExamPinningState.isPinned = true
        activity.runOnUiThread {
            ExamPinningState.applyImmersiveMode(activity)
        }
    }

    @JavascriptInterface
    fun stopPinningApp() {
        ExamPinningState.isPinned = false
        activity.runOnUiThread {
            ExamPinningState.applyImmersiveMode(activity)
        }
    }

    @JavascriptInterface
    fun getAppSignatureHash(): String {
        val override = customAppSignature.trim()
        if (override.isNotEmpty()) {
            return override
        }
        return try {
            val packageManager = activity.packageManager
            val packageName = activity.packageName
            val signatureBytes: ByteArray? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val packageInfo = packageManager.getPackageInfo(
                    packageName,
                    PackageManager.GET_SIGNING_CERTIFICATES
                )
                packageInfo.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
            } else {
                @Suppress("DEPRECATION")
                val packageInfo = packageManager.getPackageInfo(
                    packageName,
                    PackageManager.GET_SIGNATURES
                )
                @Suppress("DEPRECATION")
                packageInfo.signatures?.firstOrNull()?.toByteArray()
            }

            if (signatureBytes == null) {
                ""
            } else {
                CryptoUtils.sha256Hex(signatureBytes)
            }
        } catch (e: Exception) {
            e.printStackTrace()
            ""
        }
    }
}
