package com.focusguard

import android.app.TimePickerDialog
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.format.DateUtils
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
import com.focusguard.focus.FocusController
import com.focusguard.focus.FocusState
import com.focusguard.service.FocusGuardAccessibilityService
import com.focusguard.ui.AppSelectionActivity
import com.focusguard.ui.SessionActivity
import com.focusguard.ui.setContentWithToolbar
import com.focusguard.ui.StatsActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private val TAG = "MainActivity"

    private lateinit var devicePolicyManager: DevicePolicyManager
    private lateinit var adminComponent: ComponentName
    private lateinit var prefs: SharedPreferences
    private lateinit var database: AppDatabase
    private val uiHandler = Handler(Looper.getMainLooper())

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
        private const val NIGHT_LOCK_TERMS =
            "Still available: calls and the phone app, emergency calls, incoming calls, " +
                "your keyboard, alarm apps while an alarm rings, and Emergency access " +
                "(60 second wait, then 30 minutes unlocked).\n\n" +
                "Not available: everything else, including Settings. You cannot change " +
                "or turn off Night Lock while it is running.\n\n" +
                "A normal app cannot stop you restarting in safe mode or removing its " +
                "permissions. Some phones also stop background apps: exclude FocusGuard " +
                "from battery optimisation."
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
        findViewById<Button>(R.id.btnNightToggle).setOnClickListener { toggleNightLock() }
        findViewById<Button>(R.id.btnNightTimes).setOnClickListener { pickNightTimes() }
        findViewById<Button>(R.id.btnNightTest).setOnClickListener { confirmNightTest() }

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
        val state = FocusState.get(this)
        val todayStats = database.getDailyStats()

        tvCurrentTime.text = String.format(Locale.getDefault(),
            "Reset time: %02d:%02d", state.resetHour, state.resetMinute)

        tvTodayStats.text = "Today's Focus: ${todayStats.focusTimeMinutes} min | Blocked: ${todayStats.blockedAttempts} attempts"

        btnEnableAdmin.visibility = Button.GONE
        btnEnableAccessibility.visibility = Button.GONE
        btnStartBlocking.visibility = Button.VISIBLE

        val focusEnd = state.focusEndsAt()
        val sessionEnd = state.sessionEndsAt()
        val overrideEnd = state.overrideEndsAt()

        when {
            !isAdminActive() -> {
                tvStatus.text = "Status: Admin permission needed"
                btnEnableAdmin.visibility = Button.VISIBLE
                btnStartBlocking.visibility = Button.GONE
            }
            !isAccessibilityServiceEnabled() -> {
                tvStatus.text = "Status: Accessibility Service needed"
                btnEnableAccessibility.visibility = Button.VISIBLE
                btnStartBlocking.visibility = Button.GONE
            }
            overrideEnd != null -> {
                tvStatus.text = "Status: Emergency override until ${clockTime(overrideEnd)}"
                btnStartBlocking.text = "Emergency Override Active"
                btnStartBlocking.isEnabled = false
            }
            focusEnd != null -> {
                tvStatus.text = "Status: FOCUS MODE ACTIVE until ${clockTime(focusEnd)}"
                btnStartBlocking.text = "Stop Focus Mode (Locked)"
                btnStartBlocking.isEnabled = false
            }
            else -> {
                tvStatus.text = if (sessionEnd != null) {
                    "Status: Focus session until ${clockTime(sessionEnd)}"
                } else {
                    "Status: Ready to start"
                }
                btnStartBlocking.text = "Start Focus Mode"
                btnStartBlocking.isEnabled = true
            }
        }

        showNightLock(state)

        // Redraw when the current lock or override runs out.
        uiHandler.removeCallbacksAndMessages(null)
        state.nextChangeAt()?.let { at ->
            uiHandler.postDelayed({ refreshAll() }, (at - System.currentTimeMillis()).coerceAtLeast(0) + 500)
        }
    }

    private fun showNightLock(state: FocusState) {
        val end = state.nightEndsAt()
        val window = "${minuteText(state.nightStartMinute)} to ${minuteText(state.nightEndMinute)}"
        findViewById<TextView>(R.id.tvNightStatus).text = when {
            end != null -> "Active until ${clockTime(end)}"
            state.nightEnabled -> "On: every day from $window"
            else -> "Off (set to $window)"
        }
        findViewById<Button>(R.id.btnNightToggle).apply {
            setText(if (state.nightEnabled) R.string.night_turn_off else R.string.night_turn_on)
            isEnabled = end == null
        }
        findViewById<Button>(R.id.btnNightTimes).isEnabled = end == null
        findViewById<Button>(R.id.btnNightTest).isEnabled = end == null
    }

    private fun minuteText(minute: Int) =
        String.format(Locale.getDefault(), "%02d:%02d", minute / 60, minute % 60)

    /** Night Lock needs the accessibility service, and device admin to lock before Android 9. */
    private fun nightLockPermitted(): Boolean {
        if (!isAccessibilityServiceEnabled()) {
            openAccessibilitySettings()
            return false
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P && !isAdminActive()) {
            requestAdminPermission()
            return false
        }
        return true
    }

    private fun toggleNightLock() {
        val state = FocusState.get(this)
        if (state.nightEnabled) {
            state.setNightEnabled(false)
            refreshAll()
            return
        }
        if (!nightLockPermitted()) return
        val start = state.nightStartMinute
        val end = state.nightEndMinute
        val now = if (state.nightWouldBeActive(start, end)) "\n\nIT STARTS AT ONCE, because that time is now." else ""
        confirmNight(
            "Turn on Night Lock?",
            "Every day from ${minuteText(start)} to ${minuteText(end)} the phone is locked down.$now",
            "Turn on"
        ) {
            state.setNightEnabled(true)
            refreshAll()
        }
    }

    private fun confirmNightTest() {
        if (!nightLockPermitted()) return
        confirmNight(
            "Test Night Lock?",
            "The real Night Lock starts now and ends by itself after 5 minutes.",
            "Start test"
        ) {
            FocusState.get(this).startNightTest()
            refreshAll()
        }
    }

    private fun confirmNight(title: String, lead: String, action: String, onYes: () -> Unit) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(lead + "\n\n" + NIGHT_LOCK_TERMS)
            .setPositiveButton(action) { _, _ -> onYes() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun pickNightTimes() {
        val state = FocusState.get(this)
        pickMinute("Night Lock starts at", state.nightStartMinute) { start ->
            pickMinute("Night Lock ends at", state.nightEndMinute) { end -> saveNightTimes(start, end) }
        }
    }

    private fun pickMinute(title: String, current: Int, onPicked: (Int) -> Unit) {
        TimePickerDialog(this, { _, hour, minute -> onPicked(hour * 60 + minute) },
            current / 60, current % 60, true)
            .apply { setTitle(title) }
            .show()
    }

    private fun saveNightTimes(start: Int, end: Int) {
        val state = FocusState.get(this)
        if (start == end) {
            Toast.makeText(this, "Start and end must be different", Toast.LENGTH_LONG).show()
            return
        }
        val save = {
            state.setNightSchedule(start, end)
            refreshAll()
        }
        if (state.nightEnabled && state.nightWouldBeActive(start, end)) {
            confirmNight(
                "Start Night Lock now?",
                "Those times include the present moment, so IT STARTS AT ONCE.",
                "Save and start"
            ) { save() }
        } else {
            save()
        }
    }

    private fun refreshAll() {
        FocusController.refresh(this)
        updateUI()
    }

    private fun clockTime(at: Long): String {
        val time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(at))
        return if (DateUtils.isToday(at)) "$time today" else "$time tomorrow"
    }

    private fun showTimePicker() {
        val state = FocusState.get(this)
        if (state.focusEndsAt() != null) {
            Toast.makeText(this, "Cannot change settings during focus mode!", Toast.LENGTH_LONG).show()
            return
        }

        TimePickerDialog(this, { _, hour, minute ->
            state.setResetTime(hour, minute)
            updateUI()
            Toast.makeText(this, String.format(Locale.getDefault(),
                "Focus Mode will end at %02d:%02d", hour, minute), Toast.LENGTH_SHORT).show()
        }, state.resetHour, state.resetMinute, true).show()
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

        val end = clockTime(FocusState.get(this).nextResetAt())
        AlertDialog.Builder(this)
            .setTitle("Start Focus Mode?")
            .setMessage("Your selected apps will be blocked right away, until $end.\n\nAre you ready?")
            .setPositiveButton("Yes, Start Focus") { _, _ -> startFocusMode() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun startFocusMode() {
        Log.d(TAG, "Starting focus mode")
        val state = FocusState.get(this)
        state.startFocus()
        FocusController.refresh(this, state)
        updateUI()
    }

    private fun isAdminActive(): Boolean {
        return devicePolicyManager.isAdminActive(adminComponent)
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
        refreshAll()
    }

    override fun onPause() {
        super.onPause()
        uiHandler.removeCallbacksAndMessages(null)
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
                val state = FocusState.get(this)
                if ((state.focusEndsAt() != null || state.nightEndsAt() != null) &&
                    state.overrideEndsAt() == null
                ) {
                    startActivity(Intent(this, com.focusguard.ui.EmergencyOverrideActivity::class.java))
                } else {
                    Toast.makeText(this, "Emergency override only available during Focus Mode or Night Lock", Toast.LENGTH_SHORT).show()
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
            Is Blocking: ${FocusState.get(this).isBlockingNow()}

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
