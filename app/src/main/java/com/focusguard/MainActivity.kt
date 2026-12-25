package com.focusguard

import android.content.ComponentName
import android.content.Context
import android.app.admin.DevicePolicyManager
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.os.Handler
import android.os.Looper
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
import com.focusguard.ui.AccessibilityWatch
import com.focusguard.ui.LockSetup
import com.focusguard.ui.Permissions
import com.focusguard.ui.ScheduleControls
import com.focusguard.ui.SessionActivity
import com.focusguard.ui.SettingsActivity
import com.focusguard.ui.setContentWithToolbar
import com.focusguard.ui.StatsActivity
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

    private val lockSetup = LockSetup(this)
    private val controls = ScheduleControls(this, lockSetup) { refreshAll() }

    companion object {
        const val PREFS_NAME = "FocusGuardPrefs"
        const val KEY_RESET_HOUR = "reset_hour"
        const val KEY_RESET_MINUTE = "reset_minute"
        // Written by version 1.1; read once to carry its state over.
        const val KEY_RESTRICTION_ACTIVE = "restriction_active"
        const val KEY_RESTRICTION_START_DAY = "restriction_start_day"
        const val KEY_EMERGENCY_OVERRIDE = "emergency_override"
        const val KEY_EMERGENCY_UNTIL = "emergency_until"
        private const val KEY_USAGE_OFFERED = "usage_access_offered"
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

        initViews()
        updateUI()
        offerUsageAccessOnce()
    }

    /** Usage access is only a backup, so ask once, explain, and accept "no". */
    private fun offerUsageAccessOnce() {
        if (AppMonitorService.hasUsageAccess(this) || prefs.getBoolean(KEY_USAGE_OFFERED, false)) return
        prefs.edit().putBoolean(KEY_USAGE_OFFERED, true).apply()
        AlertDialog.Builder(this)
            .setTitle("Usage access (optional)")
            .setMessage(
                "It lets FocusGuard keep blocking if its accessibility service stops. " +
                    "You can skip this and allow it later in Settings."
            )
            .setPositiveButton("Open Settings") { _, _ -> Permissions.openUsageAccess(this) }
            .setNegativeButton("Skip", null)
            .show()
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        return FocusGuardAccessibilityService.isEnabled(this)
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

        btnSetTime.setOnClickListener { controls.pickResetTime() }
        btnEnableAdmin.setOnClickListener { Permissions.requestAdmin(this) }
        btnEnableAccessibility.setOnClickListener { Permissions.openAccessibility(this) }
        btnStartBlocking.setOnClickListener { toggleBlocking() }
        findViewById<Button>(R.id.btnNightToggle).setOnClickListener { controls.toggleNightLock() }
        findViewById<Button>(R.id.btnNightTimes).setOnClickListener { controls.pickNightTimes() }
        findViewById<Button>(R.id.btnNightTest).setOnClickListener { controls.testNightLock() }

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
                tvStatus.text = "Status: Emergency override until ${controls.clockTime(overrideEnd)}"
                btnStartBlocking.text = "Emergency Override Active"
                btnStartBlocking.isEnabled = false
            }
            focusEnd != null -> {
                tvStatus.text = "Status: FOCUS MODE ACTIVE until ${controls.clockTime(focusEnd)}"
                btnStartBlocking.text = "Stop Focus Mode (Locked)"
                btnStartBlocking.isEnabled = false
            }
            else -> {
                tvStatus.text = if (sessionEnd != null) {
                    "Status: Focus session until ${controls.clockTime(sessionEnd)}"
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
            uiHandler.postDelayed({ refreshAll() }, (at - state.now()).coerceAtLeast(0) + 500)
        }
    }

    private fun showNightLock(state: FocusState) {
        val fixed = state.nightEndsAt() != null
        findViewById<TextView>(R.id.tvNightStatus).text = controls.nightStatus()
        findViewById<Button>(R.id.btnNightToggle).apply {
            setText(if (state.nightEnabled) R.string.night_turn_off else R.string.night_turn_on)
            isEnabled = !fixed
        }
        findViewById<Button>(R.id.btnNightTimes).isEnabled = !fixed
        findViewById<Button>(R.id.btnNightTest).isEnabled = !fixed
    }

    private fun refreshAll() {
        FocusController.refresh(this)
        updateUI()
    }

    private fun toggleBlocking() {
        if (!isAdminActive()) {
            Toast.makeText(this, "Please enable admin permission first", Toast.LENGTH_SHORT).show()
            return
        }

        if (!isAccessibilityServiceEnabled()) {
            Toast.makeText(this, "Please enable Accessibility Service first", Toast.LENGTH_SHORT).show()
            Permissions.openAccessibility(this)
            return
        }

        val end = controls.clockTime(FocusState.get(this).nextResetAt())
        AlertDialog.Builder(this)
            .setTitle("Start Focus Mode?")
            .setMessage("Your selected apps will be blocked right away, until $end.\n\nAre you ready?")
            .setPositiveButton("Yes, Start Focus") { _, _ -> lockSetup.beforeLock { startFocusMode() } }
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

    private val accessibilityWatch = AccessibilityWatch(this) { refreshAll() }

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
        refreshAll()
    }

    override fun onPause() {
        super.onPause()
        uiHandler.removeCallbacksAndMessages(null)
    }

    override fun onCreateOptionsMenu(menu: Menu?): Boolean {
        menuInflater.inflate(R.menu.menu_main, menu)
        // Debug information is for development builds only.
        menu?.findItem(R.id.action_debug)?.isVisible =
            applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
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
                startActivity(Intent(this, SettingsActivity::class.java))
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
            Usage Stats: ${AppMonitorService.hasUsageAccess(this)}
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
