package com.focusguard

import android.app.AppOpsManager
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.util.Log
import com.focusguard.focus.Blocker
import com.focusguard.focus.FocusController
import com.focusguard.focus.FocusState
import com.focusguard.service.FocusGuardAccessibilityService
import com.focusguard.service.NotificationHelper

/**
 * Keeps the process in the foreground while something is locked, and blocks from
 * usage events only when the accessibility service is not running.
 */
class AppMonitorService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var isRunning = false
    private var queriedUpTo = 0L
    private var frontPackage = ""
    private var frontSince = 0L
    private var handledSince = 0L

    private val tick = object : Runnable {
        override fun run() {
            val state = FocusState.get(this@AppMonitorService)
            if (!state.isLocked()) {
                FocusController.refresh(this@AppMonitorService, state)
                stopSelf()
                return
            }
            try {
                if (!FocusGuardAccessibilityService.isConnected) checkCurrentApp(state)
            } catch (e: SecurityException) {
                Log.e(TAG, "Cannot read usage events", e)
            }
            handler.postDelayed(this, CHECK_INTERVAL)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Android kills the app if a started foreground service does not do this,
        // so it comes before any reason to stop.
        startForeground(
            NotificationHelper.NOTIFICATION_ID_SERVICE,
            NotificationHelper(this).createServiceNotification()
        )
        if (!hasUsageAccess(this)) {
            Log.w(TAG, "No usage access; relying on the accessibility service")
            stopSelf()
            return START_NOT_STICKY
        }
        if (!isRunning) {
            isRunning = true
            handler.post(tick)
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        isRunning = false
        handler.removeCallbacksAndMessages(null)
    }

    private fun checkCurrentApp(state: FocusState) {
        val now = System.currentTimeMillis()
        val from = if (queriedUpTo == 0L) now - FIRST_LOOK_BACK else queriedUpTo - OVERLAP
        val events = (getSystemService(USAGE_STATS_SERVICE) as UsageStatsManager).queryEvents(from, now)
        queriedUpTo = now

        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED && event.timeStamp > frontSince) {
                frontPackage = event.packageName
                frontSince = event.timeStamp
            }
        }

        // Each resume is handled once. One seen while blocking is paused stays
        // unhandled, so it is blocked as soon as blocking resumes.
        if (frontSince > handledSince && Blocker.mustBlock(this, state, frontPackage)) {
            handledSince = frontSince
            Blocker.userIsElsewhere()
            Blocker.block(this, frontPackage) {
                startActivity(
                    Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_HOME)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }

    companion object {
        private const val TAG = "AppMonitorService"
        const val CHECK_INTERVAL = 500L
        private const val FIRST_LOOK_BACK = 60 * 60_000L
        private const val OVERLAP = 2_000L

        fun hasUsageAccess(context: Context): Boolean {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            return appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName
            ) == AppOpsManager.MODE_ALLOWED
        }
    }
}
