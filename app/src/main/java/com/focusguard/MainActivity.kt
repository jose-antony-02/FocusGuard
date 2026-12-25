package com.focusguard

import android.app.TimePickerDialog
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.Menu
import android.view.MenuItem
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import com.focusguard.data.AppDatabase
import com.focusguard.service.FocusGuardAccessibilityService
import com.focusguard.ui.AppSelectionActivity
import com.focusguard.ui.SessionActivity
import com.focusguard.ui.setContentWithToolbar
import com.focusguard.ui.StatsActivity
import java.util.Calendar
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private val TAG = "MainActivity"

    private lateinit var devicePolicyManager: DevicePolicyManager
    private lateinit var adminComponent: ComponentName
    private lateinit var prefs: SharedPreferences
    private lateinit var database: AppDatabase

    private lateinit var tvCurrentTime: TextView
    private lateinit var tvStatus: TextView
    private lateinit var tvTodayStats: TextView
    private lateinit var btnSetTime: Button
    private lateinit var btnEnableAdmin: Button
    private lateinit var btnEnableAccessibility: Button
    private lateinit var btnStartBlocking: Button
    private lateinit var cardQuickSession: CardView
    private lateinit var cardManageApps: CardView
    private lateinit var cardViewStats: CardView

    companion object {
        const val PREFS_NAME = "FocusGuardPrefs"
        const val KEY_RESET_HOUR = "reset_hour"
        const val KEY_RESET_MINUTE = "reset_minute"
        const val KEY_RESTRICTION_ACTIVE = "restriction_active"
        const val KEY_RESTRICTION_START_DAY = "restriction_start_day"
        const val KEY_EMERGENCY_OVERRIDE = "emergency_override"
        const val KEY_EMERGENCY_UNTIL = "emergency_until"
        const val REQUEST_ADMIN = 1
        const val REQUEST_USAGE_STATS = 2
        const val REQUEST_ACCESSIBILITY = 3
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentWithToolbar(R.layout.activity_main)
        title = ""

        Log.d(TAG, "onCreate: Initializing FocusGuard")

        devicePolicyManager = getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        adminComponent = ComponentName(this, AdminReceiver::class.java)
        prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        database = AppDatabase.getInstance(this)

        Log.d(TAG, "Usage stats permission: ${hasUsageStatsPermission()}")
        Log.d(TAG, "Admin active: ${isAdminActive()}")

        checkUsageStatsPermission()
        initViews()
        updateUI()
    }

    private fun checkUsageStatsPermission() {
        if (!hasUsageStatsPermission()) {
            startActivityForResult(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS), REQUEST_USAGE_STATS)
        }
    }

    private fun hasUsageStatsPermission(): Boolean {
        val appOps = getSystemService(Context.APP_OPS_SERVICE) as android.app.AppOpsManager
        val mode = appOps.checkOpNoThrow(
            android.app.AppOpsManager.OPSTR_GET_USAGE_STATS,
            android.os.Process.myUid(),
            packageName
        )
        return mode == android.app.AppOpsManager.MODE_ALLOWED
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        return FocusGuardAccessibilityService.isEnabled(this)
    }

    private fun openAccessibilitySettings() {
        AlertDialog.Builder(this)
            .setTitle("Enable Accessibility Service")
            .setMessage("FocusGuard needs Accessibility Service to detect and block apps on Android 15+.\n\n" +
                "1. Tap 'Open Settings' below\n" +
                "2. Find 'FocusGuard' in the list\n" +
                "3. Tap it and enable the service\n" +
                "4. Return to FocusGuard")
            .setPositiveButton("Open Settings") { _, _ ->
                startActivityForResult(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS), REQUEST_ACCESSIBILITY)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun initViews() {
        tvCurrentTime = findViewById(R.id.tvCurrentTime)
        tvStatus = findViewById(R.id.tvStatus)
        tvTodayStats = findViewById(R.id.tvTodayStats)
        btnSetTime = findViewById(R.id.btnSetTime)
        btnEnableAdmin = findViewById(R.id.btnEnableAdmin)
        btnEnableAccessibility = findViewById(R.id.btnEnableAccessibility)
        btnStartBlocking = findViewById(R.id.btnStartBlocking)
        cardQuickSession = findViewById(R.id.cardQuickSession)
        cardManageApps = findViewById(R.id.cardManageApps)
        cardViewStats = findViewById(R.id.cardViewStats)

        btnSetTime.setOnClickListener { showTimePicker() }
        btnEnableAdmin.setOnClickListener { requestAdminPermission() }
        btnEnableAccessibility.setOnClickListener { openAccessibilitySettings() }
        btnStartBlocking.setOnClickListener { toggleBlocking() }

        cardQuickSession.setOnClickListener {
            startActivity(Intent(this, SessionActivity::class.java))
        }

        cardManageApps.setOnClickListener {
            startActivity(Intent(this, AppSelectionActivity::class.java))
        }

        cardViewStats.setOnClickListener {
            startActivity(Intent(this, StatsActivity::class.java))
        }
    }

    private fun updateUI() {
        val hour = prefs.getInt(KEY_RESET_HOUR, 22)
        val minute = prefs.getInt(KEY_RESET_MINUTE, 0)
        val isActive = prefs.getBoolean(KEY_RESTRICTION_ACTIVE, false)
        val todayStats = database.getDailyStats()

        tvCurrentTime.text = String.format(Locale.getDefault(),
            "Reset time: %02d:%02d", hour, minute)

        tvTodayStats.text = "Today's Focus: ${todayStats.focusTimeMinutes} min | Blocked: ${todayStats.blockedAttempts} attempts"

        val adminActive = isAdminActive()
        val accessibilityEnabled = isAccessibilityServiceEnabled()

        when {
            !adminActive -> {
                tvStatus.text = "Status: Admin permission needed"
                btnEnableAdmin.visibility = Button.VISIBLE
                btnEnableAccessibility.visibility = Button.GONE
                btnStartBlocking.visibility = Button.GONE
            }
            !accessibilityEnabled -> {
                tvStatus.text = "Status: Accessibility Service needed"
                btnEnableAdmin.visibility = Button.GONE
                btnEnableAccessibility.visibility = Button.VISIBLE
                btnStartBlocking.visibility = Button.GONE
            }
            isEmergencyOverridden() -> {
                tvStatus.text = "Status: Emergency override active"
                btnEnableAdmin.visibility = Button.GONE
                btnEnableAccessibility.visibility = Button.GONE
                btnStartBlocking.visibility = Button.VISIBLE
                btnStartBlocking.text = "Emergency Override Active"
                btnStartBlocking.isEnabled = false
            }
            !isActive -> {
                tvStatus.text = "Status: Ready to start"
                btnEnableAdmin.visibility = Button.GONE
                btnEnableAccessibility.visibility = Button.GONE
                btnStartBlocking.visibility = Button.VISIBLE
                btnStartBlocking.text = "Start Focus Mode"
                btnStartBlocking.isEnabled = true
            }
            isRestrictedMode() -> {
                tvStatus.text = "Status: FOCUS MODE ACTIVE"
                btnEnableAdmin.visibility = Button.GONE
                btnEnableAccessibility.visibility = Button.GONE
                btnStartBlocking.visibility = Button.VISIBLE
                btnStartBlocking.text = "Stop Focus Mode (Locked)"
                btnStartBlocking.isEnabled = false
            }
            else -> {
                tvStatus.text = "Status: Focus mode set, waiting for reset time"
                btnEnableAdmin.visibility = Button.GONE
                btnEnableAccessibility.visibility = Button.GONE
                btnStartBlocking.visibility = Button.VISIBLE
                btnStartBlocking.text = "Cancel Focus Mode"
                btnStartBlocking.isEnabled = true
            }
        }
    }

    private fun showTimePicker() {
        if (isRestrictedMode()) {
            Toast.makeText(this, "Cannot change settings during focus mode!", Toast.LENGTH_LONG).show()
            return
        }

        val currentHour = prefs.getInt(KEY_RESET_HOUR, 22)
        val currentMinute = prefs.getInt(KEY_RESET_MINUTE, 0)

        TimePickerDialog(this, { _, hour, minute ->
            prefs.edit().apply {
                putInt(KEY_RESET_HOUR, hour)
                putInt(KEY_RESET_MINUTE, minute)
                apply()
            }
            updateUI()
            scheduleResetAlarm(hour, minute)
            scheduleReminderNotifications(hour, minute)
        }, currentHour, currentMinute, true).show()
    }

    private fun scheduleResetAlarm(hour: Int, minute: Int) {
        val alarmManager = getSystemService(Context.ALARM_SERVICE) as android.app.AlarmManager
        val intent = Intent(this, ResetReceiver::class.java)
        val pendingIntent = android.app.PendingIntent.getBroadcast(
            this, 0, intent, android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        )

        val calendar = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            if (before(Calendar.getInstance())) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }

        alarmManager.setExactAndAllowWhileIdle(
            android.app.AlarmManager.RTC_WAKEUP,
            calendar.timeInMillis,
            pendingIntent
        )

        Toast.makeText(this, "Reset scheduled for ${String.format("%02d:%02d", hour, minute)}", Toast.LENGTH_SHORT).show()
    }

    private fun scheduleReminderNotifications(hour: Int, minute: Int) {
        val alarmManager = getSystemService(Context.ALARM_SERVICE) as android.app.AlarmManager

        // 10 minutes before reminder
        val reminderIntent = Intent(this, com.focusguard.service.ReminderReceiver::class.java).apply {
            putExtra("reminder_type", "focus_starting")
            putExtra("minutes_until", 10)
        }
        val reminderPendingIntent = android.app.PendingIntent.getBroadcast(
            this, 1, reminderIntent, android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        )

        val reminderCalendar = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute - 10)
            set(Calendar.SECOND, 0)
            if (before(Calendar.getInstance())) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }

        alarmManager.setExactAndAllowWhileIdle(
            android.app.AlarmManager.RTC_WAKEUP,
            reminderCalendar.timeInMillis,
            reminderPendingIntent
        )
    }

    private fun toggleBlocking() {
        if (!isAdminActive()) {
            Toast.makeText(this, "Please enable admin permission first", Toast.LENGTH_SHORT).show()
            return
        }

        if (!isAccessibilityServiceEnabled()) {
            Toast.makeText(this, "Please enable Accessibility Service first", Toast.LENGTH_SHORT).show()
            openAccessibilitySettings()
            return
        }

        val isActive = prefs.getBoolean(KEY_RESTRICTION_ACTIVE, false)
        if (isActive) {
            // Cancel focus mode
            prefs.edit().putBoolean(KEY_RESTRICTION_ACTIVE, false).apply()
            database.endFocusSession()
            stopService(Intent(this, AppMonitorService::class.java))
        } else {
            // Start focus mode
            AlertDialog.Builder(this)
                .setTitle("Start Focus Mode?")
                .setMessage("Once started, apps will be blocked until tomorrow at ${String.format("%02d:%02d", prefs.getInt(KEY_RESET_HOUR, 22), prefs.getInt(KEY_RESET_MINUTE, 0))}.\n\nAre you ready?")
                .setPositiveButton("Yes, Start Focus") { _, _ ->
                    startFocusMode()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
    }

    private fun startFocusMode() {
        Log.d(TAG, "Starting focus mode")
        prefs.edit().apply {
            putBoolean(KEY_RESTRICTION_ACTIVE, true)
            putInt(KEY_RESTRICTION_START_DAY, Calendar.getInstance().get(Calendar.DAY_OF_YEAR))
            apply()
        }
        database.startFocusSession()
        startForegroundService(Intent(this, AppMonitorService::class.java))
        Log.d(TAG, "Focus mode started, service should be running")
        updateUI()
    }

    private fun isAdminActive(): Boolean {
        return devicePolicyManager.isAdminActive(adminComponent)
    }

    private fun isRestrictedMode(): Boolean {
        if (!prefs.getBoolean(KEY_RESTRICTION_ACTIVE, false)) return false

        val resetHour = prefs.getInt(KEY_RESET_HOUR, 22)
        val resetMinute = prefs.getInt(KEY_RESET_MINUTE, 0)
        val startDay = prefs.getInt(KEY_RESTRICTION_START_DAY, -1)

        val now = Calendar.getInstance()
        val currentTime = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        val resetTime = resetHour * 60 + resetMinute
        val currentDay = now.get(Calendar.DAY_OF_YEAR)

        return if (currentDay == startDay) {
            currentTime >= resetTime
        } else {
            true
        }
    }

    private fun isEmergencyOverridden(): Boolean {
        val emergencyActive = prefs.getBoolean(KEY_EMERGENCY_OVERRIDE, false)
        val emergencyUntil = prefs.getLong(KEY_EMERGENCY_UNTIL, 0)
        val now = System.currentTimeMillis()

        return if (emergencyActive && now < emergencyUntil) {
            true
        } else {
            // Clear expired emergency override
            if (emergencyActive) {
                prefs.edit().remove(KEY_EMERGENCY_OVERRIDE).remove(KEY_EMERGENCY_UNTIL).apply()
            }
            false
        }
    }

    private fun requestAdminPermission() {
        val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent)
            putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "FocusGuard needs device admin permission to block apps and enforce focus mode.")
        }
        startActivityForResult(intent, REQUEST_ADMIN)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_ADMIN || requestCode == REQUEST_ACCESSIBILITY) {
            updateUI()
        }
    }

    override fun onResume() {
        super.onResume()
        updateUI()
    }

    override fun onCreateOptionsMenu(menu: Menu?): Boolean {
        menuInflater.inflate(R.menu.menu_main, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_stats -> {
                startActivity(Intent(this, StatsActivity::class.java))
                true
            }
            R.id.action_emergency -> {
                if (isRestrictedMode() && !isEmergencyOverridden()) {
                    startActivity(Intent(this, com.focusguard.ui.EmergencyOverrideActivity::class.java))
                } else {
                    Toast.makeText(this, "Emergency override only available during focus mode", Toast.LENGTH_SHORT).show()
                }
                true
            }
            R.id.action_settings -> {
                Toast.makeText(this, "Settings coming soon!", Toast.LENGTH_SHORT).show()
                true
            }
            R.id.action_debug -> {
                showDebugInfo()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    private fun showDebugInfo() {
        val blockedApps = database.getBlockedApps()
        val allowedApps = database.getAllowedApps()

        val message = """
            Usage Stats: ${hasUsageStatsPermission()}
            Admin Active: ${isAdminActive()}
            Accessibility: ${isAccessibilityServiceEnabled()}
            Is Restricted: ${isRestrictedMode()}

            Blocked Apps (${blockedApps.size}):
            ${blockedApps.joinToString(", ").takeIf { it.isNotEmpty() } ?: "None"}

            Allowed Apps (${allowedApps.size}):
            ${allowedApps.take(10).joinToString(", ")}...
        """.trimIndent()

        AlertDialog.Builder(this)
            .setTitle("Debug Info")
            .setMessage(message)
            .setPositiveButton("OK", null)
            .show()

        Log.d(TAG, message)
    }
}
