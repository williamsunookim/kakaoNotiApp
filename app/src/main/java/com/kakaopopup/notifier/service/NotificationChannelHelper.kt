package com.kakaopopup.notifier.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.RingtoneManager
import androidx.core.content.ContextCompat
import com.kakaopopup.notifier.R
import com.kakaopopup.notifier.ui.MainActivity

/**
 * Android 8.0+에서는 알림 채널 생성 후 소리/진동 속성이 고정되므로,
 * 앱 내 알림음·진동 ON/OFF 스위치가 즉시 반영되도록 4개의 IMPORTANCE_HIGH 채널을 운용합니다.
 */
object NotificationChannelHelper {

    const val CHANNEL_SOUND_VIBE = "kakao_popup_sound_vibe_v1"
    const val CHANNEL_SOUND_ONLY = "kakao_popup_sound_only_v1"
    const val CHANNEL_VIBE_ONLY = "kakao_popup_vibe_only_v1"
    const val CHANNEL_SILENT_POPUP = "kakao_popup_silent_v1"

    private const val TEST_NOTIFICATION_ID = 900_001
    private const val TEST_PENDING_INTENT_REQUEST_CODE = 900_002
    private const val MIRROR_TIMEOUT_MS = 30_000L

    private val VIBRATION_PATTERN = longArrayOf(0L, 180L, 90L, 180L)

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val defaultSoundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_INSTANT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val channels = listOf(
            createChannel(
                id = CHANNEL_SOUND_VIBE,
                name = context.getString(R.string.channel_sound_vibe_name),
                description = context.getString(R.string.channel_desc),
                soundEnabled = true,
                vibrationEnabled = true,
                soundUri = defaultSoundUri,
                audioAttributes = audioAttributes
            ),
            createChannel(
                id = CHANNEL_SOUND_ONLY,
                name = context.getString(R.string.channel_sound_only_name),
                description = context.getString(R.string.channel_desc),
                soundEnabled = true,
                vibrationEnabled = false,
                soundUri = defaultSoundUri,
                audioAttributes = audioAttributes
            ),
            createChannel(
                id = CHANNEL_VIBE_ONLY,
                name = context.getString(R.string.channel_vibe_only_name),
                description = context.getString(R.string.channel_desc),
                soundEnabled = false,
                vibrationEnabled = true,
                soundUri = defaultSoundUri,
                audioAttributes = audioAttributes
            ),
            createChannel(
                id = CHANNEL_SILENT_POPUP,
                name = context.getString(R.string.channel_silent_popup_name),
                description = context.getString(R.string.channel_desc),
                soundEnabled = false,
                vibrationEnabled = false,
                soundUri = defaultSoundUri,
                audioAttributes = audioAttributes
            )
        )

        manager.createNotificationChannels(channels)
    }

    private fun createChannel(
        id: String,
        name: String,
        description: String,
        soundEnabled: Boolean,
        vibrationEnabled: Boolean,
        soundUri: android.net.Uri?,
        audioAttributes: AudioAttributes
    ): NotificationChannel {
        return NotificationChannel(id, name, NotificationManager.IMPORTANCE_HIGH).apply {
            this.description = description
            this.lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            setShowBadge(false)
            if (soundEnabled && soundUri != null) {
                setSound(soundUri, audioAttributes)
            } else {
                setSound(null, null)
            }
            enableVibration(vibrationEnabled)
            if (vibrationEnabled) {
                vibrationPattern = VIBRATION_PATTERN
            }
        }
    }

    fun resolveChannelId(soundEnabled: Boolean, vibrationEnabled: Boolean): String {
        return when {
            soundEnabled && vibrationEnabled -> CHANNEL_SOUND_VIBE
            soundEnabled -> CHANNEL_SOUND_ONLY
            vibrationEnabled -> CHANNEL_VIBE_ONLY
            else -> CHANNEL_SILENT_POPUP
        }
    }

    fun showPopupNotification(
        context: Context,
        notificationId: Int,
        title: String,
        message: String,
        timestamp: Long,
        contentIntent: PendingIntent?,
        largeIcon: Icon?,
        soundEnabled: Boolean,
        vibrationEnabled: Boolean
    ) {
        if (!ServiceState.isPostNotificationGranted(context)) return
        ensureChannels(context)

        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channelId = resolveChannelId(soundEnabled, vibrationEnabled)

        val builder = Notification.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(Notification.BigTextStyle().bigText(message))
            .setCategory(Notification.CATEGORY_MESSAGE)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setColor(ContextCompat.getColor(context, R.color.kakao_accent))
            .setAutoCancel(true)
            .setOnlyAlertOnce(false)
            .setWhen(if (timestamp > 0L) timestamp else System.currentTimeMillis())
            .setShowWhen(true)
            .setTimeoutAfter(MIRROR_TIMEOUT_MS)

        if (contentIntent != null) {
            builder.setContentIntent(contentIntent)
        }
        if (largeIcon != null) {
            runCatching { builder.setLargeIcon(largeIcon) }
        }

        runCatching {
            manager.notify(notificationId, builder.build())
        }
    }

    fun showTestNotification(
        context: Context,
        soundEnabled: Boolean,
        vibrationEnabled: Boolean
    ): Boolean {
        if (!ServiceState.isPostNotificationGranted(context)) return false
        ensureChannels(context)

        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        val channelId = resolveChannelId(soundEnabled, vibrationEnabled)

        // 이전 테스트 알림을 먼저 제거해 삼성 One UI에서도 헤드업 팝업이 매번 확실히 뜨도록 처리
        manager.cancel(TEST_NOTIFICATION_ID)

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            TEST_PENDING_INTENT_REQUEST_CODE,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = Notification.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.test_notification_title))
            .setContentText(context.getString(R.string.test_notification_body))
            .setStyle(
                Notification.BigTextStyle()
                    .bigText(context.getString(R.string.test_notification_body))
            )
            .setCategory(Notification.CATEGORY_MESSAGE)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setColor(ContextCompat.getColor(context, R.color.kakao_accent))
            .setAutoCancel(true)
            .setOnlyAlertOnce(false)
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setContentIntent(pendingIntent)
            .build()

        return runCatching {
            manager.notify(TEST_NOTIFICATION_ID, notification)
            true
        }.getOrDefault(false)
    }

    fun cancelNotification(context: Context, notificationId: Int) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching { manager.cancel(notificationId) }
    }
}
