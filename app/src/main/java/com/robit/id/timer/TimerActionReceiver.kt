package com.robit.id.timer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class TimerActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_TOGGLE -> TimerController.togglePause(context)
            ACTION_RESET -> TimerController.reset(context)
            ACTION_CLOSE -> TimerController.close(context)
        }
    }

    companion object {
        const val ACTION_TOGGLE = "com.robit.id.TIMER_TOGGLE"
        const val ACTION_RESET = "com.robit.id.TIMER_RESET"
        const val ACTION_CLOSE = "com.robit.id.TIMER_CLOSE"
    }
}
