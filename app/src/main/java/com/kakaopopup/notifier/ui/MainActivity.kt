package com.kakaopopup.notifier.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.chip.Chip
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.kakaopopup.notifier.R
import com.kakaopopup.notifier.data.AppPreferences
import com.kakaopopup.notifier.databinding.ActivityMainBinding
import com.kakaopopup.notifier.service.NotificationChannelHelper
import com.kakaopopup.notifier.service.RoomFilterLogic
import com.kakaopopup.notifier.service.ServiceState
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var preferences: AppPreferences

    private val requestPostNotificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        refreshUi()
        if (!granted &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)
        ) {
            openAppNotificationSettings()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        preferences = AppPreferences(this)
        NotificationChannelHelper.ensureChannels(this)

        applySystemBarInsets()
        bindControls()
        observeServiceState()
    }

    override fun onResume() {
        super.onResume()
        if (preferences.isServiceEnabled &&
            ServiceState.isNotificationListenerGranted(this) &&
            !ServiceState.isListenerConnected.value
        ) {
            ServiceState.requestRebindIfGranted(this)
        }
        refreshUi()
    }

    private fun applySystemBarInsets() {
        val baseTop = binding.contentContainer.paddingTop
        val baseBottom = binding.contentContainer.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.rootScroll) { _, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.contentContainer.updatePadding(
                top = baseTop + systemBars.top,
                bottom = baseBottom + systemBars.bottom
            )
            insets
        }
    }

    private fun bindControls() {
        binding.switchEnable.isChecked = preferences.isServiceEnabled
        binding.switchSound.isChecked = preferences.isSoundEnabled
        binding.switchVibration.isChecked = preferences.isVibrationEnabled
        binding.switchAutoLearn.isChecked = preferences.isAutoLearnEnabled

        binding.switchEnable.setOnCheckedChangeListener { _, isChecked ->
            preferences.isServiceEnabled = isChecked
            if (isChecked) {
                ServiceState.requestRebindIfGranted(this)
            }
            refreshUi()
        }

        binding.switchSound.setOnCheckedChangeListener { _, isChecked ->
            preferences.isSoundEnabled = isChecked
        }

        binding.switchVibration.setOnCheckedChangeListener { _, isChecked ->
            preferences.isVibrationEnabled = isChecked
        }

        binding.switchAutoLearn.setOnCheckedChangeListener { _, isChecked ->
            preferences.isAutoLearnEnabled = isChecked
        }

        binding.btnAddRoom.setOnClickListener {
            showAddRoomDialog()
        }

        binding.rowListenerPermission.setOnClickListener {
            openNotificationListenerSettings()
        }

        binding.rowPostPermission.setOnClickListener {
            handlePostNotificationPermissionClick()
        }

        binding.rowBatteryOptimization.setOnClickListener {
            requestBatteryOptimizationExemption()
        }

        binding.btnTestNotification.setOnClickListener {
            if (!ServiceState.isPostNotificationGranted(this)) {
                Toast.makeText(this, R.string.toast_need_post_permission, Toast.LENGTH_SHORT).show()
                handlePostNotificationPermissionClick()
                return@setOnClickListener
            }

            val sent = NotificationChannelHelper.showTestNotification(
                context = this,
                soundEnabled = preferences.isSoundEnabled,
                vibrationEnabled = preferences.isVibrationEnabled
            )
            if (sent) {
                Toast.makeText(this, R.string.toast_test_sent, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun observeServiceState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    ServiceState.isListenerConnected.collect {
                        refreshUi()
                    }
                }
                launch {
                    ServiceState.recentRoomNames.collect {
                        refreshRoomLists()
                    }
                }
                launch {
                    ServiceState.roomsVersion.collect {
                        refreshRoomLists()
                    }
                }
            }
        }
    }

    private fun refreshUi() {
        val enabled = preferences.isServiceEnabled
        val listenerGranted = ServiceState.isNotificationListenerGranted(this)
        val postGranted = ServiceState.isPostNotificationGranted(this)
        val batteryIgnored = ServiceState.isIgnoringBatteryOptimizations(this)
        val listenerConnected = ServiceState.isListenerConnected.value

        // Permission badges
        updateBadge(
            view = binding.tvListenerBadge,
            granted = listenerGranted,
            isOptional = false
        )
        updateBadge(
            view = binding.tvPostBadge,
            granted = postGranted,
            isOptional = false
        )
        updateBadge(
            view = binding.tvBatteryBadge,
            granted = batteryIgnored,
            isOptional = true
        )

        binding.tvRestrictedHint.visibility = if (listenerGranted) View.GONE else View.VISIBLE

        // Overall service status card
        val (dotColorRes, titleRes, descRes) = when {
            !enabled -> Triple(
                R.color.status_inactive,
                R.string.status_paused_title,
                R.string.status_paused_desc
            )
            !listenerGranted || !postGranted -> Triple(
                R.color.status_error,
                R.string.status_permission_title,
                R.string.status_permission_desc
            )
            listenerConnected -> Triple(
                R.color.status_active,
                R.string.status_active_title,
                R.string.status_active_desc
            )
            else -> Triple(
                R.color.status_warning,
                R.string.status_connecting_title,
                R.string.status_connecting_desc
            )
        }

        binding.viewStatusDot.backgroundTintList =
            ColorStateList.valueOf(ContextCompat.getColor(this, dotColorRes))
        binding.tvStatusTitle.setText(titleRes)
        binding.tvStatusDesc.setText(descRes)

        refreshRoomLists()
    }

    private fun refreshRoomLists() {
        val allowedRooms = preferences.getAllowedRooms()
        binding.tvAllowedRoomsHeader.text = getString(R.string.label_allowed_rooms, allowedRooms.size)

        binding.chipGroupAllowed.removeAllViews()
        if (allowedRooms.isEmpty()) {
            binding.tvAllowedRoomsEmpty.visibility = View.VISIBLE
            binding.chipGroupAllowed.visibility = View.GONE
        } else {
            binding.tvAllowedRoomsEmpty.visibility = View.GONE
            binding.chipGroupAllowed.visibility = View.VISIBLE
            allowedRooms.forEach { roomName ->
                val chip = Chip(this).apply {
                    text = roomName
                    isCloseIconVisible = true
                    isCheckable = false
                    setOnCloseIconClickListener {
                        preferences.removeAllowedRoom(roomName)
                        ServiceState.notifyRoomsChanged()
                        Toast.makeText(this@MainActivity, R.string.toast_room_removed, Toast.LENGTH_SHORT).show()
                    }
                }
                binding.chipGroupAllowed.addView(chip)
            }
        }

        val unallowedRecent = ServiceState.recentRoomNames.value.filter { recent ->
            allowedRooms.none { allowed -> RoomFilterLogic.matchesName(allowed, recent) }
        }

        binding.chipGroupRecent.removeAllViews()
        if (unallowedRecent.isEmpty()) {
            binding.layoutRecentRooms.visibility = View.GONE
        } else {
            binding.layoutRecentRooms.visibility = View.VISIBLE
            unallowedRecent.forEach { roomName ->
                val chip = Chip(this).apply {
                    text = "+ $roomName"
                    isCheckable = false
                    setOnClickListener {
                        preferences.allowRoom(roomName)
                        ServiceState.notifyRoomsChanged()
                        Toast.makeText(this@MainActivity, R.string.toast_room_added, Toast.LENGTH_SHORT).show()
                    }
                }
                binding.chipGroupRecent.addView(chip)
            }
        }
    }

    private fun showAddRoomDialog() {
        val marginPx = (20 * resources.displayMetrics.density).toInt()
        val editText = EditText(this).apply {
            hint = getString(R.string.dialog_add_room_hint)
            inputType = InputType.TYPE_CLASS_TEXT
            isSingleLine = true
        }
        val container = FrameLayout(this).apply {
            setPadding(marginPx, marginPx / 2, marginPx, 0)
            addView(editText)
        }

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dialog_add_room_title)
            .setMessage(R.string.dialog_add_room_message)
            .setView(container)
            .setPositiveButton(R.string.dialog_add) { _, _ ->
                val name = editText.text?.toString()?.trim().orEmpty()
                if (name.isNotEmpty()) {
                    preferences.allowRoom(name)
                    ServiceState.notifyRoomsChanged()
                    Toast.makeText(this, R.string.toast_room_added, Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(R.string.dialog_cancel, null)
            .show()
    }

    private fun updateBadge(
        view: android.widget.TextView,
        granted: Boolean,
        isOptional: Boolean
    ) {
        when {
            granted -> {
                view.setText(R.string.badge_granted)
                view.setTextColor(ContextCompat.getColor(this, R.color.status_active))
            }
            isOptional -> {
                view.setText(R.string.badge_recommended)
                view.setTextColor(ContextCompat.getColor(this, R.color.status_warning))
            }
            else -> {
                view.setText(R.string.badge_required)
                view.setTextColor(ContextCompat.getColor(this, R.color.status_error))
            }
        }
    }

    private fun openNotificationListenerSettings() {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        runCatching { startActivity(intent) }
    }

    private fun handlePostNotificationPermissionClick() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !ServiceState.isPostNotificationGranted(this)
        ) {
            requestPostNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            openAppNotificationSettings()
        }
    }

    private fun openAppNotificationSettings() {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        }
        runCatching { startActivity(intent) }.onFailure { openAppDetailsSettings() }
    }

    @SuppressLint("BatteryLife")
    private fun requestBatteryOptimizationExemption() {
        if (ServiceState.isIgnoringBatteryOptimizations(this)) {
            openAppDetailsSettings()
            return
        }
        val directIntent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:$packageName")
        }
        runCatching { startActivity(directIntent) }.onFailure {
            val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            runCatching { startActivity(fallback) }.onFailure { openAppDetailsSettings() }
        }
    }

    private fun openAppDetailsSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:$packageName")
        }
        runCatching { startActivity(intent) }
    }
}
