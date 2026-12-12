package com.kakaopopup.notifier.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.graphics.drawable.Icon
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat

data class ParsedKakaoMessage(
    val notificationKey: String,
    val roomName: String,
    val shortcutId: String?,
    val displayTitle: String,
    val sender: String,
    val message: String,
    val messageTimestamp: Long,
    val hasExplicitMessageTimestamp: Boolean,
    val contentIntent: PendingIntent,
    val largeIcon: Icon?
)

object KakaoMessageParser {

    const val KAKAO_TALK_PACKAGE = "com.kakao.talk"
    private const val RECENT_AUDIBLE_THRESHOLD_MS = 2_500L

    private val ALLOWED_CATEGORIES = setOf(
        Notification.CATEGORY_MESSAGE,
        Notification.CATEGORY_SOCIAL
    )

    /**
     * 카카오톡 알림 중 실제 채팅 메시지 알림만 파싱해 반환합니다.
     * 그룹 요약, 진행률, 상단 고정/포그라운드 서비스, 통화, 시스템 알림은 null을 반환합니다.
     */
    fun parseMessage(
        sbn: StatusBarNotification,
        rankingMap: NotificationListenerService.RankingMap?
    ): ParsedKakaoMessage? {
        if (sbn.packageName != KAKAO_TALK_PACKAGE) return null

        val notification = sbn.notification ?: return null
        val flags = notification.flags

        // 1. 그룹 요약, 진행 중/상단 고정, 지울 수 없는 시스템 알림 제외
        if ((flags and Notification.FLAG_GROUP_SUMMARY) != 0) return null
        if ((flags and Notification.FLAG_ONGOING_EVENT) != 0) return null
        if ((flags and Notification.FLAG_FOREGROUND_SERVICE) != 0) return null
        if ((flags and Notification.FLAG_NO_CLEAR) != 0) return null
        if (sbn.isOngoing || !sbn.isClearable) return null

        // 2. 채팅방 이동 Intent가 없으면 시스템/상태 알림으로 간주해 제외
        val contentIntent = notification.contentIntent ?: return null

        // 3. 카테고리가 명시되어 있고 메시지가 아니면 제외 (진행률, 통화, 서비스, 시스템 등)
        val category = notification.category
        if (category != null && category !in ALLOWED_CATEGORIES) return null

        val extras = notification.extras ?: return null

        // 4. 파일 전송/백업 등 진행률 바 알림 제외
        val progressMax = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
        val progressIndeterminate = extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)
        if (progressMax > 0 || progressIndeterminate) return null

        // 5. MessagingStyle 추출 시도
        val messagingStyle = runCatching {
            NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification)
        }.getOrNull()
        val hasMessagingStyle = messagingStyle != null && messagingStyle.messages.isNotEmpty()

        // 6. 채널 ID/이름 기반 비메시지 알림 제외 (MessagingStyle이 없는 경우)
        if (!hasMessagingStyle && rankingMap != null) {
            val ranking = NotificationListenerService.Ranking()
            if (rankingMap.getRanking(sbn.key, ranking)) {
                val channel = ranking.channel
                if (channel != null && MessageDeduplicator.isNonMessageChannel(
                        channel.id,
                        channel.name?.toString()
                    )
                ) {
                    return null
                }
            }
        }

        // 7. 보낸 사람, 채팅방 이름, 메시지 내용 추출
        var sender = ""
        var roomTitle: String? = null
        var messageText = ""
        var messageTimestamp = 0L
        var hasExplicitTimestamp = false

        if (hasMessagingStyle && messagingStyle != null) {
            val latest = messagingStyle.messages.last()
            sender = latest.person?.name?.toString()?.trim().orEmpty()
            messageText = latest.text?.toString()?.trim().orEmpty()
            roomTitle = messagingStyle.conversationTitle?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            if (latest.timestamp > 0L) {
                messageTimestamp = latest.timestamp
                hasExplicitTimestamp = true
            }
        }

        if (sender.isEmpty()) {
            sender = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        }
        if (messageText.isEmpty()) {
            val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim()
            val normalText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim()
            messageText = when {
                !normalText.isNullOrEmpty() -> normalText
                !bigText.isNullOrEmpty() -> bigText
                else -> ""
            }
        }
        if (roomTitle == null) {
            roomTitle = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)
                ?.toString()
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
        }

        if (sender.isEmpty() || messageText.isEmpty()) return null

        // 8. 시스템/로그인/백업/통화 텍스트 패턴 제외
        if (MessageDeduplicator.isSystemNotificationContent(sender, messageText, hasMessagingStyle)) {
            return null
        }

        // 필터 기준이 되는 채팅방 이름: 단체방이면 방 이름, 1:1이면 상대방 이름
        val roomName = if (!roomTitle.isNullOrEmpty()) roomTitle else sender

        // 단체 채팅방인 경우 One UI 간략 팝업에서도 채팅방 이름이 보이도록 제목 구성
        val displayTitle = if (!roomTitle.isNullOrEmpty() && !roomTitle.equals(sender, ignoreCase = true)) {
            "$sender ($roomTitle)"
        } else {
            sender
        }

        val effectiveTimestamp = when {
            messageTimestamp > 0L -> messageTimestamp
            notification.`when` > 0L -> notification.`when`
            else -> sbn.postTime
        }

        val shortcutId = notification.shortcutId?.trim()?.takeIf { it.isNotEmpty() }

        return ParsedKakaoMessage(
            notificationKey = sbn.key,
            roomName = roomName,
            shortcutId = shortcutId,
            displayTitle = displayTitle,
            sender = sender,
            message = messageText,
            messageTimestamp = effectiveTimestamp,
            hasExplicitMessageTimestamp = hasExplicitTimestamp,
            contentIntent = contentIntent,
            largeIcon = notification.getLargeIcon()
        )
    }

    /**
     * 원본 카카오톡 알림 자체가 이미 소리/진동 및 Heads-up 팝업을 발생시키고 있는지 판별합니다.
     * - PC 카카오톡 사용 중 무음/저중요도/setSilent(true)로 내려오는 알림: false
     * - 모바일 단독 사용 중 카카오톡 기본 IMPORTANCE_HIGH 팝업: true (중복 스킵 + 자동 학습 대상)
     */
    fun isOriginalNotificationAlerting(
        sbn: StatusBarNotification,
        rankingMap: NotificationListenerService.RankingMap?,
        isUpdateToExistingKey: Boolean,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        val notification = sbn.notification ?: return false
        val flags = notification.flags

        // 1. Notification.Builder.setSilent(true)는 비요약 알림에 GROUP_ALERT_SUMMARY를 설정함
        val isSummary = (flags and Notification.FLAG_GROUP_SUMMARY) != 0
        if (!isSummary && notification.groupAlertBehavior == Notification.GROUP_ALERT_SUMMARY) {
            return false
        }

        // 2. 이미 표시 중인 알림 키에 FLAG_ONLY_ALERT_ONCE로 업데이트되면 시스템이 재알림을 억제함
        if (isUpdateToExistingKey && (flags and Notification.FLAG_ONLY_ALERT_ONCE) != 0) {
            return false
        }

        if (rankingMap == null) return false

        val ranking = NotificationListenerService.Ranking()
        if (!rankingMap.getRanking(sbn.key, ranking)) return false

        // 3. Android 10+(API 29+)에서 시스템이 방금 실제로 소리/진동 알림을 울렸다면 중복 스킵
        val lastAudible = ranking.lastAudiblyAlertedMillis
        if (lastAudible > 0L && (nowMs - lastAudible) in 0L..RECENT_AUDIBLE_THRESHOLD_MS) {
            return true
        }

        // 4. Heads-up 팝업은 IMPORTANCE_HIGH 이상에서만 표시됨
        if (ranking.importance < NotificationManager.IMPORTANCE_HIGH || ranking.isAmbient) {
            return false
        }

        // 5. 채널 자체의 중요도 및 소리/진동 설정 확인
        val channel = ranking.channel
        if (channel != null) {
            if (channel.importance < NotificationManager.IMPORTANCE_HIGH) {
                return false
            }
            if (MessageDeduplicator.isSilentChannelIdentifier(channel.id, channel.name?.toString())) {
                return false
            }
            val hasSound = channel.sound != null && channel.sound.toString().isNotEmpty()
            val hasVibration = channel.shouldVibrate()
            if (!hasSound && !hasVibration) {
                return false
            }
        }

        // IMPORTANCE_HIGH + 소리 또는 진동 활성 + 무음 플래그 없음 -> 카카오톡 자체 팝업이 이미 동작 중
        return true
    }
}
