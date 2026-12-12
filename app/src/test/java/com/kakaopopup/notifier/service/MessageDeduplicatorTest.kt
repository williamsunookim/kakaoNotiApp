package com.kakaopopup.notifier.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageDeduplicatorTest {

    @Test
    fun `blocks rapid duplicate notification update for same message`() {
        val deduplicator = MessageDeduplicator()
        val key = "0|com.kakao.talk|123|null|10001"

        assertTrue(
            deduplicator.shouldNotifyAndRecord(
                notificationKey = key,
                sender = "홍길동",
                message = "점심 뭐 먹을까?",
                messageTimestamp = 1_000L,
                hasExplicitMessageTimestamp = true,
                nowMs = 1_000L
            )
        )

        // 300ms 후 프로필 이미지 로딩 등으로 동일 알림 재발행
        assertFalse(
            deduplicator.shouldNotifyAndRecord(
                notificationKey = key,
                sender = "홍길동",
                message = "점심 뭐 먹을까?",
                messageTimestamp = 1_000L,
                hasExplicitMessageTimestamp = true,
                nowMs = 1_300L
            )
        )
    }

    @Test
    fun `allows identical short text when sent again later as new message`() {
        val deduplicator = MessageDeduplicator()
        val key = "0|com.kakao.talk|123|null|10001"

        assertTrue(
            deduplicator.shouldNotifyAndRecord(
                notificationKey = key,
                sender = "홍길동",
                message = "ㅋㅋ",
                messageTimestamp = 1_000L,
                hasExplicitMessageTimestamp = true,
                nowMs = 1_000L
            )
        )

        // 3초 후 실제로 같은 문구("ㅋㅋ")를 새 메시지로 다시 보낸 경우
        assertTrue(
            deduplicator.shouldNotifyAndRecord(
                notificationKey = key,
                sender = "홍길동",
                message = "ㅋㅋ",
                messageTimestamp = 4_000L,
                hasExplicitMessageTimestamp = true,
                nowMs = 4_000L
            )
        )
    }

    @Test
    fun `blocks silent follow-up update after native kakao alert`() {
        val deduplicator = MessageDeduplicator()
        val key = "0|com.kakao.talk|456|null|10001"

        deduplicator.recordAlreadyAlerted(
            notificationKey = key,
            sender = "김철수",
            message = "회의 시작했어",
            messageTimestamp = 2_000L,
            hasExplicitMessageTimestamp = true,
            nowMs = 2_000L
        )

        assertFalse(
            deduplicator.shouldNotifyAndRecord(
                notificationKey = key,
                sender = "김철수",
                message = "회의 시작했어",
                messageTimestamp = 2_000L,
                hasExplicitMessageTimestamp = true,
                nowMs = 2_250L
            )
        )
    }

    @Test
    fun `filters system notifications and non-message channels`() {
        assertTrue(MessageDeduplicator.isNonMessageChannel("voicetalk_channel", "보이스톡"))
        assertTrue(MessageDeduplicator.isNonMessageChannel("file_download", "다운로드"))
        assertFalse(MessageDeduplicator.isNonMessageChannel("new_message_v2", "새 메시지"))

        assertTrue(MessageDeduplicator.isSilentChannelIdentifier("silent_new_message", "무음 알림"))
        assertFalse(MessageDeduplicator.isSilentChannelIdentifier("new_message", "메시지 알림"))

        assertTrue(
            MessageDeduplicator.isSystemNotificationContent(
                title = "카카오톡",
                text = "PC버전에 로그인 되었습니다.",
                hasMessagingStyle = false
            )
        )
        assertFalse(
            MessageDeduplicator.isSystemNotificationContent(
                title = "홍길동",
                text = "PC버전에 로그인 했어?",
                hasMessagingStyle = true
            )
        )
    }
}
