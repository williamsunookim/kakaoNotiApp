package com.kakaopopup.notifier.service

/**
 * 채팅방 허용 목록 / 자동 학습 / 차단 목록 매칭을 담당하는 순수 Kotlin 로직.
 * 메시지 원문은 다루지 않고 채팅방 이름과 대화 shortcutId만 처리합니다.
 */
object RoomFilterLogic {

    private const val PAIR_DELIMITER = "\u001F"

    fun normalizeName(name: String): String = name.trim()

    fun matchesName(a: String, b: String): Boolean {
        val normA = normalizeName(a)
        val normB = normalizeName(b)
        return normA.isNotEmpty() && normA.equals(normB, ignoreCase = true)
    }

    fun encodeShortcutPair(shortcutId: String, roomName: String): String {
        return "${shortcutId.trim()}$PAIR_DELIMITER${normalizeName(roomName)}"
    }

    fun decodeShortcutPair(entry: String): Pair<String, String>? {
        val idx = entry.indexOf(PAIR_DELIMITER)
        if (idx <= 0 || idx >= entry.length - 1) return null
        val shortcutId = entry.substring(0, idx).trim()
        val roomName = entry.substring(idx + 1).trim()
        if (shortcutId.isEmpty() || roomName.isEmpty()) return null
        return shortcutId to roomName
    }

    fun isAllowed(
        roomName: String,
        shortcutId: String?,
        allowedRooms: Set<String>,
        allowedShortcutPairs: Set<String>
    ): Boolean {
        val normalized = normalizeName(roomName)
        if (normalized.isEmpty()) return false

        if (allowedRooms.any { matchesName(it, normalized) }) {
            return true
        }

        val cleanShortcut = shortcutId?.trim().orEmpty()
        if (cleanShortcut.isNotEmpty()) {
            val matchedByShortcut = allowedShortcutPairs.any { entry ->
                val pair = decodeShortcutPair(entry)
                pair != null && pair.first == cleanShortcut
            }
            if (matchedByShortcut) return true
        }

        return false
    }

    fun isBlocked(roomName: String, blockedRooms: Set<String>): Boolean {
        val normalized = normalizeName(roomName)
        if (normalized.isEmpty()) return false
        return blockedRooms.any { matchesName(it, normalized) }
    }
}
