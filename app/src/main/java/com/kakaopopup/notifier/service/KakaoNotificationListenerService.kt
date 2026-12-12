package com.kakaopopup.notifier.service

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.kakaopopup.notifier.data.AppPreferences
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class KakaoNotificationListenerService : NotificationListenerService() {

    private lateinit var preferences: AppPreferences
    private val deduplicator = MessageDeduplicator()
    private val activeKakaoKeys = ConcurrentHashMap.newKeySet<String>()
    private val postedIdByKakaoKey = ConcurrentHashMap<String, Int>()
    private val notificationIdGenerator = AtomicInteger(INITIAL_NOTIFICATION_ID)

    override fun onCreate() {
        super.onCreate()
        preferences = AppPreferences(applicationContext)
        NotificationChannelHelper.ensureChannels(applicationContext)
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        ServiceState.setListenerConnected(true)

        // 서비스 연결 시점에 이미 알림창에 존재하는 카카오톡 알림 키 및 채팅방 목록 동기화
        runCatching {
            val rankingMap = currentRanking
            activeNotifications?.forEach { sbn ->
                if (sbn.packageName == KakaoMessageParser.KAKAO_TALK_PACKAGE) {
                    activeKakaoKeys.add(sbn.key)
                    KakaoMessageParser.parseMessage(sbn, rankingMap)?.let { parsed ->
                        ServiceState.recordRecentRoom(parsed.roomName)
                    }
                }
            }
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        ServiceState.setListenerConnected(false)

        // 삼성 One UI 절전/메모리 정리 등으로 연결이 해제된 경우 자동 재바인딩 요청
        if (::preferences.isInitialized && preferences.isServiceEnabled) {
            ServiceState.requestRebindIfGranted(applicationContext)
        }
    }

    override fun onDestroy() {
        ServiceState.setListenerConnected(false)
        ServiceState.clearRecentRooms()
        deduplicator.clearAll()
        activeKakaoKeys.clear()
        postedIdByKakaoKey.clear()
        super.onDestroy()
    }

    override fun onNotificationPosted(
        sbn: StatusBarNotification?,
        rankingMap: RankingMap?
    ) {
        if (sbn == null) return
        if (sbn.packageName != KakaoMessageParser.KAKAO_TALK_PACKAGE) return

        val wasAlreadyActive = !activeKakaoKeys.add(sbn.key)
        val parsed = KakaoMessageParser.parseMessage(sbn, rankingMap) ?: return

        // 최근 알림이 온 채팅방 이름을 메모리 목록에 기록 (UI에서 원탭 허용 가능)
        ServiceState.recordRecentRoom(parsed.roomName)

        if (!preferences.isServiceEnabled) return

        // 기존 카카오톡 알림이 이미 Heads-up/소리·진동으로 울리고 있다면:
        // 1) 중복 팝업 생략
        // 2) '알림 켠 채팅방'으로 자동 학습해 이후 PC 카톡 사용 중에도 팝업되도록 등록
        if (KakaoMessageParser.isOriginalNotificationAlerting(sbn, rankingMap, wasAlreadyActive)) {
            deduplicator.recordAlreadyAlerted(
                notificationKey = parsed.notificationKey,
                sender = parsed.sender,
                message = parsed.message,
                messageTimestamp = parsed.messageTimestamp,
                hasExplicitMessageTimestamp = parsed.hasExplicitMessageTimestamp
            )
            if (preferences.recordNativeAlertingRoom(parsed.roomName, parsed.shortcutId)) {
                ServiceState.notifyRoomsChanged()
            }
            return
        }

        // 핵심 필터: 허용된 채팅방(알림 켠 방 자동 학습 또는 직접 등록)만 강제 팝업!
        // 알림 꺼둔 채팅방은 알림센터(상단바)에만 조용히 남고 팝업/알림음이 울리지 않습니다.
        if (!preferences.isRoomAllowed(parsed.roomName, parsed.shortcutId)) {
            return
        }

        // 동일 메시지 중복 재발행(아바타 갱신 등) 차단
        val shouldNotify = deduplicator.shouldNotifyAndRecord(
            notificationKey = parsed.notificationKey,
            sender = parsed.sender,
            message = parsed.message,
            messageTimestamp = parsed.messageTimestamp,
            hasExplicitMessageTimestamp = parsed.hasExplicitMessageTimestamp
        )
        if (!shouldNotify) return

        // 같은 채팅방의 이전 미러 알림을 취소하고 새 ID로 발행해 One UI에서 매번 확실히 팝업되도록 보장
        val previousId = postedIdByKakaoKey.remove(parsed.notificationKey)
        if (previousId != null) {
            NotificationChannelHelper.cancelNotification(applicationContext, previousId)
        }

        val newId = nextNotificationId()
        postedIdByKakaoKey[parsed.notificationKey] = newId

        NotificationChannelHelper.showPopupNotification(
            context = applicationContext,
            notificationId = newId,
            title = parsed.displayTitle,
            message = parsed.message,
            timestamp = parsed.messageTimestamp,
            contentIntent = parsed.contentIntent,
            largeIcon = parsed.largeIcon,
            soundEnabled = preferences.isSoundEnabled,
            vibrationEnabled = preferences.isVibrationEnabled
        )
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn == null) return
        if (sbn.packageName != KakaoMessageParser.KAKAO_TALK_PACKAGE) return

        activeKakaoKeys.remove(sbn.key)
        deduplicator.clearKey(sbn.key)

        // PC에서 읽거나 원본 알림을 지우면 재생성된 미러 알림도 즉시 정리
        postedIdByKakaoKey.remove(sbn.key)?.let { mirroredId ->
            NotificationChannelHelper.cancelNotification(applicationContext, mirroredId)
        }
    }

    private fun nextNotificationId(): Int {
        val next = notificationIdGenerator.incrementAndGet()
        if (next >= MAX_NOTIFICATION_ID) {
            notificationIdGenerator.set(INITIAL_NOTIFICATION_ID)
        }
        return next
    }

    companion object {
        private const val INITIAL_NOTIFICATION_ID = 10_000
        private const val MAX_NOTIFICATION_ID = 800_000
    }
}
