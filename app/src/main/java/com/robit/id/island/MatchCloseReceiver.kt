package com.robit.id.island

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.robit.id.data.ModulePrefs
import com.robit.id.match.MatchTracker

class MatchCloseReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        ModulePrefs(context).matchEnabled = false
        MatchTracker.reset()
        context.getSystemService(NotificationManager::class.java).cancel(RobitNotifications.ID_MATCH)
        RobitService.sync(context)
    }

    companion object {
        const val ACTION = "com.robit.id.CLOSE_MATCH"
    }
}
