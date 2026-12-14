package com.kakaopopup.notifier.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomFilterLogicTest {

    @Test
    fun `empty allowlist blocks everyone`() {
        assertFalse(RoomFilterLogic.isAllowed("홍길동", "홍길동", emptySet()))
        assertFalse(RoomFilterLogic.isAllowed("가족방", "엄마", emptySet()))
    }

    @Test
    fun `matches allowed person name ignoring whitespace and case`() {
        val allowed = setOf("엄마", "Team Leader")

        assertTrue(RoomFilterLogic.isAllowed("엄마", "엄마", allowed))
        assertTrue(RoomFilterLogic.isAllowed("  엄마  ", "  엄마  ", allowed))
        assertTrue(RoomFilterLogic.isAllowed("프로젝트방", "team leader", allowed))
        assertFalse(RoomFilterLogic.isAllowed("알림끈 단톡방", "김철수", allowed))
    }

    @Test
    fun `matches allowed group chat room name for any sender`() {
        val allowed = setOf("가족방")

        assertTrue(RoomFilterLogic.isAllowed("가족방", "아빠", allowed))
        assertTrue(RoomFilterLogic.isAllowed("가족방", "동생", allowed))
        assertFalse(RoomFilterLogic.isAllowed("회사 전체방", "아빠", allowed))
    }
}
