package com.focusguard

import android.app.AppOpsManager
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.util.Log
import com.focusguard.data.AppDatabase
import com.focusguard.service.NotificationHelper
import java.util.Calendar

class AppMonitorService : Service() {

    private val TAG = "AppMonitorService"
    private lateinit var prefs: SharedPreferences
    private lateinit var database: AppDatabase
    private lateinit var notificationHelper: NotificationHelper
    private val handler = Handler(Looper.getMainLooper())
    private var isRunning = false
    private var lastDetectedPackage = ""

    companion object {
        const val CHECK_INTERVAL = 500L // Check every 500ms
    }

    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "Service onCreate")
        prefs = getSharedPreferences(MainActivity.PREFS_NAME, MODE_PRIVATE)
        database = AppDatabase.getInstance(this)
        notificationHelper = NotificationHelper(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.d(TAG, "Service onStartCommand, isRunning=$isRunning")

        if (!isRunning) {
            // Check if we have usage stats permission
            if (!hasUsageStatsPermission()) {
                Log.e(TAG, "Usage stats permission not granted! Service cannot run.")
                stopSelf()
                return START_NOT_STICKY
            }

            isRunning = true
            startForeground(NotificationHelper.NOTIFICATION_ID_SERVICE, notificationHelper.createServiceNotification())
            startMonitoring()
            Log.d(TAG, "Service started successfully")
        }
        return START_STICKY
    }

    private fun hasUsageStatsPermission(): Boolean {
        val appOps = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            packageName
        )
        return mode == AppOpsManager.MODE_ALLOWED
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        Log.d(TAG, "Service onDestroy")
        isRunning = false
        handler.removeCallbacksAndMessages(null)
    }

    private fun startMonitoring() {
        Log.d(TAG, "Starting monitoring loop")
        handler.post(object : Runnable {
            override fun run() {
                if (isRunning) {
                    try {
                        checkCurrentApp()
                    } catch (e: Exception) {
                        Log.e(TAG, "Error in monitoring loop", e)
                    }
                    handler.postDelayed(this, CHECK_INTERVAL)
                }
            }
        })
    }

    private fun checkCurrentApp() {
        // Only check if in restricted mode and not emergency overridden
        if (!isRestrictedMode() || isEmergencyOverridden()) {
            return
        }

        try {
            val usageStatsManager = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val time = System.currentTimeMillis()

            // Query recent events
            val usageEvents = usageStatsManager.queryEvents(time - 15000, time) // 15 second window
            var currentPackage = ""
            var lastEventTime = 0L

            while (usageEvents.hasNextEvent()) {
                val event = UsageEvents.Event()
                usageEvents.getNextEvent(event)

                // Get the most recent foreground event
                if ((event.eventType == UsageEvents.Event.ACTIVITY_RESUMED ||
                        event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND) &&
                    event.timeStamp > lastEventTime) {
                    currentPackage = event.packageName
                    lastEventTime = event.timeStamp
                }
            }

            // Check if we need to block this app
            if (currentPackage.isNotEmpty() &&
                currentPackage != lastDetectedPackage &&
                currentPackage != packageName && // Don't block ourselves
                database.isAppBlocked(currentPackage)) {

                Log.d(TAG, "Blocking app: $currentPackage")
                lastDetectedPackage = currentPackage
                blockApp(currentPackage)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error checking current app", e)
        }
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

        val isRestricted = if (currentDay == startDay) {
            currentTime >= resetTime
        } else {
            true
        }

        return isRestricted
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

        // Bring home to interrupt the blocked app
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        startActivity(homeIntent)
    }
}
