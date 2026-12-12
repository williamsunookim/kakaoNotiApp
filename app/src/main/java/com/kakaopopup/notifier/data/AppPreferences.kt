package com.kakaopopup.notifier.data

import android.content.Context
import android.content.SharedPreferences
import com.kakaopopup.notifier.service.RoomFilterLogic

/**
 * 앱 동작 설정 및 팝업 허용 채팅방 목록만 로컬에 저장합니다.
 * 메시지 내용 등 대화 원문은 절대 저장하지 않습니다.
 */
class AppPreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var isServiceEnabled: Boolean
        get() = prefs.getBoolean(KEY_SERVICE_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_SERVICE_ENABLED, value).apply()

    var isSoundEnabled: Boolean
        get() = prefs.getBoolean(KEY_SOUND_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_SOUND_ENABLED, value).apply()

    var isVibrationEnabled: Boolean
        get() = prefs.getBoolean(KEY_VIBRATION_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_VIBRATION_ENABLED, value).apply()

    var isAutoLearnEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_LEARN_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_LEARN_ENABLED, value).apply()

    fun getAllowedRooms(): List<String> {
        val raw = prefs.getStringSet(KEY_ALLOWED_ROOMS, emptySet()).orEmpty()
        return raw.map { it.trim() }
            .filter { it.isNotEmpty() }
            .sortedBy { it.lowercase() }
    }

    private fun getAllowedRoomsSet(): MutableSet<String> {
        return prefs.getStringSet(KEY_ALLOWED_ROOMS, emptySet()).orEmpty().toMutableSet()
    }

    private fun getBlockedRoomsSet(): MutableSet<String> {
        return prefs.getStringSet(KEY_BLOCKED_ROOMS, emptySet()).orEmpty().toMutableSet()
    }

    private fun getShortcutPairsSet(): MutableSet<String> {
        return prefs.getStringSet(KEY_ALLOWED_SHORTCUT_PAIRS, emptySet()).orEmpty().toMutableSet()
    }

    @Synchronized
    fun isRoomAllowed(roomName: String, shortcutId: String? = null): Boolean {
        return RoomFilterLogic.isAllowed(
            roomName = roomName,
            shortcutId = shortcutId,
            allowedRooms = getAllowedRoomsSet(),
            allowedShortcutPairs = getShortcutPairsSet()
        )
    }

    @Synchronized
    fun allowRoom(roomName: String, shortcutId: String? = null): Boolean {
        val normalized = RoomFilterLogic.normalizeName(roomName)
        if (normalized.isEmpty()) return false

        val allowed = getAllowedRoomsSet()
        val blocked = getBlockedRoomsSet()
        val shortcuts = getShortcutPairsSet()

        val alreadyPresent = allowed.any { RoomFilterLogic.matchesName(it, normalized) }
        if (!alreadyPresent) {
            allowed.add(normalized)
        }
        blocked.removeAll { RoomFilterLogic.matchesName(it, normalized) }

        val cleanShortcut = shortcutId?.trim().orEmpty()
        if (cleanShortcut.isNotEmpty()) {
            shortcuts.removeAll { entry ->
                val pair = RoomFilterLogic.decodeShortcutPair(entry)
                pair != null && pair.first == cleanShortcut
            }
            shortcuts.add(RoomFilterLogic.encodeShortcutPair(cleanShortcut, normalized))
        }

        prefs.edit()
            .putStringSet(KEY_ALLOWED_ROOMS, allowed)
            .putStringSet(KEY_BLOCKED_ROOMS, blocked)
            .putStringSet(KEY_ALLOWED_SHORTCUT_PAIRS, shortcuts)
            .apply()

        return !alreadyPresent
    }

    @Synchronized
    fun removeAllowedRoom(roomName: String) {
        val normalized = RoomFilterLogic.normalizeName(roomName)
        if (normalized.isEmpty()) return

        val allowed = getAllowedRoomsSet()
        val blocked = getBlockedRoomsSet()
        val shortcuts = getShortcutPairsSet()

        allowed.removeAll { RoomFilterLogic.matchesName(it, normalized) }
        shortcuts.removeAll { entry ->
            val pair = RoomFilterLogic.decodeShortcutPair(entry)
            pair != null && RoomFilterLogic.matchesName(pair.second, normalized)
        }
        if (blocked.none { RoomFilterLogic.matchesName(it, normalized) }) {
            blocked.add(normalized)
        }

        prefs.edit()
            .putStringSet(KEY_ALLOWED_ROOMS, allowed)
            .putStringSet(KEY_BLOCKED_ROOMS, blocked)
            .putStringSet(KEY_ALLOWED_SHORTCUT_PAIRS, shortcuts)
            .apply()
    }

    /**
     * 모바일에서 카카오톡 기본 알림(소리/진동/팝업)이 정상 울린 채팅방은
     * 사용자가 알림을 켜 둔 방으로 판단해 자동으로 허용 목록에 학습합니다.
     * 단, 사용자가 앱에서 직접 제거(차단)한 방은 다시 추가하지 않습니다.
     */
    @Synchronized
    fun recordNativeAlertingRoom(roomName: String, shortcutId: String? = null): Boolean {
        if (!isAutoLearnEnabled) return false
        val normalized = RoomFilterLogic.normalizeName(roomName)
        if (normalized.isEmpty()) return false

        val blocked = getBlockedRoomsSet()
        if (RoomFilterLogic.isBlocked(normalized, blocked)) {
            return false
        }

        return allowRoom(normalized, shortcutId)
    }

    companion object {
        private const val PREFS_NAME = "kakao_popup_settings"
        private const val KEY_SERVICE_ENABLED = "service_enabled"
        private const val KEY_SOUND_ENABLED = "sound_enabled"
        private const val KEY_VIBRATION_ENABLED = "vibration_enabled"
        private const val KEY_AUTO_LEARN_ENABLED = "auto_learn_enabled"
        private const val KEY_ALLOWED_ROOMS = "allowed_rooms"
        private const val KEY_BLOCKED_ROOMS = "blocked_rooms"
        private const val KEY_ALLOWED_SHORTCUT_PAIRS = "allowed_shortcut_pairs"
    }
}
