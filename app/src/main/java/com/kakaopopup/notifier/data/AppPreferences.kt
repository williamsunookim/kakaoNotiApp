package com.kakaopopup.notifier.data

import android.content.Context
import android.content.SharedPreferences
import com.kakaopopup.notifier.service.RoomFilterLogic

/**
 * 앱 동작 설정 및 사용자가 직접 등록한 알림 허용 대상만 로컬에 저장합니다.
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

    fun getAllowedNames(): List<String> {
        val raw = prefs.getStringSet(KEY_ALLOWED_ROOMS, emptySet()).orEmpty()
        return raw.map { it.trim() }
            .filter { it.isNotEmpty() }
            .sortedBy { it.lowercase() }
    }

    private fun getAllowedNamesSet(): MutableSet<String> {
        return prefs.getStringSet(KEY_ALLOWED_ROOMS, emptySet()).orEmpty().toMutableSet()
    }

    @Synchronized
    fun isAllowed(roomName: String, sender: String): Boolean {
        return RoomFilterLogic.isAllowed(
            roomName = roomName,
            sender = sender,
            allowedNames = getAllowedNamesSet()
        )
    }

    @Synchronized
    fun addAllowedName(name: String): Boolean {
        val normalized = RoomFilterLogic.normalizeName(name)
        if (normalized.isEmpty()) return false

        val allowed = getAllowedNamesSet()
        val alreadyPresent = allowed.any { RoomFilterLogic.matchesName(it, normalized) }
        if (alreadyPresent) return false

        allowed.add(normalized)
        prefs.edit().putStringSet(KEY_ALLOWED_ROOMS, allowed).apply()
        return true
    }

    @Synchronized
    fun removeAllowedName(name: String) {
        val normalized = RoomFilterLogic.normalizeName(name)
        if (normalized.isEmpty()) return

        val allowed = getAllowedNamesSet()
        allowed.removeAll { RoomFilterLogic.matchesName(it, normalized) }
        prefs.edit().putStringSet(KEY_ALLOWED_ROOMS, allowed).apply()
    }

    companion object {
        private const val PREFS_NAME = "kakao_popup_settings"
        private const val KEY_SERVICE_ENABLED = "service_enabled"
        private const val KEY_SOUND_ENABLED = "sound_enabled"
        private const val KEY_VIBRATION_ENABLED = "vibration_enabled"
        private const val KEY_ALLOWED_ROOMS = "allowed_rooms"
    }
}
