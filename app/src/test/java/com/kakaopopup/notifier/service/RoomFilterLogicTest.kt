package com.kakaopopup.notifier.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomFilterLogicTest {

    @Test
    fun `matches allowed room names ignoring whitespace and case`() {
        val allowed = setOf("엄마", "Team Alpha")

        assertTrue(RoomFilterLogic.isAllowed("엄마", null, allowed, emptySet()))
        assertTrue(RoomFilterLogic.isAllowed("  엄마  ", null, allowed, emptySet()))
        assertTrue(RoomFilterLogic.isAllowed("team alpha", null, allowed, emptySet()))
        assertFalse(RoomFilterLogic.isAllowed("알림끈 단톡방", null, allowed, emptySet()))
    }

    @Test
    fun `matches by learned shortcutId even if display name changed`() {
        val encoded = RoomFilterLogic.encodeShortcutPair("chat_9988", "기존방이름")
        val decoded = RoomFilterLogic.decodeShortcutPair(encoded)

        assertEquals("chat_9988" to "기존방이름", decoded)
        assertTrue(
            RoomFilterLogic.isAllowed(
                roomName = "변경된방이름",
                shortcutId = "chat_9988",
                allowedRooms = emptySet(),
                allowedShortcutPairs = setOf(encoded)
            )
        )
        assertFalse(
            RoomFilterLogic.isAllowed(
                roomName = "다른방",
                shortcutId = "chat_1111",
                allowedRooms = emptySet(),
                allowedShortcutPairs = setOf(encoded)
            )
        )
    }

    @Test
    fun `blocked room prevents auto-relearn`() {
        val blocked = setOf("시끄러운 단톡방")

        assertTrue(RoomFilterLogic.isBlocked("시끄러운 단톡방", blocked))
        assertTrue(RoomFilterLogic.isBlocked(" 시끄러운 단톡방 ", blocked))
        assertFalse(RoomFilterLogic.isBlocked("가족방", blocked))
    }

    @Test
    fun `allowing 1-on-1 person does not allow unrelated muted group chat`() {
        val allowed = setOf("홍길동")

        // 1:1 채팅방: roomName = "홍길동" -> 허용
        assertTrue(RoomFilterLogic.isAllowed("홍길동", "dm_1", allowed, emptySet()))
        // 알림 끈 단체방: roomName = "회사 전체방" (발신자가 홍길동이어도 방 이름으로 판별) -> 차단
        assertFalse(RoomFilterLogic.isAllowed("회사 전체방", "group_9", allowed, emptySet()))
    }
}
