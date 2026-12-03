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
 *   Meanwhile real Android LockTask starts automatically on entering the exam and can
 *   be toggled from the Float menu via [isDevicePinned]. Fullscreen follows [isPinned]
 *   so releasing device pinning while the website considers the app pinned keeps/enters
 *   immersive fullscreen.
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
    private var initialPinDispatched = false

    @Volatile
    private var userManuallyUnpinned = false

    @Volatile
    private var lastPinAttemptUptimeMs = 0L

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
        initialPinDispatched = false
        userManuallyUnpinned = false
        lastPinAttemptUptimeMs = 0L
    }

    /**
     * Automatically engages Android screen pinning on session start when Safe Mode is off
     * without marking [isPinned] true before the website calls startPinningApp().
     */
    fun startInitialPinning(activity: ComponentActivity, safeMode: Boolean) {
        if (safeMode || initialPinDispatched) return
        initialPinDispatched = true
        lastPinAttemptUptimeMs = SystemClock.uptimeMillis()
        activity.runOnUiThread {
            if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
            runCatching {
                activity.startLockTask()
            }
            isDevicePinned = true
            applyImmersiveMode(activity)
        }
    }

    /**
     * Toggles real Android screen pinning from the Float menu (only active when Safe Mode is off)
     * without changing what [WebAppInterface.isAppPinned] reports to the website.
     *
     * @return true if pinning is now active, false if pinning was turned off.
     */
    fun toggleDevicePinning(activity: ComponentActivity, safeMode: Boolean): Boolean {
        if (safeMode) return isLockTaskActive(activity)
        val currentlyPinned = isLockTaskActive(activity) || isDevicePinned
        return if (currentlyPinned) {
            userManuallyUnpinned = true
            isDevicePinned = false
            activity.runOnUiThread {
                runCatching {
                    activity.stopLockTask()
                }
                // Enter/keep fullscreen when releasing device pinning if website pin status is true.
                applyImmersiveMode(activity, pinned = isPinned)
            }
            false
        } else {
            userManuallyUnpinned = false
            isDevicePinned = true
            lastPinAttemptUptimeMs = SystemClock.uptimeMillis()
            activity.runOnUiThread {
                runCatching {
                    activity.startLockTask()
                }
                applyImmersiveMode(activity, pinned = isPinned)
            }
            true
        }
    }

    /**
     * Synchronizes [isDevicePinned] with Android's live LockTask state when window focus settles.
     */
    fun syncDevicePinState(activity: ComponentActivity, safeMode: Boolean) {
        if (safeMode) return
        if (!initialPinDispatched) return
        val active = isLockTaskActive(activity)
        if (active) {
            isDevicePinned = true
        } else if (SystemClock.uptimeMillis() - lastPinAttemptUptimeMs > 1_500L) {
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
                    runCatching { activity.startLockTask() }
                    isDevicePinned = true
                }
                applyImmersiveMode(activity, pinned = true)
            }
        }
    }

    /**
     * Handles the portal's stopPinningApp() request.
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
            activity.runOnUiThread {
                if (isLockTaskActive(activity)) {
                    runCatching { activity.stopLockTask() }
                }
                isDevicePinned = false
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
