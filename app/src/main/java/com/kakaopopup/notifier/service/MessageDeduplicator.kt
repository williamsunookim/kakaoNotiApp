package com.kakaopopup.notifier.service

import java.security.MessageDigest

/**
 * 메모리 내에서만 동작하는 경량 중복 알림 방지기 및 시스템 알림 필터 유틸리티.
 * 원문 메시지는 저장하지 않고 SHA-256 해시 지문만 제한된 크기(최대 64개)로 유지합니다.
 */
class MessageDeduplicator(
    private val contentDedupWindowMs: Long = DEFAULT_CONTENT_DEDUP_WINDOW_MS,
    private val exactDedupWindowMs: Long = DEFAULT_EXACT_DEDUP_WINDOW_MS,
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES
) {
    private data class KeyState(
        val contentHash: String,
        val exactHash: String?,
        val recordedAtMs: Long
    )

    private val stateByKey = object : LinkedHashMap<String, KeyState>(maxEntries, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, KeyState>?): Boolean {
            return size > maxEntries
        }
    }

    private val recentExactHashes = object : LinkedHashMap<String, Long>(maxEntries, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean {
            return size > maxEntries
        }
    }

    /**
     * 알림을 띄워야 하는 새 메시지이면 true를 반환하고 지문을 기록합니다.
     * 중복(프로필 이미지 업데이트, 연속 재발행 등)이면 false를 반환합니다.
     */
    @Synchronized
    fun shouldNotifyAndRecord(
        notificationKey: String,
        sender: String,
        message: String,
        messageTimestamp: Long,
        hasExplicitMessageTimestamp: Boolean,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        val contentHash = sha256("$notificationKey|$sender|$message")
        val exactHash = if (hasExplicitMessageTimestamp && messageTimestamp > 0L) {
            sha256("$notificationKey|$sender|$message|$messageTimestamp")
        } else {
            null
        }

        // 1. 동일한 메시지 타임스탬프를 가진 정확히 같은 메시지 재수신 차단
        if (exactHash != null) {
            val prevExactAt = recentExactHashes[exactHash]
            if (prevExactAt != null && nowMs - prevExactAt in 0L..exactDedupWindowMs) {
                return false
            }
        }

        // 2. 같은 채팅방 키에서 짧은 시간 내 동일한 발신자+내용 재수신 차단 (아바타/메타데이터 갱신 등)
        val prevState = stateByKey[notificationKey]
        if (prevState != null) {
            if (exactHash != null && prevState.exactHash == exactHash) {
                return false
            }
            if (prevState.contentHash == contentHash &&
                nowMs - prevState.recordedAtMs in 0L..contentDedupWindowMs
            ) {
                return false
            }
        }

        recordInternal(notificationKey, contentHash, exactHash, nowMs)
        return true
    }

    /**
     * 카카오톡 원본 알림이 이미 정상 팝업된 경우에도 지문을 기록해,
     * 직후 발생하는 무음 메타데이터 업데이트가 오탐 팝업을 띄우지 않도록 방지합니다.
     */
    @Synchronized
    fun recordAlreadyAlerted(
        notificationKey: String,
        sender: String,
        message: String,
        messageTimestamp: Long,
        hasExplicitMessageTimestamp: Boolean,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val contentHash = sha256("$notificationKey|$sender|$message")
        val exactHash = if (hasExplicitMessageTimestamp && messageTimestamp > 0L) {
            sha256("$notificationKey|$sender|$message|$messageTimestamp")
        } else {
            null
        }
        recordInternal(notificationKey, contentHash, exactHash, nowMs)
    }

    @Synchronized
    fun clearKey(notificationKey: String) {
        stateByKey.remove(notificationKey)
    }

    @Synchronized
    fun clearAll() {
        stateByKey.clear()
        recentExactHashes.clear()
    }

    private fun recordInternal(
        notificationKey: String,
        contentHash: String,
        exactHash: String?,
        nowMs: Long
    ) {
        stateByKey[notificationKey] = KeyState(contentHash, exactHash, nowMs)
        if (exactHash != null) {
            recentExactHashes[exactHash] = nowMs
        }
    }

    companion object {
        const val DEFAULT_CONTENT_DEDUP_WINDOW_MS = 2_500L
        const val DEFAULT_EXACT_DEDUP_WINDOW_MS = 30_000L
        const val DEFAULT_MAX_ENTRIES = 64

        private val NON_MESSAGE_CHANNEL_KEYWORDS = listOf(
            "call", "voice", "face", "voicetalk", "facetalk",
            "file", "download", "upload", "transfer", "media",
            "backup", "sync", "service", "system", "foreground",
            "login", "auth", "security", "update", "promo", "marketing", "ad",
            "통화", "보이스톡", "페이스톡", "다운로드", "업로드", "백업", "동기화", "시스템"
        )

        private val SILENT_CHANNEL_KEYWORDS = listOf(
            "silent", "mute", "quiet", "no_sound", "무음"
        )

        private val SYSTEM_TEXT_KEYWORDS = listOf(
            "PC버전에 로그인",
            "PC버전 로그인",
            "다른 기기에서 로그인",
            "대화를 백업",
            "대화 백업",
            "백업 중",
            "복원 중",
            "동기화 중",
            "파일 전송 중",
            "전송 완료",
            "다운로드 중",
            "다운로드 완료",
            "업로드 중",
            "업데이트",
            "보이스톡",
            "페이스톡",
            "통화 중",
            "부재중 통화",
            "사진을 저장",
            "동영상을 저장",
            "알림 실행 중",
            "백그라운드에서 실행"
        )

        fun isNonMessageChannel(channelId: String?, channelName: String?): Boolean {
            val idLower = channelId.orEmpty().lowercase()
            val nameLower = channelName.orEmpty().lowercase()
            return NON_MESSAGE_CHANNEL_KEYWORDS.any { keyword ->
                idLower.contains(keyword) || nameLower.contains(keyword)
            }
        }

        fun isSilentChannelIdentifier(channelId: String?, channelName: String?): Boolean {
            val idLower = channelId.orEmpty().lowercase()
            val nameLower = channelName.orEmpty().lowercase()
            return SILENT_CHANNEL_KEYWORDS.any { keyword ->
                idLower.contains(keyword) || nameLower.contains(keyword)
            }
        }

        fun isSystemNotificationContent(
            title: String,
            text: String,
            hasMessagingStyle: Boolean
        ): Boolean {
            if (hasMessagingStyle) return false
            val combined = "$title $text"
            return SYSTEM_TEXT_KEYWORDS.any { keyword ->
                combined.contains(keyword, ignoreCase = true)
            }
        }

        private fun sha256(input: String): String {
            val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            val sb = StringBuilder(bytes.size * 2)
            for (b in bytes) {
                sb.append(Character.forDigit((b.toInt() shr 4) and 0xF, 16))
                sb.append(Character.forDigit(b.toInt() and 0xF, 16))
            }
            return sb.toString()
        }
    }
}
