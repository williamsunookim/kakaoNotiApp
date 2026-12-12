package com.kakaopopup.notifier.service

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object ServiceState {

    private const val MAX_RECENT_ROOMS = 15

    private val _isListenerConnected = MutableStateFlow(false)
    val isListenerConnected: StateFlow<Boolean> = _isListenerConnected.asStateFlow()

    /**
     * 서비스 실행 중 메모리에서만 유지되는 최근 감지 채팅방 이름 목록 (메시지 내용 미포함).
     */
    private val _recentRoomNames = MutableStateFlow<List<String>>(emptyList())
    val recentRoomNames: StateFlow<List<String>> = _recentRoomNames.asStateFlow()

    /**
     * 허용 채팅방 목록이 변경(자동 학습 포함)될 때 UI 갱신 신호.
     */
    private val _roomsVersion = MutableStateFlow(0L)
    val roomsVersion: StateFlow<Long> = _roomsVersion.asStateFlow()

    fun setListenerConnected(connected: Boolean) {
        _isListenerConnected.value = connected
    }

    @Synchronized
    fun recordRecentRoom(roomName: String) {
        val normalized = RoomFilterLogic.normalizeName(roomName)
        if (normalized.isEmpty()) return

        val updated = _recentRoomNames.value
            .filterNot { RoomFilterLogic.matchesName(it, normalized) }
            .toMutableList()
        updated.add(0, normalized)
        if (updated.size > MAX_RECENT_ROOMS) {
            _recentRoomNames.value = updated.take(MAX_RECENT_ROOMS)
        } else {
            _recentRoomNames.value = updated
        }
    }

    @Synchronized
    fun clearRecentRooms() {
        _recentRoomNames.value = emptyList()
    }

    fun notifyRoomsChanged() {
        _roomsVersion.value = _roomsVersion.value + 1L
    }

    fun isNotificationListenerGranted(context: Context): Boolean {
        val enabledPackages = NotificationManagerCompat.getEnabledListenerPackages(context)
        return enabledPackages.contains(context.packageName)
    }

    fun isPostNotificationGranted(context: Context): Boolean {
        val runtimeGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        return runtimeGranted && NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            ?: return false
        return powerManager.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun requestRebindIfGranted(context: Context) {
        if (!isNotificationListenerGranted(context)) return
        val componentName = ComponentName(
            context.applicationContext,
            KakaoNotificationListenerService::class.java
        )
        runCatching {
            NotificationListenerService.requestRebind(componentName)
        }
    }
}
