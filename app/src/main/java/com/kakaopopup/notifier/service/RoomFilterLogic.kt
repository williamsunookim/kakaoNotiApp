package com.kakaopopup.notifier.service

/**
 * 사용자가 직접 등록한 알림 허용 대상(사람 이름 또는 채팅방 이름) 매칭 로직.
 * 자동 추가 없이 수동 등록된 목록만 기준으로 판단합니다.
 */
object RoomFilterLogic {

    fun normalizeName(name: String): String = name.trim()

    fun matchesName(a: String, b: String): Boolean {
        val normA = normalizeName(a)
        val normB = normalizeName(b)
        return normA.isNotEmpty() && normA.equals(normB, ignoreCase = true)
    }

    /**
     * 보낸 사람 이름(sender) 또는 채팅방 이름(roomName)이
     * 사용자가 등록한 허용 목록에 포함되면 true를 반환합니다.
     */
    fun isAllowed(
        roomName: String,
        sender: String,
        allowedNames: Set<String>
    ): Boolean {
        if (allowedNames.isEmpty()) return false
        val normRoom = normalizeName(roomName)
        val normSender = normalizeName(sender)
        return allowedNames.any { allowed ->
            (normSender.isNotEmpty() && matchesName(allowed, normSender)) ||
                (normRoom.isNotEmpty() && matchesName(allowed, normRoom))
        }
    }
}
