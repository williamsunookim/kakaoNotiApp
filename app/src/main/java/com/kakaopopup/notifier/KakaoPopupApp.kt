package com.kakaopopup.notifier

import android.app.Application
import com.kakaopopup.notifier.service.NotificationChannelHelper

class KakaoPopupApp : Application() {
    override fun onCreate() {
        super.onCreate()
        NotificationChannelHelper.ensureChannels(this)
    }
}
