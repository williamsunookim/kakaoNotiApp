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

        // 서비스 연결 시점에 알림창에 존재하는 카카오톡 알림 키 및 최근 대상(메모리 전용) 동기화
        runCatching {
            val rankingMap = currentRanking
            activeNotifications?.forEach { sbn ->
                if (sbn.packageName == KakaoMessageParser.KAKAO_TALK_PACKAGE) {
                    activeKakaoKeys.add(sbn.key)
                    KakaoMessageParser.parseMessage(sbn, rankingMap)?.let { parsed ->
                        recordRecentCandidates(parsed)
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

        // UI에서 수동으로 원탭 추가할 수 있도록 메모리 내 최근 후보만 갱신 (자동 허용 안 함)
        recordRecentCandidates(parsed)

        if (!preferences.isServiceEnabled) return

        // 기존 카카오톡 알림이 이미 Heads-up/소리·진동으로 울리고 있다면 중복 팝업 생략
        if (KakaoMessageParser.isOriginalNotificationAlerting(sbn, rankingMap, wasAlreadyActive)) {
            deduplicator.recordAlreadyAlerted(
                notificationKey = parsed.notificationKey,
                sender = parsed.sender,
                message = parsed.message,
                messageTimestamp = parsed.messageTimestamp,
                hasExplicitMessageTimestamp = parsed.hasExplicitMessageTimestamp
            )
            return
        }

        // 핵심 필터: 사용자가 직접 등록한 사람(또는 채팅방)만 강제 팝업
        if (!preferences.isAllowed(parsed.roomName, parsed.sender)) {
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

    private fun recordRecentCandidates(parsed: ParsedKakaoMessage) {
        if (!RoomFilterLogic.matchesName(parsed.roomName, parsed.sender)) {
            ServiceState.recordRecentRoom(parsed.roomName)
        }
        ServiceState.recordRecentRoom(parsed.sender)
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
