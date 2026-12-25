package com.robit.id

import android.app.Application

class RobitApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        com.robit.id.i18n.Lang.load(com.robit.id.data.ModulePrefs(this))
    }
}
