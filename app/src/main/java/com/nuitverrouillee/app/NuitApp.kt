package com.nuitverrouillee.app

import android.app.Application
import com.nuitverrouillee.app.core.NightModeController
import com.nuitverrouillee.app.data.EventLog
import com.nuitverrouillee.app.data.SettingsStore
import com.nuitverrouillee.app.service.Notifications

class NuitApp : Application() {

    override fun onCreate() {
        super.onCreate()
        SettingsStore.get(this)
        EventLog.get(this)
        Notifications.createChannels(this)
        // Répare un état laissé par un kill du process et replanifie tout.
        NightModeController.get(this).onApplicationStart()
    }
}
