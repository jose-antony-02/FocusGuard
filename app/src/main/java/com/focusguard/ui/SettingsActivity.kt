package com.focusguard.ui

import android.os.Bundle
import android.view.MenuItem
import android.widget.Button
import android.widget.CompoundButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import com.focusguard.AppMonitorService
import com.focusguard.R
import com.focusguard.focus.DeviceSignals
import com.focusguard.focus.FocusController
import com.focusguard.focus.FocusState
import com.focusguard.service.FocusGuardAccessibilityService

class SettingsActivity : AppCompatActivity() {

    private val lockSetup = LockSetup(this)
    private val controls = ScheduleControls(this, lockSetup) {
        FocusController.refresh(this)
        render()
    }

    private val protectionChanged = CompoundButton.OnCheckedChangeListener { _, checked ->
        if (!FocusState.get(this).setProtection(checked)) {
            Toast.makeText(this, "Protection cannot be turned off during a lock", Toast.LENGTH_LONG).show()
        }
        render()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentWithToolbar(R.layout.activity_settings)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = "Settings"

        findViewById<TextView>(R.id.tvProtectionHelp).text = LockSetup.PROTECTION_EXPLANATION
        onClick(R.id.btnResetTime) { controls.pickResetTime() }
        onClick(R.id.btnSettingsNightToggle) { controls.toggleNightLock() }
        onClick(R.id.btnSettingsNightTimes) { controls.pickNightTimes() }
        onClick(R.id.btnPermAccessibility) { Permissions.openAccessibility(this) }
        onClick(R.id.btnPermAdmin) { Permissions.requestAdmin(this) }
        onClick(R.id.btnPermNotifications) { Permissions.openNotificationSettings(this) }
        onClick(R.id.btnPermUsage) { Permissions.openUsageAccess(this) }
    }

    private val accessibilityWatch = AccessibilityWatch(this) { render() }

    override fun onStart() {
        super.onStart()
        accessibilityWatch.start()
    }

    override fun onStop() {
        accessibilityWatch.stop()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun onClick(id: Int, action: () -> Unit) =
        findViewById<Button>(id).setOnClickListener { action() }

    private fun render() {
        val state = FocusState.get(this)
        findViewById<TextView>(R.id.tvResetTime).text =
            "Focus Mode ends at ${controls.minuteText(state.resetHour * 60 + state.resetMinute)}"
        findViewById<Button>(R.id.btnResetTime).isEnabled = state.focusEndsAt() == null

        findViewById<TextView>(R.id.tvSettingsNight).text = "Night Lock: ${controls.nightStatus()}"
        val nightFixed = state.nightEndsAt() != null
        findViewById<Button>(R.id.btnSettingsNightToggle).apply {
            setText(if (state.nightEnabled) R.string.night_turn_off else R.string.night_turn_on)
            isEnabled = !nightFixed
        }
        findViewById<Button>(R.id.btnSettingsNightTimes).isEnabled = !nightFixed

        findViewById<SwitchCompat>(R.id.switchProtection).apply {
            setOnCheckedChangeListener(null)
            isChecked = state.protectionEnabled
            isEnabled = !(state.protectionEnabled && state.isAnyLockActive())
            setOnCheckedChangeListener(protectionChanged)
        }

        permission(R.id.tvPermAccessibility, "Accessibility service (required)",
            FocusGuardAccessibilityService.isEnabled(this))
        permission(R.id.tvPermAdmin, "Device admin (required)", DeviceSignals.isAdmin(this))
        permission(R.id.tvPermNotifications, "Notifications (reminders)",
            LockSetup.notificationsGranted(this))
        permission(R.id.tvPermUsage, "Usage access (optional backup)",
            AppMonitorService.hasUsageAccess(this))
    }

    private fun permission(view: Int, name: String, granted: Boolean) {
        findViewById<TextView>(view).text = "$name: ${if (granted) "allowed" else "not allowed"}"
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            finish()
            return true
        }
        return super.onOptionsItemSelected(item)
    }
}
