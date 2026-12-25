package com.focusguard.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.content.SharedPreferences
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import com.focusguard.BlockActivity
import com.focusguard.MainActivity
import com.focusguard.data.AppDatabase
import java.util.Calendar

class FocusGuardAccessibilityService : AccessibilityService() {

    private val TAG = "FocusGuardAccessibility"
    private lateinit var prefs: SharedPreferences
    private lateinit var database: AppDatabase
    private var lastDetectedPackage = ""

    override fun onServiceConnected() {
        super.onServiceConnected()
        Log.d(TAG, "Accessibility Service connected")

        prefs = getSharedPreferences(MainActivity.PREFS_NAME, MODE_PRIVATE)
        database = AppDatabase.getInstance(this)

        // Configure the service
        serviceInfo = serviceInfo.apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                    AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            packageNames = null // Monitor all packages
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            notificationTimeout = 100
            flags = AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val packageName = event.packageName?.toString() ?: return

            // Skip if same as last detected
            if (packageName == lastDetectedPackage) return

            Log.d(TAG, "Window changed to: $packageName")

            // Check if we should block this app
            if (shouldBlockApp(packageName)) {
                Log.d(TAG, "Blocking app: $packageName")
                lastDetectedPackage = packageName
                blockApp(packageName)
            }
        }
    }

    override fun onInterrupt() {
        Log.d(TAG, "Service interrupted")
    }

    private fun shouldBlockApp(packageName: String): Boolean {
        // Don't block ourselves
        if (packageName == applicationContext.packageName) return false

        // Check if in restricted mode
        if (!isRestrictedMode()) return false

        // Check if emergency override is active
        if (isEmergencyOverridden()) return false

        // Check if app is in blocked list
        return database.isAppBlocked(packageName)
    }

    private fun isRestrictedMode(): Boolean {
        if (!prefs.getBoolean(MainActivity.KEY_RESTRICTION_ACTIVE, false)) return false

        val resetHour = prefs.getInt(MainActivity.KEY_RESET_HOUR, 22)
        val resetMinute = prefs.getInt(MainActivity.KEY_RESET_MINUTE, 0)
        val startDay = prefs.getInt(MainActivity.KEY_RESTRICTION_START_DAY, -1)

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
        val emergencyActive = prefs.getBoolean(MainActivity.KEY_EMERGENCY_OVERRIDE, false)
        val emergencyUntil = prefs.getLong(MainActivity.KEY_EMERGENCY_UNTIL, 0)
        val now = System.currentTimeMillis()

        return if (emergencyActive && now < emergencyUntil) {
            true
        } else {
            // Clear expired emergency override
            if (emergencyActive) {
                prefs.edit()
                    .remove(MainActivity.KEY_EMERGENCY_OVERRIDE)
                    .remove(MainActivity.KEY_EMERGENCY_UNTIL)
                    .apply()
            }
            false
        }
    }

    private fun blockApp(packageName: String) {
        // Get app name
        val appName = try {
            packageManager.getApplicationLabel(
                packageManager.getApplicationInfo(packageName, 0)
            ).toString()
        } catch (e: Exception) {
            packageName
        }

        // Record the attempt
        database.recordBlockedAttempt(packageName, appName)

        // Launch the block activity
        val intent = Intent(this, BlockActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("blocked_package", packageName)
        }
        startActivity(intent)

        // Perform global home action to go back
        performGlobalAction(GLOBAL_ACTION_HOME)
    }

    companion object {
        fun isEnabled(context: android.content.Context): Boolean {
            val am = context.getSystemService(ACCESSIBILITY_SERVICE) as android.view.accessibility.AccessibilityManager
            val enabledServices = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            return enabledServices.any { it.resolveInfo.serviceInfo.packageName == context.packageName }
        }
    }
}
