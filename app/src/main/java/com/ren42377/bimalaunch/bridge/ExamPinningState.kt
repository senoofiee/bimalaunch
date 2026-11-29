package com.ren42377.bimalaunch.bridge

import androidx.activity.ComponentActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * Process-wide pin state shared between [WebAppInterface] and ExamActivity.
 *
 * Two modes depending on the Safe Mode setting:
 * - Safe Mode off (spoofing): pinning is virtual. [isPinned] remembers the portal's
 *   startPinningApp()/stopPinningApp() requests but no lock task is ever engaged; the
 *   exam screen just toggles immersive fullscreen.
 * - Safe Mode on (honest): pinning is real. [isReallyPinned] tracks genuine
 *   startLockTask()/stopLockTask() calls so the portal's pin requests really pin
 *   the screen.
 *
 * In both modes a pinned exam screen shows immersive fullscreen (system bars hidden
 * with swipe-to-reveal); unpinning restores the system bars.
 */
object ExamPinningState {

    /**
     * Virtual pin flag used while Safe Mode is off; never engages a lock task.
     */
    @Volatile
    var isPinned: Boolean = false
        private set

    /**
     * Real lock-task flag used while Safe Mode is on.
     */
    @Volatile
    var isReallyPinned: Boolean = false
        private set

    /**
     * Applies or clears immersive fullscreen according to [pinned]. Safe to call
     * repeatedly; must run on the UI thread. Defaults to the combined pin state so
     * both virtual and real pinning keep the exam screen fullscreen.
     */
    fun applyImmersiveMode(
        activity: ComponentActivity,
        pinned: Boolean = isPinned || isReallyPinned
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
     * Clears both flags; called when a new exam session starts.
     */
    fun reset() {
        isPinned = false
        isReallyPinned = false
    }

    /**
     * Answers the portal's isAppPinned() probe according to the active Safe Mode.
     */
    fun isAppPinnedFor(safeMode: Boolean): Boolean {
        return if (safeMode) isReallyPinned else isPinned
    }

    /**
     * Handles the portal's startPinningApp() request. With Safe Mode on this engages a
     * real lock task; otherwise it only stores the virtual pin and applies fullscreen.
     */
    fun pin(activity: ComponentActivity, safeMode: Boolean) {
        if (safeMode) {
            isReallyPinned = true
            activity.runOnUiThread {
                try {
                    activity.startLockTask()
                } catch (_: Exception) {
                }
                applyImmersiveMode(activity)
            }
        } else {
            isPinned = true
            activity.runOnUiThread {
                applyImmersiveMode(activity)
            }
        }
    }

    /**
     * Handles the portal's stopPinningApp() request; mirror image of [pin].
     */
    fun unpin(activity: ComponentActivity, safeMode: Boolean) {
        if (safeMode) {
            isReallyPinned = false
            activity.runOnUiThread {
                try {
                    activity.stopLockTask()
                } catch (_: Exception) {
                }
                applyImmersiveMode(activity)
            }
        } else {
            isPinned = false
            activity.runOnUiThread {
                applyImmersiveMode(activity)
            }
        }
    }
}
