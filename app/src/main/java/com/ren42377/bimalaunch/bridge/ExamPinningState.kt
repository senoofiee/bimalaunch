package com.ren42377.bimalaunch.bridge

import android.app.ActivityManager
import android.content.Context
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * Process-wide pin state shared between [WebAppInterface], [ExamActivity], and Float AI.
 *
 * Two modes depending on the Safe Mode setting:
 * - Safe Mode off (spoofing): [isPinned] strictly tracks the exam website's own
 *   startPinningApp()/stopPinningApp() requests and is what isAppPinned() reports.
 *   Entering the WebView does NOT auto-pin; real Android LockTask engages only when the
 *   website requests pinning (or when toggled locally in Float), while local unpinning
 *   leaves [isPinned] unchanged and keeps/enters fullscreen. When the website later calls
 *   stopPinningApp() (such as on logout), real LockTask is released automatically if active.
 *   Meanwhile [isDevicePinned] always mirrors Android's real lockTaskModeState for the Float icon.
 * - Safe Mode on (honest): pinning and status follow the real lock task state without
 *   any Float override icon.
 */
object ExamPinningState {

    /**
     * Website-facing pin flag used while Safe Mode is off; only mutated by website requests.
     */
    @Volatile
    var isPinned: Boolean = false
        private set

    /**
     * Real pinning request flag used while Safe Mode is on. This is not a verified
     * state; use [isAppPinnedFor] when the portal asks whether the app is pinned.
     */
    @Volatile
    var isRealPinningRequested: Boolean = false
        private set

    /**
     * Observable real Android LockTask state displayed by the Float pinning icon when Safe Mode is off.
     */
    var isDevicePinned by mutableStateOf(false)
        private set

    @Volatile
    private var userManuallyUnpinned = false

    @Volatile
    private var pendingPinUptimeMs = 0L

    /**
     * Applies or clears immersive fullscreen according to [pinned]. Safe to call
     * repeatedly; must run on the UI thread.
     */
    fun applyImmersiveMode(
        activity: ComponentActivity,
        pinned: Boolean = isPinned || isRealPinningRequested
    ) {
        val window = activity.window
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (pinned) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    /**
     * Clears all session flags; called when a fresh exam session starts.
     */
    fun reset() {
        isPinned = false
        isRealPinningRequested = false
        isDevicePinned = false
        userManuallyUnpinned = false
        pendingPinUptimeMs = 0L
    }

    /**
     * Toggles real Android screen pinning from the Float menu (only active when Safe Mode is off)
     * without changing what [WebAppInterface.isAppPinned] reports to the website.
     *
     * @return true if pinning was requested/active, false if pinning was turned off.
     */
    fun toggleDevicePinning(activity: ComponentActivity, safeMode: Boolean): Boolean {
        if (safeMode) return isLockTaskActive(activity)
        val currentlyPinned = isLockTaskActive(activity) || isDevicePinned
        return if (currentlyPinned) {
            userManuallyUnpinned = true
            pendingPinUptimeMs = 0L
            activity.runOnUiThread {
                runCatching {
                    activity.stopLockTask()
                }
                isDevicePinned = isLockTaskActive(activity)
                // Enter/keep fullscreen when releasing device pinning if website pin status is true.
                applyImmersiveMode(activity, pinned = isPinned)
            }
            false
        } else {
            userManuallyUnpinned = false
            pendingPinUptimeMs = SystemClock.uptimeMillis()
            activity.runOnUiThread {
                runCatching {
                    activity.startLockTask()
                }
                isDevicePinned = isLockTaskActive(activity)
                applyImmersiveMode(activity, pinned = isPinned)
            }
            true
        }
    }

    /**
     * Synchronizes [isDevicePinned] strictly with Android's live LockTask state.
     */
    fun syncDevicePinState(activity: ComponentActivity, safeMode: Boolean) {
        if (safeMode) return
        val active = isLockTaskActive(activity)
        if (active) {
            pendingPinUptimeMs = 0L
            isDevicePinned = true
            return
        }
        val withinShortTransition = pendingPinUptimeMs > 0L &&
            (SystemClock.uptimeMillis() - pendingPinUptimeMs) < 700L &&
            !activity.hasWindowFocus()
        if (!withinShortTransition) {
            isDevicePinned = false
        }
    }

    /**
     * Answers the portal's isAppPinned() probe. With Safe Mode on this queries the
     * actual lock task state; with Safe Mode off it returns only the website's own flag.
     */
    fun isAppPinnedFor(activity: ComponentActivity, safeMode: Boolean): Boolean {
        return if (safeMode) isLockTaskActive(activity) else isPinned
    }

    /**
     * Handles the portal's startPinningApp() request.
     * When Safe Mode is off, engages real Android screen pinning only once the website
     * actively requests pinning (unless the user already unpinned locally).
     */
    fun pin(activity: ComponentActivity, safeMode: Boolean) {
        if (safeMode) {
            isRealPinningRequested = true
            activity.runOnUiThread {
                runCatching { activity.startLockTask() }
                applyImmersiveMode(activity)
            }
        } else {
            isPinned = true
            activity.runOnUiThread {
                if (!userManuallyUnpinned && !isLockTaskActive(activity)) {
                    pendingPinUptimeMs = SystemClock.uptimeMillis()
                    runCatching { activity.startLockTask() }
                    isDevicePinned = isLockTaskActive(activity)
                } else {
                    isDevicePinned = isLockTaskActive(activity)
                }
                applyImmersiveMode(activity, pinned = true)
            }
        }
    }

    /**
     * Handles the portal's stopPinningApp() request (for example when logging out of the exam).
     * Automatically releases any active real Android screen pinning and clears fullscreen.
     */
    fun unpin(activity: ComponentActivity, safeMode: Boolean) {
        if (safeMode) {
            isRealPinningRequested = false
            activity.runOnUiThread {
                runCatching { activity.stopLockTask() }
                applyImmersiveMode(activity)
            }
        } else {
            isPinned = false
            userManuallyUnpinned = false
            pendingPinUptimeMs = 0L
            activity.runOnUiThread {
                if (isLockTaskActive(activity)) {
                    runCatching { activity.stopLockTask() }
                }
                isDevicePinned = isLockTaskActive(activity)
                applyImmersiveMode(activity, pinned = false)
            }
        }
    }

    /**
     * Stops any active lock task and resets all session flags when leaving ExamActivity.
     */
    fun exitSession(activity: ComponentActivity) {
        isPinned = false
        isRealPinningRequested = false
        isDevicePinned = false
        userManuallyUnpinned = false
        pendingPinUptimeMs = 0L
        activity.runOnUiThread {
            runCatching { activity.stopLockTask() }
            applyImmersiveMode(activity, pinned = false)
        }
    }

    private fun isLockTaskActive(activity: ComponentActivity): Boolean {
        val activityManager =
            activity.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        return activityManager.lockTaskModeState != ActivityManager.LOCK_TASK_MODE_NONE
    }
}
