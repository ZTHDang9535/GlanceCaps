package io.github.odlaver.tepi

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View

// Haptics answer a finger, never an event
object Buzz {
    // Pull went far enough to open
    fun open(v: View) = play(v, when {
        Build.VERSION.SDK_INT >= 34 -> HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE
        Build.VERSION.SDK_INT >= 30 -> HapticFeedbackConstants.CONFIRM
        else -> HapticFeedbackConstants.CONTEXT_CLICK
    })

    fun back(v: View) { if (Build.VERSION.SDK_INT >= 34) play(v, HapticFeedbackConstants.GESTURE_THRESHOLD_DEACTIVATE) }

    fun close(v: View) = play(v, if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.GESTURE_END else HapticFeedbackConstants.CONTEXT_CLICK)

    fun tick(v: View) = play(v, if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.SEGMENT_TICK else HapticFeedbackConstants.CLOCK_TICK)

    fun hold(v: View) = play(v, HapticFeedbackConstants.LONG_PRESS)

    fun tap(v: View) = play(v, HapticFeedbackConstants.CONTEXT_CLICK)

    private fun play(v: View, what: Int) { v.performHapticFeedback(what) }
}
