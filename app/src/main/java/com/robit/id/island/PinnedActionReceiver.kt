package com.robit.id.island

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class PinnedActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == PinnedUtilityActions.ACTION_EXEC) {
            val actionId = intent.getStringExtra(PinnedUtilityActions.EXTRA_ACTION_ID) ?: return
            PinnedUtilityActions.execute(context.applicationContext, actionId)
        }
    }
}
