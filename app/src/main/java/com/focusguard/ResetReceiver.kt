package com.focusguard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.util.Log
import com.focusguard.data.AppDatabase
import java.util.Calendar

class ResetReceiver : BroadcastReceiver() {

    private val TAG = "ResetReceiver"

    override fun onReceive(context: Context, intent: Intent) {
        Log.d(TAG, "Reset triggered at ${Calendar.getInstance().time}")

        val prefs = context.getSharedPreferences(MainActivity.PREFS_NAME, Context.MODE_PRIVATE)
        val database = AppDatabase.getInstance(context)

        // End current focus session if active
        if (database.isSessionActive()) {
            val duration = database.endFocusSession()
            Log.d(TAG, "Ended focus session, duration: $duration minutes")
        }

        // Stop the monitoring service
        context.stopService(Intent(context, AppMonitorService::class.java))
        Log.d(TAG, "Stopped monitoring service")

        // Clear restriction active flag
        prefs.edit().apply {
            putBoolean(MainActivity.KEY_RESTRICTION_ACTIVE, false)
            remove(MainActivity.KEY_RESTRICTION_START_DAY)
            apply()
        }
        Log.d(TAG, "Cleared restriction flags")

        // Schedule next day's reset
        val hour = prefs.getInt(MainActivity.KEY_RESET_HOUR, 22)
        val minute = prefs.getInt(MainActivity.KEY_RESET_MINUTE, 0)
        scheduleNextReset(context, hour, minute)
        Log.d(TAG, "Scheduled next reset for $hour:$minute")
    }

    private fun scheduleNextReset(context: Context, hour: Int, minute: Int) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as android.app.AlarmManager
        val intent = Intent(context, ResetReceiver::class.java)
        val pendingIntent = android.app.PendingIntent.getBroadcast(
            context, 0, intent, android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        )

        val calendar = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
        }

        alarmManager.setExactAndAllowWhileIdle(
            android.app.AlarmManager.RTC_WAKEUP,
            calendar.timeInMillis,
            pendingIntent
        )
    }
}
