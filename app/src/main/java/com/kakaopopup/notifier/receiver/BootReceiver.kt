package com.kakaopopup.notifier.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.kakaopopup.notifier.data.AppPreferences
import com.kakaopopup.notifier.service.NotificationChannelHelper
import com.kakaopopup.notifier.service.ServiceState

/**
 * 휴대폰 재부팅 또는 앱 업데이트 직후 알림 리스너 서비스의 재바인딩을 요청합니다.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }

        NotificationChannelHelper.ensureChannels(context)
        val prefs = AppPreferences(context)
        if (prefs.isServiceEnabled) {
            ServiceState.requestRebindIfGranted(context)
        }
    }
}
