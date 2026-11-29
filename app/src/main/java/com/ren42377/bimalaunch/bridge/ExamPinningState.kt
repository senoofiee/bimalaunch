package com.ren42377.bimalaunch.bridge

import androidx.activity.ComponentActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * Process-wide virtual pin state shared between [WebAppInterface] and ExamActivity.
 *
 * Pinning is simulated: no lock task is ever engaged on the device. When the portal
 * pins the app, the exam screen enters immersive fullscreen (system bars hidden with
 * swipe-to-reveal); unpinning restores the system bars.
 */
object ExamPinningState {

    /**
     * Starts unpinned for each exam session and only changes through the portal's own
     * JSBridge pinning calls.
     */
    @Volatile
    var isPinned: Boolean = false

    /**
     * Applies or clears immersive fullscreen according to [pinned]. Safe to call
     * repeatedly; must run on the UI thread.
     */
    fun applyImmersiveMode(activity: ComponentActivity, pinned: Boolean = isPinned) {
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
}
