package com.ren42377.bimalaunch.bridge

import android.content.pm.PackageManager
import android.os.Build
import android.webkit.JavascriptInterface
import androidx.activity.ComponentActivity
import com.ren42377.bimalaunch.security.CryptoUtils

/**
 * JavaScript bridge exposed to the CBT WebView under the "JSBridge" global name.
 *
 * Device probes are simulated so the exam portal keeps trusting the device:
 * - [isDevice] always reports a genuine device. Note the original bridge semantics:
 *   it returned true when an emulator or missing Play Store was detected, so the
 *   "clean" answer is false.
 * - [isForbidden] always reports no forbidden packages installed.
 *
 * Pinning behavior depends on the Safe Mode setting:
 * - Safe Mode off (default): [startPinningApp] / [stopPinningApp] only store a virtual
 *   pin flag read back by [isAppPinned]; the exam screen toggles immersive fullscreen
 *   and no lock task is engaged.
 * - Safe Mode on: pinning works for real. [startPinningApp] engages a genuine lock
 *   task (screen pinning) and [stopPinningApp] releases it, with [isAppPinned]
 *   querying the actual lock task state.
 */
class WebAppInterface(
    private val activity: ComponentActivity,
    private val customAppSignature: String = "",
    private val safeMode: Boolean = false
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
        return ExamPinningState.isAppPinnedFor(activity, safeMode)
    }

    @JavascriptInterface
    fun startPinningApp() {
        ExamPinningState.pin(activity, safeMode)
    }

    @JavascriptInterface
    fun stopPinningApp() {
        ExamPinningState.unpin(activity, safeMode)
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
